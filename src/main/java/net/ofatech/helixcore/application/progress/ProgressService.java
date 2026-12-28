package net.ofatech.helixcore.application.progress;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.LostRefund;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.AskedFacts;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.Routine;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;

public final class ProgressService implements ProgressApi {

    /** The names progression uses as sources of powers. */
    public static final String SKILLS = "skills";

    public static final String QUESTS = "quests";

    private final StateStore<SkillTree.State> skillStore;
    private final StateStore<Quest.State> questStore;
    private final PowersApi powers;
    private final Entries<SkillTree> trees;
    private final Entries<Quest> quests;
    private final Map<PlayerId, SkillTree.State> skills = new ConcurrentHashMap<>();
    private final Map<PlayerId, Quest.State> questStates = new ConcurrentHashMap<>();

    private final StateStore<Routine.State> routineStore;
    private final Clock clock;
    private final Entries<Routine> routines;
    private final Map<PlayerId, Routine.State> routineStates = new ConcurrentHashMap<>();
    private final List<ExperienceSignalListener> listeners = new CopyOnWriteArrayList<>();
    private volatile Teller teller = (player, signal, amount, details) -> {};
    private volatile BiConsumer<PlayerId, List<Action>> penalties = (player, actions) -> {};
    private volatile Function<PlayerId, Requirement.Facts> requirements = player -> Requirement.Facts.NONE;
    private volatile Energy wallet = new Energy() {
        @Override
        public double available(PlayerId player, String resource) {
            return 0;
        }

        @Override
        public boolean spend(PlayerId player, String resource, double amount) {
            return true;
        }
    };

    private volatile Predicate<PlayerId> saveable = player -> true;
    private volatile Supplier<Routine.Reset> resetAt = () -> Routine.Reset.UTC_MIDNIGHT;
    private volatile BiConsumer<PlayerId, Quest> claimedForYou = (player, quest) -> {};

    /** @param keeps whether a player's values can be saved; while they cannot, no repeating quest starts over */
    public void saveable(Predicate<PlayerId> keeps) {
        saveable = keeps;
    }

    /** @param reset when the server's days and weeks start over */
    public void resetAt(Supplier<Routine.Reset> reset) {
        resetAt = reset;
    }

    /** @param listener told of a finished quest that was claimed for its player as it started over */
    public void onClaimedAtReset(BiConsumer<PlayerId, Quest> listener) {
        claimedForYou = listener;
    }

    /** Hears every signal fired for a player. */
    @FunctionalInterface
    public interface SignalListener {
        void heard(PlayerId player, String signal, int amount);
    }

    /** Hears the signal and whether it may award experience. */
    @FunctionalInterface
    public interface ExperienceSignalListener {
        void heard(PlayerId player, String signal, int amount, boolean experience);
    }

    /** Passes a signal on, once everything here has counted it. */
    @FunctionalInterface
    public interface Teller {
        void tell(PlayerId player, String signal, int amount, SignalService.Details details);
    }

    /** Progress without repeating quests kept between sessions; for tests and simple setups. */
    private volatile java.util.function.Consumer<String> log = line -> {};

    /** @param log where a payment that could not be given back is written */
    public void log(java.util.function.Consumer<String> log) {
        this.log = log;
    }

    private volatile java.util.function.Function<PlayerId, Runnable> respecs = player -> () -> {};

    /** @param watcher asked before a player's nodes are given back; what it returns runs after */
    public void onRespec(java.util.function.Function<PlayerId, Runnable> watcher) {
        respecs = watcher;
    }

    public ProgressService(
            Tables tables,
            StateStore<SkillTree.State> skillStore,
            StateStore<Quest.State> questStore,
            PowersApi powers) {
        this(
                tables,
                skillStore,
                questStore,
                new StateStore<>() {
                    @Override
                    public Routine.State load(PlayerId player) {
                        return Routine.State.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, Routine.State state) {}
                },
                powers,
                Clock.systemUTC());
    }

