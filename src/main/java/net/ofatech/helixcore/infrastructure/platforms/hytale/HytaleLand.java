package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.heightmap.HeightmapColumn;
import com.hypixel.hytale.server.core.universe.world.events.ChunkPreLoadProcessEvent;
import com.hypixel.hytale.server.core.universe.world.spawn.ISpawnProvider;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.application.tribe.Founding;

/** What founding needs from the game besides blocks. */
public final class HytaleLand {

    private HytaleLand() {}

    /** Runs on the chunk's loading thread: only passes the column on. */
    public static void generated(Founding founding, ChunkPreLoadProcessEvent event) {
        if (event.isNewlyGenerated()) {
            World world = event.getWorld();
            founding.generated(
                    world.getName(),
                    world.getWorldConfig().getSeed(),
                    event.getChunk().getX(),
                    event.getChunk().getZ());
        }
    }

    /** The highest block of a loaded column. Loads nothing. Call on the world thread. */
    public static OptionalInt top(String name, int x, int z) {
        World world = Universe.get().getWorld(name);
        if (world == null) {
            return OptionalInt.empty();
        }
        ChunkStore chunks = world.getChunkStore();
        Ref<ChunkStore> column = chunks.getChunkReference(ChunkUtil.indexChunkFromBlock(x, z));
        HeightmapColumn heights = column == null || !column.isValid()
                ? null
                : chunks.getStore().getComponent(column, HeightmapColumn.getComponentType());
        return heights == null ? OptionalInt.empty() : OptionalInt.of(heights.getHeight(x, z));
    }

    public static long seed(String name) {
        World world = Universe.get().getWorld(name);
        return world == null ? 0 : world.getWorldConfig().getSeed();
    }

    // Deprecated, and the only way to a distance over the ground: isWithinSpawnDistance counts height.
    @SuppressWarnings("deprecation")
    public static List<BlockSpot> spawns(String name) {
        World world = Universe.get().getWorld(name);
        ISpawnProvider provider = world == null ? null : world.getWorldConfig().getSpawnProvider();
        Transform[] points = provider == null ? null : provider.getSpawnPoints();
        return points == null
                ? List.of()
                : Arrays.stream(points)
                        .map(point -> new BlockSpot(
                                name,
                                (int) Math.floor(point.getPosition().x()),
                                (int) Math.floor(point.getPosition().y()),
                                (int) Math.floor(point.getPosition().z())))
                        .toList();
    }
}
