package net.ofatech.helixcore.domain.ports;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** How the creatures that are out are doing. A body may only be read on its own world's thread, hence the two steps. */
public interface CreatureSight {

    record Sight(String world, int x, int y, int z, int health, int maxHealth) {}

    /** Asks for fresh readings of these bodies; they arrive shortly after. */
    void watch(Set<UUID> bodies);

    /** The last reading; empty when there is no recent one. */
    Optional<Sight> of(UUID body);
}
