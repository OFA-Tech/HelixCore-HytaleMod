package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.TribeRank.Right;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.Settlers;

/** A befriended camp in its group's wars: its warriors go for the nearest enemy player who comes close. */
public final class CampWar {

    private static final double SEES = 16;
    // Further than it sees, so that nobody at the edge is picked up and dropped again and again.
    private static final double LETS_GO = 24;
    private static final Duration EVERY = Duration.ofSeconds(1);

    /** A player in the world, and where. */
    public record Near(UUID player, double x, double y, double z, boolean dead) {}

    private record Aim(String world, UUID player, List<UUID> warriors) {}

    private final Map<UUID, Aim> aims = new ConcurrentHashMap<>();
    private final Map<String, Duration> waited = new ConcurrentHashMap<>();

    private final CampStore camps;
    private final CampKinds kinds;
    private final Settlers settlers;
    private final BiPredicate<String, PlayerId> atWar;
    private final BooleanSupplier on;
    private final Supplier<TribeRules> rules;
    private final CampRule mods;
    private final Function<Camp, Set<UUID>> attackers;

    public CampWar(
            CampStore camps,
            CampKinds kinds,
            Settlers settlers,
            BiPredicate<String, PlayerId> atWar,
            BooleanSupplier on,
            Supplier<TribeRules> rules,
            CampRule mods,
            Function<Camp, Set<UUID>> attackers) {
        this.camps = camps;
        this.kinds = kinds;
        this.settlers = settlers;
        this.atWar = atWar;
        this.on = on;
        this.rules = rules;
        this.mods = mods;
        this.attackers = attackers;
    }

    /** Whether the camp is at work: running, with the mod of its kind there. */
    public boolean works(Camp camp) {
        return rules.get().runs(camp) && kinds.has(camp.kind());
    }

    /** Whether a warrior of the camp is close to this player. It waits for the player's world. */
    public boolean guards(PlayerId player, Camp camp) {
        return settlers.near(warriors(camp), player, CampTies.GUARD_REACH);
    }

    private List<UUID> warriors(Camp camp) {
        return camp.members().stream()
                .filter(member -> kinds.ranks(camp.kind()).may(member, Right.GUARD))
                .map(member -> member.id())
                .toList();
    }

    /** Call on the world's thread, every tick. */
    public void tick(
            String world, Duration elapsed, Predicate<Camp> loaded, BooleanSupplier pvp, Supplier<List<Near>> players) {
        if (waited.merge(world, elapsed, Duration::plus).compareTo(EVERY) < 0) {
            return;
        }
        waited.put(world, Duration.ZERO);
        boolean fighting = on.getAsBoolean() && pvp.getAsBoolean();
        if (!fighting && aims.isEmpty()) {
            return;
        }
        List<Camp> here = camps.load().stream()
                .filter(camp -> camp.centre().world().equals(world))
                .toList();
        // A camp that is gone takes its warriors' target with it.
        aims.forEach((id, aim) -> {
            if (aim.world().equals(world)
                    && here.stream().noneMatch(camp -> camp.id().equals(id))) {
                aim.warriors().forEach(warrior -> settlers.calm(warrior, aim.player()));
                aims.remove(id);
            }
        });
        List<Near> near = null;
        for (Camp camp : here) {
            Aim before = aims.get(camp.id());
            boolean may = fighting
                    && camp.tie() != null
                    && rules.get().runs(camp)
                    && kinds.has(camp.kind())
                    && loaded.test(camp);
            if (!may && before == null) {
                continue;
            }
            near = near == null ? players.get() : near;
            UUID target = may ? choose(camp, before, near) : null;
            if (before != null && !before.player().equals(target)) {
                drop(camp, before, near);
            }
            if (target != null) {
                aim(camp, target);
            }
        }
    }

    // The nearest enemy it sees; with none, the one it has while that one is still close.
    private UUID choose(Camp camp, Aim before, List<Near> near) {
        return near.stream()
                .filter(one -> !one.dead())
                .filter(one -> distance(camp, one)
                        <= (before != null && before.player().equals(one.player()) ? LETS_GO : SEES))
                .sorted(Comparator.comparing((Near one) -> distance(camp, one) > SEES)
                        .thenComparingDouble(one -> distance(camp, one)))
                .map(Near::player)
                .filter(player -> atWar.test(camp.tie().group(), PlayerId.of(player))
                        && mods.mayAttack(camp, PlayerId.of(player)))
                .findFirst()
                .orElse(null);
    }

    private void aim(Camp camp, UUID target) {
        // Warriors fighting someone else finish that first.
        if (attackers.apply(camp).stream().anyMatch(other -> !other.equals(target))) {
            return;
        }
        List<UUID> warriors = warriors(camp);
        warriors.forEach(warrior -> settlers.aim(warrior, target));
        aims.put(camp.id(), new Aim(camp.centre().world(), target, warriors));
    }

    private void drop(Camp camp, Aim aim, List<Near> near) {
        aims.remove(camp.id());
        // Who has hurt a member is still fought, unless dead or gone.
        boolean answering = attackers.apply(camp).contains(aim.player())
                && near.stream().anyMatch(one -> one.player().equals(aim.player()) && !one.dead());
        if (!answering) {
            aim.warriors().forEach(warrior -> settlers.calm(warrior, aim.player()));
        }
    }

    private static double distance(Camp camp, Near one) {
        double x = camp.centre().x() + 0.5 - one.x();
        double y = camp.centre().y() - one.y();
        double z = camp.centre().z() + 0.5 - one.z();
        return Math.sqrt(x * x + y * y + z * z);
    }
}
