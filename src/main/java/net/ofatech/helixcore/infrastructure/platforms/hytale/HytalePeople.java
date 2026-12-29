package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.cosmetics.CosmeticsModule;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.ActiveAnimationComponent;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.PersistentModel;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.entitystats.modifier.StaticModifier;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.support.StateSupport;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nonnull;
import net.ofatech.helixcore.application.tribe.PersonLook;
import net.ofatech.helixcore.application.tribe.SleepPose;

/**
 * Gives the body of a race's person its look, when it spawns and each time it loads. Read from the game's code and
 * not seen working.
 */
public final class HytalePeople extends RefSystem<EntityStore> {

    private static final String PLAYER = "Player";

    private final ComponentType<EntityStore, Saved> saved;
    private final ComponentType<EntityStore, HytaleSummons.Mark> mark;
    private final Function<UUID, Optional<String>> raceBody;
    private final BiConsumer<String, Throwable> errors;
    private final ToDoubleFunction<UUID> raceHealth;
    private final Consumer<String> log;
    private final Set<String> told = ConcurrentHashMap.newKeySet();
    private final PersonLook looks;

    /** @param raceBody the model the race of this camp member gives, if it gives one */
    public HytalePeople(
            ComponentRegistryProxy<EntityStore> registry,
            HytaleSummons summons,
            Function<UUID, Optional<String>> raceBody,
            ToDoubleFunction<UUID> raceHealth,
            Consumer<String> log,
            BiConsumer<String, Throwable> errors) {
        saved = registry.registerComponent(Saved.class, "HelixCore_PersonLook", Saved.CODEC);
        mark = summons.mark();
        this.raceBody = raceBody;
        this.raceHealth = raceHealth;
        this.log = log;
        this.errors = errors;
        looks = new PersonLook(() -> errors.accept(
                "A saved look of a camp member could not be used; a new one is made",
                new IllegalStateException("saved look")));
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return NPCComponent.getComponentType();
    }

    /** Stands up a creature of ours that woke in a body with no way to wake. */
    public EntityTickingSystem<EntityStore> waker() {
        return new EntityTickingSystem<>() {
            @Nonnull
            @Override
            public Query<EntityStore> getQuery() {
                return Query.and(
                        mark,
                        NPCComponent.getComponentType(),
                        StateSupport.getComponentType(),
                        ActiveAnimationComponent.getComponentType(),
                        ModelComponent.getComponentType());
            }

            @Override
            public void tick(
                    float seconds,
                    int index,
                    @Nonnull ArchetypeChunk<EntityStore> chunk,
                    @Nonnull Store<EntityStore> store,
                    @Nonnull CommandBuffer<EntityStore> commands) {
                String posed = chunk.getComponent(index, ActiveAnimationComponent.getComponentType())
                        .getActiveAnimations()[AnimationSlot.Status.ordinal()];
                if (posed != null
                        && SleepPose.stuck(
                                chunk.getComponent(index, StateSupport.getComponentType())
                                        .getStateName(),
                                posed,
                                chunk.getComponent(index, ModelComponent.getComponentType())
                                        .getModel()
                                        .getAnimationSetMap()
                                        .keySet())) {
                    chunk.getComponent(index, NPCComponent.getComponentType())
                            .playAnimation(chunk.getReferenceTo(index), AnimationSlot.Status, null, commands);
                }
            }
        };
    }

