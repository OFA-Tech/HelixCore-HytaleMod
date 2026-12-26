package net.ofatech.helixcore.application.action;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ConstructsApi;
import net.ofatech.helixcore.domain.model.action.Blueprint;
import net.ofatech.helixcore.domain.ports.ConstructWorld;
import net.ofatech.helixcore.domain.ports.StateStore;

/**
 * Keeps the constructs players designed. A player builds something out of any blocks, saves its shape as a
 * blueprint, chooses one, and their construct power rebuilds it out of the power's own block.
 */
public final class ConstructService implements ConstructsApi {

    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N} _-]{1,32}");

    private final StateStore<Blueprint.State> store;
    private final ConstructWorld world;
    private final Map<PlayerId, Blueprint.State> states = new ConcurrentHashMap<>();

    public ConstructService(StateStore<Blueprint.State> store, ConstructWorld world) {
        this.store = store;
        this.world = world;
    }

    /**
     * Saves the shape of what stands in front of a player as a blueprint, in place of one with the same name,
     * and makes it the chosen one.
     *
     * @param size the side of the cube that is looked at, from 1 to {@link Blueprint#LARGEST}
     * @return the blueprint, or {@code Constructs.BadName}, {@code Constructs.BadSize}, {@code Constructs.Empty},
     *     {@code Constructs.TooLarge} or {@code Constructs.Full}
     */
    @Override
    public Result<Blueprint> save(PlayerId player, String name, int size) {
        if (name == null || !NAME.matcher(name).matches()) {
            return Result.failure(Error.validation(
                    "Constructs.BadName",
                    Text.key(
                            "helixcore.refusal.constructs_bad_name",
                            "A construct's name is 1 to 32 letters, digits, spaces, - or _.")));
        }
        if (size < 1 || size > Blueprint.LARGEST) {
            return Result.failure(Error.validation(
                    "Constructs.BadSize",
                    Text.key("helixcore.refusal.constructs_bad_size", "The size goes from 1 to {largest}.")
                            .with("largest", Blueprint.LARGEST)));
        }
        List<Blueprint.Cell> cells = world.scan(player, size);
        if (cells.isEmpty()) {
            return Result.failure(Error.conflict(
                    "Constructs.Empty",
                    Text.key(
                                    "helixcore.refusal.constructs_empty",
                                    "There is nothing built in the {size} blocks in front of you.")
                            .with("size", size)));
        }
        if (cells.size() > Blueprint.MOST_CELLS) {
            return Result.failure(Error.conflict(
                    "Constructs.TooLarge",
                    Text.key(
                                    "helixcore.refusal.constructs_too_large",
                                    "That is {blocks} blocks; a construct has {most} at most.")
                            .with("blocks", cells.size(), "most", Blueprint.MOST_CELLS)));
        }
        return keep(player, name, cells);
    }

    private synchronized Result<Blueprint> keep(PlayerId player, String name, List<Blueprint.Cell> cells) {
        Blueprint.State state = of(player);
        if (state.find(name).isEmpty() && state.saved().size() >= Blueprint.MOST_SAVED) {
            return Result.failure(Error.conflict(
                    "Constructs.Full",
                    Text.key(
                                    "helixcore.refusal.constructs_full",
                                    "You keep {most} constructs at most; delete one first.")
                            .with("most", Blueprint.MOST_SAVED)));
        }
        Blueprint blueprint = new Blueprint(name, cells);
        put(player, state.with(blueprint).choosing(name));
        return Result.success(blueprint);
    }

    /**
     * @return the blueprint that is now the one the player's construct power builds, or
     *     {@code Constructs.Unknown}
     */
    @Override
    public synchronized Result<Blueprint> choose(PlayerId player, String name) {
        return of(player)
                .find(name)
                .map(blueprint -> {
                    put(player, of(player).choosing(blueprint.name()));
                    return Result.success(blueprint);
                })
                .orElseGet(() -> Result.failure(unknown(name)));
    }

    /**
     * @return the blueprint that was deleted, or {@code Constructs.Unknown}
     */
    @Override
    public synchronized Result<Blueprint> delete(PlayerId player, String name) {
        return of(player)
                .find(name)
                .map(blueprint -> {
                    put(player, of(player).without(blueprint.name()));
                    return Result.success(blueprint);
                })
                .orElseGet(() -> Result.failure(unknown(name)));
    }

    /**
     * Builds the player's chosen construct in front of them.
     *
     * @param blockId the kind of block it is built of
     * @param lasts how long it stays
     * @return the blueprint that was built, or {@code Constructs.NoneChosen}
     */
    public Result<Blueprint> summon(PlayerId player, String blockId, Duration lasts) {
        Blueprint.State state = of(player);
        return state.find(state.chosen())
                .map(blueprint -> {
                    world.build(player, blueprint.cells(), blockId, lasts);
                    return Result.success(blueprint);
                })
                .orElseGet(() -> Result.failure(Error.conflict(
                        "Constructs.NoneChosen",
                        Text.key(
                                "helixcore.refusal.constructs_none_chosen",
                                "You have not chosen a construct; save or choose one first."))));
    }

    @Override
    public Blueprint.State of(PlayerId player) {
        return states.computeIfAbsent(player, store::load);
    }

    /** Drops what is kept in memory for a player who left. */
    public void forget(PlayerId player) {
        states.remove(player);
    }

    private void put(PlayerId player, Blueprint.State next) {
        states.put(player, next);
        store.save(player, next);
    }

    private static Error unknown(String name) {
        return Error.notFound(
                "Constructs.Unknown",
                Text.key("helixcore.refusal.constructs_unknown", "You have no construct called {name}.")
                        .with("name", name));
    }
}
