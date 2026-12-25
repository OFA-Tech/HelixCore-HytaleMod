package net.ofatech.helixcore.domain.model.need;

/** How a player stands up to a danger of a place, such as cold or radiation. */
public enum Rating {
    IMMUNE,
    RESISTANT,
    NORMAL,
    WEAK,
    /** Not harmed, and given bonuses while the danger lasts. */
    STRONGER
}
