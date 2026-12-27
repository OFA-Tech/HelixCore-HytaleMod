package net.ofatech.helixcore.application.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.creature.CreatureGearPowers;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.item.EquipmentService;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Waiting;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.item.ItemPower;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.ItemMover;
import net.ofatech.helixcore.infrastructure.persistence.JsonGroupStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonIndividualStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Give, take back and collect gear through the contracts' two-step move machinery. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class GearMovesTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));

    private static final Stored GOLD = new Stored("Gold", "{}");
    private static final Stored IRON = new Stored("Iron", "{}");
    private static final Stored GEM = new Stored("Gem", "{}");
    private static final Stored USELESS = new Stored("Lead", "{}");
    private static final Set<String> KEEPABLE = Set.of("Gold", "Iron", "Gem");

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final MemoryContractStore store = new MemoryContractStore();
    private final List<String> problems = new ArrayList<>();
    private final World world = new World();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private final java.time.Clock clock = new java.time.Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public java.time.ZoneId getZone() {
            return java.time.ZoneOffset.UTC;
        }

        @Override
        public java.time.Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    };
    private GroupService groups;
    private ContractService contracts;
    private JsonIndividualStore individuals;
    private GearMoves gear;
    private ItemTransfers transfers;
    private String ana;
    private boolean recordWritesFail;
    private boolean groupWritesFail;

    @BeforeEach
    void start() {
        restartServices();
    }

    private void restartServices() {
        restartServices(true);
    }

    private void restartServices(boolean makeClan) {
        world.restart();
        recordWritesFail = false;
        groupWritesFail = false;
        groups = groups(makeClan);
        store.refuses = false;
        store.failing = 0;
        contracts = new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> false);
        gear(true);
        individuals = individualStore();
        moving();
        gear = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (message, cause) -> problems.add(message),
                item -> KEEPABLE.contains(item.itemId()),
                id -> false,
                gearPowers());
        groups.openGearMove(group -> contracts.moves().stream()
                .filter(move -> move.creature() != null)
                .anyMatch(move -> individuals
                        .find(move.creature())
                        .map(Individual::group)
                        .filter(group::equals)
                        .isPresent()));
    }

    private static final UUID BODY = new UUID(9, 9);
    private List<Contribution> onBody = List.of();
    private CreatureGearPowers bodyPowers;

    private CreatureGearPowers gearPowers() {
        EquipmentService items = new EquipmentService(TestTables.fresh(), null, null, null);
        items.register(new ItemPower(
                GOLD.itemId(), ItemPower.Where.HELD, List.of(new Contribution.TraitBonus("helixcore:guard", 1))));
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if ("set".equals(method.getName())) {
                        @SuppressWarnings("unchecked")
                        List<Contribution> gives = (List<Contribution>) args[2];
                        onBody = gives;
                    }
                    return null;
                });
        ContractService current = contracts;
        JsonIndividualStore records = individuals;
        bodyPowers = new CreatureGearPowers(
                items,
                powers,
                (message, cause) -> problems.add(message),
                id -> current.givingGear(
                        id, records.find(id).map(Individual::gear).orElse(List.of())),
                () -> true);
        return bodyPowers;
    }

    @Test
    void aGivenItemGivesItsPowerOnceTheMoveIsDone() {
        UUID rex = pet();
        bodyPowers.bodyAppeared(BODY, rex);
        world.carries(1);
        recordWritesFail = true;
        gear.give(ANA, rex, GOLD).join();
        assertThat(onBody).isEmpty();
        assertThat(contracts.saved().moves()).hasSize(1);
        restartServices(false); // the server comes back and the move is finished
        bodyPowers.bodyAppeared(BODY, rex);
        rejoin();
        assertThat(contracts.saved().moves()).isEmpty();
        assertThat(onBody).hasSize(1);
    }

    @Test
    void anItemBeingTakenBackGivesNothingWhileItsMoveIsOpen() {
        UUID rex = pet(GOLD);
        bodyPowers.bodyAppeared(BODY, rex);
        assertThat(onBody).hasSize(1);
        world.carries(0);
        recordWritesFail = true;
        gear.take(ANA, rex, GOLD).join();
        assertThat(contracts.saved().moves()).hasSize(1);
        assertThat(bag()).isEqualTo(1);
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(onBody).isEmpty();
        bodyPowers.bodyAppeared(BODY, rex); // reload, or the first load after a restart
        assertThat(onBody).isEmpty();
    }

    private void moving() {
        transfers = new ItemTransfers(contracts, world, Runnable::run, (message, cause) -> problems.add(message));
        contracts.movesWith(transfers);
    }

    // What the running game does after a restart, when the players come back.
    private void rejoin() {
        transfers.joined(ANA);
        transfers.joined(BO);
    }

    private void gear(boolean on) {
        contracts.rules(new ContractRules() {
            @Override
            public int offerDays() {
                return 7;
            }

            @Override
            public int openAtOnce() {
                return 10;
            }

            @Override
            public boolean items() {
                return true;
            }

            @Override
            public boolean gear() {
                return on;
            }
        });
    }

    private GroupService groups(boolean makeClan) {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService service =
                new GroupService(TestTables.fresh(), groupStore(), powers, (center, others, radius) -> Set.of(), clock);
        java.util.Map<Group.Permission, String> permissions = new java.util.HashMap<>();
        permissions.put(Group.Permission.CREATURES, "officer");
        service.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "officer", "chief"), false, true, 0, 3, true, permissions));
        if (!makeClan) {
            return service;
        }
        List.of(ANA, BO, CY).forEach(service::load);
        ana = service.create(ANA, "clan", "Ana Clan").value().id();
        service.invite(ANA, ana, BO);
        service.accept(BO, ana);
        service.invite(ANA, ana, CY);
        service.accept(CY, ana);
        return service;
    }

    private JsonGroupStore groupStore() {
        Path file = groupFile();
        return new JsonGroupStore(
                failable(saves.file(file, JsonGroupStore.FORMAT), () -> groupWritesFail),
                file,
                (message, error) -> problems.add(message));
    }

    private Path groupFile() {
        return folder.resolve("group-save").resolve("groups.json");
    }

    private JsonIndividualStore individualStore() {
        return new JsonIndividualStore(
                file -> failable(saves.file(file, JsonIndividualStore.FORMAT), () -> recordWritesFail),
                folder,
                (message, error) -> {});
    }

    private Save failable(Save real, java.util.function.BooleanSupplier refuses) {
        return (Save) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Save.class}, (proxy, method, args) -> {
                    if (refuses.getAsBoolean() && method.getName().equals("write")) {
                        return Result.failure(Error.failure("Test.DiskFull", "Disk full"));
                    }
                    return method.invoke(real, args);
                });
    }

    /** A pet owned by Ana, saved to disk. */
    private UUID pet(Stored... gear) {
        Individual rex = Individual.adopted(
                        UUID.randomUUID(),
                        ANA.value(),
                        "Wolf",
                        new Individual.Lived(1, CreatureMemory.EMPTY, false),
                        null,
                        "den")
                .withGear(List.of(gear));
        assertThat(individuals.save(rex)).isTrue();
        return rex.id();
    }

    /** A group creature: Ana's clan owns it; the chief and officer ranks may keep its gear. */
    private UUID groupPet(Stored... gear) {
        Individual rex = Individual.adopted(
                        UUID.randomUUID(),
                        null,
                        "Wolf",
                        new Individual.Lived(1, CreatureMemory.EMPTY, false),
                        null,
                        "den")
                .as("Wolf")
                .heldBy(ana, ANA.value())
                .withGear(List.of(gear));
        assertThat(individuals.save(rex)).isTrue();
        return rex.id();
    }

    private List<Stored> gearOf(UUID creature) {
        return individuals.find(creature).map(Individual::gear).orElse(List.of());
    }

    private int bag() {
        return world.bag();
    }

    private boolean moved(CompletableFuture<Result<Boolean>> result) {
        return result.join().value();
    }

    @Test
    void aGivenItemMovesFromTheBagToTheRecord() {
        UUID rex = pet();
        world.carries(1);
        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(bag()).isZero();
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aTakenItemMovesFromTheRecordToTheBag() {
        UUID rex = pet(GOLD);
        world.carries(0);
        assertThat(moved(gear.take(ANA, rex, GOLD))).isTrue();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void collectingFromAnEndedRecordMovesItsGearToTheBagAndDeletesTheFile() {
        UUID rex = pet(GOLD, IRON);
        assertThat(individuals.delete(rex)).isTrue();
        Path file = folder.resolve(rex + ".json");
        assertThat(Files.exists(file)).isTrue();

        assertThat(gear.collect(ANA, rex).join().value()).isEqualTo(2);
        assertThat(bag()).isEqualTo(2);
        assertThat(Files.exists(file)).isFalse();
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void theEndedRecordIsDeletedOnlyAfterItsLastItemIsCollectedAndSaved() {
        UUID rex = pet(GOLD, IRON);
        assertThat(individuals.delete(rex)).isTrue();
        world.room = 1;
        assertThat(gear.collect(ANA, rex).join().value()).isEqualTo(1);
        assertThat(bag()).isEqualTo(1);
        assertThat(gearOf(rex)).containsExactly(IRON);
        assertThat(Files.exists(folder.resolve(rex + ".json"))).isTrue();

        world.room = 1000;
        assertThat(gear.collect(ANA, rex).join().value()).isEqualTo(1);
        assertThat(gearOf(rex)).isEmpty();
        assertThat(Files.exists(folder.resolve(rex + ".json"))).isFalse();
    }

    @Test
    void atMostThreeGearItemsAndAnOpenHandInCountsTowardThem() {
        UUID rex = pet(IRON, GEM);
        world.carries(1);

        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue(); // third item
        assertThat(gearOf(rex)).hasSize(3);
        world.carries(1);
        world.itemId(ANA, "Iron");
        assertThat(gear.give(ANA, rex, IRON).join().error().code()).isEqualTo("Gear.AtLimit");
    }

    @Test
    void twoIdenticalItemsGivenAreBothKept() {
        UUID rex = pet();
        world.carries(ANA, 2);
        world.itemId(ANA, "Gold");
        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue();
        world.carries(ANA, 1);
        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD, GOLD);
    }

    @Test
    void twoMembersCannotTakeTheSameSingleItem() throws Exception {
        UUID rex = groupPet(GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue(); // Bo becomes chief too
        world.carries(ANA, 1);
        world.itemId(ANA, "Gold");
        world.carries(BO, 1);
        world.itemId(BO, "Gold");

        // Ana starts taking the item and pauses before the bag changes.
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        CompletableFuture<Result<Boolean>> anaTakes = gear.take(ANA, rex, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);

        // Bo tries to take the same item while Ana's move is open: refused.
        var boTakesNow = gear.take(BO, rex, GOLD);
        assertThat(boTakesNow).isDone();
        Result<Boolean> boTakes = boTakesNow.join();
        assertThat(boTakes.isSuccess()).isFalse();
        assertThat(boTakes.error().code()).isEqualTo("Gear.NotHeld");

        // Ana's move completes.
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);
        assertThat(moved(anaTakes)).isTrue();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(world.bagOf(BO)).isEqualTo(1); // Bo still has his item
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void twoMembersCannotCollectTheSameEndedRecord() throws Exception {
        UUID rex = groupPet(GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue(); // Bo becomes chief too
        assertThat(individuals.delete(rex)).isTrue();
        world.carries(ANA, 0);
        world.itemId(ANA, "Gold");
        world.carries(BO, 0);
        world.itemId(BO, "Gold");

        // Ana starts collecting and pauses before the bag changes.
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        CompletableFuture<Result<Integer>> anaCollects = gear.collect(ANA, rex);
        assertThat(contracts.saved().moves()).hasSize(1);

        // Bo tries to collect the same ended record while Ana's move is open.
        var boCollectsNow = gear.collect(BO, rex);
        assertThat(boCollectsNow).isDone();
        Result<Integer> boCollects = boCollectsNow.join();
        assertThat(boCollects.isSuccess()).isFalse();
        assertThat(boCollects.error().code()).isEqualTo("Gear.NotHeld");

        // Ana's collection completes.
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);
        assertThat(anaCollects.join().value()).isEqualTo(1);
        assertThat(world.bagOf(ANA)).isEqualTo(1);
        assertThat(gearOf(rex)).isEmpty();
        assertThat(Files.exists(folder.resolve(rex + ".json"))).isFalse();
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void atMostThreeGearItemsAcrossTwoMembersGivingToOneCreatureAtOnce() throws Exception {
        UUID rex = pet(GOLD, IRON);
        world.carries(ANA, 1);
        world.itemId(ANA, "Gem");
        world.carries(BO, 1);
        world.itemId(BO, "Gem");
        ExecutorService threads = Executors.newFixedThreadPool(2);
        GearMoves two = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                threads,
                (message, cause) -> problems.add(message),
                item -> KEEPABLE.contains(item.itemId()),
                id -> false,
                null);

        CompletableFuture<Result<Boolean>> first = two.give(ANA, rex, GEM);
        CompletableFuture<Result<Boolean>> second = two.give(BO, rex, GEM);
        Result<Boolean> firstResult = first.join();
        Result<Boolean> secondResult = second.join();
        threads.shutdown();

        // Exactly one of the two hand-ins completes: two open hand-ins would make four.
        boolean firstMoved = firstResult.isSuccess() && firstResult.value();
        boolean secondMoved = secondResult.isSuccess() && secondResult.value();
        assertThat(firstMoved ^ secondMoved).isTrue();
        assertThat(gearOf(rex)).hasSize(3);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void refusedAnEmptyHand() {
        UUID rex = pet();
        world.carries(0);
        assertThat(gear.give(ANA, rex, GOLD).join().error().code()).isEqualTo("Contract.NothingHeld");
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void refusedAnUnknownCreature() {
        world.carries(1);
        assertThat(gear.give(ANA, UUID.randomUUID(), GOLD).join().error().code())
                .isEqualTo("Gear.UnknownCreature");
    }

    @Test
    void refusedANotYourCreature() {
        UUID rex = pet();
        world.carries(1);
        assertThat(gear.give(BO, rex, GOLD).join().error().code()).isEqualTo("Gear.NotYourCreature");
    }

    @Test
    void refusedAnItemThatGivesNothingWhenCarried() {
        UUID rex = pet();
        world.carries(1);
        assertThat(gear.give(ANA, rex, USELESS).join().error().code()).isEqualTo("Gear.GivesNothing");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void fromAStackExactlyOneItemMovesAndOfIdenticalItemsExactlyOneIsTakenBack() {
        UUID rex = pet();
        world.carries(ANA, 5);
        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue();
        assertThat(bag()).isEqualTo(4);
        assertThat(gearOf(rex)).containsExactly(GOLD);

        world.carries(ANA, 4);
        assertThat(moved(gear.take(ANA, rex, GOLD))).isTrue();
        assertThat(bag()).isEqualTo(5);
        assertThat(gearOf(rex)).isEmpty();
    }

    @Test
    void aFullBagKeepsTheItemInTheRecord() {
        UUID rex = pet(GOLD);
        world.room = 0;
        assertThat(moved(gear.take(ANA, rex, GOLD))).isFalse();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(bag()).isZero();
    }

    @Test
    void aFullBagOnCollectKeepsTheItemsInTheRecord() {
        UUID rex = pet(GOLD, IRON);
        assertThat(individuals.delete(rex)).isTrue();
        world.room = 1;
        assertThat(gear.collect(ANA, rex).join().value()).isEqualTo(1);
        assertThat(gearOf(rex)).containsExactly(IRON);
        assertThat(bag()).isEqualTo(1);
    }

    @Test
    void whoMayGiveTheGroupLeaderAndACreaturesRankButNobodyElse() {
        UUID rex = groupPet();
        world.carries(1);
        world.itemId(ANA, "Gold");
        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue(); // Ana is the clan's chief

        world.carries(BO, 1);
        world.itemId(BO, "Iron");
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue(); // Bo becomes officer, gains CREATURES
        assertThat(moved(gear.give(BO, rex, IRON))).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD, IRON);

        // Cy is a member without CREATURES
        world.carries(1);
        world.itemId(CY, "Gold");
        assertThat(gear.give(CY, rex, GOLD).join().error().code()).isEqualTo("Group.NoPermission");
    }

    @Test
    void aCreatureWithNoOwnerAndNoGroupCanNeverBeGivenGear() {
        Individual wild = Individual.adopted(
                UUID.randomUUID(), null, "Wolf", new Individual.Lived(1, CreatureMemory.EMPTY, false), null, "den");
        assertThat(individuals.save(wild)).isTrue();
        assertThat(gear.give(ANA, wild.id(), GOLD).join().error().code()).isEqualTo("Gear.NoOwner");
    }

    @Test
    void aRightLostAfterABeganMoveNeitherLosesNorDoublesTheItem() throws Exception {
        UUID rex = groupPet();
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue(); // Bo may keep gear

        world.carries(BO, 1);
        world.itemId(BO, "Gold");
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        CompletableFuture<Result<Boolean>> inFlight = gear.give(BO, rex, GOLD);
        // Bo loses the CREATURES rank while the move is open
        assertThat(groups.promote(ANA, BO, false).isSuccess()).isTrue();
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);
        assertThat(moved(inFlight)).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(world.bagOf(BO)).isEqualTo(0);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    // ---- crash recovery: rebuild the services from files, exactly one copy ----

    @Test
    void afterTheNumberIsTakenExactlyOneCopy() {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_READING_THE_HAND; // move begun, hand not read, bag not changed
        world.held = new CompletableFuture<>(); // the take never answers (crash)
        gear.give(ANA, rex, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        // Rebuild the services from files without touching the world: a server stop.
        groups = groups(true);
        contracts = new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> false);
        individuals = individualStore();
        moving();
        gear = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (message, cause) -> problems.add(message),
                item -> KEEPABLE.contains(item.itemId()),
                id -> false,
                null);
        rejoin();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void afterTheMoveIsWrittenExactlyOneCopy() {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_RECORD; // move written, take paused before the bag changes
        gear.give(ANA, rex, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        restartServices();
        rejoin();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void afterTheBagChangedExactlyOneCopy() {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_BAG; // bag changed, player save not done
        gear.give(ANA, rex, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        restartServices();
        rejoin();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1); // file state: still in the bag
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void afterOnlyThePlayerFileWasSavedExactlyOneCopy() {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_PLAYERS_FILE; // player file saved, answer held back
        gear.give(ANA, rex, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        restartServices();
        rejoin();
        assertThat(gearOf(rex)).containsExactly(GOLD); // moved to the record
        assertThat(bag()).isZero();
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aFailedSaveKeepsTheMoveOpenAndRecordsNothingTwice() {
        UUID rex = pet();
        world.carries(1);
        world.savesFail = true; // the player save after the bag changed fails
        Result<Boolean> gave = gear.give(ANA, rex, GOLD).join();
        assertThat(gave.isSuccess()).isFalse();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(0); // the item left the bag but was not saved
        assertThat(contracts.saved().moves()).hasSize(1); // the move stays open
        world.savesFail = false;

        restartServices();
        rejoin();
        // the file still says the item is in the bag, so the move settles as not moved
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aDamagedRecordFileIsNeverWrittenOrDeletedAndRecordsNothing() throws Exception {
        UUID rex = pet();
        world.carries(1);
        Path file = folder.resolve(rex + ".json");
        Files.writeString(file, "{ not valid json ");
        individuals = individualStore(); // the damaged file cannot be read
        moving();
        gear = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (message, cause) -> problems.add(message),
                item -> KEEPABLE.contains(item.itemId()),
                id -> false,
                null);

        assertThat(gear.give(ANA, rex, GOLD).join().isSuccess()).isFalse();
        assertThat(gearOf(rex)).isEmpty(); // damaged record never written
        assertThat(Files.exists(file)).isFalse(); // moved aside
        Path broken = Files.list(folder)
                .filter(p -> p.getFileName().toString().startsWith(rex + ".json.broken-"))
                .findFirst()
                .orElseThrow();
        assertThat(Files.readString(broken)).isEqualTo("{ not valid json "); // unchanged
        assertThat(contracts.saved().moves()).isEmpty(); // no move begun for an unreadable creature
    }

    @Test
    void aHandInSavedInTheRecordWhoseMoveStayedOpenIsNotDoubled() {
        UUID rex = pet(GOLD);
        world.carries(1);
        world.beforeAnswer = () -> store.refuses = true; // the move cannot be closed
        assertThat(gear.give(ANA, rex, GOLD).join().isSuccess()).isFalse();
        assertThat(gearOf(rex)).containsExactly(GOLD, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        world.beforeAnswer = () -> {};

        restartServices();
        rejoin();
        assertThat(gearOf(rex)).containsExactly(GOLD, GOLD);
        assertThat(bag()).isZero();
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aTakeSavedInTheRecordWhoseMoveStayedOpenRemovesOnlyOne() {
        UUID rex = pet(GOLD, GOLD);
        world.carries(0);
        world.beforeAnswer = () -> store.refuses = true;
        assertThat(gear.take(ANA, rex, GOLD).join().isSuccess()).isFalse();
        world.beforeAnswer = () -> {};

        restartServices();
        rejoin();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aRecordThatCannotBeWrittenKeepsTheMoveOpenUntilItCan() {
        UUID rex = pet();
        world.carries(1);
        recordWritesFail = true;
        assertThat(gear.give(ANA, rex, GOLD).join().isSuccess()).isFalse();
        assertThat(contracts.saved().moves()).hasSize(1);

        restartServices();
        rejoin();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(bag()).isZero();
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aMoveThatCannotBeWrittenChangesNothing() {
        UUID rex = pet();
        world.carries(1);
        store.refuses = true;
        assertThat(gear.give(ANA, rex, GOLD).join().isSuccess()).isFalse();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aRecordDamagedWhileAMoveIsOpenIsLeftAloneAndTheMoveStaysOpen() throws Exception {
        UUID rex = pet();
        world.carries(1);
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        CompletableFuture<Result<Boolean>> gave = gear.give(ANA, rex, GOLD);
        Files.writeString(folder.resolve(rex + ".json"), "{ not valid json ");
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);

        assertThat(gave.join().isSuccess()).isFalse();
        assertThat(contracts.saved().moves()).hasSize(1);
        try (var files = Files.list(folder)) {
            assertThat(files.filter(Files::isRegularFile).map(file -> {
                        try {
                            return Files.readString(file);
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    }))
                    .containsExactly("{ not valid json ");
        }
    }

    @Test
    void aRecordThatEndsWhileAnItemIsOnItsWayKeepsItForCollecting() {
        UUID rex = pet();
        world.carries(1);
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        CompletableFuture<Result<Boolean>> gave = gear.give(ANA, rex, GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);

        assertThat(moved(gave)).isTrue();
        assertThat(contracts.saved().moves()).isEmpty();
        assertThat(gear.collect(ANA, rex).join().value()).isEqualTo(1);
        assertThat(bag()).isEqualTo(1);
        assertThat(Files.exists(folder.resolve(rex + ".json"))).isFalse();
    }

    @Test
    void anEndedRecordKeptForAnItemThatNeverArrivedIsDeleted() {
        UUID rex = pet();
        world.carries(1);
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        CompletableFuture<Result<Boolean>> gave = gear.give(ANA, rex, GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        world.online = false; // the take does not happen
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);

        assertThat(moved(gave)).isFalse();
        assertThat(Files.exists(folder.resolve(rex + ".json"))).isFalse();
    }

    @Test
    void anEmptyEndedRecordLeftBehindIsDeletedByCollect() throws Exception {
        UUID rex = pet(GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        Path file = folder.resolve(rex + ".json");
        String left = Files.readString(file);
        String empty = left.replaceAll("\\\\?\"gear\\\\?\":\\[\\{.*?\\}\\],?", "");
        assertThat(empty).isNotEqualTo(left);
        Files.writeString(file, empty);
        restartServices();

        assertThat(gear.collect(ANA, rex).join().error().code()).isEqualTo("Gear.NothingToCollect");
        assertThat(Files.exists(file)).isFalse();
    }

    @Test
    void anEndedRecordCannotBeGivenGear() {
        UUID rex = pet(IRON);
        assertThat(individuals.delete(rex)).isTrue();
        world.carries(1);
        assertThat(gear.give(ANA, rex, GOLD).join().error().code()).isEqualTo("Gear.UnknownCreature");
        assertThat(gearOf(rex)).containsExactly(IRON);
        assertThat(bag()).isEqualTo(1);
    }

    @Test
    void aRecordThatEndsWhileTheHandIsReadIsNotGivenGear() {
        UUID rex = pet(IRON);
        world.carries(1);
        world.afterReading = () -> assertThat(individuals.delete(rex)).isTrue();
        assertThat(gear.give(ANA, rex, GOLD).join().error().code()).isEqualTo("Gear.UnknownCreature");
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aCreatureThatDiedAfterThePageWasDrawnIsNotGivenAnItemButGivesItsGearBack() {
        UUID rex = pet(IRON);
        world.carries(1);
        die(rex);

        refusedAsDead(gear.give(ANA, rex, GOLD).join());
        refusedAsDead(gear.giveHeld(ANA, rex).join());
        assertThat(gearOf(rex)).containsExactly(IRON);
        assertThat(bag()).isEqualTo(1);

        assertThat(gear.take(ANA, rex, IRON).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(2);
        assertThat(individuals.find(rex).orElseThrow().diedAt()).isNotNull();
    }

    @Test
    void aCreatureThatDiesWhileTheHandIsReadIsNotGivenTheItem() {
        UUID rex = pet();
        world.carries(1);
        world.afterReading = () -> die(rex);

        refusedAsDead(gear.give(ANA, rex, GOLD).join());
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void aCreatureThatDiesWhileTheMoveIsWrittenTakesNothingFromTheBag() {
        UUID rex = pet();
        world.carries(1);
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            die(rex);
        };

        refusedAsDead(gear.give(ANA, rex, GOLD).join());
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    private static void refusedAsDead(Result<Boolean> given) {
        assertThat(given.isSuccess()).isFalse();
        assertThat(given.error().code()).isEqualTo("Gear.Dead");
    }

    private void die(UUID creature) {
        individuals.save(individuals.find(creature).orElseThrow().died(now));
    }

    @Test
    void theLimitCountsAnItemThatArrivedWhileTheHandWasRead() {
        UUID rex = groupPet(IRON, GEM);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        world.carries(ANA, 1);
        world.carries(BO, 1);
        world.afterReading = () -> assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue();

        assertThat(gear.give(BO, rex, GOLD).join().error().code()).isEqualTo("Gear.AtLimit");
        assertThat(gearOf(rex)).hasSize(3);
        assertThat(world.bagOf(BO)).isEqualTo(1);
    }

    @Test
    void anItemWhoseModIsGoneStaysInTheRecordAndBlocksNothing() {
        Stored gone = new Stored("gone:Ring", "{}");
        UUID rex = pet(gone, GOLD);
        world.carries(0);
        assertThat(moved(gear.take(ANA, rex, gone))).isFalse();
        assertThat(moved(gear.take(ANA, rex, GOLD))).isTrue();
        restartServices();
        assertThat(gearOf(rex)).containsExactly(gone);

        world.carries(1);
        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue();
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(gear.collect(ANA, rex).join().value()).isEqualTo(1);
        restartServices();
        assertThat(gearOf(rex)).containsExactly(gone);
        assertThat(Files.exists(folder.resolve(rex + ".json"))).isTrue();
    }

    @Test
    void aRecordDeletedWhileTheMoveIsBeingWrittenTakesNothingFromTheBag() {
        UUID rex = pet();
        world.carries(1);
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            assertThat(individuals.delete(rex)).isTrue();
        };

        assertThat(gear.give(ANA, rex, GOLD).join().error().code()).isEqualTo("Gear.UnknownCreature");
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void collectingWithNoRoomAtAllTakesNothing() {
        UUID rex = pet(GOLD, IRON);
        assertThat(individuals.delete(rex)).isTrue();
        world.room = 0;

        assertThat(gear.collect(ANA, rex).join().value()).isZero();
        assertThat(gearOf(rex)).containsExactly(GOLD, IRON);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void onlyTheOwnerMayCollectAnEndedCreature() {
        UUID rex = pet(GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(gear.collectable(ANA)).containsExactly(rex);
        assertThat(gear.collectable(BO)).isEmpty();
        assertThat(gear.collectable(CY)).isEmpty();
    }

    @Test
    void afterDisbandOnlyTheLastLeaderCollects() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        assertThat(groups.disband(ANA).isSuccess()).isTrue();
        assertThat(gear.collectable(ANA)).containsExactly(rex);
        assertThat(gear.collectable(BO)).isEmpty();
        assertThat(gear.collectable(CY)).isEmpty();
    }

    @Test
    void anEndedCreatureWhoseGearWasCollectedIsNotListed() {
        UUID rex = pet(GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(gear.collect(ANA, rex).join().value()).isEqualTo(1);
        assertThat(gear.collectable(ANA)).isEmpty();
    }

    @Test
    void anUnreadableEndedFileIsSkippedWithoutHidingTheOthers() throws Exception {
        UUID rex = pet(GOLD);
        UUID fox = pet(IRON);
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(individuals.delete(fox)).isTrue();
        Files.writeString(folder.resolve(rex + ".json"), "{ not valid json ");

        assertThat(gear.collectable(ANA)).containsExactly(fox);
    }

    @Test
    void theListIsStillRightAfterAReload() {
        UUID rex = pet(GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(gear.collectable(ANA)).containsExactly(rex);
        restartServices(false);
        individuals.load();
        assertThat(gear.collectable(ANA)).containsExactly(rex);
    }

    @Test
    void onlyTheLastLeaderCollectsAfterDisband() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        assertThat(groups.disband(ANA).isSuccess()).isTrue();

        assertThat(gear.collect(BO, rex).join().isSuccess()).isFalse();
        assertThat(gear.collect(CY, rex).join().isSuccess()).isFalse();
        assertThat(world.bagOf(BO)).isZero();
        assertThat(world.bagOf(CY)).isZero();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(1);
        assertThat(Files.exists(folder.resolve(rex + ".json"))).isFalse();
    }

    @Test
    void theLastLeaderCollectsLaterWhenNobodyWasOnlineAtDisband() {
        UUID rex = releasedGroupPet(GOLD);
        List.of(ANA, BO, CY).forEach(groups::forget);
        world.online = false;
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);

        groups.load(ANA);
        world.online = true;
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(1);
    }

    @Test
    void theLastMemberWhoLeavesCollects() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.leave(BO, ana).isSuccess()).isTrue();
        assertThat(groups.leave(CY, ana).isSuccess()).isTrue();
        assertThat(groups.leave(ANA, ana).isSuccess()).isTrue();
        assertThat(groups.gone(ana)).isTrue();

        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(1);
    }

    @Test
    void aTransferRightBeforeDisbandGivesGearToTheNewLeader() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(individuals.find(rex).orElseThrow().heir()).isEqualTo(ANA.value());
        assertThat(groups.transfer(ANA, ana, BO).isSuccess()).isTrue();
        assertThat(groups.disband(BO, ana).isSuccess()).isTrue();

        assertThat(gear.collect(ANA, rex).join().isSuccess()).isFalse();
        assertThat(gear.collect(BO, rex).join().isSuccess()).isTrue();
        assertThat(world.bagOf(BO)).isEqualTo(1);
        assertThat(bag()).isZero();
    }

    @Test
    void collectionSurvivesRestartAndContractsForgettingTheLastOwner() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        groups.forgetOwners(Set.of(ana));
        assertThat(groups.lastOwner(ana)).isEmpty();
        assertThat(groups.create(BO, "clan", "Another Clan").isSuccess()).isTrue();
        restartServices(false);

        assertThat(groups.gone(ana)).isTrue();
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(1);
    }

    @Test
    void gearFromTwoReleasedCreaturesCanBeCollectedAndTheLivingRecordIsUntouched() {
        UUID rex = releasedGroupPet(GOLD);
        UUID fox = releasedGroupPet(IRON);
        UUID living = groupPet(GEM);
        Individual before = individuals.find(living).orElseThrow();
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();

        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
        assertThat(gear.collect(ANA, fox).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(2);
        assertThat(individuals.find(living)).contains(before);
        assertThat(gear.collect(ANA, living).join().isSuccess()).isFalse();
        assertThat(gear.take(ANA, living, GEM).join().isSuccess()).isFalse();
    }

    @Test
    void aFailedGroupWriteKeepsGearInPlaceUntilDisbandIsSaved() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        groupWritesFail = true;
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        assertThat(groups.gone(ana)).isFalse();
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isFalse();
        assertThat(gear.collect(BO, rex).join().isSuccess()).isFalse();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(groupStore().load().groups()).extracting(Group::id).contains(ana);

        groupWritesFail = false;
        assertThat(groups.flush(java.time.Duration.ofSeconds(2))).isTrue();
        assertThat(groups.gone(ana)).isTrue();
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(1);
        assertThat(world.bagOf(BO)).isZero();
    }

    @Test
    void upgradingOldGroupsPreservesTheirContentsAndDoesNotGuessAnOrphansLeader() throws Exception {
        var existing = individuals
                .find(groupPet(GOLD))
                .orElseThrow()
                .heldBy("f0dea1d0-7c00-434a-b69b-ec2e159a5c1e", ANA.value());
        assertThat(individuals.save(existing)).isTrue();
        assertThat(individuals.delete(existing.id())).isTrue();
        Path file = groupFile();
        try (var fixture = getClass().getResourceAsStream("/groups-format-3.json")) {
            Files.copy(fixture, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        var old = groupStore().load();
        assertThat(old.groups()).extracting(Group::id).containsExactly("g1", "g2", "g3");
        assertThat(old.groups().getFirst().hidden()).containsExactly(CY.value());
        assertThat(old.relations()).extracting(relation -> relation.id()).containsExactly("g1|g3|8");
        assertThat(old.waiting()).isEqualTo(Map.of(CY.value(), new Waiting(Set.of("g1|g3|8"), 700)));
        assertThat(old.factions()).extracting(faction -> faction.id()).containsExactly("faction:p");
        groupStore().save(old);
        assertThat(groupStore().load()).isEqualTo(old);
        restartServices(false);

        assertThat(groups.gone(existing.group())).isTrue();
        for (PlayerId player : List.of(ANA, BO, CY)) {
            assertThat(gear.collect(player, existing.id()).join().isSuccess()).isFalse();
            assertThat(world.bagOf(player)).isZero();
        }
        assertThat(gearOf(existing.id())).containsExactly(GOLD);
        assertThat(Files.readString(file)).contains("\"saveVersion\": 4");
        Save legacyReader = new TestSaves()
                .file(
                        file,
                        SaveFormat.version(3)
                                .upgrade(0, data -> data)
                                .upgrade(1, data -> data)
                                .upgrade(2, data -> data));
        assertThat(legacyReader.read()).isEmpty();
        assertThat(legacyReader.state()).isEqualTo(Save.State.NEWER);
    }

    @Test
    void aSavedLeaderCannotCollectIfTheGroupIsNotCertainlyGone() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        Save file = saves.file(groupFile(), JsonGroupStore.FORMAT);
        String intact = file.read().orElseThrow();
        String damaged = intact.replace("\"groups\":[]", "\"groups\":[{\"id\":\"" + ana + "\"}]");
        assertThat(damaged).isNotEqualTo(intact);
        assertThat(file.write(damaged).isSuccess()).isTrue();
        restartServices(false);

        assertThat(groups.gone(ana)).isFalse();
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isFalse();
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void theSameLeaderCollectingTwiceAtOnceGetsOneCopy() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        var first = gear.collect(ANA, rex);
        assertThat(first.isDone()).isFalse();
        var second = gear.collect(ANA, rex);
        assertThat(second.isDone()).isTrue();
        assertThat(second.join().error().code()).isEqualTo("Gear.NothingToCollect");
        assertThat(gearOf(rex)).containsExactly(GOLD);

        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);
        assertThat(first.join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(1);
    }

    @Test
    void theLastLeaderCanTryAgainAfterMakingRoomInTheBag() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        world.room = 0;
        Result<Integer> first = gear.collect(ANA, rex).join();
        assertThat(first.isSuccess()).isTrue();
        assertThat(first.value()).isZero();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(contracts.moves()).isEmpty();

        world.room = 1;
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(1);
    }

    @Test
    void anOpenCollectionStillBlocksDisbandEvenWhenTheCreatureWasReleased() {
        UUID rex = releasedGroupPet(GOLD);
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        var collection = gear.collect(ANA, rex);
        assertThat(groups.disband(ANA, ana).isSuccess()).isFalse();
        assertThat(groups.find(ana)).isPresent();
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);
        assertThat(collection.join().isSuccess()).isTrue();
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
    }

    @Test
    void nobodyCanCollectFromAReleasedCreatureOfNobody() {
        UUID rex = UUID.randomUUID();
        assertThat(individuals.save(
                        Individual.adopted(rex, null, "Wolf", null, null, "den").withGear(List.of(GOLD))))
                .isTrue();
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isFalse();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(bag()).isZero();
    }

    @Test
    void anUnwrittenGroupEndNeverPaysOutEvenIfItsGroupWasNeverOnDisk() {
        groupWritesFail = true;
        ana = groups.create(ANA, "clan", "Unwritten Clan").value().id();
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isFalse();
        assertThat(gearOf(rex)).containsExactly(GOLD);

        groupWritesFail = false;
        assertThat(groups.flush(java.time.Duration.ofSeconds(2))).isTrue();
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
        assertThat(bag()).isEqualTo(1);
    }

    @Test
    void anOfficersCollectionIsRefusedIfDisbandWinsTheRaceToSave() {
        UUID rex = releasedGroupPet(GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        };

        assertThat(gear.collect(BO, rex).join().isSuccess()).isFalse();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(world.bagOf(BO)).isZero();
        assertThat(contracts.moves()).isEmpty();
        assertThat(gear.collect(ANA, rex).join().isSuccess()).isTrue();
    }

    private UUID releasedGroupPet(Stored item) {
        UUID creature = groupPet(item);
        assertThat(individuals.delete(creature)).isTrue();
        return creature;
    }

    @Test
    void aPlayerWithAMoveStillOpenStartsNoOther() {
        UUID rex = pet();
        world.carries(2);
        world.stop = World.Stop.AFTER_THE_BAG;
        gear.give(ANA, rex, GOLD);
        world.stop = World.Stop.NOWHERE;
        GearMoves again = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (message, cause) -> {},
                item -> true,
                id -> false,
                null);

        assertThat(again.give(ANA, pet(), GOLD).join().error().code()).isEqualTo("Gear.Moving");
        assertThat(contracts.saved().moves()).hasSize(1);
    }

    @Test
    void anOpenHandInHoldsItsPlaceUnderTheLimit() {
        UUID rex = groupPet(IRON, GEM);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        world.carries(ANA, 1);
        world.carries(BO, 1);
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        gear.give(ANA, rex, GOLD);
        world.stop = World.Stop.NOWHERE;

        assertThat(gear.give(BO, rex, GOLD).join().error().code()).isEqualTo("Gear.AtLimit");
        assertThat(world.bagOf(BO)).isEqualTo(1);
    }

    @Test
    void aRightLostWhileTheHandIsReadRefusesBeforeTheMoveBegins() {
        UUID rex = groupPet();
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        world.carries(BO, 1);
        world.afterReading =
                () -> assertThat(groups.promote(ANA, BO, false).isSuccess()).isTrue();

        assertThat(gear.give(BO, rex, GOLD).join().error().code()).isEqualTo("Group.NoPermission");
        assertThat(world.bagOf(BO)).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void whenCreatureGearIsOffNothingNewCanBeGivenButStoredCanStillBeTaken() {
        UUID rex = pet(GOLD);
        world.carries(1);

        // Nothing new can be given while the setting is off.
        gear(false);
        assertThat(gear.give(ANA, rex, IRON).join().error().code()).isEqualTo("Gear.GearOff");
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(bag()).isEqualTo(1);

        // What is already stored can still be taken back.
        assertThat(moved(gear.take(ANA, rex, GOLD))).isTrue();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(2);

        // ... and collected from an ended record.
        UUID ended = pet(GOLD, IRON);
        assertThat(individuals.delete(ended)).isTrue();
        assertThat(gear.collect(ANA, ended).join().value()).isEqualTo(2);
        assertThat(bag()).isEqualTo(4);
        assertThat(Files.exists(folder.resolve(ended + ".json"))).isFalse();

        // An open move still recovers while the setting is off.
        UUID open = pet();
        gear(true);
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_RECORD;
        gear.give(ANA, open, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        restartServices();
        gear(false);
        rejoin();
        assertThat(gearOf(open)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void recoveryTwiceKeepsOneCopy() {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_RECORD;
        gear.give(ANA, rex, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        restartServices();
        rejoin();
        rejoin();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(bag()).isEqualTo(1);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void anAdminCannotSettleAGearMoveThatIsStillRunning() {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_RECORD;
        gear.give(ANA, rex, GOLD);
        long number = contracts.saved().moves().get(0).number();

        assertThat(contracts.settle(number, false, "admin").error().code()).isEqualTo("Contract.StillMoving");
        assertThat(contracts.saved().moves()).hasSize(1);
    }

    @Test
    void settleMovedUpdatesTheRecordAndClosesTheMove() {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_BAG;
        gear.give(ANA, rex, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        restartServices();
        ItemMove move = contracts
                .saved()
                .move(contracts.saved().moves().get(0).number())
                .orElseThrow();
        assertThat(contracts.settle(move.number(), true, "admin").isSuccess()).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void settleNotMovedClosesTheMoveWithoutChangingTheGear() {
        UUID rex = pet(GOLD);
        world.carries(0);
        world.stop = World.Stop.AFTER_THE_RECORD;
        gear.take(ANA, rex, GOLD);
        assertThat(contracts.saved().moves()).hasSize(1);
        restartServices();
        ItemMove move = contracts
                .saved()
                .move(contracts.saved().moves().get(0).number())
                .orElseThrow();
        assertThat(contracts.settle(move.number(), false, "admin").isSuccess()).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(contracts.saved().moves()).isEmpty();
    }

    @Test
    void settleWhenTheRecordCannotBeWrittenKeepsTheMoveOpen() {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_RECORD;
        gear.give(ANA, rex, GOLD);
        restartServices();
        recordWritesFail = true;
        ItemMove move = contracts
                .saved()
                .move(contracts.saved().moves().get(0).number())
                .orElseThrow();
        assertThat(contracts.settle(move.number(), true, "admin").isSuccess()).isFalse();
        assertThat(contracts.saved().moves()).hasSize(1);
        recordWritesFail = false;
    }

    @Test
    void settleADamagedRecordLosesNothingAndIsNotOverwritten() throws Exception {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_RECORD;
        gear.give(ANA, rex, GOLD);
        Path file = folder.resolve(rex + ".json");
        Files.writeString(file, "{ not valid json ");
        individuals = individualStore();
        moving();
        gear = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (message, cause) -> problems.add(message),
                item -> KEEPABLE.contains(item.itemId()),
                id -> false,
                null);
        ItemMove move = contracts
                .saved()
                .move(contracts.saved().moves().get(0).number())
                .orElseThrow();
        assertThat(contracts.settle(move.number(), true, "admin").isSuccess()).isFalse();
        assertThat(contracts.saved().moves()).hasSize(1);
        Path broken = Files.list(folder)
                .filter(p -> p.getFileName().toString().startsWith(rex + ".json.broken-"))
                .findFirst()
                .orElseThrow();
        assertThat(Files.readString(broken)).isEqualTo("{ not valid json "); // not overwritten or lost
    }

    @Test
    void settleAGoneRecordLosesNothingAndCreatesNothing() throws Exception {
        UUID rex = pet();
        world.carries(1);
        world.stop = World.Stop.AFTER_THE_RECORD;
        gear.give(ANA, rex, GOLD);
        assertThat(Files.deleteIfExists(folder.resolve(rex + ".json"))).isTrue();
        restartServices();
        ItemMove move = contracts
                .saved()
                .move(contracts.saved().moves().get(0).number())
                .orElseThrow();
        assertThat(contracts.settle(move.number(), true, "admin").isSuccess()).isFalse();
        assertThat(contracts.saved().moves()).hasSize(1);
        assertThat(Files.exists(folder.resolve(rex + ".json"))).isFalse();
    }

    @Test
    void theRecordForgetsAMoveOnceItIsClosed() throws Exception {
        UUID rex = pet();
        world.carries(1);
        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue();

        assertThat(Files.readString(folder.resolve(rex + ".json")))
                .doesNotContain(Long.toString(contracts.saved().lastMove()));
    }

    /** A bag per player in the running game and in each file, able to pause a move at each crash point. */
    private static final class World implements ItemMover {

        private final java.util.Map<PlayerId, Integer> live = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.Map<PlayerId, Integer> file = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.Map<PlayerId, Long> liveNumber = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.Map<PlayerId, Long> fileNumber = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.Map<PlayerId, String> itemId = new java.util.concurrent.ConcurrentHashMap<>();
        int room = 1000;
        boolean online = true;
        boolean playersSaved = true;
        boolean savesFail;
        Stop stop = Stop.NOWHERE;
        CompletableFuture<Void> held = CompletableFuture.completedFuture(null);
        Runnable afterReading = () -> {};
        Runnable beforeAnswer = () -> {};

        enum Stop {
            NOWHERE,
            AFTER_READING_THE_HAND,
            AFTER_THE_RECORD,
            AFTER_THE_BAG,
            AFTER_THE_PLAYERS_FILE
        }

        /** Ana's bag. */
        void carries(int count) {
            carries(ANA, count);
        }

        void carries(PlayerId player, int count) {
            live.put(player, count);
            file.put(player, count);
            itemId.putIfAbsent(player, "Gold");
        }

        void itemId(PlayerId player, String id) {
            itemId.put(player, id);
        }

        int bag() {
            return liveOrZero(ANA);
        }

        void restart() {
            for (PlayerId player : live.keySet()) {
                live.put(player, fileOrZero(player));
                liveNumber.put(player, fileNumber.getOrDefault(player, 0L));
            }
            room = 1000;
            stop = Stop.NOWHERE;
            held = CompletableFuture.completedFuture(null);
        }

        private int liveOrZero(PlayerId player) {
            Integer v = live.get(player);
            return v == null ? 0 : v;
        }

        private int fileOrZero(PlayerId player) {
            Integer v = file.get(player);
            return v == null ? 0 : v;
        }

        @Override
        public CompletableFuture<Result<ItemMover.Stack>> inHand(PlayerId player, int most) {
            if (!playersSaved) {
                return CompletableFuture.completedFuture(
                        Result.failure(Error.validation("Contract.PlayersNotSaved", "Not saved")));
            }
            Result<ItemMover.Stack> hand = handOrEmpty(player, most);
            Runnable meanwhile = afterReading;
            afterReading = () -> {};
            meanwhile.run();
            return CompletableFuture.completedFuture(hand);
        }

        private Result<ItemMover.Stack> handOrEmpty(PlayerId player, int most) {
            int have = liveOrZero(player);
            if (have == 0) {
                return Result.failure(Error.validation("Contract.NothingHeld", "Nothing"));
            }
            return Result.success(new ItemMover.Stack(
                    new Stored(itemId.getOrDefault(player, "Gold"), "{}"), Math.min(have, most), false));
        }

        @Override
        public CompletableFuture<Boolean> take(PlayerId player, ItemMover.Stack exactly, long number) {
            return move(
                    player,
                    exactly.item().itemId().equals(itemId.getOrDefault(player, "Gold"))
                            && liveOrZero(player) >= exactly.count(),
                    -exactly.count(),
                    number);
        }

        @Override
        public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
            return move(player, !item.itemId().startsWith("gone:") && liveOrZero(player) + 1 <= room, 1, number);
        }

        private CompletableFuture<Boolean> move(PlayerId player, boolean possible, int change, long number) {
            if (stop == Stop.AFTER_READING_THE_HAND) {
                return held.thenCompose(nothing -> movePossible(player, possible, change, number));
            }
            if (stop == Stop.AFTER_THE_RECORD) {
                return new CompletableFuture<>();
            }
            return movePossible(player, possible, change, number);
        }

        private CompletableFuture<Boolean> movePossible(PlayerId player, boolean possible, int change, long number) {
            if (!possible || !online) {
                return CompletableFuture.completedFuture(false);
            }
            live.put(player, liveOrZero(player) + change);
            liveNumber.put(player, number);
            if (stop == Stop.AFTER_THE_BAG) {
                return new CompletableFuture<>();
            }
            CompletableFuture<Boolean> saved = save(player);
            if (stop == Stop.AFTER_THE_PLAYERS_FILE) {
                return new CompletableFuture<>();
            }
            beforeAnswer.run();
            return held.thenCompose(nothing -> saved.join()
                    ? CompletableFuture.completedFuture(true)
                    : CompletableFuture.failedFuture(new IllegalStateException("disk full")));
        }

        @Override
        public CompletableFuture<Boolean> save(PlayerId player) {
            if (savesFail || !online) {
                return CompletableFuture.completedFuture(false);
            }
            file.put(player, liveOrZero(player));
            fileNumber.put(player, liveNumber.getOrDefault(player, 0L));
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Optional<Long>> lastNumber(PlayerId player) {
            return CompletableFuture.completedFuture(
                    online ? Optional.of(fileNumber.getOrDefault(player, 0L)) : Optional.empty());
        }

        long fileNumber(PlayerId player) {
            return fileNumber.getOrDefault(player, 0L);
        }

        int bagOf(PlayerId player) {
            return liveOrZero(player);
        }
    }
}
