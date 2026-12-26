package net.ofatech.helixcore.application.creature;

import static net.ofatech.helixcore.api.BestiaryApi.Discovery.DEFEATED;
import static net.ofatech.helixcore.api.BestiaryApi.Discovery.SEEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.BestiaryApi.Entry;
import net.ofatech.helixcore.api.BestiaryApi.Part;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class BestiaryServiceTest {

    private static final PlayerId ANN = PlayerId.of(new UUID(0, 1));

    private final Map<PlayerId, BestiaryService.State> disk = new HashMap<>();
    private final List<String> signals = new ArrayList<>();
    private final List<String> logged = new ArrayList<>();
    private final List<String> heard = new ArrayList<>();
    private boolean diskWorks = true;

    private final StateStore<BestiaryService.State> store = new StateStore<>() {
        @Override
        public BestiaryService.State load(PlayerId player) {
            return disk.getOrDefault(player, BestiaryService.State.EMPTY);
        }

        @Override
        public void save(PlayerId player, BestiaryService.State state) {
            trySave(player, state);
        }

        @Override
        public boolean trySave(PlayerId player, BestiaryService.State state) {
            if (diskWorks) {
                disk.put(player, state);
            }
            return diskWorks;
        }
    };

    private final BestiaryService bestiary = service();

    private BestiaryService service() {
        return new BestiaryService(
                TestTables.fresh(), store, (player, signal) -> signals.add(signal), (what, e) -> logged.add(what));
    }

    private static Entry entry(String id, String... roles) {
        return new Entry(id, Text.of(id), Text.of("group"), Text.of("hint"), List.of(roles), List.of(), List.of());
    }

    @Test
    void anIdTheGuideCouldNotTakeOrTellApartIsRefused() {
        for (String id : List.of("mo.d:cow", "mod:co/w", "mod:vaca-é")) {
            assertThatThrownBy(() -> bestiary.register("mod", 0, entry(id, "Cow")))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        bestiary.register("mod", 0, entry("My_Mod:Cow.d-1", "Cow"));
    }

    @Test
    void meetingThenDefeatingNeverGoesBackAndSignalsEachStepOnce() {
        bestiary.register("mod", 0, entry("mod:cow", "Cow", "Cow_Calf"));

        bestiary.met(ANN, "Cow_Calf");
        bestiary.met(ANN, "Cow");
        bestiary.defeated(ANN, "Cow");
        bestiary.met(ANN, "Cow");

        assertThat(bestiary.of(ANN)).containsExactly(Map.entry("mod:cow", DEFEATED));
        assertThat(signals).containsExactly("bestiary-seen:mod:cow", "bestiary-defeated:mod:cow");
    }

    @Test
    void aDefeatWithoutAMeetingSignalsBothAndIsSaved() {
        bestiary.register("mod", 0, entry("mod:cow", "Cow"));

        bestiary.defeated(ANN, "Cow");

        assertThat(signals).containsExactly("bestiary-seen:mod:cow", "bestiary-defeated:mod:cow");
        assertThat(service().of(ANN)).containsEntry("mod:cow", DEFEATED);
    }

    @Test
    void unknownRolesAndUnknownEntriesDoNothing() {
        bestiary.met(ANN, "Cow");

        assertThat(bestiary.mark(ANN, "mod:cow", SEEN)).isFalse();
        assertThat(disk).isEmpty();
    }

    @Test
    void aRoleHeldByTwoEntriesCountsForOneAndAPackBeatsTheBuiltInOne() {
        bestiary.register("helixcore", Integer.MIN_VALUE, entry("helixcore:cow", "Cow"));
        bestiary.register("mod", 0, entry("mod:cattle", "Cow"));

        bestiary.met(ANN, "Cow");

        assertThat(bestiary.of(ANN)).containsOnlyKeys("mod:cattle");
        assertThat(logged).anyMatch(line -> line.contains("Cow"));
    }

    @Test
    void anEntryPastALimitIsRefused() {
        assertThatThrownBy(() -> bestiary.register("mod", 0, entry("cow", "Cow")))
                .hasMessageContaining("mod:key");
        assertThatThrownBy(() -> bestiary.register("mod", 0, entry("mod:" + "a".repeat(45), "Cow")))
                .hasMessageContaining("48");
        var part = new Part(Part.Kind.PARAGRAPH, Text.of("text"), null);
        var parts = java.util.Collections.nCopies(21, part);
        assertThatThrownBy(() -> bestiary.register(
                        "mod",
                        0,
                        new Entry("mod:big", Text.of("a"), Text.of("b"), Text.of("c"), List.of("Cow"), parts, parts)))
                .hasMessageContaining("40");
        for (int i = 0; i < 500; i++) {
            bestiary.register("mod", 0, entry("mod:e" + i, "Role" + i));
        }
        assertThatThrownBy(() -> bestiary.register("mod", 0, entry("mod:more", "More")))
                .hasMessageContaining("500");
        bestiary.register("other", 1, entry("mod:e0", "Role0"));
    }

    @Test
    void aRemovedEntryStaysSavedAndComesBack() {
        var registered = bestiary.register("mod", 0, entry("mod:cow", "Cow"));
        bestiary.met(ANN, "Cow");

        registered.close();
        assertThat(bestiary.entries()).isEmpty();
        bestiary.register("mod", 0, entry("mod:cow", "Cow"));

        assertThat(service().of(ANN)).containsEntry("mod:cow", SEEN);
    }

    @Test
    void aFailedWriteIsKeptRetriedAndLoggedOncePerOutage() {
        bestiary.register("mod", 0, entry("mod:cow", "Cow"));
        diskWorks = false;

        bestiary.met(ANN, "Cow");
        bestiary.defeated(ANN, "Cow");
        bestiary.keep();

        assertThat(bestiary.of(ANN)).containsEntry("mod:cow", DEFEATED);
        assertThat(logged).hasSize(1);
        diskWorks = true;
        bestiary.keep();
        assertThat(disk).containsKey(ANN);
        assertThat(disk.get(ANN).entries()).containsEntry("mod:cow", "DEFEATED");

        diskWorks = false;
        bestiary.reset(ANN, "mod:cow");
        assertThat(logged).hasSize(2);
    }

    @Test
    void stoppingWritesWhatCouldNotBeWrittenAndSaysWhenItStillCannot() {
        bestiary.register("mod", 0, entry("mod:cow", "Cow"));
        diskWorks = false;
        bestiary.met(ANN, "Cow");

        assertThat(bestiary.flush()).isFalse();
        diskWorks = true;
        assertThat(bestiary.flush()).isTrue();
        assertThat(disk.get(ANN).entries()).containsEntry("mod:cow", "SEEN");
    }

    @Test
    void resetLocksAgainAndListenersHearEveryChangeEvenIfOneThrows() {
        bestiary.register("mod", 0, entry("mod:cow", "Cow"));
        bestiary.onChange((player, id, now) -> {
            throw new IllegalStateException("broken");
        });
        bestiary.onChange(
                (player, id, now) -> heard.add(id + " " + now.map(Enum::name).orElse("unknown")));

        assertThatCode(() -> bestiary.mark(ANN, "mod:cow", SEEN)).doesNotThrowAnyException();

        assertThat(bestiary.reset(ANN, "mod:cow")).isTrue();
        assertThat(bestiary.reset(ANN, "mod:cow")).isFalse();
        assertThat(bestiary.of(ANN)).isEmpty();
        assertThat(heard).containsExactly("mod:cow SEEN", "mod:cow unknown");
    }

    @Test
    void theGrantCommandTakesOneEntryOrAllAndCountsWhatChanged() {
        bestiary.register("mod", 0, entry("demo:wolf", "Wolf"));
        bestiary.register("mod", 0, entry("demo:bear", "Bear"));

        assertThat(bestiary.granted(ANN, ANN, "Ann", "demo:wolf", "petted")).isEqualTo("Say seen or defeated.");
        assertThat(bestiary.granted(ANN, ANN, "Ann", "demo:cat", "seen"))
                .isEqualTo("There is no bestiary entry demo:cat.");
        assertThat(bestiary.of(ANN)).isEmpty();
        assertThat(bestiary.granted(ANN, ANN, "Ann", "demo:wolf", "SEEN")).isEqualTo("Entries unlocked for Ann: 1.");
        assertThat(bestiary.granted(ANN, ANN, "Ann", "all", "seen")).isEqualTo("Entries unlocked for Ann: 1.");
        assertThat(bestiary.of(ANN)).containsOnlyKeys("demo:wolf", "demo:bear");
    }

    @Test
    void theResetCommandLocksOneEntryOrAllThePlayerKnows() {
        bestiary.register("mod", 0, entry("demo:wolf", "Wolf"));
        bestiary.register("mod", 0, entry("demo:bear", "Bear"));
        // Known from a mod that is not loaded now.
        disk.put(ANN, new BestiaryService.State(Map.of("gone:drake", "SEEN")));
        bestiary.granted(ANN, ANN, "Ann", "all", "defeated");

        assertThat(bestiary.forgotten(ANN, ANN, "Ann", "demo:cat")).isEqualTo("Entries locked again for Ann: 0.");
        assertThat(bestiary.forgotten(ANN, ANN, "Ann", "demo:wolf")).isEqualTo("Entries locked again for Ann: 1.");
        assertThat(bestiary.forgotten(ANN, ANN, "Ann", "all")).isEqualTo("Entries locked again for Ann: 2.");
        assertThat(bestiary.of(ANN)).isEmpty();
    }

    @Test
    void aCommandTakesAnIdOrTheNameOfSomeoneOnline() {
        java.util.function.Function<String, java.util.Optional<PlayerId>> online =
                name -> java.util.Optional.ofNullable(name.equals("Ann") ? ANN : null);
        PlayerId away = PlayerId.of(new UUID(0, 9));

        assertThat(net.ofatech.helixcore.application.PlayerArguments.byNameOrId(
                        away.value().toString(), online))
                .isEqualTo(away);
        assertThat(net.ofatech.helixcore.application.PlayerArguments.byNameOrId("Ann", online))
                .isEqualTo(ANN);
        assertThat(net.ofatech.helixcore.application.PlayerArguments.byNameOrId("Nobody", online))
                .isNull();
    }
}
