package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.RootDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.ISystem;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.entity.InteractionContext;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.event.events.ecs.UseEntityEvent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.modules.entity.component.Interactable;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.interaction.Interactions;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.creature.NpcService;
import net.ofatech.helixcore.application.summon.Strikes;
import net.ofatech.helixcore.domain.ports.NpcWorld;

/**
 * Everything HelixCore touches to let NPCs be used: the game's event for it, the key prompt and the item in the
 * player's hand.
 */
public final class HytaleNpcs implements NpcWorld {

    private final HytaleActors actors;
    private final BiConsumer<String, Throwable> errors;
    // The NPCs that got their prompt from us, so that only those lose it again.
    private final Set<UUID> prompted = ConcurrentHashMap.newKeySet();
    private volatile NpcService npcs;

    public HytaleNpcs(HytaleActors actors, BiConsumer<String, Throwable> errors) {
        this.actors = actors;
        this.errors = errors;
    }

    /** Call it before registering the systems. */
    public void bind(NpcService npcs) {
        this.npcs = npcs;
    }

    /**
     * @return the systems to register with the game
     */
    public List<ISystem<EntityStore>> systems() {
        return List.of(new Asked(), new Passed(), new Prompts());
    }

    /** Hears which role of NPC just hurt a player. */
    public DamageEventSystem hurting(BiConsumer<PlayerId, String> hurt) {
        return new Hurting(hurt);
    }

    private final class Hurting extends DamageEventSystem {

        private final BiConsumer<PlayerId, String> hurt;

        Hurting(BiConsumer<PlayerId, String> hurt) {
            this.hurt = hurt;
        }

        @Nullable
        @Override
        public SystemGroup<EntityStore> getGroup() {
            DamageModule damage = DamageModule.get();
            return damage == null ? null : damage.getInspectDamageGroup();
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull Damage damage) {
            if (!Strikes.counts(damage.isCancelled(), damage.getAmount())
                    || !(damage.getSource() instanceof Damage.EntitySource source)) {
                return;
            }
            Ref<EntityStore> attacker = source.getRef();
            NPCComponent npc = attacker == null || !attacker.isValid()
                    ? null
                    : store.getComponent(attacker, NPCComponent.getComponentType());
            PlayerRef victim = chunk.getComponent(index, PlayerRef.getComponentType());
            if (npc == null || npc.getNPCTypeId() == null || victim == null) {
                return;
            }
            try {
                hurt.accept(PlayerId.of(victim.getUuid()), npc.getNPCTypeId());
            } catch (RuntimeException e) {
                errors.accept("The bestiary could not note a meeting", e);
            }
        }
    }

    @Override
    public void promptChanged(String role) {
        for (World world : Universe.get().getWorlds().values()) {
            try {
                world.execute(() -> world.getEntityStore()
                        .getStore()
                        .forEachChunk(NPCComponent.getComponentType(), (chunk, commands) -> {
                            for (int index = 0; index < chunk.size(); index++) {
                                NPCComponent npc = chunk.getComponent(index, NPCComponent.getComponentType());
                                if (role.equalsIgnoreCase(npc.getNPCTypeId())) {
                                    prompt(chunk.getReferenceTo(index), commands);
                                }
                            }
                        }));
            } catch (RuntimeException e) {
                // The world is closing.
            }
        }
    }

    @Override
    public void role(PlayerId player, PlayerId npc, Consumer<String> found) {
        actors.inWorld(player, () -> {
            Ref<EntityStore> here = actors.ref(player.value());
            if (here == null) {
                return;
            }
            Ref<EntityStore> entity = here.getStore().getExternalData().getRefFromUUID(npc.value());
            NPCComponent component = entity == null || !entity.isValid()
                    ? null
                    : entity.getStore().getComponent(entity, NPCComponent.getComponentType());
            if (component != null && component.getNPCTypeId() != null) {
                found.accept(component.getNPCTypeId());
            }
        });
    }

