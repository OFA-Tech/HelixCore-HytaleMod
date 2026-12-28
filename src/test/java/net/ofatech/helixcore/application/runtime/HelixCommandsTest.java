package net.ofatech.helixcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.genetics.GeneticsService;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.Gene.Allele;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.EnergyAccess;
import net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.GeneticsStore;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the commands the way a player would, through every service, with nothing saved. */
class HelixCommandsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    private final Map<String, BiFunction<PlayerId, List<String>, String>> handlers = new HashMap<>();
    private final Map<String, String> permissions = new HashMap<>();
    private AbilityService abilities;
    private GeneticsService genetics;

    private static <T> StateStore<T> memory(T empty) {
        Map<PlayerId, T> saved = new HashMap<>();
        return new StateStore<>() {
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

    private String run(String command, String... args) {
        return handlers.get(command).apply(ANA, List.of(args));
    }

    @BeforeEach
    void start() {
        PowerService[] powersLater = new PowerService[1];
        EnergyService energies = new EnergyService(
                TestTables.fresh(),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return true;
                    }
                },
                memory(Resource.State.EMPTY),
                (player, resource) -> powersLater[0].energies(player).contains(resource),
                (player, resource) -> powersLater[0].deniedEnergies(player).contains(resource),
                Clock.systemUTC());
        StateStore<PlayerAbilities> abilityState = memory(PlayerAbilities.EMPTY);
        abilities = new AbilityService(
                TestTables.fresh(),
                new AbilityStore() {
                    @Override
                    public PlayerAbilities load(PlayerId player) {
                        return abilityState.load(player);
                    }

                    @Override
                    public void save(PlayerId player, PlayerAbilities value) {
                        abilityState.save(player, value);
                    }
                },
                energies,
                Clock.systemUTC());
        PowerService powers = new PowerService(TestTables.fresh(), abilities, (player, values) -> {});
        powersLater[0] = powers;
        StateStore<GeneticState> geneticState = memory(GeneticState.EMPTY);
        genetics = new GeneticsService(
                TestTables.fresh(),
                new GeneticsStore() {
                    @Override
                    public GeneticState load(PlayerId player) {
                        return geneticState.load(player);
                    }

                    @Override
                    public void save(PlayerId player, GeneticState state) {
                        geneticState.save(player, state);
                    }
                },
                powers,
                new PlayerFacts() {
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
                },
                new Random(1),
                Clock.systemUTC());
        ProgressService progress = new ProgressService(
                TestTables.fresh(), memory(SkillTree.State.EMPTY), memory(Quest.State.EMPTY), powers);
        abilities.onSignal((player, signal) -> progress.signal(player, signal, 1));

        abilities.register(new Ability("demo:bite", Activation.PRESS) {});
        energies.register(new Resource("blood", "Blood", 20, 0));
        genetics.register(Gene.of(
                "demo:vampirism",
                new Allele(
                        "vampire",
                        1,
                        List.of(new SpeciesTag("vampire"), new AbilityGrant("demo:bite"), new EnergyAccess("blood"))),
                new Allele("none", 0, List.of())));
        genetics.register(new Species("demo:vampire", "Vampire", Set.of("vampire")));
        genetics.register(
                new Race("demo:vampire", "Vampire", Map.of("demo:vampirism", new Race.Fixed("vampire", "none"))));
        progress.register(new SkillTree(
                "demo:tree", "Tree", List.of(new SkillTree.Node("fangs", "Fangs", 2, Set.of(), List.of()))));
        progress.register(
                new Quest("demo:hunt", "Hunt", List.of(new Quest.Task("ability:demo:bite", 2)), 2, List.of()));

        new HelixCommands(
                        abilities,
                        powers,
                        energies,
                        genetics,
                        progress,
                        name -> name.equals("Bo")
                                ? Optional.of(BO)
                                : name.equals("Ana") ? Optional.of(ANA) : Optional.empty())
                .register((name, description, permission, arguments, handler) -> {
                    handlers.put(name, handler);
                    permissions.put(name, permission);
                });
    }

    @Test
    void theModeCommandGoesRoundTheModesOfAnOwnedAbility() {
        abilities.register(new Ability("demo:bolt", Activation.PRESS) {
            @Override
            public List<String> modes() {
                return List.of("Single", "Chain");
            }
        });
        abilities.register(new Ability("demo:jab", Activation.PRESS) {});
        assertThat(run("hx-mode", "demo:bolt")).as("not owned yet").isEqualTo("You do not have the ability demo:bolt.");

        run("hx-grant", "demo:bolt");
        run("hx-grant", "demo:jab");

        assertThat(run("hx-mode", "demo:bolt")).isEqualTo("demo:bolt is now in the mode Chain");
        assertThat(run("hx-mode", "demo:bolt")).isEqualTo("demo:bolt is now in the mode Single");
        assertThat(run("hx-mode", "demo:jab")).isEqualTo("Jab has only one mode.");
    }

    @Test
    void aCharacterGoesFromRaceToAbilityToQuestToSkill() {
        assertThat(run("hx-races")).contains("demo:vampire");
        assertThat(run("hx-race", "demo:nope")).isEqualTo("There is no race demo:nope.");
        assertThat(run("hx-race", "demo:vampire")).contains("demo:vampire");
        assertThat(run("hx-status")).contains("Species: Vampire").contains("Blood 20/20");
        assertThat(run("hx-genome")).isEqualTo("demo:vampirism vampire/none ACTIVE");
        assertThat(run("hx-abilities")).contains("yours: [demo:bite]");

        assertThat(run("hx-quest-start", "demo:hunt")).isEqualTo("Started demo:hunt");
        assertThat(run("hx-slot", "1", "demo:bite")).contains("Slot 1");
        run("hx-use", "demo:bite");
        assertThat(run("hx-quests")).contains("ability:demo:bite 1/2");
        assertThat(run("hx-quest-claim", "demo:hunt")).isEqualTo("Hunt is not finished yet.");
        run("hx-use", "demo:bite");
        assertThat(run("hx-quest-claim", "demo:hunt")).isEqualTo("Claimed demo:hunt");

        assertThat(run("hx-skills")).contains("Skill points: 2").contains("fangs (2)");
        assertThat(run("hx-buy", "demo:tree", "fangs")).isEqualTo("Bought fangs");
        assertThat(run("hx-skills")).contains("Skill points: 0").contains("fangs (bought)");
    }

    @Test
    void genesAreSwitchedAndRewrittenByCommand() {
        run("hx-race", "demo:vampire");

        assertThat(run("hx-gene-express", "demo:vampirism", "asleep")).contains("active, dormant or suppressed");
        assertThat(run("hx-gene-express", "demo:vampirism", "suppressed")).contains("SUPPRESSED");
        assertThat(run("hx-status")).contains("Species: none");
        assertThat(run("hx-gene-mutate", "demo:vampirism", "none", "none")).contains("none/none");
        assertThat(run("hx-gene-reveal", "demo:absent")).isEqualTo("You do not carry demo:absent");
    }

    @Test
    void genesPassToAnotherPlayerAndAChildMixesTwoPlayers() {
        run("hx-race", "demo:vampire");

        assertThat(run("hx-transmit", "Nobody", "demo:vampirism")).isEqualTo("There is no player Nobody online.");
        assertThat(run("hx-transmit", "Bo", "demo:absent")).isEqualTo("You do not carry demo:absent");
        assertThat(run("hx-transmit", "Bo", "demo:vampirism")).isEqualTo("Bo now carries demo:vampirism from you");
        assertThat(run("hx-heir", "Ana", "Nobody")).isEqualTo("Both parents must be online.");
        assertThat(run("hx-heir", "Ana", "Bo")).contains("child of Ana and Bo");
        assertThat(run("hx-genome")).startsWith("demo:vampirism ");
    }

    @Test
    void mutatingRewritesBothCopiesOfTheGene() {
        run("hx-race", "demo:vampire");
        run("hx-gene-mutate", "demo:vampirism", "vampire", "vampire");

        assertThat(run("hx-genome")).isEqualTo("demo:vampirism vampire/vampire ACTIVE");
    }

    @Test
    void revealingMakesADormantGeneKnown() {
        run("hx-race", "demo:vampire");
        run("hx-gene-express", "demo:vampirism", "dormant");
        assertThat(genetics.visibleGenes(ANA)).isEmpty();

        run("hx-gene-reveal", "demo:vampirism");

        assertThat(genetics.visibleGenes(ANA)).containsExactly("demo:vampirism");
    }

    @Test
    void aTransmittedGeneReachesTheOtherPlayer() {
        run("hx-race", "demo:vampire");

        run("hx-transmit", "Bo", "demo:vampirism");

        assertThat(genetics.of(BO).genome().pairs()).containsKey("demo:vampirism");
    }

    @Test
    void aChildGetsGenesOfBothParents() {
        genetics.register(Gene.of("demo:gills", new Allele("gills", 1, List.of()), new Allele("none", 0, List.of())));
        genetics.register(new Race("demo:fish", "Fish", Map.of("demo:gills", new Race.Fixed("gills", "gills"))));
        run("hx-race", "demo:vampire");
        handlers.get("hx-race").apply(BO, List.of("demo:fish"));

        run("hx-heir", "Ana", "Bo");

        assertThat(genetics.of(ANA).genome().pairs()).containsKeys("demo:vampirism", "demo:gills");
    }

    @Test
    void givenSkillPointsAreAdded() {
        run("hx-points", "2");
        assertThat(run("hx-points", "3")).isEqualTo("You have 5 skill points");
    }

    @Test
    void slottingPutsTheAbilityInThatSlot() {
        run("hx-grant", "demo:bite");

        run("hx-slot", "2", "demo:bite");

        assertThat(abilities.of(ANA).slots()).containsExactly(Map.entry(2, "demo:bite"));
    }

    @Test
    void commandsThatChangeACharacterNeedTheAdminNode() {
        assertThat(permissions)
                .containsEntry("hx-grant", HelixCommands.ADMIN)
                .containsEntry("hx-race", HelixCommands.ADMIN)
                .containsEntry("hx-gene-mutate", HelixCommands.ADMIN)
                .containsEntry("hx-points", HelixCommands.ADMIN)
                .containsEntry("hx-use", HelixCommands.ADMIN);
        assertThat(permissions.get("hx-status")).isNull();
        assertThat(permissions.get("hx-buy")).isNull();
    }

    @Test
    void wrongNumbersAreAnsweredNotThrown() {
        assertThat(run("hx-slot", "one", "demo:bite")).contains("number from 1 to 6");
        assertThat(run("hx-points", "many")).isEqualTo("The points must be a whole number.");
        assertThat(run("hx-trait", "demo:reach", "far")).isEqualTo("The value must be a number.");
    }

    @Test
    void anAdminTraitBonusIsSetAndTakenAway() {
        assertThat(run("hx-trait", "demo:reach", "2.5")).isEqualTo("demo:reach is now 2.5");
        assertThat(run("hx-trait", "demo:reach", "0")).isEqualTo("demo:reach is now 0.0");
    }
}
