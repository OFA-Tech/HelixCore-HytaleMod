package net.ofatech.helixcore.application.power;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.MetersApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Meter;
import net.ofatech.helixcore.domain.model.power.Resource;

/**
 * Fills meters from the signals worth some, drains them when a player is idle, and does what their thresholds
 * say as they rise and fall. It saves nothing of its own: a meter's amount is an energy.
 */
public final class MeterService implements MetersApi {

    private final EnergyService energies;
    private final PowersApi powers;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final NeedService.Warnings warnings;
    private final Clock clock;
    private final Entries<Meter> meters;
    private final Set<PlayerId> online = ConcurrentHashMap.newKeySet();
    // When each "player|energy" last gained, in milliseconds since 1970.
    private final Map<String, Long> gained = new ConcurrentHashMap<>();
    // "player|energy|threshold number" of every threshold a player is at or above now.
    private final Set<String> above = ConcurrentHashMap.newKeySet();

    /**
     * @param energies the bars
     * @param powers tells which energies a player has, and carries what a threshold gives
     * @param actions runs what happens when a threshold is reached
     * @param warnings tells the player when a threshold is reached
     * @param clock tells the time
     */
    public MeterService(
            Tables tables,
            EnergyService energies,
            PowersApi powers,
            BiConsumer<PlayerId, List<Action>> actions,
            NeedService.Warnings warnings,
            Clock clock) {
        meters = new Entries<>(tables, "meters", "Meters");
        this.energies = energies;
        this.powers = powers;
        this.actions = actions;
        this.warnings = warnings;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Meter meter) {
        return meters.put(modId, priority, Guard.notNull(meter, "meter").energy(), meter);
    }

    /** Called for every signal fired. */
    public void onSignal(PlayerId player, String signal, int amount) {
        List<Runnable> steps = new java.util.ArrayList<>();
        for (Meter meter : meters.values()) {
            Double gain = meter.gains().get(signal);
            if (gain != null && amount > 0) {
                steps.add(() -> {
                    if (powers.energies(player).contains(meter.energy())) {
                        energies.add(player, meter.energy(), gain * amount);
                        gained.put(key(player, meter), clock.millis());
                        check(player, meter, false);
                    }
                });
            }
        }
        Later.all(steps);
    }

    /** Starts watching a player who joined. */
    public void load(PlayerId player) {
        online.add(player);
        // The bar was saved: what it already reached gives again, without its notice and actions.
        Later.all(meters.values().stream()
                .<Runnable>map(meter -> () -> check(player, meter, true))
                .toList());
    }

    /** Drops what is kept for a player who left; their bars stay where they were. */
    public void forget(PlayerId player) {
        online.remove(player);
        gained.keySet().removeIf(key -> key.startsWith(player.value() + "|"));
        above.removeIf(key -> key.startsWith(player.value() + "|"));
    }

    /** Called every second: drains the bars of idle players. */
    public void tick() {
        long now = clock.millis();
        List<Runnable> steps = new java.util.ArrayList<>();
        for (PlayerId player : online) {
            for (Meter meter : meters.values()) {
                steps.add(() -> {
                    if (!powers.energies(player).contains(meter.energy())) {
                        return;
                    }
                    long idle = now - gained.getOrDefault(key(player, meter), 0L);
                    if (meter.decayPerSecond() > 0 && idle >= meter.decayAfter().toMillis()) {
                        energies.add(player, meter.energy(), -meter.decayPerSecond());
                    }
                    check(player, meter, false);
                });
            }
        }
        Later.all(steps);
    }

    // Does what the thresholds say for the ones the bar just rose to or fell under.
    private void check(PlayerId player, Meter meter, boolean quiet) {
        // Run after the lock is let go: an action may fire a signal that comes back here.
        List<Runnable> later = new java.util.ArrayList<>();
        try (var _ = Later.hold()) {
            synchronized (above) {
                Later.guarded(() -> mark(player, meter, quiet, later));
            }
            later.forEach(Later::run);
        }
    }

    private void mark(PlayerId player, Meter meter, boolean quiet, List<Runnable> later) {
        double max = energies.registered().stream()
                .filter(resource -> resource.id().equals(meter.energy()))
                .mapToDouble(Resource::max)
                .findFirst()
                .orElse(0);
        if (max <= 0) {
            return;
        }
        double part = energies.available(player, meter.energy()) / max;
        for (int index = 0; index < meter.thresholds().size(); index++) {
            Meter.Threshold threshold = meter.thresholds().get(index);
            String key = key(player, meter) + "|" + index;
            String source = "meter:" + meter.energy() + ":" + index;
            // A hair of tolerance, so a bar filled in thirds reaches "full".
            if (part >= threshold.at() - 1e-9) {
                if (above.add(key)) {
                    give(player, source, key, threshold);
                    if (!quiet && !threshold.notice().isEmpty()) {
                        Later.run(() -> warnings.post(player, name(meter), threshold.notice()));
                    }
                    if (!quiet && !threshold.onReach().isEmpty()) {
                        later.add(() -> actions.accept(player, threshold.onReach()));
                    }
                }
            } else if (above.remove(key)) {
                give(player, source, key, threshold);
            }
        }
    }

    private void give(PlayerId player, String source, String key, Meter.Threshold threshold) {
        Later.run(() -> Newest.give(
                () -> above.contains(key) ? threshold.whileAbove() : List.<Contribution>of(),
                gives -> powers.set(player, source, gives)));
    }

    private String name(Meter meter) {
        return energies.registered().stream()
                .filter(resource -> resource.id().equals(meter.energy()))
                .map(Resource::name)
                .findFirst()
                .orElse(meter.energy());
    }

    private static String key(PlayerId player, Meter meter) {
        return player.value() + "|" + meter.energy();
    }
}
