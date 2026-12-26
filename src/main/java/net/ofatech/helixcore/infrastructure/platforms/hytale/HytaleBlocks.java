package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.blocktype.component.BlockPhysics;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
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
        if (section == null || !section.isValid()) {
            return null;
        }
        BlockSection blocks = chunks.getStore().getComponent(section, BlockSection.getComponentType());
        BlockType type = blocks == null ? null : BlockType.getAssetMap().getAsset(blocks.get(at.x(), at.y(), at.z()));
        if (type == null) {
            return null;
        }
        BlockPhysics physics = chunks.getStore().getComponent(section, BlockPhysics.getComponentType());
        return new TreeScan.Block(type.getId(), physics != null && physics.isDeco(at.x(), at.y(), at.z()));
    }

    public static Optional<String> id(BlockSpot at) {
        return Optional.ofNullable(block(at)).map(TreeScan.Block::id);
    }
}
