package net.ofatech.helixcore.application.contract;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static net.ofatech.helixcore.application.contract.ContractWorld.BO;
import static net.ofatech.helixcore.application.contract.ContractWorld.DEE;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import org.junit.jupiter.api.Test;

class ContractLimitsTest {

    private static final Contract.Offer PEACE =
            new Contract.Offer(Contract.NON_AGGRESSION, Side.PAYER, List.of(), "", 0, 7);

    private final ContractWorld world = new ContractWorld();

    private Result<Contract> anaOffersBo() {
        return world.contracts.offer(ANA, world.ana, world.bo, PEACE);
    }

    @Test
    void oneGroupHasAtMostThreeOpenOffersToAnother() {
        String first = anaOffersBo().value().id();
        anaOffersBo();
        assertThat(anaOffersBo().isSuccess()).isTrue();

        assertThat(anaOffersBo().error().code()).isEqualTo("Contract.TooManyToThem");
        assertThat(world.contracts.offer(ANA, world.ana, world.cy, PEACE).isSuccess())
                .as("another group")
                .isTrue();
        assertThat(world.contracts.offer(BO, world.bo, world.ana, PEACE).isSuccess())
                .as("their own offers")
                .isTrue();

        world.contracts.withdraw(ANA, world.ana, first);
        assertThat(anaOffersBo().isSuccess()).isTrue();
    }

    @Test
    void aMoveWithNoAnswerIsLoggedOnceAndShownAsStuck() {
        world.offerDelivery();
        world.answer = new CompletableFuture<>();
        world.commands.handIn(ANA, "1");

        world.after(Duration.ofSeconds(59));
        world.transfers.tick();
        assertThat(world.problems).isEmpty();
        assertThat(world.admin.moves(BO)).contains("still going on");

        world.after(Duration.ofSeconds(1));
        world.transfers.tick();
        world.transfers.tick();

        long number = world.contracts.unfinishedMoves().getFirst().move().number();
        assertThat(world.problems)
                .singleElement()
                .asString()
                .contains("move " + number, ANA.value().toString());
        assertThat(world.admin.moves(BO)).contains("stuck");
        assertThat(world.contracts.unfinishedMoves()).hasSize(1);
    }

    @Test
    void aSaveOfThePlayerWithNoAnswerIsNotRepeatedAndShownAsStuck() {
        world.offerDelivery();
        world.answer = CompletableFuture.failedFuture(new IllegalStateException("disk full"));
        world.commands.handIn(ANA, "1");
        world.saving = new CompletableFuture<>();

        world.transfers.tick();
        world.after(Duration.ofSeconds(60));
        world.transfers.tick();
        world.transfers.tick();

        assertThat(world.playerSaves).isEqualTo(1);
        assertThat(world.problems).filteredOn(line -> line.contains("stuck")).hasSize(1);
        assertThat(world.admin.moves(BO)).contains("stuck");

        world.saving.complete(false);
        world.saving = CompletableFuture.completedFuture(true);
        world.transfers.tick();
        assertThat(world.contracts.unfinishedMoves()).isEmpty();
    }

    @Test
    void adminsAreToldOfDamagedEntries() {
        assertThat(world.admin.damaged(net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID())))
                .isEmpty();

        world.store.damaged = 2;

        assertThat(world.admin.damaged(net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID())))
                .contains("2", "contracts.json");
    }

    @Test
    void theItemsOfAGroupThatEndsRightAfterAHandoverGoToItsNewLead() {
        world.offerDelivery();
        world.commands.handIn(ANA, "1");
        world.commands.withdraw(ANA, "1");
        assertThat(world.waitingFor(world.ana)).isEqualTo(1);

        assertThat(world.groups.transfer(ANA, world.ana, DEE).isSuccess()).isTrue();
        assertThat(world.groups.disband(DEE, world.ana).isSuccess()).isTrue();
        world.contracts.tick();

        assertThat(world.store.saved.listOf(SavedContracts.ofPlayer(DEE.value())))
                .hasSize(1);
    }

    private void holdsAPayment() {
        world.offerDelivery();
        world.commands.handIn(ANA, "1");
        world.commands.withdraw(ANA, "1");
    }

    @Test
    void theNewLeadGetsTheItemsEvenWhenTheNewsIsLate() {
        holdsAPayment();
        List<Runnable> news = new java.util.ArrayList<>();
        world.groups.announce(news::add, (message, cause) -> {});

        world.groups.transfer(ANA, world.ana, DEE);
        world.groups.disband(DEE, world.ana);
        news.forEach(Runnable::run);
        world.contracts.tick();

        assertThat(world.store.saved.listOf(SavedContracts.ofPlayer(DEE.value())))
                .hasSize(1);
    }

    @Test
    void theHeirOfALeadWhoLeftGetsTheItems() {
        // Joins after Dee and has the lower id, so only the join time makes Dee the heir.
        var newcomer = net.ofatech.controlcore.domain.model.PlayerId.of(new java.util.UUID(0, 0));
        world.groups.load(newcomer);
        world.pass(java.time.Duration.ofSeconds(10));
        world.groups.invite(ANA, world.ana, newcomer).value();
        world.groups.accept(newcomer, world.ana).value();
        holdsAPayment();

        assertThat(world.groups.leave(ANA, world.ana).isSuccess()).isTrue();
        assertThat(world.groups.find(world.ana).orElseThrow().owner()).isEqualTo(DEE.value());
        world.groups.disband(DEE, world.ana).value();
        world.contracts.tick();

        assertThat(world.store.saved.listOf(SavedContracts.ofPlayer(DEE.value())))
                .hasSize(1);
        assertThat(world.store.saved.listOf(SavedContracts.ofPlayer(newcomer.value())))
                .isEmpty();
    }

    @Test
    void whoLedAGroupThatEndedIsForgottenOnceTheContractsKnow() {
        world.signedPeace();
        world.groups.disband(ANA, world.ana).value();
        world.groups.disband(ContractWorld.CY, world.cy).value();
        world.contracts.tick();

        assertThat(world.groups.lastOwner(world.ana)).isEmpty();
        assertThat(world.groups.lastOwner(world.cy)).as("no contract at all").isEmpty();
        assertThat(world.latest().history().getLast().text()).contains("disbanding");
    }

    @Test
    void aKillWhileTheSigningIsBeingWrittenIsCounted() {
        List<Runnable> counting = new java.util.ArrayList<>();
        world.contracts.countsOn(counting::add);
        anaOffersBo();
        world.contracts.sign(ANA, world.ana, world.latest().id()).value();
        world.store.whileSaving = () -> {
            world.store.whileSaving = () -> {};
            world.contracts.killed(ANA, BO);
        };

        world.contracts.sign(BO, world.bo, world.latest().id()).value();
        List.copyOf(counting).forEach(Runnable::run);

        assertThat(world.latest().history().getLast().text()).contains("killing a member of Bo Clan");
    }
}
