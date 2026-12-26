package net.ofatech.helixcore.application.progress;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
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
import net.ofatech.helixcore.domain.ports.MaximumStore;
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
    private final Map<String, Leveling.Maximum> maximums = new TreeMap<>();
    private final Set<PlayerId> here = ConcurrentHashMap.newKeySet();
    private MaximumStore maximumStore;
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

    /** Where what admins set is kept; what is saved there applies from now. */
    public synchronized void maximums(MaximumStore store) {
        maximumStore = store;
        store.load().forEach(one -> maximums.put(one.attributeId() + " " + one.traitId(), one));
    }

    @Override
    public Result<Void> setMaximum(String attributeId, String traitId, double bonus) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Attribute attribute = attributeId == null ? null : attributes.get(attributeId);
                if (attribute == null) {
                    return Result.failure(unknownAttribute(attributeId));
                }
                if (attribute.scales().stream()
                        .noneMatch(scale -> scale.traitId().equals(traitId))) {
                    return Result.failure(unknownTrait(attribute.name(), traitId));
                }
                if (!Double.isFinite(bonus)) {
                    return Result.failure(badBonus());
                }
                var next = new TreeMap<>(maximums);
                next.put(attributeId + " " + traitId, new Leveling.Maximum(attributeId, traitId, bonus));
                return keep(next);
            }
        }
    }

    @Override
    public Result<Void> clearMaximum(String attributeId, String traitId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                var next = new TreeMap<>(maximums);
                // Kept for a pack that is not loaded: it can still be taken out.
                if (next.remove(attributeId + " " + traitId) != null) {
                    return keep(next);
                }
                Attribute attribute = attributeId == null ? null : attributes.get(attributeId);
                if (attribute == null) {
                    return Result.failure(unknownAttribute(attributeId));
                }
                return attribute.scales().stream()
                                .anyMatch(scale -> scale.traitId().equals(traitId))
                        ? Result.success(null)
                        : Result.failure(unknownTrait(attribute.name(), traitId));
            }
        }
    }

    @Override
    public synchronized Result<List<Leveling.Maximum>> maximums(String attributeId) {
        Attribute attribute = attributeId == null ? null : attributes.get(attributeId);
        if (attribute == null) {
            return Result.failure(unknownAttribute(attributeId));
        }
        Map<String, Double> set = setFor(attributeId);
        return Result.success(attribute.scales().stream()
                .map(scale -> new Leveling.Maximum(
                        attributeId,
                        scale.traitId(),
                        set.getOrDefault(scale.traitId(), scale.base() + scale.perPoint() * attribute.max())))
                .toList());
    }

    /**
     * What {@code /hx-attribute-max} does: with no trait and value it lists, {@code default} goes back to the pack.
     *
     * @param traitId the trait, or empty
     * @param value a number, {@code default}, or empty
     * @return the lines to tell the admin
     */
    public Result<List<Text>> maximumCommand(String attributeId, String traitId, String value) {
        // Before the lookup: a value kept for a pack that is not loaded can still be taken out.
        boolean clears = !traitId.isEmpty() && value.equalsIgnoreCase("default");
        if (clears && (attributeId == null || !attributes.containsKey(attributeId))) {
            var cleared = clearMaximum(attributeId, traitId);
            return cleared.isSuccess()
                    ? Result.success(List.of(Text.key(
                                    "helixcore.command.attribute_max_cleared",
                                    "The value set for {attribute}, {trait}, was removed.")
                            .with("attribute", attributeId, "trait", traitId)))
                    : Result.failure(cleared.error());
        }
        var listed = maximums(attributeId);
        if (!listed.isSuccess()) {
            return Result.failure(listed.error());
        }
        Attribute attribute = attributes.get(attributeId);
        if (traitId.isEmpty() && value.isEmpty()) {
            return Result.success(listed.value().stream()
                    .map(one -> Text.key("helixcore.command.attribute_max_line", "{trait}: {value} at {max} points")
                            .with("trait", one.traitId(), "value", one.bonus(), "max", attribute.max()))
                    .toList());
        }
        if (traitId.isEmpty() || value.isEmpty()) {
            return Result.failure(Error.validation(
                    "Levels.BothOrNeither",
                    Text.key(
                            "helixcore.refusal.levels_both_or_neither", "Give both --trait and --value, or neither.")));
        }
        Result<Void> done;
        if (value.equalsIgnoreCase("default")) {
            done = clearMaximum(attributeId, traitId);
        } else {
            double bonus;
            try {
                bonus = Double.parseDouble(value);
            } catch (NumberFormatException e) {
                return Result.failure(badBonus());
            }
            done = setMaximum(attributeId, traitId, bonus);
        }
        if (!done.isSuccess()) {
            return Result.failure(done.error());
        }
        double now = maximums(attributeId).value().stream()
                .filter(one -> one.traitId().equals(traitId))
                .findFirst()
                .orElseThrow()
                .bonus();
        return Result.success(List.of(
                Text.key("helixcore.command.attribute_max_set", "{name} at {max} points now gives {trait}: {value}.")
                        .with("name", attribute.name(), "max", attribute.max(), "trait", traitId, "value", now)));
    }

    private Map<String, Double> setFor(String attributeId) {
        Map<String, Double> set = new HashMap<>();
        maximums.values().stream()
                .filter(one -> one.attributeId().equals(attributeId))
                .forEach(one -> set.put(one.traitId(), one.bonus()));
        return set;
    }

    // Saved first: what could not be saved does not apply.
    private Result<Void> keep(Map<String, Leveling.Maximum> next) {
        if (maximumStore != null && !maximumStore.save(List.copyOf(next.values()))) {
            return Result.failure(Error.conflict(
                    "Levels.NotSaved",
                    Text.key("helixcore.refusal.levels_not_saved", "That could not be saved, so nothing changed.")));
        }
        maximums.clear();
        maximums.putAll(next);
        here.forEach(this::syncAttributes);
        return Result.success(null);
    }

    private static Error unknownAttribute(String attributeId) {
        return Error.notFound(
                "Levels.UnknownAttribute",
                Text.key("helixcore.refusal.levels_unknown_attribute", "There is no attribute {name}.")
                        .with("name", attributeId));
    }

    private static Error unknownTrait(String attribute, String traitId) {
        return Error.notFound(
                "Levels.UnknownTrait",
                Text.key("helixcore.refusal.levels_unknown_trait", "{name} does not raise {trait}.")
                        .with("name", attribute, "trait", traitId));
    }

    private static Error badBonus() {
        return Error.validation(
                "Levels.BadBonus", Text.key("helixcore.refusal.levels_bad_bonus", "The value must be a number."));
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
                    return Result.failure(unknownAttribute(attributeId));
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
                here.add(player);
                syncAttributes(player);
                syncRank(player);
                syncMilestones(player);
            }
        }
    }

    /** Drops what is kept in memory for a player who left. */
    public void forget(PlayerId player) {
        here.remove(player);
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
            gives.addAll(
                    attribute.gives(of(player).attributes().getOrDefault(attribute.id(), 0), setFor(attribute.id())));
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
