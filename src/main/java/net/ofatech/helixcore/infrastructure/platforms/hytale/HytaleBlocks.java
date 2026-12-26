package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.blocktype.component.BlockPhysics;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.ChunkColumn;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;

/**
 * Reads the blocks of loaded land and never loads any. What cannot be read is nothing at all, never air. Call it on the
 * thread of the block's world.
 */
public final class HytaleBlocks {

    private HytaleBlocks() {}

    /** @return the block, or null when it cannot be read now */
    public static TreeScan.Block block(BlockSpot at) {
        World world = Universe.get().getWorld(at.world());
        if (world == null) {
            return null;
        }
        ChunkStore chunks = world.getChunkStore();
        Ref<ChunkStore> section = chunks.getChunkSectionReferenceAtBlock(at.x(), at.y(), at.z());
        if (section != null && section.isValid()) {
            return read(
                    chunks.getStore().getComponent(section, BlockSection.getComponentType()),
                    chunks.getStore().getComponent(section, BlockPhysics.getComponentType()),
                    chunks.getStore().getComponent(section, FluidSection.getComponentType()),
                    at);
        }
        Holder<ChunkStore> parked = parked(chunks, at);
        return parked == null
                ? null
                : read(
                        parked.getComponent(BlockSection.getComponentType()),
                        parked.getComponent(BlockPhysics.getComponentType()),
                        parked.getComponent(FluidSection.getComponentType()),
                        at);
    }

    // An unloaded section of a loaded column stays in memory with its column, blocks and all. So a missing section
    // says nothing about air: without that copy the block cannot be read.
    // Deprecated, and still where the game keeps them in 0.8.3.
    @SuppressWarnings("deprecation")
    private static Holder<ChunkStore> parked(ChunkStore chunks, BlockSpot at) {
        Ref<ChunkStore> column = chunks.getChunkReference(ChunkUtil.indexChunkFromBlock(at.x(), at.z()));
        ChunkColumn sections = column == null || !column.isValid()
                ? null
                : chunks.getStore().getComponent(column, ChunkColumn.getComponentType());
        Holder<ChunkStore>[] parked = sections == null ? null : sections.getSectionHolders();
        int y = ChunkUtil.chunkCoordinate(at.y());
        return parked == null || y < 0 || y >= parked.length ? null : parked[y];
    }

    // Water is a layer of its own: a flooded empty cell is read as Fluid, not as air.
    private static TreeScan.Block read(BlockSection blocks, BlockPhysics physics, FluidSection fluids, BlockSpot at) {
        BlockType type = blocks == null ? null : BlockType.getAssetMap().getAsset(blocks.get(at.x(), at.y(), at.z()));
        if (type == null) {
            return null;
        }
        boolean flooded = type.getId().equals(BlockType.EMPTY_KEY)
                && fluids != null
                && fluids.getFluidId(at.x(), at.y(), at.z()) != Fluid.EMPTY_ID;
        return new TreeScan.Block(
                flooded ? "Fluid" : type.getId(), physics != null && physics.isDeco(at.x(), at.y(), at.z()));
    }

    public static Optional<String> id(BlockSpot at) {
        return Optional.ofNullable(block(at)).map(TreeScan.Block::id);
    }
}
