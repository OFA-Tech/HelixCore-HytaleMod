package net.ofatech.helixcore.domain.model.rival;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A creature that killed a player and comes back for them. What makes no sense in its state changes nothing.
 *
 * @param player the one it hunts
 * @param role the game's NPC role of its body
 * @param name its own name, without a title
 * @param scars the kinds of damage it escaped from, the oldest first
 * @param wins how often it killed its player since it became their rival
 * @param escapes how often it survived a killing blow
 * @param lastSeen when it was made, or last came or left
 * @param sent whether it was set on its player rather than having killed them
 */
public record Rival(
        UUID id,
        PlayerId player,
        String role,
        String name,
        int level,
        List<String> scars,
        int wins,
        int escapes,
        Instant lastSeen,
        boolean sent,
        State state) {

    /** Where a rival is. */
    public sealed interface State {

        record Away() implements State {}

        /** Its player has been warned. */
        record Coming(Instant arrives) implements State {}

        /**
         * @param body the entity id of its body
         * @param fought whether its player fought it during this visit
         */
        record Out(UUID body, boolean fought) implements State {}

        record Ended() implements State {}
    }

    /** How far above its player a rival may be when it returns. */
    private static final int LEVELS_ABOVE = 5;

    public Rival {
        Guard.notNull(id, "id");
        Guard.notNull(player, "player");
        Guard.notBlank(role, "role");
        Guard.notBlank(name, "name");
        Guard.notNull(lastSeen, "lastSeen");
        Guard.notNull(state, "state");
        scars = List.copyOf(Guard.notNull(scars, "scars"));
        if (level < 1 || wins < 0 || escapes < 0) {
            throw new DomainException("A rival needs a level of at least one, and no negative wins or escapes");
        }
    }

    public static Rival made(UUID id, PlayerId player, String role, String name, int level, Instant now) {
        return new Rival(id, player, role, name, level, List.of(), 0, 0, now, false, new State.Away());
    }

    /** The same rival, as one a mod or an admin set on its player: it has not killed them. */
    public Rival sentAfter() {
        return new Rival(id, player, role, name, level, scars, wins, escapes, lastSeen, true, state);
    }

    /** Its player has been warned that it will arrive. */
    public Rival coming(Instant arrives) {
        return state instanceof State.Away ? with(new State.Coming(arrives), lastSeen) : this;
    }

    /** It arrives, no weaker than its player and not far above them. */
    public Rival out(UUID body, int playerLevel, Instant now) {
        if (!(state instanceof State.Coming)) {
            return this;
        }
        int fits = Math.clamp(level, playerLevel, playerLevel + LEVELS_ABOVE);
        return new Rival(id, player, role, name, fits, scars, wins, escapes, now, sent, new State.Out(body, false));
    }

    /** Its own player fought it during this visit. */
    public Rival fought() {
        return state instanceof State.Out out ? with(new State.Out(out.body(), true), lastSeen) : this;
    }

    /** It goes away with nothing decided, or never arrived. */
    public Rival left(Instant now) {
        return switch (state) {
            case State.Coming coming -> with(new State.Away(), lastSeen);
            case State.Out out -> with(new State.Away(), now);
            case State.Away away -> this;
            case State.Ended ended -> this;
        };
    }

    /** It killed its player. */
    public Rival won(Instant now) {
        return state instanceof State.Out
                ? new Rival(id, player, role, name, level + 1, scars, wins + 1, escapes, now, sent, new State.Away())
                : this;
    }

    /**
     * It took a killing blow. That counts only if its own player fought it during this visit; otherwise it just
     * leaves, so nobody else can finish it or use up its escapes.
     *
     * @param escapesAllowed how many killing blows its kind survives
     * @param wounds the health it lost during this visit, by the kind of damage; the worst becomes a scar
     */
    public Rival struckDown(int escapesAllowed, Map<String, Double> wounds, Instant now) {
        if (!(state instanceof State.Out out)) {
            return this;
        }
        if (!out.fought()) {
            return left(now);
        }
        if (escapes >= escapesAllowed) {
            return with(new State.Ended(), now);
        }
        List<String> marked = new ArrayList<>(scars);
        wounds.entrySet().stream()
                .max(Map.Entry.<String, Double>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .ifPresent(worst -> marked.add(worst.getKey()));
        return new Rival(id, player, role, name, level + 1, marked, wins, escapes + 1, now, sent, new State.Away());
    }

    /** The story is over, whatever it was doing. */
    public Rival end() {
        return with(new State.Ended(), lastSeen);
    }

    private Rival with(State next, Instant seen) {
        return new Rival(id, player, role, name, level, scars, wins, escapes, seen, sent, next);
    }
}
