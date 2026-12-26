package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Remembers who holds each one-holder power between runs of the server. */
public interface UniqueStore {

    /**
     * @return the holders of each held power, by the power's id
     */
    Map<String, List<UUID>> load();

    void save(Map<String, List<UUID>> holders);
}
