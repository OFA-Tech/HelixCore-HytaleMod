package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;

/** Where players' abilities are kept between sessions. */
public interface AbilityStore {

    /**
     * @param player the player
     * @return what was saved, or {@link PlayerAbilities#EMPTY}
     */
    PlayerAbilities load(PlayerId player);

    void save(PlayerId player, PlayerAbilities abilities);
}
