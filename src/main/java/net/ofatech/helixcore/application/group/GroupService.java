package net.ofatech.helixcore.application.group;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.ports.GroupStore;
import net.ofatech.helixcore.domain.ports.Nearby;

public final class GroupService implements GroupsApi {

    private static final String SOURCE = "group";
    private static final String LONER = "loner";
    private static final long DAY_SECONDS = 86_400;

    /** Fires a signal for a player; used to share a member's signals with the members near them. */
    @FunctionalInterface
    public interface Echo {
        void fire(PlayerId player, String signal, int amount);
    }

    private final GroupStore store;
    private final PowersApi powers;
    private final Nearby nearby;
    private final Clock clock;
    private final Map<String, Group.Type> types = new ConcurrentHashMap<>();
    private final Map<String, Group.Perk> perks = new ConcurrentHashMap<>();
    private final Map<String, Long> rewards = new ConcurrentHashMap<>();
    private final Map<String, Double> shared = new ConcurrentHashMap<>();
    // Insertion order is join order for members added while the server runs.
    private final Map<String, Group> groups = new LinkedHashMap<>();
    /** Who was invited where, and until which second. */
    private final Map<UUID, Pending> invitations = new HashMap<>();
    /** Who asked to join which group, and until which second. */
    private final Map<UUID, Pending> requests = new HashMap<>();
    /** Alliances offered and not yet answered: the offering group's id to the other's. */
    private final Map<String, String> offers = new HashMap<>();

    private final Set<UUID> online = new HashSet<>();
    /** By group id: how many other members were near each member when last looked at. */
    private final Map<String, Map<UUID, Integer>> nearbyCounts = new HashMap<>();
    // While a shared signal is being passed on, the main group of whoever caused it; the copies are not shared again.
    private final ThreadLocal<String> echoing = new ThreadLocal<>();
    private volatile Leveling leveling = Leveling.DEFAULT;
    private volatile List<Contribution> loners = List.of();
    private volatile Echo echo = (player, signal, amount) -> {};
    private volatile GroupLimits limits = GroupLimits.DEFAULT;

    private record Pending(String groupId, long until) {}

    /** Groups without proximity, for tests and simple setups. */
    public GroupService(GroupStore store, PowersApi powers) {
        this(store, powers, (center, others, radius) -> Set.of(), Clock.systemUTC());
    }

    /**
     * @param store where groups are kept between server runs; read once, here
     * @param powers where perks give what they give
     * @param nearby who is near whom, for perks and shared signals
     * @param clock the time
     */
    public GroupService(GroupStore store, PowersApi powers, Nearby nearby, Clock clock) {
        this.store = store;
        this.powers = powers;
        this.nearby = nearby;
        this.clock = clock;
        types.put(Group.Type.PARTY.id(), Group.Type.PARTY);
        // A group from before groups had an age starts ageing now.
        long loaded = clock.instant().getEpochSecond();
        store.load().forEach(group -> groups.put(group.id(), group.founded() > 0 ? group : group.foundedAt(loaded)));
        // A save changed by hand, or cut off between two groups, can leave a player with no main group or several.
        groups.values().stream()
                .flatMap(group -> group.members().stream())
                .collect(Collectors.toSet())
                .forEach(this::settleMain);
    }

    /**
     * @param next what the admins allow; until this is called {@link GroupLimits#DEFAULT} applies
     */
    public void limits(GroupLimits next) {
        limits = Guard.notNull(next, "limits");
    }

    /**
     * @param echo fires a signal for a player, so shared signals reach the members near whoever earned them
     */
    public void echo(Echo echo) {
        this.echo = echo;
    }

    @Override
    public void register(Group.Type type) {
        types.put(Guard.notNull(type, "type").id(), type);
    }

    @Override
    public void register(Group.Perk perk) {
        perks.put(Guard.notNull(perk, "perk").id(), perk);
    }

    @Override
    public void loners(List<Contribution> gives) {
        loners = List.copyOf(gives);
    }

    @Override
    public void configure(Leveling next) {
        leveling = Guard.notNull(next, "leveling");
    }

    @Override
    public void reward(String signal, long xp) {
        if (xp > 0) {
            rewards.put(Guard.notBlank(signal, "signal"), xp);
        } else {
            rewards.remove(signal);
        }
    }

    @Override
    public void share(String signal, double radius) {
        if (radius > 0) {
            shared.put(Guard.notBlank(signal, "signal"), radius);
        } else {
            shared.remove(signal);
        }
    }

