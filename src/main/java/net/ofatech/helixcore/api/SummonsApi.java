package net.ofatech.helixcore.api;

import java.util.Map;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.summon.Summon;

/**
 * Summons: creatures a player owns and calls to their side, such as shadow soldiers or familiars. Get it with
 * {@link HelixCoreApi#summons()}.
 *
 * <pre>{@code
 * summons.register(new Summon("mymod:shadow-wolf", "Shadow Wolf", "Wolf", Optional.of("Wolf"), 5));
 * // after the player kills a Wolf, within the next 30 seconds:
 * summons.captureRecent(playerId);          // "Arise"
 * summons.call(playerId, "mymod:shadow-wolf");
 * }</pre>
 *
 * Called summons leave when their owner leaves the server; what a player owns is saved.
 */
public interface SummonsApi {

    /** How long after a kill the killer can still capture a summon from it, in seconds. */
    int CAPTURE_SECONDS = 30;

    /**
     * Registers a kind of summon; registering the same id again replaces it.
     *
     * @param summon the summon
     */
    default void register(Summon summon) {
        register(HelixCoreApi.UNNAMED_MOD, 0, summon);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param summon what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Summon summon);

    /**
     * Gives a player one more of a kind of summon. Fires the signal {@code capture:<id>}.
     *
     * @param player the player
     * @param summonId the summon's id
     * @return the summon, or {@code Summon.Unknown} or {@code Summon.Full}
     */
    Result<Summon> give(PlayerId player, String summonId);

    /**
     * Gives a player the summon captured from what they killed last, if that was within {@link #CAPTURE_SECONDS}
     * and has not been captured yet.
     *
     * @param player the player
     * @return the summon, or {@code Summon.NothingToCapture} or {@code Summon.Full}
     */
    Result<Summon> captureRecent(PlayerId player);

    /**
     * Calls one of a player's summons to their side.
     *
     * @param player the player
     * @param summonId the summon's id
     * @return the summon, or {@code Summon.Unknown}, {@code Summon.NotOwned} (they own none, or all they own are
     *     already out) or {@code Summon.CannotSpawn}
     */
    Result<Summon> call(PlayerId player, String summonId);

    /** Sends every summon a player has out away; they still own them. */
    void dismiss(PlayerId player);

    /**
     * Tells every partner a player has out what to do.
     *
     * @param order assist, be passive, or come back
     */
    void order(PlayerId player, Summon.Order order);

    /**
     * @param player the player
     * @return how many of each kind they own, by summon id
     */
    Map<String, Integer> owned(PlayerId player);
}
