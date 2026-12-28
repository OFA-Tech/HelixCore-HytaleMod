package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.group.BondService;
import net.ofatech.helixcore.application.hud.HubSession.Card;
import net.ofatech.helixcore.application.hud.HubSession.Page;
import net.ofatech.helixcore.application.hud.HubSession.Suit;
import net.ofatech.helixcore.application.hud.HubSession.Tab;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.BondStore;
import org.junit.jupiter.api.Test;

/** A player's hub tab turned into one ControlCore hub page. */
class HubPagesTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    private static Tab tab(String id, String name) {
        return new Tab() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String name() {
                return name;
            }

            @Override
            public String name(PlayerId player) {
                return name;
            }

            @Override
            public Page page(PlayerId player) {
                return new Page(
                        Refusals.said(player, Text.of(name)),
                        "",
                        "",
                        "",
                        List.of(),
                        List.of(Card.show(Suit.RED, player.value().toString(), "", "", HubSession.Mark.PLAIN, "")));
            }

            @Override
            public String act(PlayerId player, String action) {
                return "";
            }
        };
    }

    @Test
    void theHubsFormsPageSearchesAboveTwelveForms() {
        List<HubSession.Card> cards = java.util.stream.IntStream.range(0, 13)
                .mapToObj(i ->
                        HubSession.Card.show(HubSession.Suit.VIOLET, "Form " + i, "", "", HubSession.Mark.PLAIN, ""))
                .toList();
        Tab forms = new Tab() {
            @Override
            public String id() {
                return "forms";
            }

            @Override
            public String name() {
                return "Forms";
            }

            @Override
            public HubSession.Page page(PlayerId player) {
                return new HubSession.Page("Forms", "", "", "", List.of(), cards);
            }

            @Override
            public String act(PlayerId player, String action) {
                return "";
            }
        };
        List<HubPage> pages = HubPages.all(
                player -> tab("info", "Info card"),
                tab("character", "Character"),
                tab("skills", "Skills"),
                tab("abilities", "Abilities"),
                tab("traits", "Traits"),
                tab("races", "Races"),
                tab("quests", "Quests"),
                tab("shop", "Shop"),
                tab("constructs", "Constructs"),
                tab("weapons", "Weapons"),
                tab("training", "Training"),
                tab("travel", "Travel"),
                tab("bonds", "Bonds"),
                player -> tab("spell", "Spell"),
                forms,
                tab("rivals", "Rivals"),
                player -> true,
                tab("rival-admin", "All rivals"),
                player -> true,
                (what, who) -> {},
                player -> true);

        HubPage page = pages.stream()
                .filter(p -> p.id().equals("helixcore:forms"))
                .findFirst()
                .orElseThrow();

        assertThat(page.content().apply(PlayerId.of(java.util.UUID.randomUUID())))
                .anyMatch(e -> e instanceof net.ofatech.controlcore.domain.model.hub.HubElement.Field);
    }

    @Test
    void thePagesAreMadeWithTheirIdsAndTranslatedNames() {
        List<HubPage> pages = HubPages.all(
                player -> tab("info", "Info card"),
                tab("character", "Character"),
                tab("skills", "Skills"),
                tab("abilities", "Abilities"),
                tab("traits", "Traits"),
                tab("races", "Races"),
                tab("quests", "Quests"),
                tab("shop", "Shop"),
                tab("constructs", "Constructs"),
                tab("weapons", "Weapons"),
                tab("training", "Training"),
                tab("travel", "Travel"),
                tab("bonds", "Bonds"),
                player -> tab("spell", "Spell"),
                tab("forms", "Forms"),
                tab("rivals", "Rivals"),
                player -> true,
                tab("rival-admin", "All rivals"),
                player -> true,
                (what, who) -> {},
                player -> true);

        assertThat(pages)
                .extracting(HubPage::id)
                .containsExactly(
                        "helixcore:character",
                        "helixcore:skills",
                        "helixcore:abilities",
                        "helixcore:traits",
                        "helixcore:races",
                        "helixcore:quests",
                        "helixcore:shop",
                        "helixcore:constructs",
                        "helixcore:weapons",
                        "helixcore:training",
                        "helixcore:travel",
                        "helixcore:bonds",
                        "helixcore:spell",
                        "helixcore:forms",
                        "helixcore:info",
                        "helixcore:rivals",
                        "helixcore:rival-admin");
        assertThat(pages)
                .extracting(page -> page.name().key().orElse(""))
                .containsExactly(
                        "helixcore.hub.tab_character",
                        "helixcore.hub.tab_skills",
                        "helixcore.hub.tab_abilities",
                        "helixcore.hub.tab_traits",
                        "helixcore.hub.tab_races",
                        "helixcore.hub.tab_quests",
                        "helixcore.hub.tab_shop",
                        "helixcore.hub.tab_constructs",
                        "helixcore.hub.tab_weapons",
                        "helixcore.hub.tab_training",
                        "helixcore.hub.tab_travel",
                        "helixcore.hub.tab_bonds",
                        "helixcore.hub.tab_spell",
                        "helixcore.hub.tab_forms",
                        "helixcore.hub.tab_info",
                        "helixcore.hub.tab_rivals",
                        "helixcore.hub.tab_all_rivals");
        assertThat(pages).allMatch(page -> page.visibleTo().test(ANA));
    }

    @Test
    void eachModHubPageShowsItsOwnTab() {
        List<String> names = List.of(
                "character",
                "skills",
                "abilities",
                "traits",
                "races",
                "quests",
                "shop",
                "constructs",
                "weapons",
                "training",
                "travel",
                "bonds",
                "spell",
                "forms",
                "info",
                "rivals",
                "rival-admin");
        java.util.function.Function<String, Tab> own = name -> tab(name, name);
        List<HubPage> pages = HubPages.all(
                player -> own.apply("info"),
                own.apply("character"),
                own.apply("skills"),
                own.apply("abilities"),
                own.apply("traits"),
                own.apply("races"),
                own.apply("quests"),
                own.apply("shop"),
                own.apply("constructs"),
                own.apply("weapons"),
                own.apply("training"),
                own.apply("travel"),
                own.apply("bonds"),
                player -> own.apply("spell"),
                own.apply("forms"),
                own.apply("rivals"),
                player -> true,
                own.apply("rival-admin"),
                player -> true,
                (what, who) -> {},
                player -> true);

        for (String name : names) {
            HubPage page = pages.stream()
                    .filter(one -> one.id().equals("helixcore:" + name))
                    .findFirst()
                    .orElseThrow();
            assertThat(page.content().apply(ANA))
                    .filteredOn(e -> e instanceof HubElement.Heading)
                    .first()
                    .satisfies(e -> assertThat(((HubElement.Heading) e).text().fallbackText())
                            .isEqualTo(name));
        }
    }

    @Test
    void theRealTabsDrawForAPlayerWithNoDataInTheirOwnLanguage() {
        PowersApi powers = stub(PowersApi.class, Map.of("traits", Map.of(), "looks", Map.of()));
        BondStore store = stub(BondStore.class, Map.of("load", List.of()));
        BondService bonds = new BondService(
                TestTables.fresh(),
                store,
                powers,
                (player, other) -> false,
                (player, signal) -> {},
                (player, title, body) -> {},
                Clock.systemUTC());
        ProgressService progress = net.ofatech.helixcore.application.tracking.GoalsTest.progress();
        AbilityService abilities = new AbilityService(
                TestTables.fresh(),
                stub(AbilityStore.class, Map.of("load", PlayerAbilities.EMPTY)),
                null,
                Clock.systemUTC());
        List<HubPage> pages = HubPages.all(
                player -> HubTabs.info(() -> List.of("Bo"), who -> Optional.empty(), (who, name) -> ""),
                tab("character", "Character"),
                tab("skills", "Skills"),
                HubTabs.abilities(abilities),
                HubTabs.traits(powers),
                tab("races", "Races"),
                HubTabs.quests(progress),
                tab("shop", "Shop"),
                tab("constructs", "Constructs"),
                tab("weapons", "Weapons"),
                tab("training", "Training"),
                tab("travel", "Travel"),
                HubTabs.bonds(bonds, id -> "Bo"),
                player -> tab("spell", "Spell"),
                HubTabs.forms(
                        new net.ofatech.helixcore.application.power.FormService(
                                TestTables.fresh(), powers, (player, signal) -> {}, Clock.systemUTC()),
                        null,
                        Clock.systemUTC()),
                tab("rivals", "Rivals"),
                player -> true,
                tab("rival-admin", "All rivals"),
                player -> true,
                (what, who) -> {},
                player -> true);
        Refusals.words((player, text) -> (player.equals(BO) ? "pt " : "") + text.fallbackText());
        try {
            for (HubPage page : pages) {
                List<HubElement> ana = page.content().apply(ANA);
                List<HubElement> bo = page.content().apply(BO);
                assertThat(ana).as(page.id()).hasSizeGreaterThan(1);
                // Info, Quests and Bonds have buttons.
                assertThat(ana)
                        .as(page.id())
                        .filteredOn(e -> e instanceof HubElement.CardGrid
                                && !List.of("helixcore:info", "helixcore:quests", "helixcore:bonds")
                                        .contains(page.id()))
                        .allSatisfy(e -> assertThat(((HubElement.CardGrid) e).cards())
                                .allMatch(c -> c.button().isEmpty()));
                assertThat(((HubElement.Heading) bo.get(0)).text().fallbackText())
                        .as(page.id())
                        .isEqualTo(
                                "pt " + ((HubElement.Heading) ana.get(0)).text().fallbackText());
            }
        } finally {
            Refusals.words((player, text) -> text.fallbackText());
        }
    }

    private static <T> T stub(Class<T> type, Map<String, Object> answers) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> answers.get(method.getName())));
    }

    @Test
    void lookOnTheInfoPageShowsThatPlayerToTheOneWhoClickedOnly() {
        PlayerTabs tabs = new PlayerTabs(
                () -> HubTabs.info(() -> List.of("Bob"), who -> Optional.empty(), (who, name) -> name + ": level 3."));
        HubPage page = HubPages.pressing("helixcore:info", Text.of("Info"), tabs::of, (what, who) -> {});
        var button = ((HubElement.CardGrid) page.content().apply(ANA).stream()
                        .filter(e -> e instanceof HubElement.CardGrid)
                        .findFirst()
                        .orElseThrow())
                .cards()
                .getFirst()
                .button();
        assertThat(button).isPresent();
        String look = button.get().id();

        page.onClick().apply(HubClick.of(ANA, "helixcore:info", "do|end|x"));
        assertThat(((HubElement.CardGrid) page.content().apply(ANA).stream()
                                .filter(e -> e instanceof HubElement.CardGrid)
                                .findFirst()
                                .orElseThrow())
                        .cards())
                .hasSize(1);
        page.onClick().apply(HubClick.of(ANA, "helixcore:info", look));

        var shown = ((HubElement.CardGrid) page.content().apply(ANA).stream()
                        .filter(e -> e instanceof HubElement.CardGrid)
                        .findFirst()
                        .orElseThrow())
                .cards();
        assertThat(shown).hasSize(2);
        assertThat(shown.getFirst().body()).isEqualTo(Text.of("Bob: level 3."));
        assertThat(((HubElement.CardGrid) page.content().apply(BO).getLast()).cards())
                .hasSize(1);
    }

    @Test
    void openButtonsOpenOurPageForThePlayerWhoPressedAndAStaleOneDoesNothing() {
        List<String> opened = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicBoolean gone = new java.util.concurrent.atomic.AtomicBoolean();
        Tab tab = HubTabs.info(() -> List.of(), who -> Optional.empty(), (who, name) -> "");
        Tab opens = new Tab() {
            @Override
            public String id() {
                return tab.id();
            }

            @Override
            public String name() {
                return tab.name();
            }

            @Override
            public String name(PlayerId player) {
                return tab.name();
            }

            @Override
            public Page page(PlayerId player) {
                List<Card> cards = new java.util.ArrayList<>();
                cards.add(Card.press(Suit.RED, "Elf", "", "", HubSession.Mark.LIVE, "Open", HubSession.OPEN_RACES));
                if (!gone.get()) {
                    cards.add(Card.press(Suit.RED, "Orc", "", "", HubSession.Mark.LIVE, "Open", HubSession.OPEN_RACES));
                }
                return new Page("Races", "", "", "", List.of(), cards);
            }

            @Override
            public String act(PlayerId player, String action) {
                throw new AssertionError("an open button is not an act: " + action);
            }
        };
        HubPage page = HubPages.pressing(
                "helixcore:races",
                Text.of("Races"),
                player -> opens,
                (what, who) -> opened.add(what + " " + who.value()));
        var cards = ((HubElement.CardGrid) page.content().apply(ANA).stream()
                        .filter(e -> e instanceof HubElement.CardGrid)
                        .findFirst()
                        .orElseThrow())
                .cards();
        assertThat(cards).allMatch(card -> card.button().isPresent());
        String second = cards.get(1).button().orElseThrow().id();

        page.onClick().apply(HubClick.of(ANA, "helixcore:races", second));
        assertThat(opened).containsExactly("races " + ANA.value());

        gone.set(true);
        var reply = page.onClick().apply(HubClick.of(ANA, "helixcore:races", second));
        assertThat(opened).hasSize(1);
        assertThat(reply.notice().key()).contains("helixcore.hub.gone");
    }

    @Test
    void aSavingPageRunsWhatTheCardShowedAndSaysTheAnswer() {
        List<String> ran = new java.util.ArrayList<>();
        Tab tab = new Tab() {
            @Override
            public String id() {
                return "x";
            }

            @Override
            public String name() {
                return "X";
            }

            @Override
            public Page page(PlayerId player) {
                return new Page(
                        "X",
                        "",
                        "",
                        "",
                        List.of(),
                        List.of(
                                Card.press(Suit.RED, "Start", "", "", HubSession.Mark.LIVE, "Start", "start|a"),
                                new Card(
                                        Suit.RED, "End", "", "", HubSession.Mark.LIVE, "", "End", "end|b", true, "3")));
            }

            @Override
            public String act(PlayerId player, String action) {
                throw new AssertionError("a press goes through confirmed: " + action);
            }

            @Override
            public String confirmed(PlayerId player, String action, String stakes) {
                ran.add(action + " " + stakes);
                return "Done " + action;
            }
        };
        List<HubPage> pages = HubPages.all(
                player -> tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                player -> tab,
                tab,
                tab,
                player -> true,
                tab,
                player -> true,
                (what, who) -> {},
                player -> true);

        for (String id : List.of(
                "helixcore:rival-admin",
                "helixcore:rivals",
                "helixcore:constructs",
                "helixcore:weapons",
                "helixcore:spell",
                "helixcore:travel",
                "helixcore:shop",
                "helixcore:character",
                "helixcore:quests",
                "helixcore:bonds")) {
            ran.clear();
            HubPage page = pages.stream()
                    .filter(one -> one.id().equals(id))
                    .findFirst()
                    .orElseThrow();
            var cards = ((HubElement.CardGrid) page.content().apply(ANA).stream()
                            .filter(e -> e instanceof HubElement.CardGrid)
                            .findFirst()
                            .orElseThrow())
                    .cards();
            assertThat(cards).as(id).allMatch(card -> card.button().isPresent());
            assertThat(cards.get(1).button().orElseThrow().danger()).isTrue();

            var started = page.onClick()
                    .apply(HubClick.of(
                            ANA, id, cards.get(0).button().orElseThrow().id()));
            page.onClick()
                    .apply(HubClick.of(
                            ANA, id, cards.get(1).button().orElseThrow().id()));

            assertThat(started.notice()).isEqualTo(Text.of("Done start|a"));
            assertThat(ran).as(id).containsExactly("start|a ", "end|b 3");
        }
    }

    @Test
    void eachPlayerHasTheirOwnSpellPicksAndLeavingDropsThem() throws java.io.IOException {
        String main = java.nio.file.Files.readString(
                        java.nio.file.Path.of("src/main/java/net/ofatech/helixcore/Main.java"))
                .replaceAll("\\s+", "");
        assertThat(main)
                .contains("newPlayerTabs(()->HubTabs.spell(spells))")
                .contains("spellTabs::of,")
                .contains("spellTabs.forget(");
    }

    @Test
    void theRivalsPageIsThereOnlyWhileRivalsAreOn() {
        Tab tab = tab("x", "X");
        for (boolean on : new boolean[] {true, false}) {
            List<HubPage> pages = HubPages.all(
                    player -> tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    tab,
                    player -> tab,
                    tab,
                    tab,
                    player -> on,
                    tab,
                    player -> true,
                    (what, who) -> {},
                    player -> true);

            assertThat(pages)
                    .filteredOn(page -> page.id().equals("helixcore:rivals"))
                    .singleElement()
                    .satisfies(page -> assertThat(page.visibleTo().test(ANA)).isEqualTo(on));
        }
    }

    @Test
    void theCharacterPageOpensTheWheelAndTheAccessories() {
        Tab tab = tab("x", "X");
        List<String> opened = new java.util.ArrayList<>();
        HubPage character = HubPages.all(
                        player -> tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        tab,
                        player -> tab,
                        tab,
                        tab,
                        player -> true,
                        tab,
                        player -> true,
                        (what, who) -> opened.add(what),
                        player -> true)
                .stream()
                .filter(page -> page.id().equals("helixcore:character"))
                .findFirst()
                .orElseThrow();

        var buttons = character.content().apply(ANA).stream()
                .filter(e -> e instanceof HubElement.Buttons)
                .flatMap(e -> ((HubElement.Buttons) e).buttons().stream())
                .toList();
        buttons.forEach(button -> character.onClick().apply(HubClick.of(ANA, "helixcore:character", button.id())));

        assertThat(opened).containsExactly("wheel", "accessories");
    }

    @Test
    void theRivalAdminPageIsOnlyForWhoMayEndRivals() {
        Tab tab = tab("x", "X");
        List<HubPage> pages = HubPages.all(
                player -> tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                player -> tab,
                tab,
                tab,
                player -> true,
                tab,
                ANA::equals,
                (what, who) -> {},
                player -> true);

        HubPage admin = pages.stream()
                .filter(page -> page.id().equals("helixcore:rival-admin"))
                .findFirst()
                .orElseThrow();

        assertThat(admin.visibleTo().test(ANA)).isTrue();
        assertThat(admin.visibleTo().test(new PlayerId(java.util.UUID.randomUUID())))
                .isFalse();
    }

    @Test
    void aPressThatSavesIsRefusedWhileProgressIsNotKept() {
        List<String> ran = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicReference<String> action =
                new java.util.concurrent.atomic.AtomicReference<>();
        Tab tab = new Tab() {
            @Override
            public String id() {
                return "x";
            }

            @Override
            public String name() {
                return "X";
            }

            @Override
            public Page page(PlayerId player) {
                return new Page(
                        "X",
                        "",
                        "",
                        "",
                        List.of(),
                        List.of(Card.press(Suit.RED, "A", "", "", HubSession.Mark.LIVE, "Go", action.get())));
            }

            @Override
            public String act(PlayerId player, String pressed) {
                ran.add(pressed);
                return "Done";
            }
        };
        List<HubPage> pages = HubPages.all(
                player -> tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                player -> tab,
                tab,
                tab,
                player -> true,
                tab,
                player -> true,
                (what, who) -> ran.add(what),
                player -> false);
        java.util.function.BiFunction<String, String, Text> press = (id, pressed) -> {
            action.set(pressed);
            HubPage page = pages.stream()
                    .filter(one -> one.id().equals(id))
                    .findFirst()
                    .orElseThrow();
            var button = page.content().apply(ANA).stream()
                    .filter(e -> e instanceof HubElement.CardGrid)
                    .flatMap(e -> ((HubElement.CardGrid) e).cards().stream())
                    .findFirst()
                    .orElseThrow()
                    .button()
                    .orElseThrow();
            return page.onClick().apply(HubClick.of(ANA, id, button.id())).notice();
        };

        for (String id : List.of("character", "quests", "bonds", "spell", "weapons", "constructs", "rivals")) {
            assertThat(press.apply("helixcore:" + id, id.equals("spell") ? "compose" : "spend|a"))
                    .as(id)
                    .isEqualTo(Text.key(
                            "helixcore.refusal.press_not_kept",
                            "Your progress is not being kept, so nothing was changed. Tell an admin."));
        }
        // Opening the wheel or the accessories saves nothing.
        HubPage character = pages.stream()
                .filter(one -> one.id().equals("helixcore:character"))
                .findFirst()
                .orElseThrow();
        for (String own : List.of("wheel", "accessories")) {
            character.onClick().apply(HubClick.of(ANA, "helixcore:character", own));
        }
        assertThat(ran).containsExactly("wheel", "accessories");
        ran.clear();

        assertThat(ran).isEmpty();

        // What saves nothing still answers; Shop and Travel refuse for themselves, and rival admin saves no player.
        List<String> free = List.of("element|a", "shape|a", "stronger", "weaker");
        free.forEach(pressed -> press.apply("helixcore:spell", pressed));
        press.apply("helixcore:info", "look|a");
        press.apply("helixcore:travel", "travel|a");
        press.apply("helixcore:shop", "buy|a");
        press.apply("helixcore:rival-admin", "send|a");
        assertThat(ran)
                .containsExactly("element|a", "shape|a", "stronger", "weaker", "look|a", "travel|a", "buy|a", "send|a");
    }

    @Test
    void theOldHubSaysSoOnlyToAPlayerWhoseProgressIsNotKept() {
        List<Tab> tabs = List.of(tab("a", "A"));

        assertThat(new HubSession(ANA, tabs).keeping(player -> false).view().notice())
                .isEqualTo("Your progress is not being kept. Tell an admin.");
        assertThat(new HubSession(ANA, tabs).keeping(player -> true).view().notice())
                .isEmpty();
    }

    @Test
    void everyModHubPageStartsWithTheWarningWhileProgressIsNotKept() {
        Tab tab = tab("x", "X");
        List<HubPage> pages = HubPages.all(
                player -> tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                tab,
                player -> tab,
                tab,
                tab,
                player -> true,
                tab,
                player -> true,
                (what, who) -> {},
                player -> !player.equals(BO));

        assertThat(pages).allSatisfy(page -> {
            assertThat(page.content().apply(BO).get(0))
                    .as(page.id())
                    .isInstanceOfSatisfying(
                            HubElement.Paragraph.class,
                            line -> assertThat(line.id()).isEqualTo("not-kept"));
            assertThat(page.content().apply(ANA).get(0)).isInstanceOf(HubElement.Heading.class);
        });
    }

    @Test
    void eachPlayerGetsTheirOwnContent() {
        HubPage page = HubPages.of("helixcore:info", Text.of("Info"), player -> tab("info", "Info card"));

        List<HubElement> ana = page.content().apply(ANA);
        List<HubElement> bo = page.content().apply(BO);
        assertThat(ana).extracting(HubElement::id).containsExactly("heading", "cards");
        assertThat(bo).extracting(HubElement::id).containsExactly("heading", "cards");
        var anaCard = (HubElement.CardGrid) ana.get(1);
        var boCard = (HubElement.CardGrid) bo.get(1);
        assertThat(anaCard.cards().get(0).title()).isEqualTo(Text.of(ANA.value().toString()));
        assertThat(boCard.cards().get(0).title()).isEqualTo(Text.of(BO.value().toString()));
    }

    @Test
    void oneInfoTabPerPlayerKeptBetweenCallsNeverSharedDroppedOnLeave() {
        PlayerTabs tabs = new PlayerTabs(
                () -> HubTabs.info(() -> List.of("Ann"), who -> Optional.empty(), (who, name) -> name + ": level 3."));

        Tab ana = tabs.of(ANA);
        assertThat(tabs.of(ANA)).isSameAs(ana);
        assertThat(tabs.of(BO)).isNotSameAs(ana);

        ana.act(ANA, "look|Bob");
        Page first = ana.page(ANA);
        assertThat(first.cards().get(0).title()).isEqualTo("Bob");
        assertThat(first.cards().get(0).body()).isEqualTo("Bob: level 3.");
        // A pick survives a second read of the same page.
        assertThat(ana.page(ANA).cards().get(0).title()).isEqualTo("Bob");
        // Ana's pick is not Bo's page.
        assertThat(tabs.of(BO).page(BO).cards()).extracting(Card::title).noneMatch(title -> title.equals("Bob"));

        // Leaving drops it: a rejoining player starts fresh.
        tabs.forget(ANA);
        Tab fresh = tabs.of(ANA);
        assertThat(fresh).isNotSameAs(ana);
        assertThat(fresh.page(ANA).cards()).extracting(Card::title).noneMatch(title -> title.equals("Bob"));
    }
}
