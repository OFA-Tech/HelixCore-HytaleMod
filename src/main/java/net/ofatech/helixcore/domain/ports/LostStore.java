package net.ofatech.helixcore.domain.ports;

import java.util.Map;
import java.util.Optional;

/** The races that lost their only tribe: the game day it died out, or -1 if an admin removed it. */
public interface LostStore {

    /** Empty when the file is there and cannot be read. */
    Optional<Map<String, Long>> load();

    boolean save(Map<String, Long> lost);
}
