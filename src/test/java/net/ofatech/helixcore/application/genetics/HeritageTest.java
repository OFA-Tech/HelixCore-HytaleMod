package net.ofatech.helixcore.application.genetics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.Random;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.kind.KindsService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.genetics.BodyForm;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.infrastructure.persistence.JsonGeneticsStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonStateStore;
import net.ofatech.helixcore.infrastructure.persistence.PlayerValues;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HeritageTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final PlayerValues playerData = new TestSaves().players();

    private java.time.Instant now = java.time.Instant.parse("2026-12-27T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public java.time.ZoneId getZone() {
            return java.time.ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public java.time.Instant instant() {
            return now;
        }
    };

    private GeneticsService genetics;
    private ProgressService progress;

    @BeforeEach
    void start() {
        AbilityService abilities = new AbilityService(
                TestTables.fresh(),
                new net.ofatech.helixcore.infrastructure.persistence.JsonAbilityStore(playerData),
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 0;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return true;
                    }
                },
                Clock.systemUTC());
        PowerService powers = new PowerService(TestTables.fresh(), abilities, (player, values) -> {});
        KindsService kinds = new KindsService(TestTables.fresh(), (holder, work) -> true, (message, error) -> {});
        PlayerFacts facts = new PlayerFacts() {
            @Override
            public boolean inSunlight(PlayerId player) {
                return false;
            }

            @Override
            public double healthFraction(PlayerId player) {
                return 1;
            }

            @Override
            public boolean night(PlayerId player) {
                return false;
            }
        };
        genetics = new GeneticsService(
                TestTables.fresh(), new JsonGeneticsStore(playerData), powers, facts, new Random(1), clock);
        genetics.register(Race.TRORK_GENE);
        Race.SHIPPED.forEach(genetics::register);
        progress = new ProgressService(
                TestTables.fresh(),
                new JsonStateStore<>(playerData, "skills", SkillTree.State.class, SkillTree.State.EMPTY),
                new JsonStateStore<>(playerData, "quests", Quest.State.class, Quest.State.EMPTY),
                powers);
        progress.requirements(player -> new net.ofatech.helixcore.domain.model.progress.Requirement.Facts() {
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
            public java.util.Optional<String> unmet(
                    net.ofatech.helixcore.domain.model.progress.Requirement.Custom need) {
                return kinds.unmet(player, need);
            }
        });
        Heritage.register(progress, kinds, genetics);
    }

    @Test
    void everyBuiltInNodeNamesAPictureThatExists() {
        assertThat(progress.trees().stream().filter(tree -> tree.id().equals(Heritage.TREE)))
                .flatExtracting(tree -> tree.nodes())
                .isNotEmpty()
                .allSatisfy(node -> {
                    for (int texels : new int[] {16, 32}) {
                        assertThat(getClass()
                                        .getResource("/Common/UI/Custom/Pages/HelixCore/Icons/" + texels + "/"
                                                + node.icon() + "@2x.png"))
                                .as("%s at %s", node.id(), texels)
                                .isNotNull();
                    }
                });
    }

    private boolean buy() {
        return progress.buy(ANA, Heritage.TREE, "trork").isSuccess();
    }

    private boolean listed() {
        SkillTree tree = progress.tree(Heritage.TREE).orElseThrow();
        return Heritage.listed(tree, progress.skills(ANA), tree.node("trork").orElseThrow(), progress.facts(ANA));
    }

    private int nodesOnScreen() {
        return new net.ofatech.helixcore.application.hud.TreeSession(
                        ANA, progress.tree(Heritage.TREE).orElseThrow(), progress)
                .view()
                .nodes()
                .size();
    }

    @Test
    void onlyATrorkSeesAndBuysTheTrorkNodeForOnePoint() {
        progress.addSkillPoints(ANA, 2);
        assertThat(listed()).as("no race yet").isFalse();
        assertThat(buy()).isFalse();
        assertThat(nodesOnScreen()).isZero();

        genetics.pick(ANA, Race.TRORK.id());
        assertThat(listed()).isTrue();
        assertThat(nodesOnScreen()).isEqualTo(1);
        assertThat(buy()).isTrue();
        assertThat(progress.skills(ANA).points()).isEqualTo(1);
    }

    @Test
    void theNodeOpensTheHumanFormAndTheCommandSaysWhyNot() {
        genetics.pick(ANA, Race.TRORK.id());
        assertThat(Heritage.swap(genetics, ANA)).isEqualTo("You have not unlocked the human-like form.");

        progress.addSkillPoints(ANA, 1);
        buy();
        assertThat(Heritage.swap(genetics, ANA)).isEqualTo("You take your human-like form.");
        assertThat(genetics.form(ANA)).isEqualTo(BodyForm.HUMAN);
        assertThat(Heritage.swap(genetics, ANA)).startsWith("You can switch forms again in ");
    }

    @Test
    void takingTheNodeBackReturnsTheTrueFormWithoutStartingAWait() {
        genetics.pick(ANA, Race.TRORK.id());
        progress.addSkillPoints(ANA, 1);
        buy();
        Heritage.swap(genetics, ANA);
        now = now.plusSeconds(31);

        progress.respec(ANA, Heritage.TREE);

        assertThat(genetics.form(ANA)).isEqualTo(BodyForm.TRUE);
        buy();
        assertThat(Heritage.swap(genetics, ANA)).isEqualTo("You take your human-like form.");
    }

    @Test
    void aRuleThatIsNotThereKeepsTheSavedForm() {
        genetics.pick(ANA, Race.TRORK.id());
        var rule = genetics.opening("demo", 0, Race.TRORK.id(), player -> true);
        Heritage.swap(genetics, ANA);
        rule.close();

        progress.respec(ANA, Heritage.TREE);

        assertThat(genetics.form(ANA)).isEqualTo(BodyForm.HUMAN);
    }

    @Test
    void anotherModCanReplaceHowTheFormOpens() {
        genetics.pick(ANA, Race.TRORK.id());
        genetics.opening("demo", 0, Race.TRORK.id(), player -> true);

        assertThat(Heritage.swap(genetics, ANA)).isEqualTo("You take your human-like form.");
    }
}
