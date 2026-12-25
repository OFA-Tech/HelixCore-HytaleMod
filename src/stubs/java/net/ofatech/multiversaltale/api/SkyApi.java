/* Stand-in for MultiversalTale at 1d6d3a1: only what HelixCore calls, with the same signatures. */
package net.ofatech.multiversaltale.api;

import java.util.Optional;
import net.ofatech.multiversaltale.domain.model.sky.SeasonNow;

public interface SkyApi {

    Optional<SeasonNow> season(String world);
}