    public ProgressService(
            Tables tables,
            StateStore<SkillTree.State> skillStore,
            StateStore<Quest.State> questStore,
            StateStore<Routine.State> routineStore,
            PowersApi powers,
            Clock clock) {
        trees = new Entries<>(tables, "skill-trees", "Skill trees");
        quests = new Entries<>(tables, "quests", "Quests");
        routines = new Entries<>(tables, "routines", "Repeating quests");
        this.skillStore = skillStore;
        this.questStore = questStore;
        this.routineStore = routineStore;
        this.powers = powers;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Routine routine) {
        return routines.put(modId, priority, Guard.notNull(routine, "routine").questId(), routine);
    }

    /**
     * @param listener called after every signal, on the thread that fired it
     */
    public void onSignal(SignalListener listener) {
        listeners.add((player, signal, amount, experience) -> listener.heard(player, signal, amount));
    }

    /** @param listener hears only signals allowed to award experience */
    public void onExperience(SignalListener listener) {
        listeners.add((player, signal, amount, experience) -> {
            if (experience) {
                listener.heard(player, signal, amount);
            }
        });
    }

    /** @param listener hears every signal, including whether it can award experience */
    public void onSignalWithExperience(ExperienceSignalListener listener) {
        listeners.add(listener);
    }

    /** @param teller tells the code of other mods */
    public void teller(Teller teller) {
        this.teller = teller;
    }

    /**
     * @param runner runs the penalty of a repeating quest a player did not finish in time
     */
    public void onPenalty(BiConsumer<PlayerId, List<Action>> runner) {
        penalties = runner;
    }

    /**
     * Gives every online player the repeating quests they do not have yet and starts over the ones whose period
     * is up; called every second.
     */
    public void tick() {
        long now = clock.instant().getEpochSecond();
        for (PlayerId player : List.copyOf(routineStates.keySet())) {
            Boolean kept = null;
            for (Routine routine : routines.values()) {
                Quest quest = quests.get(routine.questId());
                // Asked before the lock, and only for a quest not given yet: a given one is never held back.
                boolean held = quest != null
                        && !quest.needs().isEmpty()
                        && waits(player, quest)
                        && unmetNeed(player, quest).isPresent();
                if (quest == null || held || !due(player, routine, quest, now)) {
                    continue;
                }
                // Asked without the lock and only once: it opens every value of the player.
                if (kept == null) {
                    kept = saveable.test(player);
                }
                Turn turn = kept ? restart(player, routine, quest, now) : null;
                if (turn != null) {
                    syncQuests(player);
                    if (turn == Turn.CLAIMED) {
                        signal(player, "quest:" + quest.id(), 1);
                        claimedForYou.accept(player, quest);
                    } else if (turn == Turn.FAILED) {
                        penalties.accept(player, routine.penalty());
                        signal(player, "quest-failed:" + quest.id(), 1);
                    }
                }
            }
        }
    }

    private synchronized boolean waits(PlayerId player, Quest quest) {
        Routine.State state = routineStates.get(player);
        return state != null && state.started().get(quest.id()) == null;
    }

    private enum Turn {
        NEW,
        CLAIMED,
        FAILED
    }

    private synchronized boolean due(PlayerId player, Routine routine, Quest quest, long now) {
        Routine.State state = routineStates.get(player);
        if (state == null) {
            return false;
        }
        Long started = state.started().get(quest.id());
        if (routine.kind() == Routine.Kind.REPEATABLE) {
            return quests(player).claimed().contains(quest.id())
                    && (started == null || now - started >= routine.period().toSeconds());
        }
        if (started == null) {
            // Only the first start waits for the required quests: one that repeats would lose them again.
            return claimFirst(player, quest).isEmpty();
        }
        return routine.kind() == Routine.Kind.EVERY
                ? now - started >= routine.period().toSeconds()
                : started < resetAt.get().at(routine.kind(), Instant.ofEpochSecond(now), 0);
    }

