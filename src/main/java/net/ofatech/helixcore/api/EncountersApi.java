package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.world.Home;

/**
 * Hytale's encounters, and what HelixCore pays those who fought in them. Get it with {@link HelixCoreApi#encounters()}.
 *
 * <p>An encounter file pays with the action {@code {"Type": "HelixReward", "Reward": "mypack:den"}}. Each player who
 * fought and is still online gets the signal {@code encounter:mypack:den} and the actions registered for that name,
 * once in a run and not again until the wait is over. Fighting is hurting, or being hurt by, a creature the encounter
 * spawned, or healing someone who fought with a HelixCore action. Standing near does not count.
 */
public interface EncountersApi {

    /**
     * Players were paid for an encounter.
     *
     * @param run the running encounter's entity id
     * @param encounter the encounter's id
     * @param reward the reward's name
     * @param players who was paid
     */
    record Paid(UUID run, String encounter, String reward, Set<PlayerId> players) {
        public Paid {
            players = Set.copyOf(players);
        }
    }

    /**
     * An encounter in a loaded part of a world.
     *
     * @param run its entity id
     * @param encounter the encounter's id
     * @param at where it was when it started or loaded
     */
    record Running(UUID run, String encounter, Home.Spot at) {}

    /**
     * @return the ids of the encounters that can be started, in order
     */
    List<String> installed();

    /**
     * Starts an encounter. Call it from any thread. It never waits: the answer is there at once on the thread of that
     * world, and otherwise comes on that thread. Do not wait for it on another world's thread. It never comes if the
     * world stops first.
     *
     * @param encounter the id of an installed encounter
     * @return the run's entity id; empty if there is no such encounter or the world is not loaded
     */
    CompletableFuture<Optional<UUID>> start(String encounter, Home.Spot at);

    /**
     * Stops a run and removes the creatures it spawned. Nobody is paid for it.
     *
     * @return whether it was running; it comes like the answer of {@link #start}
     */
    CompletableFuture<Boolean> stop(UUID run);

    /**
     * @return every encounter in a loaded part of a world, by encounter id
     */
    List<Running> running();

    /**
     * @param listener told when an encounter starts, also when one is loaded again, which starts its fight over;
     *     in order, on a thread that is not a world's
     */
    void onStart(Consumer<Running> listener);

    /**
     * @param listener told when an encounter is stopped, removed or unloaded; in order, on a thread that is not a
     *     world's
     */
    void onEnd(Consumer<Running> listener);

    default void reward(EncounterReward reward) {
        reward(HelixCoreApi.UNNAMED_MOD, 0, reward);
    }

    /**
     * Registers what a reward name gives. A name nobody registered still fires its signal, with the default wait.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @return close it to take it out again
     */
    Subscription reward(String modId, int priority, EncounterReward reward);

    /**
     * @param run a running encounter's entity id
     * @return who fought in it so far
     */
    Set<PlayerId> fighters(UUID run);

    /**
     * @param listener told after players were paid, in order, on a thread that is not a world's
     */
    void onReward(Consumer<Paid> listener);
}