    /**
     * Called for every signal fired: gives the member's main group the experience it is worth and passes a
     * shared signal on to the members of all their groups near them. A copy passed on earns experience only when it
     * reaches someone with the same main group.
     */
    public void onSignal(PlayerId player, String signal, int amount) {
        if (amount < 1) {
            return;
        }
        Double radius = shared.get(signal);
        String cause = echoing.get();
        Set<UUID> others = Set.of();
        String mainId;
        synchronized (this) {
            Group group = mainOf(player.value());
            if (group == null) {
                return;
            }
            mainId = group.id();
            Long xp = rewards.get(signal);
            if (xp != null && (cause == null || cause.equals(mainId))) {
                int before = level(group);
                Group next = group.withXp(xp * amount);
                put(next);
                // Perks only change with the level, so members are only given theirs again when it rose.
                if (level(next) != before) {
                    sync(next);
                }
            }
            if (radius != null && cause == null) {
                others = companions(player);
            }
        }
        if (others.isEmpty()) {
            return;
        }
        // Outside the lock: asking who is near waits for the world, and each copy comes back in here.
        Set<UUID> near = nearby.near(player.value(), others, radius);
        echoing.set(mainId);
        try {
            near.forEach(member -> echo.fire(PlayerId.of(member), signal, amount));
        } finally {
            echoing.remove();
        }
    }

    @Override
    public Result<Group> create(PlayerId owner, String name) {
        return create(owner, Group.Type.PARTY.id(), name);
    }

