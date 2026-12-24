package net.ofatech.helixcore.domain.ports;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;

/**
 * Moves stacks in and out of a player's bag, and says when the player's file has it. Nothing here waits or throws.
 *
 * <p>A move answers {@code true} when it is done and in the player's file, and {@code false} when nothing moved. It
 * fails only when the bag did change and the file is uncertain.
 */
public interface ItemMover {

    /**
     * @param item the part of the stack that would move, as the game writes it
     * @param count how many that are
     * @param worn whether it lost durability
     */
    record Stack(Stored item, int count, boolean worn) {}

    /**
     * @param most take no more than this of the stack
     * @return what the player holds, or why it cannot be moved
     */
    CompletableFuture<Result<Stack>> inHand(PlayerId player, int most);

    /**
     * Takes that stack out of the player's hand, if it is still exactly that.
     *
     * @param number saved with the player's bag, to tell later whether the file has this move
     */
    CompletableFuture<Boolean> take(PlayerId player, Stack exactly, long number);

    /** Puts a whole stack in the player's bag, if all of it fits. */
    CompletableFuture<Boolean> give(PlayerId player, Stored item, long number);

    /**
     * Saves the player again and moves nothing.
     *
     * @return whether the player is in the file as they are now
     */
    CompletableFuture<Boolean> save(PlayerId player);

    /**
     * @return the number of the last move in the player's bag, 0 if there was none; empty if it cannot be read now
     */
    CompletableFuture<Optional<Long>> lastNumber(PlayerId player);
}
