package net.ofatech.helixcore.domain.model.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.contract.Contract.Ending;
import net.ofatech.helixcore.domain.model.contract.Contract.Held;
import net.ofatech.helixcore.domain.model.contract.Contract.Offer;
import net.ofatech.helixcore.domain.model.contract.Contract.Owed;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class PayoutTest {

    private static final long PAYMENT = 1;
    private static final long GOODS = 2;
    private static final long DOER_DEPOSIT = 3;
    private static final long PAYER_DEPOSIT = 4;

    private static Contract contract(Offer offer, Held... held) {
        return new Contract(
                "c",
                offer,
                Map.of(
                        Side.PAYER, new Party("a", "Payers", new UUID(0, 1), true),
                        Side.DOER, new Party("b", "Doers", new UUID(0, 2), true)),
                State.SIGNED,
                100,
                200,
                List.of(held),
                0,
                Map.of(),
                Set.of(),
                List.of());
    }

    private static Held held(long number, Side from, Part part) {
        return new Held(number, from, part, new Stored("Any", "{}"), 1);
    }

    private static Contract delivery() {
        return contract(
                new Offer(
                        Contract.DELIVERY,
                        Side.PAYER,
                        List.of(
                                new Owed(Side.PAYER, Part.PAYMENT, "Gold", 1),
                                new Owed(Side.DOER, Part.GOODS, "Iron", 2),
                                new Owed(Side.DOER, Part.DEPOSIT, "Gold", 1)),
                        "",
                        0,
                        7),
                held(PAYMENT, Side.PAYER, Part.PAYMENT),
                held(GOODS, Side.DOER, Part.GOODS),
                held(DOER_DEPOSIT, Side.DOER, Part.DEPOSIT));
    }

    private static Contract peace() {
        return contract(
                new Offer(
                        Contract.NON_AGGRESSION,
                        Side.PAYER,
                        List.of(
                                new Owed(Side.PAYER, Part.DEPOSIT, "Gold", 1),
                                new Owed(Side.DOER, Part.DEPOSIT, "Gold", 1)),
                        "",
                        0,
                        7),
                held(PAYER_DEPOSIT, Side.PAYER, Part.DEPOSIT),
                held(DOER_DEPOSIT, Side.DOER, Part.DEPOSIT));
    }

    @ParameterizedTest
    @CsvSource({
        "FULFILLED, DOER, PAYER, DOER",
        "DOER_BROKE, PAYER, DOER, PAYER",
        "DOER_GONE, PAYER, DOER, PAYER",
        "PAYER_BROKE, DOER, DOER, DOER",
        "PAYER_GONE, DOER, DOER, DOER",
        "CANCELLED, PAYER, DOER, DOER",
        "EXPIRED, PAYER, DOER, DOER"
    })
    void aPaidContractPaysOut(Ending ending, Side payment, Side goods, Side deposit) {
        assertThat(Payout.of(delivery(), ending))
                .isEqualTo(Map.of(PAYMENT, payment, GOODS, goods, DOER_DEPOSIT, deposit));
    }

    @ParameterizedTest
    @CsvSource({
        "FULFILLED, PAYER, DOER",
        "PAYER_BROKE, DOER, DOER",
        "PAYER_GONE, DOER, DOER",
        "DOER_BROKE, PAYER, PAYER",
        "DOER_GONE, PAYER, PAYER",
        "CANCELLED, PAYER, DOER",
        "EXPIRED, PAYER, DOER"
    })
    void nonAggressionPaysTheDepositOfTheBreakerToTheOther(Ending ending, Side payers, Side doers) {
        assertThat(Payout.of(peace(), ending)).isEqualTo(Map.of(PAYER_DEPOSIT, payers, DOER_DEPOSIT, doers));
    }

    @ParameterizedTest
    @EnumSource(Ending.class)
    void everyHeldItemIsPaidOutExactlyOnce(Ending ending) {
        assertThat(Payout.of(delivery(), ending)).containsOnlyKeys(PAYMENT, GOODS, DOER_DEPOSIT);
        assertThat(Payout.of(peace(), ending)).containsOnlyKeys(PAYER_DEPOSIT, DOER_DEPOSIT);
    }
}
