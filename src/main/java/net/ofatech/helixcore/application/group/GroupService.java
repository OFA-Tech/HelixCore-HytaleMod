package net.ofatech.helixcore.application.group;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.BackgroundWriter;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.group.Faction;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.HarmRule;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.model.group.Standing;
import net.ofatech.helixcore.domain.model.group.Waiting;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.ports.GroupStore;
import net.ofatech.helixcore.domain.ports.IndividualStore;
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
    private final Entries<Group.Type> types;
    private final Entries<Group.Perk> perks;
    private final Map<String, Long> rewards = new ConcurrentHashMap<>();
    private final Map<String, Double> shared = new ConcurrentHashMap<>();
    // Insertion order is join order for members added while the server runs.
    // LOCK ORDER: the contract service's lock first, then this service's. Nothing that holds this one may change a
    // contract: warBar and joinBar read contracts without their lock, and listeners are told on another thread.
    private final Map<String, Group> groups = new LinkedHashMap<>();
    /** Who was invited to which groups, and until which second. */
    private final Map<UUID, Map<String, Long>> invitations = new HashMap<>();
    /** Who asked to join which groups, and until which second. */
    private final Map<UUID, Map<String, Long>> requests = new HashMap<>();

    private final Relations relations;

    private final Factions factions = new Factions(this);

    /** Lets gear moves on a group's creatures block the end of that group. */
    private volatile Predicate<String> openGearMove;

    private final List<Consumer<Group.Change>> listeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<Group>> leadListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<Relation.Change>> relationListeners = new CopyOnWriteArrayList<>();
    /** Changes the listeners are not told of yet. */
    private final List<Runnable> news = new ArrayList<>();

    private final BackgroundWriter<SavedGroups> writer;
    private volatile BiConsumer<String, Throwable> listenerErrors = (message, cause) -> {};

    private final Set<UUID> online = new HashSet<>();
    /** The group each player's commands and Group tab act on, by id, where they chose one. */
    private final Map<UUID, String> selections = new HashMap<>();
    /** By group id: how many other members were near each member when last looked at. */
    private final Map<String, Map<UUID, Integer>> nearbyCounts = new HashMap<>();
    // While a shared signal is being passed on, the main group of whoever caused it; the copies are not shared again.
    private final ThreadLocal<String> echoing = new ThreadLocal<>();
    private volatile Leveling leveling = Leveling.DEFAULT;
    private volatile List<Contribution> loners = List.of();
    private volatile net.ofatech.helixcore.application.progress.ProgressService.ExperienceSignalListener echo =
            (player, signal, amount, experience) -> {};
    private volatile GroupLimits limits = GroupLimits.DEFAULT;
    private volatile WarRules warRules = WarRules.DEFAULT;
    private volatile BiConsumer<PlayerId, String> waitingTeller = (player, text) -> {};
    private volatile BiConsumer<PlayerId, String> refusedTeller = (player, text) -> {};
    private volatile BiFunction<PlayerId, Text, String> words = (player, text) -> text.fallbackText();
    /** The wars whose fighting was told of, by id. */
    private Set<String> fighting;
    /** Players with no main group for now, and those in no group whose daily limit still runs. */
    private final Map<UUID, Waiting> waiting = new HashMap<>();

    /** Groups without proximity, for tests and simple setups. */
    public GroupService(Tables tables, GroupStore store, PowersApi powers) {
        this(tables, store, powers, (center, others, radius) -> Set.of(), Clock.systemUTC());
    }

    private final Map<String, UUID> lastOwners = new HashMap<>();
    private final Map<String, UUID> endedLeaders = new HashMap<>();
    private volatile Map<String, UUID> savedEndedLeaders;
    private IndividualStore individuals;
    private volatile Supplier<Boolean> contractsReadable = () -> true;
    private UnaryOperator<String> sideRule = this::factionSide;
    private BiFunction<String, String, Optional<Error>> warBar = (groupId, otherGroupId) -> Optional.empty();
    private Function<List<Set<String>>, Optional<Error>> joinBar = together -> Optional.empty();
    /** What loading left out, until there is somewhere to say it. */
    private List<String> leftOut;

    private boolean warBarSet;
    private boolean joinBarSet;
    // Factions of which no group is left, and their relationships: kept in the file for a repair.
    private final List<Faction> stranded = new ArrayList<>();
    private final List<Relation> strandedRelations = new ArrayList<>();

    /**
     * @param store where groups are kept between server runs; read once, here
     * @param powers where perks give what they give
     * @param nearby who is near whom, for perks and shared signals
     * @param clock the time
     */
    public GroupService(Tables tables, GroupStore store, PowersApi powers, Nearby nearby, Clock clock) {
        types = new Entries<>(tables, "group-types", "Types of group");
        perks = new Entries<>(tables, "group-perks", "Group perks");
        this.store = store;
        this.powers = powers;
        this.nearby = nearby;
        this.clock = clock;
        types.put("helixcore", Entries.BUILT_IN, Group.Type.PARTY.id(), Group.Type.PARTY);
        // A group from before groups had an age starts ageing now.
        long loaded = clock.instant().getEpochSecond();
        SavedGroups saved = store.load();
        endedLeaders.putAll(saved.endedLeaders());
        savedEndedLeaders = saved.endedLeaders();
        writer = new BackgroundWriter<>(
                "groups",
                state -> {
                    store.save(state);
                    if (!store.kept()) {
                        return false;
                    }
                    savedEndedLeaders = state.endedLeaders();
                    return true;
                },
                store::writable,
                state -> state.groups().stream().map(Group::id).collect(Collectors.toSet()),
                saved);
        saved.groups().forEach(group -> groups.put(group.id(), group.founded() > 0 ? group : group.foundedAt(loaded)));
        Factions.Loaded factionsLoaded = factions.load(saved.factions());
        leftOut = factionsLoaded.said();
        Map<String, String> heirs = factionsLoaded.heirs();
        stranded.addAll(factionsLoaded.stranded());
        stranded.forEach(faction -> saved.relations().stream()
                .filter(relation -> relation.has(faction.id()))
                .forEach(strandedRelations::add));
        relations = new Relations(saved.relations().stream()
                .filter(relation -> (isSide(relation.first()) || heirs.containsKey(relation.first()))
                        && (isSide(relation.second()) || heirs.containsKey(relation.second())))
                .toList());
        // A war whose warning ended while the server was off is not news.
        waiting.putAll(saved.waiting());
        // Which wars a damaged entry waited for cannot be told, so it waits for all there are.
        Set<String> every = Stream.concat(
                        Stream.concat(relations.all().stream(), strandedRelations.stream())
                                .filter(relation -> relation.kind() == Relation.Kind.WAR)
                                .map(Relation::id),
                        store.heldWars().values().stream().flatMap(Set::stream))
                .collect(Collectors.toSet());
        store.unreadWaiting().forEach(player -> waiting.put(player, new Waiting(every, 0)));
        fighting = wars().stream()
                .filter(war -> war.fighting(loaded))
                .map(Relation::id)
                .collect(Collectors.toSet());
        heirs.forEach(this::factionEnded);
        settleWaiting();
        // Nobody is listening yet.
        news.clear();
        // A save changed by hand, or cut off between two groups, can leave a player with no main group or several.
        groups.values().stream()
                .flatMap(group -> group.members().stream())
                .filter(member -> !waiting.containsKey(member))
                .collect(Collectors.toSet())
                .forEach(this::settleMain);
    }

    /**
     * @param next what the admins allow; until this is called {@link GroupLimits#DEFAULT} applies
     */
    public void limits(GroupLimits next) {
        limits = Guard.notNull(next, "limits");
        types.values().forEach(next::added);
    }

    /**
     * @param echo fires a signal for a player, so shared signals reach the members near whoever earned them
     */
    public void echo(Echo echo) {
        this.echo = (player, signal, amount, experience) -> echo.fire(player, signal, amount);
    }

    public void follow(net.ofatech.helixcore.application.progress.ProgressService progress) {
        progress.onSignalWithExperience(this::onSignal);
        // Counted only: a copy counts for quests and experience, but other mods must not hear it as done.
        echo = progress::count;
    }

    @Override
    public Subscription register(String modId, int priority, Group.Type type) {
        Subscription added =
                types.put(modId, priority, Guard.notNull(type, "type").id(), type);
        limit(type.id());
        return () -> {
            added.close();
            limit(type.id());
        };
    }

    @Override
    public Subscription register(String modId, int priority, Group.Perk perk) {
        return perks.put(modId, priority, Guard.notNull(perk, "perk").id(), perk);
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
     * shared signal on to the members of all their groups near them, and to those of partners that share signals. A
     * copy passed on earns experience only when it reaches someone with the same main group.
     */
    public void onSignal(PlayerId player, String signal, int amount) {
        onSignal(player, signal, amount, true);
    }

    private void onSignal(PlayerId player, String signal, int amount, boolean experience) {
        if (amount < 1) {
            return;
        }
        Double radius = shared.get(signal);
        String cause = echoing.get();
        Set<UUID> others = Set.of();
        String mainId;
        try (var _ = Later.hold()) {
            synchronized (this) {
                Group group = mainOf(player.value());
                // Who waits out a war has no main group, but still shares with the members of their groups.
                mainId = mainId(player);
                Long xp = rewards.get(signal);
                if (experience && group != null && xp != null && (cause == null || cause.equals(mainId))) {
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
                    Set<String> partners = partners(sideId(mainId), Relation.Benefit.SIGNALS);
                    online.stream()
                            .filter(member -> partners.contains(side(member)))
                            .forEach(others::add);
                    others.remove(player.value());
                }
            }
        }
        if (others.isEmpty()) {
            return;
        }
        // Outside the lock: asking who is near waits for the world, and each copy comes back in here.
        Set<UUID> near = nearby.near(player.value(), others, radius);
        echoing.set(mainId);
        try {
            near.forEach(member -> echo.heard(PlayerId.of(member), signal, amount, experience));
        } finally {
            echoing.remove();
        }
    }

    @Override
    public Result<Group> create(PlayerId owner, String name) {
        return create(owner, Group.Type.PARTY.id(), name);
    }

    @Override
    public Result<Group> create(PlayerId owner, String typeId, String name) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Group.Type type = typeId == null ? null : types.get(typeId);
                if (type == null) {
                    return Result.failure(Error.notFound(
                            "Group.UnknownType",
                            Text.key("helixcore.refusal.group_unknown_type", "There is no kind of group {kind}.")
                                    .with("kind", typeId)));
                }
                Optional<Error> full = limitReached(typeId, type, owner.value());
                if (full.isPresent()) {
                    return Result.failure(full.get());
                }
                String trimmed = name == null ? "" : name.trim();
                if (trimmed.length() < 2 || trimmed.length() > 24) {
                    return Result.failure(Error.validation(
                            "Group.BadName",
                            Text.key("helixcore.refusal.group_bad_name", "A group's name has 2 to 24 characters.")));
                }
                if (factions.named(trimmed)) {
                    return Result.failure(Error.conflict(
                            "Group.NameTaken",
                            Text.key("helixcore.refusal.group_name_taken", "A faction is already called that.")));
                }
                Group group = new Group(UUID.randomUUID().toString(), trimmed, type, owner.value(), now());
                entered(group, owner.value());
                return Result.success(groups.get(group.id()));
            }
        }
    }

    @Override
    public synchronized Result<Group> invite(PlayerId owner, PlayerId invited) {
        return invite(owner, mainId(owner), invited);
    }

    @Override
    public synchronized Result<Group> invite(PlayerId owner, String groupId, PlayerId invited) {
        Result<Group> owned = allowed(owner, groupId, Group.Permission.INVITE);
        if (!owned.isSuccess()) {
            return owned;
        }
        // Not the limit: it would tell the inviter of groups that are hidden from them.
        Result<Group> room = room(owned.value(), invited.value(), false);
        if (room.isSuccess()) {
            ask(invitations, invited, groupId);
        }
        return room;
    }

    @Override
    public Result<Group> accept(PlayerId invited) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                List<String> open = open(invitations, invited);
                return accept(invited, open.isEmpty() ? "" : open.getLast());
            }
        }
    }

    @Override
    public Result<Group> accept(PlayerId invited, String groupId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!open(invitations, invited).contains(groupId)) {
                    return Result.failure(Error.notFound(
                            "Group.NoInvitation",
                            Text.key("helixcore.refusal.group_no_invitation", "You have no invitation to a group.")));
                }
                Group group = groups.get(groupId);
                Result<Group> room = room(group, invited.value(), true);
                if (!room.isSuccess()) {
                    return room;
                }
                // Full through members they cannot see.
                return full(group) ? Result.failure(refusedNow(group)) : Result.success(join(group, invited.value()));
            }
        }
    }

    @Override
    public synchronized List<Group> invitations(PlayerId player) {
        return open(invitations, player).stream().map(groups::get).toList();
    }

    @Override
    public synchronized Result<Group> request(PlayerId player, PlayerId member) {
        Group group = mainOf(member.value());
        return group == null
                ? Result.failure(Error.notFound(
                        "Group.NotInOne",
                        Text.key("helixcore.refusal.group_not_in_one", "That player has no main group.")))
                : request(player, group.id());
    }

    @Override
    public synchronized Result<Group> request(PlayerId player, String groupId) {
        Group group = groups.get(groupId);
        if (group == null) {
            return Result.failure(noSuchGroup());
        }
        if (!group.open()) {
            return Result.failure(Error.forbidden(
                    "Group.Closed",
                    Text.key("helixcore.refusal.group_closed", "{group} takes no requests to join.")
                            .with("group", group.name())));
        }
        Result<Group> room = room(group, player.value(), true);
        if (room.isSuccess()) {
            ask(requests, player, groupId);
        }
        return room;
    }

    @Override
    public synchronized List<PlayerId> requests(PlayerId owner, String groupId) {
        if (!may(owner, groupId, Group.Permission.ANSWER)) {
            return List.of();
        }
        return List.copyOf(requests.keySet()).stream()
                .map(PlayerId::of)
                .filter(player -> open(requests, player).contains(groupId))
                .toList();
    }

    @Override
    public Result<Group> answer(PlayerId owner, PlayerId requester, boolean approve) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return answer(owner, mainId(owner), requester, approve);
            }
        }
    }

    @Override
    public Result<Group> answer(PlayerId owner, String groupId, PlayerId requester, boolean approve) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Result<Group> owned = allowed(owner, groupId, Group.Permission.ANSWER);
                if (!owned.isSuccess()) {
                    return owned;
                }
                if (!open(requests, requester).contains(groupId)) {
                    return Result.failure(Error.notFound(
                            "Group.NoInvitation",
                            Text.key("helixcore.refusal.group_no_request", "That player has not asked to join.")));
                }
                if (!approve) {
                    requests.get(requester.value()).remove(groupId);
                    return owned;
                }
                Result<Group> room = room(owned.value(), requester.value(), false);
                // A request for a full group waits: it can be approved once there is room.
                if (room.isSuccess() || !room.error().code().equals("Group.Full")) {
                    requests.get(requester.value()).remove(groupId);
                }
                if (!room.isSuccess()) {
                    return room;
                }
                Optional<Error> full = limitReached(owned.value().type(), type(owned.value()), requester.value());
                if (full.isPresent()) {
                    String why = words.apply(
                                    requester,
                                    Text.key("helixcore.refusal.group_join_failed", "You could not join {group}.")
                                            .with("group", owned.value().name()))
                            + " " + words.apply(requester, full.get().message());
                    if (online.contains(requester.value())) {
                        news.add(() -> hear(List.of(told -> refusedTeller.accept(requester, told)), why));
                        tell();
                    }
                    return owned;
                }
                return Result.success(join(owned.value(), requester.value()));
            }
        }
    }

    // Opens an invitation or a request; one made again counts as the newest.
    private void ask(Map<UUID, Map<String, Long>> pending, PlayerId player, String groupId) {
        Map<String, Long> open = pending.computeIfAbsent(player.value(), id -> new LinkedHashMap<>());
        open.remove(groupId);
        open.put(groupId, now() + INVITE_SECONDS);
    }

    // The groups a player's invitations or requests are still open for, the oldest first.
    private List<String> open(Map<UUID, Map<String, Long>> pending, PlayerId player) {
        Map<String, Long> open = pending.get(player.value());
        if (open == null) {
            return List.of();
        }
        open.entrySet().removeIf(entry -> entry.getValue() < now() || !groups.containsKey(entry.getKey()));
        return List.copyOf(open.keySet());
    }

    @Override
    public synchronized Result<Group> open(PlayerId owner, boolean open) {
        return open(owner, mainId(owner), open);
    }

    @Override
    public synchronized Result<Group> open(PlayerId owner, String groupId, boolean open) {
        return allowed(owner, groupId, Group.Permission.EDIT).map(group -> put(group.withOpen(open)));
    }

    @Override
    public void leave(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                leave(player, mainId(player));
            }
        }
    }

    @Override
    public Result<Group> leave(PlayerId player, String groupId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!isIn(player, groupId)) {
                    return Result.failure(notIn());
                }
                Group group = groups.get(groupId);
                Group next = group.withoutMember(player.value());
                // Only the member that would end the group is refused while a gear move is open.
                if (next.members().isEmpty() && groupHasOpenGearMove(group.id())) {
                    return creatureMoving();
                }
                return remove(group, player.value());
            }
        }
    }

    @Override
    public Result<Group> kick(PlayerId owner, PlayerId member, Duration ban) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return kick(owner, mainId(owner), member, ban);
            }
        }
    }

    @Override
    public Result<Group> kick(PlayerId owner, String groupId, PlayerId member, Duration ban) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Result<Group> owned = below(owner, groupId, member, Group.Permission.KICK);
                if (!owned.isSuccess()) {
                    return owned;
                }
                Group group = owned.value();
                if (ban != null && !ban.isZero() && !ban.isNegative()) {
                    group = put(group.withBan(member.value(), now() + ban.toSeconds()));
                }
                return remove(group, member.value());
            }
        }
    }

    @Override
    public Result<Group> transfer(PlayerId owner, PlayerId member) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return transfer(owner, mainId(owner), member);
            }
        }
    }

    @Override
    public Result<Group> transfer(PlayerId owner, String groupId, PlayerId member) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return member(owned(owner, groupId), owner, member).map(group -> {
                    Group next = put(group.withOwner(member.value(), type(group), now()));
                    sync(next);
                    news.add(() -> hear(leadListeners, next));
                    tell();
                    return next;
                });
            }
        }
    }

    @Override
    public Result<Group> promote(PlayerId owner, PlayerId member, boolean up) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return promote(owner, mainId(owner), member, up);
            }
        }
    }

    @Override
    public Result<Group> promote(PlayerId owner, String groupId, PlayerId member, boolean up) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Result<Group> owned = below(owner, groupId, member, Group.Permission.RANKS);
                if (!owned.isSuccess()) {
                    return owned;
                }
                Group.Type rules = type(owned.value());
                int height = rules.height(owned.value().ranks().get(member.value())) + (up ? 1 : -1);
                // The top rank is the owner's alone, and nobody else gives a rank as high as their own.
                if (height < 0 || height >= height(owned.value(), owner)) {
                    return Result.failure(Error.conflict(
                            "Group.NoSuchRank",
                            Text.key("helixcore.refusal.group_no_such_rank", "There is no rank to move them to.")));
                }
                Group next =
                        put(owned.value().withRank(member.value(), rules.ranks().get(height)));
                sync(next);
                return Result.success(next);
            }
        }
    }

    @Override
    public Result<Group> disband(PlayerId owner) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return disband(owner, mainId(owner));
            }
        }
    }

    @Override
    public Result<Group> disband(PlayerId owner, String groupId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Result<Group> owned = owned(owner, groupId);
                if (!owned.isSuccess()) {
                    return owned;
                }
                Group group = owned.value();
                // Never hold the group lock and the SummonService lock at once: this check reads contracts.moves()
                // (volatile) and the creature records through IndividualStore.find, neither of which takes the
                // SummonService lock, so it cannot deadlock with a gear move in progress.
                if (groupHasOpenGearMove(group.id())) {
                    return creatureMoving();
                }
                Set<String> wars = end(group);
                group.members().forEach(member -> left(group, member, wars));
                settleWaiting();
                save();
                group.members().forEach(this::refresh);
                tell();
                return Result.success(group);
            }
        }
    }

    private boolean isSide(String id) {
        return groups.containsKey(id)
                || factions.all().stream().anyMatch(faction -> faction.id().equals(id));
    }

    // A group is no more: nothing points to it afterwards.
    // Returns the wars its members still wait for: those of its faction, which go on without it.
    private Set<String> end(Group group) {
        lastOwners.put(group.id(), group.owner());
        endedLeaders.put(group.id(), group.owner());
        Optional<Faction> faction = factions.of(group.id());
        groups.remove(group.id());
        nearbyCounts.remove(group.id());
        factions.dropped(group.id());
        relations.of(group.id()).forEach(relation -> changed(Relation.Step.ENDED, relation));
        relations.drop(group.id());
        return faction.flatMap(before -> before.joined().keySet().stream()
                        .filter(id -> !id.equals(group.id()))
                        .findFirst())
                .map(this::warsOf)
                .orElseGet(Set::of);
    }

    @Override
    public synchronized Result<Group> ally(PlayerId owner, PlayerId otherOwner) {
        Result<Group> theirs = allowed(otherOwner, mainId(otherOwner), Group.Permission.RELATIONS);
        return theirs.isSuccess() ? ally(owner, mainId(owner), theirs.value().id()) : theirs;
    }

    @Override
    public synchronized Result<Group> ally(PlayerId owner, String groupId, String otherGroupId) {
        Result<Relation.Offer> offer = offer(owner, groupId, otherGroupId, Relation.Kind.ALLY);
        return offer.isSuccess() ? Result.success(groups.get(otherGroupId)) : Result.failure(offer.error());
    }

    @Override
    public synchronized List<Relation> relations(String groupId) {
        return relations.of(sideId(groupId));
    }

    /**
     * @param bar why a group's side may not declare war on another group's side, asked under this service's lock
     */
    public synchronized void warBar(BiFunction<String, String, Optional<Error>> bar) {
        if (warBarSet) {
            throw new IllegalStateException("The contracts set this rule already");
        }
        warBarSet = true;
        warBar = Guard.notNull(bar, "bar");
    }

    /**
     * @param bar why groups may not end up in one faction, given the two parts that would come together: the groups
     *     already in it, and the ones joining; asked under this service's lock
     */
    public synchronized void joinBar(Function<List<Set<String>>, Optional<Error>> bar) {
        if (joinBarSet) {
            throw new IllegalStateException("The contracts set this rule already");
        }
        joinBarSet = true;
        joinBar = Guard.notNull(bar, "bar");
    }

    /** Lets gear moves on this group's creatures block the end of the group; read without the SummonService lock. */
    public void openGearMove(Predicate<String> check) {
        openGearMove = Guard.notNull(check, "check");
    }

    /** Lets the clean-up read creature records, including released ones whose gear still waits. */
    public void creatureRecords(IndividualStore store) {
        individuals = Guard.notNull(store, "store");
    }

    /** Says whether the contracts could be read in full, so the clean-up may drop entries. */
    public void contractsReadable(Supplier<Boolean> readable) {
        contractsReadable = Guard.notNull(readable, "readable");
    }

    private boolean groupHasOpenGearMove(String groupId) {
        return openGearMove != null && openGearMove.test(groupId);
    }

    Optional<Error> joinBarred(Set<String> there, Set<String> coming) {
        return joinBar.apply(List.of(there, coming));
    }

    synchronized boolean atWar(String groupId) {
        return !warsOf(groupId).isEmpty();
    }

    /** A group's own relationships and offers end as it joins a faction. The caller saves and tells. */
    void endOwnRelations(String groupId) {
        relations.of(groupId).forEach(relation -> changed(Relation.Step.ENDED, relation));
        relations.drop(groupId);
    }

    /**
     * A faction is over: its last group takes over its wars and relationships, and without one they end. The caller
     * saves and tells.
     */
    void factionEnded(String factionId, String heir) {
        if (heir.isEmpty()) {
            relations.of(factionId).forEach(relation -> changed(Relation.Step.ENDED, relation));
            relations.drop(factionId);
            return;
        }
        Map<String, String> renamed = relations.rename(factionId, heir);
        waiting.replaceAll((player, waits) -> new Waiting(
                waits.wars().stream().map(war -> renamed.getOrDefault(war, war)).collect(Collectors.toSet()),
                waits.chosenAt()));
        fighting = fighting.stream().map(war -> renamed.getOrDefault(war, war)).collect(Collectors.toSet());
    }

    public net.ofatech.helixcore.api.FactionsApi factions() {
        return factions;
    }

    /** Whether a group or a faction is called that, whatever the capitals. */
    synchronized boolean nameTaken(String name) {
        return factions.named(name)
                || groups.values().stream().anyMatch(group -> group.name().equalsIgnoreCase(name));
    }

    /** @return why nothing new can be started with these, when one's saved faction cannot be read */
    public Optional<Error> damaged(String... groupIds) {
        return Arrays.stream(groupIds).anyMatch(store::heldBack)
                ? Optional.of(Error.conflict(
                        "Faction.Damaged",
                        Text.key(
                                "helixcore.refusal.faction_damaged",
                                "A group's saved faction cannot be read; an admin must repair it first.")))
                : Optional.empty();
    }

    /** @return why no war can be declared and no faction joined, while a saved war cannot be told apart */
    Optional<Error> warsUnread() {
        return store.warsUnread()
                ? Optional.of(Error.conflict(
                        "Group.WarsUnread",
                        Text.key(
                                "helixcore.refusal.wars_unread",
                                "A saved war cannot be read; an admin must repair it first.")))
                : Optional.empty();
    }

    /** Saves a change to the factions and then tells of it. */
    void changedFactions() {
        save();
        tell();
    }

    /** Something listeners hear at the next {@link #tell}. */
    void later(Runnable change) {
        news.add(change);
    }

    @Override
    public String sideId(String groupId) {
        return sideRule.apply(groupId);
    }

    private String factionSide(String groupId) {
        return factions.of(groupId).map(Faction::id).orElse(groupId);
    }

    // Tests put groups on one side without a faction.
    synchronized void sideRule(UnaryOperator<String> rule) {
        sideRule = rule;
    }

    /** What that side is called; empty when there is none. */
    public synchronized String sideName(String sideId) {
        Group group = groups.get(sideId);
        return group != null
                ? group.name()
                : factions.all().stream()
                        .filter(faction -> faction.id().equals(sideId))
                        .map(Faction::name)
                        .findFirst()
                        .orElse("");
    }

    /** The groups on a side. */
    public synchronized List<Group> groupsOf(String sideId) {
        return groups.values().stream()
                .filter(group -> sideId(group.id()).equals(sideId))
                .toList();
    }

    /** The relationship between the sides of two groups. */
    public synchronized Optional<Relation> between(String groupId, String otherGroupId) {
        return relations.between(sideId(groupId), sideId(otherGroupId));
    }

    @Override
    public synchronized Result<Relation.Offer> offer(
            PlayerId player, String groupId, String otherGroupId, Relation.Kind kind) {
        if (kind != Relation.Kind.PARTNER && kind != Relation.Kind.ALLY) {
            return Result.failure(Error.validation(
                    "Group.NotOffered",
                    Text.key(
                            "helixcore.refusal.group_not_offered",
                            "Only a partnership or an alliance can be offered.")));
        }
        Result<Group> theirs = other(player, groupId, otherGroupId);
        if (!theirs.isSuccess()) {
            return Result.failure(theirs.error());
        }
        if (between(groupId, otherGroupId, Relation.Kind.WAR).isPresent()) {
            return Result.failure(atWar());
        }
        boolean holds = between(groupId, otherGroupId, kind).isPresent();
        if (!holds && relations.offer(sideId(groupId), sideId(otherGroupId), kind)) {
            make(new Relation(sideId(groupId), sideId(otherGroupId), kind, now()));
            holds = true;
        }
        return Result.success(new Relation.Offer(groupId, otherGroupId, kind, holds));
    }

    @Override
    public synchronized List<Relation.Offer> offers(PlayerId player, String groupId) {
        return may(player, groupId, Group.Permission.RELATIONS) ? relations.offersTo(sideId(groupId)) : List.of();
    }

    @Override
    public synchronized Result<Relation> rival(PlayerId player, String groupId, String otherGroupId) {
        Result<Group> theirs = other(player, groupId, otherGroupId);
        if (!theirs.isSuccess()) {
            return Result.failure(theirs.error());
        }
        if (between(groupId, otherGroupId, Relation.Kind.WAR).isPresent()) {
            return Result.failure(atWar());
        }
        return Result.success(between(groupId, otherGroupId, Relation.Kind.RIVAL)
                .orElseGet(() -> make(new Relation(
                        sideId(groupId),
                        sideId(otherGroupId),
                        Relation.Kind.RIVAL,
                        now(),
                        sideId(groupId),
                        0,
                        Map.of()))));
    }

    @Override
    public Result<Relation> end(PlayerId player, String groupId, String otherGroupId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Result<Group> theirs = other(player, groupId, otherGroupId);
                if (!theirs.isSuccess()) {
                    return Result.failure(theirs.error());
                }
                Optional<Relation> now = between(groupId, otherGroupId);
                if (now.isEmpty()) {
                    return Result.failure(noRelation());
                }
                if (now.get().kind() == Relation.Kind.WAR) {
                    return Result.failure(atWar());
                }
                if (now.get().kind() == Relation.Kind.RIVAL && !now.get().by().equals(sideId(groupId))) {
                    return Result.failure(Error.forbidden(
                            "Group.NotYours",
                            Text.key(
                                    "helixcore.refusal.group_not_yours",
                                    "Only the group that declared the rivalry can end it.")));
                }
                unmake(now.get());
                return Result.success(now.get());
            }
        }
    }

    @Override
    public synchronized Result<Relation> benefits(
            PlayerId player, String groupId, String otherGroupId, Set<Relation.Benefit> ticked) {
        Result<Group> theirs = other(player, groupId, otherGroupId);
        if (!theirs.isSuccess()) {
            return Result.failure(theirs.error());
        }
        Optional<Relation> partners = between(groupId, otherGroupId, Relation.Kind.PARTNER);
        if (partners.isEmpty()) {
            return Result.failure(noRelation());
        }
        Relation next = partners.get().withBenefits(sideId(groupId), ticked);
        relations.set(next);
        save();
        return Result.success(next);
    }

    @Override
    public synchronized Set<UUID> partnersOnline(PlayerId player, String groupId) {
        if (!isIn(player, groupId)) {
            return Set.of();
        }
        Set<UUID> members = new HashSet<>();
        partners(sideId(groupId), Relation.Benefit.ONLINE).stream()
                .flatMap(partner -> groupsOf(partner).stream())
                .forEach(partner -> partner.members().stream()
                        .filter(member -> partner.shows(member, player.value()))
                        .forEach(members::add));
        members.remove(player.value());
        members.retainAll(online);
        return members;
    }

    @Override
    public void onRelation(Consumer<Relation.Change> listener) {
        relationListeners.add(Guard.notNull(listener, "listener"));
    }

    /**
     * @param next what the admins allow; until this is called {@link WarRules#DEFAULT} applies
     */
    public void wars(WarRules next) {
        warRules = Guard.notNull(next, "warRules");
    }

    /**
     * @return the other group, if the player could declare war on it now
     */
    synchronized Result<Group> mayDeclare(PlayerId player, String groupId, String otherGroupId) {
        Result<Group> theirs = other(player, groupId, otherGroupId);
        if (!theirs.isSuccess()) {
            return theirs;
        }
        Optional<Error> unread = warsUnread();
        if (unread.isPresent()) {
            return Result.failure(unread.get());
        }
        if (!warRules.allowed()
                || !type(groups.get(groupId)).war()
                || !type(theirs.value()).war()) {
            return Result.failure(Error.validation(
                    "Group.NoWar", Text.key("helixcore.refusal.group_no_war", "These groups cannot go to war.")));
        }
        if (between(groupId, otherGroupId, Relation.Kind.WAR).isPresent()) {
            return Result.failure(atWar());
        }
        Optional<Error> barred = warBar.apply(groupId, otherGroupId);
        if (barred.isPresent()) {
            return Result.failure(barred.get());
        }
        int most = warRules.declaredAtOnce();
        long declared =
                wars().stream().filter(war -> war.by().equals(sideId(groupId))).count();
        if (most > 0 && declared >= most) {
            return Result.failure(Error.validation(
                    "Group.TooManyWars",
                    Text.key(
                            "helixcore.refusal.group_too_many_wars",
                            "Your group cannot declare another war at the same time.")));
        }
        return theirs;
    }

    /**
     * @param second a second since 1970
     * @return the hours until then, rounded up; 0 once it has come
     */
    public long hoursUntil(long second) {
        return Math.max(0, Math.ceilDiv(second - now(), 3600L));
    }

    /** The members of a group who are online. */
    public synchronized Set<UUID> onlineIn(String groupId) {
        Group group = groups.get(groupId);
        Set<UUID> members = new HashSet<>(group == null ? Set.of() : group.members());
        members.retainAll(online);
        return members;
    }

    /** How many hours after a declaration the fighting starts. */
    int warningHours() {
        return warRules.warningHours();
    }

    @Override
    public synchronized Result<Relation> war(PlayerId player, String groupId, String otherGroupId) {
        Result<Group> theirs = mayDeclare(player, groupId, otherGroupId);
        if (!theirs.isSuccess()) {
            return Result.failure(theirs.error());
        }
        long now = now();
        long fightsFrom = now + Duration.ofHours(warRules.warningHours()).toSeconds();
        return Result.success(make(new Relation(
                sideId(groupId), sideId(otherGroupId), Relation.Kind.WAR, now, sideId(groupId), fightsFrom, Map.of())));
    }

    @Override
    public Result<Relation.Offer> peace(PlayerId player, String groupId, String otherGroupId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Result<Group> theirs = other(player, groupId, otherGroupId);
                if (!theirs.isSuccess()) {
                    return Result.failure(theirs.error());
                }
                Optional<Relation> war = between(groupId, otherGroupId, Relation.Kind.WAR);
                if (war.isEmpty()) {
                    return Result.failure(noRelation());
                }
                boolean agreed = relations.offer(sideId(groupId), sideId(otherGroupId), Relation.Kind.WAR);
                if (agreed) {
                    unmake(war.get());
                }
                return Result.success(new Relation.Offer(groupId, otherGroupId, Relation.Kind.WAR, agreed));
            }
        }
    }

    /**
     * Takes back whatever a group offered another.
     *
     * @return whether there was an offer
     */
    synchronized Result<String> ending(PlayerId player, String groupId, String otherGroupId, Relation.Kind only) {
        Result<Group> theirs = other(player, groupId, otherGroupId);
        if (!theirs.isSuccess()) {
            return Result.failure(theirs.error());
        }
        Optional<Relation> now = only == null ? between(groupId, otherGroupId) : between(groupId, otherGroupId, only);
        if (now.isPresent()) {
            boolean cannot = now.get().kind() == Relation.Kind.WAR
                    || now.get().kind() == Relation.Kind.RIVAL
                            && !now.get().by().equals(sideId(groupId));
            return Result.success(
                    cannot ? "" : now.get().kind() + " " + now.get().id());
        }
        String offered = relations.offersTo(sideId(otherGroupId)).stream()
                .filter(offer -> offer.from().equals(sideId(groupId)) && (only == null || offer.kind() == only))
                .map(offer -> offer.kind().name())
                .sorted()
                .collect(Collectors.joining(","));
        return Result.success(offered.isEmpty() ? "" : "OFFER " + offered);
    }

    synchronized Result<Boolean> withdraw(PlayerId player, String groupId, String otherGroupId) {
        Result<Group> theirs = other(player, groupId, otherGroupId);
        if (!theirs.isSuccess()) {
            return Result.failure(theirs.error());
        }
        boolean offered = relations.offersTo(sideId(otherGroupId)).stream()
                .anyMatch(offer -> offer.from().equals(sideId(groupId)));
        for (Relation.Kind kind : Relation.Kind.values()) {
            relations.takeBack(sideId(groupId), sideId(otherGroupId), kind);
        }
        return Result.success(offered);
    }

    @Override
    public synchronized List<Relation> wars() {
        return relations.all().stream()
                .filter(relation -> relation.kind() == Relation.Kind.WAR)
                .toList();
    }

    @Override
    public Result<Relation> endWarByAdmin(String relationId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Optional<Relation> war = wars().stream()
                        .filter(one -> one.id().equals(relationId))
                        .findFirst();
                war.ifPresent(this::unmake);
                return war.map(Result::success).orElseGet(() -> Result.failure(noRelation()));
            }
        }
    }

    // Ends the wars once they are switched off, and tells of each whose warning is over.
    private void tickWars() {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!warRules.allowed()) {
                    wars().forEach(this::unmake);
                }
                Set<String> now = new HashSet<>();
                for (Relation war : wars()) {
                    if (war.fighting(now())) {
                        now.add(war.id());
                        if (!fighting.contains(war.id())) {
                            changed(Relation.Step.FIGHTING, war);
                        }
                    }
                }
                fighting = now;
                if (settleWaiting()) {
                    save();
                }
                tell();
            }
        }
    }

    @Override
    public synchronized Optional<Waiting> waiting(PlayerId player) {
        return Optional.ofNullable(waiting.get(player.value()))
                .filter(entry -> !entry.wars().isEmpty());
    }

    // Gives a main group to everyone whose wars have all ended, and forgets what no longer matters.
    boolean settleWaiting() {
        Set<String> running = wars().stream().map(Relation::id).collect(Collectors.toSet());
        // A war that cannot be read is not over.
        store.heldWars().values().forEach(running::addAll);
        strandedRelations.forEach(relation -> running.add(relation.id()));
        boolean changed = false;
        for (Map.Entry<UUID, Waiting> entry : Map.copyOf(waiting).entrySet()) {
            UUID player = entry.getKey();
            Waiting before = entry.getValue();
            Set<String> wars = new HashSet<>(before.wars());
            if (!store.warsUnread()) {
                wars.retainAll(running);
            }
            List<Group> all = shownOf(player);
            if (mainOf(player) != null) {
                // Only a save changed by hand has both.
                waiting.remove(player);
            } else if (!wars.isEmpty() || (all.isEmpty() && now() - before.chosenAt() < DAY_SECONDS)) {
                waiting.put(player, new Waiting(wars, before.chosenAt()));
            } else {
                waiting.remove(player);
                all.stream().findFirst().ifPresent(next -> {
                    groups.put(next.id(), next.withMain(player, before.chosenAt()));
                    changed(Group.Change.Kind.MAIN, player, next.id());
                    refresh(player);
                });
            }
            changed |= !before.equals(waiting.get(player));
        }
        return changed;
    }

    // The wars that keep a player's main group as it is, by id.
    private Set<String> locks(UUID player) {
        Waiting waits = waiting.get(player);
        Set<String> wars = waits == null ? new HashSet<>() : new HashSet<>(waits.wars());
        allOf(player).forEach(group -> wars.addAll(warsOf(group.id())));
        return wars;
    }

    private Set<String> warsOf(String groupId) {
        Set<String> wars = relations(groupId).stream()
                .filter(relation -> relation.kind() == Relation.Kind.WAR)
                .map(Relation::id)
                .collect(Collectors.toCollection(HashSet::new));
        // Those against a side that cannot be read count too.
        wars.addAll(store.heldWars().getOrDefault(sideId(groupId), Set.of()));
        return wars;
    }

    // The groups that can become the main one without the player choosing it.
    private List<Group> shownOf(UUID member) {
        return allOf(member).stream()
                .filter(group -> !group.hidden().contains(member))
                .toList();
    }

    private void tellWhyWaiting(UUID player) {
        PlayerId id = PlayerId.of(player);
        waitingText(id)
                .filter(text -> online.contains(player))
                .ifPresent(text -> news.add(() -> hear(List.of(told -> waitingTeller.accept(id, told)), text)));
    }

    /**
     * @return why a player has no main group, which wars they wait for and what that costs them; empty for who does
     *     not wait for a war
     */
    public synchronized Optional<String> waitingText(PlayerId reader) {
        return waiting(reader).map(waits -> {
            List<String> wars = wars().stream()
                    .filter(war -> waits.wars().contains(war.id()))
                    .map(war -> Refusals.said(
                            reader,
                            Text.key("helixcore.diplomacy.against", "{name} against {other}")
                                    .with("name", sideName(war.by()), "other", sideName(war.other(war.by())))))
                    .collect(Collectors.toCollection(ArrayList::new));
            if (wars.size() < waits.wars().size()) {
                wars.add(Refusals.said(
                        reader,
                        Text.key(
                                "helixcore.diplomacy.unreadable_war",
                                "one that cannot be read until an admin repairs the groups")));
            }
            return wars.size() == 1
                    ? Refusals.said(
                            reader,
                            Text.key(
                                            "helixcore.diplomacy.lost_main_one",
                                            "You lost your main group during a war. You get a new one when this war ends: {list}. Until then your group bonuses are paused.")
                                    .with("list", String.join(", ", wars)))
                    : Refusals.said(
                            reader,
                            Text.key(
                                            "helixcore.diplomacy.lost_main_many",
                                            "You lost your main group during a war. You get a new one when these wars end: {list}. Until then your group bonuses are paused.")
                                    .with("list", String.join(", ", wars)));
        });
    }

    /**
     * @param teller is given a player who is online and their {@link #waitingText}, when they lose their main group
     *     to a war and each time they join while they wait
     */
    public void tellWaiting(BiConsumer<PlayerId, String> teller) {
        waitingTeller = Guard.notNull(teller, "teller");
    }

    @Override
    public Damaged damaged() {
        // No lock: the store works these out as it loads, and answers while it writes.
        return new Damaged(
                store.damagedGroups(),
                store.heldFactions(),
                store.namelessWaiting(),
                store.nameless(),
                store.setAside(),
                store.warsUnread());
    }

    @Override
    public Result<Group> hide(PlayerId player, String groupId, boolean hidden) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!isIn(player, groupId)) {
                    return Result.failure(notIn());
                }
                Group group = groups.get(groupId);
                if (hidden && !type(group).secret()) {
                    return Result.failure(Error.validation(
                            "Group.NotSecret",
                            Text.key(
                                            "helixcore.refusal.group_not_secret",
                                            "Nobody can hide being in a group like {group}.")
                                    .with("group", group.name())));
                }
                if (hidden && group.owner().equals(player.value())) {
                    return Result.failure(Error.conflict(
                            "Group.OwnerShows",
                            Text.key("helixcore.refusal.group_owner_shows", "Who leads a group is never hidden.")));
                }
                if (hidden && group.mains().containsKey(player.value())) {
                    return Result.failure(Error.conflict(
                            "Group.MainShows",
                            Text.key("helixcore.refusal.group_main_shows", "Your main group cannot be hidden.")));
                }
                Group next = put(group.withHidden(player.value(), hidden));
                sync(next);
                return Result.success(next);
            }
        }
    }

    @Override
    public synchronized List<Group> visible(PlayerId viewer, PlayerId subject) {
        return allOf(subject.value()).stream()
                .filter(group -> group.shows(subject.value(), viewer.value()))
                .toList();
    }

    /**
     * @param translator says a refusal in a player's language
     */
    public void words(BiFunction<PlayerId, Text, String> translator) {
        words = Guard.notNull(translator, "translator");
    }

    /**
     * @param teller is given a player who is online and why an approval of their request did not make them a member
     */
    public void tellRefused(BiConsumer<PlayerId, String> teller) {
        refusedTeller = Guard.notNull(teller, "teller");
    }

    @Override
    public synchronized HarmRule harm(PlayerId attacker, PlayerId target) {
        if (attacker.equals(target)) {
            return HarmRule.SERVER_RULES;
        }
        return harm(mainOf(attacker.value()), allOf(attacker.value()), target);
    }

    // The attacker is a player's groups, or the one group a creature belongs to.
    private HarmRule harm(Group mine, Collection<Group> all, PlayerId target) {
        boolean shared = all.stream()
                .anyMatch(group -> group.ranks().containsKey(target.value())
                        && !type(group).friendlyFire());
        return harm(mine, mainOf(target.value()), shared);
    }

    private HarmRule harm(Group mine, Group theirs, boolean shared) {
        Optional<Relation> sides = mine == null || theirs == null ? Optional.empty() : between(mine.id(), theirs.id());
        if (sides.isPresent() && sides.get().fighting(now())) {
            return HarmRule.WAR;
        }
        if (shared) {
            return HarmRule.SHARED_GROUP;
        }
        if (mine != null
                && theirs != null
                && factions.of(mine.id())
                        .filter(faction -> faction.joined().containsKey(theirs.id()))
                        .isPresent()
                && !type(mine).friendlyFire()
                && !type(theirs).friendlyFire()) {
            return HarmRule.SHARED_FACTION;
        }
        return sides.isPresent()
                        && sides.get().kind() == Relation.Kind.ALLY
                        && type(mine).alliesProtected()
                        && type(theirs).alliesProtected()
                ? HarmRule.ALLIED
                : HarmRule.SERVER_RULES;
    }

    @Override
    public boolean protectedFrom(PlayerId attacker, PlayerId target) {
        return spares(harm(attacker, target));
    }

    /** Whether a creature of this group does no harm to this player, as a member of the group would. */
    synchronized boolean protectedFromGroup(String groupId, PlayerId target) {
        Group group = groups.get(groupId);
        return group != null && spares(harm(group, List.of(group), target));
    }

    /** Whether a creature of this group is at war with this player: false while that cannot be told. */
    public synchronized boolean atWarWith(String groupId, PlayerId target) {
        Group group = groups.get(groupId);
        return group != null
                && !store.warsUnread()
                && !store.heldBack(groupId)
                && harm(group, List.of(group), target) == HarmRule.WAR;
    }

    /** Empty when the saves cannot say. An {@code otherId} of no group stands neutral. */
    public synchronized Optional<Standing> standing(String groupId, String otherId) {
        Group one = groups.get(groupId);
        if (one == null || store.warsUnread() || store.heldBack(groupId) || store.heldBack(otherId)) {
            return Optional.empty();
        }
        Group other = groups.get(otherId);
        Optional<Relation> sides = other == null ? Optional.empty() : between(groupId, otherId);
        if (sides.isPresent() && sides.get().kind() == Relation.Kind.WAR) {
            long wait = Math.max(0, sides.get().fightsFrom() - now());
            return Optional.of(new Standing(wait > 0 ? Standing.Kind.WAR_SOON : Standing.Kind.WAR, wait));
        }
        boolean allies = other != null && (one == other || spares(harm(one, other, false)));
        return Optional.of(new Standing(allies ? Standing.Kind.ALLY : Standing.Kind.NEUTRAL, 0));
    }

    /** {@link #protectedFromGroup} between two groups' creatures, neither of them a player. */
    synchronized boolean protectedBetweenGroups(String groupId, String otherId) {
        Group one = groups.get(groupId);
        Group other = groups.get(otherId);
        return one != null
                && other != null
                && spares(harm(
                        one, other, one.id().equals(other.id()) && !type(one).friendlyFire()));
    }

    private static boolean spares(HarmRule rule) {
        return rule == HarmRule.SHARED_GROUP || rule == HarmRule.SHARED_FACTION || rule == HarmRule.ALLIED;
    }

    // The other group, if the player may manage what theirs is to it.
    private Result<Group> other(PlayerId player, String groupId, String otherGroupId) {
        Result<Group> mine = allowed(player, groupId, Group.Permission.RELATIONS);
        if (!mine.isSuccess()) {
            return mine;
        }
        if (groupId.equals(otherGroupId)) {
            return Result.failure(notOwner());
        }
        if (factions.of(groupId)
                .filter(faction -> !faction.lead().equals(groupId))
                .isPresent()) {
            return Result.failure(Factions.notLead());
        }
        Group theirs = groups.get(otherGroupId);
        if (theirs == null) {
            return Result.failure(noSuchGroup());
        }
        Optional<Error> damaged = damaged(groupId, otherGroupId);
        if (damaged.isPresent()) {
            return Result.failure(damaged.get());
        }
        return sideId(groupId).equals(sideId(otherGroupId))
                ? Result.failure(Error.validation(
                        "Group.SameSide",
                        Text.key("helixcore.refusal.group_same_side", "Your groups are on the same side.")))
                : Result.success(theirs);
    }

    private Optional<Relation> between(String groupId, String otherGroupId, Relation.Kind kind) {
        return between(groupId, otherGroupId).filter(relation -> relation.kind() == kind);
    }

    // The partners of a side with which both share this.
    private Set<String> partners(String side, Relation.Benefit benefit) {
        return relations.of(side).stream()
                .filter(relation -> relation.kind() == Relation.Kind.PARTNER && relation.shares(benefit))
                .map(relation -> relation.other(side))
                .collect(Collectors.toSet());
    }

    // Whose side a player is on in relationships: their main group; blank, which is no side, when they have none.
    private String side(UUID member) {
        return sideId(mainId(PlayerId.of(member)));
    }

    private Relation make(Relation next) {
        relations.between(next.first(), next.second()).ifPresent(old -> changed(Relation.Step.ENDED, old));
        relations.set(next);
        relations.settleOffers(next);
        save();
        changed(Relation.Step.MADE, next);
        tell();
        return next;
    }

    private void unmake(Relation old) {
        relations.clear(old.first(), old.second());
        relations.settleOffers(old);
        changed(Relation.Step.ENDED, old);
        settleWaiting();
        save();
        tell();
    }

    /**
     * @return whether changes to groups are being saved
     */
    public boolean kept() {
        return store.kept();
    }

    /**
     * @return whether a group is certainly over; false for one that is only damaged in the save, when the groups
     *     could not be read, or while its end is not on disk yet, so a crash brings back nothing already paid out
     */
    public synchronized boolean gone(String groupId) {
        return !groups.containsKey(groupId) && !store.unread(groupId) && !writer.mayBeOnDisk(groupId);
    }

    /** Who led a group that is both gone and recorded as ended in the groups save. */
    public synchronized Optional<UUID> savedLastLeader(String groupId) {
        return gone(groupId) ? Optional.ofNullable(savedEndedLeaders.get(groupId)) : Optional.empty();
    }

    /** Who led a group that ended since the start, so what it was owed can still reach them. */
    public synchronized Optional<UUID> lastOwner(String groupId) {
        return Optional.ofNullable(lastOwners.get(groupId));
    }

    /** @return the groups whose last owner is still remembered */
    public synchronized Set<String> ended() {
        return Set.copyOf(lastOwners.keySet());
    }

    /** Called by the contracts once theirs are up to date. */
    public synchronized void forgetOwners(Set<String> groupIds) {
        groupIds.forEach(lastOwners::remove);
    }

    /**
     * Forgets the leader of each ended group that nothing waits on any more: no creature record of it holds gear and
     * no gear move for it is open. Nothing is forgotten when the records or the contracts were not read in full.
     */
    public void cleanUpEndedLeaders() {
        // Groups and open moves first: a group that ends, or a move that finishes, meanwhile is not misjudged.
        Set<String> ended;
        synchronized (this) {
            ended = endedLeaders.keySet().stream()
                    .filter(groupId -> !groupHasOpenGearMove(groupId))
                    .collect(Collectors.toSet());
        }
        if (ended.isEmpty() || individuals == null || !contractsReadable.get()) {
            return;
        }
        // Asked without the group lock: the store has its own.
        Optional<Set<String>> waiting = individuals.groupsWithGear();
        if (waiting.isEmpty()) {
            return;
        }
        ended.removeAll(waiting.get());
        synchronized (this) {
            if (endedLeaders.keySet().removeAll(ended)) {
                save();
            }
        }
    }

    @Override
    public Result<Group> unally(PlayerId owner, PlayerId otherOwner) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Group theirs = mainOf(otherOwner.value());
                return theirs == null ? Result.failure(notOwner()) : unally(owner, mainId(owner), theirs.id());
            }
        }
    }

    @Override
    public Result<Group> unally(PlayerId owner, String groupId, String otherGroupId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Result<Group> theirs = other(owner, groupId, otherGroupId);
                if (theirs.isSuccess()) {
                    relations.takeBack(sideId(groupId), sideId(otherGroupId), Relation.Kind.ALLY);
                    between(groupId, otherGroupId, Relation.Kind.ALLY).ifPresent(this::unmake);
                }
                return theirs;
            }
        }
    }

    @Override
    public void onChange(Consumer<Group.Change> listener) {
        listeners.add(Guard.notNull(listener, "listener"));
    }

    /**
     * Sets how other mods are told of changes; until this is called they are told on the thread that made the
     * change.
     *
     * @param executor runs one task at a time, in order
     * @param errors receives what a listener threw
     */
    public void announce(Executor executor, BiConsumer<String, Throwable> errors) {
        listenerErrors = Guard.notNull(errors, "errors");
        writer.announce(Guard.notNull(executor, "executor"), listenerErrors);
        leftOut.forEach(line -> errors.accept(line, null));
        leftOut = List.of();
    }

    /**
     * Writes the groups on a thread of their own from now on.
     *
     * @param thread runs one task at a time
     * @param retry the pause before a failed write is tried again
     */
    public void writeOn(Executor thread, Duration retry) {
        writer.on(Guard.notNull(thread, "thread"), Guard.notNull(retry, "retry"));
    }

    /**
     * For a server that stops: writes what is left, and every later change before the call that made it returns.
     *
     * @return whether everything was written within the limit
     */
    public boolean flush(Duration limit) {
        return writer.flush(limit);
    }

    /** Runs after a group gets a new lead, off the game's threads; contracts keep who to give its items to. */
    public void onHandOver(Runnable listener) {
        leadListeners.add(ignored -> listener.run());
    }

    // Tells the listeners what changed since the last time; called once everything is in place and saved.
    private void tell() {
        List<Runnable> changes = List.copyOf(news);
        news.clear();
        changes.forEach(writer::after);
    }

    private void changed(Group.Change.Kind kind, UUID player, String groupId) {
        news.add(() -> hear(listeners, new Group.Change(kind, player, groupId)));
    }

    private void changed(Relation.Step step, Relation relation) {
        news.add(() -> hear(relationListeners, new Relation.Change(step, relation)));
    }

    <T> void hear(List<Consumer<T>> all, T change) {
        for (Consumer<T> listener : all) {
            try {
                listener.accept(change);
            } catch (RuntimeException | LinkageError e) {
                listenerErrors.accept("A mod failed on a group change", e);
            }
        }
    }

    @Override
    public synchronized Optional<Group> of(PlayerId player) {
        return Optional.ofNullable(mainOf(player.value()));
    }

    @Override
    public synchronized List<Group> all() {
        return List.copyOf(groups.values());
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
    public Result<Group> main(PlayerId player, String groupId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Group main = mainOf(player.value());
                if (isIn(player, groupId) && !groupId.equals(mainId(player))) {
                    if (!locks(player.value()).isEmpty()) {
                        return Result.failure(Error.conflict(
                                "Group.MainLocked",
                                Text.key(
                                        "helixcore.refusal.group_main_locked",
                                        "The main group cannot be changed while one of your groups is at war.")));
                    }
                    if (main != null && now() - main.mains().get(player.value()) < DAY_SECONDS) {
                        return Result.failure(Error.conflict(
                                "Group.MainTooSoon",
                                Text.key(
                                        "helixcore.refusal.group_main_too_soon",
                                        "The main group can be changed once every 24 hours.")));
                    }
                }
                return main(player, groupId, now());
            }
        }
    }

    @Override
    public Result<Group> mainByAdmin(PlayerId player, String groupId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Group group = groups.get(groupId);
                if (group != null && group.hidden().contains(player.value())) {
                    return Result.failure(Error.conflict(
                            "Group.Hidden",
                            Text.key(
                                    "helixcore.refusal.group_hidden",
                                    "Only the player can make a group they hide their main one.")));
                }
                Group main = mainOf(player.value());
                Waiting waits = waiting.get(player.value());
                long chosenAt = main != null ? main.mains().get(player.value()) : waits != null ? waits.chosenAt() : 0;
                return main(player, groupId, chosenAt);
            }
        }
    }

    private Result<Group> main(PlayerId player, String groupId, long chosenAt) {
        if (!isIn(player, groupId)) {
            return Result.failure(notIn());
        }
        Group before = mainOf(player.value());
        if (before == null || !before.id().equals(groupId)) {
            if (before != null) {
                groups.put(before.id(), before.withoutMain(player.value()));
            }
            waiting.remove(player.value());
            put(groups.get(groupId).withMain(player.value(), chosenAt));
            refresh(player.value());
            changed(Group.Change.Kind.MAIN, player.value(), groupId);
            tell();
        }
        return Result.success(groups.get(groupId));
    }

    private boolean isIn(PlayerId player, String groupId) {
        Group group = groups.get(groupId);
        return group != null && group.ranks().containsKey(player.value());
    }

    /**
     * Chooses the group a player's commands and Group tab act on, until they leave the server.
     *
     * @return the group, or {@code Group.NotMember}
     */
    @Override
    public synchronized Result<Group> select(PlayerId player, String groupId) {
        if (!isIn(player, groupId)) {
            return Result.failure(notIn());
        }
        selections.put(player.value(), groupId);
        return Result.success(groups.get(groupId));
    }

    /**
     * @return the group a player selected, or their main one, or while they have none the one they are in longest;
     *     empty when they are in no group
     */
    public synchronized Optional<Group> selected(PlayerId player) {
        return find(selectedId(player));
    }

    /**
     * @return the id of {@link #selected}, or a blank one, which no group has
     */
    public synchronized String selectedId(PlayerId player) {
        String chosen = selections.get(player.value());
        return isIn(player, chosen)
                ? chosen
                : allOf(player.value()).stream().findFirst().map(Group::id).orElse("");
    }

    /**
     * @param text the name or the id of a group
     * @return the one of the player's own groups it names
     */
    public synchronized Optional<Group> named(PlayerId player, String text) {
        return allOf(player.value()).stream()
                .filter(group -> group.isCalled(text))
                .findFirst();
    }

    /** Works out again what everyone online gets, for when an admin changed what groups give. */
    public void refresh() {
        try (var _ = Later.hold()) {
            synchronized (this) {
                List.copyOf(online).forEach(this::refresh);
            }
        }
    }

    @Override
    public synchronized boolean may(PlayerId player, String groupId, Group.Permission permission) {
        return allowed(player, groupId, permission).isSuccess();
    }

    @Override
    public int level(Group group) {
        return leveling.gain(Leveling.State.EMPTY, group.xp()).level();
    }

    public Collection<Group.Perk> perks() {
        return perks.values();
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
    public void load(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                online.add(player.value());
                if (allOf(player.value()).isEmpty()) {
                    refresh(player.value());
                } else {
                    seen(player.value());
                }
                tellWhyWaiting(player.value());
                tell();
            }
        }
    }

    // The member came or went: the groups they own were seen to by their owner, and all of theirs change with
    // how many members are online.
    private void seen(UUID member) {
        for (Group group : allOf(member)) {
            sync(group.owner().equals(member) ? put(group.withOwnerSeen(now())) : group);
        }
    }

    /** A player went offline: what was pending for them is dropped and their group's perks are worked out again. */
    public void forget(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                online.remove(player.value());
                selections.remove(player.value());
                nearbyCounts.values().forEach(counts -> counts.remove(player.value()));
                invitations.remove(player.value());
                requests.remove(player.value());
                seen(player.value());
            }
        }
    }

    /**
     * Works out again the perks that depend on who is near whom, and hands on the lead of groups whose owner
     * stayed away too long, and starts and ends wars; called every few seconds.
     */
    public void tick() {
        tickWars();
        List<Group> all;
        try (var _ = Later.hold()) {
            synchronized (this) {
                all = List.copyOf(groups.values());
            }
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
                List<UUID> here = group.members().stream()
                        .filter(one -> isOnline(one) && !group.hidden().contains(one))
                        .toList();
                for (UUID member : here) {
                    List<UUID> others =
                            here.stream().filter(other -> !other.equals(member)).toList();
                    counts.put(member, nearby.near(member, others, radius).size());
                }
                try (var _ = Later.hold()) {
                    synchronized (this) {
                        Group current = groups.get(group.id());
                        if (current != null) {
                            nearbyCounts.put(current.id(), counts);
                            sync(current);
                        }
                    }
                }
            }
            try (var _ = Later.hold()) {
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
            shownOf(member).stream().findFirst().ifPresent(first -> groups.put(first.id(), first.withMain(member, 0)));
            return;
        }
        all.stream()
                .filter(group -> !group.id().equals(main.id()) && group.mains().containsKey(member))
                .forEach(group -> groups.put(group.id(), group.withoutMain(member)));
    }

    Group.Type type(Group group) {
        return types.getOrDefault(group.type(), Group.Type.PARTY);
    }

    long now() {
        return clock.instant().getEpochSecond();
    }

    // The id of a player's main group; blank, which is no group's id, when they are in none.
    private String mainId(PlayerId player) {
        Group main = mainOf(player.value());
        return main == null ? "" : main.id();
    }

    private Result<Group> owned(PlayerId owner, String groupId) {
        Group group = groups.get(groupId);
        return group != null && group.owner().equals(owner.value())
                ? Result.success(group)
                : Result.failure(notOwner());
    }

    // The group, if the player may do this in it.
    /**
     * @return the group, if the player may do this in it; otherwise why not
     */
    public synchronized Result<Group> allowed(PlayerId player, String groupId, Group.Permission permission) {
        Group group = groups.get(groupId);
        if (group != null && group.may(player.value(), permission, type(group))) {
            return Result.success(group);
        }
        return group != null
                        && group.ranks().containsKey(player.value())
                        && type(group).permissions().containsKey(permission)
                ? Result.failure(noPermission())
                : Result.failure(notOwner());
    }

    // The group, if the player may do this in it to a member who ranks below them.
    private Result<Group> below(PlayerId player, String groupId, PlayerId member, Group.Permission permission) {
        Result<Group> allowed = member(allowed(player, groupId, permission), player, member);
        return allowed.isSuccess() && height(allowed.value(), member) >= height(allowed.value(), player)
                ? Result.failure(noPermission())
                : allowed;
    }

    // How high a member stands. The owner is above every rank a member can be given, and above all in a one-rank type.
    private int height(Group group, PlayerId member) {
        Group.Type rules = type(group);
        return group.owner().equals(member.value())
                ? rules.ranks().size() - 1
                : Math.min(
                        rules.height(group.ranks().get(member.value())),
                        rules.ranks().size() - 2);
    }

    private static Result<Group> member(Result<Group> owned, PlayerId owner, PlayerId member) {
        if (!owned.isSuccess()) {
            return owned;
        }
        return owned.value().ranks().containsKey(member.value()) && !member.equals(owner)
                ? owned
                : Result.failure(Error.notFound(
                        "Group.NotMember",
                        Text.key(
                                "helixcore.refusal.group_not_member_other",
                                "That player is not another member of your group.")));
    }

    private boolean full(Group group) {
        int max = type(group).maxMembers();
        return max > 0 && group.members().size() >= max;
    }

    // Whether a player can join a group right now; asking when the player is the one who is answered.
    private Result<Group> room(Group group, UUID player, boolean asking) {
        // An outsider hears "full" only when those they can see fill it, or they could count the hidden ones.
        boolean outsider = asking && !group.ranks().containsKey(player);
        int max = type(group).maxMembers();
        if (full(group) && (!outsider || group.members().size() - group.hidden().size() >= max)) {
            return Result.failure(Error.conflict(
                    "Group.Full",
                    Text.key("helixcore.refusal.group_full", "The group already has {number} members.")
                            .with("number", max)));
        }
        if (group.ranks().containsKey(player)) {
            return Result.failure(Error.conflict(
                    "Group.AlreadyMember",
                    Text.key("helixcore.refusal.group_already_member", "Already a member of {group}.")
                            .with("group", group.name())));
        }
        Optional<Error> full = asking ? limitReached(group.type(), type(group), player) : Optional.empty();
        if (full.isPresent()) {
            return Result.failure(full.get());
        }
        // A ban is never explained: the banned must not learn it from a refusal.
        if (group.banned().getOrDefault(player, 0L) > now()) {
            return Result.failure(refusedNow(group));
        }
        return Result.success(group);
    }

    private static Error refusedNow(Group group) {
        return Error.forbidden(
                "Group.Refused",
                Text.key("helixcore.refusal.group_refused", "You cannot join {group} now.")
                        .with("group", group.name()));
    }

    // The limit that keeps a player from being in one more group of a type, if there is one.
    private Optional<Error> limitReached(String typeId, Group.Type type, UUID player) {
        List<Group> all = allOf(player);
        int perType = limits.perType(type);
        if (perType > 0
                && all.stream().filter(group -> group.type().equals(typeId)).count() >= perType) {
            return Optional.of(Error.conflict(
                    "Group.AlreadyInOne",
                    Text.key(
                                    "helixcore.refusal.group_already_in_one",
                                    "Already in {number} of the kind {kind}, the most there can be; one must be left first.")
                            .with("number", perType, "kind", type.name())));
        }
        int perPlayer = limits.perPlayer();
        return perPlayer > 0 && all.size() >= perPlayer
                ? Optional.of(Error.conflict(
                        "Group.TooMany",
                        Text.key(
                                        "helixcore.refusal.group_too_many",
                                        "Already in {number} groups; one must be left first.")
                                .with("number", all.size())))
                : Optional.empty();
    }

    private Group join(Group group, UUID player) {
        List.of(invitations, requests)
                .forEach(
                        pending -> pending.getOrDefault(player, new HashMap<>()).remove(group.id()));
        entered(group.withMember(player, type(group).lowestRank(), now()), player);
        return groups.get(group.id());
    }

    // Keeps a group with someone new in it. It is their main one when they have none and wait for no war.
    private void entered(Group group, UUID player) {
        boolean main = mainOf(player) == null && waiting(PlayerId.of(player)).isEmpty();
        if (main) {
            Waiting left = waiting.remove(player);
            put(group.withMain(player, left == null ? 0 : left.chosenAt()));
        } else {
            put(group.withoutMain(player));
        }
        apply(player);
        sync(groups.get(group.id()));
        changed(Group.Change.Kind.JOINED, player, group.id());
        if (main) {
            changed(Group.Change.Kind.MAIN, player, group.id());
        }
        tell();
    }

    private Result<Group> remove(Group group, UUID member) {
        Group next = group.withoutMember(member);
        Set<String> gone = Set.of();
        if (next.members().isEmpty()) {
            gone = end(group);
        } else {
            if (next.owner().equals(member)) {
                next = next.withOwner(heir(next).orElseThrow(), type(next), now());
            }
            groups.put(next.id(), next);
        }
        left(group, member, gone);
        settleWaiting();
        save();
        sync(next);
        refresh(member);
        tell();
        return Result.success(next);
    }

    // A member is out of a group: if it was their main one, the one they are in longest takes its place, but only
    // once no group of theirs, this one included, is at war.
    private void left(Group group, UUID member, Set<String> gone) {
        changed(Group.Change.Kind.LEFT, member, group.id());
        Long chosenAt = group.mains().get(member);
        if (chosenAt == null) {
            return;
        }
        Set<String> wars = locks(member);
        wars.addAll(warsOf(group.id()));
        wars.addAll(gone);
        Optional<Group> next = shownOf(member).stream().findFirst();
        if (!wars.isEmpty()) {
            waiting.put(member, new Waiting(wars, chosenAt));
            tellWhyWaiting(member);
        } else if (next.isPresent()) {
            groups.put(next.get().id(), next.get().withMain(member, chosenAt));
            changed(Group.Change.Kind.MAIN, member, next.get().id());
        } else if (now() - chosenAt < DAY_SECONDS) {
            waiting.put(member, new Waiting(Set.of(), chosenAt));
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
        apply(player);
    }

    // What a player is to have now; a null part is left as it is.
    private record Given(List<Contribution> groups, List<Contribution> loner) {}

    private Given given(UUID player) {
        boolean grouped = !allOf(player).isEmpty();
        boolean here = online.contains(player);
        return new Given(!grouped ? List.of() : here ? own(player) : null, grouped ? List.of() : here ? loners : null);
    }

    // Powers reach abilities, effects and other mods, so they are given after the lock.
    private void apply(UUID member) {
        PlayerId id = PlayerId.of(member);
        Later.run(() -> Newest.give(
                () -> {
                    try (var _ = Later.hold()) {
                        synchronized (this) {
                            return given(member);
                        }
                    }
                },
                now -> {
                    if (now.groups() != null) {
                        powers.set(id, SOURCE, now.groups());
                    }
                    if (now.loner() != null) {
                        powers.set(id, LONER, now.loner());
                    }
                }));
    }

    private Group put(Group group) {
        groups.put(group.id(), group);
        save();
        return group;
    }

    private void save() {
        // A copy taken under the lock; the writer works from it alone.
        writer.save(new SavedGroups(
                List.copyOf(groups.values()),
                Stream.concat(relations.all().stream(), strandedRelations.stream())
                        .toList(),
                Map.copyOf(waiting),
                Stream.concat(factions.all().stream(), stranded.stream()).toList(),
                endedLeaders));
    }

    private boolean fits(Group.Perk perk, Group group) {
        return perk.type().map(group.type()::equals).orElse(true);
    }

    // Works out again what every member who is online gets.
    private void sync(Group group) {
        group.members().forEach(this::give);
    }

    private void give(UUID member) {
        if (online.contains(member)) {
            apply(member);
        }
    }

    // What a player's groups give now: all of the main one, and a share of the others' numbers. Without a main
    // group that is nothing.
    private List<Contribution> own(UUID member) {
        double share = limits.otherBonusPercent() / 100.0;
        List<Contribution> gives = new ArrayList<>();
        for (Group group : mainOf(member) == null ? List.<Group>of() : allOf(member)) {
            if (group.mains().containsKey(member)) {
                gives.addAll(gives(group, member));
            } else if (share > 0 && !group.hidden().contains(member)) {
                gives(group, member)
                        .forEach(contribution -> shareOf(contribution, share).ifPresent(gives::add));
            }
        }
        return gives;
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
        long here = group.members().stream()
                .filter(one -> online.contains(one) && !group.hidden().contains(one))
                .count();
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
        return Error.notFound(
                "Group.NotMember", Text.key("helixcore.refusal.group_not_member", "Not a member of that group."));
    }

    private static Error noSuchGroup() {
        return Error.notFound(
                "Group.NotFound", Text.key("helixcore.refusal.group_not_found", "There is no such group."));
    }

    private static Error atWar() {
        return Error.validation(
                "Group.AtWar",
                Text.key("helixcore.refusal.group_at_war", "The groups are at war. Only peace changes that."));
    }

    private static Error noRelation() {
        return Error.notFound(
                "Group.NoRelation",
                Text.key("helixcore.refusal.group_no_relation", "The groups have no such relationship."));
    }

    static Error noPermission() {
        return Error.forbidden(
                "Group.NoPermission",
                Text.key(
                        "helixcore.refusal.group_no_permission",
                        "Your rank in the group is not high enough for that."));
    }

    /** Refuses ending a group that owns a creature with an open gear move. */
    private static Result<Group> creatureMoving() {
        return Result.failure(Error.validation(
                "Gear.CreatureMoving",
                Text.key(
                        "helixcore.refusal.gear_creature_moving",
                        "That creature still has items on their way. Wait for them to finish or settle the move.")));
    }

    private static Error notOwner() {
        return Error.forbidden(
                "Group.NotOwner", Text.key("helixcore.refusal.group_not_owner", "Only a group's owner can do that."));
    }

    // The limit's setting is named after the type in use, which need not be the one just registered.
    private void limit(String typeId) {
        Group.Type used = types.get(typeId);
        if (used != null) {
            limits.added(used);
        }
    }
}
