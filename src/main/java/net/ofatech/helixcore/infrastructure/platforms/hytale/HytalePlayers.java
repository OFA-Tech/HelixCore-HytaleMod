package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.NameMatching;
import com.hypixel.hytale.server.core.modules.i18n.I18nModule;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.time.Duration;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;

/** Reaches a player's entity on the thread of the world they are in, the only place it may be touched. */
public final class HytalePlayers {

    private HytalePlayers() {}

    /** The names of everyone online, to pick from. */
    public static java.util.List<String> online() {
        return Universe.get().getPlayers().stream()
                .map(PlayerRef::getUsername)
                .sorted()
                .toList();
    }

    /**
     * @param name a player's name, in any letter case
     * @return the online player with that name
     */
    public static Optional<PlayerId> byName(String name) {
        PlayerRef playerRef = Universe.get().getPlayer(name, NameMatching.EXACT_IGNORE_CASE);
        return playerRef == null ? Optional.empty() : Optional.of(PlayerId.of(playerRef.getUuid()));
    }

    /**
     * @return whether players can hurt each other in the world the player is in; true when it cannot be told
     */
    public static boolean pvp(PlayerId player) {
        return ask(
                player,
                (playerRef, entity, store, world) -> world.getWorldConfig().isPvpEnabled(),
                true);
    }

    /** Whether they are dead; waits for their world. Someone offline counts as not dead. */
    public static boolean dead(PlayerId player) {
        return ask(
                player,
                (playerRef, entity, store, world) -> store.getComponent(
                                entity,
                                com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent.getComponentType())
                        != null,
                false);
    }

    /** Says something to a player in chat, from any thread; nothing happens if they are offline. */
    public static void say(PlayerId player, String text) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        if (playerRef != null) {
            playerRef.sendMessage(Message.raw(text));
        }
    }

    /** The text in the player's game language; the English one when the language lacks it or they are offline. */
    public static String words(PlayerId player, Text text) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        String found = playerRef == null || text.key().isEmpty()
                ? null
                : I18nModule.get()
                        .getMessage(playerRef.getLanguage(), text.key().get());
        return found == null || found.isBlank() ? text.fallbackText() : text.format(found);
    }

    /** Work on a player's entity. */
    @FunctionalInterface
    interface Work<T> {
        T on(PlayerRef playerRef, Ref<EntityStore> entity, Store<EntityStore> store, World world);
    }

    private static final Duration PATIENCE = Duration.ofSeconds(2);

    /**
     * Runs work on the player's world thread and waits for its answer; callers come from key presses, commands
     * and timers on other threads.
     *
     * @param player the player
     * @param work what to do with their entity
     * @param absent the answer for a player who is not in a world, or when the world does not get to it in time, in
     *     which case it is not run at all; work that has begun is waited for
     * @return the work's answer, or {@code absent}
     */
    static <T> T ask(PlayerId player, Work<T> work, T absent) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> entity = playerRef == null ? null : playerRef.getReference();
        if (entity == null || !entity.isValid()) {
            return absent;
        }
        Store<EntityStore> store = entity.getStore();
        World world = store.getExternalData().getWorld();
        if (world.isInThread()) {
            return entity.isValid() ? work.on(playerRef, entity, store, world) : absent;
        }
        return Waited.on(
                world, () -> entity.isValid() ? work.on(playerRef, entity, store, world) : absent, absent, PATIENCE);
    }

    /**
     * Runs work on the player's world thread without waiting.
     *
     * @param player the player
     * @param work what to do with their entity; skipped for a player who is not in a world
     */
    static void tell(PlayerId player, Work<Void> work) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> entity = playerRef == null ? null : playerRef.getReference();
        if (entity == null || !entity.isValid()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        World world = store.getExternalData().getWorld();
        world.execute(() -> {
            if (entity.isValid()) {
                work.on(playerRef, entity, store, world);
            }
        });
    }
}
