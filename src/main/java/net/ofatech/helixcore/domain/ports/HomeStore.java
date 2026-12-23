package net.ofatech.helixcore.domain.ports;

import java.util.Collection;
import net.ofatech.helixcore.domain.model.world.Home;

/** Remembers the homes between runs of the server. */
public interface HomeStore {

    Collection<Home> load();

    void save(Collection<Home> homes);
}