    // Null when nothing started over. A write that is refused leaves everything as it was, to be tried again, so a
    // finished quest's reward is neither lost nor paid twice.
    private synchronized Turn restart(PlayerId player, Routine routine, Quest quest, long now) {
        if (!due(player, routine, quest, now)) {
            return null;
        }
        Routine.State state = routineStates.get(player);
        Long started = state.started().get(quest.id());
        Quest.State before = quests(player);
        boolean claimed = before.claimed().contains(quest.id());
        if (routine.kind() == Routine.Kind.REPEATABLE) {
            return keep(player, quest.released(before)) ? Turn.NEW : null;
        }
        boolean every = routine.kind() == Routine.Kind.EVERY;
        // A whole period went by without them: they never joined it, so nothing is owed.
        boolean away = started != null
                && (every
                        ? now - started >= 2 * routine.period().toSeconds()
                        : started < resetAt.get().at(routine.kind(), Instant.ofEpochSecond(now), 1));
        boolean done = started != null && !claimed && quest.done(before);
        SkillTree.State had = skills(player);
        if (done && quest.skillPoints() > 0 && !keep(player, had.withPoints(quest.skillPoints()))) {
            return null;
        }
        if (!keep(player, quest.reset(done ? quest.claimed(before) : before))) {
            if (done && quest.skillPoints() > 0) {
                saveSkills(player, had);
            }
            return null;
        }
        Routine.State next = state.with(quest.id(), now);
        routineStates.put(player, next);
        routineStore.save(player, next);
        if (done) {
            return Turn.CLAIMED;
        }
        return started != null && !claimed && !away ? Turn.FAILED : Turn.NEW;
    }

    private boolean keep(PlayerId player, SkillTree.State next) {
        boolean kept = skillStore.trySave(player, next);
        if (kept) {
            skills.put(player, next);
        }
        return kept;
    }

    private boolean keep(PlayerId player, Quest.State next) {
        boolean kept = questStore.trySave(player, next);
        if (kept) {
            questStates.put(player, next);
        }
        return kept;
    }

    @Override
    public Subscription register(String modId, int priority, SkillTree tree) {
        return trees.put(modId, priority, Guard.notNull(tree, "tree").id(), tree);
    }

    @Override
    public Subscription register(String modId, int priority, Quest quest) {
        return quests.put(modId, priority, Guard.notNull(quest, "quest").id(), quest);
    }

    @Override
    public Collection<SkillTree> trees() {
        return List.copyOf(trees.values());
    }

    @Override
    public Collection<Quest> registeredQuests() {
        return List.copyOf(quests.values());
    }

    /**
     * Says who a player is, for the nodes that need more than other nodes: a level, a karma, a class.
     *
     * @param facts answers for a player
     */
    public void requirements(Function<PlayerId, Requirement.Facts> facts) {
        requirements = facts;
    }

    /**
     * @return who the player is, as nodes ask it
     */
    public Requirement.Facts facts(PlayerId player) {
        return requirements.apply(player);
    }

    /**
     * @return the registered tree with that id
     */
    public Optional<SkillTree> tree(String treeId) {
        return Optional.ofNullable(treeId == null ? null : trees.get(treeId));
    }

    @Override
    public synchronized void addSkillPoints(PlayerId player, int points) {
        if (points > 0) {
            saveSkills(player, skills(player).withPoints(points));
        }
    }

    @Override
    public Result<SkillTree.State> buy(PlayerId player, String treeId, String nodeId) {
        // The inventory is asked outside the lock, as an ability's item costs are: asking waits for a world.
        List<net.ofatech.helixcore.domain.model.ability.ItemCost> items =
                itemPrices.getOrDefault(treeId + "|" + nodeId, List.of());
        net.ofatech.helixcore.domain.ports.PlayerItems bag = inventory;
        if (!items.isEmpty() && bag != null) {
            for (var item : items) {
                if (bag.count(player, item.itemId()) < item.count()) {
                    return Result.failure(Error.conflict(
                            "Skills.MissingItems",
                            Text.key("helixcore.refusal.skills_missing_items", "That needs {count} {item}.")
                                    .with("count", item.count(), "item", item.itemId())));
                }
            }
        }
        SkillTree tree = treeId == null ? null : trees.get(treeId);
        if (tree == null) {
            return Result.failure(Error.notFound(
                    "Skills.UnknownTree",
                    Text.key("helixcore.refusal.skills_unknown_tree", "There is no skill tree {tree}.")
                            .with("tree", treeId)));
        }
        Result<SkillTree.State> bought =
                pay(player, tree, nodeId, asked(player, List.of(tree)), bag == null ? List.of() : items);
        if (!bought.isSuccess() && bought.error().code().equals("Skills.Requirement")) {
            return inTheirWords(player, tree, nodeId, bought);
        }
        if (!bought.isSuccess() || !skills.containsKey(player)) {
            return bought;
        }
        settle(player);
        return Result.success(skills(player));
    }

