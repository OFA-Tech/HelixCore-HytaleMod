package net.ofatech.helixcore.application.tracking;

import net.ofatech.controlcore.domain.model.PlayerId;

/** The box on the screen that shows the tracked goal. ControlCore's, once it has one; HelixCore draws none. */
public interface GoalBox {

    void show(PlayerId player, Goal goal);

    /** Does nothing when the player tracks something else. */
    void update(PlayerId player, Goal goal);

    void end(PlayerId player, String goalId);
}
