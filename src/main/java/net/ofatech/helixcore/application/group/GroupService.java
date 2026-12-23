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
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
    // Set while a shared signal is being passed on, so the copies are not shared again.
    private final ThreadLocal<Boolean> echoing = ThreadLocal.withInitial(() -> false);
    private volatile Leveling leveling = Leveling.DEFAULT;
    private volatile List<Contribution> loners = List.of();
    private volatile Echo echo = (player, signal, amount) -> {};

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
     * Called for every signal fired: gives the member's group the experience it is worth and passes a shared
     * signal on to the members near them.
     */
    public void onSignal(PlayerId player, String signal, int amount) {
        if (amount < 1) {
            return;
        }
        Double radius = shared.get(signal);
        List<UUID> others = List.of();
        synchronized (this) {
            Group group = find(player.value());
            if (group == null) {
                return;
            }
            Long xp = rewards.get(signal);
            if (xp != null) {
                int before = level(group);
                Group next = group.withXp(xp * amount);
                put(next);
                // Perks only change with the level, so members are only given theirs again when it rose.
                if (level(next) != before) {
                    sync(next);
                }
            }
            if (radius != null && !echoing.get()) {
                others = group.members().stream()
                        .filter(member -> !member.equals(player.value()) && online.contains(member))
                        .toList();
            }
        }
        if (others.isEmpty()) {
            return;
        }
        // Outside the lock: asking who is near waits for the world, and each copy comes back in here.
        Set<UUID> near = nearby.near(player.value(), others, radius);
        echoing.set(true);
        try {
            near.forEach(member -> echo.fire(PlayerId.of(member), signal, amount));
        } finally {
            echoing.set(false);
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
        if (find(owner.value()) != null) {
            return Result.failure(alreadyInOne());
        }
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.length() < 2 || trimmed.length() > 24) {
            return Result.failure(Error.validation("Group.BadName", "A group's name has 2 to 24 characters."));
        }
        Group group = new Group(UUID.randomUUID().toString(), trimmed, type, owner.value(), now());
        put(group);
        sync(group);
        return Result.success(group);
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
        Group group = find(member.value());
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
        Group group = find(player.value());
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
            offers.remove(group.id());
            for (Group other : List.copyOf(groups.values())) {
                if (other.allies().contains(group.id())) {
                    groups.put(other.id(), other.withAlly(group.id(), false));
                }
            }
            save();
            group.members().forEach(this::alone);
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
        Group theirs = find(otherOwner.value());
        if (!mine.isSuccess() || theirs == null) {
            return Result.failure(notOwner());
        }
        offers.remove(mine.value().id());
        put(mine.value().withAlly(theirs.id(), false));
        return Result.success(put(theirs.withAlly(mine.value().id(), false)));
    }

    @Override
    public synchronized boolean protectedFrom(PlayerId attacker, PlayerId target) {
        Group mine = find(attacker.value());
        Group theirs = find(target.value());
        if (mine == null || theirs == null || attacker.equals(target)) {
            return false;
        }
        if (mine.id().equals(theirs.id())) {
            return !type(mine).friendlyFire();
        }
        return mine.allies().contains(theirs.id())
                && theirs.allies().contains(mine.id())
                && type(mine).alliesProtected()
                && type(theirs).alliesProtected();
    }

    @Override
    public synchronized Optional<Group> of(PlayerId player) {
        return Optional.ofNullable(find(player.value()));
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
     * @return the other members of their group who are online
     */
    public synchronized Set<UUID> companions(PlayerId player) {
        Group group = find(player.value());
        Set<UUID> others = new HashSet<>();
        if (group != null) {
            group.members().stream()
                    .filter(member -> !member.equals(player.value()) && online.contains(member))
                    .forEach(others::add);
        }
        return others;
    }

    /** A player came online: they get their group's perks, or what loners have. */
    public synchronized void load(PlayerId player) {
        online.add(player.value());
        Group group = find(player.value());
        if (group == null) {
            alone(player.value());
            return;
        }
        if (group.owner().equals(player.value())) {
            group = put(group.withOwnerSeen(now()));
        }
        sync(group);
    }

    /** A player went offline: what was pending for them is dropped and their group's perks are worked out again. */
    public synchronized void forget(PlayerId player) {
        online.remove(player.value());
        invitations.remove(player.value());
        requests.remove(player.value());
        Group group = find(player.value());
        if (group != null) {
            if (group.owner().equals(player.value())) {
                group = put(group.withOwnerSeen(now()));
            }
            sync(group);
        }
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
                        sync(current, counts);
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

    private Group find(UUID member) {
        for (Group group : groups.values()) {
            if (group.ranks().containsKey(member)) {
                return group;
            }
        }
        return null;
    }

    private Group.Type type(Group group) {
        return types.getOrDefault(group.type(), Group.Type.PARTY);
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }

    private Result<Group> owned(PlayerId owner) {
        Group group = find(owner.value());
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
        if (find(player) != null) {
            return Result.failure(alreadyInOne());
        }
        // A ban is never explained: the banned must not learn it from a refusal.
        if (group.banned().getOrDefault(player, 0L) > now()) {
            return Result.failure(Error.forbidden("Group.Refused", "You cannot join " + group.name() + " now."));
        }
        return Result.success(group);
    }

    private Group join(Group group, UUID player) {
        requests.remove(player);
        invitations.remove(player);
        Group next = put(group.withMember(player, type(group).lowestRank(), now()));
        powers.set(PlayerId.of(player), LONER, List.of());
        sync(next);
        return next;
    }

    private Group remove(Group group, UUID member) {
        Group next = group.withoutMember(member);
        if (next.members().isEmpty()) {
            groups.remove(group.id());
            save();
        } else {
            if (next.owner().equals(member)) {
                next = next.withOwner(heir(next).orElseThrow(), type(next), now());
            }
            put(next);
            sync(next);
        }
        alone(member);
        return next;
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

    private void alone(UUID player) {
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

    private void sync(Group group) {
        sync(group, Map.of());
    }

    // nearbyCounts: how many other members are near each member; a member not in it has nobody near.
    private void sync(Group group, Map<UUID, Integer> nearbyCounts) {
        int level = level(group);
        Group.Type rules = type(group);
        long here = group.members().stream().filter(online::contains).count();
        for (UUID member : group.members()) {
            if (!online.contains(member)) {
                continue;
            }
            int near = nearbyCounts.getOrDefault(member, 0);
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
                        gives.add(new Contribution.TraitBonus(
                                scale.traitId(), scale.base() + scale.perPoint() * counted));
                    }
                }
            }
            powers.set(PlayerId.of(member), SOURCE, gives);
        }
    }

    private static Error alreadyInOne() {
        return Error.conflict("Group.AlreadyInOne", "Already in a group; that one must be left first.");
    }

    private static Error notOwner() {
        return Error.forbidden("Group.NotOwner", "Only a group's owner can do that.");
    }
}
