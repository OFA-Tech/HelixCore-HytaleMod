package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.TribesApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.application.group.WarRules;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.Standing;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.infrastructure.persistence.JsonCampStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CampTiesTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(1, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(2, 2));

    private GroupService groups;
    private String clan;
    private final Map<UUID, Camp> files = new LinkedHashMap<>();
    private final Map<PlayerId, Integer> berries = new ConcurrentHashMap<>();
    private boolean cannotSave;
    private final Map<PlayerId, Integer> wood = new ConcurrentHashMap<>();
    private int woodRoom = 1000;
    private int limit = 200;
    private CyclicBarrier bothPay;

    private final CampStore store = new CampStore() {
        @Override
        public synchronized List<Camp> load() {
            return List.copyOf(files.values());
        }

        @Override
        public synchronized boolean save(Camp camp) {
            if (!cannotSave) {
                files.put(camp.id(), camp);
            }
            return !cannotSave;
        }

        @Override
        public synchronized boolean delete(UUID id) {
            return files.remove(id) != null;
        }
    };

    private final Object lock = new Object();
    private final List<String> logged = new java.util.ArrayList<>();
    private final CampRules rules = new CampRules((message, error) -> logged.add(message));
    private CampTies ties;

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(
                TestTables.fresh(),
                groupSave = new MemoryGroupStore(),
                powers,
                (center, others, radius) -> Set.of(),
                Clock.systemUTC());
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 2, true, Map.of()));
        List.of(ANA, BO).forEach(groups::load);
        clan = groups.create(ANA, "clan", "Ana Clan").value().id();
        berries.put(ANA, 50);
        berries.put(BO, 50);
        ties = ties(store, (id, action) -> {
            synchronized (lock) {
                return Optional.ofNullable(files.get(id)).map(action);
            }
        });
    }

    private CampTies ties(CampStore camps, BiFunction<UUID, Function<Camp, Text>, Optional<Text>> change) {
        InvocationHandler bag = (proxy, method, args) -> {
            PlayerId who = (PlayerId) args[0];
            if (method.getName().equals("take")) {
                if (bothPay != null) {
                    bothPay.await(5, TimeUnit.SECONDS);
                }
                int count = (int) args[2];
                if (berries.getOrDefault(who, 0) < count) {
                    return false;
                }
                berries.merge(who, -count, Integer::sum);
                return true;
            }
            if (method.getName().equals("takeAll")) {
                for (Object item : (List<?>) args[1]) {
                    wood.merge(who, -((ItemCost) item).count(), Integer::sum);
                }
                return true;
            }
            List<Object> left = new java.util.ArrayList<>();
            for (Object item : (List<?>) args[1]) {
                ItemCost cost = (ItemCost) item;
                if (!cost.itemId().endsWith("_Trunk")) {
                    berries.merge(who, cost.count(), Integer::sum);
                } else if (wood.getOrDefault(who, 0) + cost.count() <= woodRoom) {
                    wood.merge(who, cost.count(), Integer::sum);
                } else {
                    left.add(cost);
                }
            }
            return left;
        };
        PlayerItems items = (PlayerItems)
                Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {PlayerItems.class}, bag);
        return new CampTies(
                change,
                camps,
                groups,
                items,
                (group, more) -> more <= limit,
                () -> 1,
                rules,
                () -> now,
                (message, error) -> {});
    }

    private static Camp campAt(int x) {
        Camp camp = Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot("default", x, 64, 0));
        return camp.settled(
                List.of(
                        new Member(UUID.randomUUID(), "chief", Duration.ZERO, Duration.ZERO, 0),
                        new Member(UUID.randomUUID(), "worker", Duration.ZERO, Duration.ZERO, 0)),
                List.of());
    }

    private Camp camp(int x) {
        Camp camp = campAt(x);
        files.put(camp.id(), camp);
        return camp;
    }

    private static Optional<Home.Spot> at(int x) {
        return Optional.of(new Home.Spot("default", x, 64, 0));
    }

    private Camp.Tie tie(Camp camp) {
        return files.get(camp.id()).tie();
    }

    private static String said(Text text) {
        return text.fallbackText();
    }

    private static final PlayerId DEE = PlayerId.of(new UUID(4, 4));

    private MemoryGroupStore groupSave;

    private Camp camp(int x, int z, String world, Camp.State state) {
        Camp camp = Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(world, x, 64, z))
                .settled(List.of(new Member(UUID.randomUUID(), "chief", Duration.ZERO, Duration.ZERO, 0)), List.of())
                .in(state);
        files.put(camp.id(), camp);
        return camp;
    }

    private Camp befriended() {
        Camp camp = camp(0);
        ties.befriend(ANA, at(0));
        return files.get(camp.id());
    }

    private List<UUID> near(PlayerId player, Camp camp) {
        return ties.neighbours(player, camp).stream()
                .map(one -> one.camp().id())
                .toList();
    }

    private void warring(int hours) {
        groups.wars(new WarRules() {
            @Override
            public boolean allowed() {
                return true;
            }

            @Override
            public int warningHours() {
                return hours;
            }

            @Override
            public int declaredAtOnce() {
                return 0;
            }
        });
    }

    private String stranger() {
        groups.load(DEE);
        return groups.create(DEE, "clan", "Dee Clan").value().id();
    }

    private List<String> cardLines(PlayerId player, Camp camp) {
        return ties.lines(player, camp).stream().map(Text::fallbackText).toList();
    }

    @Test
    void onlyMembersSeeTheNeighboursAndNotAfterLeavingOrParting() {
        Camp camp = befriended();
        Camp other = camp(100, 0, "default", Camp.State.RUNNING);
        groups.invite(ANA, clan, BO);
        groups.accept(BO, clan);
        assertThat(near(BO, camp)).containsExactly(other.id());
        assertThat(ties.neighbours(BO, camp.id())).hasSize(1);
        assertThat(ties.neighbours(BO, UUID.randomUUID())).isEmpty();

        assertThat(groups.leave(BO, clan).isSuccess()).isTrue();
        assertThat(near(BO, camp)).isEmpty();
        assertThat(near(ANA, camp)).containsExactly(other.id());

        ties.part(ANA, camp.id());
        // The card that was open hands over the camp it was drawn for.
        assertThat(near(ANA, files.get(camp.id()))).isEmpty();
    }

    @Test
    void theNearestFourWithinRangeInTheSameWorldAreListed() {
        Camp camp = befriended();
        assertThat(near(ANA, camp)).isEmpty();
        camp(401, 0, "default", Camp.State.RUNNING);
        camp(50, 0, "nether", Camp.State.RUNNING);
        camp(60, 0, "default", Camp.State.REMOVING);
        camp(70, 0, "default", Camp.State.FOUNDING);
        assertThat(near(ANA, camp)).isEmpty();

        Camp edge = camp(400, 0, "default", Camp.State.RUNNING);
        assertThat(near(ANA, camp)).containsExactly(edge.id());
        Camp stopped = camp(0, -90, "default", Camp.State.STOPPED);
        Camp a = camp(200, 0, "default", Camp.State.RUNNING);
        Camp b = camp(0, 300, "default", Camp.State.RUNNING);
        Camp c = camp(-350, 0, "default", Camp.State.RUNNING);
        assertThat(near(ANA, camp)).containsExactly(stopped.id(), a.id(), b.id(), c.id());
    }

    @Test
    void anOutsiderIsToldOfWarAndAllianceAndNothingElse() {
        Camp camp = befriended();
        String dees = stranger();
        assertThat(cardLines(DEE, camp)).containsExactly("Befriended by Ana Clan.");

        warring(2);
        assertThat(groups.war(DEE, dees, clan).isSuccess()).isTrue();
        assertThat(ties.lines(DEE, camp).get(1).key()).contains("helixcore.tribe.stance_war_soon");
        assertThat(ties.lines(DEE, camp).get(1).params())
                .containsEntry("hours", "2")
                .containsEntry("minutes", "0");
    }

    @Test
    void theTimeToTheFightIsRoundedUpToWholeMinutesThenSplit() {
        long[][] cases = {{1, 0, 1}, {3599, 1, 0}, {3600, 1, 0}, {3601, 1, 1}, {7199, 2, 0}};
        for (long[] one : cases) {
            assertThat(CampTies.timeToFight(one[0]).params())
                    .as("%d seconds", one[0])
                    .containsEntry("hours", "" + one[1])
                    .containsEntry("minutes", "" + one[2]);
        }
    }

    @Test
    void aNeighbourWhoseStandingIsNotKnownIsLeftOutBeforeTheLimit() {
        Camp camp = befriended();
        String dees = stranger();
        Camp hidden = camp(50, 0, "default", Camp.State.RUNNING);
        files.put(hidden.id(), hidden.tied(new Camp.Tie(dees, DEE.value(), 0)));
        List<UUID> others = java.util.stream.IntStream.of(100, 150, 200, 250)
                .mapToObj(at -> camp(at, 0, "default", Camp.State.RUNNING).id())
                .toList();

        groupSave.heldBack.add(dees);

        assertThat(near(ANA, camp)).containsExactlyElementsOf(others);
    }

    @Test
    void aRunningWarIsSaidAndMarksTheNeighbour() {
        warring(0);
        Camp camp = befriended();
        String dees = stranger();
        Camp other = camp(100, 0, "default", Camp.State.RUNNING);
        files.put(other.id(), other.tied(new Camp.Tie(dees, DEE.value(), 0)));
        assertThat(ties.neighbours(ANA, camp))
                .extracting(TribesApi.Neighbour::standing)
                .containsExactly(Standing.Kind.NEUTRAL);

        groups.war(DEE, dees, clan);

        assertThat(cardLines(DEE, camp)).contains("At war with your group.");
        assertThat(ties.neighbours(ANA, camp))
                .extracting(TribesApi.Neighbour::standing)
                .containsExactly(Standing.Kind.WAR);
    }

    @Test
    void anAllyIsSaidAndMarksTheNeighbour() {
        Camp camp = befriended();
        String dees = stranger();
        Camp other = camp(100, 0, "default", Camp.State.RUNNING);
        files.put(other.id(), other.tied(new Camp.Tie(dees, DEE.value(), 0)));
        assertThat(groups.offer(ANA, clan, dees, Relation.Kind.ALLY).isSuccess())
                .isTrue();
        assertThat(groups.offer(DEE, dees, clan, Relation.Kind.ALLY).isSuccess())
                .isTrue();

        assertThat(cardLines(DEE, camp)).contains("Allied with your group.");
        assertThat(ties.neighbours(ANA, camp))
                .extracting(TribesApi.Neighbour::standing)
                .containsExactly(Standing.Kind.ALLY);
    }

    @Test
    void unreadableGroupsSayNothingOfStandingOrNeighbours() {
        warring(0);
        Camp camp = befriended();
        String dees = stranger();
        camp(100, 0, "default", Camp.State.RUNNING);
        groups.war(DEE, dees, clan);

        groupSave.warsUnread = true;
        assertThat(near(ANA, camp)).isEmpty();
        assertThat(cardLines(DEE, camp)).containsExactly("Befriended by Ana Clan.");

        groupSave.warsUnread = false;
        groupSave.heldBack.add(clan);
        assertThat(near(ANA, camp)).isEmpty();
        assertThat(cardLines(DEE, camp)).containsExactly("Befriended by Ana Clan.");
    }

    @Test
    void aHolderInTheCampPaysTwentyBerriesIntoItsStore() {
        Camp camp = camp(0);

        assertThat(said(ties.befriend(ANA, at(5)))).isEqualTo("Your group has befriended this camp.");

        assertThat(tie(camp).group()).isEqualTo(clan);
        assertThat(tie(camp).by()).isEqualTo(ANA.value());
        assertThat(files.get(camp.id()).store()).containsValue(20);
        assertThat(berries.get(ANA)).isEqualTo(30);
    }

    @Test
    void everyRefusalTakesNothingAndTiesNothing() {
        Camp camp = camp(0);
        assertThat(said(ties.befriend(BO, at(0)))).isEqualTo("You are in no group.");
        groups.invite(ANA, clan, BO);
        assertThat(groups.accept(BO, clan).isSuccess()).isTrue();
        assertThat(said(ties.befriend(BO, at(0)))).isEqualTo("Your rank in your group may not do this.");
        assertThat(said(ties.part(BO, at(0)))).isEqualTo("Your rank in your group may not do this.");
        assertThat(said(ties.befriend(ANA, at(40)))).isEqualTo("You are not standing in a camp.");
        limit = 1;
        assertThat(said(ties.befriend(ANA, at(0)))).isEqualTo("Your group has no room for that many creatures.");
        limit = 200;
        files.put(camp.id(), camp.settled(List.of(), List.of()));
        assertThat(said(ties.befriend(ANA, at(0)))).isEqualTo("That camp is not there to change.");
        files.put(camp.id(), camp);
        berries.put(ANA, 19);
        assertThat(said(ties.befriend(ANA, at(0)))).contains("berries");

        assertThat(tie(camp)).isNull();
        assertThat(berries).containsEntry(ANA, 19).containsEntry(BO, 50);
    }

    // Says yes the given number of times, then no.
    private List<Integer> ruleAllowing(int times) {
        List<Integer> berriesWhenAsked = new java.util.ArrayList<>();
        rules.add(new CampRule() {
            @Override
            public boolean mayTie(Camp camp, String group, PlayerId player) {
                berriesWhenAsked.add(berries.get(player));
                return berriesWhenAsked.size() <= times;
            }
        });
        return berriesWhenAsked;
    }

    @Test
    void aModsRuleIsAskedBeforeTheBerriesAreTakenAndAgainInsideTheChange() {
        camp(0);
        List<Integer> asked = ruleAllowing(2);

        ties.befriend(ANA, at(0));

        assertThat(asked).containsExactly(50, 30);
    }

    @Test
    void aModsRuleThatRefusesBeforehandTakesNothing() {
        Camp camp = camp(0);
        List<Integer> asked = ruleAllowing(0);

        assertThat(said(ties.befriend(ANA, at(0)))).isEqualTo("Another mod does not allow that.");
        assertThat(asked).containsExactly(50);
        assertThat(tie(camp)).isNull();
        assertThat(berries.get(ANA)).isEqualTo(50);
    }

    @Test
    void aModsRuleThatRefusesInsideTheChangeGivesTheBerriesBack() {
        Camp camp = camp(0);
        ruleAllowing(1);

        assertThat(said(ties.befriend(ANA, at(0)))).isEqualTo("Another mod does not allow that.");
        assertThat(tie(camp)).isNull();
        assertThat(berries.get(ANA)).isEqualTo(50);
    }

    @Test
    void aModsRuleThatThrowsRefusesAndIsLoggedOnce() {
        Camp camp = camp(0);
        rules.add(new CampRule() {
            @Override
            public boolean mayTie(Camp camp, String group, PlayerId player) {
                throw new IllegalStateException("broken");
            }
        });

        ties.befriend(ANA, at(0));
        ties.befriend(ANA, at(0));

        assertThat(tie(camp)).isNull();
        assertThat(berries.get(ANA)).isEqualTo(50);
        assertThat(logged).hasSize(1);
    }

    @Test
    void anotherModBefriendsAndPartsByCampWithoutAnyoneStandingThere() {
        Camp camp = camp(500);

        assertThat(ties.befriend(ANA, camp.id())).isTrue();
        assertThat(ties.of(clan)).extracting(Camp::id).containsExactly(camp.id());
        assertThat(ties.befriend(ANA, camp.id())).isFalse();
        assertThat(ties.befriend(BO, camp.id())).isFalse();
        assertThat(ties.part(BO, camp.id())).isFalse();
        assertThat(ties.part(ANA, camp.id())).isTrue();
        assertThat(ties.part(ANA, camp.id())).isFalse();
        assertThat(ties.of(clan)).isEmpty();
        assertThat(berries).containsEntry(ANA, 30).containsEntry(BO, 50);
    }

    @Test
    void aDisbandedGroupHasNoCampsEvenBeforeTheSweep() {
        camp(0);
        ties.befriend(ANA, at(0));

        assertThat(groups.disband(ANA, clan).isSuccess()).isTrue();

        assertThat(ties.of(clan)).isEmpty();
    }

    // Main cannot be built without a server, so its wiring is read as text.
    @Test
    void mainWiresTheCleanUpAndBothLimits() throws java.io.IOException {
        assertThat(java.nio.file.Files.readString(Path.of("src/main/java/net/ofatech/helixcore/Main.java"))
                        .replaceAll("\\s+", ""))
                .contains("guarded(\"campties\",ties::sweep)")
                .contains("summons.campMembers(group->campFiles.tiedMembers(group,kinds::has))")
                .contains("driver.groupRoom(group->summons.room(group,1))")
                .contains("driver.towns(camp->rules.towns()&&mods.mayBecomeTown(camp))")
                .contains("\"hx-tribe-befriend\"", "\"hx-tribe-part\"", "\"hx-tribe-untie\"");
    }

    @Test
    void aTieThatCannotBeSavedGivesTheBerriesBack() {
        Camp camp = camp(0);
        cannotSave = true;

        assertThat(said(ties.befriend(ANA, at(0)))).isEqualTo("That could not be saved; try again.");

        assertThat(tie(camp)).isNull();
        assertThat(berries.get(ANA)).isEqualTo(50);
    }

    @Test
    void twoHoldersAtTheSameMomentMakeOneTieAndOnePayment() {
        Camp camp = camp(0);
        String other = groups.create(BO, "clan", "Bo Clan").value().id();
        bothPay = new CyclicBarrier(2);

        CompletableFuture<Text> first = CompletableFuture.supplyAsync(() -> ties.befriend(ANA, at(0)));
        CompletableFuture<Text> second = CompletableFuture.supplyAsync(() -> ties.befriend(BO, at(0)));
        first.join();
        second.join();

        assertThat(tie(camp).group()).isIn(clan, other);
        assertThat(berries.get(ANA) + berries.get(BO)).isEqualTo(80);
        assertThat(files.get(camp.id()).store()).containsValue(20);
    }

    @Test
    void oneCampPerGroupAndOnePerPayingPlayerUntilTheTieEnds() {
        Camp one = camp(0);
        camp(100);
        ties.befriend(ANA, at(0));

        assertThat(said(ties.befriend(ANA, at(100)))).isEqualTo("Your group has as many befriended camps as it may.");
        String second = groups.create(ANA, "clan", "Second").value().id();
        assertThat(groups.select(ANA, second).isSuccess()).isTrue();
        assertThat(said(ties.befriend(ANA, at(100)))).isEqualTo("You have befriended a camp already.");
        assertThat(said(ties.befriend(ANA, at(0)))).isEqualTo("A group has befriended that camp already.");
        assertThat(berries.get(ANA)).isEqualTo(30);

        assertThat(groups.select(ANA, clan).isSuccess()).isTrue();
        assertThat(said(ties.part(ANA, at(0)))).isEqualTo("Your group and the camp have parted.");
        assertThat(tie(one)).isNull();
        assertThat(said(ties.befriend(ANA, at(100)))).isEqualTo("Your group has befriended this camp.");
    }

    @Test
    void anotherGroupCanNeitherPartNorTakeATiedCamp() {
        Camp camp = camp(0);
        ties.befriend(ANA, at(0));
        groups.create(BO, "clan", "Bo Clan");

        assertThat(said(ties.part(BO, at(0)))).isEqualTo("Your group has befriended no camp.");
        assertThat(said(ties.befriend(BO, at(0)))).isEqualTo("A group has befriended that camp already.");
        assertThat(tie(camp).group()).isEqualTo(clan);
        assertThat(berries.get(BO)).isEqualTo(50);
    }

    @Test
    void aDisbandedGroupsTieIsClearedAfterARestartWithNoLandLoaded(@TempDir Path folder) {
        TestSaves saves = new TestSaves();
        CampStore before = files(folder, saves);
        before.save(campAt(0));
        ties(before, changing(before)).befriend(ANA, at(0));
        assertThat(files(folder, saves).load().getFirst().tie()).isNotNull();
        JsonCampStore counted = (JsonCampStore) files(folder, saves);
        counted.load();
        assertThat(counted.tiedMembers(clan, kind -> true)).isEqualTo(2);
        assertThat(counted.tiedMembers(clan, kind -> false))
                .as("a kind whose mod is missing")
                .isZero();
        ties(before, changing(before)).sweep();
        assertThat(files(folder, saves).load().getFirst().tie())
                .as("a live group keeps it")
                .isNotNull();

        assertThat(groups.disband(ANA, clan).isSuccess()).isTrue();
        CampStore restarted = files(folder, saves);
        ties(restarted, changing(restarted)).sweep();

        assertThat(files(folder, saves).load().getFirst().tie()).isNull();
    }

    @Test
    void theTieOfACampBeingRemovedUsesUpNoLimit() {
        Camp one = camp(0);
        camp(100);
        ties.befriend(ANA, at(0));
        files.put(one.id(), files.get(one.id()).in(Camp.State.REMOVING));

        assertThat(said(ties.befriend(ANA, at(100)))).isEqualTo("Your group has befriended this camp.");
    }

    @Test
    void aTieOfAnEndedGroupNoLongerUsesUpThePlayersOneCamp() {
        camp(0);
        Camp two = camp(100);
        ties.befriend(ANA, at(0));
        groups.disband(ANA, clan);
        groups.create(ANA, "clan", "Again");

        ties.befriend(ANA, at(100));

        assertThat(tie(two)).isNotNull();
    }

    private static BiFunction<UUID, Function<Camp, Text>, Optional<Text>> changing(CampStore camps) {
        return (id, action) -> camps.load().stream()
                .filter(camp -> camp.id().equals(id))
                .findFirst()
                .map(action);
    }

    private static CampStore files(Path folder, TestSaves saves) {
        return new JsonCampStore(
                file -> saves.file(file, JsonCampStore.FORMAT), folder, (message, error) -> {}, Clock.systemUTC());
    }

    private static final String OAK = "Wood_Oak_Trunk";
    private static final String BIRCH = "Wood_Birch_Trunk";
    private static final String FOOD = net.ofatech.helixcore.domain.model.tribe.Bush.BERRY.food();

    private Camp stocked(Map<String, Integer> store) {
        Camp camp = befriended();
        files.put(camp.id(), camp.with(Map.of(FOOD, -20)).with(store));
        return files.get(camp.id());
    }

    private int held(Camp camp, String item) {
        return files.get(camp.id()).store().getOrDefault(item, 0);
    }

    @Test
    void theTiedGroupBuysTenTrunksForTenBerriesAndAHundredStay() {
        Camp camp = stocked(Map.of(OAK, 105, BIRCH, 7));

        assertThat(said(ties.buy(ANA, camp.id(), at(0)))).isEqualTo("You bought 10 wood.");

        assertThat(berries.get(ANA)).isEqualTo(20);
        assertThat(wood.get(ANA)).isEqualTo(10);
        assertThat(held(camp, FOOD)).isEqualTo(10);
        assertThat(held(camp, OAK) + held(camp, BIRCH)).isEqualTo(102);
    }

    @Test
    void everyRefusedSaleTakesNothing() {
        Camp camp = stocked(Map.of(OAK, 110));
        groups.invite(ANA, clan, BO);
        groups.accept(BO, clan);
        assertThat(said(ties.buy(BO, camp.id(), at(0)))).isEqualTo("Your rank in your group may not do this.");
        stranger();
        assertThat(said(ties.buy(DEE, camp.id(), at(0)))).isEqualTo("Your group has not befriended that camp.");
        assertThat(said(ties.buy(ANA, camp.id(), at(900)))).isEqualTo("You are not standing in a camp.");
        files.put(camp.id(), camp.in(Camp.State.STOPPED));
        assertThat(said(ties.buy(ANA, camp.id(), at(0)))).isEqualTo("The camp is not working now.");
        files.put(camp.id(), camp.with(Map.of(OAK, -1)));
        assertThat(said(ties.buy(ANA, camp.id(), at(0)))).isEqualTo("The camp has no wood to spare.");
        files.put(camp.id(), camp.with(Map.of(FOOD, 991)));
        assertThat(said(ties.buy(ANA, camp.id(), at(0)))).isEqualTo("The camp has no room for more berries.");
        files.put(camp.id(), camp);
        berries.put(ANA, 9);
        assertThat(said(ties.buy(ANA, camp.id(), at(0)))).isEqualTo("You need 10 berries.");

        assertThat(berries.get(ANA)).isEqualTo(9);
        assertThat(wood).isEmpty();
        assertThat(files.get(camp.id())).isEqualTo(camp);
    }

    @Test
    void aSaleThatCannotBeSavedGivesTheBerriesBack() {
        Camp camp = stocked(Map.of(OAK, 110));
        cannotSave = true;

        assertThat(said(ties.buy(ANA, camp.id(), at(0)))).isEqualTo("That could not be saved; try again.");

        assertThat(berries.get(ANA)).isEqualTo(30);
        assertThat(wood).isEmpty();
        assertThat(files.get(camp.id())).isEqualTo(camp);
    }

    @Test
    void twoBuyersAtTheSameMomentShareOneLot() throws Exception {
        Camp camp = stocked(Map.of(OAK, 110));
        ties.raids(raids());
        stands.put(ANA, at(0).orElseThrow());
        bothPay = new CyclicBarrier(2);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> ties.buyWood(ANA, camp.id()));
            var two = pool.submit(() -> ties.buyWood(ANA, camp.id()));
            assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder(true, false);
        }

        assertThat(berries.get(ANA)).isEqualTo(20);
        assertThat(wood.get(ANA)).isEqualTo(10);
        assertThat(held(camp, OAK)).isEqualTo(100);
    }

    @Test
    void woodThatDoesNotFitGoesBackWithItsBerries() {
        Camp camp = stocked(Map.of(OAK, 110));
        woodRoom = 4;

        assertThat(said(ties.buy(ANA, camp.id(), at(0))))
                .isEqualTo("You bought 4 wood; the rest did not fit, and its berries came back.");

        assertThat(berries.get(ANA)).isEqualTo(26);
        assertThat(wood.get(ANA)).isEqualTo(4);
        assertThat(held(camp, OAK)).isEqualTo(106);
        assertThat(held(camp, FOOD)).isEqualTo(4);
    }

    private boolean warOn = true;
    private boolean guarded;
    private boolean disk = true;
    private final java.util.Set<PlayerId> enemies = ConcurrentHashMap.newKeySet();
    private final Map<PlayerId, Home.Spot> stands = new ConcurrentHashMap<>();
    private final List<String> history = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    private Instant now = Instant.parse("2026-12-27T12:00:00Z");

    private CampTies.Raids raids() {
        return new CampTies.Raids(
                () -> warOn,
                (group, player) -> group.equals(clan) && enemies.contains(player),
                player -> Optional.ofNullable(stands.get(player)),
                (player, members) -> guarded,
                camp -> camp.state() == Camp.State.RUNNING,
                (player, camp) -> history.add(player.value() + " " + camp.id()));
    }

    private Camp raidable() {
        Camp camp = stocked(Map.of(OAK, 125));
        ties.raids(raids());
        enemies.add(DEE);
        stands.put(DEE, at(0).orElseThrow());
        return camp;
    }

    @Test
    void anEnemyInAnUnguardedCampTakesTenWoodOnceADayForAllRaiders() {
        Camp camp = raidable();

        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("You raided the camp and took 10 wood.");

        assertThat(wood.get(DEE)).isEqualTo(10);
        assertThat(held(camp, OAK)).isEqualTo(115);
        assertThat(history).containsExactly(DEE.value() + " " + camp.id());
        enemies.add(BO);
        stands.put(BO, at(0).orElseThrow());
        now = now.plus(Duration.ofHours(24)).minusSeconds(60);
        assertThat(said(ties.raid(BO, camp.id()))).isEqualTo("This camp was raided lately; try again in 0 h 1 min.");
        now = now.plusSeconds(60);
        assertThat(ties.raidCamp(BO, camp.id())).isTrue();
        assertThat(held(camp, OAK)).isEqualTo(105);
    }

    @Test
    void everyRefusedRaidSaysWhyAndTakesNothing() {
        Camp camp = raidable();
        warOn = false;
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("Camps cannot be raided on this server.");
        warOn = true;
        enemies.clear();
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("Your group is not at war with this camp's group.");
        enemies.add(DEE);
        stands.put(DEE, at(900).orElseThrow());
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("You are not standing in a camp.");
        stands.put(DEE, at(0).orElseThrow());
        guarded = true;
        assertThat(said(ties.raid(DEE, camp.id())))
                .isEqualTo("Its warriors are too close: none may be within 16 blocks.");
        guarded = false;
        files.put(camp.id(), camp.in(Camp.State.STOPPED));
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("The camp is not working now.");
        files.put(camp.id(), camp.with(Map.of(OAK, -16)));
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("The camp has no wood to spare.");
        files.put(camp.id(), camp.tied(null));
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("Your group is not at war with this camp's group.");
        Camp village = Camp.founded(camp.id(), Camp.VILLAGE, "trork", camp.centre())
                .with(Map.of(OAK, 500))
                .tied(camp.tie());
        files.put(camp.id(), village);
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("A village cannot be raided.");

        assertThat(wood).isEmpty();
        assertThat(history).isEmpty();
    }

    @Test
    void aRaidThatCannotBeSavedOrCarriedGivesNothingAndKeepsTheDay() {
        Camp camp = raidable();
        cannotSave = true;
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("That could not be saved; try again.");
        cannotSave = false;
        assertThat(wood).isEmpty();
        assertThat(files.get(camp.id())).isEqualTo(camp);

        woodRoom = 4;
        assertThat(said(ties.raid(DEE, camp.id()))).isEqualTo("You have no room for the wood; nothing was taken.");
        assertThat(wood.getOrDefault(DEE, 0)).isZero();
        assertThat(files.get(camp.id())).isEqualTo(camp);
        assertThat(history).isEmpty();

        woodRoom = 1000;
        assertThat(ties.raidCamp(DEE, camp.id())).isTrue();
    }

    @Test
    void twoRaidersAtTheSameMomentGetOneRaid() throws Exception {
        Camp camp = raidable();
        enemies.add(BO);
        stands.put(BO, at(0).orElseThrow());
        var both = new CyclicBarrier(2);
        var locked = new Object();
        CampTies racing = ties(store, (id, action) -> {
            synchronized (locked) {
                return Optional.ofNullable(files.get(id)).map(action);
            }
        });
        racing.raids(new CampTies.Raids(
                () -> true,
                (group, player) -> true,
                player -> Optional.of(at(0).orElseThrow()),
                (player, members) -> {
                    // Both have passed the first checks before either takes anything.
                    try {
                        both.await(5, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    return false;
                },
                c -> true,
                (player, raided) -> {}));
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> racing.raidCamp(DEE, camp.id()));
            var two = pool.submit(() -> racing.raidCamp(BO, camp.id()));
            assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(held(camp, OAK)).isEqualTo(115);
    }

    @Test
    void theDayOfARaidSurvivesARestart(@TempDir Path folder) {
        TestSaves saves = new TestSaves();
        Camp camp = raidable();
        files(folder, saves).save(camp);
        CampStore first = files(folder, saves);
        CampTies before = ties(first, changing(first));
        before.raids(raids());
        assertThat(before.raidCamp(DEE, camp.id())).isTrue();

        CampStore again = files(folder, saves);
        CampTies after = ties(again, changing(again));
        after.raids(raids());

        assertThat(said(after.raid(DEE, camp.id()))).startsWith("This camp was raided lately");
    }

    private Tribes facade(CampKinds kinds) {
        return new Tribes(kinds, null, null, null, null, rules, null, ties);
    }

    @Test
    void anotherModBuysAndRaidsThroughTheApi() {
        Camp camp = raidable();
        Tribes api = facade(new CampKinds());
        stands.put(ANA, at(0).orElseThrow());

        assertThat(api.buyWood(ANA, camp.id())).isTrue();
        assertThat(api.raid(DEE, camp.id())).isTrue();
        assertThat(held(camp, OAK)).isEqualTo(105);
    }

    @Test
    void aModBuysWoodOnlyForAPlayerStandingInTheCamp() {
        Camp camp = stocked(Map.of(OAK, 125));
        ties.raids(raids());

        assertThat(ties.buyWood(ANA, camp.id())).isFalse();
        stands.put(ANA, at(900).orElseThrow());
        assertThat(ties.buyWood(ANA, camp.id())).isFalse();

        assertThat(berries.get(ANA)).isEqualTo(30);
        assertThat(held(camp, OAK)).isEqualTo(125);
        stands.put(ANA, at(0).orElseThrow());
        assertThat(ties.buyWood(ANA, camp.id())).isTrue();
    }

    @Test
    void theApiTellsAMemberOfTheNeighboursAndTakesAModsRule() {
        Camp mine = camp(0);
        camp(100);
        Tribes api = facade(new CampKinds());
        var rule = api.rule(new net.ofatech.helixcore.domain.model.tribe.CampRule() {
            @Override
            public boolean mayTie(Camp camp, String group, PlayerId player) {
                return false;
            }
        });
        assertThat(api.befriend(ANA, mine.id())).isFalse();
        rule.close();
        assertThat(api.befriend(ANA, mine.id())).isTrue();
        assertThat(api.neighbours(ANA, mine.id())).hasSize(1);
    }
}
