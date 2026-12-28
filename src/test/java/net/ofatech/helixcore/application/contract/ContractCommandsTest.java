package net.ofatech.helixcore.application.contract;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static net.ofatech.helixcore.application.contract.ContractWorld.BO;
import static net.ofatech.helixcore.application.contract.ContractWorld.CY;
import static net.ofatech.helixcore.application.contract.ContractWorld.DEE;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import org.junit.jupiter.api.Test;

/** What the contract commands act on and answer, and the toasts that go with them. */
class ContractCommandsTest {

    private final ContractWorld world = new ContractWorld();
    private final ContractCommands commands = world.commands;

    @Test
    void signingShowsTheTermsAndBothWaysAroundThemFirst() {
        assertThat(world.peace("", "")).contains("Ana Clan", "Bo Clan", "Group tab");
        assertThat(commands.list(ANA)).startsWith("1. Non-aggression with Bo Clan");

        assertThat(commands.sign(ANA, "1"))
                .contains("7 days", "join a group", "leaves their group", "within 30 seconds");
        assertThat(world.latest().parties().get(Side.PAYER).signed()).isFalse();

        assertThat(commands.sign(ANA, "1")).contains("Bo Clan");
        assertThat(world.latest().parties().get(Side.PAYER).signed()).isTrue();
        assertThat(commands.sign(ANA, "1")).contains("already");

        commands.list(BO);
        commands.sign(BO, "1");
        world.after(Duration.ofSeconds(31));
        assertThat(commands.sign(BO, "1")).as("too late, so it asks again").contains("within 30 seconds");
        commands.sign(BO, "1");
        assertThat(world.latest().state()).isEqualTo(State.SIGNED);
    }

    @Test
    void aSignatureOfTheOtherGroupInBetweenIsShownBeforeSigning() {
        world.peace("", "");
        commands.list(ANA);
        commands.sign(ANA, "1");
        world.contracts.sign(BO, world.bo, world.latest().id()).value();

        assertThat(commands.sign(ANA, "1"))
                .as("signing now makes it count at once")
                .contains("within 30 seconds");
        assertThat(world.latest().state()).isEqualTo(State.OFFERED);
        assertThat(commands.sign(ANA, "1")).contains("Both groups signed");
    }

    @Test
    void aNumberMeansTheContractThatWasShown() {
        world.peace("", "");
        String first = world.latest().id();
        commands.list(ANA);
        world.after(Duration.ofSeconds(1));
        commands.peace(CY, ANA, "Ana", "3", "", "", "");
        String second = world.latest().id();

        commands.withdraw(ANA, "1");
        assertThat(world.contracts.find(first).orElseThrow().state()).isEqualTo(State.CANCELLED);
        assertThat(world.contracts.find(second).orElseThrow().state()).isEqualTo(State.OFFERED);

        assertThat(commands.withdraw(ANA, "1")).contains("not possible");
        assertThat(commands.withdraw(ANA, "9")).contains("list you were shown");
        assertThat(commands.withdraw(BO, "1")).as("Bo saw no list").contains("list you were shown");
        assertThat(commands.withdraw(ANA, "one")).contains("list you were shown");
    }

    @Test
    void anotherConfirmationDoesNotCountForThisContract() {
        world.peace("", "");
        commands.peace(ANA, CY, "Cy", "7", "", "", "");
        commands.list(ANA);
        commands.sign(ANA, "1");
        assertThat(commands.sign(ANA, "2")).contains("within 30 seconds");
        assertThat(world.contracts.all())
                .noneMatch(contract -> contract.parties().get(Side.PAYER).signed());
    }

    @Test
    void aPeaceOfferAsksEachSideForItsOwnDeposit() {
        world.peace("Gem:2", "Gem:1");

        assertThat(world.latest().offer().owed())
                .extracting(o -> o.side() + " " + o.part() + " " + o.count() + " " + o.itemId())
                .containsExactlyInAnyOrder("PAYER DEPOSIT 2 Gem", "DOER DEPOSIT 1 Gem");
    }

    @Test
    void whatIsWrittenWrongMakesNoOffer() {
        assertThat(commands.delivery(ANA, BO, "Bo", "Nope:3", "Gold:1", "7", "", ""))
                .contains("no item Nope");
        assertThat(commands.delivery(ANA, BO, "Bo", "Iron", "Gold:1", "7", "", ""))
                .contains("Iron:1");
        assertThat(commands.delivery(ANA, BO, "Bo", "Iron:0", "Gold:1", "7", "", ""))
                .contains("Iron:0");
        assertThat(commands.delivery(ANA, BO, "Bo", "Iron:5", "Gold:1", "soon", "", ""))
                .contains("whole number");
        assertThat(world.peace("Nope:1", "")).contains("no item Nope");
        assertThat(commands.peace(ANA, BO, "Bo", "91", "", "", "")).contains("90 days");
        assertThat(world.contracts.all()).isEmpty();
    }

    @Test
    void aDeliveryIsPaidSignedAndBroughtByCommand() {
        commands.delivery(ANA, BO, "Bo", "Iron:64", "Gold:10", "7", "Gem:2", "");
        commands.list(ANA);
        commands.list(BO);
        assertThat(commands.sign(BO, "1")).contains("Ana Clan", "10 Gold").doesNotContain("30 seconds");

        world.holds(ANA, "Gold", 10);
        commands.handIn(ANA, "1");
        world.holds(BO, "Gem", 2);
        commands.handIn(BO, "1");
        assertThat(commands.sign(BO, "1"))
                .contains("64 Iron", "Handed in so far", "Ana Clan 10 Gold", "Bo Clan 2 Gem", "30 seconds");
        commands.sign(BO, "1");
        commands.sign(ANA, "1");
        commands.sign(ANA, "1");
        assertThat(world.latest().state()).isEqualTo(State.SIGNED);

        world.holds(BO, "Iron", 40);
        assertThat(commands.handIn(BO, "1")).contains("24 Iron");
        assertThat(commands.list(DEE)).as("every member can read it").contains("24 Iron");
        commands.handIn(BO, "1");
        assertThat(world.latest().state()).isEqualTo(State.FULFILLED);
    }

