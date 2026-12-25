package net.ofatech.helixcore.application;

import java.util.List;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerItems;

/** Gives back what was paid for something that did not happen, and says so when that fails. */
public final class LostRefund {

    private LostRefund() {}

    /**
     * Never throws, so that whatever else was taken is given back too.
     *
     * @return whether the energy was given back
     */
    public static boolean giveBack(
            Energy energy, PlayerId player, String resource, double amount, String reason, Consumer<String> log) {
        String why = "";
        try {
            if (energy.spend(player, resource, -amount)) {
                return true;
            }
        } catch (RuntimeException | LinkageError e) {
            why = " (" + e.getMessage() + ")";
        }
        log.accept(player.value() + " lost " + amount + " " + resource + ", paid for " + reason
                + ", which did not happen: it could not be given back" + why + ".");
        return false;
    }

    /** The same for items. */
    public static void giveBack(
            PlayerItems inventory, PlayerId player, List<ItemCost> items, String reason, Consumer<String> log) {
        if (items.isEmpty()) {
            return;
        }
        String why = "";
        try {
            items = inventory.giveAll(player, items);
            if (items.isEmpty()) {
                return;
            }
        } catch (RuntimeException | LinkageError e) {
            why = " (" + e.getMessage() + ")";
        }
        log.accept(player.value() + " lost " + items + ", taken for " + reason
                + ", which did not happen: they could not be given back" + why + ".");
    }
}
