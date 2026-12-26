package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.contract.MoveSteps;
import net.ofatech.helixcore.application.item.ItemRules;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.ItemMover;

/** Moves stacks on the thread of the player's world, and has Hytale write the player right after. */
public final class HytaleItemMoves implements ItemMover {

    private final ComponentType<EntityStore, LastMove> type;
    private final BiConsumer<String, Throwable> errors;

    public HytaleItemMoves(ComponentRegistryProxy<EntityStore> registry, BiConsumer<String, Throwable> errors) {
        type = registry.registerComponent(LastMove.class, "HelixCore_ItemMoves", LastMove.CODEC);
        this.errors = errors;
    }

    /** Whether the game has an item of that id. */
    public static boolean exists(String itemId) {
        return Item.getAssetMap().getAsset(itemId) != null;
    }

    @Override
    public CompletableFuture<Result<Stack>> inHand(PlayerId player, int most) {
        return on(
                player,
                (playerRef, entity, store, world) -> {
                    if (!world.getWorldConfig().isSavingPlayers()) {
                        return Result.failure(
                                Error.validation(
                                        "Contract.PlayersNotSaved",
                                        Text.key(
                                                "helixcore.refusal.contract_players_not_saved",
                                                "This world does not save what players carry, so nothing can be handed in here.")));
                    }
                    InventoryComponent.Hotbar hotbar = hand(store, entity);
                    ItemStack held = hotbar == null ? null : hotbar.getActiveItem();
                    if (ItemStack.isEmpty(held)) {
                        return nothingHeld();
                    }
                    ItemStack part = held.withQuantity(Math.min(most, held.getQuantity()));
                    return Result.success(new Stack(
                            new Stored(part.getItemId(), HytaleItems.encode(part)),
                            part.getQuantity(),
                            ItemRules.used(part.isUnbreakable(), part.getDurability(), part.getMaxDurability())));
                },
                nothingHeld());
    }

    @Override
    public CompletableFuture<Boolean> take(PlayerId player, Stack exactly, long number) {
        return move(player, number, (playerRef, entity, store, world) -> {
            InventoryComponent.Hotbar hotbar = hand(store, entity);
            ItemStack held = hotbar == null ? null : hotbar.getActiveItem();
            if (ItemStack.isEmpty(held)
                    || !ItemRules.stillHeld(
                            held.getQuantity(),
                            exactly.count(),
                            () -> HytaleItems.encode(held.withQuantity(exactly.count()))
                                    .equals(exactly.item().data()))) {
                return null;
            }
            short slot = hotbar.getActiveSlot();
            ItemContainer container = hotbar.getInventory();
            return new Change(
                    container, held, () -> container.removeItemStackFromSlot(slot, held, exactly.count(), true, true));
        });
    }

