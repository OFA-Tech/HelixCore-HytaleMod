/* Stand-in for MultiversalTale at 1d6d3a1: only what HelixCore calls, with the same signatures. */
package net.ofatech.multiversaltale.api;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

public final class MultiversalTaleApiProvider {

    private static final AtomicReference<MultiversalTaleApi> CURRENT = new AtomicReference<>();

    private MultiversalTaleApiProvider() {}

    static Optional<MultiversalTaleApi> find() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static void register(MultiversalTaleApi api) {
        CURRENT.compareAndSet(null, api);
    }

    public static void unregister(MultiversalTaleApi api) {
        CURRENT.compareAndSet(api, null);
    }
}
