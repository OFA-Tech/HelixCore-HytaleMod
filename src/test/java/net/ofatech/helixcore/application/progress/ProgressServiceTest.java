package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.infrastructure.persistence.JsonStateStore;
import net.ofatech.helixcore.infrastructure.persistence.PlayerValues;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProgressServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final TestSaves saves = new TestSaves();
    private final PlayerValues playerData = saves.players();
    private AbilityService abilities;
    private PowerService powers;
    private ProgressService progress;

    private static Quest after(String id, String... requires) {
        return new Quest(id, id, List.of(new Quest.Task("demo:fed", 1)), 0, List.of(), List.of(requires));
    }

    @Test
    void aQuestStartsOnlyOnceTheQuestsItRequiresAreClaimed() {
        progress.register(after("demo:second", "demo:first-hunt"));

        var refused = progress.start(ANA, "demo:second");
        assertThat(refused.isSuccess()).isFalse();
        assertThat(refused.error().code()).isEqualTo("Quests.NeedsOthers");
        assertThat(refused.error().description()).isEqualTo("Claim First hunt first.");
        assertThat(progress.quests(ANA).progress()).doesNotContainKey("demo:second");

        progress.start(ANA, "demo:first-hunt");
        progress.signal(ANA, "demo:fed", 3);
        progress.signal(ANA, "ability:demo:pounce", 1);
        assertThat(progress.start(ANA, "demo:second").isSuccess()).isFalse();
        progress.claim(ANA, "demo:first-hunt");

        assertThat(progress.start(ANA, "demo:second").isSuccess()).isTrue();
    }

    @Test
    void aQuestStartedBeforeItRequiredAnotherKeepsGoing() {
        var old = progress.register("demo", 0, after("demo:second"));
        progress.start(ANA, "demo:second");
        old.close();
        progress.register(after("demo:second", "demo:first-hunt"));

        assertThat(progress.start(ANA, "demo:second").isSuccess()).isTrue();
        progress.signal(ANA, "demo:fed", 1);
        assertThat(progress.claim(ANA, "demo:second").isSuccess()).isTrue();
    }

    @Test
    void aRequiredQuestThatIsMissingOrGoesInACircleIsReported() {
        assertThat(progress.questProblems()).isEmpty();
        progress.register(after("demo:lost", "demo:nowhere"));
        progress.register(after("demo:self", "demo:self"));
        progress.register(after("demo:egg", "demo:hen"));
        progress.register(after("demo:hen", "demo:egg"));
        progress.register(after("demo:waits", "demo:hen"));

        assertThat(progress.questProblems())
                .hasSize(4)
                .anyMatch(one -> one.startsWith("Quest demo:lost requires demo:nowhere,"))
                .anyMatch(one -> one.startsWith("Quest demo:self requires itself"))
                .anyMatch(one -> one.startsWith("Quest demo:egg requires itself"))
                .anyMatch(one -> one.startsWith("Quest demo:hen requires itself"));
        assertThat(progress.start(ANA, "demo:lost").isSuccess()).isFalse();
        assertThat(progress.start(ANA, "demo:lost").error().description()).isEqualTo("Claim demo:nowhere first.");
        assertThat(progress.start(ANA, "demo:egg").isSuccess()).isFalse();
    }

    @Test
    void aRepeatingQuestIsNotFirstGivenToWhoDoesNotMeetItsNeeds() {
        var tasks = java.util.List.of(new Quest.Task("demo:fed", 1));
        var need = new net.ofatech.helixcore.domain.model.progress.Requirement.Level(1);
        progress.register(new Quest("demo:daily", "Daily", tasks, 0, List.of(), List.of(), List.of(need)));
        progress.register(new net.ofatech.helixcore.domain.model.progress.Routine(
                "demo:daily", java.time.Duration.ofHours(24), List.of()));
        progress.load(ANA);

        progress.tick();
        assertThat(progress.quests(ANA).progress()).doesNotContainKey("demo:daily");

        progress.register(new Quest("demo:daily", "Daily", tasks, 0, List.of()));
        progress.tick();
        assertThat(progress.quests(ANA).progress()).containsKey("demo:daily");
    }

    @Test
    void aRepeatingQuestIsGivenOnlyOnceWhatItRequiresWasClaimed() {
        progress.register(after("demo:daily", "demo:first-hunt"));
        progress.register(new net.ofatech.helixcore.domain.model.progress.Routine(
                "demo:daily", java.time.Duration.ofHours(24), List.of()));
        progress.load(ANA);

        progress.tick();
        assertThat(progress.quests(ANA).progress()).doesNotContainKey("demo:daily");

        progress.start(ANA, "demo:first-hunt");
        progress.signal(ANA, "demo:fed", 3);
        progress.signal(ANA, "ability:demo:pounce", 1);
        progress.claim(ANA, "demo:first-hunt");
        progress.tick();

        assertThat(progress.quests(ANA).progress()).containsKey("demo:daily");
    }

    @BeforeEach
    void start() {
        abilities = new AbilityService(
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
                Clock.systemUTC());
        powers = new PowerService(TestTables.fresh(), abilities, (player, values) -> {});
        powers.register(new Trait("demo:health", Trait.Stacking.ADD, 0));
        progress = new ProgressService(
                TestTables.fresh(),
                new JsonStateStore<>(playerData, "skills", SkillTree.State.class, SkillTree.State.EMPTY),
                new JsonStateStore<>(playerData, "quests", Quest.State.class, Quest.State.EMPTY),
                powers);
        progress.register(new SkillTree(
                "demo:hunter",
                "Hunter",
                List.of(
                        new SkillTree.Node("tough", "Tough", 2, Set.of(), List.of(new TraitBonus("demo:health", 10))),
                        new SkillTree.Node(
                                "pounce", "Pounce", 3, Set.of("tough"), List.of(new AbilityGrant("demo:pounce"))))));
        progress.register(new Quest(
                "demo:first-hunt",
                "First hunt",
                List.of(new Quest.Task("demo:fed", 3), new Quest.Task("ability:demo:pounce", 1)),
                4,
                List.of(new TraitBonus("demo:health", 5))));
    }

    @Test
    void nodesAreBoughtInOrderWithEnoughPointsAndOnlyOnce() {
        assertThat(progress.buy(ANA, "demo:nope", "tough").error().code()).isEqualTo("Skills.UnknownTree");
        assertThat(progress.buy(ANA, "demo:hunter", "nope").error().code()).isEqualTo("Skills.UnknownNode");
        assertThat(progress.buy(ANA, "demo:hunter", "tough").error().code()).isEqualTo("Skills.NotEnoughPoints");

        progress.addSkillPoints(ANA, 5);
        assertThat(progress.buy(ANA, "demo:hunter", "pounce").error().code()).isEqualTo("Skills.MissingRequirement");
        assertThat(progress.buy(ANA, "demo:hunter", "tough").isSuccess()).isTrue();
        assertThat(progress.buy(ANA, "demo:hunter", "tough").error().code()).isEqualTo("Skills.AlreadyBought");
        assertThat(progress.buy(ANA, "demo:hunter", "pounce").isSuccess()).isTrue();

        assertThat(progress.skills(ANA))
                .isEqualTo(new SkillTree.State(0, Set.of("demo:hunter/tough", "demo:hunter/pounce")));
        assertThat(powers.trait(ANA, "demo:health")).isEqualTo(10);
        assertThat(abilities.of(ANA).granted()).containsExactly("demo:pounce");
    }

    @Test
    void anAddonIsAskedAboutItsNeedsWithoutTheLock() {
        List<Boolean> locked = new java.util.ArrayList<>();
        progress.requirements(player -> facts(need -> {
            locked.add(!net.ofatech.helixcore.application.Locks.held().isEmpty());
            return java.util.Optional.empty();
        }));
        Requirement elder =
                new Requirement.Custom("mymod:elder", net.ofatech.helixcore.domain.model.kind.Values.NONE, "an elder");
        SkillTree.Node asks = new SkillTree.Node("asks", "Asks", 0, Set.of(), List.of()).withNeeds(List.of(elder));
        progress.register(new SkillTree("demo:elders", "Elders", List.of(asks)));

        assertThat(progress.buy(ANA, "demo:elders", "asks").isSuccess()).isTrue();
        assertThat(locked).isNotEmpty().containsOnly(false);
        locked.clear();
        progress.load(ANA);
        assertThat(locked).isNotEmpty().containsOnly(false);
        locked.clear();
        progress.respec(ANA, "demo:elders");
        assertThat(locked).isNotEmpty().containsOnly(false);
    }

    @Test
    void aRespecDoesNotOpenAGateForWhatItJustTookBack() {
        boolean[] grown = {false};
        progress.register(new SkillTree(
                "demo:one",
                "One",
                List.of(
                        new SkillTree.Node("root", "Root", 0, Set.of(), List.of()),
                        gate(() -> grown[0] && progress.skills(ANA).bought().contains("demo:one/root")))));
        progress.buy(ANA, "demo:one", "root");
        // Met from here on, but nothing has asked since.
        grown[0] = true;

        progress.respec(ANA, "demo:one");
        assertThat(progress.skills(ANA).bought()).isEmpty();
    }

    @Test
    void aGateThatIsOpenStaysOpenAfterARespec() {
        progress.register(new SkillTree(
                "demo:one",
                "One",
                List.of(
                        new SkillTree.Node("root", "Root", 0, Set.of(), List.of()),
                        gate(() -> progress.skills(ANA).bought().contains("demo:one/root")))));
        progress.buy(ANA, "demo:one", "root");

        progress.respec(ANA, "demo:one");
        assertThat(progress.skills(ANA).bought()).containsExactly("demo:one/gate");
    }

    @Test
    void aGateWhoseAddonNeedIsMetByThePurchaseOpensWithIt() {
        gateWhile(() -> powers.trait(ANA, "demo:health") == 10);
        progress.register(new SkillTree(
                "demo:after",
                "After",
                List.of(gate(() -> progress.skills(ANA).bought().contains("demo:gates/gate")))));
        progress.addSkillPoints(ANA, 2);

        SkillTree.State bought = progress.buy(ANA, "demo:hunter", "tough").value();

        assertThat(bought.bought()).contains("demo:gates/gate", "demo:after/gate");
        assertThat(progress.skills(ANA)).isEqualTo(bought);
    }

    @Test
    void whoJoinsIsAskedAboutWithWhatTheirNodesGive() {
        progress.addSkillPoints(ANA, 2);
        progress.buy(ANA, "demo:hunter", "tough");
        progress.forget(ANA);
        powers.forget(ANA);
        assertThat(powers.trait(ANA, "demo:health")).isZero();
        gateWhile(() -> powers.trait(ANA, "demo:health") == 10);

        progress.load(ANA);
        assertThat(progress.skills(ANA).bought()).contains("demo:gates/gate");
    }

    @Test
    void theNeedOfAnAddonIsAskedWithoutTheLock() {
        List<Boolean> locked = new java.util.ArrayList<>();
        gateWhile(() -> {
            locked.add(Thread.holdsLock(progress));
            return true;
        });
        progress.addSkillPoints(ANA, 2);
        locked.clear();

        progress.buy(ANA, "demo:hunter", "tough");

        assertThat(locked).isNotEmpty().containsOnly(false);
    }

    @Test
    void theCodeOfOtherModsIsToldAfterEverythingHasCountedAndNotOfWhatIsOnlyCounted() {
        List<String> order = new java.util.ArrayList<>();
        progress.start(ANA, "demo:first-hunt");
        progress.onSignal((player, signal, amount) -> order.add("counted " + signal));
        progress.teller((player, signal, amount, details) -> order.add("told " + signal + " " + details.what() + " "
                + progress.quests(ANA).progress().get("demo:first-hunt").get("demo:fed")));

        progress.signal(ANA, "demo:fed", 1);
        progress.signal(ANA, "demo:fed", 1, new SignalService.Details(null, "Wolf", null, null, null));
        progress.count(ANA, "demo:fed", 1);
        assertThat(order)
                .containsExactly(
                        "counted demo:fed",
                        "told demo:fed null 1",
                        "counted demo:fed",
                        "told demo:fed Wolf 2",
                        "counted demo:fed");
    }

    // The checks of the gates of this test, by kind.
    private final Map<String, java.util.function.BooleanSupplier> met = new java.util.HashMap<>();

    private void gateWhile(java.util.function.BooleanSupplier holds) {
        progress.register(new SkillTree("demo:gates", "Gates", List.of(gate(holds))));
    }

    private SkillTree.Node gate(java.util.function.BooleanSupplier holds) {
        String kind = "mymod:need-" + met.size();
        met.put(kind, holds);
        progress.requirements(player -> facts(need -> met.get(need.kind()).getAsBoolean()
                ? java.util.Optional.empty()
                : java.util.Optional.of("Requires it")));
        return new SkillTree.Node("gate", "Gate", 0, Set.of(), List.of())
                .asGate()
                .withNeeds(List.of(
                        new Requirement.Custom(kind, net.ofatech.helixcore.domain.model.kind.Values.NONE, "it")));
    }

    private static Requirement.Facts facts(
            java.util.function.Function<Requirement.Custom, java.util.Optional<String>> unmet) {
        return (Requirement.Facts) java.lang.reflect.Proxy.newProxyInstance(
                ProgressServiceTest.class.getClassLoader(),
                new Class<?>[] {Requirement.Facts.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "unmet" -> unmet.apply((Requirement.Custom) args[0]);
                    case "level" -> 0;
                    case "age" -> 0L;
                    case "chosen", "owns", "flag" -> false;
                    default -> 0.0;
                });
    }

    @Test
    void aQuestCountsOnlyOnceStartedAndNeverPastItsTargets() {
        progress.signal(ANA, "demo:fed", 2);
        assertThat(progress.quests(ANA)).isEqualTo(Quest.State.EMPTY);
        assertThat(progress.start(ANA, "demo:nope").error().code()).isEqualTo("Quests.Unknown");

        progress.start(ANA, "demo:first-hunt");
        progress.signal(ANA, "demo:fed", 2);
        progress.signal(ANA, "demo:fed", -1);
        assertThat(progress.quests(ANA).progress()).isEqualTo(Map.of("demo:first-hunt", Map.of("demo:fed", 2)));
        progress.signal(ANA, "demo:fed", 5);
        progress.signal(ANA, "demo:other", 1);
        progress.signal(ANA, "demo:fed", -3);

        assertThat(progress.quests(ANA).progress()).isEqualTo(Map.of("demo:first-hunt", Map.of("demo:fed", 3)));
        assertThat(progress.claim(ANA, "demo:first-hunt").error().code()).isEqualTo("Quests.NotDone");
    }

    @Test
    void claimingAFinishedQuestPaysOnce() {
        progress.start(ANA, "demo:first-hunt");
        progress.signal(ANA, "demo:fed", 3);
        progress.signal(ANA, "ability:demo:pounce", 1);

        assertThat(progress.claim(ANA, "demo:first-hunt").isSuccess()).isTrue();
        assertThat(progress.claim(ANA, "demo:first-hunt").error().code()).isEqualTo("Quests.AlreadyClaimed");

        assertThat(progress.skills(ANA).points()).isEqualTo(4);
        assertThat(powers.trait(ANA, "demo:health")).isEqualTo(5);
        progress.start(ANA, "demo:first-hunt");
        progress.signal(ANA, "demo:fed", 1);
        assertThat(progress.quests(ANA).claimed()).containsExactly("demo:first-hunt");
    }

    @Test
    void listenersHearOfAClaimedQuestWithoutTheLock() {
        progress.start(ANA, "demo:first-hunt");
        progress.signal(ANA, "demo:fed", 3);
        progress.signal(ANA, "ability:demo:pounce", 1);
        List<String> heard = new java.util.ArrayList<>();
        progress.onSignal((player, signal, amount) -> heard.add(
                signal + " " + !net.ofatech.helixcore.application.Locks.held().isEmpty()));

        progress.claim(ANA, "demo:first-hunt");
        progress.claim(ANA, "demo:first-hunt");

        assertThat(heard).containsExactly("quest:demo:first-hunt false");
    }

    @Test
    void progressSurvivesARestartAndComesBackWhenThePlayerJoins() {
        progress.addSkillPoints(ANA, 3);
        progress.buy(ANA, "demo:hunter", "tough");
        progress.start(ANA, "demo:first-hunt");
        progress.signal(ANA, "demo:fed", 2);
        SkillTree.State skills = progress.skills(ANA);
        Quest.State quests = progress.quests(ANA);

        start();
        assertThat(powers.trait(ANA, "demo:health")).isZero();
        progress.load(ANA);

        assertThat(progress.skills(ANA)).isEqualTo(skills);
        assertThat(progress.quests(ANA)).isEqualTo(quests);
        assertThat(powers.trait(ANA, "demo:health")).isEqualTo(10);
    }

    @Test
    void unreadableSavedProgressIsKeptAside() {
        saves.put(ANA, "skills", "[broken");

        assertThat(progress.skills(ANA)).isEqualTo(SkillTree.State.EMPTY);
        assertThat(saves.all()).contains("[broken");
    }

    @Test
    void anUnpaidNodeLeavesEverythingAsItWasAndNoChargeWaitsUnderTheLock() {
        double[] gold = {8};
        boolean[] refuses = {false};
        java.util.List<Boolean> locked = new java.util.ArrayList<>();
        progress.wallet(new net.ofatech.helixcore.domain.ports.Energy() {
            @Override
            public double available(PlayerId player, String resource) {
                return gold[0];
            }

            @Override
            public boolean spend(PlayerId player, String resource, double amount) {
                locked.add(!net.ofatech.helixcore.application.Locks.held().isEmpty());
                if (refuses[0] || amount < 0 && gold[0] < 0) {
                    return false;
                }
                gold[0] -= amount;
                return true;
            }
        });
        progress.register(new net.ofatech.helixcore.domain.model.progress.SkillTree(
                "demo:paid",
                "Paid",
                java.util.List.of(
                        new net.ofatech.helixcore.domain.model.progress.SkillTree.Node(
                                        "node", "Node", 2, java.util.Set.of(), java.util.List.of())
                                .withPrice(new net.ofatech.helixcore.domain.model.ability.Cost("gold", 5)),
                        new net.ofatech.helixcore.domain.model.progress.SkillTree.Node(
                                        "gate", "Gate", 0, java.util.Set.of(), java.util.List.of())
                                .asGate()
                                .withPrice(new net.ofatech.helixcore.domain.model.ability.Cost("gold", 1)))));
        java.util.List<Boolean> asked = new java.util.ArrayList<>();
        progress.requirements(player -> (net.ofatech.helixcore.domain.model.progress.Requirement.Facts)
                java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.domain.model.progress.Requirement.Facts.class},
                        (proxy, method, args) -> {
                            if (!method.getName().equals("energy")) {
                                return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
                            }
                            // Asking for an energy waits for the player's world.
                            asked.add(!net.ofatech.helixcore.application.Locks.held()
                                    .isEmpty());
                            return 100.0;
                        }));
        progress.addSkillPoints(ANA, 2);
        refuses[0] = true;
        assertThat(progress.buy(ANA, "demo:paid", "node").error().code()).isEqualTo("Skills.CannotAfford");
        assertThat(progress.skills(ANA).bought()).isEmpty();
        assertThat(progress.skills(ANA).points()).isEqualTo(2);
        refuses[0] = false;
        progress.inventory(net.ofatech.helixcore.application.SlippedItems.bag());
        progress.price(
                "demo:paid",
                "node",
                java.util.List.of(new net.ofatech.helixcore.domain.model.ability.ItemCost("bone", 1)));
        progress.settle(ANA);
        double before = gold[0];

        assertThat(progress.buy(ANA, "demo:paid", "node").error().code()).isEqualTo("Skills.MissingItems");
        assertThat(gold[0]).isEqualTo(before);
        assertThat(progress.skills(ANA).bought()).noneMatch(key -> key.endsWith("node"));
        assertThat(progress.skills(ANA).points()).isEqualTo(2);
        assertThat(asked).isNotEmpty().containsOnly(false);
        assertThat(locked).isNotEmpty().containsOnly(false);

        java.util.List<String> log = new java.util.ArrayList<>();
        progress.log(log::add);
        gold[0] = -1;
        progress.buy(ANA, "demo:paid", "node");
        assertThat(log).anyMatch(line -> line.contains("could not be given back") && line.contains("gold"));
    }

    @Test
    void aPurchaseThatCannotBeSavedIsGivenBack() {
        double[] gold = {100};
        progress = new ProgressService(
                TestTables.fresh(),
                new net.ofatech.helixcore.domain.ports.StateStore<SkillTree.State>() {
                    @Override
                    public SkillTree.State load(PlayerId player) {
                        return SkillTree.State.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, SkillTree.State state) {}

                    @Override
                    public boolean trySave(PlayerId player, SkillTree.State state) {
                        return false;
                    }
                },
                new JsonStateStore<>(playerData, "quests", Quest.State.class, Quest.State.EMPTY),
                powers);
        progress.wallet(new Energy() {
            @Override
            public double available(PlayerId player, String resource) {
                return gold[0];
            }

            @Override
            public boolean spend(PlayerId player, String resource, double amount) {
                gold[0] -= amount;
                return true;
            }
        });
        progress.requirements(player -> (net.ofatech.helixcore.domain.model.progress.Requirement.Facts)
                java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.domain.model.progress.Requirement.Facts.class},
                        (proxy, method, args) -> method.getName().equals("energy")
                                ? gold[0]
                                : java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args)));
        progress.register(new SkillTree(
                "demo:paid",
                "Paid",
                List.of(new SkillTree.Node("node", "Node", 0, Set.of(), List.of())
                        .withPrice(new net.ofatech.helixcore.domain.model.ability.Cost("gold", 5)))));

        assertThat(progress.buy(ANA, "demo:paid", "node").error().code()).isEqualTo("Skills.NotSaved");

        assertThat(gold[0]).isEqualTo(100);
        assertThat(progress.skills(ANA).bought()).isEmpty();
    }

    @Test
    void aPurchaseThatEndsAfterThePlayerLeftDoesNotBringThemBack() {
        SkillTree.State[] saved = {SkillTree.State.EMPTY};
        int[] loads = {0};
        progress = new ProgressService(
                TestTables.fresh(),
                new net.ofatech.helixcore.domain.ports.StateStore<SkillTree.State>() {
                    @Override
                    public SkillTree.State load(PlayerId player) {
                        loads[0]++;
                        return saved[0];
                    }

                    @Override
                    public void save(PlayerId player, SkillTree.State state) {
                        saved[0] = state;
                    }
                },
                new JsonStateStore<>(playerData, "quests", Quest.State.class, Quest.State.EMPTY),
                powers);
        progress.wallet(new Energy() {
            @Override
            public double available(PlayerId player, String resource) {
                return 100;
            }

            @Override
            public boolean spend(PlayerId player, String resource, double amount) {
                progress.forget(player);
                return true;
            }
        });
        progress.requirements(player -> (net.ofatech.helixcore.domain.model.progress.Requirement.Facts)
                java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.domain.model.progress.Requirement.Facts.class},
                        (proxy, method, args) -> method.getName().equals("energy")
                                ? 100.0
                                : java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args)));
        progress.register(new SkillTree(
                "demo:paid",
                "Paid",
                List.of(new SkillTree.Node("node", "Node", 0, Set.of(), List.of())
                        .withPrice(new net.ofatech.helixcore.domain.model.ability.Cost("gold", 5)))));

        assertThat(progress.buy(ANA, "demo:paid", "node").isSuccess()).isTrue();

        assertThat(saved[0].bought()).isNotEmpty();
        int before = loads[0];
        progress.skills(ANA);
        assertThat(loads[0]).as("read again: nothing was kept for them").isEqualTo(before + 1);
    }

    // A node "leaf" below a free node "root", priced in gold and two items; what runs while the gold is spent is
    // the test's.
    private List<String> pricedLeaf(double[] gold, double[] shown, Runnable[] during, List<String> givenBack) {
        progress.wallet(new Energy() {
            @Override
            public double available(PlayerId player, String resource) {
                return shown[0];
            }

            @Override
            public boolean spend(PlayerId player, String resource, double amount) {
                gold[0] -= amount;
                if (amount > 0) {
                    during[0].run();
                }
                return true;
            }
        });
        progress.requirements(player -> (Requirement.Facts) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {Requirement.Facts.class},
                (proxy, method, args) -> method.getName().equals("energy")
                        ? shown[0]
                        : java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args)));
        progress.register(new SkillTree(
                "demo:paid",
                "Paid",
                List.of(
                        new SkillTree.Node("root", "Root", 0, Set.of(), List.of()),
                        new SkillTree.Node("leaf", "Leaf", 0, Set.of("root"), List.of())
                                .withPrice(new net.ofatech.helixcore.domain.model.ability.Cost("gold", 5)))));
        progress.inventory((net.ofatech.helixcore.domain.ports.PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.domain.ports.PlayerItems.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "count" -> 99;
                    case "takeAll" -> true;
                    case "giveAll" -> {
                        givenBack.add(args[1].toString());
                        // The ash does not fit any more.
                        yield ((List<?>) args[1])
                                .stream()
                                        .filter(item -> item.toString().contains("ash"))
                                        .toList();
                    }
                    default -> method.getReturnType() == boolean.class ? false : java.util.Optional.empty();
                }));
        progress.price(
                "demo:paid",
                "leaf",
                List.of(
                        new net.ofatech.helixcore.domain.model.ability.ItemCost("bone", 2),
                        new net.ofatech.helixcore.domain.model.ability.ItemCost("ash", 1)));
        assertThat(progress.buy(ANA, "demo:paid", "root").isSuccess()).isTrue();
        List<String> log = new java.util.ArrayList<>();
        progress.log(log::add);
        return log;
    }

    @Test
    void aSecondPurchaseWaitsForTheFirst() {
        double[] gold = {100};
        Runnable[] during = {() -> {}};
        List<String> second = new java.util.ArrayList<>();
        pricedLeaf(gold, new double[] {100}, during, new java.util.ArrayList<>());
        during[0] =
                () -> second.add(progress.buy(ANA, "demo:paid", "leaf").error().code());

        assertThat(progress.buy(ANA, "demo:paid", "leaf").isSuccess()).isTrue();

        assertThat(second).containsExactly("Skills.Busy");
        assertThat(gold[0]).isEqualTo(95);
    }

    @Test
    void aPurchaseWithTooLittleEnergyTakesNothing() {
        double[] gold = {100};
        List<String> givenBack = new java.util.ArrayList<>();
        pricedLeaf(gold, new double[] {4}, new Runnable[] {() -> {}}, givenBack);

        assertThat(progress.buy(ANA, "demo:paid", "leaf").error().code()).isEqualTo("Skills.NotEnoughEnergy");

        assertThat(gold[0]).isEqualTo(100);
        assertThat(givenBack).isEmpty();
    }

    @Test
    void aRespecDuringThePurchaseGivesBackTheEnergyAndEveryItemAndNamesWhatDidNotFit() {
        double[] gold = {100};
        Runnable[] during = {() -> {}};
        List<String> givenBack = new java.util.ArrayList<>();
        List<String> log = pricedLeaf(gold, new double[] {100}, during, givenBack);
        during[0] = () -> progress.respec(ANA, "demo:paid");

        assertThat(progress.buy(ANA, "demo:paid", "leaf").isSuccess()).isFalse();

        assertThat(gold[0]).isEqualTo(100);
        assertThat(givenBack).singleElement().asString().contains("bone", "ash");
        assertThat(log)
                .singleElement()
                .asString()
                .contains("ash", "could not be given back")
                .doesNotContain("bone");
    }

    @Test
    void aNodeThatNeedsMasteryRefusesBelowItsMinimum() {
        double[] mastery = {2.9};
        progress.requirements(player -> (Requirement.Facts) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {Requirement.Facts.class},
                (proxy, method, args) -> method.getName().equals("mastery") ? mastery[0] : null));
        Requirement jab = new Requirement.Mastery("demo:jab", 3, "Jab mastery 3");
        progress.register(new SkillTree(
                "demo:fists",
                "Fists",
                List.of(new SkillTree.Node("master", "Master", 0, Set.of(), List.of()).withNeeds(List.of(jab)))));

        assertThat(progress.buy(ANA, "demo:fists", "master").isSuccess()).isFalse();
        assertThat(progress.skills(ANA).bought()).isEmpty();
        mastery[0] = 3;
        assertThat(progress.buy(ANA, "demo:fists", "master").isSuccess()).isTrue();
    }
}
