package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.system.StoreSystem;
import com.hypixel.hytale.server.core.asset.type.attitude.Attitude;
import com.hypixel.hytale.server.core.entity.Dirty;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.blackboard.Blackboard;
import com.hypixel.hytale.server.npc.blackboard.view.attitude.AttitudeView;
import com.hypixel.hytale.server.npc.blackboard.view.attitude.IAttitudeProvider;
import com.hypixel.hytale.server.spawning.SpawnLineage;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.helixcore.application.creature.AttitudeRules;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.View;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.infrastructure.persistence.CreatureSave;
import net.ofatech.helixcore.infrastructure.persistence.CreatureSaves;

/** What is saved on a creature itself, so it loads, unloads and dies with it. */
public final class HytaleCreatureMemory {

    private final ComponentType<EntityStore, Saved> type;
    private final BiConsumer<String, Throwable> errors;
    private final CreatureSaves saves;

    public HytaleCreatureMemory(ComponentRegistryProxy<EntityStore> registry, BiConsumer<String, Throwable> errors) {
        type = registry.registerComponent(Saved.class, "HelixCore_Creature", Saved.CODEC);
        this.errors = errors;
        saves = new CreatureSaves(errors);
    }

    /** Keeps what a creature remembers on the creature; safe to call from any thread. */
    public void save(@Nullable Ref<EntityStore> creature, CreatureMemory memory) {
        if (creature == null) {
            return;
        }
        Store<EntityStore> store = creature.getStore();
        // Later, because a store cannot be changed while its systems run, and a hit is heard in one.
        store.getExternalData().getWorld().execute(() -> {
            try {
                if (!creature.isValid()) {
                    return;
                }
                Saved saved = store.getComponent(creature, type);
                UUIDComponent id = store.getComponent(creature, UUIDComponent.getComponentType());
                if (id == null) {
                    return;
                }
                CreatureSave read = saves.read(id.getUuid(), saved == null ? "" : saved.data);
                if (read.readable()) {
                    store.putComponent(
                            creature,
                            type,
                            new Saved(read.with(read.level(), memory).text(), saved != null && saved.townsperson));
                    markDirty(store.getComponent(creature, Dirty.getComponentType()));
                }
            } catch (RuntimeException e) {
                errors.accept("Could not save what a creature remembers", e);
            }
        });
    }

    // The three below run on the creature's world thread.
    Individual.Lived read(UUID id, Ref<EntityStore> creature, Store<EntityStore> store) {
        Saved saved = store.getComponent(creature, type);
        CreatureSave read = saves.read(id, saved == null ? "" : saved.data);
        return read.lived();
    }

    void give(UUID id, Ref<EntityStore> creature, Store<EntityStore> store, Individual.Lived lived) {
        Saved saved = store.getComponent(creature, type);
        CreatureSave read = saves.read(id, saved == null ? "" : saved.data);
        if (read.readable()) {
            store.putComponent(creature, type, new Saved(read.with(lived).text(), saved != null && saved.townsperson));
            markDirty(store.getComponent(creature, Dirty.getComponentType()));
        }
    }

    void clear(Ref<EntityStore> creature, Store<EntityStore> store) {
        Saved saved = store.getComponent(creature, type);
        // What a newer version saved is not thrown away.
        if (saved != null && !CreatureSave.read(saved.data, errors).readable()) {
            return;
        }
        store.tryRemoveComponent(creature, type);
        markDirty(store.getComponent(creature, Dirty.getComponentType()));
    }

    // Hytale writes a creature to disk only when it is marked as changed.
    private static void markDirty(@Nullable Dirty dirty) {
        if (dirty != null) {
            dirty.markDirty();
        }
    }

    /**
     * @param view what a creature makes of a player, by their ids; asked from any thread
     * @return the system that lets a grudge decide how a creature treats a player; register it once
     */
    public StoreSystem<EntityStore> attitudes(BiFunction<UUID, UUID, View> view) {
        return new Attitudes(view);
    }

    private static final class Attitudes extends StoreSystem<EntityStore> {

        private static final int PRIORITY = AttitudeRules.priority(IAttitudeProvider.OVERRIDE_PRIORITY);

        private final BiFunction<UUID, UUID, View> view;

        Attitudes(BiFunction<UUID, UUID, View> view) {
            this.view = view;
        }

        @Override
        public void onSystemAddedToStore(@Nonnull Store<EntityStore> store) {
            store.getResource(Blackboard.getResourceType())
                    .getView(AttitudeView.class, 0)
                    .registerProvider(
                            PRIORITY, (creature, role, target, accessor) -> attitude(creature, target, accessor));
        }

        @Override
        public void onSystemRemovedFromStore(@Nonnull Store<EntityStore> store) {}

        @Nullable
        private Attitude attitude(
                Ref<EntityStore> creature, Ref<EntityStore> target, ComponentAccessor<EntityStore> accessor) {
            PlayerRef player = accessor.getComponent(target, PlayerRef.getComponentType());
            UUIDComponent id =
                    player == null ? null : accessor.getComponent(creature, UUIDComponent.getComponentType());
            if (id == null) {
                return null;
            }
            View seen = view.apply(id.getUuid(), player.getUuid());
            seen = CreatureMemory.toward(seen, lineage(creature, accessor), lineage(target, accessor));
            return AttitudeRules.attitude(seen, Attitude.HOSTILE, Attitude.FRIENDLY);
        }

        private static String lineage(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor) {
            SpawnLineage spawned = accessor.getComponent(ref, SpawnLineage.getComponentType());
            return spawned == null ? null : spawned.getLineageId();
        }
    }

    /**
     * @param id the creature's entity id
     * @param change is given the level and memory saved on the creature and whether it was spawned for a home
     */
    void update(
            UUID id,
            Ref<EntityStore> creature,
            CommandBuffer<EntityStore> commands,
            BiFunction<Individual.Lived, Boolean, Individual.Lived> change) {
        Saved saved = commands.getComponent(creature, type);
        String before = saved == null ? "" : saved.data;
        CreatureSave read = saves.read(id, before);
        boolean townsperson = saved != null && saved.townsperson;
        String after = read.with(change.apply(read.lived(), townsperson)).text();
        if (!after.equals(before)) {
            commands.putComponent(creature, type, new Saved(after, townsperson));
            markDirty(commands.getComponent(creature, Dirty.getComponentType()));
        }
    }

    void townsperson(Holder<EntityStore> holder) {
        holder.putComponent(type, new Saved("", true));
    }

    // One text, not Hytale's versioned fields: those throw on data from a newer version while the creature loads.
    private static final class Saved implements Component<EntityStore> {

        static final BuilderCodec<Saved> CODEC = BuilderCodec.builder(Saved.class, Saved::new)
                .append(
                        new KeyedCodec<>("Data", Codec.STRING),
                        (saved, data) -> saved.data = data == null ? "" : data,
                        saved -> saved.data)
                .add()
                .append(
                        new KeyedCodec<>("Townsperson", Codec.BOOLEAN),
                        (saved, townsperson) -> saved.townsperson = townsperson,
                        saved -> saved.townsperson)
                .add()
                .build();

        private String data = "";
        private boolean townsperson;

        Saved() {}

        Saved(String data, boolean townsperson) {
            this.data = data;
            this.townsperson = townsperson;
        }

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public Component<EntityStore> clone() {
            return new Saved(data, townsperson);
        }
    }
}
