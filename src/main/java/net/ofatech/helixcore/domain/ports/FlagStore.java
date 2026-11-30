package net.ofatech.helixcore.domain.ports;

import java.util.Set;

/** Remembers the flags of the whole server between runs. */
public interface FlagStore {

    Set<String> load();

    void save(Set<String> flags);
}
