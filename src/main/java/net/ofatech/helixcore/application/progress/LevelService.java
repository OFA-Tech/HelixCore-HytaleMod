package net.ofatech.helixcore.application.progress;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.LevelsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.application.Departures;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute;
import net.ofatech.helixcore.domain.model.progress.Leveling.Rank;
import net.ofatech.helixcore.domain.ports.StateStore;

public final class LevelService implements LevelsApi {

    private static final String ATTRIBUTES = "attributes";
    private static final String RANK = "rank";

    private final StateStore<Leveling.State> store;
    private final PowersApi powers;
    private final ProgressApi progress;
    private final Entries<Attribute> attributes;
    private final Entries<Rank> ranks;
    private final Map<String, Long> rewards = new ConcurrentHashMap<>();
    private final Map<PlayerId, Leveling.State> states = new ConcurrentHashMap<>();
    private final Departures departures = new Departures();
    private volatile Leveling leveling = Leveling.DEFAULT;
    private final Entries<Leveling.Milestone> milestones;
    private volatile java.util.function.BiPredicate<PlayerId, String> chosen = (player, choice) -> false;

    /**
     * @param store where levels are saved
     * @param powers where attributes and ranks give what they give
     * @param progress receives the skill points and signals of a level gained
     */
    public LevelService(Tables tables, StateStore<Leveling.State> store, PowersApi powers, ProgressApi progress) {
        attributes = new Entries<>(tables, "attributes", "Attributes");
        ranks = new Entries<>(tables, "ranks", "Ranks");
        milestones = new Entries<>(tables, "milestones", "Milestones");
        this.store = store;
        this.powers = powers;
        this.progress = progress;
    }

    @Override
    public void configure(Leveling next) {
        leveling = Guard.notNull(next, "leveling");
    }

    @Override
    public Subscription register(String modId, int priority, Attribute attribute) {
        return attributes.put(
                modId, priority, Guard.notNull(attribute, "attribute").id(), attribute);
    }

    @Override
    public Subscription register(String modId, int priority, Rank rank) {
        return ranks.put(modId, priority, Guard.notNull(rank, "rank").id(), rank);
    }

    @Override
    public Subscription register(String modId, int priority, Leveling.Milestone milestone) {
        return milestones.put(
                modId, priority, Guard.notNull(milestone, "milestone").id(), milestone);
    }

    /**
     * @param chosen whether an option is a player's choice in its group, for milestones that need one
     */
    public void choices(java.util.function.BiPredicate<PlayerId, String> chosen) {
        this.chosen = chosen;
    }

    public Collection<Attribute> attributes() {
        return attributes.values();
    }

    public Leveling leveling() {
        return leveling;
    }

    @Override
    public void reward(String signal, long xp) {
        if (xp > 0) {
            rewards.put(Guard.notBlank(signal, "signal"), xp);
        } else {
            rewards.remove(signal);
        }
    }

    /** Called for every signal fired: gives the experience the signal is worth. */
    public void onSignal(PlayerId player, String signal, int amount) {
        // A new class or title can open or close the milestones that need it.
        if (signal.startsWith("choice:")) {
            try (var _ = Later.hold()) {
                synchronized (this) {
                    syncMilestones(player);
                }
            }
        }
        Long xp = rewards.get(signal);
        if (xp != null && amount > 0) {
            addXp(player, xp * amount);
        }
    }

    @Override
    public Leveling.State addXp(PlayerId player, long xp) {
        int gained;
        Leveling.State next;
        try (var _ = Later.hold()) {
            synchronized (this) {
                Leveling.State before = of(player);
                next = leveling.gain(before, xp);
                if (next.equals(before)) {
                    return before;
                }
                gained = next.level() - before.level();
                save(player, next);
                if (gained > 0) {
                    syncRank(player);
                    syncMilestones(player);
                }
            }
        }
        // Outside the lock: a signal may be worth experience itself and come back in here.
        if (gained > 0) {
            progress.addSkillPoints(player, gained * leveling.skillPoints());
            progress.signal(player, "level-up", gained);
            progress.signal(player, "level:" + next.level(), 1);
        }
        return next;
    }

    @Override
    public Result<Leveling.State> spend(PlayerId player, String attributeId, int points) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Attribute attribute = attributeId == null ? null : attributes.get(attributeId);
                if (attribute == null) {
                    return Result.failure(Error.notFound(
                            "Levels.UnknownAttribute",
                            Text.key("helixcore.refusal.levels_unknown_attribute", "There is no attribute {name}.")
                                    .with("name", attributeId)));
                }
                return Leveling.spend(of(player), attribute, points).onSuccess(next -> {
                    save(player, next);
                    syncAttributes(player);
                });
            }
        }
    }

    @Override
    public Leveling.State of(PlayerId player) {
        return states.computeIfAbsent(Guard.notNull(player, "player"), store::load);
    }

    @Override
    public Optional<Rank> rank(PlayerId player) {
        int level = of(player).level();
        return ranks.values().stream()
                .filter(rank -> rank.minLevel() <= level)
                .max(Comparator.comparingInt(Rank::minLevel).thenComparing(Rank::id));
    }

    /** Gives a player who joined what their attributes and rank give. */
    public void load(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                syncAttributes(player);
                syncRank(player);
                syncMilestones(player);
            }
        }
    }

    /** Drops what is kept in memory for a player who left. */
    public void forget(PlayerId player) {
        states.remove(player);
        departures.left(player);
    }

    private void save(PlayerId player, Leveling.State next) {
        states.put(player, next);
        store.save(player, next);
    }

    private void syncAttributes(PlayerId player) {
        var here = departures.stillHere(player);
        Later.run(() -> Newest.give(
                () -> here.getAsBoolean() ? givesAttributes(player) : null,
                gives -> powers.set(player, ATTRIBUTES, gives),
                List.<Contribution>of()));
    }

    private synchronized List<Contribution> givesAttributes(PlayerId player) {
        List<Contribution> gives = new ArrayList<>();
        for (Attribute attribute : attributes()) {
            gives.addAll(attribute.gives(of(player).attributes().getOrDefault(attribute.id(), 0)));
        }
        return gives;
    }

    private void syncMilestones(PlayerId player) {
        var here = departures.stillHere(player);
        Later.run(() -> Newest.give(
                () -> here.getAsBoolean() ? givesMilestones(player) : null,
                gives -> powers.set(player, "milestones", gives),
                List.<Contribution>of()));
    }

    private synchronized List<Contribution> givesMilestones(PlayerId player) {
        int level = of(player).level();
        List<Contribution> gives = new ArrayList<>();
        for (Leveling.Milestone milestone : milestones.values()) {
            if (milestone.minLevel() <= level
                    && milestone
                            .choice()
                            .map(choice -> chosen.test(player, choice))
                            .orElse(true)) {
                gives.addAll(milestone.gives());
            }
        }
        return gives;
    }

    private void syncRank(PlayerId player) {
        var here = departures.stillHere(player);
        Later.run(() -> Newest.give(
                () -> here.getAsBoolean() ? givesRank(player) : null,
                gives -> powers.set(player, RANK, gives),
                List.<Contribution>of()));
    }

    private synchronized List<Contribution> givesRank(PlayerId player) {
        return rank(player).map(Rank::gives).orElse(List.of());
    }
}
