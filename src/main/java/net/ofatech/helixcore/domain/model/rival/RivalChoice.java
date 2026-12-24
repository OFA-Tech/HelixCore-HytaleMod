package net.ofatech.helixcore.domain.model.rival;

/**
 * What a player chose about rivals.
 *
 * @param refused whether they want none
 */
public record RivalChoice(boolean refused) {

    public static final RivalChoice EMPTY = new RivalChoice(false);
}