    @Override
    public void onEntityAdded(
            @Nonnull Ref<EntityStore> ref,
            @Nonnull AddReason reason,
            @Nonnull Store<EntityStore> store,
            @Nonnull CommandBuffer<EntityStore> commands) {
        NPCComponent npc = commands.getComponent(ref, NPCComponent.getComponentType());
        ModelComponent body = commands.getComponent(ref, ModelComponent.getComponentType());
        if (npc == null || body == null || npc.getRoleIndex() != NPCPlugin.get().getIndex(PersonLook.ROLE)) {
            return;
        }
        try {
            HytaleSummons.Mark member = commands.getComponent(ref, mark);
            if (member != null && member.record != null) {
                UUID record = member.record;
                // Later, so the role has set the body's own health first.
                commands.run(later -> health(ref, later, record));
            }
            // A body of the race's own model is saved by the game.
            if (!PLAYER.equals(body.getModel().getModelAssetId())) {
                return;
            }
            UUIDComponent id = commands.getComponent(ref, UUIDComponent.getComponentType());
            // The member's own id seeds the look, so a body made again keeps the face.
            UUID seed = member != null && member.record != null
                    ? member.record
                    : id != null ? id.getUuid() : UUID.randomUUID();
            Saved kept = commands.getComponent(ref, saved);
            Model model = member == null || member.record == null || kept != null ? null : modelOf(member.record);
            if (model != null) {
                commands.putComponent(ref, ModelComponent.getComponentType(), new ModelComponent(model));
                commands.putComponent(
                        ref, PersistentModel.getComponentType(), new PersistentModel(model.toReference()));
                return;
            }
            var look = looks.restore(
                    kept == null ? null : kept.skin,
                    HytalePeople::skin,
                    () -> parts(CosmeticsModule.get()
                            .generateRandomSkin(
                                    new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits()))));
            commands.putComponent(ref, PlayerSkinComponent.getComponentType(), new PlayerSkinComponent(look.skin()));
            if (look.save() != null) {
                Saved next = new Saved();
                next.skin = look.save();
                commands.putComponent(ref, saved, next);
            }
        } catch (RuntimeException e) {
            errors.accept("Could not give a camp member its look", e);
        }
    }

    @Override
    public void onEntityRemove(
            @Nonnull Ref<EntityStore> ref,
            @Nonnull RemoveReason reason,
            @Nonnull Store<EntityStore> store,
            @Nonnull CommandBuffer<EntityStore> commands) {}

    private void health(Ref<EntityStore> ref, Store<EntityStore> store, UUID record) {
        try {
            EntityStatMap stats = ref.isValid() ? store.getComponent(ref, EntityStatMap.getComponentType()) : null;
            double bonus = raceHealth.applyAsDouble(record);
            if (stats == null || bonus == 0) {
                return;
            }
            int health = DefaultEntityStatTypes.getHealth();
            // The game saves the modifier with the body: only a body that did not have it yet is filled up.
            if (stats.putModifier(
                            EntityStatMap.Predictable.SELF,
                            health,
                            "HelixCore_Race",
                            new StaticModifier(
                                    com.hypixel.hytale.server.core.modules.entitystats.modifier.Modifier.ModifierTarget
                                            .MAX,
                                    StaticModifier.CalculationType.ADDITIVE,
                                    (float) bonus))
                    == null) {
                stats.maximizeStatValue(EntityStatMap.Predictable.SELF, health);
            }
        } catch (RuntimeException e) {
            errors.accept("Could not give a camp member its race's health", e);
        }
    }

    // Null when the race gives no body, or one a person cannot wear: it then looks like a player.
    private Model modelOf(UUID record) {
        String wanted = raceBody.apply(record).orElse(null);
        if (wanted == null || wanted.equals(PLAYER)) {
            return null;
        }
        ModelAsset asset = ModelAsset.getAssetMap().getAsset(wanted);
        // The role moves like a player, so only a model made from the player's can wear it.
        if (asset == null || !ModelAsset.getAssetMap().getChildren(PLAYER).contains(wanted)) {
            if (told.add(wanted)) {
                log.accept("A person cannot wear the model " + wanted
                        + " (missing, or not made from the player's): its people look like players");
            }
            return null;
        }
        return Model.createUnitScaleModel(asset);
    }

    private static List<Field> fields() {
        return Arrays.stream(PlayerSkin.class.getFields())
                .filter(field -> field.getType() == String.class && !Modifier.isStatic(field.getModifiers()))
                // The saved order must not depend on the order the game declares them in.
                .sorted(Comparator.comparing(Field::getName))
                .toList();
    }

    private static List<String> parts(PlayerSkin skin) {
        List<String> parts = new ArrayList<>();
        try {
            for (Field field : fields()) {
                parts.add((String) field.get(skin));
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        return parts;
    }

    private static Optional<PlayerSkin> skin(List<String> parts) {
        PlayerSkin skin = new PlayerSkin();
        try {
            List<Field> fields = fields();
            for (int i = 0; i < fields.size(); i++) {
                fields.get(i).set(skin, parts.get(i));
            }
            CosmeticsModule.get().validateSkin(skin);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        } catch (CosmeticsModule.InvalidSkinException e) {
            return Optional.empty();
        }
        return Optional.of(skin);
    }

    /** The skin saved with a person's body. */
    public static final class Saved implements Component<EntityStore> {

        static final BuilderCodec<Saved> CODEC = BuilderCodec.builder(Saved.class, Saved::new)
                .append(
                        new KeyedCodec<>("SkinParts", Codec.STRING),
                        (saved, value) -> saved.skin = value,
                        saved -> saved.skin)
                .add()
                .build();

        private String skin = "";

        @Nonnull
        @Override
        public Component<EntityStore> clone() {
            Saved copy = new Saved();
            copy.skin = skin;
            return copy;
        }
    }
}
