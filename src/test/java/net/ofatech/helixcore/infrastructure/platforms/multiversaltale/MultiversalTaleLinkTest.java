package net.ofatech.helixcore.infrastructure.platforms.multiversaltale;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.multiversaltale.api.CanMove;
import net.ofatech.multiversaltale.api.DangerRating;
import net.ofatech.multiversaltale.api.GroupSource;
import net.ofatech.multiversaltale.domain.model.danger.Rating;
import org.junit.jupiter.api.Test;

class MultiversalTaleLinkTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final UUID BO = new UUID(0, 2);

    private final Map<Class<?>, Object> offered = new HashMap<>();
    private final LinkContext context = new LinkContext() {
        @Override
        public <E extends DomainEvent> void subscribe(Class<E> type, Consumer<? super E> listener) {}

        @Override
        public <S> void offer(Class<S> service, int priority, S provider) {
            offered.put(service, provider);
        }

        @Override
        public void run(Runnable work) {
            work.run();
        }

        @Override
        public void onStop(Runnable cleanup) {}
    };

    private final NeedsApi needs = (NeedsApi) java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {NeedsApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("rating")) {
                    return args[0].equals(PlayerId.of(ANA))
                            ? java.util.Optional.of(net.ofatech.helixcore.domain.model.need.Rating.STRONGER)
                            : java.util.Optional.empty();
                }
                return null;
            });

    private static <T> T fake(Class<T> type, java.util.function.BiFunction<String, Object[], Object> answer) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, args) -> answer.apply(method.getName(), args)));
    }

    @Test
    void theSeasonIsMultiversalTalesWhileTheLinkIsOnAndTheModIsThere() {
        var summer = new net.ofatech.multiversaltale.domain.model.sky.SeasonNow(
                "set", new net.ofatech.multiversaltale.domain.model.sky.Season("summer", "High Summer", 1, 1), 1, 2);
        var sky = fake(
                net.ofatech.multiversaltale.api.SkyApi.class,
                (name, args) -> args[0].equals("orbis") ? java.util.Optional.of(summer) : java.util.Optional.empty());
        var mod = fake(net.ofatech.multiversaltale.api.MultiversalTaleApi.class, (name, args) -> sky);
        var season = new java.util.ArrayList<java.util.function.Function<String, String>>();
        Runnable[] stop = {null};
        var stoppable = fake(LinkContext.class, (name, args) -> {
            if (name.equals("onStop")) {
                stop[0] = (Runnable) args[0];
            }
            return null;
        });

        MultiversalTaleLink.seasons(stoppable, season::add, () -> {}, e -> {});

        assertThat(season.get(0).apply("orbis")).as("the mod is not loaded").isEmpty();
        net.ofatech.multiversaltale.api.MultiversalTaleApiProvider.register(mod);
        try {
            assertThat(season.get(0).apply("orbis")).isEqualTo("summer");
            assertThat(season.get(0).apply("a world without seasons")).isEmpty();
            stop[0].run();
            assertThat(season.get(0).apply("orbis")).isEmpty();
        } finally {
            net.ofatech.multiversaltale.api.MultiversalTaleApiProvider.unregister(mod);
        }
    }

    @Test
    void anOlderMultiversalTaleWithoutASkyIsToldOnceAndAnswersNoSeason() {
        var mod = fake(net.ofatech.multiversaltale.api.MultiversalTaleApi.class, (name, args) -> {
            throw new NoSuchMethodError("sky");
        });
        var season = new java.util.ArrayList<java.util.function.Function<String, String>>();
        int[] told = {0};

        MultiversalTaleLink.seasons(context, season::add, () -> told[0]++, e -> {});
        var asked = season.get(0);
        net.ofatech.multiversaltale.api.MultiversalTaleApiProvider.register(mod);
        try {
            assertThat(asked.apply("orbis")).isEmpty();
            assertThat(asked.apply("orbis")).isEmpty();
        } finally {
            net.ofatech.multiversaltale.api.MultiversalTaleApiProvider.unregister(mod);
        }
        assertThat(told[0]).isEqualTo(1);
    }

    @Test
    void aSkyThatThrowsAnswersNoSeasonAndIsLoggedOnceUntilItWorksAgain() {
        boolean[] broken = {true};
        var sky = fake(net.ofatech.multiversaltale.api.SkyApi.class, (name, args) -> {
            if (broken[0]) {
                throw new IllegalStateException("broken sky");
            }
            return java.util.Optional.empty();
        });
        var mod = fake(net.ofatech.multiversaltale.api.MultiversalTaleApi.class, (name, args) -> sky);
        var season = new java.util.ArrayList<java.util.function.Function<String, String>>();
        int[] failed = {0};

        MultiversalTaleLink.seasons(context, season::add, () -> {}, e -> failed[0]++);
        net.ofatech.multiversaltale.api.MultiversalTaleApiProvider.register(mod);
        try {
            assertThat(season.get(0).apply("orbis")).isEmpty();
            assertThat(season.get(0).apply("orbis")).isEmpty();
            assertThat(failed[0]).isEqualTo(1);
            broken[0] = false;
            assertThat(season.get(0).apply("orbis")).isEmpty();
            broken[0] = true;
            assertThat(season.get(0).apply("orbis")).isEmpty();
            assertThat(failed[0]).isEqualTo(2);
        } finally {
            net.ofatech.multiversaltale.api.MultiversalTaleApiProvider.unregister(mod);
        }
    }

    @Test
    void aPlaceOfAnotherUniverseIsAlsoInThatUniverse() {
        places(
                (name, args) -> args[0].equals("mt:other_mars")
                        ? java.util.Optional.of("mt:other")
                        : java.util.Optional.empty(),
                native_ -> {
                    assertThat(native_.of("red")).containsExactly("mt:other_mars", "mt:other");
                    assertThat(native_.knows("mt:other")).isTrue();
                    assertThat(native_.knows("mt:none")).isFalse();
                });
    }

    @Test
    void anOlderMultiversalTaleWithoutUniversesStillSaysWhereWorldsAre() {
        places(
                (name, args) -> {
                    throw new NoSuchMethodError("universeOf");
                },
                native_ -> {
                    assertThat(native_.of("red")).containsExactly("mt:other_mars");
                    assertThat(native_.knows("mt:other_mars")).isTrue();
                });
    }

    private void places(
            java.util.function.BiFunction<String, Object[], Object> universes,
            Consumer<net.ofatech.helixcore.application.tribe.NativePlaces> check) {
        var body =
                new net.ofatech.multiversaltale.domain.model.sky.SkyBody("mt:other_mars", java.util.Optional.empty());
        var at =
                new net.ofatech.multiversaltale.domain.model.place.WorldDetails(java.util.Optional.of("mt:other_mars"));
        var worlds = fake(
                net.ofatech.multiversaltale.api.WorldsApi.class,
                (name, args) -> name.equals("at") ? at : java.util.List.of(body));
        var places = fake(net.ofatech.multiversaltale.api.PlacesApi.class, universes);
        var mod = fake(
                net.ofatech.multiversaltale.api.MultiversalTaleApi.class,
                (name, args) -> name.equals("places") ? places : worlds);
        var link = new java.util.ArrayList<net.ofatech.helixcore.application.tribe.NativePlaces>();
        MultiversalTalePlaceLink.start(context, link::add, () -> {}, e -> {
            throw new AssertionError(e);
        });
        net.ofatech.multiversaltale.api.MultiversalTaleApiProvider.register(mod);
        try {
            check.accept(link.get(0));
        } finally {
            net.ofatech.multiversaltale.api.MultiversalTaleApiProvider.unregister(mod);
        }
    }

    @Test
    void theDangerRatingsAnswerInMultiversalTalesOwnTypes() {
        int[] older = {0};

        MultiversalTaleLink.dangers(context, needs, () -> older[0]++);

        DangerRating ratings = (DangerRating) offered.get(DangerRating.class);
        var ana = new net.ofatech.multiversaltale.domain.model.PlayerId(ANA);
        assertThat(ratings.rating(ana, "multiversaltale:cold")).contains(Rating.STRONGER);
        assertThat(ratings.rating(new net.ofatech.multiversaltale.domain.model.PlayerId(BO), "multiversaltale:cold"))
                .isEmpty();
        assertThat(older[0]).isZero();
    }

    @Test
    void anOlderMultiversalTaleWithoutDangerRatingsIsToldOnceAndKeepsTheRest() throws Exception {
        // Our classes loaded again, where MultiversalTale's DangerRating is not to be found.
        ClassLoader older = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.equals("net.ofatech.multiversaltale.api.DangerRating")) {
                    throw new ClassNotFoundException(name);
                }
                if (!name.startsWith("net.ofatech.helixcore.infrastructure.platforms.multiversaltale.")) {
                    return super.loadClass(name, resolve);
                }
                Class<?> found = findLoadedClass(name);
                if (found != null) {
                    return found;
                }
                try (var bytes = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    byte[] read = bytes.readAllBytes();
                    return defineClass(name, read, 0, read.length);
                } catch (java.io.IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
        };
        Class<?> loaded = older.loadClass(MultiversalTaleLink.class.getName());
        int[] told = {0};
        Runnable tell = () -> told[0]++;

        loaded.getMethod("dangers", LinkContext.class, NeedsApi.class, Runnable.class)
                .invoke(null, context, needs, tell);

        assertThat(told[0]).isEqualTo(1);
        assertThat(offered).isEmpty();
    }

    @Test
    void onlyTheLinkClassesNameMultiversalTaleSoHelixCoreRunsWithoutIt() throws Exception {
        try (var files = java.nio.file.Files.walk(java.nio.file.Path.of("src/main/java"))) {
            assertThat(files.filter(file -> file.toString().endsWith(".java"))
                            .filter(file -> !file.getParent().endsWith("multiversaltale"))
                            .filter(file -> read(file).contains("net.ofatech.multiversaltale.")))
                    .isEmpty();
        }
    }

    private static String read(java.nio.file.Path file) {
        try {
            return java.nio.file.Files.readString(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void bothServicesAnswerInMultiversalTalesOwnTypes() {
        MultiversalTaleLink.start(
                context,
                player -> player.equals(PlayerId.of(ANA)) ? Set.of(BO) : Set.of(),
                player -> player.equals(PlayerId.of(ANA)));
        var ana = new net.ofatech.multiversaltale.domain.model.PlayerId(ANA);
        var bo = new net.ofatech.multiversaltale.domain.model.PlayerId(BO);

        assertThat(offered).containsOnlyKeys(GroupSource.class, CanMove.class);
        GroupSource groups = (GroupSource) offered.get(GroupSource.class);
        assertThat(groups.membersWith(ana)).containsExactly(bo);
        assertThat(groups.membersWith(bo)).isEmpty();
        CanMove moves = (CanMove) offered.get(CanMove.class);
        assertThat(moves.canMove(ana)).isTrue();
        assertThat(moves.canMove(bo)).isFalse();
    }
}
