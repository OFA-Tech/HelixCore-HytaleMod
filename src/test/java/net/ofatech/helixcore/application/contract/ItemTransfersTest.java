package net.ofatech.helixcore.application.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ContractsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Held;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.contract.ItemMove.Seen;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.contract.SavedContracts.Listed;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.ItemMover;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Whatever goes wrong, a stack is in exactly one place or in one unfinished record. */
// In its own thread, because join() cannot be interrupted.
@Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ItemTransfersTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final String DEAL = "deal";

    /** Where the server stops. */
    private enum Stop {
        NOWHERE,
        AFTER_READING_THE_HAND,
        AFTER_THE_RECORD,
        AFTER_THE_BAG,
        AFTER_THE_PLAYERS_FILE
    }

    /** Ana's bag in the running game and in her file. */
    private static final class World implements ItemMover {

        int live;
        int file;
        long liveNumber;
        long fileNumber;
        int room = 1000;
        int moves;
        String itemId = "Gold";
        boolean worn;
        boolean online = true;
        boolean playersSaved = true;
        boolean savesFail;
        Stop stop = Stop.NOWHERE;
        Runnable afterReading = () -> {};
        Runnable beforeAnswer = () -> {};
        /** Set to hold back what a move answers. */
        CompletableFuture<Void> held = CompletableFuture.completedFuture(null);

        void carries(int count) {
            live = count;
            file = count;
        }

        void restart() {
            live = file;
            liveNumber = fileNumber;
            stop = Stop.NOWHERE;
            held = CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Result<Stack>> inHand(PlayerId player, int most) {
            if (stop == Stop.AFTER_READING_THE_HAND) {
                return new CompletableFuture<>();
            }
            if (!playersSaved) {
                return CompletableFuture.completedFuture(
                        Result.failure(Error.validation("Contract.PlayersNotSaved", "Not saved")));
            }
            if (live == 0) {
                return CompletableFuture.completedFuture(
                        Result.failure(Error.validation("Contract.NothingHeld", "Nothing")));
            }
            Stack stack = new Stack(new Stored(itemId, "{}"), Math.min(live, most), worn);
            afterReading.run();
            return CompletableFuture.completedFuture(Result.success(stack));
        }

        @Override
        public CompletableFuture<Boolean> take(PlayerId player, Stack exactly, long number) {
            return move(exactly.item().itemId().equals(itemId) && live >= exactly.count(), -exactly.count(), number);
        }

        @Override
        public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
            return move(live + 10 <= room, 10, number);
        }

        private CompletableFuture<Boolean> move(boolean possible, int change, long number) {
            if (stop == Stop.AFTER_THE_RECORD) {
                return new CompletableFuture<>();
            }
            if (!possible || !online) {
                return CompletableFuture.completedFuture(false);
            }
            moves++;
            live += change;
            liveNumber = number;
            if (stop == Stop.AFTER_THE_BAG) {
                return new CompletableFuture<>();
            }
            CompletableFuture<Boolean> saved = save(null);
            if (stop == Stop.AFTER_THE_PLAYERS_FILE) {
                return new CompletableFuture<>();
            }
            beforeAnswer.run();
            return held.thenCompose(nothing -> saved.join()
                    ? CompletableFuture.completedFuture(true)
                    : CompletableFuture.failedFuture(new IllegalStateException("Disk full")));
        }

        @Override
        public CompletableFuture<Boolean> save(PlayerId player) {
            if (savesFail || !online) {
                return CompletableFuture.completedFuture(false);
            }
            file = live;
            fileNumber = liveNumber;
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Optional<Long>> lastNumber(PlayerId player) {
            return CompletableFuture.completedFuture(online ? Optional.of(liveNumber) : Optional.empty());
        }
    }

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC);
    private final MemoryGroupStore groupStore = new MemoryGroupStore();
    private final MemoryContractStore store = new MemoryContractStore();
    private final List<String> problems = new ArrayList<>();
    private final World world = new World();
    private GroupService groups;
    private ContractService contracts;
    private ItemTransfers transfers;
    private String ana;
    private String bo;

    @BeforeEach
    void start() {
        groups = groups();
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        store.saved = new SavedContracts(List.of(delivery()));
        services();
        world.carries(30);
    }

    private GroupService groups() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService service =
                new GroupService(TestTables.fresh(), groupStore, powers, (center, others, radius) -> Set.of(), clock);
        service.register(new Group.Type(
                "clan",
                "Clan",
                0,
                List.of("member"),
                false,
                true,
                0,
                3,
                true,
                Map.of(Group.Permission.CONTRACTS, "member")));
        service.load(ANA);
        service.load(BO);
        return service;
    }

    private void services() {
        contracts = new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> false);
        transfers = new ItemTransfers(contracts, world, Runnable::run, (message, cause) -> problems.add(message));
    }

    private void restart() {
        world.restart();
        services();
    }

    /** Ana pays 10 gold, Bo brings 64 iron. */
    private Contract delivery() {
        return new Contract(
                DEAL,
                new Contract.Offer(
                        Contract.DELIVERY,
                        Side.PAYER,
                        List.of(
                                new Contract.Owed(Side.PAYER, Part.PAYMENT, "Gold", 10),
                                new Contract.Owed(Side.DOER, Part.GOODS, "Iron", 64)),
                        "",
                        0,
                        7),
                Map.of(
                        Side.PAYER, new Party(ana, "Ana Clan", ANA.value(), true),
                        Side.DOER, new Party(bo, "Bo Clan", BO.value(), false)),
                State.OFFERED,
                clock.instant().getEpochSecond(),
                0,
                List.of(),
                0,
                Map.of(),
                Set.of(),
                List.of(new Contract.Entry(clock.instant().getEpochSecond(), "Ana Clan offered it")));
    }

    private void waiting(int stacks) {
        List<Listed> lists = new ArrayList<>();
        for (int stack = 0; stack < stacks; stack++) {
            lists.add(new Listed(list(), new Held(stack + 1, Side.PAYER, Part.PAYMENT, new Stored("Gold", "{}"), 10)));
        }
        store.saved = new SavedContracts(store.saved.contracts(), lists, List.of(), stacks);
        services();
    }

    private String list() {
        return SavedContracts.ofGroup(ana);
    }

    private CompletableFuture<Result<Held>> pay() {
        return transfers.handIn(ANA, DEAL, Side.PAYER, Part.PAYMENT);
    }

    private String refused() {
        return pay().join().error().code();
    }

    private int inContract() {
        return store.saved.find(DEAL).orElseThrow().held().stream()
                .mapToInt(Held::count)
                .sum();
    }

    private int inLists() {
        return store.saved.lists().stream().mapToInt(one -> one.stack().count()).sum();
    }

    private int everything() {
        return world.live
                + inContract()
                + inLists()
                + store.saved.moves().stream().mapToInt(ItemMove::count).sum();
    }

    private Seen seen() {
        assertThat(transfers.unfinished()).hasSize(1);
        return transfers.unfinished().getFirst().seen();
    }

    private long number() {
        return transfers.unfinished().getFirst().move().number();
    }

    private void settleAsSeen() {
        for (ContractsApi.UnfinishedMove one : transfers.unfinished()) {
            assertThat(one.seen()).isIn(Seen.MOVED, Seen.NOT_MOVED);
            assertThat(transfers
                            .settle(one.move().number(), one.seen() == Seen.MOVED, "Cy")
                            .isSuccess())
                    .isTrue();
        }
    }

    private void uncertain() {
        world.savesFail = true;
        assertThat(refused()).isEqualTo("Contract.NotSavedYet");
    }

    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));

    private void joinsAna(PlayerId player) {
        groups.load(player);
        groups.invite(ANA, ana, player).value();
        groups.accept(player, ana).value();
    }

    // Cy takes Ana's clan over and throws her out, so she may no longer handle its contracts.
    private void kickAna() {
        joinsAna(CY);
        groups.transfer(ANA, ana, CY).value();
        groups.kick(CY, ana, ANA, Duration.ZERO).value();
    }

    @Test
    void somebodyDemotedWhileTheirHandIsReadHandsNothingIn() {
        world.afterReading = this::kickAna;

        assertThat(pay().join().isSuccess()).isFalse();
        assertThat(world.live).isEqualTo(30);
        assertThat(inContract()).isZero();
        assertThat(transfers.unfinished()).isEmpty();
    }

    @Test
    void theRightIsAskedBeforeEveryStackOfAGroupsList() {
        waiting(2);
        world.beforeAnswer = () -> {
            world.beforeAnswer = () -> {};
            kickAna();
        };

        assertThat(transfers.collect(ANA, list()).join()).isEqualTo(1);
        assertThat(world.live).isEqualTo(40);
        assertThat(inLists()).isEqualTo(10);
    }

    @Test
    void aHandInLandsInTheContractAndClearsTheSignatures() {
        assertThat(pay().join().value().count()).isEqualTo(10);

        assertThat(world.file).isEqualTo(20);
        assertThat(inContract()).isEqualTo(10);
        assertThat(transfers.unfinished()).isEmpty();
        assertThat(contracts.find(DEAL).orElseThrow().parties().get(Side.PAYER).signed())
                .isFalse();
        assertThat(refused()).isEqualTo("Contract.NothingOwed");
    }

    @ParameterizedTest
    @EnumSource(Stop.class)
    void aHandInIsInExactlyOnePlaceWhereverTheServerStops(Stop stop) {
        world.stop = stop;
        pay();

        restart();
        assertThat(transfers.unfinished()).allMatch(one -> one.seen() == Seen.UNKNOWN);
        transfers.joined(ANA);
        settleAsSeen();

        assertThat(everything()).isEqualTo(30);
        assertThat(store.saved.moves()).isEmpty();
        boolean arrived = stop == Stop.NOWHERE || stop == Stop.AFTER_THE_PLAYERS_FILE;
        assertThat(inContract()).isEqualTo(arrived ? 10 : 0);
        assertThat(world.live).isEqualTo(arrived ? 20 : 30);
    }

    @ParameterizedTest
    @EnumSource(Stop.class)
    void aCollectionIsInExactlyOnePlaceWhereverTheServerStops(Stop stop) {
        waiting(2);
        world.stop = stop;
        transfers.collect(ANA, list());

        restart();
        transfers.joined(ANA);
        settleAsSeen();

        assertThat(everything()).isEqualTo(50);
        assertThat(store.saved.moves()).isEmpty();
        // Collecting does not look at the hand, so that stop is none.
        int arrived = stop == Stop.NOWHERE || stop == Stop.AFTER_READING_THE_HAND
                ? 20
                : stop == Stop.AFTER_THE_PLAYERS_FILE ? 10 : 0;
        assertThat(world.live).isEqualTo(30 + arrived);
    }

    @Test
    void nothingIsRepeatedAfterARestart() {
        world.stop = Stop.AFTER_THE_RECORD;
        pay();
        restart();
        transfers.joined(ANA);
        transfers.tick();
        transfers.tick();

        assertThat(world.moves).isZero();
        assertThat(seen()).isEqualTo(Seen.NOT_MOVED);
        assertThat(refused()).isEqualTo("Contract.Moving");
    }

    @Test
    void aSaveThatIsRefusedMovesNothing() {
        store.refuses = true;
        assertThat(refused()).isEqualTo("Contract.NotSaved");
        assertThat(world.moves).isZero();
        assertThat(transfers.unfinished()).isEmpty();
    }

    @Test
    void aStackThatChangedIsNotTaken() {
        world.afterReading = () -> world.itemId = "Dirt";
        assertThat(refused()).isEqualTo("Contract.NothingMoved");
        assertThat(world.live).isEqualTo(30);
        assertThat(store.saved.moves()).isEmpty();
    }

    @Test
    void aPlayerWhoLeftLosesNothing() {
        world.afterReading = () -> {
            world.online = false;
            transfers.left(ANA);
        };
        assertThat(refused()).isEqualTo("Contract.NothingMoved");
        assertThat(everything()).isEqualTo(30);
    }

    @Test
    void theWrongItemsAreRefused() {
        world.worn = true;
        assertThat(refused()).isEqualTo("Contract.Worn");
        world.worn = false;
        world.itemId = "Dirt";
        assertThat(refused()).isEqualTo("Contract.WrongItem");
        world.live = 0;
        assertThat(refused()).isEqualTo("Contract.NothingHeld");
        world.playersSaved = false;
        assertThat(refused()).isEqualTo("Contract.PlayersNotSaved");
        assertThat(world.moves).isZero();
    }

    @Test
    void anotherMembersHandInIsNotPaidTwice() {
        // Bo's stack for the same payment is on its way when Ana hands in hers.
        joinsAna(BO);
        world.held = new CompletableFuture<>();
        transfers.handIn(BO, DEAL, Side.PAYER, Part.PAYMENT);
        assertThat(refused()).isEqualTo("Contract.NothingOwed");
        world.held.complete(null);
        assertThat(inContract()).isEqualTo(10);
    }

    @Test
    void aStackThatIsTooMuchByNowIsNotTaken() {
        joinsAna(BO);
        world.afterReading = () -> {
            world.afterReading = () -> {};
            world.live = 4;
            transfers.handIn(BO, DEAL, Side.PAYER, Part.PAYMENT).join();
            world.live = 30;
        };
        assertThat(refused()).isEqualTo("Contract.Changed");
        assertThat(world.live).isEqualTo(30);
        assertThat(inContract()).isEqualTo(4);
    }

    @Test
    void nothingIsCollectedWhileAHandInIsUnfinished() {
        waiting(1);
        uncertain();
        world.savesFail = false;

        assertThat(transfers.collect(ANA, list()).join()).isZero();

        assertThat(world.moves).isEqualTo(1);
        assertThat(store.saved.listOf(list())).hasSize(1);
    }

    @Test
    void twoPressesMoveOneStack() {
        world.held = new CompletableFuture<>();
        var first = pay();
        assertThat(refused()).isEqualTo("Contract.Moving");
        assertThat(seen()).isEqualTo(Seen.RUNNING);
        world.held.complete(null);

        assertThat(first.join().isSuccess()).isTrue();
        assertThat(world.moves).isEqualTo(1);
    }

    @Test
    void collectingNeverWritesOnTheThreadThatAsks() {
        waiting(1);
        List<Runnable> later = new ArrayList<>();
        transfers = new ItemTransfers(contracts, world, later::add, (message, cause) -> {});
        int before = store.saves;

        transfers.collect(ANA, list());

        assertThat(store.saves).isEqualTo(before);
        assertThat(later).hasSize(1);
    }

    @Test
    void aFullBagLeavesTheRestInTheList() {
        waiting(3);
        world.room = 50;

        assertThat(transfers.collect(ANA, list()).join()).isEqualTo(2);

        assertThat(world.live).isEqualTo(50);
        assertThat(store.saved.listOf(list())).hasSize(1);
        assertThat(store.saved.moves()).isEmpty();
    }

    @Test
    void aFailedPlayerSaveIsRetriedAndFinishesOnce() {
        uncertain();
        assertThat(seen()).isEqualTo(Seen.UNSAVED);
        assertThat(problems).hasSize(1);
        transfers.tick();
        assertThat(seen()).isEqualTo(Seen.UNSAVED);

        world.savesFail = false;
        transfers.tick();
        transfers.tick();

        assertThat(transfers.unfinished()).isEmpty();
        assertThat(world.moves).isEqualTo(1);
        assertThat(inContract()).isEqualTo(10);
        assertThat(world.file).isEqualTo(20);
    }

    @Test
    void theLivePlayerIsNeverReadAsIfItWereTheFile() {
        uncertain();
        // Changing worlds counts as joining too, and the number on the live player is already the new one.
        transfers.joined(ANA);
        transfers.tick();
        assertThat(seen()).isEqualTo(Seen.UNSAVED);

        transfers.left(ANA);
        transfers.tick();
        assertThat(seen()).isEqualTo(Seen.UNKNOWN);
    }

    @Test
    void leavingBeforeTheRetryWaitsForTheNextJoin() {
        uncertain();
        transfers.left(ANA);
        world.restart();
        world.savesFail = false;
        transfers.tick();
        assertThat(seen()).isEqualTo(Seen.UNKNOWN);

        transfers.joined(ANA);
        assertThat(seen()).isEqualTo(Seen.NOT_MOVED);
        settleAsSeen();
        assertThat(everything()).isEqualTo(30);
        assertThat(world.live).isEqualTo(30);
    }

    @Test
    void leavingWhileThePlayerIsBeingSavedIsNotRetried() {
        world.savesFail = true;
        world.beforeAnswer = () -> transfers.left(ANA);
        pay();
        assertThat(seen()).isEqualTo(Seen.UNKNOWN);
    }

    @Test
    void comingBackBeforeTheSaveAnswersProvesNothing() {
        world.savesFail = true;
        world.beforeAnswer = () -> {
            transfers.left(ANA);
            transfers.joined(ANA);
        };
        pay();
        transfers.tick();
        assertThat(seen()).isEqualTo(Seen.UNKNOWN);
    }

    @Test
    void aFailedWriteOfOurOwnFinishesLaterWithoutMovingAgain() {
        world.beforeAnswer = () -> store.refuses = true;
        assertThat(refused()).isEqualTo("Contract.NotSavedYet");
        assertThat(seen()).isEqualTo(Seen.MOVED);
        transfers.tick();
        assertThat(seen()).isEqualTo(Seen.MOVED);

        store.refuses = false;
        transfers.tick();

        assertThat(transfers.unfinished()).isEmpty();
        assertThat(world.moves).isEqualTo(1);
        assertThat(inContract()).isEqualTo(10);
    }

    @Test
    void anAnswerAgainstThePlayersFileIsRefused() {
        world.stop = Stop.AFTER_THE_PLAYERS_FILE;
        pay();
        restart();
        transfers.joined(ANA);
        assertThat(seen()).isEqualTo(Seen.MOVED);
        assertThat(transfers.settle(number(), false, "Cy").error().code()).isEqualTo("Contract.FileSaysMoved");
        settleAsSeen();

        store.saved = new SavedContracts(List.of(delivery()));
        services();
        world.liveNumber = 0;
        world.fileNumber = 0;
        world.stop = Stop.AFTER_THE_BAG;
        pay();
        restart();
        transfers.joined(ANA);
        assertThat(seen()).isEqualTo(Seen.NOT_MOVED);
        assertThat(transfers.settle(number(), true, "Cy").error().code()).isEqualTo("Contract.FileSaysNotMoved");
    }

    @Test
    void aMoveThatIsStillBeingSavedCannotBeSettled() {
        uncertain();
        assertThat(transfers.settle(number(), true, "Cy").error().code()).isEqualTo("Contract.StillMoving");
        assertThat(transfers.settle(number(), false, "Cy").error().code()).isEqualTo("Contract.StillMoving");
        assertThat(transfers.settle(1, false, "Cy").error().code()).isEqualTo("Contract.NoSuchMove");
    }

    @Test
    void anUnknownMoveTakesEitherAnswer() {
        world.stop = Stop.AFTER_THE_PLAYERS_FILE;
        pay();
        restart();
        assertThat(seen()).isEqualTo(Seen.UNKNOWN);
        assertThat(transfers.settle(number(), true, "Cy").isSuccess()).isTrue();
        assertThat(inContract()).isEqualTo(10);
    }

    @Test
    void settledAfterTheContractEndedGoesToTheGroupsList() {
        world.stop = Stop.AFTER_THE_PLAYERS_FILE;
        pay();
        restart();
        transfers.joined(ANA);
        contracts.withdraw(ANA, ana, DEAL);
        settleAsSeen();

        assertThat(inContract()).isZero();
        assertThat(store.saved.listOf(list())).hasSize(1);
    }

    @Test
    void aGroupThatIsGoneLeavesItsListToItsLastOwner() {
        waiting(2);
        contracts.withdraw(ANA, ana, DEAL);
        groups.disband(ANA, ana);
        contracts.tick();

        assertThat(store.saved.listOf(list())).isEmpty();
        assertThat(store.saved.listOf(SavedContracts.ofPlayer(ANA.value()))).hasSize(2);
        assertThat(transfers.collect(ANA, SavedContracts.ofPlayer(ANA.value())).join())
                .isEqualTo(2);
    }

    @Test
    void numbersStillRiseWhenTheContractsFileIsLost() {
        pay().join();
        assertThat(world.fileNumber).isGreaterThanOrEqualTo(clock.millis());
    }
}
