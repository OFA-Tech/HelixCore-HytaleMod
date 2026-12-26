package net.ofatech.helixcore.domain.model.tribe;

import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A bush a camp picks for food.
 *
 * @param block the block as it grows back; its ripe state is the one picked
 * @param food the item a new member costs
 */
public record Bush(String block, String food) {

    public static final Bush BERRY = new Bush("Plant_Crop_Berry_Block", "Plant_Fruit_Berries_Red");

    public Bush {
        Guard.notNull(block, "block");
        Guard.notNull(food, "food");
    }

    public static boolean isFood(String item) {
        return BERRY.food().equals(item);
    }

    public String ripe() {
        return "*" + block + "_State_Definitions_StageFinal";
    }
}
