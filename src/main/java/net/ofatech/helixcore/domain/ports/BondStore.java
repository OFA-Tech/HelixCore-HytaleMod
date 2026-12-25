package net.ofatech.helixcore.domain.ports;

import java.util.Collection;
import net.ofatech.helixcore.domain.model.group.Bond;

/** Remembers the bonds between players between runs of the server. */
public interface BondStore {

    Collection<Bond> load();

    boolean save(Collection<Bond> bonds);
}