    @Override
    public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
        return move(player, number, (playerRef, entity, store, world) -> {
            ItemStack stack = HytaleItems.decode(item);
            ItemContainer bag = HytaleItems.bag(store, entity);
            return ItemStack.isEmpty(stack) || !bag.canAddItemStack(stack)
                    ? null
                    : new Change(bag, stack, () -> bag.addItemStack(stack, true, false, true));
        });
    }

    @Override
    public CompletableFuture<Boolean> save(PlayerId player) {
        return on(
                        player,
                        (playerRef, entity, store, world) ->
                                world.getWorldConfig().isSavingPlayers()
                                        ? write(entity, store, world).thenApply(written -> true)
                                        : CompletableFuture.completedFuture(false),
                        CompletableFuture.completedFuture(false))
                .thenCompose(Function.identity())
                .exceptionally(failure -> {
                    errors.accept("Could not save " + player + " again", failure);
                    return false;
                });
    }

    @Override
    public CompletableFuture<Optional<Long>> lastNumber(PlayerId player) {
        return on(
                player,
                (playerRef, entity, store, world) -> {
                    LastMove last = store.getComponent(entity, type);
                    return Optional.of(last == null ? 0L : last.number);
                },
                Optional.empty());
    }

    /** What is about to happen to the stacks of one kind in a container. */
    private record Change(ItemContainer container, ItemStack kind, Runnable work) {}

    private CompletableFuture<Boolean> move(PlayerId player, long number, HytalePlayers.Work<Change> prepare) {
        CompletableFuture<Boolean> nothing = CompletableFuture.completedFuture(false);
        return on(
                        player,
                        (playerRef, entity, store, world) -> {
                            Change change = world.getWorldConfig().isSavingPlayers()
                                    ? prepare.on(playerRef, entity, store, world)
                                    : null;
                            if (change == null) {
                                return nothing;
                            }
                            return MoveSteps.run(
                                    () -> count(change),
                                    () -> mark(store, entity, number),
                                    change.work(),
                                    () -> write(entity, store, world),
                                    e -> errors.accept(
                                            "Something failed while moving items of " + playerRef.getUsername(), e));
                        },
                        nothing)
                .thenCompose(Function.identity());
    }

    private Runnable mark(Store<EntityStore> store, Ref<EntityStore> entity, long number) {
        LastMove old = store.getComponent(entity, type);
        store.putComponent(entity, type, new LastMove(number));
        return () -> {
            if (old == null) {
                store.removeComponent(entity, type);
            } else {
                store.putComponent(entity, type, old);
            }
        };
    }

    private static int count(Change change) {
        int found = 0;
        for (short slot = 0; slot < change.container().getCapacity(); slot++) {
            ItemStack stack = change.container().getItemStack(slot);
            if (!ItemStack.isEmpty(stack) && change.kind().isStackableWith(stack)) {
                found += stack.getQuantity();
            }
        }
        return found;
    }

    /** What the player holds, unless that is an editor tool. */
    @Nullable
    private static InventoryComponent.Hotbar hand(Store<EntityStore> store, Ref<EntityStore> entity) {
        InventoryComponent.Tool tool = store.getComponent(entity, InventoryComponent.Tool.getComponentType());
        return tool != null && tool.isUsingToolsItem()
                ? null
                : store.getComponent(entity, InventoryComponent.Hotbar.getComponentType());
    }

    // As Hytale's own PlayerSavingSystems does it. The data is read before this returns; the future is the file.
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static CompletableFuture<Void> write(Ref<EntityStore> entity, Store<EntityStore> store, World world) {
        try {
            Archetype<EntityStore> archetype = store.getArchetype(entity);
            Component[] components = new Component[archetype.length()];
            for (int i = archetype.getMinIndex(); i < archetype.length(); i++) {
                ComponentType one = archetype.get(i);
                if (one != null) {
                    components[i] = store.getComponent(entity, one);
                }
            }
            Holder<EntityStore> holder = EntityStore.REGISTRY.newHolder(archetype, components);
            return store.getComponent(entity, Player.getComponentType()).saveConfig(world, holder, true);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private <T> CompletableFuture<T> on(PlayerId player, HytalePlayers.Work<T> work, T absent) {
        try {
            PlayerRef playerRef = Universe.get().getPlayer(player.value());
            Ref<EntityStore> entity = playerRef == null ? null : playerRef.getReference();
            if (entity == null || !entity.isValid()) {
                return CompletableFuture.completedFuture(absent);
            }
            Store<EntityStore> store = entity.getStore();
            World world = store.getExternalData().getWorld();
            return CompletableFuture.supplyAsync(
                            () -> entity.isValid() ? work.on(playerRef, entity, store, world) : absent, world)
                    .exceptionally(failure -> absent(player, failure, absent));
        } catch (RuntimeException e) {
            // They left just now, or their world is closing.
            return CompletableFuture.completedFuture(absent(player, e, absent));
        }
    }

    private <T> T absent(PlayerId player, Throwable failure, T absent) {
        errors.accept("Could not reach the items of " + player, failure);
        return absent;
    }

    private static Result<Stack> nothingHeld() {
        return Result.failure(Error.validation(
                "Contract.NothingHeld",
                Text.key(
                        "helixcore.refusal.contract_nothing_held",
                        "Hold the items you want to hand in, then try again.")));
    }

    /** The number of the last move, saved in the same file as the bag it changed. */
    private static final class LastMove implements Component<EntityStore> {

        static final BuilderCodec<LastMove> CODEC = BuilderCodec.builder(LastMove.class, LastMove::new)
                .append(
                        new KeyedCodec<>("Number", Codec.LONG),
                        (last, number) -> last.number = number == null ? 0 : number,
                        last -> last.number)
                .add()
                .build();

        private long number;

        LastMove() {}

        LastMove(long number) {
            this.number = number;
        }

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public Component<EntityStore> clone() {
            return new LastMove(number);
        }
    }
}
