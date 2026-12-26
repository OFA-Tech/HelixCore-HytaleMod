package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.action.ConstructBlock;
import net.ofatech.helixcore.domain.ports.ConstructStore;
import org.junit.jupiter.api.Test;

/** Conjured blocks: only empty cells are filled, and none is left behind. */
class ConstructsTest {

    private static final Duration MINUTE = Duration.ofMinutes(1);

    private Instant now = Instant.parse("2026-12-25T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };

    // Blocks by x, in one world called "w".
    private final Map<Integer, String> blocks = new HashMap<>();
    private final Set<Integer> away = new HashSet<>();
    private boolean worldThere = true;
    private final Set<Integer> throwing = new HashSet<>();
    // While set, a world keeps the tasks it is given for the test to run.
    private List<Runnable> held;
    private List<ConstructBlock> file = List.of();
    private final List<String> errors = new ArrayList<>();

    private static final PlayerId ALICE = new PlayerId(java.util.UUID.randomUUID());
    // What the land answers for a cell; none lets the block go there.
    private final Map<Integer, String> land = new HashMap<>();
    private final List<Runnable> nextTick = new ArrayList<>();
    private final List<Text> told = new ArrayList<>();
    private int limit = 100;
    private int placedThisTick;

    private void place(Constructs<String> constructs, int... xs) {
        constructs.place("w", ALICE, cells(xs), "Ice", MINUTE, told::add);
    }

    private void tickOver() {
        placedThisTick = 0;
        List<Runnable> due = List.copyOf(nextTick);
        nextTick.clear();
        due.forEach(Runnable::run);
    }

    private static Result<Void> no(String code) {
        return Result.failure(Error.forbidden(code, Text.of(code)));
    }

    private Constructs<String> constructs() {
        return new Constructs<>(
                clock,
                (message, cause) -> errors.add(message),
                new ConstructStore() {
                    @Override
                    public List<ConstructBlock> load() {
                        return file;
                    }

                    @Override
                    public void save(List<ConstructBlock> left) {
                        file = List.copyOf(left);
                    }
                },
                new Constructs.Ground<String>() {
                    @Override
                    public String world(String name) {
                        return worldThere ? name : null;
                    }

                    @Override
                    public String name(String world) {
                        return world;
                    }

                    @Override
                    public boolean has(String blockId) {
                        return !blockId.equals("Nothing");
                    }

                    @Override
                    public boolean swap(String world, int x, int y, int z, String expected, String block) {
                        if (block == null && throwing.contains(x)) {
                            throw new IllegalStateException("broken chunk");
                        }
                        if (away.contains(x) || !java.util.Objects.equals(blocks.get(x), expected)) {
                            return false;
                        }
                        blocks.put(x, block);
                        return true;
                    }

                    @Override
                    public boolean loaded(String world, int x, int y, int z) {
                        return !away.contains(x);
                    }

                    @Override
                    public Result<Void> put(String world, PlayerId player, int x, int y, int z, String block) {
                        if (land.containsKey(x)) {
                            return no(land.get(x));
                        }
                        if (away.contains(x) || blocks.get(x) != null) {
                            return no("Blocks.NoRoom");
                        }
                        if (placedThisTick == limit) {
                            return no("Blocks.Busy");
                        }
                        placedThisTick++;
                        blocks.put(x, block);
                        return Result.success();
                    }

                    @Override
                    public void later(String world, Runnable task) {
                        nextTick.add(task);
                    }

                    @Override
                    public void run(String world, Runnable task) {
                        if (held == null) {
                            task.run();
                        } else {
                            held.add(task);
                        }
                    }
                });
    }

    private static List<int[]> cells(int... xs) {
        return java.util.Arrays.stream(xs).mapToObj(x -> new int[] {x, 0, 0}).toList();
    }

    @Test
    void onlyEmptyCellsAreFilledAndOnlyItsOwnBlocksGoWhenTheTimeEnds() {
        blocks.put(1, "Chest");
        Constructs<String> constructs = constructs();

        place(constructs, 1, 2, 3);
        assertThat(blocks).containsEntry(1, "Chest").containsEntry(2, "Ice").containsEntry(3, "Ice");
        blocks.put(3, "Door");
        now = now.plusSeconds(59);
        constructs.tick();
        assertThat(blocks).containsEntry(2, "Ice");
        now = now.plusSeconds(1);
        constructs.tick();

        assertThat(blocks).containsEntry(1, "Chest").containsEntry(2, null).containsEntry(3, "Door");
        assertThat(file).isEmpty();
    }

    @Test
    void aBlockTheGameDoesNotHaveBuildsNothing() {
        constructs().place("w", ALICE, cells(1), "Nothing", MINUTE, told::add);

        assertThat(blocks).isEmpty();
        assertThat(errors).containsExactly("The game has no block Nothing to build a construct of");
    }

    @Test
    void aBlockInAnUnloadedChunkStaysOnFileUntilTheChunkIsBack() {
        Constructs<String> constructs = constructs();
        place(constructs, 1, 2);
        away.add(2);
        now = now.plusSeconds(60);

        constructs.tick();
        assertThat(blocks).containsEntry(1, null).containsEntry(2, "Ice");
        assertThat(file).extracting(ConstructBlock::x).containsExactly(2);

        away.clear();
        constructs.tick();
        assertThat(blocks).containsEntry(2, null);
        assertThat(file).isEmpty();
    }

    @Test
    void afterARestartTheSavedBlocksAreTakenAwayOnceTheirWorldIsThere() {
        Constructs<String> before = constructs();
        place(before, 1);
        before.tick();
        assertThat(file)
                .containsExactly(
                        new ConstructBlock("w", 1, 0, 0, "Ice", now.plus(MINUTE).toEpochMilli()));

        worldThere = false;
        now = now.plusSeconds(60);
        Constructs<String> after = constructs();
        after.tick();
        assertThat(blocks).containsEntry(1, "Ice");
        assertThat(file).hasSize(1);
        // Something else built meanwhile writes the file again, with the block still waiting.
        place(after, 5);
        after.tick();
        assertThat(file).extracting(ConstructBlock::x).containsExactlyInAnyOrder(1, 5);

        worldThere = true;
        after.tick();
        assertThat(blocks).containsEntry(1, null);
        assertThat(file).extracting(ConstructBlock::x).containsExactly(5);
    }

    @Test
    void aBlockThatCannotBeTakenStaysOnFileAndTheOthersStillGo() {
        Constructs<String> constructs = constructs();
        place(constructs, 1, 2, 3);
        throwing.add(2);
        now = now.plusSeconds(60);

        constructs.tick();
        constructs.tick();

        assertThat(blocks).containsEntry(1, null).containsEntry(2, "Ice").containsEntry(3, null);
        assertThat(file).extracting(ConstructBlock::x).containsExactly(2);
        assertThat(errors).containsExactly("Could not take a construct away");

        throwing.clear();
        constructs.tick();
        assertThat(blocks).containsEntry(2, null);
        assertThat(file).isEmpty();
    }

    @Test
    void aBlockBeingTakenStaysOnFileUntilTheWorldHasTakenIt() {
        Constructs<String> constructs = constructs();
        place(constructs, 1);
        held = new ArrayList<>();
        now = now.plusSeconds(60);

        constructs.tick();
        constructs.tick();

        assertThat(file).extracting(ConstructBlock::x).containsExactly(1);
        assertThat(held).hasSize(1);
        held.remove(0).run();
        constructs.tick();
        assertThat(blocks).containsEntry(1, null);
        assertThat(file).isEmpty();
    }

    @Test
    void aCellTheLandRefusesStaysEmptyAndTheRestIsBuilt() {
        land.put(2, "Blocks.Claimed");

        place(constructs(), 1, 2, 3);

        assertThat(blocks).containsOnlyKeys(1, 3);
        assertThat(told).isEmpty();
    }

    @Test
    void thePlayerIsToldWhyOnceWhenNothingCouldBeBuilt() {
        land.put(1, "Blocks.Claimed");
        land.put(2, "Blocks.Claimed");

        place(constructs(), 1, 2);

        assertThat(told).containsExactly(Text.of("Blocks.Claimed"));
    }

    @Test
    void cellsThatAreTakenAreNoRefusal() {
        blocks.put(1, "Chest");

        place(constructs(), 1);

        assertThat(told).isEmpty();
    }

    @Test
    void whatTheTicksLimitLeftOutIsBuiltOnLaterTicksAndVanishesWithTheRest() {
        limit = 2;
        Constructs<String> constructs = constructs();

        place(constructs, 1, 2, 3, 4, 5);
        assertThat(blocks).containsOnlyKeys(1, 2);
        tickOver();
        tickOver();
        assertThat(blocks).containsOnlyKeys(1, 2, 3, 4, 5);
        assertThat(nextTick).isEmpty();

        now = now.plusSeconds(60);
        constructs.tick();
        assertThat(blocks.values()).containsOnlyNulls();
    }

    @Test
    void nothingMoreIsBuiltOnceTheServerStops() {
        limit = 1;
        Constructs<String> constructs = constructs();
        place(constructs, 1, 2);

        constructs.clear();
        tickOver();

        assertThat(blocks.get(2)).isNull();
    }
}
