package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Cells;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.CellStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeLand;

/**
 * Camps start with the land. The seed picks one spot per cell; when the column holding it is generated the cell waits
 * until what it needs can be read, and then gets one answer for good.
 */
public final class Founding {

    private static final int COLUMN = 32;
    private static final String KIND = "trork";

    private final CellStore store;
    private final CampStore camps;
    private final TribeLand land;
    private final Settlers settlers;
    private final Supplier<TribeRules> rules;
    // Cells noted since the server started: only their plots are still as the world made them.
    private final Set<String> fresh = new HashSet<>();
    private Cells cells;

    public Founding(CellStore store, CampStore camps, TribeLand land, Settlers settlers, Supplier<TribeRules> rules) {
        this.store = store;
        this.camps = camps;
        this.land = land;
        this.settlers = settlers;
        this.rules = rules;
        cells = store.load().orElse(null);
    }

    public static int[] spot(long seed, String world, int cellX, int cellZ, int apart) {
        SplittableRandom random = new SplittableRandom(
                seed ^ world.hashCode() ^ cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL);
        return new int[] {cellX * apart + random.nextInt(apart), cellZ * apart + random.nextInt(apart)};
    }

    /** A column was just generated. Only takes note, so it may be called off the world thread. */
    public synchronized void generated(String world, long seed, int chunkX, int chunkZ) {
        TribeRules now = rules.get();
        if (cells == null || !now.newCamps() || !now.allows(world)) {
            return;
        }
        Map<String, Cells.Waiting> waiting = new HashMap<>(cells.waiting());
        for (int x : new int[] {chunkX * COLUMN, chunkX * COLUMN + COLUMN - 1}) {
            for (int z : new int[] {chunkZ * COLUMN, chunkZ * COLUMN + COLUMN - 1}) {
                int cellX = Math.floorDiv(x, now.apart());
                int cellZ = Math.floorDiv(z, now.apart());
                int[] spot = spot(seed, world, cellX, cellZ, now.apart());
                String key = world + ":" + cellX + ":" + cellZ;
                if (Math.floorDiv(spot[0], COLUMN) == chunkX
                        && Math.floorDiv(spot[1], COLUMN) == chunkZ
                        && !cells.decided().contains(key)
                        && !waiting.containsKey(key)) {
                    waiting.put(key, new Cells.Waiting(world, spot[0], spot[1], null));
                    fresh.add(key);
                }
            }
        }
        if (waiting.size() != cells.waiting().size()) {
            cells = new Cells(cells.decided(), waiting);
            store.save(cells);
        }
    }

    /** Looks again at every waiting cell of the world. Call on its world thread. */
    public synchronized void attempt(String world) {
        if (cells == null) {
            return;
        }
        for (Map.Entry<String, Cells.Waiting> entry :
                Map.copyOf(cells.waiting()).entrySet()) {
            if (entry.getValue().world().equals(world)) {
                attempt(entry.getKey(), entry.getValue());
            }
        }
    }

    private void attempt(String key, Cells.Waiting waiting) {
        String world = waiting.world();
        List<Plant> plants = waiting.plants();
        if (plants == null) {
            Optional<List<Plant>> seen =
                    fresh.contains(key) ? land.plants(world, waiting.x(), waiting.z()) : Optional.of(List.of());
            if (seen.isEmpty()) {
                return;
            }
            plants = seen.get();
            Map<String, Cells.Waiting> next = new HashMap<>(cells.waiting());
            next.put(key, new Cells.Waiting(world, waiting.x(), waiting.z(), plants));
            cells = new Cells(cells.decided(), next);
            store.save(cells);
        }
        TribeRules now = rules.get();
        if (!now.newCamps() || !now.allows(world)) {
            return;
        }
        Optional<BlockSpot> spawn = land.spawn(world);
        if (spawn.isEmpty()) {
            return;
        }
        List<Camp> others = camps.load();
        if (near(spawn.get(), waiting, now.spawnGap())
                || others.size() >= now.campLimit()
                || others.stream()
                        .anyMatch(camp ->
                                camp.centre().world().equals(world) && near(camp.centre(), waiting, now.apart()))) {
            decide(key);
            return;
        }
        Optional<TribeLand.Survey> survey = land.survey(world, waiting.x(), waiting.z());
        if (survey.isEmpty()) {
            return;
        }
        TribeLand.Survey ground = survey.get();
        if (!ground.soil() || !ground.flat() || ground.water() || ground.trees() < now.trees()) {
            decide(key);
            return;
        }
        BlockSpot centre = new BlockSpot(world, waiting.x(), ground.y(), waiting.z());
        Optional<Boolean> claimed = land.claimed(centre, TribeRules.CLAIM_MARGIN);
        if (claimed.isEmpty()) {
            return;
        }
        Optional<List<UUID>> room =
                claimed.get() ? Optional.empty() : settlers.reserve(Math.min(now.members(), now.memberLimit()));
        if (room.isEmpty()) {
            decide(key);
            return;
        }
        found(key, centre, room.get(), plants);
    }

    private void found(String key, BlockSpot centre, List<UUID> ids, List<Plant> plants) {
        // The cell is decided before the camp is made, so that the same land never gets a second one.
        if (!decide(key)) {
            settlers.release(ids);
            return;
        }
        List<Member> members = ids.stream()
                .map(id ->
                        new Member(id, id.equals(ids.getFirst()) ? "chief" : "worker", Duration.ZERO, Duration.ZERO, 0))
                .toList();
        Camp camp = Camp.founded(UUID.randomUUID(), KIND, KIND, centre).settled(members, plants);
        if (!settlers.settle(ids, camp) || !camps.save(camp)) {
            settlers.release(ids);
        }
    }

    private boolean decide(String key) {
        Set<String> decided = new HashSet<>(cells.decided());
        decided.add(key);
        Map<String, Cells.Waiting> waiting = new HashMap<>(cells.waiting());
        waiting.remove(key);
        Cells next = new Cells(decided, waiting);
        if (!store.save(next)) {
            return false;
        }
        cells = next;
        return true;
    }

    private static boolean near(BlockSpot at, Cells.Waiting waiting, int blocks) {
        long x = at.x() - waiting.x();
        long z = at.z() - waiting.z();
        return x * x + z * z < (long) blocks * blocks;
    }
}
