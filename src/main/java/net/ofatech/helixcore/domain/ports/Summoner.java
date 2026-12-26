package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Puts a player's summons into the world and takes them out again. */
public interface Summoner {

    /**
     * @param body the id of this one body, new on every call
     * @param record the saved record it is the body of; null for a summon without a name
     * @param name the name to show over it; null for none
     */
    record Call(String summonId, String role, UUID body, UUID record, String name) {}

    /**
     * @param record null for a summon without a name
     * @param present whether it is in the world, or on its way to another one
     */
    record Out(UUID body, UUID record, boolean present) {}

    /**
     * @param wanted asked on the world thread just before and after the body is made; a body that is no longer
     *     wanted is not made, or is taken back
     * @return false when it could not be spawned here or is no longer wanted
     */
    boolean spawn(PlayerId owner, Call call, BooleanSupplier wanted);

    /**
     * @return how many of this summon the player has in the world
     */
    int active(PlayerId owner, String summonId);

    /**
     * @return every body of this summon the player has out, unloaded ones included
     */
    List<Out> out(PlayerId owner, String summonId);

    /** Whose summon this body is, loaded or not. */
    default Optional<PlayerId> owner(UUID body) {
        return Optional.empty();
    }

    /** Whether this body was left alone because the record it belongs to cannot be read. */
    default boolean unread(UUID body) {
        return false;
    }

    /** What holds this summon near its owner, and how much of its damage the owner takes. */
    default void bind(String summonId, double leash, double sharedDamage) {}

    default void passive(PlayerId owner, boolean passive) {}

    /** Brings the owner's summons to them. */
    default void recall(PlayerId owner) {}

    /** Brings back summons that strayed past their leash. */
    default void tick() {}

    /** Shows a new name over the body of this record. */
    default void rename(PlayerId owner, UUID record, String name) {}

    /** Takes one body out; one that is unloaded is removed when it loads. */
    void dismiss(PlayerId owner, UUID body);

    void dismiss(PlayerId owner);
}
