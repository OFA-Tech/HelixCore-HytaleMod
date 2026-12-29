/* Stand-in for MultiversalTale at 3b8dd4b: only what HelixCore calls, with the same signatures. */
package net.ofatech.multiversaltale.domain.model.sky;

import java.util.Optional;

public record SkyBody(String id, Optional<String> declaredIn) {

    public Optional<String> parent() {
        return declaredIn;
    }
}
