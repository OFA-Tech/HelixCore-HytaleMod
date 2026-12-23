package net.ofatech.helixcore.application.duel;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.DuelsApi;
import net.ofatech.helixcore.application.need.NeedService;

/** Who has challenged whom, who is duelling whom, and how a duel ends. */
public final class DuelService implements DuelsApi {

    private static final long CHALLENGE_MILLIS = 30_000;
    private static final long LONGEST_MILLIS = 300_000;

    private record Challenge(PlayerId from, long until) {}

    private record Duel(PlayerId opponent, long until) {}

    private final Map<PlayerId, Challenge> challenges = new HashMap<>();
    private final Map<PlayerId, Duel> duels = new HashMap<>();
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;
    private final Clock clock;

    /**
     * @param signal fires {@code duel:win} and {@code duel:loss}
     * @param notices tells the two what happened
     * @param clock tells when a challenge or a duel has gone on too long
     */
    public DuelService(BiConsumer<PlayerId, String> signal, NeedService.Warnings notices, Clock clock) {
        this.signal = signal;
        this.notices = notices;
        this.clock = clock;
    }

    @Override
    public synchronized Result<PlayerId> challenge(PlayerId challenger, PlayerId challenged) {
        if (challenger.equals(challenged)) {
            return Result.failure(Error.conflict("Duels.Self", "You cannot duel yourself."));
        }
        if (duels.containsKey(challenger) || duels.containsKey(challenged)) {
            return Result.failure(Error.conflict("Duels.Busy", "One of you is already in a duel."));
        }
        challenges.put(challenged, new Challenge(challenger, clock.millis() + CHALLENGE_MILLIS));
        notices.post(challenged, "Duel", "You are challenged. /hx-duel-accept to fight; nobody dies of a duel.");
        return Result.success(challenged);
    }

    @Override
    public synchronized Result<PlayerId> accept(PlayerId challenged) {
        Challenge challenge = challenges.remove(challenged);
        if (challenge == null
                || challenge.until() < clock.millis()
                || duels.containsKey(challenge.from())
                || duels.containsKey(challenged)) {
            return Result.failure(Error.notFound("Duels.NoChallenge", "Nobody is waiting on your answer."));
        }
        long until = clock.millis() + LONGEST_MILLIS;
        duels.put(challenged, new Duel(challenge.from(), until));
        duels.put(challenge.from(), new Duel(challenged, until));
        notices.post(challenged, "Duel", "Begin.");
        notices.post(challenge.from(), "Duel", "Begin.");
        return Result.success(challenge.from());
    }

    @Override
    public synchronized boolean giveUp(PlayerId player) {
        Duel duel = duels.get(player);
        if (duel == null) {
            return false;
        }
        end(duel.opponent(), player);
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
    public synchronized float onHit(PlayerId victim, PlayerId attacker, float amount, float health) {
        Duel duel = duels.get(victim);
        if (duel == null || !duel.opponent().equals(attacker) || health - amount > 1) {
            return amount;
        }
        end(attacker, victim);
        return Math.max(0, health - 1);
    }

    /** Called every second: a duel that has gone on too long is a draw. */
    public synchronized void tick() {
        long now = clock.millis();
        challenges.values().removeIf(challenge -> challenge.until() < now);
        for (Map.Entry<PlayerId, Duel> entry : Map.copyOf(duels).entrySet()) {
            if (entry.getValue().until() < now && duels.remove(entry.getKey()) != null) {
                notices.post(entry.getKey(), "Duel", "Time is up: a draw.");
            }
        }
    }

    /** A player who leaves in the middle of a duel has lost it. */
    public synchronized void forget(PlayerId player) {
        challenges.remove(player);
        giveUp(player);
    }

    private void end(PlayerId winner, PlayerId loser) {
        duels.remove(winner);
        duels.remove(loser);
        notices.post(winner, "Duel", "You won.");
        notices.post(loser, "Duel", "You lost.");
        signal.accept(winner, "duel:win");
        signal.accept(loser, "duel:loss");
    }
}
