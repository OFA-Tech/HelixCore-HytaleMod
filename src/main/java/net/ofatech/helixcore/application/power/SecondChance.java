package net.ofatech.helixcore.application.power;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.ToDoubleBiFunction;

/** A hit that would kill leaves a fifth of the holder's health instead, once every five minutes. */
public final class SecondChance {

    public static final String TRAIT = "helixcore:second-chance";

    private static final float HEALTH_LEFT = 0.2f;
    private static final long COOLDOWN_MILLIS = 300_000;

    private final ToDoubleBiFunction<UUID, String> traits;
    private final LongSupplier millis;
    private final Map<UUID, Long> ready = new ConcurrentHashMap<>();

    /** What the hit does instead: the damage still dealt, and the health given when the holder is under a fifth. */
    public record Saved(float damage, float heal) {}

    public SecondChance(ToDoubleBiFunction<UUID, String> traits, LongSupplier millis) {
        this.traits = traits;
        this.millis = millis;
    }

    /** Empty when the hit stands. */
    public Optional<Saved> save(UUID holder, float damage, float health, float max) {
        long now = millis.getAsLong();
        if (max <= 0
                || damage < health
                || traits.applyAsDouble(holder, TRAIT) <= 0
                || now < ready.getOrDefault(holder, 0L)) {
            return Optional.empty();
        }
        ready.put(holder, now + COOLDOWN_MILLIS);
        float left = HEALTH_LEFT * max;
        return Optional.of(health > left ? new Saved(health - left, 0) : new Saved(0, left - health));
    }
}
