package net.ofatech.helixcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Lets your code answer when a player uses an NPC, and take what they hold as a gift. Get it with
 * {@link HelixCoreApi#npcs()}.
 *
 * <pre>{@code
 * npcs.usable("mymod", 0, "Kweebec_Merchant", "Give bread", use ->
 *         use.item().filter("Food_Bread"::equals).isPresent() && use.plain() && use.take(1));
 * }</pre>
 *
 * <p>Quests, packs and listeners hear of it with the signals {@code use}, {@code give} and {@code talk}.
 */
public interface NpcsApi {

    /** Answers a player who uses an NPC. */
    @FunctionalInterface
    interface Handler {

        /**
         * Runs at once on the thread of the world, because the answer decides what the game does next. Be quick, and
         * never wait.
         *
         * @return whether you dealt with it. Then nobody else is asked, and the game's own answer, such as a shop,
         *     does not come. Throwing counts as no
         */
        boolean used(Use use);
    }

    /** One use of an NPC, with what the player holds. */
    interface Use {

        PlayerId player();

        /** The entity id of the NPC. */
        PlayerId npc();

        /** The NPC's role. */
        String role();

        /** The id of the item in the player's hand. */
        Optional<String> item();

        /** How many of it are in the hand. */
        int count();

        /** Whether the item is as the game makes it: not named, empowered, worn down or changed in any other way. */
        boolean plain();

        /**
         * Takes items out of the hand: all of them or none. Only this makes it a gift. It takes whatever is in the
         * hand, also an item with data of its own, such as a named or empowered one, so ask {@link #plain()} first
         * unless you want those too. What is taken stays taken, also if you then return {@code false} or throw: the
         * {@code give} signals fire and the game's own answer still comes. Works only until the handler returns, and on
         * its thread.
         *
         * @param count at least 1
         * @return whether they were taken
         */
        boolean take(int count);
    }

    /**
     * Shows the prompt to use them on NPCs of a role, and asks your code when a player does. A role that already
     * handles its own use keeps its own prompt. An NPC with a prompt is never removed by the game's timed despawning,
     * so do not do this to common wild animals.
     *
     * @param modId your mod's id
     * @param priority the highest is asked first, and its hint is the one shown
     * @param role an NPC role
     * @param hint what the prompt says
     * @return close it when your mod stops
     */
    Subscription usable(String modId, int priority, String role, String hint, Handler handler);

    /**
     * Fires {@code talk} and {@code talk:<role>} for a player. Call it from your dialogue: the game has no such
     * event. Nothing happens if the NPC is not in the player's world.
     *
     * @param npc the entity id of the NPC
     */
    void talked(PlayerId player, PlayerId npc);
}