    @Test
    void aHandInThatTakesAMomentIsAnsweredInChat() {
        commands.delivery(ANA, BO, "Bo", "Iron:64", "Gold:10", "7", "", "");
        commands.list(ANA);
        world.holds(ANA, "Gold", 10);
        world.answer = new CompletableFuture<>();

        assertThat(commands.handIn(ANA, "1")).contains("on its way");
        assertThat(world.said).isEmpty();

        world.answer.complete(true);
        assertThat(world.said).singleElement().asString().startsWith("1: Handed in");
        assertThat(world.latest().missing(Side.PAYER, Part.PAYMENT)).isZero();
    }

    @Test
    void collectingSaysWhatIsLeft() {
        world.peace("Gem:2", "Gem:1");
        commands.list(ANA);
        world.holds(ANA, "Gem", 1);
        commands.handIn(ANA, "1");
        commands.handIn(ANA, "1");
        commands.withdraw(ANA, "1");
        assertThat(world.waitingFor(world.ana)).isEqualTo(2);

        assertThat(commands.collect(DEE)).contains("may not");
        world.room = 1;
        assertThat(commands.collect(ANA)).contains("1 stack", "1 more", "bag");
        world.room = 5;
        assertThat(commands.collect(ANA)).contains("1 stack").doesNotContain("more");
        assertThat(commands.collect(ANA)).contains("Nothing");
    }

    @Test
    void declaringWarNamesTheContractItBreaksAndTheDeposit() {
        world.peace("Gem:2", "");
        commands.list(ANA);
        world.holds(ANA, "Gem", 2);
        commands.handIn(ANA, "1");
        Contract contract = world.latest();
        world.contracts.sign(ANA, world.ana, contract.id());
        assertThat(world.diplomacy.war(ANA, BO, "Bo", "")).as("not signed yet").doesNotContain("contract");
        world.contracts.sign(BO, world.bo, contract.id());

        assertThat(world.diplomacy.war(ANA, CY, "Cy", "")).doesNotContain("contract");
        assertThat(world.diplomacy.war(ANA, BO, "Bo", "")).contains("non-aggression contract", "2 Gem");
    }

    @Test
    void theTargetOfHiredFightersSeesAndHearsNothing() {
        assertThat(commands.fighters(ANA, BO, "Bo", CY, "Cy", "2", "Gold:10", "7", "", ""))
                .contains("Bo Clan");
        assertThat(commands.list(BO)).contains("0 of 2", "Cy Clan");
        assertThat(commands.list(CY)).isEqualTo("Cy Clan has no contracts.");

        world.contracts.cancelByAdmin(world.latest().id());
        assertThat(world.toasts).isNotEmpty().noneMatch(toast -> toast.startsWith("3:"));
    }

    @Test
    void aMemberWithoutThePermissionOnlyReads() {
        world.peace("", "");
        assertThat(commands.list(DEE)).startsWith("1. Non-aggression with Bo Clan");
        commands.sign(DEE, "1");
        commands.sign(DEE, "1");
        commands.withdraw(DEE, "1");
        assertThat(world.latest().state()).isEqualTo(State.OFFERED);
        assertThat(world.latest().parties().get(Side.PAYER).signed()).isFalse();
    }

    @Test
    void whoMaySignHearsOfEveryStep() {
        world.peace("Gem:2", "");
        assertThat(world.toasts).singleElement().asString().startsWith("2: Ana Clan offers");
        world.toasts.clear();

        commands.list(ANA);
        world.holds(ANA, "Gem", 2);
        commands.handIn(ANA, "1");
        world.toasts.clear();
        world.contracts.sign(ANA, world.ana, world.latest().id());
        assertThat(world.toasts).hasSize(2).allMatch(toast -> toast.contains("Ana Clan signed it"));
        world.toasts.clear();

        world.contracts.withdraw(BO, world.bo, world.latest().id());
        assertThat(world.toasts)
                .hasSize(2)
                .allMatch(toast -> toast.contains("Bo Clan turned it down"))
                .anyMatch(toast -> toast.startsWith("1:") && toast.contains("Group tab"))
                .anyMatch(toast -> toast.startsWith("2:") && !toast.contains("Group tab"));
    }

    @Test
    void whoJoinsIsToldOnceThatItemsWait() {
        world.news.joined(ANA);
        assertThat(world.toasts).isEmpty();

        world.peace("Gem:2", "");
        commands.list(ANA);
        world.holds(ANA, "Gem", 2);
        commands.handIn(ANA, "1");
        commands.withdraw(ANA, "1");
        world.toasts.clear();

        world.news.joined(DEE);
        assertThat(world.toasts).as("Dee may not collect").isEmpty();
        world.news.joined(ANA);
        assertThat(world.toasts).singleElement().asString().contains("Ana Clan", "Group tab");

        world.toasts.clear();
        world.groups.disband(ANA, world.ana);
        world.contracts.tick();
        world.news.joined(ANA);
        assertThat(world.toasts)
                .as("now it is her own")
                .singleElement()
                .asString()
                .contains("Group tab");
        assertThat(commands.collect(ANA)).contains("1 stack");
    }
}
