package net.ofatech.helixcore.infrastructure.platforms.multiversaltale;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.helixcore.application.tribe.NativePlaces;
import net.ofatech.multiversaltale.api.MultiversalTaleApi;
import net.ofatech.multiversaltale.domain.model.sky.SkyBody;

/** Where MultiversalTale says worlds are. A class of its own, like the seasons, for an older MultiversalTale. */
final class MultiversalTalePlaceLink {

    private MultiversalTalePlaceLink() {}

    static void start(LinkContext link, Consumer<NativePlaces> use, Runnable older, Consumer<Throwable> failed) {
        AtomicBoolean on = new AtomicBoolean(true);
        AtomicBoolean broken = new AtomicBoolean();
        link.onStop(() -> on.set(false));
        use.accept(new NativePlaces() {
            @Override
            public List<String> of(String world) {
                return ask(api -> {
                    Map<String, String> parents = new HashMap<>();
                    for (SkyBody body : api.worlds().bodies()) {
                        body.parent().ifPresent(parent -> parents.put(body.id(), parent));
                    }
                    List<String> chain = new ArrayList<>();
                    for (String at = api.worlds().at(world).place().orElse(null);
                            at != null && !chain.contains(at);
                            at = parents.get(at)) {
                        chain.add(at);
                    }
                    for (String universe : universes(api, chain)) {
                        if (!chain.contains(universe)) {
                            chain.add(universe);
                        }
                    }
                    return chain;
                });
            }

            @Override
            public boolean knows(String name) {
                return !ask(api -> {
                            List<String> ids = api.worlds().bodies().stream()
                                    .map(SkyBody::id)
                                    .toList();
                            return ids.contains(name) || universes(api, ids).contains(name) ? List.of(name) : List.of();
                        })
                        .isEmpty();
            }

            // A universe is no body of the sky: it is asked of each place. An older MultiversalTale has none.
            private List<String> universes(MultiversalTaleApi api, List<String> places) {
                try {
                    return places.stream()
                            .flatMap(place -> api.places().universeOf(place).stream())
                            .distinct()
                            .toList();
                } catch (LinkageError e) {
                    return List.of();
                }
            }

            private List<String> ask(java.util.function.Function<MultiversalTaleApi, List<String>> question) {
                if (!on.get()) {
                    return List.of();
                }
                try {
                    return MultiversalTaleApi.find().map(question).orElse(List.of());
                } catch (RuntimeException e) {
                    if (broken.compareAndSet(false, true)) {
                        failed.accept(e);
                    }
                } catch (LinkageError e) {
                    on.set(false);
                    older.run();
                }
                return List.of();
            }
        });
    }
}
