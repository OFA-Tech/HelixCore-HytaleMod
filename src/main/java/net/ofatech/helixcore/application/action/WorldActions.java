package net.ofatech.helixcore.application.action;

import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.action.Action;

/** Does the actions that change the world around a player: constructs and telekinesis. */
public final class WorldActions implements BiConsumer<PlayerId, Action> {

    private final Predicate<PlayerId> mayConstruct;
    private final MovementApi movement;
    private final BiConsumer<PlayerId, Action.Construct> build;
    private final BiConsumer<PlayerId, Action.Design> design;

    /**
     * @param mayConstruct placing blocks is griefing in the wrong hands, so the server owner decides who may
     */
    public WorldActions(
            Predicate<PlayerId> mayConstruct,
            MovementApi movement,
            BiConsumer<PlayerId, Action.Construct> build,
            BiConsumer<PlayerId, Action.Design> design) {
        this.mayConstruct = mayConstruct;
        this.movement = movement;
        this.build = build;
        this.design = design;
    }

    @Override
    public void accept(PlayerId player, Action action) {
        if (action instanceof Action.Construct construct) {
            if (mayConstruct.test(player)) {
                build.accept(player, construct);
            }
        } else if (action instanceof Action.Design asked) {
            if (mayConstruct.test(player)) {
                design.accept(player, asked);
            }
        } else if (action instanceof Action.Grab grab) {
            movement.grab(player, grab.range(), grab.distance());
        } else if (action instanceof Action.Hurl hurl) {
            movement.hurl(player, hurl.speed());
        }
    }
}
