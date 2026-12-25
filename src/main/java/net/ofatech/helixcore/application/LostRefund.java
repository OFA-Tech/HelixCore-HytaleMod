package net.ofatech.helixcore.application;

import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.Energy;

/** Gives back what was paid for something that did not happen, and says so when that fails. */
public final class LostRefund {

    private LostRefund() {}

    public static void giveBack(
            Energy energy, PlayerId player, String resource, double amount, String reason, Consumer<String> log) {
        if (!energy.spend(player, resource, -amount)) {
            log.accept(player.value() + " lost " + amount + " " + resource + ", paid for " + reason
                    + ", which did not happen: it could not be given back.");
        }
    }
}
