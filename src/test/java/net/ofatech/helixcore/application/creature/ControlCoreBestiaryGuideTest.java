package net.ofatech.helixcore.application.creature;

import static net.ofatech.helixcore.api.BestiaryApi.Discovery.DEFEATED;
import static net.ofatech.helixcore.api.BestiaryApi.Discovery.SEEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.application.guide.GuideContent;
import net.ofatech.controlcore.application.guide.GuideLocks;
import net.ofatech.controlcore.application.guide.GuideSearch;
import net.ofatech.controlcore.application.guide.GuideService;
import net.ofatech.controlcore.application.guide.GuideSettings;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.guide.GuideHit;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.BestiaryApi.Entry;
import net.ofatech.helixcore.api.BestiaryApi.Part;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.Test;

/** Against ControlCore's own Guide, so what a locked entry hides is checked where players read it. */
class ControlCoreBestiaryGuideTest {

    private static final PlayerId ANN = PlayerId.of(new UUID(0, 1));

    private final Map<PlayerId, BestiaryService.State> disk = new HashMap<>();
    private final List<String> logged = new ArrayList<>();
    private final List<String> opened = new ArrayList<>();
    private boolean broken;
    private boolean full;
    private int registered;
    private final GuideService guide = guide();
    private final BestiaryService bestiary =
            new BestiaryService(TestTables.fresh(), store(), (player, signal) -> {}, (what, e) -> logged.add(what));
    private final ControlCoreBestiaryGuide book =
            new ControlCoreBestiaryGuide(limited(), bestiary, (what, e) -> logged.add(what));

    private static Entry entry(String id, String name) {
        return new Entry(
                id,
                Text.of(name),
                Text.of("Beasts"),
                Text.of("Somewhere damp."),
                List.of(name),
                List.of(new Part(Part.Kind.PARAGRAPH, Text.of("Croaks at night."), null)),
                List.of(new Part(Part.Kind.FACT, Text.of("Weakness"), Text.of("salt"))));
    }

    private Subscription toad() {
        Subscription subscription = bestiary.register("mod", 0, entry("mod:toad", "Marsh Toad"));
        book.refresh();
        return subscription;
    }

    private List<String> found(String words) {
        return guide.search(ANN, words).join().value().stream()
                .map(GuideHit::title)
                .toList();
    }

    @Test
    void anEntryNobodyMetShowsNoNameHintOrTextThroughTheGuide() {
        toad();

        assertThat(found("Toad")).isEmpty();
        assertThat(found("damp")).isEmpty();
        assertThat(found("croaks")).isEmpty();
        assertThat(found("salt")).isEmpty();
        assertThat(guide.find(ANN, "Marsh Toad", Text::fallbackText).isFailure())
                .isTrue();
        assertThat(guide.bookmark(ANN, "helixcore:b.mod.toad").isFailure()).isTrue();
    }

    @Test
    void meetingOpensTheSeenPagesAndOnlyDefeatingTheRest() {
        toad();

        bestiary.mark(ANN, "mod:toad", SEEN);
        assertThat(found("Toad")).containsExactly("Marsh Toad");
        assertThat(found("croaks")).containsExactly("Marsh Toad");
        assertThat(found("salt")).isEmpty();

        bestiary.mark(ANN, "mod:toad", DEFEATED);
        assertThat(found("salt")).containsExactly("Marsh Toad");
    }

    @Test
    void aResetLocksItAgain() {
        toad();
        bestiary.mark(ANN, "mod:toad", DEFEATED);

        bestiary.reset(ANN, "mod:toad");

        assertThat(found("Toad")).isEmpty();
        assertThat(guide.unlocked(ANN)).isEmpty();
    }

    @Test
    void joiningSendsWhatIsKnownAndTakesBackWhatIsNot() {
        disk.put(ANN, new BestiaryService.State(Map.of("mod:toad", "DEFEATED")));
        toad();
        guide.unlock(ANN, "helixcore:b.mod.gone");
        guide.unlock(ANN, "helixcore:d.mod.gone");
        guide.unlock(ANN, "helixcore:other");

        book.joined(ANN);

        assertThat(guide.unlocked(ANN))
                .containsExactlyInAnyOrder("helixcore:b.mod.toad", "helixcore:d.mod.toad", "helixcore:other");
    }

    @Test
    void anEntryTakenOutLeavesTheChapterAndComesBackKnown() {
        Subscription subscription = toad();
        bestiary.mark(ANN, "mod:toad", SEEN);

        subscription.close();
        book.refresh();
        assertThat(found("Toad")).isEmpty();

        toad();
        assertThat(found("Toad")).containsExactly("Marsh Toad");
    }

