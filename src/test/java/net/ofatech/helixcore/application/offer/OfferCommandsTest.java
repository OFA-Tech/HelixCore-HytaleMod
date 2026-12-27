package net.ofatech.helixcore.application.offer;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilitiesBuiltIns;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.offer.Offer;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.infrastructure.persistence.JsonStateStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.Test;

class OfferCommandsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());
    private static final PlayerId ADMIN = PlayerId.of(UUID.randomUUID());

    private final List<String> told = new ArrayList<>();
    private final Map<PlayerId, PlayerAbilities> granted = new HashMap<>();
    private final AbilityService abilities = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return granted.getOrDefault(player, PlayerAbilities.EMPTY);
                }

                @Override
                public void save(PlayerId player, PlayerAbilities now) {
                    granted.put(player, now);
                }
            },
            new Energy() {
                @Override
                public double available(PlayerId player, String energyId) {
                    return 0;
                }

                @Override
                public boolean spend(PlayerId player, String energyId, double amount) {
                    return false;
                }
            },
            Clock.systemUTC());
    private final OfferService offers = new OfferService(
            TestTables.fresh(),
            new JsonStateStore<>(new TestSaves().players(), "offers", Offer.State.class, Offer.State.EMPTY),
            abilities,
            (player, actions) -> {},
            (player, signal) -> {},
            player -> false,
            () -> 120,
            new Random(1));
    private final OfferCommands commands =
            new OfferCommands(offers, name -> name.equals("Ana") ? Optional.of(ANA) : Optional.empty());

    OfferCommandsTest() {
        offers.teller((player, line) -> told.add(line));
        OfferBuiltIns.register(offers, AbilitiesBuiltIns.register(abilities, noActions(), null));
    }

    private static net.ofatech.helixcore.api.ActionsApi noActions() {
        return (net.ofatech.helixcore.api.ActionsApi) java.lang.reflect.Proxy.newProxyInstance(
                OfferCommandsTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.api.ActionsApi.class},
                (proxy, method, args) -> null);
    }

    private Offer.State open() {
        return offers.current(ANA).orElseThrow();
    }

    private List<String> owned() {
        return abilities.registered().stream()
                .filter(ability -> abilities.owns(ANA, ability.id()))
                .map(ability -> ability.id())
                .toList();
    }

    @Test
    void theShippedOfferShowsThreeBuiltInPowersAndTellsThePlayer() {
        offers.joined(ANA);

        assertThat(commands.give(ADMIN, "Ana", "helixcore:random-power")).startsWith("Done:");

        assertThat(open().options()).hasSize(3).allMatch(id -> id.startsWith("helixcore:"));
        assertThat(told).hasSize(1);
        assertThat(told.get(0))
                .startsWith("Choose one: 1. ")
                .contains("2. ", "3. ", "2 min", "Actions tab, Offer, Offer");
        assertThat(commands.run(ANA, "", "")).isEqualTo(told.get(0));
    }

    @Test
    void anOfferGivenToSomeoneAwayIsToldWhenTheyJoin() {
        commands.give(ADMIN, ANA.value().toString(), "helixcore:random-power");
        assertThat(told).isEmpty();

        offers.joined(ANA);

        assertThat(told).hasSize(1);
        offers.left(ANA);
    }

    @Test
    void pickTakesTheNumberFromTheOfferOpenNow() {
        offers.joined(ANA);
        commands.give(ADMIN, "Ana", "helixcore:random-power");
        String second = open().options().get(1);

        assertThat(commands.run(ANA, "2", "")).startsWith("You chose ");

        assertThat(owned()).containsExactly(second);
        assertThat(commands.run(ANA, "1", "")).isEqualTo("No choice is open.");
        assertThat(commands.run(ANA, "", "")).isEqualTo("No choice is open.");
    }

    @Test
    void onlyYesRefuses() {
        offers.joined(ANA);
        commands.give(ADMIN, "Ana", "helixcore:random-power");

        assertThat(commands.run(ANA, "", "no")).contains("set only refuse to yes");
        assertThat(commands.run(ANA, "1", "yes")).contains("set only refuse to yes");
        assertThat(commands.run(ANA, "two", "")).isEqualTo("That option can no longer be chosen.");
        assertThat(offers.current(ANA)).isPresent();
        assertThat(owned()).isEmpty();

        assertThat(commands.run(ANA, "", "YES")).isEqualTo("You refused the choice.");
        assertThat(offers.current(ANA)).isEmpty();
        assertThat(owned()).isEmpty();
    }

    @Test
    void anOfferWhoseModIsGoneSaysSoAndCanBeRefused() {
        offers.joined(ANA);
        var registered = offers.register(
                "demo",
                1,
                new Offer(
                        "demo:one",
                        Text.key("demo.one", "One"),
                        1,
                        0,
                        List.of(new Offer.Option("demo:a", Text.key("demo.a", "A"), "helixcore:leap", List.of()))));
        commands.give(ADMIN, "Ana", "demo:one");
        registered.close();

        for (String pick : List.of("", "1")) {
            assertThat(commands.run(ANA, pick, ""))
                    .startsWith("This choice can no longer be made.")
                    .contains("refuse");
        }
        assertThat(commands.give(ADMIN, "Ana", "helixcore:random-power")).isNotEqualTo("Done: Ana.");
        assertThat(commands.run(ANA, "", "yes")).isEqualTo("You refused the choice.");
    }

    @Test
    void givingSaysWhyWhenItCannot() {
        assertThat(commands.give(ADMIN, "Bob", "helixcore:random-power")).contains("Bob");
        assertThat(commands.give(ADMIN, "Ana", "demo:none")).isEqualTo("There is no offer demo:none.");
    }

    @Test
    void theDeadCheckIsNotMadeWhileHoldingTheOffers() {
        List<Boolean> held = new ArrayList<>();
        OfferService[] service = new OfferService[1];
        service[0] = new OfferService(
                TestTables.fresh(),
                new JsonStateStore<>(new TestSaves().players(), "offers", Offer.State.class, Offer.State.EMPTY),
                abilities,
                (player, actions) -> {},
                (player, signal) -> {},
                player -> {
                    held.add(Thread.holdsLock(service[0]));
                    return false;
                },
                () -> 120,
                new Random(1));
        OfferBuiltIns.register(service[0], abilities.registered());
        Offer.State open = service[0].give(ANA, "helixcore:random-power").value();

        service[0].pick(ANA, open.number(), 1);

        assertThat(held).containsExactly(false);
    }

    @Test
    void theTimeSettingDefaultsTo120AndStaysInRange() {
        var seconds = OfferSettings.register(net.ofatech.helixcore.application.TestSettings.real());

        assertThat(seconds.get()).isEqualTo(120);
        assertThat(seconds.set(9).isSuccess()).isFalse();
        assertThat(seconds.set(3601).isSuccess()).isFalse();
        assertThat(seconds.set(10).isSuccess()).isTrue();
        assertThat(seconds.set(3600).isSuccess()).isTrue();
    }

    @Test
    void theGameIsWiredToTheOffers() throws java.io.IOException {
        String main = Files.readString(Path.of("src/main/java/net/ofatech/helixcore/Main.java"));
        int join = main.indexOf("subscribe(PlayerJoined.class, joined -> {\n            bestiaryGuide");
        int entered = main.indexOf("subscribe(PlayerEnteredWorld.class", join);

        // Last at join: abilities and everything they read are loaded by then.
        assertThat(main.substring(join, entered))
                .containsPattern("offers\\.joined\\(joined\\.player\\(\\)\\.id\\(\\)\\);\\s*}\\);");
        assertThat(main).contains("() -> offers.left(player)").contains("ticks.put(\"offers\", offers::tick)");
        assertThat(main).containsPattern("\"hx-offer-give\",\\s*\"[^\"]*\",\\s*HelixCommands\\.ADMIN,");
        assertThat(main).containsPattern(Pattern.quote("OfferSettings.register(controlCore.settings())"));
        assertThat(main).contains("actions.offers(offers::give)").contains("packs.chooseOffers(");
        // The Actions tab lists what /hx-offer-give can give, not what the shop sells.
        assertThat(main).contains("command.equals(\"hx-offer-give\")");
    }
}
