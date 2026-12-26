package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.action.Action;

/** Carries out, in the game, the actions that touch the world. */
public interface ActionWorld {

    /**
     * @param player who the action is run for
     * @param action one of {@code Damage}, {@code Heal}, {@code Effect}, {@code Launch}, {@code Push},
     *     {@code Projectile}, {@code Particles}, {@code Sound}, {@code Animation}, {@code GiveItem},
     *     {@code EnterInstance} or {@code LeaveInstance}; others are ignored
     */
    void run(PlayerId player, Action action);

    /** Whether the player is kept where they are, so a move that did not happen needs no other reason. */
    default boolean holds(PlayerId player) {
        return false;
    }

    /**
     * Carries out an {@code EnterInstance} or {@code LeaveInstance}.
     *
     * @param done hears once, on any thread, whether it got under way
     */
    default void instance(PlayerId player, Action action, java.util.function.Consumer<Boolean> done) {
        run(player, action);
        done.accept(true);
    }
}
