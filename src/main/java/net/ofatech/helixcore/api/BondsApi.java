package net.ofatech.helixcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.group.Bond;

/**
 * Ties between two players that deepen with age. See {@link Bond}. HelixCore fires the signals
 * {@code bond:<kind>} when one is made, {@code bond-stage:<kind>:<stage name>} when it reaches a stage, and
 * {@code bond-broken:<kind>} when it ends.
 */
public interface BondsApi {

    /**
     * Registers a kind of bond; one with the same id replaces the first.
     *
     * @param kind the kind
     */
    default void register(Bond.Kind kind) {
        register(HelixCoreApi.UNNAMED_MOD, 0, kind);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param kind what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Bond.Kind kind);

    /**
     * Offers another player a bond; the offer stands for 60 seconds.
     *
     * @return the kind, or {@code Bonds.Unknown}, {@code Bonds.Self}, {@code Bonds.Already} or
     *     {@code Bonds.Full} when either has as many of the kind as they can
     */
    Result<Bond.Kind> offer(PlayerId from, PlayerId to, String kindId);

    /**
     * Accepts the bond a player was offered.
     *
     * @return the bond, or {@code Bonds.NoOffer}
     */
    Result<Bond> accept(PlayerId player);

    /**
     * Ends a bond; either of the two can.
     *
     * @return whether there was one
     */
    boolean end(PlayerId player, PlayerId other, String kindId);

    /**
     * @return a player's bonds
     */
    List<Bond> of(PlayerId player);

    /**
     * @return how many days old the bond between two players is; -1 if they have none of that kind
     */
    long age(PlayerId player, PlayerId other, String kindId);
}
