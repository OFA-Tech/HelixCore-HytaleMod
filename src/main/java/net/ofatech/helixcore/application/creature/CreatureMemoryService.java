package net.ofatech.helixcore.application.creature;

import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Learning;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Rules;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.View;
import net.ofatech.helixcore.domain.ports.ActorFacts;
import net.ofatech.helixcore.domain.ports.Nearby;

/** What the creatures in the world remember about players, and what teaches them. */
public final class CreatureMemoryService {

    private static final int TICKS_A_MINUTE = 60;

    private record Known(String role, Rules rules, CreatureMemory memory) {}

    private final Clock clock;
    private final Nearby nearby;
    private final ActorFacts facts;
    private final BiConsumer<PlayerId, CreatureMemory> save;
    private final Map<PlayerId, Known> known = new ConcurrentHashMap<>();
    private int ticks;

    /**
     * @param nearby finds the creatures near a player or a kill
     * @param facts whether a creature is fighting
     * @param save receives a creature's memory each time it changes
     */
    public CreatureMemoryService(
            Clock clock, Nearby nearby, ActorFacts facts, BiConsumer<PlayerId, CreatureMemory> save) {
        this.clock = clock;
        this.nearby = nearby;
        this.facts = facts;
        this.save = save;
    }

    /** A creature whose kind remembers players entered the world, with what was saved on it. */
    public void appeared(PlayerId creature, String role, Rules rules, CreatureMemory memory) {
        known.put(creature, new Known(role, rules, memory));
    }

    public void left(PlayerId creature) {
        known.remove(creature);
    }

    /**
     * @param part the part of its full health the hit took, 0 to 1
     */
    public void hurt(PlayerId creature, PlayerId player, double part) {
        learn(creature, player, what -> what.hurtFamiliarity(), what -> -Math.max(what.hurtRegard(), part));
    }

    /** A player killed a creature: those of its kind that are near enough remember it. */
    public void killed(PlayerId player, PlayerId victim) {
        Known dead = known.get(victim);
        if (dead == null) {
            return;
        }
        Set<UUID> kin = new HashSet<>();
        known.forEach((id, other) -> {
            if (!id.equals(victim) && other.role().equals(dead.role())) {
                kin.add(id.value());
            }
        });
        for (UUID witness :
                nearby.near(victim.value(), kin, dead.rules().learning().killRadius())) {
            learn(PlayerId.of(witness), player, Learning::killFamiliarity, what -> -what.killRegard());
        }
    }

    /** Creatures get to know the players who stay near them; called every second, acts once a minute. */
    public void tick(Collection<PlayerId> players) {
        if (++ticks % TICKS_A_MINUTE != 0) {
            return;
        }
        Map<Double, Set<UUID>> calm = new HashMap<>();
        known.forEach((id, creature) -> {
            if (!facts.fighting(id)) {
                calm.computeIfAbsent(creature.rules().learning().nearRadius(), radius -> new HashSet<>())
                        .add(id.value());
            }
        });
        for (PlayerId player : players) {
            calm.forEach((radius, creatures) -> {
                for (UUID creature : nearby.near(player.value(), creatures, radius)) {
                    learn(PlayerId.of(creature), player, Learning::nearFamiliarity, what -> 0);
                }
            });
        }
    }

    /**
     * @return what the creature makes of the player now; safe to ask from any thread
     */
    public View view(PlayerId creature, PlayerId player) {
        Known creatureKnown = known.get(creature);
        return creatureKnown == null
                ? View.NONE
                : creatureKnown.memory().view(player.value(), clock.instant(), creatureKnown.rules());
    }

    private void learn(
            PlayerId creature,
            PlayerId player,
            ToDoubleFunction<Learning> familiarity,
            ToDoubleFunction<Learning> regard) {
        Known after = known.computeIfPresent(creature, (id, before) -> {
            Learning what = before.rules().learning();
            return new Known(
                    before.role(),
                    before.rules(),
                    before.memory()
                            .change(
                                    player.value(),
                                    familiarity.applyAsDouble(what),
                                    regard.applyAsDouble(what),
                                    clock.instant(),
                                    before.rules()));
        });
        if (after != null) {
            save.accept(creature, after.memory());
        }
    }
}