    @Override
    public synchronized Result<Group> create(PlayerId owner, String typeId, String name) {
        Group.Type type = typeId == null ? null : types.get(typeId);
        if (type == null) {
            return Result.failure(Error.notFound("Group.UnknownType", "There is no kind of group " + typeId + "."));
        }
        Optional<Error> full = limitReached(typeId, type, owner.value());
        if (full.isPresent()) {
            return Result.failure(full.get());
        }
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.length() < 2 || trimmed.length() > 24) {
            return Result.failure(Error.validation("Group.BadName", "A group's name has 2 to 24 characters."));
        }
        Group group = new Group(UUID.randomUUID().toString(), trimmed, type, owner.value(), now());
        entered(group, owner.value());
        return Result.success(groups.get(group.id()));
    }

    @Override
    public synchronized Result<Group> invite(PlayerId owner, PlayerId invited) {
        Result<Group> owned = owned(owner);
        if (!owned.isSuccess()) {
            return owned;
        }
        Result<Group> room = room(owned.value(), invited.value());
        if (room.isSuccess()) {
            invitations.put(invited.value(), new Pending(owned.value().id(), now() + INVITE_SECONDS));
        }
        return room;
    }

    @Override
    public synchronized Result<Group> accept(PlayerId invited) {
        Pending invitation = invitations.get(invited.value());
        Group group = invitation == null || invitation.until() < now() ? null : groups.get(invitation.groupId());
        if (group == null) {
            invitations.remove(invited.value());
            return Result.failure(Error.notFound("Group.NoInvitation", "You have no invitation to a group."));
        }
        Result<Group> room = room(group, invited.value());
        if (!room.isSuccess()) {
            return room;
        }
        invitations.remove(invited.value());
        return Result.success(join(group, invited.value()));
    }

    @Override
    public synchronized Result<Group> request(PlayerId player, PlayerId member) {
        Group group = mainOf(member.value());
        if (group == null) {
            return Result.failure(Error.notFound("Group.NotInOne", "That player is in no group."));
        }
        if (!group.open()) {
            return Result.failure(Error.forbidden("Group.Closed", group.name() + " takes no requests to join."));
        }
        Result<Group> room = room(group, player.value());
        if (room.isSuccess()) {
            requests.put(player.value(), new Pending(group.id(), now() + INVITE_SECONDS));
        }
        return room;
    }

    @Override
    public synchronized Result<Group> answer(PlayerId owner, PlayerId requester, boolean approve) {
        Result<Group> owned = owned(owner);
        if (!owned.isSuccess()) {
            return owned;
        }
        Pending request = requests.get(requester.value());
        if (request == null
                || request.until() < now()
                || !request.groupId().equals(owned.value().id())) {
            return Result.failure(Error.notFound("Group.NoInvitation", "That player has not asked to join."));
        }
        requests.remove(requester.value());
        if (!approve) {
            return owned;
        }
        Result<Group> room = room(owned.value(), requester.value());
        return room.isSuccess() ? Result.success(join(owned.value(), requester.value())) : room;
    }

    @Override
    public synchronized Result<Group> open(PlayerId owner, boolean open) {
        return owned(owner).map(group -> put(group.withOpen(open)));
    }

    @Override
    public synchronized void leave(PlayerId player) {
        Group group = mainOf(player.value());
        if (group != null) {
            remove(group, player.value());
        }
    }

    @Override
    public synchronized Result<Group> kick(PlayerId owner, PlayerId member, Duration ban) {
        Result<Group> owned = member(owner, member);
        if (!owned.isSuccess()) {
            return owned;
        }
        Group group = owned.value();
        if (ban != null && !ban.isZero() && !ban.isNegative()) {
            group = put(group.withBan(member.value(), now() + ban.toSeconds()));
        }
        return Result.success(remove(group, member.value()));
    }

    @Override
    public synchronized Result<Group> transfer(PlayerId owner, PlayerId member) {
        return member(owner, member).map(group -> {
            Group next = put(group.withOwner(member.value(), type(group), now()));
            sync(next);
            return next;
        });
    }

    @Override
    public synchronized Result<Group> promote(PlayerId owner, PlayerId member, boolean up) {
        Result<Group> owned = member(owner, member);
        if (!owned.isSuccess()) {
            return owned;
        }
        Group.Type rules = type(owned.value());
        int height = rules.height(owned.value().ranks().get(member.value())) + (up ? 1 : -1);
        // The top rank is the owner's alone.
        if (height < 0 || height >= rules.ranks().size() - 1) {
            return Result.failure(Error.conflict("Group.NoSuchRank", "There is no rank to move them to."));
        }
        Group next = put(owned.value().withRank(member.value(), rules.ranks().get(height)));
        sync(next);
        return Result.success(next);
    }

    @Override
    public synchronized Result<Group> disband(PlayerId owner) {
        return owned(owner).map(group -> {
            groups.remove(group.id());
            nearbyCounts.remove(group.id());
            offers.remove(group.id());
            for (Group other : List.copyOf(groups.values())) {
                if (other.allies().contains(group.id())) {
                    groups.put(other.id(), other.withAlly(group.id(), false));
                }
            }
            group.members().forEach(member -> left(group, member));
            save();
            group.members().forEach(this::refresh);
            return group;
        });
    }

    @Override
    public synchronized Result<Group> ally(PlayerId owner, PlayerId otherOwner) {
        Result<Group> mine = owned(owner);
        Result<Group> theirs = owned(otherOwner);
        if (!mine.isSuccess()
                || !theirs.isSuccess()
                || mine.value().id().equals(theirs.value().id())) {
            return Result.failure(notOwner());
        }
        if (mine.value().id().equals(offers.get(theirs.value().id()))) {
            offers.remove(theirs.value().id());
            put(mine.value().withAlly(theirs.value().id(), true));
            return Result.success(put(theirs.value().withAlly(mine.value().id(), true)));
        }
        offers.put(mine.value().id(), theirs.value().id());
        return theirs;
    }

    @Override
    public synchronized Result<Group> unally(PlayerId owner, PlayerId otherOwner) {
        Result<Group> mine = owned(owner);
        Group theirs = mainOf(otherOwner.value());
        if (!mine.isSuccess() || theirs == null) {
            return Result.failure(notOwner());
        }
        offers.remove(mine.value().id());
        put(mine.value().withAlly(theirs.id(), false));
        return Result.success(put(theirs.withAlly(mine.value().id(), false)));
    }

    @Override
    public synchronized boolean protectedFrom(PlayerId attacker, PlayerId target) {
        Group mine = mainOf(attacker.value());
        Group theirs = mainOf(target.value());
        if (mine == null || theirs == null || attacker.equals(target)) {
            return false;
        }
        if (allOf(attacker.value()).stream()
                .anyMatch(group -> group.ranks().containsKey(target.value())
                        && !type(group).friendlyFire())) {
            return true;
        }
        return mine.allies().contains(theirs.id())
                && theirs.allies().contains(mine.id())
                && type(mine).alliesProtected()
                && type(theirs).alliesProtected();
    }

    @Override
    public synchronized Optional<Group> of(PlayerId player) {
        return Optional.ofNullable(mainOf(player.value()));
    }

    @Override
    public synchronized List<Group> all(PlayerId player) {
        return allOf(player.value());
    }

    @Override
    public synchronized Optional<Group> find(String groupId) {
        return Optional.ofNullable(groups.get(groupId));
    }

    @Override
    public synchronized Result<Group> main(PlayerId player, String groupId) {
        Group main = mainOf(player.value());
        if (main != null && !main.id().equals(groupId) && now() - main.mains().get(player.value()) < DAY_SECONDS) {
            return isIn(player, groupId)
                    ? Result.failure(
                            Error.conflict("Group.MainTooSoon", "The main group can be changed once every 24 hours."))
                    : Result.failure(notIn());
        }
        return main(player, groupId, now());
    }

    @Override
    public synchronized Result<Group> mainByAdmin(PlayerId player, String groupId) {
        Group main = mainOf(player.value());
        return main(player, groupId, main == null ? 0 : main.mains().get(player.value()));
    }

    private Result<Group> main(PlayerId player, String groupId, long chosenAt) {
        if (!isIn(player, groupId)) {
            return Result.failure(notIn());
        }
        Group before = mainOf(player.value());
        if (!before.id().equals(groupId)) {
            groups.put(before.id(), before.withoutMain(player.value()));
            put(groups.get(groupId).withMain(player.value(), chosenAt));
            refresh(player.value());
        }
        return Result.success(groups.get(groupId));
    }

    private boolean isIn(PlayerId player, String groupId) {
        Group group = groups.get(groupId);
        return group != null && group.ranks().containsKey(player.value());
    }

    @Override
    public int level(Group group) {
        return leveling.gain(Leveling.State.EMPTY, group.xp()).level();
    }

    public Collection<Group.Perk> perks() {
        return new TreeMap<>(perks).values();
    }

    /**
     * @param player a player
     * @return the other members of all their groups who are online
     */
    public synchronized Set<UUID> companions(PlayerId player) {
        Set<UUID> others = new HashSet<>();
        allOf(player.value()).forEach(group -> others.addAll(group.members()));
        others.remove(player.value());
        others.retainAll(online);
        return others;
    }

    /** A player came online: they get their group's perks, or what loners have. */
    public synchronized void load(PlayerId player) {
        online.add(player.value());
        if (mainOf(player.value()) == null) {
            refresh(player.value());
            return;
        }
        seen(player.value());
    }

    // The member came or went: the groups they own were seen to by their owner, and all of theirs change with
    // how many members are online.
    private void seen(UUID member) {
        for (Group group : allOf(member)) {
            sync(group.owner().equals(member) ? put(group.withOwnerSeen(now())) : group);
        }
    }

    /** A player went offline: what was pending for them is dropped and their group's perks are worked out again. */
    public synchronized void forget(PlayerId player) {
        online.remove(player.value());
        nearbyCounts.values().forEach(counts -> counts.remove(player.value()));
        invitations.remove(player.value());
        requests.remove(player.value());
        seen(player.value());
    }

    /**
     * Works out again the perks that depend on who is near whom, and hands on the lead of groups whose owner
     * stayed away too long; called every few seconds.
     */
    public void tick() {
        List<Group> all;
        synchronized (this) {
            all = List.copyOf(groups.values());
        }
        long now = now();
        for (Group group : all) {
            Group.Type rules = type(group);
            boolean proximity = perks().stream().anyMatch(perk -> perk.proximity() && fits(perk, group));
            if (proximity) {
                // Who is near is asked outside the lock: it waits for the world.
                Map<UUID, Integer> counts = new HashMap<>();
                double radius = perks().stream()
                        .filter(perk -> perk.proximity() && fits(perk, group))
                        .mapToDouble(Group.Perk::radius)
                        .max()
                        .orElse(0);
                List<UUID> here =
                        group.members().stream().filter(this::isOnline).toList();
                for (UUID member : here) {
                    List<UUID> others =
                            here.stream().filter(other -> !other.equals(member)).toList();
                    counts.put(member, nearby.near(member, others, radius).size());
                }
                synchronized (this) {
                    Group current = groups.get(group.id());
                    if (current != null) {
                        nearbyCounts.put(current.id(), counts);
                        sync(current);
                    }
                }
            }
            synchronized (this) {
                Group current = groups.get(group.id());
                if (current != null
                        && rules.absentDays() > 0
                        && !online.contains(current.owner())
                        && now - current.ownerSeen() >= rules.absentDays() * DAY_SECONDS) {
                    heir(current).ifPresent(heir -> {
                        Group next = put(current.withOwner(heir, rules, now));
                        sync(next);
                    });
                }
            }
        }
    }

    private synchronized boolean isOnline(UUID member) {
        return online.contains(member);
    }

    private Group mainOf(UUID member) {
        for (Group group : groups.values()) {
            if (group.mains().containsKey(member)) {
                return group;
            }
        }
        return null;
    }

    // The main group first, then the ones held longest; a member from before join times were kept is the oldest.
    private List<Group> allOf(UUID member) {
        return groups.values().stream()
                .filter(group -> group.ranks().containsKey(member))
                .sorted(Comparator.<Group, Boolean>comparing(
                                group -> !group.mains().containsKey(member))
                        .thenComparing(group -> group.joined().getOrDefault(member, 0L)))
                .toList();
    }

    // Leaves a player exactly one main group: the first of several, or the one held longest when there is none.
    private void settleMain(UUID member) {
        List<Group> all = allOf(member);
        if (all.isEmpty()) {
            return;
        }
        Group main = mainOf(member);
        if (main == null) {
            groups.put(all.get(0).id(), all.get(0).withMain(member, 0));
            return;
        }
        all.stream()
                .filter(group -> !group.id().equals(main.id()) && group.mains().containsKey(member))
                .forEach(group -> groups.put(group.id(), group.withoutMain(member)));
    }

    private Group.Type type(Group group) {
        return types.getOrDefault(group.type(), Group.Type.PARTY);
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }

    private Result<Group> owned(PlayerId owner) {
        Group group = mainOf(owner.value());
        return group != null && group.owner().equals(owner.value())
                ? Result.success(group)
                : Result.failure(notOwner());
    }

    private Result<Group> member(PlayerId owner, PlayerId member) {
        Result<Group> owned = owned(owner);
        if (!owned.isSuccess()) {
            return owned;
        }
        return owned.value().ranks().containsKey(member.value()) && !member.equals(owner)
                ? owned
                : Result.failure(Error.notFound("Group.NotMember", "That player is not another member of your group."));
    }

    // Whether a player can join a group right now.
    private Result<Group> room(Group group, UUID player) {
        int max = type(group).maxMembers();
        if (max > 0 && group.members().size() >= max) {
            return Result.failure(Error.conflict("Group.Full", "The group already has " + max + " members."));
        }
        if (group.ranks().containsKey(player)) {
            return Result.failure(Error.conflict("Group.AlreadyMember", "Already a member of " + group.name() + "."));
        }
        Optional<Error> full = limitReached(group.type(), type(group), player);
        if (full.isPresent()) {
            return Result.failure(full.get());
        }
        // A ban is never explained: the banned must not learn it from a refusal.
        if (group.banned().getOrDefault(player, 0L) > now()) {
            return Result.failure(Error.forbidden("Group.Refused", "You cannot join " + group.name() + " now."));
        }
        return Result.success(group);
    }

    // The limit that keeps a player from being in one more group of a type, if there is one.
    private Optional<Error> limitReached(String typeId, Group.Type type, UUID player) {
        List<Group> all = allOf(player);
        int perType = limits.perType(type);
        if (perType > 0
                && all.stream().filter(group -> group.type().equals(typeId)).count() >= perType) {
            return Optional.of(Error.conflict(
                    "Group.AlreadyInOne",
                    "Already in " + perType + " of the kind " + type.name() + ", the most there can be; one must be"
                            + " left first."));
        }
        int perPlayer = limits.perPlayer();
        return perPlayer > 0 && all.size() >= perPlayer
                ? Optional.of(Error.conflict(
                        "Group.TooMany", "Already in " + all.size() + " groups; one must be left first."))
                : Optional.empty();
    }

    private Group join(Group group, UUID player) {
        requests.remove(player);
        invitations.remove(player);
        entered(group.withMember(player, type(group).lowestRank(), now()), player);
        return groups.get(group.id());
    }

    // Keeps a group with someone new in it. It is their main one when they are in no other.
    private void entered(Group group, UUID player) {
        Group main = mainOf(player);
        put(main == null ? group.withMain(player, 0) : group.withoutMain(player));
        powers.set(PlayerId.of(player), LONER, List.of());
        sync(groups.get(group.id()));
    }

    private Group remove(Group group, UUID member) {
        Group next = group.withoutMember(member);
        if (next.members().isEmpty()) {
            groups.remove(group.id());
            nearbyCounts.remove(group.id());
        } else {
            if (next.owner().equals(member)) {
                next = next.withOwner(heir(next).orElseThrow(), type(next), now());
            }
            groups.put(next.id(), next);
        }
        left(group, member);
        save();
        sync(next);
        refresh(member);
        return next;
    }

    // A member is out of a group: if it was their main one, the one they are in longest takes its place.
    private void left(Group group, UUID member) {
        Long chosenAt = group.mains().get(member);
        if (chosenAt != null) {
            allOf(member).stream()
                    .findFirst()
                    .ifPresent(next -> groups.put(next.id(), next.withMain(member, chosenAt)));
        }
    }

    // The best-ranked member other than the owner; among equals the one who joined first, where a member from
    // before join times were kept counts as earliest. The id settles a tie, so it does not depend on chance.
    private Optional<UUID> heir(Group group) {
        Group.Type rules = type(group);
        return group.members().stream()
                .filter(member -> !member.equals(group.owner()))
                .min(Comparator.<UUID>comparingInt(
                                member -> -rules.height(group.ranks().get(member)))
                        .thenComparing(member -> group.joined().getOrDefault(member, 0L))
                        .thenComparing(Comparator.naturalOrder()));
    }

    // Gives a player what their groups give, or what loners have.
    private void refresh(UUID player) {
        if (mainOf(player) != null) {
            give(player);
            return;
        }
        PlayerId id = PlayerId.of(player);
        powers.set(id, SOURCE, List.of());
        if (online.contains(player)) {
            powers.set(id, LONER, loners);
        }
    }

    private Group put(Group group) {
        groups.put(group.id(), group);
        save();
        return group;
    }

    private void save() {
        store.save(List.copyOf(groups.values()));
    }

    private boolean fits(Group.Perk perk, Group group) {
        return perk.type().map(group.type()::equals).orElse(true);
    }

    // Works out again what every member who is online gets.
    private void sync(Group group) {
        group.members().forEach(this::give);
    }

    // Gives a player what their groups give now: all of the main one, and a share of the others' numbers.
    private void give(UUID member) {
        if (!online.contains(member)) {
            return;
        }
        double share = limits.otherBonusPercent() / 100.0;
        List<Contribution> gives = new ArrayList<>();
        for (Group group : allOf(member)) {
            if (group.mains().containsKey(member)) {
                gives.addAll(gives(group, member));
            } else if (share > 0) {
                gives(group, member)
                        .forEach(contribution -> shareOf(contribution, share).ifPresent(gives::add));
            }
        }
        powers.set(PlayerId.of(member), SOURCE, gives);
    }

    private Optional<Contribution> shareOf(Contribution contribution, double share) {
        if (contribution instanceof Contribution.TraitBonus bonus) {
            OptionalDouble part = powers.find(bonus.traitId())
                    .map(trait -> trait.share(bonus.value(), share))
                    .orElse(OptionalDouble.empty());
            if (part.isPresent()) {
                return Optional.of(new Contribution.TraitBonus(bonus.traitId(), part.getAsDouble()));
            }
        }
        return Optional.empty();
    }

    // What the perks of one group are worth to one member.
    private List<Contribution> gives(Group group, UUID member) {
        int level = level(group);
        Group.Type rules = type(group);
        long here = group.members().stream().filter(online::contains).count();
        int near = nearbyCounts.getOrDefault(group.id(), Map.of()).getOrDefault(member, 0);
        int height = rules.height(group.ranks().get(member));
        List<Contribution> gives = new ArrayList<>();
        for (Group.Perk perk : perks()) {
            if (!fits(perk, group)
                    || perk.minLevel() > level
                    || perk.minOnline() > here
                    || perk.minNearby() > near
                    || perk.minDays() > group.ageDays(now())
                    || (!perk.minRank().isEmpty() && rules.height(perk.minRank()) > height)) {
                continue;
            }
            gives.addAll(perk.gives());
            int counted = perk.nearbyCap() > 0 ? Math.min(near, perk.nearbyCap()) : near;
            if (counted > 0) {
                for (Scaling scale : perk.perNearby()) {
                    gives.add(new Contribution.TraitBonus(scale.traitId(), scale.base() + scale.perPoint() * counted));
                }
            }
        }
        return gives;
    }

    private static Error notIn() {
        return Error.notFound("Group.NotMember", "Not a member of that group.");
    }

    private static Error notOwner() {
        return Error.forbidden("Group.NotOwner", "Only a group's owner can do that.");
    }
}
