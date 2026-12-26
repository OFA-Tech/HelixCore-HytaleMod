package net.ofatech.helixcore.api;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/** The quest or contract a player keeps on their screen. */
public interface TrackingApi {

    /**
     * Puts a goal on an online player's screen, as {@code /hx-track} does.
     *
     * @param goal the goal's id, a quest's id, or its name
     * @return the goal's title, or {@code Goals.Gone}, {@code Goals.Several} or {@code Goals.Refused}
     */
    Result<String> track(PlayerId player, String goal);
}
