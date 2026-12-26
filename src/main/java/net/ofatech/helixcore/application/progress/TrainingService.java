package net.ofatech.helixcore.application.progress;

import java.util.List;
import java.util.Random;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.TrainingApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.hud.DrillSession;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.domain.model.progress.Drill;

/** The drills there are, and what a finished one pays. */
public final class TrainingService implements TrainingApi {

    /** A multiplier on what every drill pays the holder; 1 by default. */
    public static final String GAIN = "helixcore:training-gain";

    /** Hears the points of a finished drill as signals. */
    public interface Signals {
        void fire(PlayerId player, String signal, int amount);
    }

    private final Entries<Drill> drills;
    private final EnergyService energies;
    private final PowersApi powers;
    private final Signals signals;
    private volatile BiConsumer<PlayerId, DrillSession> pages = (player, session) -> {};

    public TrainingService(Tables tables, EnergyService energies, PowersApi powers, Signals signals) {
        drills = new Entries<>(tables, "drills", "Drills");
        this.energies = energies;
        this.powers = powers;
        this.signals = signals;
    }

    /**
     * @param pages shows a play of a drill to a player
     */
    public void onOpen(BiConsumer<PlayerId, DrillSession> pages) {
        this.pages = pages;
    }

    @Override
    public Subscription register(String modId, int priority, Drill drill) {
        return drills.put(modId, priority, drill.id(), drill);
    }

    @Override
    public List<Drill> drills() {
        synchronized (drills) {
            return List.copyOf(drills.values());
        }
    }

    @Override
    public boolean open(PlayerId player, String drillId) {
        Drill drill = drills.get(drillId);
        if (drill == null) {
            return false;
        }
        pages.accept(
                player,
                new DrillSession(
                        player, drill, System::currentTimeMillis, new Random(), points -> pay(player, drill, points)));
        return true;
    }

    /**
     * Pays a finished drill and fires its signals.
     *
     * @return what was earned, to show; empty if nothing
     */
    public String pay(PlayerId player, Drill drill, int points) {
        if (points <= 0) {
            return "";
        }
        signals.fire(player, "training", points);
        signals.fire(player, "training:" + drill.id(), points);
        double earned = points * drill.perPoint() * Math.max(0, powers.trait(player, GAIN));
        if (drill.energyId().isEmpty() || earned <= 0) {
            return "";
        }
        energies.add(player, drill.energyId(), earned);
        return "Earned " + Math.round(earned * 10) / 10.0 + ".";
    }
}
