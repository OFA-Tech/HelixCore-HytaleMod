package net.ofatech.helixcore.application.contract;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.summingInt;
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
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Held;
import net.ofatech.helixcore.domain.model.contract.Contract.Owed;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.ItemMover;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Contracts that hold items: Ana pays 10 gold for 64 iron, and Bo leaves a deposit of 2 gems. */
// In its own thread, because join() cannot be interrupted.
@Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class DeliveryTest {

    private static final PlayerId ANA = player(1);
    private static final PlayerId BO = player(2);
    private static final PlayerId CY = player(3);

    /** What each player holds, and how many stacks they were given. */
    private static final class Hands implements ItemMover {

        final Map<PlayerId, Stack> hands = new HashMap<>();
        final Map<PlayerId, Integer> given = new HashMap<>();
        /** Set to hold back what a hand-in answers. */
        CompletableFuture<Boolean> answer = CompletableFuture.completedFuture(true);

        @Override
        public CompletableFuture<Result<Stack>> inHand(PlayerId player, int most) {
            Stack hand = hands.get(player);
            return CompletableFuture.completedFuture(
                    hand == null
                            ? Result.failure(Error.validation("Contract.NothingHeld", "Nothing"))
                            : Result.success(new Stack(hand.item(), Math.min(hand.count(), most), false)));
        }

        @Override
        public CompletableFuture<Boolean> take(PlayerId player, Stack exactly, long number) {
            return answer;
        }

        @Override
        public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
            given.merge(player, 1, Integer::sum);
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Boolean> save(PlayerId player) {
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Optional<Long>> lastNumber(PlayerId player) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
    }

    private final MemoryGroupStore groupStore = new MemoryGroupStore();
    private final MemoryContractStore store = new MemoryContractStore();
    private final Hands hands = new Hands();
    private final List<String> heard = new ArrayList<>();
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
    private boolean items = true;
    private GroupService groups;
    private ContractService contracts;
    private String ana;
    private String bo;

    private static PlayerId player(long number) {
        return PlayerId.of(new UUID(0, number));
    }

    @BeforeEach
    void start() {
        groups = groups();
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        contracts = contracts();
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
                List.of("member", "officer", "chief"),
                false,
                true,
                0,
                3,
                true,
                Map.of(Group.Permission.CONTRACTS, "officer")));
        List.of(ANA, BO, CY).forEach(service::load);
        return service;
    }

    private ContractService contracts() {
        ContractService service = new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> false);
        service.rules(new ContractRules() {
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
                return items;
            }
        });
        service.movesWith(new ItemTransfers(service, hands, Runnable::run, (message, cause) -> {}));
        service.onChange(change -> heard.add(change.step().name()));
        return service;
    }

    private void after(Duration time) {
        now = now.plus(time);
        contracts.tick();
    }

    private Contract offered() {
        return contracts
                .offer(
                        ANA,
                        ana,
                        bo,
                        new Contract.Offer(
                                Contract.DELIVERY,
                                Side.PAYER,
                                List.of(
                                        new Owed(Side.PAYER, Part.PAYMENT, "Gold", 10),
                                        new Owed(Side.DOER, Part.DEPOSIT, "Gem", 2),
                                        new Owed(Side.DOER, Part.GOODS, "Iron", 64)),
                                "",
                                0,
                                7))
                .value();
    }

    private Result<Contract> handIn(PlayerId player, String groupId, Contract contract, String itemId, int count) {
        hands.hands.put(player, new ItemMover.Stack(new Stored(itemId, "{}"), count, false));
        return contracts.handIn(player, groupId, contract.id()).join();
    }

    private Contract paidUp() {
        Contract offer = offered();
        handIn(ANA, ana, offer, "Gold", 10);
        handIn(BO, bo, offer, "Gem", 2);
        return latest(offer);
    }

    private Contract signed() {
        Contract offer = paidUp();
        contracts.sign(ANA, ana, offer.id());
        return contracts.sign(BO, bo, offer.id()).value();
    }

    /** Non-aggression for which Bo leaves 5 gold. */
    private Contract peace() {
        Contract offer = contracts
                .offer(
                        BO,
                        bo,
                        ana,
                        new Contract.Offer(
                                Contract.NON_AGGRESSION,
                                Side.DOER,
                                List.of(new Owed(Side.DOER, Part.DEPOSIT, "Gold", 5)),
                                "",
                                0,
                                7))
                .value();
        handIn(BO, bo, offer, "Gold", 5);
        contracts.sign(ANA, ana, offer.id());
        return contracts.sign(BO, bo, offer.id()).value();
    }

    private Contract latest(Contract contract) {
        return contracts.find(contract.id()).orElseThrow();
    }

    private State state(Contract contract) {
        return latest(contract).state();
    }

    private Map<String, Integer> waiting(String owner) {
        return contracts.collections().getOrDefault(owner, List.of()).stream()
                .collect(groupingBy(held -> held.item().itemId(), summingInt(Held::count)));
    }

    private Map<String, Integer> waitingFor(String groupId) {
        return waiting(SavedContracts.ofGroup(groupId));
    }

    @Test
    void itIsSignedOnlyOnceBothHandedInWhatTheyOwe() {
        Contract offer = offered();
        assertThat(contracts.sign(ANA, ana, offer.id()).error().code()).isEqualTo("Contract.NotPaidUp");
        assertThat(handIn(ANA, ana, offer, "Gold", 10).isSuccess()).isTrue();
        assertThat(contracts.sign(ANA, ana, offer.id()).error().code()).isEqualTo("Contract.NotPaidUp");
        assertThat(handIn(BO, bo, offer, "Gem", 2).isSuccess()).isTrue();

        contracts.sign(ANA, ana, offer.id());
        assertThat(contracts.sign(BO, bo, offer.id()).value().state()).isEqualTo(State.SIGNED);
    }

    @Test
    void goodsAreTakenOnlyAfterTheSigning() {
        Contract offer = paidUp();
        assertThat(handIn(BO, bo, offer, "Iron", 64).error().code()).isEqualTo("Contract.NothingOwed");

        contracts.sign(ANA, ana, offer.id());
        contracts.sign(BO, bo, offer.id());

        assertThat(handIn(ANA, ana, offer, "Gold", 10).error().code()).isEqualTo("Contract.NothingOwed");
        assertThat(handIn(BO, bo, offer, "Iron", 1).isSuccess()).isTrue();
    }

    @Test
    void onlyWhoMaySignHandsInAndCollects() {
        groups.invite(BO, bo, CY);
        groups.accept(CY, bo);
        Contract offer = offered();

        assertThat(handIn(CY, bo, offer, "Gem", 2).error().code()).isEqualTo("Group.NoPermission");
        handIn(BO, bo, offer, "Gem", 2);
        contracts.withdraw(BO, bo, offer.id());

        assertThat(contracts.collect(CY, bo).join().error().code()).isEqualTo("Group.NoPermission");
        assertThat(waitingFor(bo)).containsOnly(Map.entry("Gem", 2));
        assertThat(contracts.collect(BO, bo).join().value()).isEqualTo(1);
        assertThat(waitingFor(bo)).isEmpty();
        assertThat(hands.given).containsOnly(Map.entry(BO, 1));
    }

    @Test
    void withdrawingGivesEachGroupItsOwnBackInOneWrite() {
        Contract offer = paidUp();
        int before = store.saves;

        contracts.withdraw(BO, bo, offer.id());

        assertThat(store.saves).isEqualTo(before + 1);
        assertThat(waitingFor(ana)).containsOnly(Map.entry("Gold", 10));
        assertThat(waitingFor(bo)).containsOnly(Map.entry("Gem", 2));
        assertThat(latest(offer).held()).isEmpty();
    }

    @Test
    void anOfferThatExpiresGivesEverythingBack() {
        Contract offer = paidUp();

        after(Duration.ofDays(7));

        assertThat(state(offer)).isEqualTo(State.EXPIRED);
        assertThat(waitingFor(ana)).containsOnly(Map.entry("Gold", 10));
        assertThat(waitingFor(bo)).containsOnly(Map.entry("Gem", 2));
    }

    @Test
    void theLastGoodsFulfilIt() {
        Contract contract = signed();
        heard.clear();

        handIn(BO, bo, contract, "Iron", 30);
        handIn(BO, bo, contract, "Iron", 30);
        assertThat(state(contract)).isEqualTo(State.SIGNED);
        Contract done = handIn(BO, bo, contract, "Iron", 30).value();

        assertThat(done.state()).isEqualTo(State.FULFILLED);
        assertThat(heard).containsExactly("PROGRESS", "PROGRESS", "PROGRESS", "ENDED");
        assertThat(waitingFor(ana)).containsOnly(Map.entry("Iron", 64));
        assertThat(waitingFor(bo)).containsOnly(Map.entry("Gold", 10), Map.entry("Gem", 2));
    }

    @Test
    void theEndDateBreaksItAndTheGoodsGoBack() {
        Contract contract = signed();
        handIn(BO, bo, contract, "Iron", 30);

        after(Duration.ofDays(7).minusSeconds(1));
        assertThat(state(contract)).isEqualTo(State.SIGNED);
        after(Duration.ofSeconds(1));

        assertThat(state(contract)).isEqualTo(State.BROKEN);
        assertThat(waitingFor(ana)).containsOnly(Map.entry("Gold", 10), Map.entry("Gem", 2));
        assertThat(waitingFor(bo)).containsOnly(Map.entry("Iron", 30));
    }

    @Test
    void goodsOnTheirWayHoldBackTheEndDate() {
        Contract contract = signed();
        hands.answer = new CompletableFuture<>();
        hands.hands.put(BO, new ItemMover.Stack(new Stored("Iron", "{}"), 64, false));
        contracts.handIn(BO, bo, contract.id());

        after(Duration.ofDays(8));
        assertThat(state(contract)).isEqualTo(State.SIGNED);

        hands.answer.complete(true);
        assertThat(state(contract)).isEqualTo(State.FULFILLED);
    }

    @Test
    void goodsThatNeverArrivedHoldBackNothing() {
        Contract contract = signed();
        hands.answer = new CompletableFuture<>();
        hands.hands.put(BO, new ItemMover.Stack(new Stored("Iron", "{}"), 64, false));
        contracts.handIn(BO, bo, contract.id());
        after(Duration.ofDays(8));

        hands.answer.complete(false);
        contracts.tick();

        assertThat(state(contract)).isEqualTo(State.BROKEN);
    }

    @Test
    void nothingIsTakenAfterTheEndDate() {
        Contract contract = signed();
        // Before the tick that ends it.
        now = now.plus(Duration.ofDays(7));

        assertThat(handIn(BO, bo, contract, "Iron", 64).error().code()).isEqualTo("Contract.WrongState");
    }

    @Test
    void goodsOnTheirWayLetNoOthersInAfterTheEndDate() {
        Contract contract = signed();
        groups.invite(BO, bo, CY);
        groups.accept(CY, bo);
        assertThat(groups.promote(BO, bo, CY, true).isSuccess()).isTrue();
        hands.answer = new CompletableFuture<>();
        hands.hands.put(BO, new ItemMover.Stack(new Stored("Iron", "{}"), 30, false));
        contracts.handIn(BO, bo, contract.id());
        after(Duration.ofDays(8));

        assertThat(handIn(CY, bo, contract, "Iron", 34).error().code()).isEqualTo("Contract.WrongState");
    }

    @Test
    void breakingThePeaceLosesTheDeposit() {
        Contract contract = peace();

        groups.war(BO, bo, ana);
        contracts.tick();

        assertThat(state(contract)).isEqualTo(State.BROKEN);
        assertThat(waitingFor(ana)).containsOnly(Map.entry("Gold", 5));
        assertThat(waitingFor(bo)).isEmpty();
    }

    @Test
    void keepingThePeaceGivesTheDepositBack() {
        peace();

        after(Duration.ofDays(7));

        assertThat(waitingFor(bo)).containsOnly(Map.entry("Gold", 5));
    }

    @Test
    void aPayerThatDisbandsStillPays() {
        Contract contract = signed();
        handIn(BO, bo, contract, "Iron", 30);

        groups.disband(ANA, ana);
        contracts.tick();

        assertThat(waitingFor(bo)).containsOnly(Map.entry("Gold", 10), Map.entry("Gem", 2), Map.entry("Iron", 30));
    }

    @Test
    void theLastOwnerCollectsForAGroupThatIsGone() {
        Contract contract = signed();
        handIn(BO, bo, contract, "Iron", 30);

        groups.disband(BO, bo);
        contracts.tick();

        assertThat(waitingFor(bo)).isEmpty();
        assertThat(waiting(SavedContracts.ofPlayer(BO.value()))).containsOnly(Map.entry("Iron", 30));
        assertThat(waitingFor(ana)).containsOnly(Map.entry("Gold", 10), Map.entry("Gem", 2));
        assertThat(contracts.collect(BO, "").join().value()).isEqualTo(1);
    }

    @Test
    void aDamagedGroupFreezesItEvenWhenEverythingIsDelivered() {
        Contract contract = signed();
        groupStore.saved = new SavedGroups(
                groupStore.saved.groups().stream()
                        .filter(group -> !group.id().equals(ana))
                        .toList(),
                List.of());
        groupStore.unread.add(ana);
        groups = groups();
        contracts = contracts();

        assertThat(handIn(BO, bo, contract, "Iron", 64).isSuccess()).isTrue();
        after(Duration.ofDays(8));

        assertThat(state(contract)).isEqualTo(State.SIGNED);
        assertThat(contracts.collections()).isEmpty();
    }

    @Test
    void whileItemsAreOffNothingNewBegins() {
        Contract offer = paidUp();
        items = false;

        assertThat(contracts.offer(ANA, ana, bo, offer.offer()).error().code()).isEqualTo("Contract.ItemsOff");
        assertThat(handIn(ANA, ana, offer, "Gold", 10).error().code()).isEqualTo("Contract.ItemsOff");
        assertThat(contracts.sign(ANA, ana, offer.id()).error().code()).isEqualTo("Contract.ItemsOff");
    }

    @Test
    void anOpenDeliveryIsCancelledAtItsEndDateWhileItemsAreOff() {
        Contract contract = signed();
        handIn(BO, bo, contract, "Iron", 30);
        items = false;

        after(Duration.ofDays(7));

        // Nobody could deliver, so nobody broke it.
        assertThat(state(contract)).isEqualTo(State.CANCELLED);
        assertThat(waitingFor(ana)).containsOnly(Map.entry("Gold", 10));
        assertThat(waitingFor(bo)).containsOnly(Map.entry("Gem", 2), Map.entry("Iron", 30));
        assertThat(contracts.collect(BO, bo).join().value()).isEqualTo(2);
    }

    @Test
    void openContractsStillBreakAndCancelWhileItemsAreOff() {
        Contract contract = signed();
        Contract peace = peace();
        items = false;

        groups.war(BO, bo, ana);
        contracts.tick();
        contracts.cancel(ANA, ana, contract.id());
        contracts.cancel(BO, bo, contract.id());

        assertThat(state(peace)).isEqualTo(State.BROKEN);
        assertThat(state(contract)).isEqualTo(State.CANCELLED);
        assertThat(waitingFor(ana)).containsOnly(Map.entry("Gold", 15));
        assertThat(waitingFor(bo)).containsOnly(Map.entry("Gem", 2));
        assertThat(contracts.collect(ANA, ana).join().value()).isEqualTo(2);
    }

    @Test
    void anEndingThatCannotBeSavedPaysNothing() {
        Contract contract = signed();
        store.refuses = true;

        assertThat(contracts.cancelByAdmin(contract.id()).error().code()).isEqualTo("Contract.NotSaved");

        assertThat(contracts.collections()).isEmpty();
        assertThat(latest(contract)).isEqualTo(contract);
    }
}
