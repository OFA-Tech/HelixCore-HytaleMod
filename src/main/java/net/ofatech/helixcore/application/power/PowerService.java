package net.ofatech.helixcore.application.power;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Addon;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.kind.KindsService;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.EnergyAccess;
import net.ofatech.helixcore.domain.model.power.Contribution.Look;
import net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.ports.TraitEffects;

/**
 * What every source currently gives every online player. Nothing here is saved: each source (genes, skill trees,
 * other mods) keeps its own state and sets its contributions again when the player comes back.
 */
public final class PowerService implements PowersApi {

    private final AbilityService abilities;
    private final TraitEffects effects;
    private final Entries<Trait> traits;
    private final Map<PlayerId, Map<String, List<Contribution>>> sources = new ConcurrentHashMap<>();
    private final Map<PlayerId, Map<String, Set<String>>> suppressed = new ConcurrentHashMap<>();
    private final Map<PlayerId, Map<String, Map<String, Double>>> scaled = new ConcurrentHashMap<>();
    private final List<Consumer<PlayerId>> listeners = new CopyOnWriteArrayList<>();
    private final Entries<Registered> traitEffects;
    // Until lasting(...) says where the worlds are, nobody is in one.
    private volatile Lasting lasting =
            new Lasting(this::wanted, (holder, work) -> false, Runnable::run, (message, error) -> {});
    private volatile BiConsumer<String, Throwable> errors = (message, error) -> {};
    private volatile KindsService kinds;

    private record Registered(Addon owner, TraitEffect effect) {}

    public PowerService(Tables tables, AbilityService abilities, TraitEffects effects) {
        traits = new Entries<>(tables, "traits", "Traits");
        traitEffects = new Entries<>(tables, "trait-effects", "Trait effects");
        this.abilities = abilities;
        this.effects = effects;
    }

    @Override
    public Subscription register(String modId, int priority, Trait trait) {
        return traits.put(modId, priority, Guard.notNull(trait, "trait").id(), trait);
    }

    @Override
    public Optional<Trait> find(String traitId) {
        return Optional.ofNullable(traits.get(traitId));
    }

    /** @param kinds the kinds of contributions addons registered */
    public void kinds(KindsService kinds) {
        this.kinds = kinds;
        kinds.onContributions(this::settleAll);
    }

    @Override
    public Subscription effect(String modId, int priority, String traitId, TraitEffect effect) {
        Guard.notNull(effect, "effect");
        Subscription entry = traitEffects.put(
                modId,
                priority,
                traitId,
                new Registered(
                        new Addon(
                                "the effect of " + modId + " on the trait " + traitId,
                                (message, error) -> errors.accept(message, error)),
                        effect));
        settleAll();
        return () -> {
            entry.close();
            settleAll();
        };
    }

    // An effect came or went: everyone who has something, or had something done to them, is looked at again.
    private void settleAll() {
        Set<PlayerId> holders = new HashSet<>(sources.keySet());
        holders.addAll(lasting.holders());
        holders.forEach(lasting::changed);
    }

    // What addons should be doing to a holder now.
    private Map<String, Lasting.Wanted> wanted(PlayerId holder) {
        Map<String, Lasting.Wanted> wanted = new TreeMap<>();
        if (kinds != null) {
            for (Contribution contribution : of(holder)) {
                if (contribution instanceof Contribution.Custom custom) {
                    // The fields are part of the key: equal ones count once, others are a thing of their own.
                    kinds.contribution(custom.kind())
                            .ifPresent(found -> wanted.put(
                                    "kind " + custom,
                                    new Lasting.Wanted(
                                            found.addon(),
                                            custom,
                                            () -> found.kind().apply(holder, custom.values()),
                                            () -> found.kind().undo(holder, custom.values()))));
                }
            }
        }
        if (traitEffects.isEmpty()) {
            return wanted;
        }
        traits(holder).forEach((id, value) -> {
            Registered registered = traitEffects.get(id);
            Trait trait = traits.get(id);
            if (registered != null && value != (trait == null ? 0 : trait.base())) {
                wanted.put(
                        "trait " + id,
                        new Lasting.Wanted(
                                registered.owner(),
                                value,
                                () -> registered.effect().apply(holder, value),
                                () -> registered.effect().undo(holder)));
            }
        });
        return wanted;
    }

