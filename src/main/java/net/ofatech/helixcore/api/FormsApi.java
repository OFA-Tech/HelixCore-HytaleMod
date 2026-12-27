package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.power.Form;

/**
 * Forms: shapes a player takes for a while, such as a wolf, an alien or a powered-up suit. Get it with
 * {@link HelixCoreApi#forms()}.
 *
 * <p>A form ends when its player leaves the server, unless it is made with {@link Form#keptOnLogout()}: then the
 * player is in it again on joining, with the time that was left, and its cooldown is not skipped by leaving. The
 * signal {@code form:<id>} is not fired again.
 */
public interface FormsApi {

    /**
     * Registers a form; registering the same id again replaces it.
     *
     * @param form the form
     */
    default void register(Form form) {
        register(HelixCoreApi.UNNAMED_MOD, 0, form);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param form what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Form form);

    /**
     * Puts a player in a form, ending the one they were in. Fires the signal {@code form:<id>}.
     *
     * @param player the player
     * @param formId the form's id
     * @return the form, or {@code Form.Unknown} or {@code Form.OnCooldown}
     */
    Result<Form> enter(PlayerId player, String formId);

    /** Ends the player's form and starts its cooldown; does nothing if they are in none. */
    void leave(PlayerId player);

    /**
     * @param player the player
     * @return the form they are in, if any
     */
    Optional<Form> current(PlayerId player);

    /**
     * @param player the player
     * @return how long their form still holds; empty if they are in none or it holds until left
     */
    Optional<Duration> remaining(PlayerId player);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * forms a player cannot enter are in it.
     *
     * @return every registered form, by id
     */
    List<Form> registered();

    /**
     * The forms a player has learned: those an ability they own can put them in ({@link Ability#entersForm()}). No list
     * is saved, so a form goes when the ability does, and a form given only by an admin or an action is not in it.
     *
     * @param player the player
     * @return one entry per form, by form id, with the first such ability by id
     */
    List<Learned> learned(PlayerId player);

    /**
     * @param form the form
     * @param abilityId the ability that enters it
     */
    record Learned(Form form, String abilityId) {}
}
