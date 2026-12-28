package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.application.hud.TreeSession;
import net.ofatech.helixcore.application.summon.SummonService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Rank;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.Routine;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;
import org.junit.jupiter.api.Test;

/** Levels, choices, the shop, repeating quests and summons: the parts a "system" style mod is built from. */
class SystemServicesTest {

    private Runnable again = () -> {};

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, List<Contribution>> sources = new HashMap<>();
    private final List<String> signals = new ArrayList<>();
    private Instant now = Instant.parse("2026-11-29T12:00:00Z");

    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };

    // Only set() matters: it records what each source gives.
    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    sources.put((String) args[1], gives);
                }
                return null;
            });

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

    private final ProgressService progress = new ProgressService(
            TestTables.fresh(),
            memory(SkillTree.State.EMPTY),
            memory(Quest.State.EMPTY),
            memory(Routine.State.EMPTY),
            powers,
            clock);

    @Test
    void theQuestTabLocksAQuestAndSaysWhichQuestToClaimFirst() {
        progress.register(new Quest("test:hunt", "Hunt", List.of(new Quest.Task("kill", 2)), 1, List.of()));
        progress.register(new Quest(
                "test:feast", "Feast", List.of(new Quest.Task("eat", 1)), 1, List.of(), List.of("test:hunt")));
        HubSession hub = new HubSession(ANA, List.of(HubTabs.quests(progress)));

        HubSession.Card feast = hub.view().page().cards().stream()
                .filter(card -> card.title().equals("Feast"))
                .findFirst()
                .orElseThrow();

        assertThat(feast.action()).isEmpty();
        assertThat(feast.mark()).isEqualTo(HubSession.Mark.LOCKED);
        assertThat(feast.body()).endsWith(". Claim Hunt first.");
    }

    @Test
    void theHubListsTreesAndClaimsAQuestWithoutACommand() {
        progress.register(new SkillTree(
                "test:blood",
                "Blood arts",
                List.of(
                        new SkillTree.Node("fangs", "Fangs", 1, Set.of(), List.of()),
                        new SkillTree.Node("drain", "Drain", 1, Set.of("fangs"), List.of()).withRanks(2)),
                "test:bite"));
        progress.register(new Quest("test:hunt", "Hunt", List.of(new Quest.Task("kill", 2)), 1, List.of()));
        HubSession hub = new HubSession(
                ANA, List.of(HubTabs.skills(progress, (player, id) -> "Bite"), HubTabs.quests(progress)));

        HubSession.Card tree = hub.view().page().cards().get(0);
        assertThat(tree.title()).isEqualTo("Blood arts");
        assertThat(tree.corner()).as("ranks bought of all ranks").isEqualTo("0/3");
        assertThat(tree.body()).isEqualTo("Upgrades Bite");
        assertThat(hub.act(tree.action()).open()).isEqualTo("tree|test:blood");

        hub.act("tab|quests");
        assertThat(hub.act("quest-start|test:hunt").notice()).isEqualTo("Started Hunt.");
        progress.signal(ANA, "kill", 5);
        HubSession.View ready = hub.view();
        assertThat(ready.page().numeral()).isEqualTo("1");
        assertThat(ready.page().cards().get(0).body())
                .as("never more than the target")
                .isEqualTo("Kill 2/2");
        HubSession.View claimed = hub.act("quest-claim|test:hunt");
        assertThat(claimed.notice()).isEqualTo("Claimed Hunt.");
        assertThat(claimed.page().cards().get(0).mark()).isEqualTo(HubSession.Mark.DONE);
    }

    @Test
    void aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens() {
        double[] gold = {0, 0};
        StandingService standings = new StandingService(TestTables.fresh(), memory(Standing.State.EMPTY));
        standings.register(new Standing(
                "karma",
                "Karma",
                -100,
                100,
                List.of(new Standing.Rank("Infamous", -100, -50), new Standing.Rank("Hero", 50, 100))));
        standings.reward("spare", "karma", 30);
        progress.onSignal(standings::onSignal);
        progress.requirements(player -> new Requirement.Facts() {
            @Override
            public int level() {
                return 1;
            }

            @Override
            public double standing(String standingId) {
                return standings.of(player, standingId);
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
                return energyId.equals("gold") ? gold[0] : 0;
            }

            @Override
            public boolean owns(String treeId, String nodeId) {
                return progress.tree(treeId)
                        .map(other -> other.rank(progress.skills(player), nodeId) > 0)
                        .orElse(false);
            }
        });
        SkillTree tree = new SkillTree(
                "test:melee",
                "Melee",
                List.of(
                        new SkillTree.Node("strike", "Strike", 1, Set.of(), List.of(new TraitBonus("hit", 1)))
                                .withRanks(3)
                                .withDescription("Hits harder with every rank."),
                        new SkillTree.Node("heal", "Karmic Healing", 1, Set.of("strike"), List.of())
                                .withExcludes(Set.of("execute"))
                                .withNeeds(List.of(new Requirement.InStanding("karma", 50, 100, "Good Karma"))),
                        new SkillTree.Node("execute", "Execute", 1, Set.of("strike"), List.of())
                                .withNeeds(List.of(new Requirement.InStanding("karma", -100, -50, "Evil Karma"))),
                        new SkillTree.Node("far", "Far Reach", 1, Set.of("heal"), List.of()).at(7, 5)),
                "test:strike");
        progress.register(tree);
        progress.addSkillPoints(ANA, 5);
        TreeSession map = new TreeSession(ANA, tree, progress);

        TreeSession.View open = map.view();
        assertThat(open.progress()).isEqualTo("0 / 6");
        assertThat(open.nodes()).extracting(TreeSession.Node::id).containsExactly("strike", "heal", "execute");
        assertThat(open.nodes())
                .extracting(TreeSession.Node::mark)
                .containsExactly(TreeSession.Mark.OPEN, TreeSession.Mark.LOCKED, TreeSession.Mark.LOCKED);
        assertThat(open.nodes().get(1).x())
                .as("one column after the node it needs")
                .isEqualTo(TreeSession.CELL);
        assertThat(open.lines())
                .as("a line from Strike to each of its two branches")
                .isNotEmpty();
        assertThat(open.right())
                .as("Far Reach is off the window, to the right and below")
                .isTrue();
        assertThat(open.down()).isTrue();

        map.act("node|strike");
        map.act("buy");
        TreeSession.View twice = map.act("buy");
        assertThat(twice.nodes().get(0).mark()).isEqualTo(TreeSession.Mark.PARTLY);
        assertThat(twice.nodes().get(0).badge()).isEqualTo("2/3");
        assertThat(twice.detail().button()).isEqualTo("Upgrade");
        assertThat(sources.get("skills")).as("each rank gives again").hasSize(2);

        TreeSession.View evil = map.act("node|execute");
        assertThat(evil.detail().facts()).contains("Have: Strike", "Not met: Requires Evil Karma");
        assertThat(evil.detail().button()).isEmpty();
        assertThat(map.act("buy").notice()).isEqualTo("Execute: Requires Evil Karma.");

        progress.signal(ANA, "spare", 2);
        assertThat(standings.rank(ANA, "karma").map(Standing.Rank::name)).contains("Hero");
        map.act("node|heal");
        assertThat(map.act("buy").notice()).isEqualTo("Bought Karmic Healing.");

        TreeSession.View shut = map.act("node|execute");
        assertThat(shut.detail().facts()).contains("Shut out by Karmic Healing");
        standings.add(ANA, "karma", -200);
        assertThat(map.act("buy").notice())
                .as("the other side of the fork stays shut even with the karma for it")
                .isEqualTo("Execute cannot be taken with Karmic Healing.");

        TreeSession.View moved = map.act("pan|3|2");
        assertThat(moved.nodes()).extracting(TreeSession.Node::id).containsExactly("far");
        assertThat(moved.left()).isTrue();
        assertThat(moved.right()).isFalse();

        // A second tree: a gate that opens by itself once a node of the first tree is owned, a node with a
        // price in an energy, and a node nobody sees until it is revealed.
        progress.wallet(new Energy() {
            @Override
            public double available(PlayerId player, String resource) {
                return gold[0];
            }

            @Override
            public boolean spend(PlayerId player, String resource, double amount) {
                if (gold.length > 1 && gold[1] > 0) {
                    return false;
                }
                gold[0] -= amount;
                return true;
            }
        });
        SkillTree extras = new SkillTree(
                "test:extras",
                "Extras",
                List.of(
                        new SkillTree.Node("gate", "Gate", 0, Set.of(), List.of())
                                .asGate()
                                .withNeeds(List.of(new Requirement.OwnsNode("test:melee", "heal", "Karmic Healing"))),
                        new SkillTree.Node("paid", "Paid", 0, Set.of("gate"), List.of())
                                .withPrice(new Cost("gold", 5))
                                .withStats(List.of("Damage 8")),
                        new SkillTree.Node("secret", "Secret", 0, Set.of(), List.of()).asHidden()));
        progress.register(extras);
        TreeSession more = new TreeSession(ANA, extras, progress);

        TreeSession.View first = more.view();
        assertThat(first.nodes()).extracting(TreeSession.Node::id).containsExactly("gate", "paid");
        assertThat(first.nodes().get(0).mark()).as("the gate bought itself").isEqualTo(TreeSession.Mark.BOUGHT);
        assertThat(first.progress()).as("the hidden node is not counted").isEqualTo("1 / 2");

        more.act("node|paid");
        assertThat(more.act("buy").notice()).isEqualTo("Paid costs 5 gold.");
        gold[0] = 5;
        gold[1] = 1;
        assertThat(progress.buy(ANA, "test:extras", "paid").isSuccess())
                .as("nothing without the charge")
                .isFalse();
        gold[1] = 0;
        assertThat(more.view().detail().facts()).contains("Damage 8", "Have: 5 gold");
        assertThat(more.act("buy").notice()).isEqualTo("Bought Paid.");
        assertThat(gold[0]).as("the price was paid").isZero();

        assertThat(progress.buy(ANA, "test:extras", "secret").error().code()).isEqualTo("Skills.UnknownNode");
        progress.reveal(ANA, "test:extras", "secret");
        assertThat(more.view().nodes()).extracting(TreeSession.Node::id).contains("secret");
    }

    @Test
    void experienceBecomesLevelsThatPayPointsAndFireSignals() {
        LevelService levels = new LevelService(TestTables.fresh(), memory(Leveling.State.EMPTY), powers, progress);
        levels.configure(new Leveling(3, 100, 2, 3, 1));
        levels.reward("kill", 60);
        progress.onSignal(levels::onSignal);
        progress.onSignal((player, signal, amount) -> signals.add(signal + " x" + amount));

        progress.signal(ANA, "kill", 1);
        assertThat(levels.of(ANA)).isEqualTo(new Leveling.State(1, 60, 0, Map.of()));

        // 100 for level 2, 200 for level 3: 60 + 300 = 360 reaches level 3, the last one, where experience stops.
        progress.signal(ANA, "kill", 5);

        assertThat(levels.of(ANA)).isEqualTo(new Leveling.State(3, 0, 6, Map.of()));
        assertThat(progress.skills(ANA).points()).isEqualTo(2);
        assertThat(signals).contains("level-up x2", "level:3 x1");
        assertThat(levels.addXp(ANA, 500).level()).isEqualTo(3);
    }

    @Test
    void aMilestonePaysAtItsLevelAndNotBefore() {
        LevelService levels = new LevelService(TestTables.fresh(), memory(Leveling.State.EMPTY), powers, progress);
        levels.configure(new Leveling(50, 10, 1, 2, 0));
        List<Contribution> gift = List.of(new TraitBonus("demo:aura", 1));
        levels.register(new Leveling.Milestone("demo:three", 3, java.util.Optional.empty(), gift));
        levels.load(ANA);
        levels.addXp(ANA, 10);
        assertThat(levels.of(ANA).level()).isEqualTo(2);
        assertThat(sources.get("milestones")).isEmpty();

        levels.addXp(ANA, 10);

        assertThat(levels.of(ANA).level()).isEqualTo(3);
        assertThat(sources.get("milestones")).isEqualTo(gift);
    }

    @Test
    void attributePointsBuyTraitBonusesAndRanksFollowTheLevel() {
        LevelService levels = new LevelService(TestTables.fresh(), memory(Leveling.State.EMPTY), powers, progress);
        levels.configure(new Leveling(50, 10, 1, 2, 0));
        levels.register(new Attribute(
                "demo:agility",
                "Agility",
                3,
                List.of(new Scaling("demo:speed", 1, 0.1), new Scaling("demo:dodge", 0, 2))));
        levels.register(new Rank("demo:e", "E", 1, List.of()));
        levels.register(new Rank("demo:d", "D", 3, List.of(new TraitBonus("demo:aura", 1))));

        levels.load(ANA);
        assertThat(sources.get("attributes")).as("no points, no bonus").isEmpty();
        assertThat(levels.rank(ANA).map(Rank::name)).contains("E");
        assertThat(levels.spend(ANA, "demo:agility", 1).error().code()).isEqualTo("Levels.NotEnoughPoints");
        levels.addXp(ANA, 20);

        assertThat(levels.rank(ANA).map(Rank::name)).contains("D");
        assertThat(sources.get("rank")).containsExactly(new TraitBonus("demo:aura", 1));
        assertThat(levels.spend(ANA, "demo:nope", 1).error().code()).isEqualTo("Levels.UnknownAttribute");
        assertThat(levels.spend(ANA, "demo:agility", 3).isSuccess()).isTrue();
        assertThat(sources.get("attributes"))
                .containsExactly(new TraitBonus("demo:speed", 1.3), new TraitBonus("demo:dodge", 6));
        assertThat(levels.spend(ANA, "demo:agility", 1).error().code()).isEqualTo("Levels.AttributeFull");
        assertThat(levels.of(ANA).points()).isEqualTo(1);
    }

    @Test
    void aChangedPerPointInAPackReachesTheTraits() {
        LevelService levels = new LevelService(TestTables.fresh(), memory(Leveling.State.EMPTY), powers, progress);
        levels.configure(new Leveling(50, 10, 1, 5, 0));
        var packs = new net.ofatech.helixcore.infrastructure.persistence.JsonPacks(
                (net.ofatech.helixcore.api.HelixCoreApi) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.api.HelixCoreApi.class},
                        (proxy, method, args) -> method.getName().equals("levels") ? levels : null));
        String pack = """
                {"attributes": [{"id": "demo:agility", "name": "Agility", "max": 5,
                  "scales": [{"trait": "demo:speed", "base": 1, "perPoint": %s}]}]}""";
        assertThat(packs.load("first.json", pack.formatted("0.1"))).isEmpty();
        levels.load(ANA);
        levels.addXp(ANA, 1000);
        assertThat(levels.spend(ANA, "demo:agility", 5).isSuccess()).isTrue();
        assertThat(sources.get("attributes")).containsExactly(new TraitBonus("demo:speed", 1.5));

        // As after an edit of the file and a restart: the same player, the same points.
        assertThat(packs.load("edited.json", pack.formatted("0.4"))).isEmpty();
        levels.load(ANA);

        assertThat(sources.get("attributes")).containsExactly(new TraitBonus("demo:speed", 3));
    }

    @Test
    void aPlayerHoldsOneOptionPerGroupAndOnlyOnesTheyUnlocked() {
        ChoiceService choices = new ChoiceService(
                TestTables.fresh(), memory(Choice.State.EMPTY), powers, (player, signal) -> signals.add(signal));
        choices.register(new Choice("class", "demo:mage", "Mage", true, List.of(new TraitBonus("demo:mana", 50))));
        choices.register(
                new Choice("class", "demo:necromancer", "Necromancer", false, List.of(new TraitBonus("demo:army", 1))));
        choices.register(new Choice("title", "demo:wolf-slayer", "Wolf Slayer", false, List.of()));

        assertThat(choices.choose(ANA, "demo:nope").error().code()).isEqualTo("Choice.Unknown");
        assertThat(choices.choose(ANA, "demo:necromancer").error().code()).isEqualTo("Choice.Locked");
        assertThat(choices.choose(ANA, "demo:mage").isSuccess()).isTrue();
        assertThat(sources.get("choice:class")).containsExactly(new TraitBonus("demo:mana", 50));

        choices.unlock(ANA, "demo:necromancer");
        choices.unlock(ANA, "demo:necromancer");
        choices.choose(ANA, "demo:necromancer");

        assertThat(sources.get("choice:class")).containsExactly(new TraitBonus("demo:army", 1));
        assertThat(choices.of(ANA).active()).containsExactly(Map.entry("class", "demo:necromancer"));
        assertThat(signals).containsExactly("choice:demo:mage", "unlock:demo:necromancer", "choice:demo:necromancer");

        choices.clear(ANA, "class");
        assertThat(sources.get("choice:class")).isEmpty();
        assertThat(choices.of(ANA).unlocked()).containsExactly("demo:necromancer");
    }

    @Test
    void theShopTakesThePriceOnceAndRefusesWhoCannotPay() {
        Resource gold = new Resource("gold", "Gold", 1000, 0).startingEmpty();
        assertThat(gold.amount(Resource.State.EMPTY, now)).isZero();
        Map<String, Double> purse = new HashMap<>(Map.of("gold", 70.0));
        List<List<Action>> ran = new ArrayList<>();
        List<String> underLock = new ArrayList<>();
        ShopService shop = new ShopService(
                TestTables.fresh(),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return purse.getOrDefault(resource, 0.0);
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        net.ofatech.helixcore.application.Locks.note(underLock, "spend");
                        if (purse.containsKey("refuses") || purse.getOrDefault(resource, 0.0) < amount) {
                            return false;
                        }
                        purse.merge(resource, -amount, Double::sum);
                        return true;
                    }
                },
                (player, actions) -> ran.add(actions),
                (player, signal) -> signals.add(signal));
        List<Action> potion = List.of(new Action.GiveItem("Potion", 1));
        shop.register(new Offer("demo:potion", "Potion", new Cost("gold", 50), potion));

        assertThat(shop.buy(ANA, "demo:nope").error().code()).isEqualTo("Shop.Unknown");
        assertThat(shop.buy(ANA, "demo:potion").isSuccess()).isTrue();
        assertThat(shop.buy(ANA, "demo:potion").error().code()).isEqualTo("Shop.CannotAfford");

        assertThat(purse).containsEntry("gold", 20.0);
        assertThat(ran).containsExactly(potion);

        purse.put("gold", 70.0);
        purse.put("refuses", 1.0);
        assertThat(shop.buy(ANA, "demo:potion").error().code()).isEqualTo("Shop.CannotAfford");
        assertThat(ran).as("nothing without the charge").containsExactly(potion);
        assertThat(signals).containsExactly("buy:demo:potion");

        List<String> log = new ArrayList<>();
        ShopService broken = new ShopService(
                TestTables.fresh(),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        purse.merge("paid", amount, Double::sum);
                        return true;
                    }
                },
                (player, actions) -> {
                    throw new IllegalStateException("the bag broke");
                },
                (player, signal) -> signals.add(signal));
        broken.log(log::add);
        broken.register(new Offer("demo:potion", "Potion", new Cost("gold", 50), potion));

        assertThat(broken.buy(ANA, "demo:potion").error().code()).isEqualTo("Shop.Failed");
        assertThat(purse).as("part may have been given, so nothing goes back").containsEntry("paid", 50.0);
        assertThat(log).singleElement().asString().contains(ANA.value().toString(), "demo:potion", "50.0", "gold");
        assertThat(underLock).isEmpty();
    }

    @Test
    void aRepeatingQuestComesByItselfAndStartsOverWithAPenaltyForTheUnfinished() {
        List<List<Action>> penalties = new ArrayList<>();
        List<Action> penalty = List.of(new Action.Damage(Action.Target.SELF, 0, 5));
        progress.register(new Quest("demo:daily", "Daily", List.of(new Quest.Task("push-up", 2)), 1, List.of()));
        progress.register(new Routine("demo:daily", Duration.ofHours(24), penalty));
        progress.onPenalty((player, actions) -> penalties.add(actions));
        progress.onSignal((player, signal, amount) -> signals.add(signal));
        progress.load(ANA);

        progress.tick();
        progress.signal(ANA, "push-up", 2);
        assertThat(progress.claim(ANA, "demo:daily").isSuccess()).isTrue();

        now = now.plus(Duration.ofHours(23));
        progress.tick();
        assertThat(progress.quests(ANA).claimed()).contains("demo:daily");

        // A day after it was given: it starts over, and a finished one costs nothing.
        now = now.plus(Duration.ofHours(1));
        progress.tick();
        assertThat(progress.quests(ANA).claimed()).isEmpty();
        assertThat(penalties).isEmpty();
        progress.signal(ANA, "push-up", 1);

        now = now.plus(Duration.ofHours(24));
        progress.tick();

        assertThat(penalties).containsExactly(penalty);
        assertThat(signals).contains("quest:demo:daily", "quest-failed:demo:daily");
        assertThat(progress.quests(ANA).progress().get("demo:daily")).isEmpty();
    }

    @Test
    void aPartnerGivesToItsOwnerWhileOutCostsUpkeepAndLeavesWhenItCannotBePaid() {
        Map<String, Integer> out = new HashMap<>();
        List<String> orders = new ArrayList<>();
        Map<String, List<Contribution>> carried = new HashMap<>();
        double[] mana = {3, 0};
        List<String> told = new ArrayList<>();
        List<String> locked = new ArrayList<>();
        boolean[] loaded = {true};
        List<String> dismissed = new ArrayList<>();
        SummonService partners = new SummonService(
                TestTables.fresh(),
                new Summoner() {
                    @Override
                    public boolean spawn(PlayerId owner, Call call, java.util.function.BooleanSupplier wanted) {
                        out.merge(call.summonId(), 1, Integer::sum);
                        return true;
                    }

                    @Override
                    public int active(PlayerId owner, String summonId) {
                        return out.getOrDefault(summonId, 0);
                    }

                    @Override
                    public java.util.List<Out> out(PlayerId owner, String summonId) {
                        return java.util.Collections.nCopies(
                                out.getOrDefault(summonId, 0), new Out(java.util.UUID.randomUUID(), null, loaded[0]));
                    }

                    @Override
                    public void dismiss(PlayerId owner, java.util.UUID body) {
                        net.ofatech.helixcore.application.Locks.note(locked, "dismiss");
                        dismissed.add(owner.value().toString());
                    }

                    @Override
                    public void dismiss(PlayerId owner) {
                        net.ofatech.helixcore.application.Locks.note(locked, "dismiss all");
                        out.clear();
                    }

                    @Override
                    public void bind(String summonId, double leash, double sharedDamage) {
                        orders.add("bind " + summonId + " " + leash + " " + sharedDamage);
                    }

                    @Override
                    public void passive(PlayerId owner, boolean passive) {
                        net.ofatech.helixcore.application.Locks.note(locked, "passive");
                        orders.add("passive " + passive);
                    }

                    @Override
                    public void recall(PlayerId owner) {
                        net.ofatech.helixcore.application.Locks.note(locked, "recall");
                        orders.add("recall");
                    }
                },
                memory(Summon.State.EMPTY),
                (player, signal) -> {},
                Clock.systemUTC());
        partners.bonds(
                (net.ofatech.helixcore.api.PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.api.PowersApi.class},
                        (proxy, method, args) -> {
                            if (method.getName().equals("set")) {
                                @SuppressWarnings("unchecked")
                                List<Contribution> gives = (List<Contribution>) args[2];
                                net.ofatech.helixcore.application.Locks.note(locked, "powers");
                                carried.put((String) args[1], gives);
                            }
                            return null;
                        }),
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return mana[0];
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        if (mana.length > 1 && mana[1] > 0) {
                            return false;
                        }
                        mana[0] -= amount;
                        return true;
                    }
                },
                (player, title, body) -> {
                    net.ofatech.helixcore.application.Locks.note(locked, "notice");
                    told.add(title + ": " + body);
                });
        Contribution gift = new Contribution.TraitBonus("spell-power", 0.2);
        partners.register(new Summon("cat", "Black Cat", "Cat", Optional.empty(), 1)
                .withBond(new Summon.Bond(
                        List.of(gift),
                        Optional.of(new net.ofatech.helixcore.domain.model.ability.Cost("mana", 2)),
                        24,
                        0)));
        assertThat(orders).containsExactly("bind cat 24.0 0.0");

        partners.joined(ANA);
        partners.give(ANA, "cat");
        partners.tick((player, work) -> work.run());
        assertThat(carried).as("nothing while it is not out").isEmpty();

        partners.call(ANA, "cat");
        partners.tick((player, work) -> work.run());
        assertThat(carried.get("partner:cat")).containsExactly(gift);
        assertThat(mana[0]).as("upkeep paid").isEqualTo(1);

        mana[0] = 10;
        mana[1] = 1;
        partners.tick((player, work) -> work.run());
        assertThat(out).as("the charge was refused").isEmpty();
        mana[0] = 3;
        mana[1] = 0;
        partners.call(ANA, "cat");
        partners.tick((player, work) -> work.run());
        told.clear();

        partners.order(ANA, Summon.Order.PASSIVE);
        partners.order(ANA, Summon.Order.RECALL);
        partners.order(ANA, Summon.Order.ASSIST);
        assertThat(orders).endsWith("passive true", "recall", "passive false");

        partners.tick((player, work) -> work.run());
        assertThat(out).as("it left: the upkeep could not be paid").isEmpty();
        assertThat(carried.get("partner:cat")).isEmpty();
        assertThat(told).containsExactly("Black Cat: You cannot keep it at your side any longer.");

        // Its body is somewhere not loaded: calling it sends that one away first.
        out.put("cat", 1);
        loaded[0] = false;
        mana[0] = 10;
        partners.call(ANA, "cat");
        assertThat(dismissed).hasSize(1);
        assertThat(locked).isEmpty();
    }

    @Test
    void aSummonIsCapturedFromAFreshKillOwnedUpToItsMaximumAndCalledOnceEach() {
        Map<String, Integer> out = new HashMap<>();
        SummonService summons = new SummonService(
                TestTables.fresh(),
                new Summoner() {
                    @Override
                    public boolean spawn(PlayerId owner, Call call, java.util.function.BooleanSupplier wanted) {
                        out.merge(call.summonId(), 1, Integer::sum);
                        return true;
                    }

                    @Override
                    public int active(PlayerId owner, String summonId) {
                        return out.getOrDefault(summonId, 0);
                    }

                    @Override
                    public java.util.List<Out> out(PlayerId owner, String summonId) {
                        return java.util.Collections.nCopies(
                                out.getOrDefault(summonId, 0), new Out(java.util.UUID.randomUUID(), null, true));
                    }

                    @Override
                    public void dismiss(PlayerId owner, java.util.UUID body) {}

                    @Override
                    public void dismiss(PlayerId owner) {
                        out.clear();
                    }
                },
                memory(Summon.State.EMPTY),
                (player, signal) -> {
                    signals.add(signal);
                    again.run();
                },
                clock);
        summons.register(new Summon("demo:shadow-wolf", "Shadow Wolf", "Wolf", Optional.of("Wolf"), 2));

        summons.joined(ANA);

        assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");
        summons.onSignal(ANA, "kill:Sheep");
        assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");
        summons.onSignal(ANA, "kill:Wolf");
        now = now.plusSeconds(31);
        assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");

        summons.onSignal(ANA, "kill:Wolf");
        // A second capture that arrives while the first is being told finds the kill used.
        again = () -> {
            again = () -> {};
            assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");
        };
        assertThat(summons.captureRecent(ANA).isSuccess()).isTrue();
        assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");
        assertThat(summons.give(ANA, "demo:shadow-wolf").isSuccess()).isTrue();
        assertThat(summons.give(ANA, "demo:shadow-wolf").error().code()).isEqualTo("Summon.Full");
        assertThat(summons.owned(ANA)).containsExactly(Map.entry("demo:shadow-wolf", 2));
        assertThat(signals).containsExactly("capture:demo:shadow-wolf", "capture:demo:shadow-wolf");

        assertThat(summons.call(ANA, "demo:nope").error().code()).isEqualTo("Summon.Unknown");
        assertThat(summons.call(ANA, "demo:shadow-wolf").isSuccess()).isTrue();
        assertThat(summons.call(ANA, "demo:shadow-wolf").isSuccess()).isTrue();
        assertThat(summons.call(ANA, "demo:shadow-wolf").error().code()).isEqualTo("Summon.NotOwned");
        summons.dismiss(ANA);
        assertThat(summons.call(ANA, "demo:shadow-wolf").isSuccess()).isTrue();
    }

    @Test
    void aSecondPurchaseWaitsForTheFirstAndAnotherPlayerDoesNot() {
        List<String> answers = new ArrayList<>();
        ShopService[] shop = new ShopService[1];
        PlayerId other = PlayerId.of(java.util.UUID.randomUUID());
        shop[0] = new ShopService(
                TestTables.fresh(),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        if (answers.isEmpty() && player.equals(ANA)) {
                            var again = shop[0].buy(ANA, "demo:potion");
                            answers.add(
                                    again.isSuccess() ? "bought" : again.error().code());
                            answers.add(shop[0].buy(other, "demo:potion").isSuccess() ? "bought" : "refused");
                        }
                        return true;
                    }
                },
                (player, actions) -> {},
                (player, signal) -> {});
        shop[0].register(new Offer("demo:potion", "Potion", new Cost("gold", 50), List.of()));

        assertThat(shop[0].buy(ANA, "demo:potion").isSuccess()).isTrue();

        assertThat(answers).containsExactly("Shop.Busy", "bought");
        assertThat(shop[0].buy(ANA, "demo:potion").isSuccess()).as("free again").isTrue();
    }

    @Test
    void aShopSummonThatWasRefusedGivesThePriceBack() {
        Map<String, Double> purse = new HashMap<>(Map.of("gold", 70.0));
        ShopService shop = new ShopService(
                TestTables.fresh(),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return purse.get(resource);
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        purse.merge(resource, -amount, Double::sum);
                        return true;
                    }
                },
                (player, actions) ->
                        net.ofatech.helixcore.application.Purchase.take().giveBack(),
                (player, signal) -> {});
        shop.register(new Offer("demo:wolf", "Wolf", new Cost("gold", 50), List.of(new Action.Summon("wolf"))));

        assertThat(shop.buy(ANA, "demo:wolf").isSuccess()).isTrue();

        assertThat(purse).containsEntry("gold", 70.0);
    }

    @Test
    void theShopListsItsOffersByIdOrder() {
        ShopService shop = new ShopService(TestTables.fresh(), null, (player, actions) -> {}, (player, signal) -> {});
        Offer late = new Offer("demo:b", "B", new Cost("gold", 1), List.of(new Action.GiveItem("B", 1)));
        Offer early = new Offer("demo:a", "A", new Cost("gold", 1), List.of(new Action.GiveItem("A", 1)));
        shop.register(late);
        shop.register(early);

        assertThat(shop.offers()).containsExactly(early, late);
    }
}
