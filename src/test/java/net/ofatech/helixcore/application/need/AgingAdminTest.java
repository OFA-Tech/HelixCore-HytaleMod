package net.ofatech.helixcore.application.need;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AgingApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.need.Aging.State;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.infrastructure.persistence.SavedJson;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An admin sets how long a year is in an age and what a trait gains per whole year; kept in a file. */
class AgingAdminTest {

    @TempDir
    Path folder;

    private TestSaves saves;
    private Path file;
    private final Map<PlayerId, State> saved = new HashMap<>();
    private AgingService aging;

    @BeforeEach
    void start() {
        saves = new TestSaves();
        file = folder.resolve("age-overrides.json");
        aging = newService(saves, file);
    }

    private AgingService newService(TestSaves s, Path f) {
        return new AgingService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public State load(PlayerId player) {
                        return saved.getOrDefault(player, State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, State state) {
                        saved.put(player, state);
                    }
                },
                proxy(PowersApi.class),
                proxy(PlayerFacts.class),
                proxy(PlayerItems.class),
                (player, actions) -> {},
                (player, signal) -> {},
                (player, title, body) -> {},
                s.file(f, SavedJson.FORMAT),
                f,
                (message, error) -> warnings.add(message));
    }

    @SuppressWarnings("unchecked")
    private static <T> T answering(Class<T> type, java.util.function.BiFunction<String, Object[], Object> answer) {
        return (T) Proxy.newProxyInstance(
                AgingAdminTest.class.getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, args) -> answer.apply(method.getName(), args));
    }

    private final List<String> warnings = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type) {
        return (T) Proxy.newProxyInstance(
                AgingAdminTest.class.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> null);
    }

    private void register(Aging age) {
        aging.register("demo", 0, age);
    }

    private static Aging vampireWithYears() {
        return new Aging(
                "vampire",
                "Vampire",
                Optional.empty(),
                true,
                Optional.of(Duration.ofDays(365)),
                List.of(),
                List.of(new Aging.Growth("strength", 0.1, 1, 10)));
    }

    private static Aging noYears() {
        return new Aging(
                "no-years",
                "No years",
                Optional.empty(),
                true,
                Optional.empty(),
                List.of(),
                List.of(new Aging.Growth("strength", 0.1, 0, 10)));
    }

    @Test
    void theYearLengthIsReadFromThePack() {
        register(vampireWithYears());
        Result<Optional<Duration>> done = aging.yearDays("vampire");
        assertThat(done.isSuccess()).isTrue();
        assertThat(done.value()).hasValue(Duration.ofDays(365));
    }

    @Test
    void anAdminCanSetTheYearLength() {
        register(vampireWithYears());
        assertThat(aging.setYearDays("vampire", 730).isSuccess()).isTrue();
        assertThat(aging.yearDays("vampire").value()).hasValue(Duration.ofDays(730));
    }

    @Test
    void clearingTheYearLengthBringsThePackBack() {
        register(vampireWithYears());
        aging.setYearDays("vampire", 730);
        assertThat(aging.clearYearDays("vampire").isSuccess()).isTrue();
        assertThat(aging.yearDays("vampire").value()).hasValue(Duration.ofDays(365));
    }

    @Test
    void clearingWorksEvenWhenThePackIsNotLoaded() {
        register(vampireWithYears());
        aging.setYearDays("vampire", 730);
        // A service without the pack registered can still take the admin's override out.
        AgingService restarted = newService(saves, file);
        assertThat(restarted.clearYearDays("vampire").isSuccess()).isTrue();
    }

    @Test
    void anUnknownAgeIsRefused() {
        assertThat(aging.setYearDays("missing", 365).error().code()).isEqualTo("Aging.NoSuchAge");
        assertThat(aging.clearYearDays("missing").error().code()).isEqualTo("Aging.NoSuchAge");
    }

    @Test
    void blankAgeIdsAreRefused() {
        for (String id : new String[] {null, "", " \t"}) {
            assertThat(aging.setYearDays(id, 365).error().code()).isEqualTo("Aging.BadAge");
            assertThat(aging.clearYearDays(id).error().code()).isEqualTo("Aging.BadAge");
        }
    }

    @Test
    void anAgeWithoutYearsCannotChangeItsYearLength() {
        register(noYears());
        assertThat(aging.setYearDays("no-years", 365).error().code()).isEqualTo("Aging.NotAYear");
        assertThat(aging.clearYearDays("no-years").error().code()).isEqualTo("Aging.NotAYear");
    }

    @Test
    void daysBelowOneAreRefused() {
        register(vampireWithYears());
        for (long days : new long[] {0, -1}) {
            assertThat(aging.setYearDays("vampire", days).error().code()).isEqualTo("Aging.BadDays");
        }
    }

    @Test
    void theYearLengthSurvivesARestart() {
        register(vampireWithYears());
        aging.setYearDays("vampire", 730);
        AgingService restarted = newService(saves, file);
        assertThat(restarted.yearDays("vampire").value()).hasValue(Duration.ofDays(730));
    }

    @Test
    void aTraitGainAndCapAreReadAndSet() {
        register(vampireWithYears());
        assertThat(aging.yearGain("vampire", "strength").value()).hasValue(new AgingApi.YearGain(1, 10));
        assertThat(aging.setYearGain("vampire", "strength", 2, 6).isSuccess()).isTrue();
        assertThat(aging.yearGain("vampire", "strength").value()).hasValue(new AgingApi.YearGain(2, 6));
    }

    @Test
    void clearingATraitBringsThePackBack() {
        register(vampireWithYears());
        aging.setYearGain("vampire", "strength", 2, 6);
        assertThat(aging.clearYearGain("vampire", "strength").isSuccess()).isTrue();
        assertThat(aging.yearGain("vampire", "strength").value()).hasValue(new AgingApi.YearGain(1, 10));
    }

    @Test
    void clearingWorksEvenWhenThePackIsNotLoadedForTheTrait() {
        register(vampireWithYears());
        aging.setYearGain("vampire", "strength", 2, 6);
        AgingService restarted = newService(saves, file);
        assertThat(restarted.clearYearGain("vampire", "strength").isSuccess()).isTrue();
    }

    @Test
    void cannotAddATraitToAnAge() {
        register(vampireWithYears());
        assertThat(aging.setYearGain("vampire", "charm", 1, 5).error().code()).isEqualTo("Aging.NoSuchTrait");
        assertThat(aging.clearYearGain("vampire", "charm").error().code()).isEqualTo("Aging.NoSuchTrait");
    }

    @Test
    void anAgeWithoutPerYearGrowthHasNoTraitGain() {
        register(noYears());
        assertThat(aging.yearGain("no-years", "strength").error().code()).isEqualTo("Aging.NoSuchTrait");
    }

    @Test
    void blankTraitIdsAreRefused() {
        register(vampireWithYears());
        for (String trait : new String[] {null, "", " \t"}) {
            assertThat(aging.setYearGain("vampire", trait, 1, 5).error().code()).isEqualTo("Aging.NoSuchTrait");
            assertThat(aging.clearYearGain("vampire", trait).error().code()).isEqualTo("Aging.NoSuchTrait");
        }
    }

    @Test
    void aNegativeCapIsRefused() {
        register(vampireWithYears());
        assertThat(aging.setYearGain("vampire", "strength", 1, -1).error().code())
                .isEqualTo("Aging.BadCap");
    }

    @Test
    void aGainThatIsNotANumberIsRefused() {
        register(vampireWithYears());
        assertThat(aging.setYearGain("vampire", "strength", Double.NaN, 5)
                        .error()
                        .code())
                .isEqualTo("Aging.BadGain");
        assertThat(aging.setYearGain("vampire", "strength", Double.POSITIVE_INFINITY, 5)
                        .error()
                        .code())
                .isEqualTo("Aging.BadGain");
    }

    @Test
    void aChangedGainReachesAnOnlinePlayerTheSameDay() {
        List<Object> given = new ArrayList<>();
        AgingService live = new AgingService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public State load(PlayerId player) {
                        return saved.getOrDefault(player, State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, State state) {
                        saved.put(player, state);
                    }
                },
                answering(PowersApi.class, (name, args) -> {
                    if (name.equals("set")) {
                        given.add(args[2]);
                    }
                    return name.equals("trait") ? 1.0 : null;
                }),
                answering(PlayerFacts.class, (name, args) -> 400L),
                proxy(PlayerItems.class),
                (player, actions) -> {},
                (player, signal) -> {},
                (player, title, body) -> {},
                saves.file(file, SavedJson.FORMAT),
                file,
                (message, error) -> {});
        live.register("demo", 0, vampireWithYears());
        PlayerId player = new PlayerId(java.util.UUID.randomUUID());
        saved.put(player, State.EMPTY.began("vampire", 0));
        live.tick(player);
        live.setYearGain("vampire", "strength", 2, 60);
        live.tick(player);

        assertThat(given.getLast()).isEqualTo(List.of(new Contribution.TraitBonus("strength", 42)));
    }

    @Test
    void theCapOfAGrowthThatTakesAwayIsBelowZero() {
        register(new Aging(
                "frail",
                "Frail",
                Optional.empty(),
                true,
                Optional.of(Duration.ofDays(365)),
                List.of(),
                List.of(new Aging.Growth("strength", 0, -1, -10))));

        assertThat(aging.setYearGain("frail", "strength", -2, 5).error().code()).isEqualTo("Aging.BadCap");
        assertThat(aging.setYearGain("frail", "strength", -2, -5).isSuccess()).isTrue();
    }

    @Test
    void aYearTooLongToCountIsRefusedAndNotReadBack() throws java.io.IOException {
        register(vampireWithYears());
        assertThat(aging.setYearDays("vampire", Long.MAX_VALUE).error().code()).isEqualTo("Aging.BadDays");
        java.nio.file.Files.writeString(file, "[{\"id\":\"vampire\",\"yearDays\":9223372036854775807}]");
        AgingService restarted = newService(new TestSaves(), file);
        restarted.register("demo", 0, vampireWithYears());

        assertThat(restarted.yearDays("vampire").value()).hasValue(Duration.ofDays(365));
    }

    @Test
    void oneBadEntryKeepsTheOthersAndACopyOfTheFile() throws java.io.IOException {
        java.nio.file.Files.writeString(file, "[{\"id\":\"vampire\",\"yearDays\":730},7]");
        TestSaves fresh = new TestSaves();
        AgingService restarted = newService(fresh, file);
        restarted.register("demo", 0, vampireWithYears());

        assertThat(restarted.yearDays("vampire").value()).hasValue(Duration.ofDays(730));
        assertThat(folder.resolve("age-overrides.json.broken")).exists();
        assertThat(warnings).hasSize(1);
    }

    @Test
    void agesAreListedInIdOrder() {
        List<String> names = List.of("Zeta", "Yew", "Xan", "Wisp", "Vale");
        AgingService listed = new AgingService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public State load(PlayerId player) {
                        State state = State.EMPTY;
                        for (int i = 0; i < names.size(); i++) {
                            state = state.began("age" + i, 0);
                        }
                        return state;
                    }

                    @Override
                    public void save(PlayerId player, State state) {}
                },
                answering(PowersApi.class, (method, args) -> method.equals("trait") ? 1.0 : null),
                answering(PlayerFacts.class, (method, args) -> 3L),
                proxy(PlayerItems.class),
                (player, actions) -> {},
                (player, signal) -> {},
                (player, title, body) -> {},
                null,
                file,
                null);
        for (int i = names.size() - 1; i >= 0; i--) {
            listed.register(
                    "demo", 0, new Aging("age" + i, names.get(i), Optional.empty(), true, List.of(), List.of()));
        }

        assertThat(listed.current(new PlayerId(java.util.UUID.randomUUID())).keySet())
                .containsExactlyElementsOf(names);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            strings = {
                "{\"gain\":1,\"cap\":-5}",
                "{\"gain\":-1,\"cap\":5}",
                "{\"gain\":1}",
                "{\"cap\":5}",
                "{\"gain\":\"NaN\",\"cap\":5}",
                "{\"gain\":1,\"cap\":\"Infinity\"}"
            })
    void aGainOrCapThatCouldNotBeSetIsNotLoaded(String bad) throws java.io.IOException {
        java.nio.file.Files.writeString(
                file, "[{\"id\":\"vampire\",\"traits\":{\"strength\":" + bad + "}},{\"id\":\"elf\",\"yearDays\":730}]");
        AgingService restarted = newService(new TestSaves(), file);
        restarted.register("demo", 0, vampireWithYears());

        assertThat(restarted.yearGain("vampire", "strength").value()).hasValue(new AgingApi.YearGain(1, 10));
        assertThat(restarted.yearDays("elf").value()).hasValue(Duration.ofDays(730));
        assertThat(folder.resolve("age-overrides.json.broken")).exists();
        assertThat(warnings).hasSize(1);
    }
}
