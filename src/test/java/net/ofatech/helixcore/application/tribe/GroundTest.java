package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.BlockBreak;
import net.ofatech.controlcore.api.BlockChangesApi;
import net.ofatech.controlcore.api.BlockGuard;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.block.BlockActor;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockDrop;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.claim.ClaimInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.ports.TribeGround;
import org.junit.jupiter.api.Test;

class GroundTest {

    private static final String WOOD = "Wood_Oak_Trunk";
    private static final BlockSpot AT = new BlockSpot("default", 100, 50, 100);

    private final Map<BlockSpot, String> blocks = new HashMap<>(Map.of(AT, WOOD));
    private final List<BlockActor> actors = new ArrayList<>();
    private final List<int[]> claimed = new ArrayList<>();
    private Object claimsProblem;
    private BlockSpot home;
    private Error refusal;
    private Error lateRefusal;
    private boolean unloaded;

    private final Ground ground = new Ground(
            changes(),
            claims(),
            at -> at.equals(home),
            at -> unloaded ? Optional.empty() : Optional.of(blocks.getOrDefault(at, "Empty")));

    @Test
    void aCutBlockGivesItsItemsToTheCamp() {
        assertThat(ground.cut(AT, WOOD)).isEqualTo(new TribeGround.Cut.Taken(Map.of(WOOD, 3)));
        assertThat(blocks).doesNotContainKey(AT);
        assertThat(actors).containsOnly(BlockActor.nature("helixcore"));
    }

    @Test
    void aBlockIsPutForNatureAndCountsAsDoneOnceItIsThere() {
        BlockSpot free = new BlockSpot("default", 1, 2, 3);

        assertThat(ground.put(free, WOOD, 0)).isEqualTo(TribeGround.Put.DONE);
        assertThat(blocks).containsEntry(free, WOOD);
        claimed.add(new int[] {0, 0});
        assertThat(ground.put(free, WOOD, 0)).isEqualTo(TribeGround.Put.DONE);
        assertThat(actors).containsExactly(BlockActor.nature("helixcore"));
    }

    @Test
    void newLandCountsAsClaimedNearAClaimOrAHomeAndWaitsWhileClaimsCannotBeRead() {
        SurveyedLand land = new SurveyedLand(null, ground, world -> List.of());
        assertThat(land.claimed(AT, 32)).contains(false);

        home = AT;
        assertThat(land.claimed(AT, 32)).contains(true);

        home = null;
        claimed.add(new int[] {4, 3});
        assertThat(land.claimed(AT, 32)).contains(true);

        claimsProblem = "unreadable";
        assertThat(land.claimed(AT, 32)).isEmpty();
    }

    @Test
    void anotherBlockIsNotCut() {
        assertThat(ground.cut(AT, "Wood_Ash_Trunk")).isInstanceOf(TribeGround.Cut.Gone.class);
        assertThat(actors).isEmpty();
    }

    @Test
    void landThatCannotBeReadWaits() {
        unloaded = true;

        assertThat(ground.block(AT)).isEmpty();
        assertThat(ground.cut(AT, WOOD)).isInstanceOf(TribeGround.Cut.Wait.class);
        assertThat(ground.put(AT, WOOD, 0)).isEqualTo(TribeGround.Put.WAIT);
        assertThat(actors).isEmpty();
    }

    @Test
    void whileClaimsCannotBeReadEverythingWaits() {
        claimsProblem = new Object();

        assertThat(ground.claimsUnreadable()).isTrue();
        assertThat(ground.cut(AT, WOOD)).isInstanceOf(TribeGround.Cut.Wait.class);
        assertThat(ground.put(new BlockSpot("default", 1, 2, 3), WOOD, 0)).isEqualTo(TribeGround.Put.WAIT);
        assertThat(actors).isEmpty();
    }

    @Test
    void aClaimWithinThirtyTwoBlocksForbidsOnEverySide() {
        // Block 100 is in chunk 3; 68 and 132 are in chunks 2 and 4.
        for (int[] chunk : new int[][] {{3, 3}, {2, 3}, {4, 3}, {3, 2}, {3, 4}, {2, 2}, {4, 4}}) {
            claimed.clear();
            claimed.add(chunk);
            assertThat(ground.cut(AT, WOOD))
                    .as("%d %d", chunk[0], chunk[1])
                    .isInstanceOf(TribeGround.Cut.Forbidden.class);
        }
        assertThat(ground.put(new BlockSpot("default", 101, 50, 100), WOOD, 0)).isEqualTo(TribeGround.Put.FORBIDDEN);
        assertThat(actors).isEmpty();

        claimed.clear();
        claimed.add(new int[] {5, 3});
        assertThat(ground.cut(AT, WOOD)).isInstanceOf(TribeGround.Cut.Taken.class);
    }

