package net.ofatech.helixcore.application.power;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToDoubleBiFunction;

/**
 * What powers make of one hit. {@code self} is whoever struck, or {@code null} for a creature that holds none;
 * {@code owner} is the player a creature strikes for, or {@code null}. An owned creature is judged with its
 * owner's guard piercing, banes and kind, and keeps its own strength.
 */
public final class HitTraits {

    public static final String GUARD = "helixcore:guard";
    public static final String PIERCE = "helixcore:pierce";
    public static final String BANE = "helixcore:bane-";
    public static final String WEAKNESS_TO = "helixcore:weakness-to-";
    public static final String WEAKNESS_ITEM = "helixcore:weakness-item-";
    public static final String STRENGTH = "helixcore:strength";
    public static final String INVULNERABLE = "helixcore:invulnerable";
    public static final String FALL_IMMUNITY = "helixcore:fall-immunity";
    public static final String RESISTANCE = "helixcore:resistance-";

    public static final String REFLECT = "helixcore:reflect";

    /** One hit on a holder, and what the game can do about it. */
    public interface Hit {
        float amount();

        void amount(float left);

        /** Whether it was dealt by another who can be hit back. */
        boolean fromAnother();

        void turnBack(float back);

        void duel();

        void secondChance();

        /** The hit did something. */
        void hurt();
    }

    private final ToDoubleBiFunction<UUID, String> traits;
    private final Function<UUID, Set<String>> tags;

    public HitTraits(ToDoubleBiFunction<UUID, String> traits, Function<UUID, Set<String>> tags) {
        this.traits = traits;
        this.tags = tags;
    }

    /** How much of a hit goes back to the attacker: at most nine tenths, and nothing under half a point. */
    public static float reflected(double trait, float damage) {
        double back = damage * Math.min(0.9, trait);
        return back >= 0.5 ? (float) back : 0;
    }

    /** Damage with a part added, or taken away when the part is negative; never below zero. */
    public static float scaled(float damage, double part) {
        return (float) Math.max(0, damage * (1 + part));
    }

    /** Whether the holder takes nothing at all from a hit of this cause: invulnerable, or immune to the fall. */
    public boolean untouched(UUID holder, String cause) {
        return traits.applyAsDouble(holder, INVULNERABLE) > 0
                || "Fall".equals(cause) && traits.applyAsDouble(holder, FALL_IMMUNITY) > 0;
    }

    /** What is left of a hit after the holder's resistance to its cause; a negative resistance adds to it. */
    public float resisted(UUID holder, String cause, float damage) {
        double resistance = traits.applyAsDouble(holder, RESISTANCE + cause.toLowerCase(Locale.ROOT));
        return resistance == 0 ? damage : scaled(damage, -Math.min(1, resistance));
    }

    /**
     * Everything done to a hit on its way in, in this order: what stops it whole, the resistance, what goes back,
     * then the duel and the second chance, which judge what is left.
     */
    public void taken(UUID holder, String cause, Hit hit) {
        if (untouched(holder, cause)) {
            hit.amount(0);
            return;
        }
        hit.amount(resisted(holder, cause, hit.amount()));
        float back = reflected(traits.applyAsDouble(holder, REFLECT), hit.amount());
        if (back > 0 && hit.fromAnother()) {
            hit.amount(hit.amount() - back);
            hit.turnBack(back);
        }
        hit.duel();
        hit.secondChance();
        if (hit.amount() > 0) {
            hit.hurt();
        }
    }

    /** Whether the hurt one's guard stops the whole hit. */
    public boolean stopped(UUID self, UUID owner, UUID hurt) {
        UUID judge = owner != null ? owner : self;
        if (judge == null) {
            return false;
        }
        double guard = traits.applyAsDouble(hurt, GUARD);
        return guard > 0 && !judge.equals(hurt) && traits.applyAsDouble(judge, PIERCE) < guard;
    }

    /**
     * @param item the id of what the striker held, or {@code null}
     * @return the part to add to the damage
     */
    public double more(UUID self, UUID owner, UUID hurt, String item) {
        UUID judge = owner != null ? owner : self;
        if (judge == null) {
            return 0;
        }
        double more = self == null ? 0 : traits.applyAsDouble(self, STRENGTH);
        if (hurt == null) {
            return more;
        }
        for (String tag : tags.apply(hurt)) {
            more += traits.applyAsDouble(judge, BANE + tag.toLowerCase(Locale.ROOT));
        }
        for (String tag : tags.apply(judge)) {
            more += traits.applyAsDouble(hurt, WEAKNESS_TO + tag.toLowerCase(Locale.ROOT));
        }
        if (item != null) {
            more += traits.applyAsDouble(hurt, WEAKNESS_ITEM + item.toLowerCase(Locale.ROOT));
        }
        return more;
    }

    /** What a block takes from a player with so much mining haste. */
    public static float mined(float damage, double haste) {
        return haste == 0 ? damage : scaled(damage, haste);
    }
}