    /**
     * Says where the effects of addons run.
     *
     * @param worlds runs work on the thread of a holder's world
     * @param away runs what is left to do for a holder who is in no world
     * @param errors receives what an addon threw
     */
    public void lasting(
            Lasting.Worlds worlds, java.util.concurrent.Executor away, BiConsumer<String, Throwable> errors) {
        lasting = new Lasting(this::wanted, worlds, away, errors);
        this.errors = errors;
    }

    void slowUndo(java.time.Duration after) {
        lasting.slow = after;
    }

    public Runnable lasting(Lasting.Worlds worlds, BiConsumer<String, Throwable> errors) {
        // Its own thread: an undo that blocks must hold up nothing else.
        var undo = java.util.concurrent.Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("helixcore-undo").factory());
        lasting(worlds, undo, errors);
        return undo::shutdownNow;
    }

    @Override
    public void set(PlayerId player, String source, List<Contribution> contributions) {
        Guard.notBlank(source, "source");
        List<Contribution> given = List.copyOf(contributions);
        sources.compute(Guard.notNull(player, "player"), (id, bySource) -> {
            Map<String, List<Contribution>> next = bySource == null ? new TreeMap<>() : new TreeMap<>(bySource);
            if (given.isEmpty()) {
                next.remove(source);
            } else {
                next.put(source, given);
            }
            return next;
        });
        if (given.isEmpty()) {
            abilities.setSource(player, source, Set.of());
        }
        refresh(player);
    }

    @Override
    public void suppress(PlayerId player, String source, Set<String> ids) {
        Guard.notBlank(source, "source");
        Set<String> removed = Set.copyOf(ids);
        suppressed.compute(Guard.notNull(player, "player"), (id, bySource) -> {
            Map<String, Set<String>> next = bySource == null ? new TreeMap<>() : new TreeMap<>(bySource);
            if (removed.isEmpty()) {
                next.remove(source);
            } else {
                next.put(source, removed);
            }
            return next;
        });
        refresh(player);
    }

    @Override
    public void scale(PlayerId player, String source, Map<String, Double> factors) {
        Guard.notBlank(source, "source");
        Map<String, Double> given = Map.copyOf(factors);
        scaled.compute(Guard.notNull(player, "player"), (id, bySource) -> {
            Map<String, Map<String, Double>> next = bySource == null ? new TreeMap<>() : new TreeMap<>(bySource);
            if (given.isEmpty()) {
                next.remove(source);
            } else {
                next.put(source, given);
            }
            return next;
        });
        refresh(player);
    }

    // What a trait's total is multiplied by for a player, every source's factor together.
    private double factor(PlayerId player, String traitId) {
        double factor = 1;
        for (Map<String, Double> factors : scaled.getOrDefault(player, Map.of()).values()) {
            factor *= factors.getOrDefault(traitId, factors.getOrDefault("*", 1.0));
        }
        return factor;
    }

    // Everything a player is not to have, whoever said so.
    private Set<String> removed(PlayerId player) {
        Set<String> all = new HashSet<>();
        suppressed.getOrDefault(player, Map.of()).values().forEach(all::addAll);
        return all;
    }

    /** The id a contribution is removed by. */
    public static String idOf(Contribution contribution) {
        return switch (contribution) {
            case AbilityGrant grant -> grant.abilityId();
            case Contribution.TraitBonus bonus -> bonus.traitId();
            case Contribution.SpeciesTag tag -> tag.tag();
            case Contribution.EnergyAccess access -> access.resource();
            case Contribution.EnergyDenied denied -> denied.resource();
            case Contribution.Look look -> look.feature();
            case Contribution.Trail trail -> trail.effectId();
            case Contribution.Custom custom -> custom.kind();
        };
    }

    // Gives every source's abilities again, less the removed ones, and tells the game and the listeners.
    private void refresh(PlayerId player) {
        Set<String> off = removed(player);
        sources.getOrDefault(player, Map.of()).forEach((source, given) -> {
            Set<String> granted = new HashSet<>();
            for (Contribution contribution : given) {
                if (contribution instanceof AbilityGrant grant && !off.contains(grant.abilityId())) {
                    granted.add(grant.abilityId());
                }
            }
            abilities.setSource(player, source, granted);
        });
        // Each by itself: one that fails must not keep the others from hearing.
        guarded("apply the traits of " + player.value(), () -> effects.apply(player, traits(player)));
        guarded("apply what lasts on " + player.value(), () -> lasting.changed(player));
        listeners.forEach(
                listener -> guarded("tell of the powers of " + player.value(), () -> listener.accept(player)));
    }

    private void guarded(String what, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            errors.accept("Could not " + what, e);
        }
    }

    @Override
    public List<Contribution> of(PlayerId player) {
        List<Contribution> all = new ArrayList<>();
        sources.getOrDefault(player, Map.of()).values().forEach(all::addAll);
        Set<String> off = removed(player);
        if (!off.isEmpty()) {
            // Never a species tag: a mix that removed the tag of its own blood would unmake itself, for ever.
            all.removeIf(contribution -> !(contribution instanceof SpeciesTag) && off.contains(idOf(contribution)));
        }
        return all;
    }

    @Override
    public double trait(PlayerId player, String traitId) {
        return traits(player).getOrDefault(traitId, 0.0);
    }

    @Override
    public Map<String, Double> traits(PlayerId player) {
        Map<String, Double> values = combined(of(player));
        traits.values().forEach(trait -> values.putIfAbsent(trait.id(), trait.combine(List.of())));
        if (scaled.containsKey(player)) {
            values.replaceAll((id, value) -> value * factor(player, id));
        }
        return values;
    }

    /** The value of each trait these give a bonus to, combined as the trait says. */
    public Map<String, Double> combined(List<Contribution> gives) {
        Map<String, List<Double>> bonuses = new HashMap<>();
        for (Contribution contribution : gives) {
            if (contribution instanceof TraitBonus bonus) {
                bonuses.computeIfAbsent(bonus.traitId(), id -> new ArrayList<>())
                        .add(bonus.value());
            }
        }
        Map<String, Double> values = new TreeMap<>();
        // A trait nobody registered still counts, its bonuses adding up from zero: that is how the resistance to
        // each of the game's damage causes works without a registration per cause.
        bonuses.forEach((id, given) -> {
            Trait trait = traits.get(id);
            values.put(
                    id,
                    trait == null
                            ? given.stream().mapToDouble(Double::doubleValue).sum()
                            : trait.combine(given));
        });
        return values;
    }

    @Override
    public Set<String> speciesTags(PlayerId player) {
        Set<String> tags = new HashSet<>();
        of(player).forEach(contribution -> {
            if (contribution instanceof SpeciesTag tag) {
                tags.add(tag.tag());
            }
        });
        return tags;
    }

    @Override
    public Set<String> energies(PlayerId player) {
        Set<String> energies = new HashSet<>();
        of(player).forEach(contribution -> {
            if (contribution instanceof EnergyAccess access) {
                energies.add(access.resource());
            }
        });
        return energies;
    }

    @Override
    public Set<String> deniedEnergies(PlayerId player) {
        Set<String> denied = new HashSet<>();
        of(player).forEach(contribution -> {
            if (contribution instanceof Contribution.EnergyDenied energy) {
                denied.add(energy.resource());
            }
        });
        return denied;
    }

    /**
     * @return the particle effects each holder trails right now, for the holders that trail any
     */
    public Map<PlayerId, Set<String>> trailing() {
        Map<PlayerId, Set<String>> trails = new HashMap<>();
        sources.forEach((holder, bySource) -> bySource.values()
                .forEach(gives -> gives.forEach(contribution -> {
                    if (contribution instanceof Contribution.Trail trail) {
                        trails.computeIfAbsent(holder, id -> new HashSet<>()).add(trail.effectId());
                    }
                })));
        return trails;
    }

    @Override
    public Map<String, String> looks(PlayerId player) {
        // Sources are visited in name order, so when two set the same feature the later name wins, every time.
        Map<String, String> looks = new TreeMap<>();
        of(player).forEach(contribution -> {
            if (contribution instanceof Look look) {
                looks.put(look.feature(), look.value());
            }
        });
        return looks;
    }

    /**
     * @param listener called with the player after their contributions changed
     */
    public void onChange(Consumer<PlayerId> listener) {
        listeners.add(listener);
    }

    /** Applies a player's traits to the game again, for when the game put something back to its default. */
    public void reapply(PlayerId player) {
        effects.apply(player, traits(player));
        lasting.reset(player);
    }

    /** Drops what is kept in memory for a player who left. */
    public void forget(PlayerId player) {
        suppressed.remove(player);
        scaled.remove(player);
        sources.remove(player);
        lasting.left(player);
    }
}
