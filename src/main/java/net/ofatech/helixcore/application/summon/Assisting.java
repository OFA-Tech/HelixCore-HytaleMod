package net.ofatech.helixcore.application.summon;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Whose summons turn on whom after a hit. {@code passive} owners keep theirs out of fights, and nobody's are aimed
 * at a player the owner may not harm.
 */
public record Assisting(Predicate<UUID> passive, BiPredicate<UUID, UUID> spared) {

    /**
     * @param attacker the player who hit, or {@code null}
     * @param hurt the player who was hit, or {@code null} for a creature
     * @return whether the attacker's summons go after what they hit
     */
    public boolean follows(UUID attacker, UUID hurt) {
        return attacker != null && !passive.test(attacker) && (hurt == null || !spared.test(attacker, hurt));
    }

    /**
     * @param hurt the player who was hit, or {@code null}
     * @param attacker the player who hit, or {@code null} when a creature did
     * @param attackersOwner the owner of the summon that hit, or {@code null}
     * @return whether the hurt player's summons go after whoever hit them
     */
    public boolean defends(UUID hurt, UUID attacker, UUID attackersOwner) {
        // Never their owner's own summon.
        return hurt != null
                && !passive.test(hurt)
                && !hurt.equals(attackersOwner)
                && (attacker == null || !spared.test(hurt, attacker))
                && (attackersOwner == null || !spared.test(hurt, attackersOwner));
    }

    /**
     * Points summons after a hit: the attacker's at the one hit, and the hurt player's at the attacker.
     *
     * @param attackersOwner the owner of the summon that hit, or {@code null}
     * @param summons the loaded summon bodies of a player that join its fights
     * @param guards those that go after whoever hits it
     */
    public <E> void steer(
            UUID attacker,
            UUID hurt,
            UUID attackersOwner,
            E attackerBody,
            E hurtBody,
            Function<UUID, ? extends Iterable<E>> summons,
            Function<UUID, ? extends Iterable<E>> guards,
            BiConsumer<E, E> aim) {
        // What the owner hits, their summons hit.
        if (follows(attacker, hurt)) {
            for (E summon : summons.apply(attacker)) {
                aim.accept(summon, hurtBody);
            }
        }
        // Whoever hits the owner, their summons hit.
        if (defends(hurt, attacker, attackersOwner)) {
            for (E summon : guards.apply(hurt)) {
                aim.accept(summon, attackerBody);
            }
        }
    }

    /** Whether a summon can be pointed at a target: it is in the target's world and is not the target. */
    public static <E> boolean aims(E summon, E target, Predicate<E> here) {
        return here.test(summon) && !summon.equals(target);
    }
}