    // The reason sits inside the refusal's sentence, so it is put into the player's language here.
    private static Result<SkillTree.State> inTheirWords(
            PlayerId player, SkillTree tree, String nodeId, Result<SkillTree.State> refused) {
        Text said = refused.error().message();
        return tree.node(nodeId).stream()
                .flatMap(node -> node.needs().stream())
                .filter(need -> need.text().equals(said.params().get("why")))
                .findFirst()
                .map(need -> Result.<SkillTree.State>failure(
                        Error.conflict("Skills.Requirement", said.with("why", Refusals.said(player, need.words())))))
                .orElse(refused);
    }

    private final Map<String, List<net.ofatech.helixcore.domain.model.ability.ItemCost>> itemPrices =
            new java.util.concurrent.ConcurrentHashMap<>();
    private volatile net.ofatech.helixcore.domain.ports.PlayerItems inventory;

    /** @param inventory counts and takes the items a node costs */
    public void inventory(net.ofatech.helixcore.domain.ports.PlayerItems inventory) {
        this.inventory = inventory;
    }

    @Override
    public void price(String treeId, String nodeId, List<net.ofatech.helixcore.domain.model.ability.ItemCost> items) {
        if (items.isEmpty()) {
            itemPrices.remove(treeId + "|" + nodeId);
        } else {
            itemPrices.put(treeId + "|" + nodeId, List.copyOf(items));
        }
    }

    // The player as the needs of these trees ask about them: call it without the lock.
    private AskedFacts asked(PlayerId player, Collection<SkillTree> asking) {
        return AskedFacts.of(
                facts(player),
                asking.stream().flatMap(tree -> tree.nodes().stream()).flatMap(node -> node.needs().stream()));
    }

    // With the lock held. What the player owns is our own to say, and may have changed since the facts were asked.
    private Requirement.Facts now(AskedFacts who, PlayerId player, SkillTree.State state) {
        return who.owning((treeId, nodeId) ->
                tree(treeId).map(tree -> tree.rank(state, nodeId) > 0).orElse(false));
    }

    /**
     * Buys one node: its energy and items are taken without the lock, as taking them waits for the player's world;
     * the node is then bought as the player's skills are by then, and everything goes back if it no longer can be.
     * The caller settles the gates.
     */
    private Result<SkillTree.State> pay(
            PlayerId player,
            SkillTree tree,
            String nodeId,
            AskedFacts who,
            List<net.ofatech.helixcore.domain.model.ability.ItemCost> items) {
        synchronized (this) {
            // Everything but the energy: asking for it waits for the player's world.
            SkillTree.State current = skills(player);
            Result<SkillTree.State> possible = tree.bought(nodeId, current, now(who, player, current));
            if (!possible.isSuccess()) {
                return possible;
            }
            if (!buyers.add(player)) {
                return Result.failure(Error.conflict(
                        "Skills.Busy",
                        Text.key("helixcore.refusal.skills_busy", "Your last purchase is still being made.")));
            }
        }
        var price = tree.node(nodeId).flatMap(SkillTree.Node::price).orElse(null);
        boolean paid = false;
        boolean taken = false;
        boolean kept = false;
        try {
            // Asked here, without the lock, and only for the node being bought.
            if (price != null && facts(player).energy(price.resource()) < price.amount()) {
                return Result.failure(Error.conflict(
                        "Skills.NotEnoughEnergy",
                        Text.key("helixcore.refusal.skills_not_enough_energy", "{name} costs {amount} {resource}.")
                                .with(
                                        "name",
                                        tree.node(nodeId).orElseThrow().name(),
                                        "amount",
                                        (long) price.amount(),
                                        "resource",
                                        price.resource())));
            }
            paid = price == null || wallet.spend(player, price.resource(), price.amount());
            if (!paid) {
                return Result.failure(Error.conflict(
                        "Skills.CannotAfford",
                        Text.key("helixcore.refusal.skills_cannot_afford", "That costs {amount} {resource}.")
                                .with("amount", (long) price.amount(), "resource", price.resource())));
            }
            taken = items.isEmpty() || inventory.takeAll(player, items);
            if (!taken) {
                return Result.failure(Error.conflict(
                        "Skills.MissingItems",
                        Text.key(
                                "helixcore.refusal.skills_missing_items_other",
                                "That needs items you no longer have.")));
            }
            Result<SkillTree.State> bought;
            synchronized (this) {
                SkillTree.State known = skills.get(player);
                SkillTree.State current = known != null ? known : skillStore.load(player);
                bought = tree.bought(nodeId, current, now(who, player, current));
                if (bought.isSuccess()) {
                    kept = skillStore.trySave(player, bought.value());
                    if (kept) {
                        // Someone who left meanwhile is not brought back into memory.
                        skills.replace(player, bought.value());
                    } else {
                        bought = Result.failure(Error.failure(
                                "Skills.NotSaved",
                                Text.key(
                                        "helixcore.refusal.skills_not_saved",
                                        "That could not be saved, so nothing was done.")));
                    }
                }
            }
            if (kept && skills.containsKey(player)) {
                syncSkills(player);
            }
            return bought;
        } finally {
            if (!kept) {
                if (paid && price != null) {
                    LostRefund.giveBack(wallet, player, price.resource(), price.amount(), "the node " + nodeId, log);
                }
                if (taken) {
                    LostRefund.giveBack(inventory, player, items, "the node " + nodeId, log);
                }
            }
            synchronized (this) {
                buyers.remove(player);
            }
        }
    }

