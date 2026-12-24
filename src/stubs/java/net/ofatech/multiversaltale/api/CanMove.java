package net.ofatech.multiversaltale.api;

import net.ofatech.multiversaltale.domain.model.PlayerId;

/** MultiversalTale's own interface, only to compile against; never shipped. */
@FunctionalInterface
public interface CanMove {

    boolean canMove(PlayerId player);
}
