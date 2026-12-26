package net.ofatech.helixcore.application.tribe;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.BlockBreak;
import net.ofatech.controlcore.api.BlockChangesApi;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.domain.model.block.BlockActor;
import net.ofatech.controlcore.domain.model.block.BlockDrop;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.ports.TribeGround;

/**
 * Camps change the land through ControlCore, as nature. Claims are also checked here: an admin may let nature into
 * claims, and a camp keeps its distance even then. Call it on the thread of the block's world.
 */
public final class Ground implements TribeGround {

    public static final int MARGIN = 32;
    private static final BlockActor CAMP = BlockActor.nature("helixcore");

    private final BlockChangesApi changes;
    private final ClaimsApi claims;
    private final Predicate<BlockSpot> nearHome;
    private final Function<BlockSpot, Optional<String>> world;

    /**
     * @param nearHome whether a home is within the margin of a spot
     * @param world the block id at a spot, {@code Empty} for air, nothing when the land is not loaded
     */
    public Ground(
            BlockChangesApi changes,
            ClaimsApi claims,
            Predicate<BlockSpot> nearHome,
            Function<BlockSpot, Optional<String>> world) {
        this.changes = changes;
        this.claims = claims;
        this.nearHome = nearHome;
        this.world = world;
    }

    @Override
    public boolean claimsUnreadable() {
        return claims.problem().isPresent();
    }

    @Override
    public Optional<String> block(BlockSpot at) {
        return world.apply(at);
    }

    @Override
    public Cut cut(BlockSpot at, String block) {
        Optional<String> seen = claimsUnreadable() ? Optional.empty() : block(at);
        if (seen.isEmpty()) {
            return new Cut.Wait();
        }
        if (!seen.get().equals(block)) {
            return new Cut.Gone();
        }
        if (offLimits(at)) {
            return new Cut.Forbidden();
        }
        Result<BlockBreak> prepared = changes.prepareBreak(CAMP, at);
        if (!prepared.isSuccess()) {
            return refused(prepared.error());
        }
        Result<java.util.List<BlockDrop>> drops = prepared.value().finish();
        if (!drops.isSuccess()) {
            return refused(drops.error());
        }
        Map<String, Integer> items =
                drops.value().stream().collect(Collectors.toMap(BlockDrop::itemId, BlockDrop::amount, Integer::sum));
        return new Cut.Taken(items);
    }

    @Override
    public Put put(BlockSpot at, String block, int rotation) {
        Optional<String> seen = claimsUnreadable() ? Optional.empty() : block(at);
        if (seen.isEmpty()) {
            return Put.WAIT;
        }
        if (seen.get().equals(block)) {
            return Put.DONE;
        }
        if (offLimits(at)) {
            return Put.FORBIDDEN;
        }
        Result<Void> placed = changes.place(CAMP, at, block, rotation);
        if (placed.isSuccess()) {
            return Put.DONE;
        }
        return switch (placed.error().code()) {
            case "Blocks.NoRoom" -> Put.OCCUPIED;
            case "Blocks.Claimed", "Blocks.Refused", "Blocks.HasContent" -> Put.FORBIDDEN;
            default -> Put.WAIT;
        };
    }

    // A camp gives a tree or a hut up on Forbidden, so anything that may pass is a Wait.
    private static Cut refused(Error error) {
        return switch (error.code()) {
            case "Blocks.Nothing" -> new Cut.Gone();
            case "Blocks.Claimed", "Blocks.Refused", "Blocks.HasContent" -> new Cut.Forbidden();
            default -> new Cut.Wait();
        };
    }

    /** Whether a claim or a home is within the margin. Ask only while claims are readable. */
    @Override
    public boolean offLimits(BlockSpot at) {
        for (int x = -MARGIN; x <= MARGIN; x += ChunkSpot.SIZE) {
            for (int z = -MARGIN; z <= MARGIN; z += ChunkSpot.SIZE) {
                if (claims.at(at.world(), at.x() + x, at.z() + z).isPresent()) {
                    return true;
                }
            }
        }
        return nearHome.test(at);
    }
}
