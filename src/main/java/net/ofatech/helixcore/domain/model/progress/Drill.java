package net.ofatech.helixcore.domain.model.progress;

import java.time.Duration;
import net.ofatech.controlcore.domain.guard.DomainException;

/**
 * A training minigame a player plays on a page, for points that pay an energy. Each round scores 0 (missed),
 * 1 (good) or 2 (perfect). When the drill ends HelixCore pays {@code perPoint} of the energy for each point,
 * times the player's {@code helixcore:training-gain} trait, and fires the signals {@code training} and
 * {@code training:<id>} with the points as the amount, so quests and levels can count them.
 *
 * @param id unique id, such as {@code mymod:weights}
 * @param name what players see
 * @param kind which game it is
 * @param rounds how many rounds one play has, from 1 to 12
 * @param size for a {@link Kind#SEQUENCE}, how many keys the first round has; every round adds one
 * @param time for a {@link Kind#TIMING}, how long the marker takes to cross the track once; for a
 *     {@link Kind#SEQUENCE}, how long a round may take
 * @param energyId the energy it pays; empty pays nothing, and only the signals fire
 * @param perPoint how much of the energy one point pays
 */
public record Drill(
        String id, String name, Kind kind, int rounds, int size, Duration time, String energyId, double perPoint) {

    /** The longest row of keys a sequence can have: what the page has room for. */
    public static final int LONGEST = 15;

    /** The games there are. */
    public enum Kind {
        /** A marker runs back and forth along a track; strike when it is on the lit cell. */
        TIMING,
        /** A row of keys to press in order before the time is up; pressing them in half the time is perfect. */
        SEQUENCE
    }

    public Drill {
        if (id.isBlank() || name.isBlank()) {
            throw new DomainException("A drill needs an id and a name");
        }
        if (rounds < 1 || rounds > 12) {
            throw new DomainException("The drill " + id + " needs 1 to 12 rounds");
        }
        if (time.toMillis() < 1000) {
            throw new DomainException("The drill " + id + " needs a time of a second or more");
        }
        if (kind == Kind.SEQUENCE && (size < 2 || size + rounds - 1 > LONGEST)) {
            throw new DomainException(
                    "The sequence " + id + " needs a size of 2 or more, and its last round at most " + LONGEST);
        }
        if (perPoint < 0) {
            throw new DomainException("The drill " + id + " cannot pay less than nothing");
        }
    }
}
