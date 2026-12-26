package net.ofatech.helixcore.application.genetics;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.GeneExposure;
import net.ofatech.helixcore.domain.ports.GeneExposureStore;

/** When radiation changes a gene (radiation design, section 8). */
public final class GeneChanges {

    /**
     * The radiation sickness of a player in one second.
     *
     * @param quick the quick dose in gray
     * @param sick there is a sickness
     * @param ill it has reached the illness
     * @param waiting it is held because the player cannot be hurt
     * @param treated medicine was taken against it
     */
    public record Sickness(double quick, boolean sick, boolean ill, boolean waiting, boolean treated) {}

    public interface Told {
        void warn(PlayerId player);

        void changed(PlayerId player, GeneticsService.GeneChanged change);
    }

    private static final double START_GRAY = 2.5;
    private static final int WAIT_SECONDS = 600;
    // A stop loses at most this much of the wait, which makes it longer and never shorter.
    private static final int KEPT_EVERY = 30;
    private static final long GAP_MILLIS = Duration.ofDays(30).toMillis();

    private final GeneticsService genetics;
    private final GeneExposureStore store;
    private final BooleanSupplier on;
    private final DoubleSupplier chance;
    private final DoubleSupplier roll;
    private final Clock clock;
    private final Told told;
    private final Map<PlayerId, GeneExposure> exposures = new ConcurrentHashMap<>();

    public GeneChanges(
            GeneticsService genetics,
            GeneExposureStore store,
            BooleanSupplier on,
            DoubleSupplier chance,
            DoubleSupplier roll,
            Clock clock,
            Told told) {
        this.genetics = genetics;
        this.store = store;
        this.on = on;
        this.chance = chance;
        this.roll = roll;
        this.clock = clock;
        this.told = told;
    }

    /** Call once a second for each online player, also without a dose: a roll can still be to come. */
    public void second(PlayerId player, Sickness sickness) {
        // The messages and the change itself happen outside the lock.
        step(player, sickness).run();
    }

    private synchronized Runnable step(PlayerId player, Sickness now) {
        Runnable nothing = () -> {};
        GeneExposure at = of(player);
        if (!on.getAsBoolean()) {
            if (at.warned() || at.over()) {
                keep(player, at.cleared());
            }
            return nothing;
        }
        if (at.over()) {
            if (!now.sick()) {
                keep(player, at.cleared());
            }
            return nothing;
        }
        if (now.treated()) {
            if (now.sick()) {
                prevent(player, at);
            } else if (at.warned()) {
                keep(player, at.cleared());
            }
            return nothing;
        }
        if (!at.warned()) {
            if (now.sick()
                    && now.quick() >= START_GRAY
                    && clock.millis() - at.changedAt() >= GAP_MILLIS
                    && genetics.open(player)) {
                keep(player, new GeneExposure(true, 0, now.ill(), false, at.changedAt()));
                return () -> told.warn(player);
            }
            return nothing;
        }
        boolean ill = at.ill() || now.ill();
        if (!ill && !now.sick()) {
            keep(player, at.cleared());
            return nothing;
        }
        if (now.waiting()) {
            return nothing;
        }
        int waited = Math.min(WAIT_SECONDS, at.waited() + 1);
        if (!ill || waited < WAIT_SECONDS) {
            GeneExposure next = new GeneExposure(true, waited, ill, false, at.changedAt());
            if (ill != at.ill() || waited % KEPT_EVERY == 0) {
                keep(player, next);
            } else {
                exposures.put(player, next);
            }
            return nothing;
        }
        boolean hit = roll.getAsDouble() < chance.getAsDouble() && genetics.open(player);
        long changedAt = hit ? clock.millis() : at.changedAt();
        // Nothing changes unless the roll is on file, so no restart rolls it again.
        if (!keep(player, new GeneExposure(false, 0, true, true, changedAt)) || !hit) {
            return nothing;
        }
        return () -> genetics.irradiate(player).ifPresent(change -> told.changed(player, change));
    }

    /** Medicine was taken. */
    public synchronized void medicine(PlayerId player) {
        prevent(player, of(player));
    }

    /** Whether the player was told their genes may change and nothing is decided yet. */
    public synchronized boolean warned(PlayerId player) {
        return on.getAsBoolean() && of(player).warned();
    }

    public synchronized void died(PlayerId player) {
        GeneExposure at = of(player);
        if (at.warned()) {
            keep(player, at.cleared());
        }
    }

    public synchronized void left(PlayerId player) {
        exposures.remove(player);
    }

    private void prevent(PlayerId player, GeneExposure at) {
        keep(player, new GeneExposure(false, 0, at.ill(), true, at.changedAt()));
    }

    private GeneExposure of(PlayerId player) {
        return exposures.computeIfAbsent(player, store::load);
    }

    private boolean keep(PlayerId player, GeneExposure next) {
        exposures.put(player, next);
        return store.save(player, next);
    }
}
