package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.cosmetics.CosmeticsModule;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.power.SkinPart;

/**
 * Shows looks on a player: each look's feature is one part of the game's player skin ({@code eyes},
 * {@code haircut}, {@code bodyCharacteristic} for the skin tone, {@code skinFeature}, {@code ears}...), plus
 * {@code scale} for the model's size. The skin the player chose is remembered, so a look that ends leaves no trace.
 * The model is rebuilt the way the game's own {@code /model} command does it.
 */
public final class HytaleAppearance {

    /** The feature for the model's size; its value is a number, 1 being normal. */
    public static final String SCALE = "scale";

    /** The feature for the whole body; its value is the id of one of the game's models, for example a wolf's. */
    public static final String MODEL = "model";

    private final Map<PlayerId, PlayerSkin> chosen = new ConcurrentHashMap<>();
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param errors receives what went wrong, so a look the game refuses never breaks what gave it
     */
    public HytaleAppearance(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    /**
     * @param player the player
     * @param looks the value of each feature now; features not named go back to what the player chose
     */
    public void apply(PlayerId player, Map<String, String> looks) {
        if (looks.isEmpty() && !chosen.containsKey(player)) {
            return;
        }
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                PlayerSkinComponent component = store.getComponent(entity, PlayerSkinComponent.getComponentType());
                if (component == null) {
                    return null;
                }
                PlayerSkin live = component.getPlayerSkin();
                PlayerSkin original = chosen.computeIfAbsent(player, id -> new PlayerSkin(live));
                PlayerSkin next = new PlayerSkin(original);
                float scale = 1;
                for (Map.Entry<String, String> look : looks.entrySet()) {
                    if (look.getKey().equals(SCALE)) {
                        scale = Float.parseFloat(look.getValue());
                    } else if (!look.getKey().equals(MODEL)) {
                        Field part = PlayerSkin.class.getField(look.getKey());
                        part.set(next, SkinPart.apply((String) part.get(original), look.getValue()));
                    }
                }
                CosmeticsModule cosmetics = CosmeticsModule.get();
                cosmetics.validateSkin(next);
                // The component keeps its own skin object, so the new parts are copied into it.
                for (Field part : PlayerSkin.class.getFields()) {
                    if (part.getType() == String.class && !java.lang.reflect.Modifier.isStatic(part.getModifiers())) {
                        part.set(live, part.get(next));
                    }
                }
                String body = looks.get(MODEL);
                ModelAsset asset =
                        body == null ? null : ModelAsset.getAssetMap().getAsset(body);
                if (body != null && asset == null) {
                    errors.accept(
                            "The game has no model " + body + "; " + playerRef.getUsername() + " keeps their own",
                            new IllegalArgumentException(body));
                }
                Model model;
                if (asset != null) {
                    model = Model.createScaledModel(asset, Math.clamp(scale, asset.getMinScale(), asset.getMaxScale()));
                } else {
                    model = scale == 1 ? cosmetics.createModel(live) : cosmetics.createModel(live, scale);
                }
                store.putComponent(entity, ModelComponent.getComponentType(), new ModelComponent(model));
                component.setNetworkOutdated();
            } catch (ReflectiveOperationException | RuntimeException | CosmeticsModule.InvalidSkinException e) {
                errors.accept("Could not show the looks " + looks + " on " + playerRef.getUsername(), e);
            }
            return null;
        });
    }

    /** Forgets the skin a player chose, when they leave: the game gives them a fresh one when they come back. */
    public void forget(PlayerId player) {
        chosen.remove(player);
    }
}
