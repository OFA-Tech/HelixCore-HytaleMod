package net.ofatech.helixcore.domain.ports;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Remembers which players creatures were told to forget, and when, for the creatures that were not loaded then. */
public interface ForgottenStore {

    Map<UUID, Instant> load();

    void save(Map<UUID, Instant> forgotten);
}
