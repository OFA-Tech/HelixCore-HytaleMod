package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.IndividualsApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.contract.ContractRules;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.contract.GearMoves;
import net.ofatech.helixcore.application.contract.ItemTransfers;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.ItemMover;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;
import net.ofatech.helixcore.infrastructure.persistence.JsonIndividualStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * While a gear move to or from a creature is open, releasing, giving, accepting or admin-deleting that creature,
 * and ending the group that owns it, are refused. Giving a creature that wears gear to a player or to nobody is
 * refused too; a group may still take it. Death is never refused.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class GearMoveRefusalTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));

    private static final Stored GOLD = new Stored("Gold", "{}");
    private static final Set<String> KEEPABLE = Set.of("Gold", "Iron");

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final net.ofatech.helixcore.application.contract.MemoryContractStore store =
            new net.ofatech.helixcore.application.contract.MemoryContractStore();
    private final MemoryGroupStore groupStore = new MemoryGroupStore();
    private final World world = new World();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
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
    private GroupService groups;
    private net.ofatech.helixcore.application.contract.ContractService contracts;
    private JsonIndividualStore individuals;
    private ItemTransfers transfers;
    private GearMoves gear;
    private SummonService summons;
    private String ana;
    private UUID deathBody;
    private Runnable beforeWrite = () -> {};

    @BeforeEach
    void start() {
        world.restart();
        store.refuses = false;
        groups = groups();
        contracts = new net.ofatech.helixcore.application.contract.ContractService(
                TestTables.fresh(), store, groups, clock, (one, other) -> false);
        gearOn(contracts);
        transfers = new ItemTransfers(contracts, world, Runnable::run, (message, cause) -> {});
        contracts.movesWith(transfers);
        individuals = individualStore();
        summons = new SummonService(
                TestTables.fresh(), new FakeSummoner(), new FakeStateStore<>(), (player, signal) -> {}, clock);
        loadRecords();
        summons.groups(groups, () -> 200, (leader, by, creature) -> {});
        summons.contracts(contracts);
        summons.offers((player, giver) -> false, (to, giver, creature) -> {});
        gear = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (message, cause) -> {},
                item -> KEEPABLE.contains(item.itemId()),
                summons::recordIsBeingChanged,
                null);
        groups.openGearMove(groupId -> contracts.moves().stream()
                .filter(move -> move.creature() != null)
                .map(ItemMove::creature)
                .distinct()
                .anyMatch(creature -> individuals
                        .find(creature)
                        .map(Individual::group)
                        .filter(groupId::equals)
                        .isPresent()));
    }

    @Test
    void aTownspersonKeepsNoGearForAnyone() {
        UUID id = UUID.randomUUID();
        individuals.save(new Individual(
                id,
                ANA.value(),
                null,
                null,
                UUID.randomUUID(),
                null,
                "Merchant_Role",
                "orbis",
                null,
                null,
                null,
                null,
                java.util.Map.of(Individual.TOWNSPERSON, "merchant"),
                0,
                null,
                null,
                null));

        assertThat(gear.give(ANA, id, GOLD).join().error().code()).isEqualTo("Individual.Townsperson");
        assertThat(gear.take(ANA, id, GOLD).join().error().code()).isEqualTo("Individual.Townsperson");
    }

    private void loadRecords() {
        summons.records(individuals, () -> 100, () -> 1000, Runnable::run, (message, cause) -> {});
    }

    private void gearOn(ContractService c) {
        c.rules(new ContractRules() {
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
                return true;
            }
        });
    }

    private GroupService groups() {
        net.ofatech.helixcore.api.PowersApi powers =
                (net.ofatech.helixcore.api.PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {net.ofatech.helixcore.api.PowersApi.class},
                        (proxy, method, args) -> null);
        GroupService service =
                new GroupService(TestTables.fresh(), groupStore, powers, (center, others, radius) -> Set.of(), clock);
        java.util.Map<Group.Permission, String> permissions = new java.util.HashMap<>();
        permissions.put(Group.Permission.CREATURES, "officer");
        service.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "officer", "chief"), false, true, 0, 3, true, permissions));
        List.of(ANA, BO, CY).forEach(service::load);
        ana = service.create(ANA, "clan", "Ana Clan").value().id();
        service.invite(ANA, ana, BO);
        service.accept(BO, ana);
        service.invite(ANA, ana, CY);
        service.accept(CY, ana);
        return service;
    }

    private JsonIndividualStore individualStore() {
        return new JsonIndividualStore(
                file -> failable(saves.file(file, JsonIndividualStore.FORMAT)), folder, (message, error) -> {});
    }

    private Save failable(Save real) {
        return (Save) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Save.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("load")) {
                        Runnable hook = beforeWrite;
                        beforeWrite = () -> {};
                        hook.run();
                    }
                    return method.invoke(real, args);
                });
    }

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
        loadRecords();
        return rex.id();
    }

    private UUID petWithBody() {
        UUID body = UUID.randomUUID();
        deathBody = body;
        Individual rex = Individual.adopted(
                        UUID.randomUUID(),
                        ANA.value(),
                        "Wolf",
                        new Individual.Lived(1, CreatureMemory.EMPTY, false),
                        body,
                        "den")
                .withGear(List.of());
        assertThat(individuals.save(rex)).isTrue();
        loadRecords();
        return rex.id();
    }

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
        loadRecords();
        return rex.id();
    }

    private UUID ownerless(Stored... gear) {
        Individual rex = Individual.adopted(
                        UUID.randomUUID(),
                        null,
                        "Wolf",
                        new Individual.Lived(1, CreatureMemory.EMPTY, false),
                        null,
                        "den")
                .withGear(List.of(gear));
        assertThat(individuals.save(rex)).isTrue();
        loadRecords();
        return rex.id();
    }

    private List<Stored> gearOf(UUID creature) {
        return individuals.find(creature).map(Individual::gear).orElse(List.of());
    }

    private boolean moved(CompletableFuture<Result<Boolean>> result) {
        return result.join().value();
    }

    /** Begins a gear move for Ana onto rex and pauses it, leaving the move open. */
    private void openMove(UUID rex) {
        world.carries(1);
        world.itemId(ANA, "Gold");
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        gear.give(ANA, rex, GOLD);
        assertThat(contracts.moves()).hasSize(1);
        assertThat(contracts.moves().get(0).creature()).isEqualTo(rex);
    }

    private void finishMove() {
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);
    }

    private void reloadServices() {
        groups = groups();
        contracts = new net.ofatech.helixcore.application.contract.ContractService(
                TestTables.fresh(), store, groups, clock, (one, other) -> false);
        gearOn(contracts);
        transfers = new ItemTransfers(contracts, world, Runnable::run, (message, cause) -> {});
        contracts.movesWith(transfers);
        individuals = individualStore();
        summons = new SummonService(
                TestTables.fresh(), new FakeSummoner(), new FakeStateStore<>(), (player, signal) -> {}, clock);
        loadRecords();
        summons.groups(groups, () -> 200, (leader, by, creature) -> {});
        summons.contracts(contracts);
        summons.offers((player, giver) -> false, (to, giver, creature) -> {});
        gear = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (message, cause) -> {},
                item -> KEEPABLE.contains(item.itemId()),
                summons::recordIsBeingChanged,
                null);
        groups.openGearMove(groupId -> contracts.moves().stream()
                .filter(move -> move.creature() != null)
                .map(ItemMove::creature)
                .distinct()
                .anyMatch(creature -> individuals
                        .find(creature)
                        .map(Individual::group)
                        .filter(groupId::equals)
                        .isPresent()));
    }

    // ---- refusal: open gear move blocks release / give / accept / admin-delete / group end ----

    @Test
    void releaseIsRefusedWhileAGearMoveIsOpen() {
        UUID rex = pet();
        openMove(rex);
        assertThat(summons.release(ANA, rex).error().code()).isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(contracts.moves()).hasSize(1);
    }

    @Test
    void giveToAPlayerIsRefusedWhileAGearMoveIsOpen() {
        UUID rex = pet();
        openMove(rex);
        assertThat(summons.give(rex, IndividualsApi.Recipient.player(BO))
                        .error()
                        .code())
                .isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(contracts.moves()).hasSize(1);
    }

    @Test
    void giveToNobodyIsRefusedWhileAGearMoveIsOpen() {
        UUID rex = pet();
        openMove(rex);
        assertThat(summons.give(rex, IndividualsApi.Recipient.nobody()).error().code())
                .isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(contracts.moves()).hasSize(1);
    }

    @Test
    void offerToAPlayerIsRefusedWhileAGearMoveIsOpen() {
        UUID rex = pet();
        openMove(rex);
        assertThat(summons.offer(ANA, rex, IndividualsApi.Recipient.player(BO))
                        .error()
                        .code())
                .isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(contracts.moves()).hasSize(1);
    }

    @Test
    void acceptIsRefusedWhileAGearMoveIsOpen() {
        UUID rex = pet();
        assertThat(summons.offer(ANA, rex, IndividualsApi.Recipient.player(BO)).isSuccess())
                .isTrue();
        openMove(rex);
        assertThat(summons.accept(BO, ANA).error().code()).isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(contracts.moves()).hasSize(1);
    }

    @Test
    void acceptIsRefusedWhenTheCreatureWearsGear() {
        UUID rex = pet();
        assertThat(summons.offer(ANA, rex, IndividualsApi.Recipient.player(BO)).isSuccess())
                .isTrue();
        world.carries(1);
        world.itemId(ANA, "Gold");
        assertThat(moved(gear.give(ANA, rex, GOLD))).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        Result<Individual> accepted = summons.accept(BO, ANA);
        assertThat(accepted.isSuccess()).isFalse();
        assertThat(accepted.error().code()).isEqualTo("Gear.CreatureWearsGear");
        // The owner and the gear are unchanged: nothing moved.
        assertThat(individuals.find(rex).map(Individual::owner)).hasValue(ANA.value());
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void givingAGearedCreatureToAPlayerWorksAgainAfterTheGearIsTakenOff() {
        UUID rex = pet(GOLD);
        assertThat(summons.give(rex, IndividualsApi.Recipient.player(BO))
                        .error()
                        .code())
                .isEqualTo("Gear.CreatureWearsGear");
        assertThat(gear.take(ANA, rex, GOLD).join().value()).isTrue();
        assertThat(gearOf(rex)).isEmpty();
        assertThat(summons.give(rex, IndividualsApi.Recipient.player(BO)).isSuccess())
                .isTrue();
        assertThat(individuals.find(rex).map(Individual::owner)).hasValue(BO.value());
    }

    @Test
    void gearToAnOwnerlessCreatureIsRefusedAndNoMoveOpens() {
        UUID rex = ownerless();
        world.carries(1);
        world.itemId(ANA, "Gold");
        assertThat(gear.give(ANA, rex, GOLD).join().error().code()).isEqualTo("Gear.NoOwner");
        assertThat(world.bag()).isEqualTo(1);
        assertThat(contracts.moves()).isEmpty();
    }

    @Test
    void releaseUnownedIsRefusedWhenAnOldMoveStaysOpen() {
        UUID rex = ownerless();
        // An old or hand-edited file left an open gear move for this creature.
        net.ofatech.helixcore.application.contract.MemoryContractStore seeded =
                new net.ofatech.helixcore.application.contract.MemoryContractStore();
        seeded.save(SavedContracts.EMPTY.begun(
                ItemMove.gear(1, ItemMove.Way.IN, ANA.value(), rex, GOLD, now.getEpochSecond())));
        net.ofatech.helixcore.application.contract.ContractService sealed =
                new net.ofatech.helixcore.application.contract.ContractService(
                        TestTables.fresh(), seeded, groups, clock, (one, other) -> false);
        gearOn(sealed);
        ItemTransfers seededTransfers = new ItemTransfers(sealed, world, Runnable::run, (m, c) -> {});
        sealed.movesWith(seededTransfers);
        GearMoves seededGear = new GearMoves(
                sealed,
                seededTransfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (m, c) -> {},
                item -> KEEPABLE.contains(item.itemId()),
                id -> false,
                null);
        SummonService sealedSummons =
                new SummonService(TestTables.fresh(), new FakeSummoner(), new FakeStateStore<>(), (p, s) -> {}, clock);
        sealedSummons.records(individuals, () -> 100, () -> 1000, Runnable::run, (m, c) -> {});
        sealedSummons.groups(groups, () -> 200, (l, b, c) -> {});
        sealedSummons.contracts(sealed);
        groups.openGearMove(groupId -> sealed.moves().stream()
                .filter(move -> move.creature() != null)
                .map(ItemMove::creature)
                .distinct()
                .anyMatch(creature -> individuals
                        .find(creature)
                        .map(Individual::group)
                        .filter(groupId::equals)
                        .isPresent()));
        assertThat(sealed.moves()).hasSize(1);
        assertThat(sealedSummons.releaseUnowned(rex).error().code()).isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(sealed.moves()).hasSize(1);
    }

    @Test
    void aMoveBegunWhileAReleaseRunsLosesNothing() {
        UUID rex = pet();
        world.carries(1);
        world.itemId(ANA, "Gold");
        // While the move's contract is being saved, the creature is released: an old or hand-edited file could
        // leave exactly this open move behind.
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            assertThat(summons.release(ANA, rex).isSuccess()).isTrue();
        };
        Result<Boolean> gave = gear.give(ANA, rex, GOLD).join();
        store.whileSaving = () -> {};
        assertThat(gave.isSuccess()).isFalse();
        assertThat(gave.error().code()).isEqualTo("Gear.UnknownCreature");
        assertThat(world.bag()).isEqualTo(1); // the item was never taken from the bag
        assertThat(contracts.moves()).isEmpty(); // the move began and was finished, nothing left open
        assertThat(individuals.find(rex)).isEmpty();
    }

    @Test
    void aMoveBegunWhileADisbandRunsLosesNothing() {
        UUID rex = groupPet();
        world.carries(1);
        world.itemId(ANA, "Gold");
        // While the move's contract is being saved, the owning group is ended: the give must be refused, the item
        // stays in the bag, and no move is left open.
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        };
        Result<Boolean> gave = gear.give(ANA, rex, GOLD).join();
        store.whileSaving = () -> {};
        assertThat(gave.isSuccess()).isFalse();
        assertThat(world.bag()).isEqualTo(1); // the item was never taken from the bag
        assertThat(contracts.moves()).isEmpty(); // no move was begun
        assertThat(groups.find(ana)).isEmpty();
    }

    @Test
    void aMoveBegunAfterTheGroupEndedIsRefusedAndMovesNothing() {
        UUID rex = groupPet();
        // The owning group ends first; giving its creature afterwards must be refused and move nothing.
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        world.carries(1);
        world.itemId(ANA, "Gold");
        Result<Boolean> gave = gear.give(ANA, rex, GOLD).join();
        assertThat(gave.isSuccess()).isFalse();
        assertThat(world.bag()).isEqualTo(1); // the item was never taken from the bag
        assertThat(contracts.moves()).isEmpty(); // no move was begun
        assertThat(groups.find(ana)).isEmpty();
    }

    @Test
    void disbandingWhileAGearMoveToAGroupCreatureIsOpenDoesNotFreeze() throws Exception {
        UUID rex = groupPet();
        world.carries(1);
        world.itemId(ANA, "Gold");
        CountDownLatch disbandDone = new CountDownLatch(1);
        AtomicBoolean disbandedInTime = new AtomicBoolean(false);
        // While the give's contract is being saved, disband the owning group from another thread, and wait there
        // until the disband finishes, so the two really overlap.
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            new Thread(() -> {
                        groups.disband(ANA, ana);
                        disbandDone.countDown();
                    })
                    .start();
            try {
                disbandedInTime.set(disbandDone.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        gear.give(ANA, rex, GOLD).join();
        store.whileSaving = () -> {};
        assertThat(disbandedInTime.get())
                .as("disband did not finish while the give was saving")
                .isTrue();
        assertThat(contracts.moves()).isEmpty();
        assertThat(world.bag() + gearOf(rex).size()).isEqualTo(1);
    }

    @Test
    void leavingAGroupThatStillHasMembersWorksWhileAGearMoveIsOpen() {
        UUID rex = groupPet();
        openMove(rex);
        // Bo leaves while the group goes on: the group is not ending, so this stays allowed.
        assertThat(groups.leave(BO, ana).isSuccess()).isTrue();
        assertThat(groups.find(ana)).isPresent();
        assertThat(contracts.moves()).hasSize(1);
    }

    @Test
    void disbandIsRefusedWhileAGroupCreatureHasAnOpenMove() {
        UUID rex = groupPet();
        openMove(rex);
        assertThat(groups.disband(ANA, ana).error().code()).isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(contracts.moves()).hasSize(1);
        assertThat(groups.find(ana)).isPresent();
    }

    @Test
    void leavingTheLastMemberIsRefusedWhileAGroupCreatureHasAnOpenMove() {
        UUID rex = groupPet();
        assertThat(groups.leave(BO, ana).isSuccess()).isTrue();
        assertThat(groups.leave(CY, ana).isSuccess()).isTrue();
        openMove(rex);
        assertThat(groups.leave(ANA, ana).error().code()).isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(contracts.moves()).hasSize(1);
        assertThat(groups.find(ana)).isPresent();
    }

    @Test
    void aTakeBegunWhileAReleaseRunsLosesNothing() {
        UUID rex = pet(GOLD);
        world.carries(0);
        // While the take's contract is being saved, the creature is released: the take must be refused and the item
        // stays in exactly one place.
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            assertThat(summons.release(ANA, rex).isSuccess()).isTrue();
        };
        Result<Boolean> took = gear.take(ANA, rex, GOLD).join();
        store.whileSaving = () -> {};
        assertThat(took.isSuccess()).isFalse();
        assertThat(took.error().code()).isEqualTo("Gear.UnknownCreature");
        assertThat(world.bag()).isEqualTo(0); // nothing came out of the record
        assertThat(contracts.moves()).isEmpty(); // no move was begun
        // The record is ended but kept, with its gear still in it.
        assertThat(individuals.ended(rex)).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void aTakeBegunWhileADisbandRunsLosesNothing() {
        UUID rex = groupPet(GOLD);
        world.carries(0);
        // While the take's contract is being saved, the owning group is ended: the take must be refused and the
        // item stays in exactly one place.
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        };
        Result<Boolean> took = gear.take(ANA, rex, GOLD).join();
        store.whileSaving = () -> {};
        assertThat(took.isSuccess()).isFalse();
        assertThat(took.error().code()).isEqualTo("Group.NotOwner");
        assertThat(world.bag()).isEqualTo(0); // nothing came out of the record
        assertThat(contracts.moves()).isEmpty(); // no move was begun
        assertThat(groups.find(ana)).isEmpty();
        // The creature's record is kept (not ended), with its gear still in it.
        assertThat(individuals.find(rex)).isNotEmpty();
        assertThat(individuals.ended(rex)).isFalse();
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void aGiveToAnotherPlayerWhileAReleaseRunsLosesNothing() {
        UUID rex = pet();
        world.carries(1);
        world.itemId(ANA, "Gold");
        // While the give's contract is being saved, the creature is released to BO: the give must be refused.
        store.whileSaving = () -> {
            store.whileSaving = () -> {};
            assertThat(summons.give(rex, IndividualsApi.Recipient.player(BO)).isSuccess())
                    .isTrue();
        };
        Result<Boolean> gave = gear.give(ANA, rex, GOLD).join();
        store.whileSaving = () -> {};
        assertThat(gave.isSuccess()).isFalse();
        assertThat(gave.error().code()).isEqualTo("Gear.NotYourCreature");
        assertThat(world.bag()).isEqualTo(1); // the item was never taken from the bag
        assertThat(contracts.moves()).isEmpty(); // no move was begun
        assertThat(individuals.find(rex)).isNotEmpty();
        assertThat(individuals.find(rex).map(Individual::owner)).hasValue(BO.value());
    }

    @Test
    void anEndedCreatureKeptForAnItemOnItsWayReceivesItWhenTheMoveFinishes() {
        UUID rex = pet();
        world.carries(1);
        world.itemId(ANA, "Gold");
        world.held = new CompletableFuture<>();
        world.stop = World.Stop.AFTER_READING_THE_HAND;
        CompletableFuture<Result<Boolean>> gave = gear.give(ANA, rex, GOLD);
        assertThat(contracts.moves()).hasSize(1);
        // The record ends while the item is on its way: the gear waits for the move.
        assertThat(individuals.delete(rex)).isTrue();
        world.stop = World.Stop.NOWHERE;
        world.held.complete(null);
        assertThat(moved(gave)).isTrue();
        assertThat(contracts.moves()).isEmpty();
        assertThat(individuals.ended(rex)).isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        // Collecting it again moves it back to the bag and deletes the file.
        assertThat(gear.collect(ANA, rex).join().value()).isEqualTo(1);
        assertThat(world.bag()).isEqualTo(1);
        assertThat(individuals.find(rex)).isEmpty();
    }

    // ---- refusal: a creature that wears gear cannot go to a player or to nobody ----

    @Test
    void giveAGearedCreatureToAPlayerIsRefused() {
        UUID rex = pet(GOLD);
        assertThat(summons.give(rex, IndividualsApi.Recipient.player(BO))
                        .error()
                        .code())
                .isEqualTo("Gear.CreatureWearsGear");
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void giveAGearedCreatureToNobodyIsRefused() {
        UUID rex = pet(GOLD);
        assertThat(summons.give(rex, IndividualsApi.Recipient.nobody()).error().code())
                .isEqualTo("Gear.CreatureWearsGear");
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void offerAGearedCreatureToAPlayerIsRefused() {
        UUID rex = pet(GOLD);
        assertThat(summons.offer(ANA, rex, IndividualsApi.Recipient.player(BO))
                        .error()
                        .code())
                .isEqualTo("Gear.CreatureWearsGear");
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void giveAGearedCreatureToAGroupIsAllowed() {
        UUID rex = pet(GOLD);
        assertThat(summons.give(rex, IndividualsApi.Recipient.group(ana)).isSuccess())
                .isTrue();
        assertThat(individuals.find(rex).map(Individual::group)).hasValue(ana);
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void offerAGearedCreatureToAGroupIsAllowed() {
        UUID rex = pet(GOLD);
        assertThat(summons.offer(ANA, rex, IndividualsApi.Recipient.group(ana)).isSuccess())
                .isTrue();
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    // ---- the refusal lifts when the move is finished or settled ----

    @Test
    void releaseWorksAgainAfterTheMoveFinishes() {
        UUID rex = pet();
        openMove(rex);
        finishMove();
        assertThat(contracts.moves()).isEmpty();
        assertThat(summons.release(ANA, rex).isSuccess()).isTrue();
        assertThat(contracts.moves()).isEmpty();
    }

    @Test
    void releaseWorksAgainAfterTheMoveIsSettled() {
        UUID rex = pet();
        world.carries(1);
        world.itemId(ANA, "Gold");
        world.stop = World.Stop.AFTER_THE_BAG;
        gear.give(ANA, rex, GOLD);
        assertThat(contracts.moves()).hasSize(1);
        reloadServices();
        ItemMove move = contracts.moves().get(0);
        assertThat(contracts.settle(move.number(), true, "admin").isSuccess()).isTrue();
        assertThat(contracts.moves()).isEmpty();
        assertThat(summons.release(ANA, rex).isSuccess()).isTrue();
        assertThat(contracts.moves()).isEmpty();
    }

    // ---- the refusal holds after a restart with the move still open ----

    @Test
    void refusalHoldsAfterRestartWithTheMoveOpen() {
        UUID rex = pet();
        openMove(rex);
        reloadServices();
        assertThat(contracts.moves()).hasSize(1);
        assertThat(summons.release(ANA, rex).error().code()).isEqualTo("Gear.CreatureMoving");
        assertThat(gearOf(rex)).isEmpty();
    }

    // ---- a move that begins while a release/delete/disband runs loses nothing ----

    @Test
    void aMoveToAReleasedCreatureLosesNothing() {
        UUID rex = pet();
        assertThat(summons.release(ANA, rex).isSuccess()).isTrue();
        world.carries(1);
        world.itemId(ANA, "Gold");
        assertThat(gear.give(ANA, rex, GOLD).join().error().code()).isEqualTo("Gear.UnknownCreature");
        assertThat(world.bag()).isEqualTo(1);
        assertThat(contracts.moves()).isEmpty();
    }

    // ---- a move begun while the record is being handed over is refused ----

    @Test
    void aGiveBegunWhileTheCreatureIsBeingHandedOverTakesNothing() {
        UUID rex = pet();
        world.carries(1);
        AtomicReference<Result<Boolean>> gave = new AtomicReference<>();
        beforeWrite = () -> gave.set(gear.give(ANA, rex, GOLD).join());
        assertThat(summons.give(rex, IndividualsApi.Recipient.player(BO)).isSuccess())
                .isTrue();
        assertThat(gave.get().error()).extracting(Error::code).isEqualTo("Gear.BeingChanged");
        assertThat(world.bag()).isEqualTo(1);
        assertThat(gearOf(rex)).isEmpty();
        assertThat(contracts.moves()).isEmpty();
    }

    @Test
    void aTakeBegunWhileTheCreatureIsBeingHandedOverTakesNothing() {
        UUID rex = pet(GOLD);
        world.carries(0);
        AtomicReference<Result<Boolean>> took = new AtomicReference<>();
        beforeWrite = () -> took.set(gear.take(ANA, rex, GOLD).join());
        assertThat(summons.give(rex, IndividualsApi.Recipient.group(ana)).isSuccess())
                .isTrue();
        assertThat(took.get().error()).extracting(Error::code).isEqualTo("Gear.BeingChanged");
        assertThat(world.bag()).isZero();
        assertThat(gearOf(rex)).containsExactly(GOLD);
        assertThat(contracts.moves()).isEmpty();
    }

    // ---- death is never refused, and with an open move loses and doubles nothing ----

    @Test
    void deathWithAnOpenMoveLosesAndDoublesNothing() {
        UUID rex = petWithBody();
        openMove(rex);
        assertThat(contracts.moves()).hasSize(1);
        assertThat(gearOf(rex)).isEmpty(); // the item is still on its way, not in the record yet

        summons.died(deathBody);

        Individual dead = individuals.find(rex).orElseThrow();
        assertThat(dead.diedAt()).isNotNull();
        assertThat(gearOf(rex)).isEmpty(); // still on its way, nothing lost
        assertThat(contracts.moves()).hasSize(1); // the move is still open, nothing doubled

        finishMove();
        assertThat(contracts.moves()).isEmpty();
        assertThat(gearOf(rex)).containsExactly(GOLD); // the move finished: one copy in the record
        assertThat(individuals.find(rex).map(Individual::diedAt)).isNotNull();
    }

    @Test
    void gearIsGivenReadTakenAndCollectedThroughTheApi() {
        summons.gearMoves(gear);
        IndividualsApi api = summons;
        UUID rex = pet();
        world.carries(1);

        assertThat(api.giveGear(ANA, rex).join().value()).isTrue();
        assertThat(api.gear(rex).value()).containsExactly(GOLD);
        assertThat(api.takeGear(ANA, rex, GOLD).join().value()).isTrue();
        assertThat(api.gear(rex).value()).isEmpty();

        assertThat(api.giveGear(ANA, rex).join().value()).isTrue();
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(api.collectableGear(ANA)).containsExactly(rex);
        assertThat(api.collectGear(ANA, rex).join().value()).isEqualTo(1);
        assertThat(world.bag()).isEqualTo(1);
    }

    /** A bag per player in the running game, able to pause a move at a crash point. */
    private static final class World implements ItemMover {

        private final java.util.Map<PlayerId, Integer> live = new java.util.concurrent.ConcurrentHashMap<>();
        int room = 1000;
        boolean online = true;
        boolean playersSaved = true;
        Stop stop = Stop.NOWHERE;
        CompletableFuture<Void> held = CompletableFuture.completedFuture(null);

        enum Stop {
            NOWHERE,
            AFTER_READING_THE_HAND,
            AFTER_THE_RECORD,
            AFTER_THE_BAG,
            AFTER_THE_PLAYERS_FILE
        }

        void carries(int count) {
            live.put(ANA, count);
        }

        void itemId(PlayerId player, String id) {}

        int bag() {
            Integer v = live.get(ANA);
            return v == null ? 0 : v;
        }

        void restart() {
            stop = Stop.NOWHERE;
            held = CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Result<ItemMover.Stack>> inHand(PlayerId player, int most) {
            int have = live.getOrDefault(player, 0);
            if (have == 0) {
                return CompletableFuture.completedFuture(
                        Result.failure(Error.validation("Contract.NothingHeld", "Nothing")));
            }
            return CompletableFuture.completedFuture(Result.success(new ItemMover.Stack(GOLD, 1, false)));
        }

        @Override
        public CompletableFuture<Boolean> take(PlayerId player, ItemMover.Stack exactly, long number) {
            return movePossible(player, true, -exactly.count(), number);
        }

        @Override
        public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
            return movePossible(player, live.getOrDefault(player, 0) + 1 <= room, 1, number);
        }

        private CompletableFuture<Boolean> movePossible(PlayerId player, boolean possible, int change, long number) {
            if (stop == Stop.AFTER_READING_THE_HAND) {
                return held.thenCompose(nothing -> movePossible2(player, possible, change, number));
            }
            if (stop == Stop.AFTER_THE_RECORD) {
                return new CompletableFuture<>();
            }
            return movePossible2(player, possible, change, number);
        }

        private CompletableFuture<Boolean> movePossible2(PlayerId player, boolean possible, int change, long number) {
            if (!possible || !online) {
                return CompletableFuture.completedFuture(false);
            }
            live.put(player, live.getOrDefault(player, 0) + change);
            if (stop == Stop.AFTER_THE_BAG) {
                return new CompletableFuture<>();
            }
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Boolean> save(PlayerId player) {
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<java.util.Optional<Long>> lastNumber(PlayerId player) {
            return CompletableFuture.completedFuture(java.util.Optional.empty());
        }
    }

    private static final class FakeSummoner implements Summoner {
        @Override
        public boolean spawn(PlayerId owner, Call call, BooleanSupplier wanted) {
            return true;
        }

        @Override
        public int active(PlayerId owner, String summonId) {
            return 0;
        }

        @Override
        public List<Out> out(PlayerId owner, String summonId) {
            return List.of();
        }

        @Override
        public void dismiss(PlayerId owner, UUID body) {}

        @Override
        public void dismiss(PlayerId owner) {}
    }

    private static final class FakeStateStore<T> implements StateStore<T> {
        private T value;

        @Override
        public T load(PlayerId player) {
            return value;
        }

        @Override
        public void save(PlayerId player, T state) {
            value = state;
        }
    }
}
