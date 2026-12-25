package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.ability.CustomSpell;

/** The spells players compose for themselves. Parts are registered through the content API. */
public interface SpellsApi {

    /** @return the elements the player has learnt, by id */
    List<CustomSpell.Element> elements(PlayerId player);

    /** @return the shapes the player has learnt, by id */
    List<CustomSpell.Shape> shapes(PlayerId player);

    /** @return the strongest spell the player can compose, at least 1 */
    int strongest(PlayerId player);

    /** @return the spell the player composed, if any */
    Optional<CustomSpell> of(PlayerId player);

    /**
     * Makes a spell the player's own, in place of the one they had, with the same checks as the command.
     *
     * @return one line to tell the player, whether it was composed or why not
     */
    String compose(PlayerId player, String elementId, String shapeId, int strength);
}
