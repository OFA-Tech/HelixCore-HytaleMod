package net.ofatech.helixcore.application.contract;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static net.ofatech.helixcore.application.contract.ContractWorld.BO;
import static net.ofatech.helixcore.application.contract.ContractWorld.CY;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import org.junit.jupiter.api.Test;

/** What admins can do about contracts and about item moves a crash left behind. Cy is the admin. */
class ContractAdminTest {

    private final ContractWorld world = new ContractWorld();
    private final ContractAdmin admin = world.admin;

    @Test
    void anAdminEndsTheContractTheyWereShown() {
        assertThat(admin.contracts(CY)).isEqualTo("There are no open contracts.");
        String first = world.signedPeace().id();
        assertThat(admin.contracts(CY)).startsWith("1. Non-aggression between Ana Clan and Bo Clan");
        world.after(Duration.ofSeconds(1));
        world.commands.peace(CY, BO, "Bo", "3", "", "", "");

        assertThat(admin.end(CY, "1")).contains("An admin cancelled it");
        assertThat(world.contracts.find(first).orElseThrow().state()).isEqualTo(State.CANCELLED);
        assertThat(world.latest().state()).isEqualTo(State.OFFERED);

        assertThat(admin.end(CY, "1")).contains("not possible");
        assertThat(admin.end(CY, "2")).contains("list you were shown");
        assertThat(admin.end(ANA, "1")).as("Ana saw no list").contains("list you were shown");
        assertThat(admin.contracts(CY)).doesNotContain("Ana Clan and Bo Clan");
    }

    @Test
    void anUnknownMoveIsSettledOnTheSecondUseAfterAWarning() {
        assertThat(admin.moves(CY)).isEqualTo("There are no unfinished item moves.");
        world.unknownPayment();
        assertThat(admin.moves(CY))
                .startsWith("1. ")
                .contains("player 1", "10 Gold", "Ana Clan", "not known", "just now");
        world.after(Duration.ofMinutes(90));
        assertThat(admin.moves(CY)).contains("90 minutes ago");
        world.after(Duration.ofHours(3));
        assertThat(admin.moves(CY)).contains("4 hours ago");

        assertThat(admin.settle(CY, "1", "moved"))
                .contains("loses or doubles", "until the player joins", "within 30 seconds");
        assertThat(admin.settle(CY, "1", "not-moved"))
                .as("another answer starts over")
                .contains("within 30 seconds");
        assertThat(admin.settle(CY, "1", "moved")).contains("within 30 seconds");
        world.after(Duration.ofSeconds(31));
        assertThat(admin.settle(CY, "1", "moved")).as("too late").contains("within 30 seconds");
        assertThat(world.contracts.unfinishedMoves()).hasSize(1);

        assertThat(admin.settle(CY, "1", "moved")).contains("Settled");
        assertThat(world.contracts.unfinishedMoves()).isEmpty();
        assertThat(world.latest().missing(Side.PAYER, Part.PAYMENT)).isZero();
        assertThat(world.latest().history().getLast().text())
                .contains("player 3", "10 Gold")
                // Both parties' mods read it, and whose items these are may be a hidden member.
                .doesNotContain("player 1");
        assertThat(world.logged).singleElement().asString().contains("player 3", "player 1", "10 Gold");
        assertThat(admin.settle(CY, "1", "moved")).contains("over already");
    }

    @Test
    void anAnswerAgainstThePlayersFileIsRefused() {
        world.unknownPayment();
        world.joinsWithNumber(Long.MAX_VALUE);
        assertThat(admin.moves(CY)).contains("left the bag");
        assertThat(admin.settle(CY, "1", "not-moved")).contains("shows that the items left the bag");
        assertThat(admin.settle(CY, "1", "not-moved")).contains("shows that the items left the bag");
        assertThat(admin.settle(CY, "1", "moved")).contains("within 30 seconds").doesNotContain("loses or doubles");
        assertThat(admin.settle(CY, "1", "moved")).contains("Settled");
    }

    @Test
    void theOtherAnswerPutsItBackInTheBagsHands() {
        world.unknownPayment();
        world.joinsWithNumber(0);
        assertThat(admin.moves(CY)).contains("still in the bag");
        assertThat(admin.settle(CY, "1", "moved")).contains("shows that the items are still in the bag");
        admin.settle(CY, "1", "not-moved");
        assertThat(admin.settle(CY, "1", "not-moved")).contains("Settled");
        assertThat(world.latest().missing(Side.PAYER, Part.PAYMENT)).isEqualTo(10);
    }

