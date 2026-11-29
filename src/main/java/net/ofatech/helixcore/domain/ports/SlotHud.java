package net.ofatech.helixcore.domain.ports;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.hud.SlotView;

/** The ability slots drawn on a player's screen. */
public interface SlotHud {

    /**
     * Draws or redraws the slots.
     *
     * @param player the player
     * @param slots every slot, in order
     * @param status one line above the slots, such as the player's energies; may be empty
     */
    void show(PlayerId player, List<SlotView> slots, String status);

    void hide(PlayerId player);
}