    private final Set<PlayerId> buyers = new java.util.HashSet<>();

    /**
     * Buys every gate that can be bought now, and the gates those open. Gates are nodes that buy themselves, so
     * this runs after a purchase, when a player comes back, and when a tree is looked at. Addons are asked after
     * the change that led here, and again while gates open: what they say may depend on what the player owns.
     */
    public void settle(PlayerId player) {
        while (settle(player, asked(player, trees()))) {
            // Every round buys a gate, so this ends.
        }
    }

    private boolean settle(PlayerId player, AskedFacts who) {
        boolean bought = false;
        // A gate can open another; the number of nodes bounds the rounds.
        for (int round = 0; round < 64; round++) {
            boolean again = false;
            for (SkillTree tree : trees()) {
                for (SkillTree.Node node : tree.nodes()) {
                    if (node.auto()
                            && tree.rank(skills(player), node.id()) == 0
                            && pay(player, tree, node.id(), who, List.of()).isSuccess()) {
                        again = true;
                    }
                }
            }
            if (!again) {
                break;
            }
            bought = true;
        }
        return bought;
    }

    @Override
    public int respec(PlayerId player, String treeId) {
        Runnable after = respecs.apply(player);
        int back = reset(player, treeId);
        settle(player);
        after.run();
        return back;
    }

    private int reset(PlayerId player, String treeId) {
        SkillTree tree = treeId == null ? null : trees.get(treeId);
        if (tree == null) {
            return 0;
        }
        int back;
        synchronized (this) {
            SkillTree.State before = skills(player);
            saveSkills(player, tree.reset(before));
            back = skills(player).points() - before.points();
        }
        syncSkills(player);
        return back;
    }

    @Override
    public synchronized void reveal(PlayerId player, String treeId, String nodeId) {
        if (tree(treeId).flatMap(tree -> tree.node(nodeId)).isPresent()) {
            saveSkills(player, skills(player).withRevealed(SkillTree.key(treeId, nodeId)));
        }
    }

    /**
     * Says where the energy price of a node is taken from.
     *
     * @param energies the player's energies
     */
    public void wallet(Energy energies) {
        wallet = energies;
    }

    @Override
    public SkillTree.State skills(PlayerId player) {
        return skills.computeIfAbsent(Guard.notNull(player, "player"), skillStore::load);
    }

    @Override
    public Result<Quest> start(PlayerId player, String questId) {
        return known(questId).flatMap(quest -> {
            Optional<Text> unmet = unmetNeed(player, quest);
            synchronized (this) {
                Optional<Text> others = claimFirst(player, quest);
                if (others.isPresent()) {
                    return Result.failure(Error.conflict("Quests.NeedsOthers", others.get()));
                }
                if (unmet.isPresent() && !begun(player, quest)) {
                    return Result.failure(Error.conflict("Quests.Requirement", unmet.get()));
                }
                saveQuests(player, quest.started(quests(player)));
                return Result.success(quest);
            }
        });
    }

