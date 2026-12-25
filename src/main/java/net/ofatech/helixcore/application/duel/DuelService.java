package net.ofatech.helixcore.application.duel;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.DuelsApi;
import net.ofatech.helixcore.application.Later;

/** Who has challenged whom, who is duelling whom, and how a duel ends. */
public final class DuelService implements DuelsApi {

    private static final long CHALLENGE_MILLIS = 30_000;
    private static final long LONGEST_MILLIS = 300_000;

    private record Challenge(PlayerId from, long until) {}

    private record Duel(PlayerId opponent, long until) {}

    private final Map<PlayerId, Challenge> challenges = new HashMap<>();
    private final Map<PlayerId, Duel> duels = new HashMap<>();
    private final BiConsumer<PlayerId, String> signal;
    private final BiConsumer<PlayerId, Text> notices;
    private final Clock clock;

    /**
     * @param signal fires {@code duel:win} and {@code duel:loss}
     * @param notices tells the two what happened
     * @param clock tells when a challenge or a duel has gone on too long
     */
    public DuelService(BiConsumer<PlayerId, String> signal, BiConsumer<PlayerId, Text> notices, Clock clock) {
        this.signal = signal;
        this.notices = notices;
        this.clock = clock;
    }

    @Override
    public Result<PlayerId> challenge(PlayerId challenger, PlayerId challenged) {
        List<Runnable> after = new ArrayList<>();
        Result<PlayerId> result;
        synchronized (this) {
            result = challengeLocked(challenger, challenged, after);
        }
        Later.all(after);
        return result;
    }

    private Result<PlayerId> challengeLocked(PlayerId challenger, PlayerId challenged, List<Runnable> after) {
        if (challenger.equals(challenged)) {
            return Result.failure(
                    Error.conflict("Duels.Self", Text.key("helixcore.refusal.duel_self", "You cannot duel yourself.")));
        }
        if (duels.containsKey(challenger) || duels.containsKey(challenged)) {
            return Result.failure(Error.conflict(
                    "Duels.Busy", Text.key("helixcore.refusal.duel_busy", "One of you is already in a duel.")));
        }
        challenges.put(challenged, new Challenge(challenger, clock.millis() + CHALLENGE_MILLIS));
        after.add(() -> notices.accept(
                challenged,
                Text.key(
                        "helixcore.duel.challenged",
                        "You are challenged. To fight: Actions tab, Duel, Duel accept. Nobody dies of a duel.")));
        return Result.success(challenged);
    }

    @Override
    public Result<PlayerId> accept(PlayerId challenged) {
        List<Runnable> after = new ArrayList<>();
        Result<PlayerId> result;
        synchronized (this) {
            result = acceptLocked(challenged, after);
        }
        Later.all(after);
        return result;
    }

    private Result<PlayerId> acceptLocked(PlayerId challenged, List<Runnable> after) {
        Challenge challenge = challenges.remove(challenged);
        if (challenge == null
                || challenge.until() < clock.millis()
                || duels.containsKey(challenge.from())
                || duels.containsKey(challenged)) {
            return Result.failure(Error.notFound(
                    "Duels.NoChallenge",
                    Text.key("helixcore.refusal.duel_no_challenge", "Nobody is waiting on your answer.")));
        }
        long until = clock.millis() + LONGEST_MILLIS;
        duels.put(challenged, new Duel(challenge.from(), until));
        duels.put(challenge.from(), new Duel(challenged, until));
        after.add(() -> notices.accept(challenged, Text.key("helixcore.duel.begin", "Begin.")));
        after.add(() -> notices.accept(challenge.from(), Text.key("helixcore.duel.begin", "Begin.")));
        return Result.success(challenge.from());
    }

    @Override
    public boolean giveUp(PlayerId player) {
        List<Runnable> after = new ArrayList<>();
        boolean result;
        synchronized (this) {
            result = giveUpLocked(player, after);
        }
        Later.all(after);
        return result;
    }

    private boolean giveUpLocked(PlayerId player, List<Runnable> after) {
        Duel duel = duels.get(player);
        if (duel == null) {
            return false;
        }
        end(duel.opponent(), player, after);
        return true;
    }

    @Override
    public synchronized Optional<PlayerId> opponent(PlayerId player) {
        return Optional.ofNullable(duels.get(player)).map(Duel::opponent);
    }

    /**
     * Called for a hit one player lands on another, before it is applied.
     *
     * @param victim who is hit
     * @param attacker who hits
     * @param amount the damage about to be done
     * @param health the victim's health now
     * @return the damage to do: the same, unless this blow would have felled a duellist, which ends the duel
     *     and leaves them one point of health
     */
    public float onHit(PlayerId victim, PlayerId attacker, float amount, float health) {
        List<Runnable> after = new ArrayList<>();
        float result;
        synchronized (this) {
            result = onHitLocked(victim, attacker, amount, health, after);
        }
        Later.all(after);
        return result;
    }

    private float onHitLocked(PlayerId victim, PlayerId attacker, float amount, float health, List<Runnable> after) {
        Duel duel = duels.get(victim);
        if (duel == null || !duel.opponent().equals(attacker) || health - amount > 1) {
            return amount;
        }
        end(attacker, victim, after);
        return Math.max(0, health - 1);
    }

    /** Called every second: a duel that has gone on too long is a draw. */
    public void tick() {
        List<Runnable> after = new ArrayList<>();
        synchronized (this) {
            tickLocked(after);
        }
        Later.all(after);
    }

    private void tickLocked(List<Runnable> after) {
        long now = clock.millis();
        challenges.values().removeIf(challenge -> challenge.until() < now);
        for (Map.Entry<PlayerId, Duel> entry : Map.copyOf(duels).entrySet()) {
            if (entry.getValue().until() < now && duels.remove(entry.getKey()) != null) {
                PlayerId drawn = entry.getKey();
                after.add(() -> notices.accept(drawn, Text.key("helixcore.duel.draw", "Time is up: a draw.")));
            }
        }
    }

    /** A player who leaves in the middle of a duel has lost it. */
    public void forget(PlayerId player) {
        List<Runnable> after = new ArrayList<>();
        synchronized (this) {
            forgetLocked(player, after);
        }
        Later.all(after);
    }

    private void forgetLocked(PlayerId player, List<Runnable> after) {
        challenges.remove(player);
        giveUpLocked(player, after);
    }

    private void end(PlayerId winner, PlayerId loser, List<Runnable> after) {
        duels.remove(winner);
        duels.remove(loser);
        after.add(() -> notices.accept(winner, Text.key("helixcore.duel.won", "You won.")));
        after.add(() -> notices.accept(loser, Text.key("helixcore.duel.lost", "You lost.")));
        after.add(() -> signal.accept(winner, "duel:win"));
        after.add(() -> signal.accept(loser, "duel:loss"));
    }
}
