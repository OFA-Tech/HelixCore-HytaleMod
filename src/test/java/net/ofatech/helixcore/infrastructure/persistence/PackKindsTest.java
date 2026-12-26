package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.kind.Values;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import org.junit.jupiter.api.Test;

/** Kinds of addons in a pack file. */
class PackKindsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final List<Object> registered = new ArrayList<>();
    private int moon;
    private boolean night;
    private Optional<Boolean> kind = Optional.empty();
    private Values asked;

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
            return night;
        }

        @Override
        public int moonPhase(PlayerId player) {
            return moon;
        }

        @Override
        public Optional<Boolean> is(PlayerId player, String id, Values values) {
            asked = values;
            return kind;
        }
    };

    // Every part of the API writes down what it is given.
    private final HelixCoreApi api = (HelixCoreApi) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] {HelixCoreApi.class},
            (proxy, method, args) -> Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[] {method.getReturnType()}, (part, call, given) -> {
                        registered.addAll(List.of(given));
                        return null;
                    }));
    private final JsonPacks packs = new JsonPacks(api);

    @Test
    void aPackUsesActionsNeedsAndGivesOfAnAddon() {
        assertThat(packs.load("a.json", """
                {"reactions": [{"when": "death", "do": [{"do": "mymod:wave", "radius": 6, "target": "whoever"}]}],
                 "trees": [{"id": "my:tree", "name": "Tree", "nodes": [{"id": "a", "name": "A",
                    "needs": [{"kind": "mymod:elder", "level": 3, "label": "an elder"}],
                    "gives": [{"kind": "mymod:aura", "trait": "red"}]}]}]}""")).isEmpty();

        assertThat(registered)
                .contains(
                        List.of(new Action.Custom("mymod:wave", new Values(Map.of("radius", 6, "target", "whoever")))));
        SkillTree.Node node = registered.stream()
                .filter(SkillTree.class::isInstance)
                .map(SkillTree.class::cast)
                .findFirst()
                .orElseThrow()
                .nodes()
                .iterator()
                .next();
        assertThat(List.copyOf(node.needs()))
                .isEqualTo(List.of(new Requirement.Custom("mymod:elder", new Values(Map.of("level", 3)), "an elder")));
        assertThat(List.copyOf(node.gives()))
                .isEqualTo(List.of(new Contribution.Custom("mymod:aura", new Values(Map.of("trait", "red")))));
    }

    @Test
    void aNameWithoutAModIsStillRefused() {
        assertThat(packs.load("a.json", """
                {"reactions": [{"when": "death", "do": [{"do": "wave"}]}]}""")).hasSize(1);
    }

    @Test
    void everyConditionOfAListMustHold() {
        GeneTrigger.Condition when = when("[\"moon:2\", \"night\"]");
        moon = 2;
        assertThat(when.holds(ANA, facts)).isFalse();
        night = true;
        assertThat(when.holds(ANA, facts)).isTrue();
        moon = 1;
        assertThat(when.holds(ANA, facts)).isFalse();
    }

    @Test
    void anEmptyListIsRefused() {
        assertThat(packs.load("a.json", trigger("[]"))).hasSize(1);
    }

    @Test
    void aConditionOfAnAddonIsWrittenAsTextOrWithFields() {
        GeneTrigger.Condition not = when("\"not:is:mymod:full\"");
        assertThat(not.holds(ANA, facts)).as("nobody can say").isFalse();
        kind = Optional.of(false);
        assertThat(not.holds(ANA, facts)).isTrue();
        assertThat(asked).isEqualTo(Values.NONE);

        GeneTrigger.Condition fields = when("[{\"is\": \"mymod:full\", \"days\": 2}]");
        assertThat(fields.holds(ANA, facts)).isFalse();
        assertThat(asked).isEqualTo(new Values(Map.of("days", 2)));
    }

    @Test
    void anIfTakesAListAndAKindToo() {
        assertThat(packs.load("a.json", """
                {"reactions": [{"when": "death", "do": [
                  {"do": "if", "when": ["night", "is:mymod:full"], "then": [{"do": "mymod:wave"}]}]}]}""")).isEmpty();
    }

    @Test
    void unknownKindsAreToldOnceEveryModIsThereWithTheirPackAndPlace() {
        assertThat(packs.load("a.json", """
                {"reactions": [
                  {"when": "death", "do": [{"do": "heal", "amount": 1}]},
                  {"when": "death", "do": [{"do": "if", "when": "not:is:mymod:full", "then": [
                     {"do": "mymod:wave", "do2": [{"do": "other:inside"}]}]}]},
                  {"when": "death", "do": [{"do": "mymod:refused"}, {"do": "wrong"}]}]}""")).hasSize(1);

        List<String> problems = packs.started((type, id, values) -> Optional.of(type + " " + id));
        assertThat(problems)
                .containsExactlyInAnyOrder(
                        "a.json: reactions[1]: CONDITION mymod:full", "a.json: reactions[1]: ACTION mymod:wave");

        assertThat(packs.load("b.json", """
                {"reactions": [{"when": "death", "do": [{"do": "mymod:late"}]}]}"""))
                .as("a pack loaded later is looked at at once")
                .containsExactly("b.json: reactions[0]: ACTION mymod:late");
    }

    /** Promised to packs from the first release, see the addon extension design: these words are never renamed. */
    @Test
    void theWordsPromisedToPacksAreStillRead() {
        assertThat(packs.load("a.json", """
                {"reactions": [{"when": "death", "do": [{"do": "if",
                    "when": ["is:mymod:text", {"is": "mymod:fields"}], "then": [{"do": "mymod:wave"}]}]}],
                 "trees": [{"id": "my:tree", "name": "Tree", "nodes": [{"id": "a", "name": "A",
                    "needs": [{"kind": "mymod:need", "label": "a need"}], "gives": [{"kind": "mymod:gift"}]}]}],
                 "forms": [{"id": "my:wolf", "name": "Wolf", "gives": [], "keepOnLogout": "is:mymod:kept"}]}""")).isEmpty();

        assertThat(packs.started((type, id, values) -> Optional.of(id)))
                .map(problem -> problem.substring(problem.lastIndexOf(' ') + 1))
                .contains("mymod:text", "mymod:fields", "mymod:need", "mymod:gift", "mymod:kept");
    }

    private GeneTrigger.Condition when(String json) {
        registered.clear();
        assertThat(packs.load("a.json", trigger(json))).isEmpty();
        GeneTrigger trigger = registered.stream()
                .filter(GeneTrigger.class::isInstance)
                .map(GeneTrigger.class::cast)
                .findFirst()
                .orElseThrow();
        assertThat(trigger.state()).isEqualTo(Gene.Expression.ACTIVE);
        return trigger.condition();
    }

    private static String trigger(String when) {
        return "{\"triggers\": [{\"gene\": \"my:wolf\", \"state\": \"active\", \"when\": " + when + "}]}";
    }
}
