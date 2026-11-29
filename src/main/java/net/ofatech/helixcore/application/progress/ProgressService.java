package net.ofatech.helixcore.application.progress;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Routine;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.StateStore;

public final class ProgressService implements ProgressApi {

    /** The names progression uses as sources of powers. */
    public static final String SKILLS = "skills";

    public static final String QUESTS = "quests";

    private final StateStore<SkillTree.State> skillStore;
    private final StateStore<Quest.State> questStore;
    private final PowersApi powers;
    private final Map<String, SkillTree> trees = new ConcurrentHashMap<>();
    private final Map<String, Quest> quests = new ConcurrentHashMap<>();
    private final Map<PlayerId, SkillTree.State> skills = new ConcurrentHashMap<>();
    private final Map<PlayerId, Quest.State> questStates = new ConcurrentHashMap<>();

    private final StateStore<Routine.State> routineStore;
    private final Clock clock;
    private final Map<String, Routine> routines = new ConcurrentHashMap<>();
    private final Map<PlayerId, Routine.State> routineStates = new ConcurrentHashMap<>();
    private final List<SignalListener> listeners = new CopyOnWriteArrayList<>();
    private volatile BiConsumer<PlayerId, List<Action>> penalties = (player, actions) -> {};

    /** Hears every signal fired for a player. */
    @FunctionalInterface
    public interface SignalListener {
        void heard(PlayerId player, String signal, int amount);
    }

    /** Progress without repeating quests kept between sessions; for tests and simple setups. */
    public ProgressService(
            StateStore<SkillTree.State> skillStore, StateStore<Quest.State> questStore, PowersApi powers) {
        this(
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
            StateStore<SkillTree.State> skillStore,
            StateStore<Quest.State> questStore,
            StateStore<Routine.State> routineStore,
            PowersApi powers,
            Clock clock) {
        this.skillStore = skillStore;
        this.questStore = questStore;
        this.routineStore = routineStore;
        this.powers = powers;
        this.clock = clock;
    }

    @Override
    public void register(Routine routine) {
        routines.put(Guard.notNull(routine, "routine").questId(), routine);
    }

    /**
     * @param listener called after every signal, on the thread that fired it
     */
    public void onSignal(SignalListener listener) {
        listeners.add(listener);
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
            for (Routine routine : routines.values()) {
                Quest quest = quests.get(routine.questId());
                if (quest != null && restart(player, routine, quest, now)) {
                    penalties.accept(player, routine.penalty());
                    signal(player, "quest-failed:" + quest.id(), 1);
                }
            }
        }
    }

    // True when the quest started over unfinished, so the player owes the penalty.
    private synchronized boolean restart(PlayerId player, Routine routine, Quest quest, long now) {
        Routine.State state = routineStates.get(player);
        if (state == null) {
            return false;
        }
        Long started = state.started().get(quest.id());
        if (started != null && now - started < routine.period().toSeconds()) {
            return false;
        }
        Quest.State before = quests(player);
        boolean failed = started != null && !before.claimed().contains(quest.id()) && !quest.done(before);
        saveQuests(player, quest.reset(before));
        syncQuests(player);
        Routine.State next = state.with(quest.id(), now);
        routineStates.put(player, next);
        routineStore.save(player, next);
        return failed;
    }

    @Override
    public void register(SkillTree tree) {
        trees.put(Guard.notNull(tree, "tree").id(), tree);
    }

    @Override
    public void register(Quest quest) {
        quests.put(Guard.notNull(quest, "quest").id(), quest);
    }

    public Collection<SkillTree> trees() {
        return new TreeMap<>(trees).values();
    }

    public Collection<Quest> registeredQuests() {
        return new TreeMap<>(quests).values();
    }

    @Override
    public synchronized void addSkillPoints(PlayerId player, int points) {
        if (points > 0) {
            saveSkills(player, skills(player).withPoints(points));
        }
    }

    @Override
    public synchronized Result<SkillTree.State> buy(PlayerId player, String treeId, String nodeId) {
        SkillTree tree = treeId == null ? null : trees.get(treeId);
        if (tree == null) {
            return Result.failure(Error.notFound("Skills.UnknownTree", "There is no skill tree " + treeId + "."));
        }
        return tree.buy(nodeId, skills(player)).onSuccess(next -> {
            saveSkills(player, next);
            syncSkills(player);
        });
    }

    @Override
    public SkillTree.State skills(PlayerId player) {
        return skills.computeIfAbsent(Guard.notNull(player, "player"), skillStore::load);
    }

    @Override
    public synchronized Result<Quest> start(PlayerId player, String questId) {
        return known(questId).onSuccess(quest -> saveQuests(player, quest.started(quests(player))));
    }

    @Override
    public synchronized void signal(PlayerId player, String signal, int amount) {
        Quest.State before = quests(player);
        Quest.State next = before;
        for (Quest quest : quests.values()) {
            next = quest.count(next, signal, amount);
        }
        if (!next.equals(before)) {
            saveQuests(player, next);
        }
        listeners.forEach(listener -> listener.heard(player, signal, amount));
    }

    @Override
    public synchronized Result<Quest> claim(PlayerId player, String questId) {
        return known(questId).flatMap(quest -> {
            Quest.State state = quests(player);
            if (state.claimed().contains(quest.id())) {
                return Result.failure(
                        Error.conflict("Quests.AlreadyClaimed", "You already claimed " + quest.name() + "."));
            }
            if (!quest.done(state)) {
                return Result.failure(Error.conflict("Quests.NotDone", quest.name() + " is not finished yet."));
            }
            saveQuests(player, quest.claimed(state));
            addSkillPoints(player, quest.skillPoints());
            syncQuests(player);
            signal(player, "quest:" + quest.id(), 1);
            return Result.success(quest);
        });
    }

    @Override
    public Quest.State quests(PlayerId player) {
        return questStates.computeIfAbsent(Guard.notNull(player, "player"), questStore::load);
    }

    /** Gives a player who joined what their bought nodes and claimed quests give. */
    public synchronized void load(PlayerId player) {
        syncSkills(player);
        syncQuests(player);
        routineStates.computeIfAbsent(player, routineStore::load);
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
                : Result.failure(Error.notFound("Quests.Unknown", "There is no quest " + questId + "."));
    }

    private void saveSkills(PlayerId player, SkillTree.State next) {
        skills.put(player, next);
        skillStore.save(player, next);
    }

    private void saveQuests(PlayerId player, Quest.State next) {
        questStates.put(player, next);
        questStore.save(player, next);
    }

    private void syncSkills(PlayerId player) {
        List<Contribution> gives = new ArrayList<>();
        for (SkillTree tree : trees()) {
            for (SkillTree.Node node : tree.nodes()) {
                if (skills(player).bought().contains(SkillTree.key(tree.id(), node.id()))) {
                    gives.addAll(node.gives());
                }
            }
        }
        powers.set(player, SKILLS, gives);
    }

    private void syncQuests(PlayerId player) {
        List<Contribution> gives = new ArrayList<>();
        for (Quest quest : registeredQuests()) {
            if (quests(player).claimed().contains(quest.id())) {
                gives.addAll(quest.gives());
            }
        }
        powers.set(player, QUESTS, gives);
    }
}
