package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.power.Form;

/**
 * Forms: shapes a player takes for a while, such as a wolf, an alien or a powered-up suit. Get it with
 * {@link HelixCoreApi#forms()}. Forms are not saved: a player who leaves the server comes back as themselves.
 */
public interface FormsApi {

    /**
     * Registers a form; registering the same id again replaces it.
     *
     * @param form the form
     */
    void register(Form form);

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
}
