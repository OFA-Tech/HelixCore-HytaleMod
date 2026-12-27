package net.ofatech.helixcore.application.creature;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.api.CreaturesApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.creature.Area;
import net.ofatech.helixcore.domain.model.creature.Creature;
import net.ofatech.helixcore.domain.model.creature.Creature.Tactic;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.individual.Individual.Lived;
import net.ofatech.helixcore.domain.ports.ActorFacts;

public final class CreatureService implements CreaturesApi {

    private static final String SOURCE = "creature";

    private final PowersApi powers;
    private final AbilitiesApi abilities;
    private final ActorFacts facts;
    private final RandomGenerator random;
    private final Clock clock;
    private final Consumer<PlayerId> gone;
    private final Entries<Creature> creatures;
    private final Map<PlayerId, Actor> actors = new ConcurrentHashMap<>();
    private volatile Function<PlayerId, OptionalInt> ownLevels = actor -> OptionalInt.empty();
    private volatile Function<String, Optional<Area>> areas = world -> Optional.empty();

    /** One NPC in the world: what it is, its level, and when each of its tactics may be used again. */
    private static final class Actor {
        final Creature creature;
        final int level;
        final Map<String, Instant> ready = new HashMap<>();

        Actor(Creature creature, int level) {
            this.creature = creature;
            this.level = level;
        }
    }

    /**
     * @param powers where a creature's contributions go
     * @param abilities used to make a creature use its abilities
     * @param facts what tactics ask about an NPC
     * @param random picks the level between a creature's lowest and highest
     * @param clock the time
     * @param gone called with an NPC that left the world, to drop everything kept for it
     */
    public CreatureService(
            Tables tables,
            PowersApi powers,
            AbilitiesApi abilities,
            ActorFacts facts,
            RandomGenerator random,
            Clock clock,
            Consumer<PlayerId> gone) {
        creatures = new Entries<>(tables, "creatures", "Creatures");
        this.powers = powers;
        this.abilities = abilities;
        this.facts = facts;
        this.random = random;
        this.clock = clock;
        this.gone = gone;
    }

    /**
     * @param levels the level of an NPC that has one of its own, whatever its creature allows; empty for all others
     */
    public void ownLevels(Function<PlayerId, OptionalInt> levels) {
        ownLevels = Guard.notNull(levels, "levels");
    }

    /**
     * @param areas the level range of a world, or empty; used when a wild creature first gets its level
     */
    public void areas(Function<String, Optional<Area>> areas) {
        this.areas = Guard.notNull(areas, "areas");
    }

    @Override
    public Subscription register(String modId, int priority, Creature creature) {
        return creatures.put(
                modId, priority, Guard.notNull(creature, "creature").role(), creature);
    }

    /**
     * @param role an NPC role
     * @return whether NPCs of that role are creatures, so the game side knows which NPCs to tell about
     */
    public boolean known(String role) {
        return role != null && creatures.containsKey(role);
    }

    /**
     * @param role an NPC role
     * @return how creatures of that role remember players; empty if they do not
     */
    public Optional<CreatureMemory.Rules> memory(String role) {
        Creature creature = creatures.get(role);
        return creature == null ? Optional.empty() : creature.memory();
    }

    @Override
    public OptionalInt level(PlayerId actor) {
        Actor found = actors.get(actor);
        return found == null ? OptionalInt.empty() : OptionalInt.of(found.level);
    }

    public int appeared(PlayerId actor, String role, int saved, String world) {
        return appeared(actor, role, new Lived(saved, CreatureMemory.EMPTY), world, true)
                .level();
    }

    /**
     * An NPC of a registered role entered the world: it gets its level and what its creature gives.
     *
     * @param saved the level and memory it kept
     * @param world the world it spawns in; null when it is not in one
     * @param wild whether it is a wild creature
     * @return what it has now, to be saved with it
     */
    public Lived appeared(PlayerId actor, String role, Lived saved, String world, boolean wild) {
        Creature creature = creatures.get(role);
        if (creature == null) {
            return saved;
        }
        OptionalInt own = ownLevels.apply(actor);
        Optional<Area> area = wild && own.isEmpty() ? areas.apply(world) : Optional.empty();
        int lowest = area.map(Area::lowest).orElse(creature.minLevel());
        int highest = area.map(Area::highest).orElse(creature.maxLevel());
        boolean fresh = saved.level() <= 0;
        int level;
        if (own.isPresent()) {
            level = own.getAsInt();
        } else if (fresh) {
            level = lowest + random.nextInt(highest - lowest + 1);
        } else {
            level = saved.areaLevel() || area.isPresent() ? saved.level() : Math.clamp(saved.level(), lowest, highest);
        }
        actors.put(actor, new Actor(creature, level));
        powers.set(actor, SOURCE, creature.at(level));
        return new Lived(level, saved.memory(), fresh ? area.isPresent() : saved.areaLevel());
    }

    /** An NPC left the world: everything kept for it is dropped. */
    public void left(PlayerId actor) {
        if (actors.remove(actor) != null) {
            powers.set(actor, SOURCE, List.of());
            gone.accept(actor);
        }
    }

    /** Lets every fighting creature use the abilities whose tactics are due; called every second. */
    public void tick() {
        Instant now = clock.instant();
        actors.forEach((id, actor) -> {
            if (actor.creature.tactics().isEmpty() || !facts.fighting(id)) {
                return;
            }
            double health = facts.healthFraction(id);
            for (Tactic tactic : actor.creature.tactics()) {
                Instant ready = actor.ready.get(tactic.abilityId());
                boolean due = ready == null || !now.isBefore(ready);
                boolean hurtEnough = tactic.healthBelow() >= 1 || health < tactic.healthBelow();
                // The wait starts only when the ability was really used, so a cooldown does not waste a turn.
                if (due && hurtEnough && abilities.use(id, tactic.abilityId()).isSuccess()) {
                    actor.ready.put(tactic.abilityId(), now.plus(tactic.every()));
                }
            }
        });
    }
}
