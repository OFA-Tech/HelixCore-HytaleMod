package net.ofatech.helixcore.domain.model.group;

/** How one group stands to another. */
public record Standing(Kind kind, long secondsToFight) {

    public enum Kind {
        WAR,
        WAR_SOON,
        ALLY,
        NEUTRAL
    }
}
