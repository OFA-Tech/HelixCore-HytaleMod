package net.ofatech.helixcore.application.tribe;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;

/**
 * Records the game's own villages as camps. The game keeps owning their NPCs: the record has no members and a kind that
 * nobody tends, so nothing is spawned, removed, built or felled there.
 */
public final class Villages {

    private static final int MARKERS = 3;
    private static final int WITHIN = 48;
    private static final int APART = 96;

    private final CampStore camps;
    private final Supplier<TribeRules> rules;
    private final BooleanSupplier on;
    private final Function<String, Optional<String>> race;
    // The markers met since the server started that no village has taken yet, of one people in one world.
    private final Map<String, Set<BlockSpot>> seen = new HashMap<>();

    /** @param race the race whose village a marker belongs to, {@link CampKinds#villageRace} */
    public Villages(
            CampStore camps, Supplier<TribeRules> rules, BooleanSupplier on, Function<String, Optional<String>> race) {
        this.race = race;
        this.camps = camps;
        this.rules = rules;
        this.on = on;
    }

    /** A spawn marker of the game came into the world, newly placed or loaded with its land. */
    public synchronized void marker(String id, BlockSpot at) {
        // Only the peoples HelixCore has a race for. Unreadable camps would look like none, and be recorded twice.
        Optional<String> people = race.apply(id);
        if (people.isEmpty() || !on.getAsBoolean() || !rules.get().allows(at.world()) || !camps.readable()) {
            return;
        }
        if (camps.load().stream().anyMatch(camp -> near(camp.centre(), at, APART))) {
            return;
        }
        Set<BlockSpot> world = seen.computeIfAbsent(at.world() + '\n' + people.get(), name -> new LinkedHashSet<>());
        world.add(at);
        // Any marker next to the new one may be the middle of the group, so that loading order does not matter.
        for (BlockSpot middle :
                world.stream().filter(spot -> near(spot, at, WITHIN)).toList()) {
            List<BlockSpot> group =
                    world.stream().filter(spot -> near(spot, middle, WITHIN)).toList();
            if (group.size() >= MARKERS) {
                record(at.world(), people.get(), group, world);
                return;
            }
        }
    }

    private void record(String world, String people, List<BlockSpot> group, Set<BlockSpot> waiting) {
        BlockSpot centre =
                new BlockSpot(world, mean(group, BlockSpot::x), mean(group, BlockSpot::y), mean(group, BlockSpot::z));
        if (camps.save(Camp.founded(UUID.randomUUID(), Camp.VILLAGE, people, centre))) {
            waiting.removeIf(spot -> near(spot, centre, APART));
        }
    }

    private static int mean(List<BlockSpot> spots, java.util.function.ToIntFunction<BlockSpot> part) {
        return (int) Math.round(spots.stream().mapToInt(part).average().orElseThrow());
    }

    private static boolean near(BlockSpot a, BlockSpot b, int distance) {
        long x = a.x() - b.x();
        long z = a.z() - b.z();
        return a.world().equals(b.world()) && x * x + z * z <= (long) distance * distance;
    }
}
