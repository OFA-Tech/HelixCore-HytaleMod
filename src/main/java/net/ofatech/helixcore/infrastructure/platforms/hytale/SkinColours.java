package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.server.core.cosmetics.CosmeticRegistry;
import com.hypixel.hytale.server.core.cosmetics.CosmeticsModule;
import java.util.Optional;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.SwatchColour;

/** The game's own colour for a colour id on a body part, for drawing a swatch. */
final class SkinColours {

    private SkinColours() {}

    static Optional<String> hex(Contribution.Look colour) {
        CosmeticRegistry registry = CosmeticsModule.get().getRegistry();
        return SwatchColour.of(
                colour.feature(),
                () -> {
                    var eyes = registry.getEyeColors().get(colour.value());
                    return eyes == null ? null : drawn(eyes.getBaseColor());
                },
                registry.getGradientSets(),
                set -> {
                    var gradient = set.getGradients().get(colour.value());
                    return gradient == null ? null : drawn(gradient.getBaseColor());
                });
    }

    private static String[] drawn(String[] colours) {
        return colours == null ? new String[0] : colours;
    }
}
