package net.ofatech.helixcore.api;

import java.util.function.Predicate;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.genetics.BodyForm;

/** The true and human-like forms of players whose race has its own body. */
public interface AppearanceApi {
    /**
     * @return the form the player is in; {@code TRUE} until they switch, and again after their race changes
     */
    BodyForm form(PlayerId player);

    /**
     * Switches the player's form. Race bonuses are 10% lower in human-like form and penalties stay; there is a
     * 30-second wait between switches, and the form is saved.
     *
     * @return {@code Appearance.NoHumanForm} when their race has no body of its own, {@code Appearance.NotOpened}
     *     when no rule says they may take the human-like form, or {@code Appearance.TooSoon}
     */
    Result<BodyForm> switchForm(PlayerId player, BodyForm to);

    /**
     * Says who may take a race's human-like form. Without a rule nobody may. Going back to the true form is never
     * asked about.
     *
     * @param raceId the race the rule is for
     * @return call {@link Subscription#close()} to take the rule away
     */
    Subscription opening(String modId, int priority, String raceId, Predicate<PlayerId> rule);
}
