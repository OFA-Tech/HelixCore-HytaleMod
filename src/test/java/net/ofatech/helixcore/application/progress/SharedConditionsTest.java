package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SharedConditionsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());
    private static final GeneTrigger.Condition NIGHT = (player, facts) -> false;
    private static final Requirement AT_NIGHT = new Requirement.When(NIGHT, "night");

    private Optional<Boolean> night = Optional.empty();

    private final Requirement.Facts facts = new Requirement.Facts() {
        @Override
        public int level() {
            return 0;
        }

        @Override
        public double standing(String standingId) {
            return 0;
        }

        @Override
        public double trait(String traitId) {
            return 0;
        }

        @Override
        public boolean chosen(String choiceId) {
            return false;
        }

        @Override
        public double mastery(String abilityId) {
            return 0;
        }

        @Override
        public double energy(String energyId) {
            return 0;
        }

        @Override
        public boolean owns(String treeId, String nodeId) {
            return false;
        }

        @Override
        public Optional<Boolean> holds(GeneTrigger.Condition condition) {
            return night;
        }
    };

    @Test
    void aConditionNobodyCanAnswerIsNotMet() {
        assertThat(AT_NIGHT.unmet(facts)).contains("Requires night");
        night = Optional.of(false);
        assertThat(AT_NIGHT.unmet(facts)).contains("Requires night");
        night = Optional.of(true);
        assertThat(AT_NIGHT.unmet(facts)).isEmpty();
    }

    private static <T> net.ofatech.helixcore.domain.ports.StateStore<T> memory(T empty) {
        var saved = new java.util.HashMap<PlayerId, T>();
        return new net.ofatech.helixcore.domain.ports.StateStore<T>() {
            @Override
            public T load(PlayerId player) {
                return saved.getOrDefault(player, empty);
            }

            @Override
            public void save(PlayerId player, T state) {
                saved.put(player, state);
            }
        };
    }

    private ProgressService progress(@TempDir Path ignored) {
        ProgressService progress = new ProgressService(
                TestTables.fresh(),
                memory(SkillTree.State.EMPTY),
                memory(Quest.State.EMPTY),
                new net.ofatech.helixcore.application.power.PowerService(
                        TestTables.fresh(), null, (player, values) -> {}));
        progress.requirements(player -> facts);
        progress.register(new Quest(
                "demo:owl", "Owl", List.of(new Quest.Task("demo:fed", 1)), 0, List.of(), List.of(), List.of(AT_NIGHT)));
        return progress;
    }

    @Test
    void aQuestStartsOnlyWhileItsConditionHoldsAndIsNotTakenBack(@TempDir Path dir) {
        ProgressService progress = progress(dir);
        Quest owl = progress.registeredQuests().iterator().next();

        assertThat(progress.start(ANA, "demo:owl").isSuccess()).isFalse();
        assertThat(progress.quests(ANA).progress()).isEmpty();
        assertThat(progress.missing(ANA, owl)).isPresent();

        night = Optional.of(true);
        assertThat(progress.missing(ANA, owl)).isEmpty();
        assertThat(progress.start(ANA, "demo:owl").isSuccess()).isTrue();

        night = Optional.of(false);
        assertThat(progress.missing(ANA, owl)).isEmpty();
    }

    @Test
    void aBuyerWhoDoesNotMeetAnOfferPaysNothing() {
        List<String> spent = new ArrayList<>();
        ShopService shop = new ShopService(
                TestTables.fresh(),
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        spent.add(resource);
                        return true;
                    }
                },
                (player, actions) -> {},
                (player, signal) -> {});
        shop.requirements(player -> facts);
        Offer lamp = new Offer("demo:lamp", "Lamp", new Cost("gold", 5), List.of(), List.of(AT_NIGHT));
        shop.register("demo", 0, lamp);

        assertThat(shop.buy(ANA, "demo:lamp").isSuccess()).isFalse();
        assertThat(spent).isEmpty();
        assertThat(shop.missing(ANA, lamp)).isPresent();

        night = Optional.of(true);
        assertThat(shop.buy(ANA, "demo:lamp").isSuccess()).isTrue();
        assertThat(spent).containsExactly("gold");
    }
}
