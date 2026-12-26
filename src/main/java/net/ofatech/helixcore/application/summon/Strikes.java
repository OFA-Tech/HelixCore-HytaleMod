package net.ofatech.helixcore.application.summon;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** What the game's damage and death systems decide from who is behind a hit or a kill. */
public final class Strikes {

    public enum Kill {
        BY_A_PLAYER,
        OF_A_PLAYER_BY_A_CREATURE,
        OTHER
    }

    private final BiConsumer<String, Throwable> errors;
    private volatile boolean stopped;

    public Strikes(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    /**
     * @param player the player who struck, or {@code null}
     * @param body the live body that struck, or {@code null} when there is none left
     * @return who answers for the hit: the player, or else the creature's owner
     */
    public static <E> UUID answersFor(UUID player, E body, Function<E, UUID> owner) {
        return player != null ? player : body == null ? null : owner.apply(body);
    }

    /**
     * @param killer whether a live body did the killing
     * @param itself whether that body is the one that died
     */
    public static Kill kill(boolean killer, boolean killerIsPlayer, boolean itself, boolean deadIsPlayer) {
        if (killer && killerIsPlayer && !itself) {
            return Kill.BY_A_PLAYER;
        }
        return killer && !killerIsPlayer && deadIsPlayer ? Kill.OF_A_PLAYER_BY_A_CREATURE : Kill.OTHER;
    }

    /** Runs a summon steering step until one fails: it would fail on every hit and flood the log. */
    public void steering(Runnable step) {
        if (stopped) {
            return;
        }
        try {
            step.run();
        } catch (RuntimeException e) {
            stopped = true;
            errors.accept("Summons will not be pointed at targets: the game refused it", e);
        }
    }

    /** Whether a hit is one at all: not cancelled and doing damage. */
    public static boolean counts(boolean cancelled, float amount) {
        return !cancelled && amount > 0;
    }

    /** The name a kill is counted under: the creature's role, "player" for a player, or else nothing. */
    public static String what(String role, boolean player) {
        return role != null ? role : player ? "player" : "";
    }
}
