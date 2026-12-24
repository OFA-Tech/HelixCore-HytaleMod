package net.ofatech.helixcore.application.rival;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.rival.Killer;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import net.ofatech.helixcore.domain.model.rival.RivalChoice;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import net.ofatech.helixcore.domain.ports.RivalFacts;
import net.ofatech.helixcore.domain.ports.RivalStore;
import net.ofatech.helixcore.domain.ports.StateStore;

/** The rivals there are, and what happens to them. */
public final class RivalService {

    /** Players below this level are too new to be hunted. */
    private static final int LEAST_LEVEL = 5;

    private static final int MOST_PER_PLAYER = 3;

    private final Entries<RivalKind> kinds;
    private final RivalStore store;
    private final StateStore<RivalChoice> choices;
    private final RivalFacts facts;
    private final BooleanSupplier on;
    private final BiConsumer<PlayerId, String> notices;
    private final RandomGenerator random;
    private final Clock clock;
    private final Map<UUID, Rival> rivals = new ConcurrentHashMap<>();

    /**
     * No visit outlives the server: a rival that was coming or out is away again.
     *
     * @param choices what each player chose about rivals
     * @param on whether an admin switched rivals on
     * @param notices tells a player something about one of their rivals
     */
    public RivalService(
            Tables tables,
            RivalStore store,
            StateStore<RivalChoice> choices,
            RivalFacts facts,
            BooleanSupplier on,
            BiConsumer<PlayerId, String> notices,
            RandomGenerator random,
            Clock clock) {
        kinds = new Entries<>(tables, "rivals", "Rivals");
        this.store = store;
        this.choices = choices;
        this.facts = facts;
        this.on = on;
        this.notices = notices;
        this.random = random;
        this.clock = clock;
        Collection<Rival> saved = store.load();
        for (Rival rival : saved) {
            if (!(rival.state() instanceof State.Ended)) {
                rivals.put(rival.id(), rival.left(clock.instant()));
            }
        }
        if (!List.copyOf(rivals.values()).containsAll(saved)) {
            store.save(all());
        }
    }

    /**
     * @param role the game's NPC role that becomes rivals this way
     */
    public Subscription register(String modId, int priority, String role, RivalKind kind) {
        return kinds.put(modId, priority, role, Guard.notNull(kind, "kind"));
    }

    /**
     * A creature killed a player.
     *
     * @return the rival it became, already saved; only then may the creature be taken out of the world
     */
    public synchronized Optional<Rival> killed(PlayerId player, Killer killer) {
        RivalKind kind = kinds.get(killer.role());
        List<Rival> theirs = of(player);
        if (kind == null
                || !on.getAsBoolean()
                || !killer.free()
                || isBody(killer.body())
                || choices.load(player).refused()
                || facts.level(player) < LEAST_LEVEL
                || facts.dueling(player)
                || theirs.size() >= MOST_PER_PLAYER
                || random.nextDouble() >= kind.chance()) {
            return Optional.empty();
        }
        Rival made = Rival.made(
                UUID.randomUUID(), player, killer.role(), name(kind, theirs), killer.level(), clock.instant());
        rivals.put(made.id(), made);
        if (!store.save(all())) {
            rivals.remove(made.id());
            return Optional.empty();
        }
        notices.accept(player, made.name() + " killed you and will remember it.");
        return Optional.of(made);
    }

    private boolean isBody(UUID entity) {
        return rivals.values().stream()
                .anyMatch(rival ->
                        rival.state() instanceof State.Out out && out.body().equals(entity));
    }

    /** A name none of the player's other rivals has, while there is one. */
    private String name(RivalKind kind, List<Rival> theirs) {
        List<String> free = new ArrayList<>(kind.names());
        theirs.forEach(rival -> free.remove(rival.name()));
        List<String> names = free.isEmpty() ? kind.names() : free;
        return names.get(random.nextInt(names.size()));
    }

    public List<Rival> all() {
        return new ArrayList<>(rivals.values());
    }

    public List<Rival> of(PlayerId player) {
        return rivals.values().stream()
                .filter(rival -> rival.player().equals(player))
                .toList();
    }

    /**
     * @param body the entity id of a body that carries the rival's id
     * @return whether that body is the rival's own; any other is a leftover and must go
     */
    public boolean belongs(UUID rival, UUID body) {
        Rival known = rivals.get(rival);
        return known != null
                && known.state() instanceof State.Out out
                && out.body().equals(body);
    }
}
