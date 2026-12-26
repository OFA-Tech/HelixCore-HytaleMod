package net.ofatech.helixcore.application.tracking;

import net.ofatech.controlcore.domain.model.PlayerId;

/** The box on the screen that shows the tracked goal: ControlCore's, one for each player. */
public interface GoalBox {

    void show(PlayerId player, Goal goal);

    /** Does nothing when the box holds another mod's goal, or none. */
    void update(PlayerId player, Goal goal);

    void end(PlayerId player);

    /** Whether our goal is in the box. */
    boolean holds(PlayerId player);

    /** Whether anything is, ours or another mod's. */
    boolean taken(PlayerId player);
}
