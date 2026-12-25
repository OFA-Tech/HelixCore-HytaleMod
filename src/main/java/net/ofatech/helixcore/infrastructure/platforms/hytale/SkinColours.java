package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.server.core.cosmetics.CosmeticRegistry;
import com.hypixel.hytale.server.core.cosmetics.CosmeticsModule;
import com.hypixel.hytale.server.core.cosmetics.PlayerSkinGradientSet;
import java.util.List;
import java.util.Optional;
import net.ofatech.helixcore.domain.model.power.Contribution;

/** The game's own colour for a colour id on a body part, for drawing a swatch. */
final class SkinColours {

    private SkinColours() {}

    static Optional<String> hex(Contribution.Look colour) {
        CosmeticRegistry registry = CosmeticsModule.get().getRegistry();
        if (colour.feature().equals("eyes")) {
            var eyes = registry.getEyeColors().get(colour.value());
            if (eyes != null) {
                return first(eyes.getBaseColor());
            }
        }
        // Hair and skin share colour names, so the set that fits the part is asked first.
        String own = List.of("haircut", "eyebrows", "facialHair").contains(colour.feature()) ? "Hair" : "Skin";
        PlayerSkinGradientSet set = registry.getGradientSets().get(own);
        return Optional.ofNullable(set)
                .map(found -> found.getGradients().get(colour.value()))
                .or(() -> registry.getGradientSets().values().stream()
                        .map(other -> other.getGradients().get(colour.value()))
                        .filter(java.util.Objects::nonNull)
                        .findFirst())
                .flatMap(gradient -> first(gradient.getBaseColor()));
    }

    private static Optional<String> first(String[] colours) {
        return colours == null || colours.length == 0 ? Optional.empty() : Optional.of(colours[0]);
    }
}
