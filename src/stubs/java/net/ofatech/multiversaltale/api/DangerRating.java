package net.ofatech.multiversaltale.api;

import java.util.Optional;
import net.ofatech.multiversaltale.domain.model.PlayerId;
import net.ofatech.multiversaltale.domain.model.danger.Rating;

/** MultiversalTale's own interface, only to compile against; never shipped. */
@FunctionalInterface
public interface DangerRating {

    Optional<Rating> rating(PlayerId player, String danger);

    default void exposed(PlayerId player, String danger, double strength) {}
}
