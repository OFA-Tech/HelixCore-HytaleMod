package net.ofatech.helixcore.domain.model.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PieceTest {

    private static Piece piece(int y, String block) {
        return new Piece(0, y, 0, block, 0);
    }

    @Test
    void aHutIsWhatStandsOnTheGroundWithoutTheLandTheDesignBringsAlong() {
        List<Piece> hut = Piece.hut(List.of(
                piece(2, "Cloth_Roof_Leather"),
                piece(1, "*Cloth_Roof_Leather_State_Definitions_Corner_Right"),
                piece(-1, "Wood_Softwood_Planks"),
                piece(0, "Rock_Stone"),
                piece(0, "Soil_Pathway"),
                piece(0, "*Soil_Dirt_State"),
                piece(1, "Empty"),
                piece(0, "Wood_Beech_Trunk")));

        assertThat(hut)
                .extracting(Piece::block)
                .containsExactly(
                        "Wood_Beech_Trunk", "*Cloth_Roof_Leather_State_Definitions_Corner_Right", "Cloth_Roof_Leather");
    }
}
