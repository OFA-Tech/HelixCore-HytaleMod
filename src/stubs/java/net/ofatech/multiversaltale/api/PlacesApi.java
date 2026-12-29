/* Stand-in for MultiversalTale at 3784178: only what HelixCore calls, with the same signatures. */
package net.ofatech.multiversaltale.api;

import java.util.Optional;

public interface PlacesApi {

    Optional<String> universeOf(String placeId);
}
