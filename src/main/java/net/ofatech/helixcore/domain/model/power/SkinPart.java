package net.ofatech.helixcore.domain.model.power;

/**
 * How a {@link Contribution.Look} changes one part of a character's skin. The game writes a part as
 * {@code asset.colour} or {@code asset.colour.variant}; its parts are drawn in grayscale and coloured by that
 * colour id, so changing only the colour recolours whatever the player chose.
 */
public final class SkinPart {

    private SkinPart() {}

    /**
     * @param current the part the character has now, for example {@code Eyes_Almond.Blue}; may be {@code null}
     * @param look the look's value: a colour id such as {@code Red} keeps the player's part and recolours it; a
     *     value with a dot such as {@code Horns_Ram.Black} replaces the whole part
     * @return the part to show; {@code current} unchanged when there is nothing to recolour
     */
    public static String apply(String current, String look) {
        if (look == null || look.isBlank()) {
            return current;
        }
        if (look.contains(".")) {
            return look;
        }
        if (current == null || current.isBlank()) {
            return current;
        }
        String[] parts = current.split("\\.", -1);
        String variant = parts.length > 2 ? "." + parts[2] : "";
        return parts[0] + "." + look + variant;
    }
}
