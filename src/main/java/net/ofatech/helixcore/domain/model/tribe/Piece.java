package net.ofatech.helixcore.domain.model.tribe;

import net.ofatech.controlcore.domain.guard.Guard;

/** One block of a hut's design, from the middle of its plot and already turned. {@code y} 0 is just above the ground. */
public record Piece(int x, int y, int z, String block, int rotation) {

    public Piece {
        Guard.notNull(block, "block");
    }
}
