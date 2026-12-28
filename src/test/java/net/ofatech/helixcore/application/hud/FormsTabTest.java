package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.power.FormService;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.Test;

/** The page of forms a player has learned. */
class FormsTabTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());

    private Instant now = Instant.parse("2026-11-29T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };
    private final java.util.Map<PlayerId, PlayerAbilities> granted = new java.util.HashMap<>();
    private final List<String> off = new java.util.ArrayList<>();
    private final AbilityService abilities = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return granted.getOrDefault(player, PlayerAbilities.EMPTY);
                }

                @Override
                public void save(PlayerId player, PlayerAbilities state) {
                    granted.put(player, state);
                }
            },
            new Energy() {
                @Override
                public double available(PlayerId player, String energyId) {
                    return 100;
                }

                @Override
                public boolean spend(PlayerId player, String energyId, double amount) {
                    return true;
                }
            },
            clock);
    private final FormService forms =
            new FormService(TestTables.fresh(), quiet(PowersApi.class), (player, signal) -> {}, clock);
    private final HubSession.Tab tab = HubTabs.forms(forms, abilities, clock);

    FormsTabTest() {
        forms.learnFrom(abilities);
        abilities.turnedOff(() -> off, names -> Result.success());
    }

    private static <T> T quiet(Class<T> type) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> null));
    }

    private void learn(Form form, Duration cooldown) {
        forms.register("demo", 0, form);
        String id = form.id() + "-call";
        abilities.register(new ScriptedAbility(
                quiet(ActionsApi.class),
                new ScriptedAbility.Spec(id, Activation.PRESS)
                        .cooldown(cooldown)
                        .onUse(List.of(new Action.EnterForm(form.id())))));
        abilities.grant(ANA, id);
    }

    private List<HubSession.Card> cards() {
        return tab.page(ANA).cards();
    }

    @Test
    void aCardSaysWhatTheFormGivesHowLongItHoldsAndWhatItCosts() {
        learn(
                Form.of(
                                "demo:wolf",
                                "Wolf",
                                List.of(
                                        new Contribution.TraitBonus("demo:speed", 2),
                                        new Contribution.Look("model", "demo:wolf")))
                        .lasting(Duration.ofSeconds(30))
                        .costing(new Cost("demo:mana", 3)),
                Duration.ZERO);
        learn(Form.of("demo:stone", "Stone", List.of()), Duration.ZERO);

        assertThat(cards()).extracting(HubSession.Card::title).containsExactly("Stone", "Wolf");
        assertThat(cards().get(0).body()).isEqualTo("Lasts until you leave it. Ready");
        assertThat(cards().get(1).body())
                .isEqualTo("Gives: Speed +2, Model: Wolf. Lasts 30 s. Costs 3 Mana every second. Ready");
        assertThat(cards()).allMatch(card -> card.button().isEmpty());
    }

    @Test
    void theFormWornNowIsMarked() {
        learn(Form.of("demo:wolf", "Wolf", List.of()), Duration.ZERO);
        learn(Form.of("demo:bear", "Bear", List.of()), Duration.ZERO);

        forms.enter(ANA, "demo:wolf");

        assertThat(cards())
                .extracting(HubSession.Card::mark)
                .containsExactly(HubSession.Mark.PLAIN, HubSession.Mark.LIVE);
        assertThat(cards().get(1).note()).isEqualTo("Your form now");
    }

    @Test
    void theLongerOfTheAbilityAndFormCooldownsIsShown() {
        learn(Form.of("demo:wolf", "Wolf", List.of()).withCooldown(Duration.ofSeconds(20)), Duration.ofSeconds(8));
        abilities.use(ANA, "demo:wolf-call");
        assertThat(cards().get(0).body()).endsWith("Ready in 8 s.");

        forms.enter(ANA, "demo:wolf");
        forms.leave(ANA);
        assertThat(cards().get(0).body()).endsWith("Ready in 20 s.");

        now = now.plusMillis(19_500);
        assertThat(cards().get(0).body()).endsWith("Ready in 1 s.");
        now = now.plusSeconds(1);
        assertThat(cards().get(0).body()).endsWith("Ready");
    }

    @Test
    void aFormWhoseAbilityIsSwitchedOffShowsWhy() {
        learn(Form.of("demo:wolf", "Wolf", List.of()), Duration.ZERO);
        off.add(abilities.find("demo:wolf-call").orElseThrow().category());

        assertThat(cards().get(0).body())
                .endsWith(abilities.locked(ANA, "demo:wolf-call").orElseThrow())
                .doesNotEndWith("Ready");
    }

    private HubPage hubPage() {
        return HubPages.searching(player -> tab);
    }

    private List<net.ofatech.controlcore.domain.model.hub.HubElement> drawn() {
        return hubPage().content().apply(ANA);
    }

    private void search(HubPage page, String text) {
        page.onClick()
                .apply(new net.ofatech.controlcore.domain.model.hub.HubClick(
                        ANA, "helixcore:forms", "search", java.util.Optional.of(text)));
    }

    private void learnMany(int count) {
        for (int i = 1; i <= count; i++) {
            learn(Form.of("demo:form" + i, "Form " + i, List.of()), Duration.ZERO);
        }
    }

    @Test
    void theSearchBoxShowsOnlyAboveTwelveForms() {
        learnMany(12);
        assertThat(drawn()).noneMatch(e -> e instanceof net.ofatech.controlcore.domain.model.hub.HubElement.Field);

        learn(Form.of("demo:wolf", "Wolf", List.of()), Duration.ZERO);

        assertThat(drawn())
                .filteredOn(e -> e instanceof net.ofatech.controlcore.domain.model.hub.HubElement.Field)
                .hasSize(1);
        assertThat(drawn().getLast()).isInstanceOf(net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid.class);
    }

    private List<String> shown(HubPage page) {
        return page.content().apply(ANA).stream()
                .filter(e -> e instanceof net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid)
                .flatMap(e -> ((net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid) e).cards().stream())
                .map(card -> card.title().fallbackText())
                .toList();
    }

    @Test
    void aSearchKeepsTheFormsWhoseNameHoldsTheTextAndTheBoxStays() {
        HubPage page = hubPage();
        learnMany(12);
        learn(Form.of("demo:wolf", "Wolf", List.of()), Duration.ZERO);

        search(page, "  wOL ");

        assertThat(shown(page)).containsExactly("Wolf");
        assertThat(page.content().apply(ANA))
                .anyMatch(e -> e instanceof net.ofatech.controlcore.domain.model.hub.HubElement.Field);

        search(page, "zzz");
        assertThat(shown(page)).isEmpty();
        assertThat(page.content().apply(ANA))
                .extracting(net.ofatech.controlcore.domain.model.hub.HubElement::id)
                .contains("search", "no-match")
                .doesNotContain("empty");

        search(page, "");
        assertThat(shown(page)).hasSize(13);
    }

    @Test
    void aPlayerWithNoLearnedFormIsToldSo() {
        forms.register("demo", 0, Form.of("demo:wolf", "Wolf", List.of()));

        assertThat(cards()).isEmpty();
        assertThat(tab.page(ANA).subtitle()).isEqualTo("You have learned no forms.");
    }
}
