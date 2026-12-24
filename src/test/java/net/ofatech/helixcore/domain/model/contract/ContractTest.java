package net.ofatech.helixcore.domain.model.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.helixcore.domain.model.contract.Contract.Held;
import net.ofatech.helixcore.domain.model.contract.Contract.Offer;
import net.ofatech.helixcore.domain.model.contract.Contract.Owed;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ContractTest {

    private static final Owed PAYMENT = new Owed(Side.PAYER, Part.PAYMENT, "Gold", 10);
    private static final Owed GOODS = new Owed(Side.DOER, Part.GOODS, "Iron", 64);
    private static final Owed DOER_DEPOSIT = new Owed(Side.DOER, Part.DEPOSIT, "Gold", 5);
    private static final Owed PAYER_DEPOSIT = new Owed(Side.PAYER, Part.DEPOSIT, "Gold", 5);

    private static Offer offer(String term, List<Owed> owed, String target, int goal, int days) {
        return new Offer(term, Side.PAYER, owed, target, goal, days);
    }

    private static Offer delivery(Owed... owed) {
        return offer(Contract.DELIVERY, List.of(owed), "", 0, 7);
    }

    private static Contract contract(Offer offer, String payer, String doer, long signedAt, Held... held) {
        return new Contract(
                "c",
                offer,
                Map.of(
                        Side.PAYER, new Party(payer, "Payers", new UUID(0, 1), false),
                        Side.DOER, new Party(doer, "Doers", new UUID(0, 2), false)),
                State.OFFERED,
                100,
                signedAt,
                List.of(held),
                0,
                Map.of(),
                Set.of(),
                List.of());
    }

    private static Held held(long number, Side from, Part part, int count) {
        return new Held(number, from, part, new Stored("Any", "{}"), count);
    }

    @Test
    void everyBuiltInTermCanBeOffered() {
        assertThatCode(() -> {
                    delivery(PAYMENT, GOODS, DOER_DEPOSIT);
                    offer(Contract.NON_AGGRESSION, List.of(PAYER_DEPOSIT, DOER_DEPOSIT), "", 0, 90);
                    offer(Contract.NON_AGGRESSION, List.of(), "", 0, 1);
                    offer(Contract.HIRED_FIGHTERS, List.of(PAYMENT, DOER_DEPOSIT), "target", 3, 7);
                    offer("example:race", List.of(PAYMENT), "", 0, 7);
                })
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 91})
    void itRunsForOneToNinetyDays(int days) {
        assertThatThrownBy(() -> offer(Contract.NON_AGGRESSION, List.of(), "", 0, days))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void aGroupCannotSignWithItself() {
        assertThatThrownBy(() -> contract(delivery(PAYMENT, GOODS), "a", "a", 0))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void nobodyOwesLessThanOneItem() {
        assertThatThrownBy(() -> new Owed(Side.PAYER, Part.PAYMENT, "Gold", 0)).isInstanceOf(DomainException.class);
    }

    @Test
    void eachPartComesFromItsOwnSide() {
        assertThatThrownBy(() -> new Owed(Side.DOER, Part.PAYMENT, "Gold", 1)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new Owed(Side.PAYER, Part.GOODS, "Gold", 1)).isInstanceOf(DomainException.class);
    }

    @Test
    void aPartIsOwedOnlyOnce() {
        assertThatThrownBy(() -> delivery(PAYMENT, PAYMENT, GOODS)).isInstanceOf(DomainException.class);
    }

    @Test
    void aDeliveryNeedsGoodsAndAPayment() {
        assertThatThrownBy(() -> delivery(PAYMENT)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> delivery(GOODS)).isInstanceOf(DomainException.class);
    }

    @Test
    void onlyNonAggressionTakesADepositFromThePayer() {
        assertThatThrownBy(() -> delivery(PAYMENT, GOODS, PAYER_DEPOSIT)).isInstanceOf(DomainException.class);
    }

    @Test
    void nonAggressionHasNothingButDeposits() {
        assertThatThrownBy(() -> offer(Contract.NON_AGGRESSION, List.of(PAYMENT), "", 0, 7))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void hiredFightersNeedAPaymentATargetAndAGoal() {
        assertThatThrownBy(() -> offer(Contract.HIRED_FIGHTERS, List.of(), "target", 3, 7))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> offer(Contract.HIRED_FIGHTERS, List.of(PAYMENT), "", 3, 7))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> offer(Contract.HIRED_FIGHTERS, List.of(PAYMENT), "target", 0, 7))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void theTargetIsNeitherSide() {
        Offer offer = offer(Contract.HIRED_FIGHTERS, List.of(PAYMENT), "target", 3, 7);

        assertThatThrownBy(() -> contract(offer, "target", "b", 0)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> contract(offer, "a", "target", 0)).isInstanceOf(DomainException.class);
    }

    @Test
    void itsDaysCountFromTheSigning() {
        assertThat(contract(delivery(PAYMENT, GOODS), "a", "b", 0).endsAt()).isZero();
        assertThat(contract(delivery(PAYMENT, GOODS), "a", "b", 1000).endsAt()).isEqualTo(1000 + 7 * 86_400);
    }

    @Test
    void whatIsMissingGoesDownWithEachStack() {
        Contract contract = contract(
                delivery(PAYMENT, GOODS),
                "a",
                "b",
                0,
                held(1, Side.PAYER, Part.PAYMENT, 4),
                held(2, Side.PAYER, Part.PAYMENT, 5));

        assertThat(contract.missing(Side.PAYER, Part.PAYMENT)).isEqualTo(1);
        assertThat(contract.missing(Side.DOER, Part.GOODS)).isEqualTo(64);
        assertThat(contract.missing(Side.DOER, Part.DEPOSIT)).isZero();
    }

    @Test
    void goodsAreNotNeededForTheSigning() {
        Contract contract =
                contract(delivery(PAYMENT, GOODS, DOER_DEPOSIT), "a", "b", 0, held(1, Side.DOER, Part.DEPOSIT, 5));

        assertThat(contract.paidUp(Side.DOER)).isTrue();
        assertThat(contract.paidUp(Side.PAYER)).isFalse();
    }
}
