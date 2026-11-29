package net.ofatech.helixcore.domain.ports;

import java.util.Map;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Makes trait values real in the game: stat modifiers, movement speed and so on. */
public interface TraitEffects {

    /**
     * @param player the player
     * @param values the current value of every registered trait, by trait id
     */
    void apply(PlayerId player, Map<String, Double> values);
}