    @Test
    void anAnswerThatArrivedInBetweenIsShownBeforeSettling() {
        world.unknownPayment();
        admin.moves(CY);
        admin.settle(CY, "1", "moved");
        world.joinsWithNumber(Long.MAX_VALUE);

        assertThat(admin.settle(CY, "1", "moved")).contains("shows that the items left the bag", "within 30 seconds");
        assertThat(world.contracts.unfinishedMoves()).hasSize(1);
    }

    @Test
    void aMoveTheServerStillWorksOnCannotBeSettled() {
        world.offerDelivery();
        world.answer = new CompletableFuture<>();
        world.commands.handIn(ANA, "1");
        assertThat(admin.moves(CY)).contains("still going on");
        assertThat(admin.settle(CY, "1", "moved")).contains("finishes it by itself");
        assertThat(admin.settle(CY, "1", "moved")).contains("finishes it by itself");

        world.answer.completeExceptionally(new IllegalStateException("disk full"));
        assertThat(admin.moves(CY)).contains("being saved");
        assertThat(admin.settle(CY, "1", "moved")).contains("finishes it by itself");
        assertThat(world.contracts.unfinishedMoves()).hasSize(1);
    }

    @Test
    void aSettlementAfterTheEndDoesNotHideHowItEnded() {
        world.unknownPayment();
        world.commands.withdraw(ANA, "1");
        String ended = world.words.status(PlayerId.of(UUID.randomUUID()), world.latest());

        world.toasts.clear();
        admin.moves(CY);
        admin.settle(CY, "1", "moved");
        admin.settle(CY, "1", "moved");
        Contract contract = world.latest();
        assertThat(world.toasts).as("the end was told already").isEmpty();
        assertThat(world.words.status(PlayerId.of(UUID.randomUUID()), contract))
                .isEqualTo(ended)
                .contains("took it back");
        assertThat(contract.history()).anyMatch(entry -> entry.text().contains("player 3"));
        assertThat(world.waitingFor(world.ana)).isEqualTo(1);
    }

    @Test
    void onlyTheTwoAnswersCount() {
        world.unknownPayment();
        admin.moves(CY);
        assertThat(admin.settle(CY, "1", "yes")).contains("moved", "not-moved");
        assertThat(admin.settle(CY, "2", "moved")).contains("list you were shown");
        assertThat(admin.settle(CY, "x", "moved")).contains("list you were shown");
        assertThat(world.contracts.unfinishedMoves()).hasSize(1);
    }

    @Test
    void theLogNamesEveryUnfinishedMoveAtTheStart() {
        admin.logUnfinished();
        assertThat(world.logged).isEmpty();
        world.unknownPayment();
        admin.logUnfinished();
        assertThat(world.logged).singleElement().asString().contains("player 1", "10 Gold", "/hx-item-moves");
    }

    /** A gear move that a crash left behind is listed like any other unfinished item move. */
    private void aGearMove() {
        UUID creature = UUID.randomUUID();
        world.contracts.update(saved -> Result.success(
                saved.begun(ItemMove.gear(7, ItemMove.Way.IN, ANA.value(), creature, new Stored("Gold", "{}"), 0))));
    }

    @Test
    void gearMovesAreListedByTheAdmin() {
        aGearMove();
        assertThat(admin.moves(CY))
                .contains("1. ", "1 Gold of player 1", "Given to a creature", "not known whether the items moved");
    }

    @Test
    void anUnknownGearMoveNumberIsRefused() {
        aGearMove();
        admin.moves(CY);
        assertThat(admin.settle(CY, "999", "moved")).contains("no move", "list you were shown");
        assertThat(world.contracts.unfinishedMoves()).hasSize(1);
    }

    @Test
    void onlyMovedOrNotMovedIsAnAnswerForAGearMove() {
        aGearMove();
        admin.moves(CY);
        assertThat(admin.settle(CY, "1", "yes")).contains("moved", "not-moved");
        assertThat(world.contracts.unfinishedMoves()).hasSize(1);
    }
}