    @Test
    void theMostEntriesAllFitAndUnlock() {
        for (int n = 0; n < 500; n++) {
            bestiary.register("mod", 0, entry("mod:" + "x".repeat(40) + n, "Beast " + n));
        }
        book.refresh();
        bestiary.entries().keySet().forEach(id -> bestiary.mark(ANN, id, DEFEATED));

        assertThat(guide.chapters())
                .singleElement()
                .satisfies(chapter -> assertThat(chapter.entries()).hasSize(500));
        assertThat(guide.unlocked(ANN)).hasSize(1000);
        assertThat(logged).isEmpty();
    }

    @Test
    void theCommandOpensAnEntryOrSaysWhereTheChapterIs() {
        toad();

        assertThat(book.open(ANN, "")).contains("Guide");
        assertThat(book.open(ANN, "mod:nothing")).contains("mod:nothing");
        book.open(ANN, "Mod:Toad");

        assertThat(opened).containsExactly("helixcore:b.mod.toad");
    }

    @Test
    void aBrokenSaveDoesNotStopTheJoin() {
        broken = true;

        assertThatCode(() -> book.joined(ANN)).doesNotThrowAnyException();

        assertThat(logged).singleElement().asString().contains("Guide");
    }

    @Test
    void aRefusedChapterIsTriedAgainOnceAMinuteAndLoggedOnce() {
        full = true;
        toad();
        for (int second = 0; second < 180; second++) {
            book.refresh();
        }
        assertThat(registered).isEqualTo(4);
        assertThat(logged).hasSize(1);

        full = false;
        for (int second = 0; second < 60; second++) {
            book.refresh();
        }
        bestiary.mark(ANN, "mod:toad", SEEN);

        assertThat(found("Toad")).containsExactly("Marsh Toad");
        assertThat(logged).hasSize(1);
    }

    @Test
    void anIdWithCapitalsIsOneEntryForPlayCommandsAndTheGuide() {
        bestiary.register("mod", 0, entry("My_Mod:Cow", "Cow"));
        book.refresh();
        bestiary.defeated(ANN, "Cow");

        book.open(ANN, "My_Mod:Cow");
        assertThat(opened).containsExactly("helixcore:b.my_mod.cow");
        assertThat(found("salt")).containsExactly("Cow");

        bestiary.forgotten(ANN, ANN, "Ann", "My_Mod:Cow");
        book.joined(ANN);

        assertThat(bestiary.of(ANN)).isEmpty();
        assertThat(found("Cow")).isEmpty();
        assertThat(bestiary.granted(ANN, ANN, "Ann", "MY_MOD:COW", "seen")).contains("1");
        assertThat(bestiary.of(ANN)).containsOnlyKeys("my_mod:cow");
    }

    // The real Guide, but for a shared limit that other mods have filled.
    private GuideApi limited() {
        return (GuideApi) Proxy.newProxyInstance(
                GuideApi.class.getClassLoader(), new Class<?>[] {GuideApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("register")) {
                        registered++;
                        if (full) {
                            return Result.failure(Error.validation("Guide.TooManyEntriesInAll", Text.of("full")));
                        }
                    }
                    return method.invoke(guide, args);
                });
    }

    private StateStore<BestiaryService.State> store() {
        return new StateStore<>() {
            @Override
            public BestiaryService.State load(PlayerId player) {
                if (broken) {
                    throw new IllegalStateException("unreadable");
                }
                return disk.getOrDefault(player, BestiaryService.State.EMPTY);
            }

            @Override
            public void save(PlayerId player, BestiaryService.State state) {
                disk.put(player, state);
            }
        };
    }

    // Answers nothing: no language, no stored setting, no listener.
    @SuppressWarnings("unchecked")
    private static <T> T nothing(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> result = method.getReturnType();
            return result == Optional.class ? Optional.empty() : result == Map.class ? Map.of() : null;
        });
    }

    private GuideService guide() {
        TestSaves saves = new TestSaves();
        Log log = nothing(Log.class);
        Players players = nothing(Players.class);
        EventPublisher publisher = new EventPublisher() {
            @Override
            public <E extends DomainEvent> E publish(E event) {
                return event;
            }
        };
        GuideContent content = new GuideContent(log);
        GuideLocks locks = new GuideLocks(saves.service(), saves.data(), players, log);
        GuideSettings settings = new GuideSettings(new SettingsRegistry(
                nothing(SettingStore.class),
                saves.data(),
                publisher,
                nothing(ControlCoreEvents.class),
                log,
                new ModNames(),
                nothing(net.ofatech.controlcore.domain.ports.game.PlayerWorlds.class),
                players,
                nothing(net.ofatech.controlcore.domain.ports.config.SettingLayers.class)));
        GuideSearch search = new GuideSearch(
                content, locks, settings, new Texts((language, key) -> Optional.empty(), players), players, log);
        GuideService service = new GuideService(content, locks, settings, search, saves.service(), publisher, null);
        service.opener((player, entry) -> {
            opened.add(entry.orElse(""));
            return Result.success();
        });
        return service;
    }
}
