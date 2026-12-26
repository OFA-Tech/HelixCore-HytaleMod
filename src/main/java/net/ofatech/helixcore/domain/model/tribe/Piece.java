package net.ofatech.helixcore.domain.model.tribe;

import java.util.Comparator;
import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;

/** One block of a hut's design, from the middle of its plot and already turned. {@code y} 0 is just above the ground. */
public record Piece(int x, int y, int z, String block, int rotation) {

    public Piece {
        Guard.notNull(block, "block");
    }

    /**
     * What a camp builds of a design made for new land: what stands on the ground, without the earth and rock the design
     * brings along. Lowest first.
     */
    public static List<Piece> hut(List<Piece> design) {
        return design.stream()
                .filter(piece -> piece.y >= 0 && !piece.isLand())
                .sorted(Comparator.comparingInt(Piece::y))
                .toList();
    }

    private boolean isLand() {
        String id = block.startsWith("*") ? block.substring(1) : block;
        return id.equals("Empty") || id.startsWith("Rock_") || id.startsWith("Soil_");
    }
}
