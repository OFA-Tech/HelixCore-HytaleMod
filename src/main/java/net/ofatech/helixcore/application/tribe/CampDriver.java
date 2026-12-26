package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.Settlers;

/**
 * Runs the founded camps of one world: the dead leave, time passes, members get bodies and removed camps are cleared up.
 * A camp being founded is left to {@link Founding}.
 */
public final class CampDriver {

    private static final Duration SAVE_EVERY = Duration.ofMinutes(1);

    private final CampStore camps;
    private final Settlers settlers;
    private final CampLife life;
    private final CampAdmin admin;
    private final Supplier<TribeRules> rules;
    // Time each camp has not been given yet, so that it is written once a minute and not on every tick.
    private final Map<UUID, Pending> pending = new HashMap<>();

    private record Pending(Duration time, boolean loaded, boolean runs) {}

    public CampDriver(CampStore camps, Settlers settlers, CampLife life, CampAdmin admin, Supplier<TribeRules> rules) {
        this.camps = camps;
        this.settlers = settlers;
        this.life = life;
        this.admin = admin;
        this.rules = rules;
    }

    /**
     * Call on the world's thread, every few seconds.
     *
     * @param elapsed server time since the last call for this world
     * @param loaded whether a camp's land is loaded
     * @param blocks how many blocks a camp may change
     */
    public synchronized void tick(String world, Duration elapsed, Predicate<Camp> loaded, int blocks) {
        for (Camp camp : camps.load()) {
            if (camp.centre().world().equals(world) && camp.state() != Camp.State.FOUNDING) {
                tick(camp, elapsed, loaded.test(camp), blocks);
            }
        }
    }

    private void tick(Camp camp, Duration elapsed, boolean loaded, int blocks) {
        List<UUID> dead = settlers.dead(camp.id());
        boolean lost = false;
        if (!dead.isEmpty()) {
            List<Member> alive = camp.members().stream()
                    .filter(member -> !dead.contains(member.id()))
                    .toList();
            if (alive.isEmpty() && !camp.members().isEmpty()) {
                // The members stay listed, so that clearing up deletes their records before the camp.
                if (camp.state() != Camp.State.REMOVING) {
                    camp = admin.remove(camp).orElse(null);
                    if (camp == null) {
                        return;
                    }
                }
            } else {
                // The camp is saved without them before their records go.
                if (alive.size() < camp.members().size()) {
                    camp = camp.settled(alive, camp.plants());
                    if (!camps.save(camp)) {
                        return;
                    }
                    lost = true;
                }
                if (!settlers.delete(dead) && camp.state() == Camp.State.REMOVING) {
                    return;
                }
            }
        }
        Camp lived = lived(camp, elapsed, loaded, lost);
        if (lived.state() == Camp.State.REMOVING) {
            if (admin.clearUp(lived, blocks).isEmpty()) {
                pending.remove(lived.id());
            }
        } else if (loaded) {
            lived.members().forEach(member -> settlers.embody(member.id(), lived.centre()));
        }
    }

    private Camp lived(Camp camp, Duration elapsed, boolean loaded, boolean now) {
        boolean runs = rules.get().runs(camp);
        Pending held = pending.get(camp.id());
        // Time waiting from before a stop, a start or a load is dropped: under a minute, and never caught up.
        Duration time = held != null && held.loaded() == loaded && held.runs() == runs
                ? held.time().plus(elapsed)
                : elapsed;
        if (now || time.compareTo(SAVE_EVERY) >= 0) {
            Camp next = life.lived(camp, time, loaded);
            if (camps.save(next)) {
                pending.remove(camp.id());
                return next;
            }
        }
        pending.put(camp.id(), new Pending(time, loaded, runs));
        return camp;
    }
}