    /**
     * Asks who the player is, which may wait for their world: call it without the lock.
     *
     * @return what keeps the player from starting this quest, in words: the quests to claim first, else the first
     *     need they do not meet; empty when nothing does, and for a quest already started or claimed
     */
    public Optional<Text> missing(PlayerId player, Quest quest) {
        return claimFirst(player, quest).or(() -> begun(player, quest) ? Optional.empty() : unmetNeed(player, quest));
    }

    private boolean begun(PlayerId player, Quest quest) {
        Quest.State state = quests(player);
        return state.progress().containsKey(quest.id()) || state.claimed().contains(quest.id());
    }

    private Optional<Text> unmetNeed(PlayerId player, Quest quest) {
        if (quest.needs().isEmpty()) {
            return Optional.empty();
        }
        Requirement.Facts facts = facts(player);
        return quest.needs().stream()
                .flatMap(need -> need.unmet(facts).map(need::why).stream())
                .findFirst();
    }

    private Optional<Text> claimFirst(PlayerId player, Quest quest) {
        if (begun(player, quest)) {
            return Optional.empty();
        }
        Quest.State state = quests(player);
        String names = quest.requires().stream()
                .filter(id -> !state.claimed().contains(id))
                .map(id -> quests.get(id) == null ? id : quests.get(id).name())
                .collect(Collectors.joining(", "));
        return names.isEmpty()
                ? Optional.empty()
                : Optional.of(Text.key("helixcore.refusal.quests_needs_others", "Claim {quests} first.")
                        .with("quests", names));
    }

    /**
     * @return what keeps a registered quest from ever being started: a required quest nobody registered, or a circle
     */
    public List<String> questProblems() {
        List<String> problems = new ArrayList<>();
        for (Quest quest : registeredQuests()) {
            for (String id : quest.requires()) {
                if (quests.get(id) == null) {
                    problems.add("Quest " + quest.id() + " requires " + id
                            + ", which no mod or pack has registered, so it cannot be started");
                }
            }
            if (requiresItself(quest)) {
                problems.add("Quest " + quest.id()
                        + " requires itself through its required quests, so it cannot be started");
            }
        }
        return problems;
    }

    private boolean requiresItself(Quest quest) {
        Deque<String> next = new ArrayDeque<>(quest.requires());
        Set<String> seen = new HashSet<>();
        while (!next.isEmpty()) {
            String id = next.pop();
            if (id.equals(quest.id())) {
                return true;
            }
            Quest required = quests.get(id);
            if (seen.add(id) && required != null) {
                next.addAll(required.requires());
            }
        }
        return false;
    }

    @Override
    public void signal(PlayerId player, String signal, int amount) {
        signal(player, signal, amount, SignalService.Details.NONE);
    }

    /** Counts a signal, and then tells the code of other mods, with what more is known about it. */
    public void signal(PlayerId player, String signal, int amount, SignalService.Details details) {
        signal(player, signal, amount, details, true);
    }

    /** Fires a signal that may count for quests without awarding built-in experience. */
    public void signal(PlayerId player, String signal, int amount, SignalService.Details details, boolean experience) {
        count(player, signal, amount, experience);
        teller.tell(player, signal, amount, details);
    }

    /** Counts a signal without telling the code of other mods. */
    public void count(PlayerId player, String signal, int amount) {
        count(player, signal, amount, true);
    }

    /** Counts a signal without telling other mods, preserving its eligibility for experience. */
    public void count(PlayerId player, String signal, int amount, boolean experience) {
        synchronized (this) {
            Quest.State before = quests(player);
            Quest.State next = before;
            for (Quest quest : quests.values()) {
                next = quest.count(next, signal, amount);
            }
            if (!next.equals(before)) {
                saveQuests(player, next);
            }
        }
        // Outside the lock: a listener may wait for the player's world or call another service, and a thread
        // that signals meanwhile must not wait behind it.
        listeners.forEach(listener -> listener.heard(player, signal, amount, experience));
    }

