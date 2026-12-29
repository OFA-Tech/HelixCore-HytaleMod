/* Stand-in for MultiversalTale at 1d6d3a1: only what HelixCore calls, with the same signatures. */
package net.ofatech.multiversaltale.api;

import java.util.Optional;

public interface MultiversalTaleApi {

    static Optional<MultiversalTaleApi> find() {
        return MultiversalTaleApiProvider.find();
    }

    PlacesApi places();

    SkyApi sky();

    WorldsApi worlds();
}
