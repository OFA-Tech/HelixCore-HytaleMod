package net.ofatech.helixcore.domain.model.power;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/** Which of the game's colours a colour id on a body part means. */
public final class SwatchColour {

    private static final List<String> HAIR = List.of("haircut", "eyebrows", "facialHair");

    private SwatchColour() {}

    /**
     * @param eyes the eye colour of that name; null when there is none
     * @param sets the game's gradient sets by name
     * @param in the colour of that name in a set; null when the set lacks it, empty when it has no colour
     */
    public static <S> Optional<String> of(
            String feature, Supplier<String[]> eyes, Map<String, S> sets, Function<S, String[]> in) {
        String[] found = feature.equals("eyes") ? eyes.get() : null;
        if (found == null) {
            // Hair and skin share colour names, so the set that fits the part is asked first.
            S own = sets.get(HAIR.contains(feature) ? "Hair" : "Skin");
            found = own == null ? null : in.apply(own);
        }
        if (found == null) {
            found = sets.values().stream()
                    .map(in)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }
        return found == null || found.length == 0 ? Optional.empty() : Optional.of(found[0]);
    }
}
