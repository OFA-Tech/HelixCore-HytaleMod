package net.ofatech.helixcore.domain.ports;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.hud.BarView;
import net.ofatech.helixcore.domain.model.hud.SlotView;

/** The ability slots drawn on a player's screen. */
public interface SlotHud {

    /**
     * Draws or redraws the slots.
     *
     * @param player the player
     * @param slots every slot, in order
     * @param bars the bars above the slots, one for each energy the player has; may be empty
     */
    void show(PlayerId player, List<SlotView> slots, List<BarView> bars);

    void hide(PlayerId player);
}
