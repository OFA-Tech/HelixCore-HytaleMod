package net.ofatech.helixcore.domain.model.combo;

/**
 * A completed combo.
 *
 * @param combo the combo
 * @param perfect whether the combo has timed steps and every one of them landed inside its window
 */
public record ComboMatch(Combo combo, boolean perfect) {}