    // A role with its own handling of the use decides about its prompt itself.
    // shortcut: a prompt stays on an NPC that was not loaded when the registration closed; save who got one if that
    // bothers anybody.
    private void prompt(Ref<EntityStore> entity, CommandBuffer<EntityStore> commands) {
        NPCComponent npc = commands.getComponent(entity, NPCComponent.getComponentType());
        UUIDComponent id = commands.getComponent(entity, UUIDComponent.getComponentType());
        Interactions interactions = commands.getComponent(entity, Interactions.getComponentType());
        if (npc == null || id == null || interactions == null || npc.getRole() == null) {
            return;
        }
        boolean own = npc.getRole().getInteractionInstruction() != null;
        Optional<String> hint = own ? Optional.empty() : npcs.hint(npc.getNPCTypeId());
        switch (NpcService.prompting(own, hint.isPresent(), prompted.contains(id.getUuid()))) {
            case SHOW -> {
                prompted.add(id.getUuid());
                commands.ensureComponent(entity, Interactable.getComponentType());
                interactions.setInteractionHint(hint.orElseThrow());
            }
            case TAKE -> {
                prompted.remove(id.getUuid());
                commands.tryRemoveComponent(entity, Interactable.getComponentType());
                interactions.setInteractionHint(null);
            }
            case LEAVE -> {}
        }
    }

    private record Using(PlayerId player, PlayerId npc, String role) {}

    @Nullable
    private static Using using(PlayerRef player, UseEntityEvent event, CommandBuffer<EntityStore> commands) {
        Ref<EntityStore> target = event.getTargetEntity();
        if (player == null || event.getInteractionType() != InteractionType.Use || !target.isValid()) {
            return null;
        }
        NPCComponent npc = commands.getComponent(target, NPCComponent.getComponentType());
        UUIDComponent id = commands.getComponent(target, UUIDComponent.getComponentType());
        return npc == null || id == null || npc.getNPCTypeId() == null
                ? null
                : new Using(PlayerId.of(player.getUuid()), PlayerId.of(id.getUuid()), npc.getNPCTypeId());
    }

    private static final class Held implements NpcService.Hand {

        private final ItemContainer container;
        private final short slot;

        private Held(InteractionContext context) {
            this.container = context.getHeldItemContainer();
            this.slot = context.getHeldItemSlot();
        }

        @Nullable
        private ItemStack stack() {
            ItemStack stack = container == null || slot < 0 || slot >= container.getCapacity()
                    ? null
                    : container.getItemStack(slot);
            return ItemStack.isEmpty(stack) ? null : stack;
        }

        @Override
        public Optional<String> item() {
            return Optional.ofNullable(stack()).map(ItemStack::getItemId);
        }

        @Override
        public int count() {
            ItemStack stack = stack();
            return stack == null ? 0 : stack.getQuantity();
        }

        @Override
        public boolean plain() {
            ItemStack stack = stack();
            return stack != null && stack.isStackableWith(new ItemStack(stack.getItemId(), 1));
        }

        @Override
        public boolean take(int count) {
            return count() >= count
                    && container
                            .removeItemStackFromSlot(slot, count, true, true)
                            .succeeded();
        }
    }

    private final class Asked extends EntityEventSystem<EntityStore, UseEntityEvent.Pre> {

        private Asked() {
            super(UseEntityEvent.Pre.class);
        }

        // Last, so that whatever another mod cancels is already cancelled.
        @Nonnull
        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return RootDependency.lastSet();
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull UseEntityEvent.Pre event) {
            if (event.isCancelled()) {
                return;
            }
            try {
                Using use = using(chunk.getComponent(index, PlayerRef.getComponentType()), event, commands);
                if (use != null && npcs.use(use.player(), use.npc(), use.role(), new Held(event.getContext()))) {
                    event.setCancelled(true);
                }
            } catch (RuntimeException e) {
                errors.accept("Could not handle the use of an NPC", e);
            }
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }
    }

    // The game fires this only if nobody cancelled the use.
    private final class Passed extends EntityEventSystem<EntityStore, UseEntityEvent.Post> {

        private Passed() {
            super(UseEntityEvent.Post.class);
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands,
                @Nonnull UseEntityEvent.Post event) {
            try {
                Using use = using(chunk.getComponent(index, PlayerRef.getComponentType()), event, commands);
                if (use != null) {
                    npcs.passed(use.player(), use.npc(), use.role(), new Held(event.getContext()).item());
                }
            } catch (RuntimeException e) {
                errors.accept("Could not count the use of an NPC", e);
            }
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }
    }

    private final class Prompts extends RefSystem<EntityStore> {

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return NPCComponent.getComponentType();
        }

        @Override
        public void onEntityAdded(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull AddReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            try {
                prompt(ref, commands);
            } catch (RuntimeException e) {
                errors.accept("Could not set the use prompt of an NPC", e);
            }
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<EntityStore> ref,
                @Nonnull RemoveReason reason,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> commands) {
            // One that only unloads comes back with its prompt saved on it, and closing must still be able to take it
            // off.
            if (reason == RemoveReason.UNLOAD) {
                return;
            }
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (id != null) {
                prompted.remove(id.getUuid());
            }
        }
    }
}
