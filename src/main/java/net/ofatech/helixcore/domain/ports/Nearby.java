package net.ofatech.helixcore.domain.ports;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** Tells which holders are near another in the world. */
public interface Nearby {

    /**
     * @param center a player or NPC, by id
     * @param others who to look for
     * @param radius how far to look, in blocks
     * @return the others that are in the same world as the centre and within the radius; empty if the centre is
     *     not in a world
     */
    Set<UUID> near(UUID center, Collection<UUID> others, double radius);
}
