package net.ofatech.helixcore.application.tracking;

import net.ofatech.controlcore.api.HubTrackingApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Tracked;
import net.ofatech.controlcore.domain.model.text.Text;

public final class ControlCoreGoalBox implements GoalBox {

    // One id for every goal: there is one box, so this is all that update and end need to tell ours apart.
    private static final String ID = "helixcore:goal";

    private final HubTrackingApi tracking;

    public ControlCoreGoalBox(HubTrackingApi tracking) {
        this.tracking = tracking;
    }

    @Override
    public void show(PlayerId player, Goal goal) {
        tracking.track(player, box(goal));
    }

    @Override
    public void update(PlayerId player, Goal goal) {
        tracking.update(player, ID, box(goal));
    }

    @Override
    public void end(PlayerId player) {
        tracking.end(player, ID);
    }

    @Override
    public boolean holds(PlayerId player) {
        return tracking.of(player).filter(ID::equals).isPresent();
    }

    @Override
    public boolean taken(PlayerId player) {
        return tracking.of(player).isPresent();
    }

    private static Tracked box(Goal goal) {
        Tracked box = Tracked.of(ID, Text.of(goal.title()), Text.of(goal.line()));
        return goal.target() > 0 ? box.withProgress(goal.done(), goal.target()) : box;
    }
}
