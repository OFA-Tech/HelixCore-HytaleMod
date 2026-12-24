package net.ofatech.helixcore.domain.model.contract;

import static java.util.stream.Collectors.toMap;

import java.util.Map;
import net.ofatech.helixcore.domain.model.contract.Contract.Held;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;

/** Who gets the items a contract holds when it ends. */
public final class Payout {

    private Payout() {}

    /**
     * @return by the number of each held stack, the side that gets it
     */
    public static Map<Long, Side> of(Contract contract, Contract.Ending ending) {
        return contract.held().stream().collect(toMap(Held::number, held -> receiver(held, ending)));
    }

    private static Side receiver(Held held, Contract.Ending ending) {
        return switch (held.part()) {
            case PAYMENT ->
                switch (ending) {
                    case FULFILLED, PAYER_BROKE, PAYER_GONE -> Side.DOER;
                    case DOER_BROKE, DOER_GONE, CANCELLED, EXPIRED -> Side.PAYER;
                };
            case GOODS -> ending == Contract.Ending.FULFILLED ? Side.PAYER : Side.DOER;
            // The one at fault loses its deposit; the other gets its own back.
            case DEPOSIT ->
                switch (ending) {
                    case PAYER_BROKE, PAYER_GONE -> Side.DOER;
                    case DOER_BROKE, DOER_GONE -> Side.PAYER;
                    case FULFILLED, CANCELLED, EXPIRED -> held.from();
                };
        };
    }
}
