package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.ofatech.helixcore.domain.model.world.Home;

/** Puts encounters into the game's worlds and takes them out. It never waits for a world. */
public interface EncounterWorld {

    /**
     * @return the ids of the encounters that can be started
     */
    List<String> installed();

    /**
     * @return the new run's entity id; empty if the world is not loaded or the game refused
     */
    CompletableFuture<Optional<UUID>> start(String encounter, Home.Spot at);

    /**
     * Removes a running encounter and every creature it spawned.
     *
     * @return whether it was there to remove
     */
    CompletableFuture<Boolean> stop(UUID run, String world);
}
