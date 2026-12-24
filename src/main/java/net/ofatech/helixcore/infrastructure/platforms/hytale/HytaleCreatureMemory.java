package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.function.BiConsumer;
import java.util.function.IntUnaryOperator;
import net.ofatech.helixcore.infrastructure.persistence.CreatureSave;

/** What is saved on a creature itself, so it loads, unloads and dies with it. */
public final class HytaleCreatureMemory {

    private final ComponentType<EntityStore, Saved> type;
    private final BiConsumer<String, Throwable> errors;

    public HytaleCreatureMemory(ComponentRegistryProxy<EntityStore> registry, BiConsumer<String, Throwable> errors) {
        type = registry.registerComponent(Saved.class, "HelixCore_Creature", Saved.CODEC);
        this.errors = errors;
    }

    /**
     * @param level is given the level saved on the creature, 0 for none, and returns the one to save
     */
    void update(Ref<EntityStore> creature, CommandBuffer<EntityStore> commands, IntUnaryOperator level) {
        Saved saved = commands.getComponent(creature, type);
        String before = saved == null ? "" : saved.data;
        CreatureSave read = CreatureSave.read(before, errors);
        String after = read.with(level.applyAsInt(read.level()), read.memory()).text();
        if (!after.equals(before)) {
            commands.putComponent(creature, type, new Saved(after));
        }
    }

    // One text, not Hytale's versioned fields: those throw on data from a newer version while the creature loads.
    private static final class Saved implements Component<EntityStore> {

        static final BuilderCodec<Saved> CODEC = BuilderCodec.builder(Saved.class, Saved::new)
                .append(
                        new KeyedCodec<>("Data", Codec.STRING),
                        (saved, data) -> saved.data = data == null ? "" : data,
                        saved -> saved.data)
                .add()
                .build();

        private String data = "";

        Saved() {}

        Saved(String data) {
            this.data = data;
        }

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public Component<EntityStore> clone() {
            return new Saved(data);
        }
    }
}
