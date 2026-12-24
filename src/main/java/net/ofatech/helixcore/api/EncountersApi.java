package net.ofatech.helixcore.api;

import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;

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