    @Override
    public Result<Quest> claim(PlayerId player, String questId) {
        // The signal goes out without the lock, as in signal(...).
        return claiming(player, questId).onSuccess(quest -> {
            syncQuests(player);
            signal(player, "quest:" + quest.id(), 1);
        });
    }

    private synchronized Result<Quest> claiming(PlayerId player, String questId) {
        return known(questId).flatMap(quest -> {
            Quest.State state = quests(player);
            if (state.claimed().contains(quest.id())) {
                return Result.failure(Error.conflict(
                        "Quests.AlreadyClaimed",
                        Text.key("helixcore.refusal.quests_already_claimed", "You already claimed {name}.")
                                .with("name", quest.name())));
            }
            if (!quest.done(state)) {
                return Result.failure(Error.conflict(
                        "Quests.NotDone",
                        Text.key("helixcore.refusal.quests_not_done", "{name} is not finished yet.")
                                .with("name", quest.name())));
            }
            saveQuests(player, quest.claimed(state));
            addSkillPoints(player, quest.skillPoints());
            Routine routine = routines.get(quest.id());
            if (routine != null && routine.kind() == Routine.Kind.REPEATABLE) {
                // The wait counts from now.
                Routine.State known = routineStates.get(player);
                Routine.State next = (known == null ? routineStore.load(player) : known)
                        .with(quest.id(), clock.instant().getEpochSecond());
                routineStates.replace(player, next);
                routineStore.save(player, next);
            }
            return Result.success(quest);
        });
    }

    @Override
    public Quest.State quests(PlayerId player) {
        return questStates.computeIfAbsent(Guard.notNull(player, "player"), questStore::load);
    }

    /** Gives a player who joined what their bought nodes and claimed quests give. */
    public void load(PlayerId player) {
        restore(player);
        settle(player);
    }

    private void restore(PlayerId player) {
        syncSkills(player);
        syncQuests(player);
        synchronized (this) {
            routineStates.computeIfAbsent(player, routineStore::load);
        }
    }

    /** Drops what is kept in memory for a player who left. */
    public synchronized void forget(PlayerId player) {
        skills.remove(player);
        questStates.remove(player);
        routineStates.remove(player);
    }

    private Result<Quest> known(String questId) {
        Quest quest = questId == null ? null : quests.get(questId);
        return quest != null
                ? Result.success(quest)
                : Result.failure(Error.notFound(
                        "Quests.Unknown",
                        Text.key("helixcore.refusal.quests_unknown", "There is no quest {name}.")
                                .with("name", questId)));
    }

    private void saveSkills(PlayerId player, SkillTree.State next) {
        skills.put(player, next);
        skillStore.save(player, next);
    }

    private void saveQuests(PlayerId player, Quest.State next) {
        questStates.put(player, next);
        questStore.save(player, next);
    }

    // Never with our lock held: giving powers takes the abilities' locks and runs other mods' effects. Without
    // the lock an older state can be given last, so it is given again until nothing changed meanwhile.
    private void syncSkills(PlayerId player) {
        SkillTree.State seen;
        do {
            seen = skills(player);
            giveSkills(player, seen);
        } while (skills.getOrDefault(player, seen) != seen);
    }

    private void giveSkills(PlayerId player, SkillTree.State state) {
        List<Contribution> gives = new ArrayList<>();
        for (SkillTree tree : trees()) {
            for (SkillTree.Node node : tree.nodes()) {
                // Every rank bought gives the node's gifts once more.
                for (int rank = tree.rank(state, node.id()); rank > 0; rank--) {
                    gives.addAll(node.gives());
                }
            }
        }
        powers.set(player, SKILLS, gives);
    }

    private void syncQuests(PlayerId player) {
        Quest.State seen;
        do {
            seen = quests(player);
            giveQuests(player, seen);
        } while (questStates.getOrDefault(player, seen) != seen);
    }

    private void giveQuests(PlayerId player, Quest.State state) {
        List<Contribution> gives = new ArrayList<>();
        for (Quest quest : registeredQuests()) {
            if (state.claimed().contains(quest.id()) || state.earned().contains(quest.id())) {
                gives.addAll(quest.gives());
            }
        }
        powers.set(player, QUESTS, gives);
    }
}
