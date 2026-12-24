package net.ofatech.multiversaltale.api;

import java.util.Set;
import net.ofatech.multiversaltale.domain.model.PlayerId;

/** MultiversalTale's own interface, only to compile against; never shipped. */
@FunctionalInterface
public interface GroupSource {

    Set<PlayerId> membersWith(PlayerId player);
}
