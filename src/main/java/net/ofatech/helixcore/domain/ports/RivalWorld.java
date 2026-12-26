package net.ofatech.helixcore.domain.ports;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.rival.Killer;
import net.ofatech.helixcore.domain.model.rival.Rival;

/** The world rivals visit. */
public interface RivalWorld {

    /**
     * @return whether the player is alive and in a normal world, not one made for one visit such as a dungeon
     */
    boolean reachable(PlayerId player);

    /** Whether the player stands where no rival may arrive or attack. */
    boolean sheltered(PlayerId player);

    /**
     * Puts a rival's body in the world, some way from its player; called on the thread of that player's world.
     *
     * @param body the entity id the body must have
     * @param name what it is called, with its title
     * @param look the model attachment for each slot its scars change
     * @return whether it stands there; not if no place fits
     */
    boolean appear(Rival rival, UUID body, String name, Map<String, String> look);

    /**
     * Takes a creature out of the world if it may become a rival.
     *
     * @param creature its entity id
     * @param becomes asked on the thread of the creature's world
     * @return whether it was taken out; false for one that is not loaded
     */
    CompletableFuture<Boolean> take(UUID creature, Function<Killer, CompletionStage<Boolean>> becomes);

    /** Takes a body out of the world, with no drops; nothing if it is not loaded. Never waits. */
    void remove(UUID body);
}
