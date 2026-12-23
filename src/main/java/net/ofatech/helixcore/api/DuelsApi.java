package net.ofatech.helixcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Duels: a fight two players agree to, which nobody dies of. The one who would have fallen is left with a
 * sliver of health and has lost. HelixCore fires the signals {@code duel:win} and {@code duel:loss}.
 */
public interface DuelsApi {

    /**
     * Asks another player for a duel; the challenge stands for 30 seconds.
     *
     * @return the one challenged, or {@code Duels.Self}, {@code Duels.Busy}
     */
    Result<PlayerId> challenge(PlayerId challenger, PlayerId challenged);

    /**
     * Accepts the challenge a player was sent; the duel begins.
     *
     * @return the challenger, or {@code Duels.NoChallenge}
     */
    Result<PlayerId> accept(PlayerId challenged);

    /**
     * Gives up the duel a player is in; the other wins.
     *
     * @return whether they were in one
     */
    boolean giveUp(PlayerId player);

    /**
     * @return who the player is duelling now
     */
    Optional<PlayerId> opponent(PlayerId player);
}
