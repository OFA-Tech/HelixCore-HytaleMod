package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.ports.TribeLand;

/** Founding's view of new land: the surveyor's look, and the claims and homes around a spot. */
public final class SurveyedLand implements TribeLand {

    private final Surveyor surveyor;
    private final Ground ground;
    private final Function<String, List<BlockSpot>> spawns;

    public SurveyedLand(Surveyor surveyor, Ground ground, Function<String, List<BlockSpot>> spawns) {
        this.surveyor = surveyor;
        this.ground = ground;
        this.spawns = spawns;
    }

    @Override
    public Optional<List<Plant>> plants(String world, int x, int z) {
        return surveyor.plants(world, x, z);
    }

    @Override
    public Optional<Survey> survey(String world, int x, int z) {
        return surveyor.survey(world, x, z);
    }

    @Override
    public Optional<Survey> survey(String world, int x, int z, int reach) {
        return surveyor.survey(world, x, z, reach);
    }

    @Override
    public Optional<Survey> survey(String world, int x, int z, int reach, boolean rough) {
        return surveyor.survey(world, x, z, reach, rough);
    }

    @Override
    public boolean stuck(String world, int x, int z) {
        return surveyor.stuck(world, x, z);
    }

    @Override
    public void forget(String world, int x, int z) {
        surveyor.forget(world, x, z);
    }

    // The margin is the ground's own, the same one camps keep when they cut and build.
    @Override
    public Optional<Boolean> claimed(BlockSpot at, int margin) {
        return ground.claimsUnreadable() ? Optional.empty() : Optional.of(ground.offLimits(at));
    }

    @Override
    public List<BlockSpot> spawns(String world) {
        return spawns.apply(world);
    }
}
