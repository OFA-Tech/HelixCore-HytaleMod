package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.world.Home;

/** Puts encounters into the game's worlds and takes them out. */
public interface EncounterWorld {

    /**
     * @return the ids of the encounters that can be started
     */
    List<String> installed();

    /**
     * @return the new run's entity id; empty if the world is not loaded or the game refused
     */
    Optional<UUID> start(String encounter, Home.Spot at);

    /**
     * Removes a running encounter and every creature it spawned.
     *
     * @return whether it was there to remove
     */
    boolean stop(UUID run, String world);
}
