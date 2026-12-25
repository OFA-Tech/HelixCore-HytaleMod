package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.genetics.GeneticsService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import org.junit.jupiter.api.Test;

/** A race made only from a pack file that changes shape on the night of a full moon and changes back after it. */
class WerewolfPackTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private int moon;
    private boolean night;
    private boolean unread;

    private final PlayerFacts facts = new PlayerFacts() {
        @Override
        public boolean inSunlight(PlayerId player) {
            return !night;
        }

        @Override
        public double healthFraction(PlayerId player) {
            return 1;
        }

        @Override
        public boolean night(PlayerId player) {
            return !unread && night;
        }

        @Override
        public java.util.Optional<Boolean> knownNight(PlayerId player) {
            return unread ? java.util.Optional.empty() : java.util.Optional.of(night);
        }

        @Override
        public int moonPhase(PlayerId player) {
            return moon;
        }
    };

    private final PowerService powers = new PowerService(
            TestTables.fresh(),
            new AbilityService(
                    TestTables.fresh(),
                    new AbilityStore() {
                        @Override
                        public PlayerAbilities load(PlayerId player) {
                            return PlayerAbilities.EMPTY;
                        }

                        @Override
                        public void save(PlayerId player, PlayerAbilities value) {}
                    },
                    new Energy() {
                        @Override
                        public double available(PlayerId player, String resource) {
                            return 0;
                        }

                        @Override
                        public boolean spend(PlayerId player, String resource, double amount) {
                            return true;
                        }
                    },
                    Clock.systemUTC()),
            (player, values) -> {});
    private final GeneticsService genetics = new GeneticsService(
            TestTables.fresh(),
            new JsonGeneticsStore(new TestSaves().players()),
            powers,
            facts,
            new Random(5),
            Clock.systemUTC());

    private final HelixCoreApi api = (HelixCoreApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("genetics")) {
                    return genetics;
                }
                throw new UnsupportedOperationException(method.getName());
            });

    @Test
    void theDayTriggerWrittenLastKeepsTheShapeToTheNight() {
        assertThat(new JsonPacks(api).load("werewolf.json", """
                {"genes": [{"id": "my:wolf", "dormant": true, "alleles": [
                   {"id": "wolf", "dominance": 1, "gives": [{"look": "model", "value": "Wolf"}]}]}],
                 "triggers": [{"gene": "my:wolf", "state": "active", "when": "moon:2"},
                              {"gene": "my:wolf", "state": "dormant", "when": "day"}],
                 "races": [{"id": "my:werewolf", "name": "Werewolf", "genes": {"my:wolf": {"fixed": ["wolf"]}}}]}""")).isEmpty();
        genetics.assign(ANA, "my:werewolf", Map.of());

        assertThat(shape(1, true)).as("another night").isEmpty();
        assertThat(shape(2, false)).as("the full moon, by day").isEmpty();
        assertThat(shape(2, true)).as("the full moon, at night").isEqualTo(Map.of("model", "Wolf"));
        assertThat(shape(2, false)).as("the morning after").isEmpty();
        assertThat(genetics.of(ANA).expression()).as("nothing is saved").isEmpty();
    }

    @Test
    void aPackSaysWhichFormsAreStillThereOnJoining() {
        var forms = new net.ofatech.helixcore.application.power.FormService(
                TestTables.fresh(), powers, (player, signal) -> {}, Clock.systemUTC());
        var withForms = (HelixCoreApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> forms);

        assertThat(new JsonPacks(withForms).load("forms.json", """
                {"forms": [{"id": "my:wolf", "name": "Wolf", "gives": [], "keepOnLogout": ["moon:2", "night"]},
                           {"id": "my:bat", "name": "Bat", "gives": [], "keepOnLogout": true},
                           {"id": "my:rat", "name": "Rat", "gives": [], "keepOnLogout": false},
                           {"id": "my:cat", "name": "Cat", "gives": []}]}""")).isEmpty();

        var kept = forms.registered().stream()
                .collect(java.util.stream.Collectors.toMap(form -> form.id(), form -> form.kept()));
        assertThat(kept.get("my:rat")).isEmpty();
        assertThat(kept.get("my:cat")).isEmpty();
        assertThat(kept.get("my:bat").orElseThrow().holds(ANA, facts)).isTrue();
        moon = 2;
        night = true;
        assertThat(kept.get("my:wolf").orElseThrow().holds(ANA, facts)).isTrue();
        night = false;
        assertThat(kept.get("my:wolf").orElseThrow().holds(ANA, facts)).isFalse();
    }

    @Test
    void aConditionThatLooksAroundThePlayerCannotKeepAForm() {
        var forms = new net.ofatech.helixcore.application.power.FormService(
                TestTables.fresh(), powers, (player, signal) -> {}, Clock.systemUTC());
        var withForms = (HelixCoreApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> forms);

        var problems = new JsonPacks(withForms).load("forms.json", """
                {"forms": [{"id": "my:a", "name": "A", "gives": [], "keepOnLogout": "sunlight"},
                           {"id": "my:b", "name": "B", "gives": [], "keepOnLogout": "not:weather:rain"},
                           {"id": "my:c", "name": "C", "gives": [], "keepOnLogout": ["night", "has-item:Bone"]},
                           {"id": "my:d", "name": "D", "gives": [], "keepOnLogout": "not:season:winter"},
                           {"id": "my:e", "name": "E", "gives": [], "keepOnLogout": ["day", "not:flag:x"]}]}""");

        assertThat(problems).hasSize(3);
        assertThat(problems.toString()).contains("sunlight", "weather:rain", "has-item:Bone", "keepOnLogout");
        var kept = forms.registered().stream()
                .collect(java.util.stream.Collectors.toMap(form -> form.id(), form -> form.kept()));
        assertThat(kept).containsOnlyKeys("my:d", "my:e");
        // Before the main world's day is known there is no season to go by.
        assertThat(kept.get("my:d").orElseThrow().ask(ANA, facts)).isEmpty();
    }

    @Test
    void aSkyThatCannotBeReadIsNoAnswerForAKeptForm() {
        var forms = new net.ofatech.helixcore.application.power.FormService(
                TestTables.fresh(), powers, (player, signal) -> {}, Clock.systemUTC());
        var withForms = (HelixCoreApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> forms);
        new JsonPacks(withForms).load("forms.json", """
                {"forms": [{"id": "my:night", "name": "N", "gives": [], "keepOnLogout": "night"},
                           {"id": "my:day", "name": "D", "gives": [], "keepOnLogout": "day"},
                           {"id": "my:moon", "name": "M", "gives": [], "keepOnLogout": "moon:2"},
                           {"id": "my:not", "name": "X", "gives": [], "keepOnLogout": "not:moon:2"}]}""");
        unread = true;
        moon = -1;

        assertThat(forms.registered())
                .hasSize(4)
                .allSatisfy(form -> assertThat(form.kept().orElseThrow().ask(ANA, facts))
                        .as(form.id())
                        .isEmpty());
    }

    @Test
    void aKeptConditionWithoutItsValueSaysWhatIsMissing() {
        var forms = new net.ofatech.helixcore.application.power.FormService(
                TestTables.fresh(), powers, (player, signal) -> {}, Clock.systemUTC());
        var withForms = (HelixCoreApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> forms);

        for (String when : List.of("season", "moon", "flag", "is", "season:", "not:moon")) {
            assertThat(new JsonPacks(withForms)
                            .load("forms.json", """
                    {"forms": [{"id": "my:a", "name": "A", "gives": [], "keepOnLogout": "%s"}]}""".formatted(when))
                            .toString())
                    .as(when)
                    .contains("needs a value");
        }
        assertThat(new JsonPacks(withForms).load("forms.json", """
                {"forms": [{"id": "my:b", "name": "B", "gives": [], "keepOnLogout": "moon:abc"}]}""").toString()).contains("moon: takes phase numbers");
    }

    private Map<String, String> shape(int phase, boolean atNight) {
        moon = phase;
        night = atNight;
        genetics.tick();
        return powers.looks(ANA);
    }
}
