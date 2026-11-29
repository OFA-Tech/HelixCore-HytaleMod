package net.ofatech.helixcore.domain.model.ability;

/** How a key press uses an ability. There is no "held": the server is not told when a key is released. */
public enum Activation {
    /** Each press uses the ability once. */
    PRESS,
    /** A press turns the ability on, the next press turns it off. */
    TOGGLE
}
