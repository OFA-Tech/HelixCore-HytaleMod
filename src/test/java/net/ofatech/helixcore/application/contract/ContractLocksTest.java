package net.ofatech.helixcore.application.contract;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static net.ofatech.helixcore.application.contract.ContractWorld.BO;
import static net.ofatech.helixcore.application.contract.ContractWorld.CY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.FactionsApi;
import net.ofatech.helixcore.application.Locks;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Contracts take their own lock first and the groups' lock only to look and to mark, never around a write. */
@Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ContractLocksTest {

    private static final Contract.Offer PEACE =
            new Contract.Offer(Contract.NON_AGGRESSION, Side.PAYER, List.of(), "", 0, 7);

    private final ContractWorld world = new ContractWorld();
    private final FactionsApi factions = world.groups.factions();
    private final CountDownLatch writing = new CountDownLatch(1);
    private final CountDownLatch go = new CountDownLatch(1);

    private Contract.Offer hired() {
        return new Contract.Offer(
                Contract.HIRED_FIGHTERS,
                Side.PAYER,
                List.of(new Contract.Owed(Side.PAYER, Contract.Part.PAYMENT, "Gold", 10)),
                world.cy,
                3,
                7);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    /** Starts it on its own thread and stops it in the middle of its write until {@link #go}. */
    private <T> CompletableFuture<T> heldInItsWrite(Supplier<T> does) {
        world.store.whileSaving = () -> {
            world.store.whileSaving = () -> {};
            writing.countDown();
            await(go);
        };
        CompletableFuture<T> result = CompletableFuture.supplyAsync(does);
        await(writing);
        return result;
    }

    /** Starts it on its own thread and returns once it waits for the contract lock. */
    private <T> CompletableFuture<T> waitingForTheContracts(Supplier<T> does) throws InterruptedException {
        CompletableFuture<T> result = new CompletableFuture<>();
        Thread thread = new Thread(() -> result.complete(does.get()));
        thread.start();
        while (thread.getState() != Thread.State.BLOCKED) {
            assertThat(result).isNotDone();
            Thread.sleep(1);
        }
        return result;
    }

    private void pact(String other, PlayerId owner) {
        factions.invite(ANA, world.ana, other, "Pact").value();
        factions.accept(owner, other, world.ana).value();
    }

    private String offeredAndSignedByCy() {
        String id = world.contracts.offer(CY, world.cy, world.bo, PEACE).value().id();
        world.contracts.sign(CY, world.cy, id).value();
        return id;
    }

    @Test
    void aWarIsRefusedWhileTheDealIsBeingWritten() {
        pact(world.cy, CY);
        String id = offeredAndSignedByCy();
        var signing = heldInItsWrite(() -> world.contracts.sign(BO, world.bo, id));

        assertThat(world.groups.war(ANA, world.ana, world.bo).error().code()).isEqualTo("Faction.NonAggression");

        go.countDown();
        assertThat(signing.join().isSuccess()).isTrue();
    }

    @Test
    void aJoinIsRefusedWhileTheOfferOfHiredFightersIsBeingWritten() {
        factions.invite(BO, world.bo, world.cy, "Pact").value();
        var offering = heldInItsWrite(() -> world.contracts.offer(ANA, world.ana, world.bo, hired()));

        assertThat(factions.accept(CY, world.cy, world.bo).error().code()).isEqualTo("Faction.HiredFighters");

        go.countDown();
        assertThat(offering.join().isSuccess()).isTrue();
    }

    @Test
    void aKillAndAReadReturnWhileAContractIsBeingWritten() {
        world.contracts.countsOn(counting -> {});
        world.signedPeace();
        var offering = heldInItsWrite(() -> world.contracts.offer(ANA, world.ana, world.cy, PEACE));

        CompletableFuture.runAsync(() -> world.contracts.killed(ANA, BO)).join();
        assertThat(CompletableFuture.supplyAsync(world.contracts::all).join()).hasSize(1);

        go.countDown();
        offering.join();
    }

    @Test
    void afterAFailedWriteWarAndJoiningArePossibleAgain() {
        pact(world.cy, CY);
        String id = offeredAndSignedByCy();
        var signing = heldInItsWrite(() -> world.contracts.sign(BO, world.bo, id));
        world.store.failing = 1;
        go.countDown();
        assertThat(signing.join().error().code()).isEqualTo("Contract.NotSaved");

        assertThat(world.groups.war(ANA, world.ana, world.bo).isSuccess()).isTrue();
    }

    @Test
    void aWriteThatThrowsLeavesNoMarkBehind() {
        factions.invite(BO, world.bo, world.cy, "Pact").value();
        world.store.whileSaving = () -> {
            throw new IllegalStateException("disk");
        };
        assertThatThrownBy(() -> world.contracts.offer(ANA, world.ana, world.bo, hired()))
                .hasMessage("disk");
        world.store.whileSaving = () -> {};

        assertThat(factions.accept(CY, world.cy, world.bo).isSuccess()).isTrue();
    }

    @Test
    void aWarDeclaredJustBeforeTheCheckStopsTheSigning() throws InterruptedException {
        String id =
                world.contracts.offer(ANA, world.ana, world.bo, PEACE).value().id();
        world.contracts.sign(ANA, world.ana, id).value();
        var holder = heldInItsWrite(() -> world.contracts.offer(ANA, world.ana, world.cy, PEACE));
        var signing = waitingForTheContracts(() -> world.contracts.sign(BO, world.bo, id));

        world.groups.war(ANA, world.ana, world.bo).value();
        go.countDown();

        holder.join();
        assertThat(signing.join().error().code()).isEqualTo("Contract.AtWar");
    }

    @Test
    void aWarDeclaredJustBeforeTheCheckStopsTheOffer() throws InterruptedException {
        var holder = heldInItsWrite(() -> world.contracts.offer(ANA, world.ana, world.cy, PEACE));
        var offering = waitingForTheContracts(() -> world.contracts.offer(ANA, world.ana, world.bo, PEACE));

        world.groups.war(ANA, world.ana, world.bo).value();
        go.countDown();

        holder.join();
        assertThat(offering.join().error().code()).isEqualTo("Contract.AtWar");
    }

    @Test
    void aJoinJustBeforeTheCheckStopsTheOffer() throws InterruptedException {
        factions.invite(BO, world.bo, world.cy, "Pact").value();
        var holder = heldInItsWrite(() -> world.contracts.offer(ANA, world.ana, world.cy, PEACE));
        var offering = waitingForTheContracts(() -> world.contracts.offer(ANA, world.ana, world.bo, hired()));

        factions.accept(CY, world.cy, world.bo).value();
        go.countDown();

        holder.join();
        assertThat(offering.join().error().code()).isEqualTo("Contract.SameFaction");
    }

    @Test
    void askingForTheContractLockUnderTheGroupLockFails() {
        AtomicReference<Result<Contract>> result = new AtomicReference<>();
        synchronized (world.groups) {
            assertThatThrownBy(() -> result.set(world.contracts.cancelByAdmin("none")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("group lock");
            // Reading takes no lock, so a mod may ask from anywhere.
            assertThat(world.contracts.all()).isEmpty();
            assertThat(world.contracts.find("none")).isEmpty();
        }
    }

    @Test
    void theContractLockIsTakenInOnePlaceOnly() throws IOException {
        Path source = Path.of("src/main/java/net/ofatech/helixcore/application/contract/ContractService.java");

        assertThat(Files.readAllLines(source).stream()
                        .map(String::strip)
                        .filter(line -> !line.startsWith("/") && !line.startsWith("*"))
                        .filter(line -> line.contains("synchronized")))
                .containsExactly("synchronized (this) {", "synchronized (groups) {");
    }

    @Test
    void somebodyWhoLostTheRightBeforeTheCheckCannotSignOrOffer() throws InterruptedException {
        String id =
                world.contracts.offer(BO, world.bo, world.ana, PEACE).value().id();
        var holder = heldInItsWrite(() -> world.contracts.offer(CY, world.cy, world.bo, PEACE));
        var signing = waitingForTheContracts(() -> world.contracts.sign(ANA, world.ana, id));
        var offering = waitingForTheContracts(() -> world.contracts.offer(ANA, world.ana, world.cy, PEACE));

        world.groups.transfer(ANA, world.ana, ContractWorld.DEE).value();
        go.countDown();

        holder.join();
        assertThat(signing.join().isSuccess()).isFalse();
        assertThat(offering.join().isSuccess()).isFalse();
    }

    @Test
    void somebodyWhoLostTheRightBeforeTheLockCannotWithdrawCancelOrHandIn() throws InterruptedException {
        String offered =
                world.contracts.offer(BO, world.bo, world.ana, PEACE).value().id();
        String signed =
                world.contracts.offer(ANA, world.ana, world.bo, PEACE).value().id();
        world.contracts.sign(ANA, world.ana, signed).value();
        world.contracts.sign(BO, world.bo, signed).value();
        var holder = heldInItsWrite(() -> world.contracts.offer(CY, world.cy, world.bo, PEACE));
        var withdrawing = waitingForTheContracts(() -> world.contracts.withdraw(ANA, world.ana, offered));
        var cancelling = waitingForTheContracts(() -> world.contracts.cancel(ANA, world.ana, signed));

        world.groups.transfer(ANA, world.ana, ContractWorld.DEE).value();
        go.countDown();

        holder.join();
        assertThat(withdrawing.join().isSuccess()).isFalse();
        assertThat(cancelling.join().isSuccess()).isFalse();
    }

    @Test
    void aKillJustBeforeTheLastSignatureDoesNotCountAndOneJustAfterDoes() {
        String id =
                world.contracts.offer(ANA, world.ana, world.bo, PEACE).value().id();
        world.contracts.sign(ANA, world.ana, id).value();

        world.contracts.killed(ANA, BO);
        world.contracts.sign(BO, world.bo, id).value();
        world.contracts.tick();
        assertThat(world.latest().state()).isEqualTo(Contract.State.SIGNED);

        world.contracts.killed(ANA, BO);
        world.contracts.tick();
        assertThat(world.latest().state()).isEqualTo(Contract.State.BROKEN);
    }

    @Test
    void aSignatureIsTimedWhenKillsStartToCount() throws InterruptedException {
        String id =
                world.contracts.offer(ANA, world.ana, world.bo, PEACE).value().id();
        world.contracts.sign(ANA, world.ana, id).value();
        CountDownLatch held = new CountDownLatch(1);
        // Asked last before the signature is written: from here the groups' lock is somebody else's.
        world.contracts.rules(new ContractRules() {
            @Override
            public int offerDays() {
                return 7;
            }

            @Override
            public int openAtOnce() {
                new Thread(() -> {
                            synchronized (world.groups) {
                                held.countDown();
                                await(go);
                            }
                        })
                        .start();
                await(held);
                return 10;
            }

            @Override
            public boolean items() {
                return true;
            }
        });
        var signing = waitingForTheContracts(() -> world.contracts.sign(BO, world.bo, id));
        world.pass(java.time.Duration.ofMinutes(5));
        go.countDown();

        assertThat(signing.join().value().signedAt()).isEqualTo(world.time().getEpochSecond());
    }

    @Test
    void listenersAreToldWithNoLockHeld() {
        List<String> locked = new ArrayList<>();
        List<Object> heard = new ArrayList<>();
        world.contracts.onChange(change -> {
            Locks.note(locked, "listener");
            heard.add(change);
        });

        offeredAndSignedByCy();

        assertThat(heard).isNotEmpty();
        Locks.assertNone(locked);
    }
}
