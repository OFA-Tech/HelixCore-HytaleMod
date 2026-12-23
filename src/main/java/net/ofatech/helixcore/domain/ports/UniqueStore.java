package net.ofatech.helixcore.domain.ports;

import java.util.Map;
import java.util.UUID;

/** Remembers who holds each one-holder power between runs of the server. */
public interface UniqueStore {

    /**
     * @return the holder of each held power, by the power's id
     */
    Map<String, UUID> load();

    void save(Map<String, UUID> holders);
}
