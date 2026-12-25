package net.ofatech.helixcore.infrastructure.platforms.multiversaltale;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.multiversaltale.api.MultiversalTaleApi;

/** MultiversalTale's season of a world. A class of its own, like the danger ratings, for an older MultiversalTale. */
final class MultiversalTaleSeasonLink {

    private MultiversalTaleSeasonLink() {}

    static void start(LinkContext link, Consumer<Function<String, String>> use, Runnable older) {
        AtomicBoolean on = new AtomicBoolean(true);
        AtomicBoolean told = new AtomicBoolean();
        link.onStop(() -> on.set(false));
        use.accept(world -> {
            if (!on.get()) {
                return "";
            }
            try {
                return MultiversalTaleApi.find()
                        .flatMap(api -> api.sky().season(world))
                        .map(now -> now.season().id())
                        .orElse("");
            } catch (LinkageError e) {
                on.set(false);
                if (told.compareAndSet(false, true)) {
                    older.run();
                }
                return "";
            }
        });
    }
}
