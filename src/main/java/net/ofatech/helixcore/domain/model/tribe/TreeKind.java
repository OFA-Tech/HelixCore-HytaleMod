package net.ofatech.helixcore.domain.model.tribe;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A tree a camp may cut, because a sapling grows it again.
 *
 * @param woods the kinds of wood in it, as in {@code Wood_<kind>_Trunk}
 * @param leaves its leaf blocks
 */
public record TreeKind(String sapling, Set<String> woods, Set<String> leaves) {

    public TreeKind {
        Guard.notNull(sapling, "sapling");
        woods = Set.copyOf(woods);
        leaves = Set.copyOf(leaves);
    }

    /** The trees of the game's own saplings, read from their growth stages in 0.8.3. */
    public static List<TreeKind> standard() {
        List<TreeKind> all = new ArrayList<>();
        for (String own : List.of(
                "Apple",
                "Ash",
                "Aspen",
                "Azure",
                "Bamboo",
                "Banyan",
                "Birch",
                "Camphor",
                "Cedar",
                "Crystal",
                "Dry",
                "Fig_Blue",
                "Fire",
                "Jungle",
                "Oak",
                "Palo",
                "Petrified",
                "Poisoned",
                "Redwood",
                "Sallow",
                "Spiral",
                "Stormbark",
                "Windwillow",
                "Wisteria_Wild")) {
            all.add(of(own, own, "Plant_Leaves_" + own));
        }
        all.add(of("Amber", "Amber", "Plant_Leaves_Goldentree"));
        all.add(of("Bottletree", "Bottletree", "Plant_Leaves_Bottle"));
        all.add(of("Gumboab", "Gumboab", "Plant_Leaves_Bottle"));
        all.add(of("Ice", "Ice", "Plant_Leaves_Frostwood"));
        all.add(new TreeKind("Plant_Sapling_Beech", Set.of("Beech", "Oak"), Set.of("Plant_Leaves_Beech")));
        all.add(new TreeKind("Plant_Sapling_Maple", Set.of("Maple", "Ash", "Oak"), Set.of("Plant_Leaves_Maple")));
        all.add(new TreeKind(
                "Plant_Sapling_Spruce", Set.of("Fir"), Set.of("Plant_Leaves_Fir", "Plant_Leaves_Fir_Tip")));
        all.add(new TreeKind(
                "Plant_Sapling_Spruce_Frozen",
                Set.of("Fir"),
                Set.of("Plant_Leaves_Fir_Snow", "Plant_Leaves_Fir_Tip_Snow")));
        return List.copyOf(all);
    }

    private static TreeKind of(String sapling, String wood, String leaves) {
        return new TreeKind("Plant_Sapling_" + sapling, Set.of(wood), Set.of(leaves));
    }
}