    @Test
    void aHomeNearbyForbids() {
        home = AT;

        assertThat(ground.cut(AT, WOOD)).isInstanceOf(TribeGround.Cut.Forbidden.class);
        home = new BlockSpot("default", 1, 2, 3);
        assertThat(ground.put(home, WOOD, 0)).isEqualTo(TribeGround.Put.FORBIDDEN);
        assertThat(actors).isEmpty();
    }

    @Test
    void onlyARealNoIsForbidden() {
        BlockSpot free = new BlockSpot("default", 1, 2, 3);
        for (String code : List.of("Blocks.Claimed", "Blocks.Refused", "Blocks.HasContent")) {
            refusal = error(code);
            assertThat(ground.cut(AT, WOOD)).as(code).isInstanceOf(TribeGround.Cut.Forbidden.class);
            assertThat(ground.put(free, WOOD, 0)).as(code).isEqualTo(TribeGround.Put.FORBIDDEN);
        }
        // An admin who turns nature off pauses the camps; they give nothing up.
        for (String code : List.of(
                "Blocks.Busy",
                "Blocks.NotLoaded",
                "Blocks.TurnedOff",
                "Blocks.ClaimsUnreadable",
                "Blocks.Changed",
                "Blocks.Nested",
                "Blocks.WrongThread",
                "Blocks.SomethingNew")) {
            refusal = error(code);
            assertThat(ground.cut(AT, WOOD)).as(code).isInstanceOf(TribeGround.Cut.Wait.class);
            assertThat(ground.put(free, WOOD, 0)).as(code).isEqualTo(TribeGround.Put.WAIT);
        }
    }

    @Test
    void whatTheRefusalSaysAboutTheSpotIsKept() {
        refusal = error("Blocks.Nothing");
        assertThat(ground.cut(AT, WOOD)).isInstanceOf(TribeGround.Cut.Gone.class);
        refusal = error("Blocks.NoRoom");
        assertThat(ground.put(new BlockSpot("default", 1, 2, 3), WOOD, 0)).isEqualTo(TribeGround.Put.OCCUPIED);
    }

    @Test
    void aBreakThatFailsAtTheEndGivesNothing() {
        lateRefusal = error("Blocks.Changed");

        assertThat(ground.cut(AT, WOOD)).isInstanceOf(TribeGround.Cut.Wait.class);
    }

    private static Error error(String code) {
        return Error.conflict(code, Text.key("test.refused", "No."));
    }

    private BlockChangesApi changes() {
        return new BlockChangesApi() {
            @Override
            public Result<BlockBreak> prepareBreak(BlockActor actor, BlockSpot at) {
                actors.add(actor);
                return answer(() -> new BlockBreak() {
                    @Override
                    public List<BlockDrop> preview() {
                        return List.of();
                    }

                    @Override
                    public Result<List<BlockDrop>> finish() {
                        if (lateRefusal != null) {
                            return Result.failure(lateRefusal);
                        }
                        String broken = blocks.remove(at);
                        return Result.success(List.of(new BlockDrop(broken, 1), new BlockDrop(broken, 2)));
                    }
                });
            }

            @Override
            public Result<Void> place(BlockActor actor, BlockSpot at, String blockId, int rotation) {
                actors.add(actor);
                if (refusal != null) {
                    return Result.failure(refusal);
                }
                blocks.put(at, blockId);
                return Result.success();
            }

            @Override
            public Result<Void> ask(BlockActor actor, BlockSpot at, BlockChange.Kind kind) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Subscription guard(String modId, BlockGuard guard) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<BlockChange> current() {
                return Optional.empty();
            }
        };
    }

    private <T> Result<T> answer(Supplier<T> value) {
        return refusal != null ? Result.failure(refusal) : Result.success(value.get());
    }

    private ClaimsApi claims() {
        return (ClaimsApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ClaimsApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("problem")) {
                        return Optional.ofNullable(claimsProblem);
                    }
                    int x = Math.floorDiv((int) args[1], 32);
                    int z = Math.floorDiv((int) args[2], 32);
                    boolean is = claimed.stream().anyMatch(chunk -> chunk[0] == x && chunk[1] == z);
                    // Only that there is a claim matters, not what it says.
                    return is
                            ? Optional.of(new ClaimInfo("Land", Optional.empty(), false, Optional.empty()))
                            : Optional.empty();
                });
    }
}
