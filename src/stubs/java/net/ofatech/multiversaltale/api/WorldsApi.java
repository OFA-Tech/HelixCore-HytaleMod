/* Stand-in for MultiversalTale at 3b8dd4b: only what HelixCore calls, with the same signatures. */
package net.ofatech.multiversaltale.api;

import java.util.List;
import net.ofatech.multiversaltale.domain.model.place.WorldDetails;
import net.ofatech.multiversaltale.domain.model.sky.SkyBody;

public interface WorldsApi {

    WorldDetails at(String world);

    List<SkyBody> bodies();
}
