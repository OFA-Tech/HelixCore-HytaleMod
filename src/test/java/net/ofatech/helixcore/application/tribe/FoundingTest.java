package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.Cells;
import net.ofatech.helixcore.domain.model.tribe.FoundingAnswer;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TribeRank;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.CellStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeLand;
import org.junit.jupiter.api.Test;

class FoundingTest {

    private static final long SEED = 42;
    private static final String WORLD = "default";

    private TribeRules rules = TribeRules.standard();

    private Cells file = Cells.NONE;
    private boolean cellsFull;
    private boolean campsFull;
    private boolean campsUnlisted;
    private int cellSaves;
    private int campSaves;
    private Instant now = Instant.parse("2026-12-26T00:00:00Z");
    private boolean cellsBroken;
    private final List<Camp> camps = new java.util.concurrent.CopyOnWriteArrayList<>();

    private boolean loaded = true;
    private Boolean claimed = false;
    private int spawnX = 100_000;
    private TribeLand.Survey survey = new TribeLand.Survey(70, true, true, false, 5);
    private final List<Plant> wild = new ArrayList<>();
    private int room = 100;
    private final List<UUID> reserved = new ArrayList<>();
    private final List<String> order = new ArrayList<>();

    private boolean crashSaving;
    private Boolean settles = true;
    private int slow;
    private final List<Integer> surveyed = new ArrayList<>();
    private final List<Integer> forgotten = new ArrayList<>();
    private final Set<Integer> unreadable = new java.util.HashSet<>();
    private final Set<Integer> looking = new java.util.HashSet<>();
    private int loads;
    private final List<String> logged = new ArrayList<>();
    private Integer surveyBreaks;
    private boolean forbidden;
    private final CampKinds kinds = new CampKinds();
    private Predicate<BlockSpot> broken = at -> false;
    private int ruleAsked;

    private CampRules modRules() {
        CampRules mods = new CampRules((what, error) -> logged.add(what));
        mods.add(new CampRule() {
            @Override
            public boolean mayFound(String kind, BlockSpot centre) {
                ruleAsked++;
                if (broken.test(centre)) {
                    throw new IllegalStateException("mod");
                }
                return !forbidden;
            }
        });
        return mods;
    }

    private int spawnReads;

    private final CellStore cellStore = new CellStore() {
        @Override
        public Optional<Cells> load() {
            return cellsBroken ? Optional.empty() : Optional.of(file);
        }

        @Override
        public boolean save(Cells cells) {
            cellSaves++;
            if (!cellsFull) {
                file = cells;
                order.add("cells " + cells.decided().size());
            }
            return !cellsFull;
        }
    };

    private final CampStore campStore = new CampStore() {
        @Override
        public List<Camp> load() {
            loads++;
            return campsUnlisted ? List.of() : List.copyOf(camps);
        }

        @Override
        public boolean readable() {
            return !campsUnlisted;
        }

        @Override
        public boolean save(Camp camp) {
            if (crashSaving) {
                throw new IllegalStateException("crash");
            }
            campSaves++;
            if (campsFull || campsUnlisted) {
                return false;
            }
            order.add("camp");
            camps.removeIf(c -> c.id().equals(camp.id()));
            camps.add(camp);
            return true;
        }

        @Override
        public boolean delete(UUID id) {
            return camps.removeIf(c -> c.id().equals(id));
        }
    };

    private final TribeLand land = new TribeLand() {
        @Override
        public Optional<List<Plant>> plants(String world, int x, int z) {
            return loaded ? Optional.of(List.copyOf(wild)) : Optional.empty();
        }

        @Override
        public Optional<Survey> survey(String world, int x, int z) {
            try {
                Thread.sleep(slow);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            surveyed.add(x);
            if (Integer.valueOf(x).equals(surveyBreaks)) {
                throw new IllegalStateException("guard");
            }
            return loaded && !unreadable.contains(x) && !looking.contains(x) ? Optional.of(survey) : Optional.empty();
        }

        @Override
        public boolean stuck(String world, int x, int z) {
            return unreadable.contains(x);
        }

        @Override
        public void forget(String world, int x, int z) {
            forgotten.add(x);
        }

        @Override
        public Optional<Boolean> claimed(BlockSpot at, int margin) {
            return Optional.ofNullable(claimed);
        }

        @Override
        public List<BlockSpot> spawns(String world) {
            spawnReads++;
            return List.of(new BlockSpot(world, 100_000, 64, 100_000), new BlockSpot(world, spawnX, 64, 0));
        }
    };

    private final Settlers settlers = new Settlers() {
        @Override
        public Optional<Of> member(UUID body) {
            return Optional.empty();
        }

        @Override
        public boolean answeredFor(UUID body) {
            return false;
        }

        @Override
        public void aim(UUID member, UUID target) {}

        @Override
        public List<UUID> dead(UUID camp) {
            return List.of();
        }

        @Override
        public boolean embody(UUID id, BlockSpot home) {
            return false;
        }

        @Override
        public Optional<List<UUID>> reserve(int count) {
            if (count > room) {
                return Optional.empty();
            }
            List<UUID> ids = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ids.add(new UUID(1, reserved.size() + i));
            }
            reserved.addAll(ids);
            room -= count;
            return Optional.of(ids);
        }

        @Override
        public boolean settle(List<UUID> ids, Camp camp) {
            if (settles == null) {
                throw new IllegalStateException("crash");
            }
            order.add("members");
            return settles;
        }

        @Override
        public void release(List<UUID> ids) {
            reserved.removeAll(ids);
            room += ids.size();
        }

        @Override
        public boolean delete(List<UUID> ids) {
            order.add("deleted");
            return true;
        }
    };

    private Founding founding() {
        return new Founding(
                cellStore,
                campStore,
                land,
                settlers,
                () -> rules,
                () -> now,
                (what, error) -> logged.add(what),
                modRules(),
                kinds);
    }

    // The column of the spot the seed picks for a cell.
    private static int[] column(int cellX) {
        int[] spot = Founding.spot(SEED, WORLD, cellX, 0, TribeRules.standard().apart());
        return new int[] {Math.floorDiv(spot[0], 32), Math.floorDiv(spot[1], 32)};
    }

    private void generate(Founding founding, int cellX) {
        founding.generated(WORLD, SEED, column(cellX)[0], column(cellX)[1]);
    }

    private static void generateIn(Founding founding, String world) {
        int[] spot = Founding.spot(SEED, world, 0, 0, 200);
        founding.generated(world, SEED, Math.floorDiv(spot[0], 32), Math.floorDiv(spot[1], 32));
    }

    private Founding generated() {
        Founding founding = founding();
        generate(founding, 0);
        return founding;
    }

    @Test
    void aSeedPicksOneSpotPerCellTheSameEveryTime() {
        int[] spot = Founding.spot(SEED, WORLD, 2, -3, 200);

        assertThat(Founding.spot(SEED, WORLD, 2, -3, 200)).isEqualTo(spot);
        assertThat(spot[0]).isBetween(400, 599);
        assertThat(spot[1]).isBetween(-600, -401);
        assertThat(Founding.spot(SEED + 1, WORLD, 2, -3, 200)).isNotEqualTo(spot);
    }

    @Test
    void newLandFoundsOneCampWithItsChiefAndSavesTheCellFirst() {
        generated().attempt(WORLD);

        assertThat(camps).singleElement().satisfies(camp -> {
            assertThat(camp.members()).extracting(m -> m.rank()).containsExactly("chief", "worker", "worker", "worker");
            assertThat(camp.centre().y()).isEqualTo(70);
        });
        assertThat(order).containsSubsequence("cells 1", "camp", "members", "camp");
        assertThat(file.waiting()).isEmpty();
    }

    @Test
    void anAdminFoundsTheCampOfARacesPeople() {
        var kobold = new net.ofatech.helixcore.domain.model.genetics.Race("mymod:kobold", "Kobold", java.util.Map.of());
        kinds.peoples(id -> java.util.Optional.of(kobold), () -> List.of(kobold), () -> true);
        Founding founding = founding();

        founding.foundHere("people:mymod:kobold", WORLD, 0, 0, answer -> {});
        founding.attempt(WORLD);

        assertThat(camps).singleElement().satisfies(camp -> {
            assertThat(camp.kind()).isEqualTo("people:mymod:kobold");
            assertThat(camp.race()).isEqualTo("mymod:kobold");
        });
    }

    @Test
    void newLandAlsoRaisesTheNativePeoples() {
        kinds.peoples(id -> java.util.Optional.of(Race.HUMAN), () -> List.of(Race.HUMAN), () -> true);
        Founding founding = founding();
        founding.peoples((tribe, world) -> true, () -> 0, world -> 3L);

        for (int cell = 0; cell < 8; cell++) {
            generate(founding, cell);
            founding.attempt(WORLD);
        }

        assertThat(camps).extracting(Camp::kind).contains("people:helixcore:human", CampKinds.TRORK);
    }

    @Test
    void theSameLandNeverFoundsTwice() {
        Founding founding = generated();
        founding.attempt(WORLD);
        camps.clear();

        generate(founding, 0);
        founding.attempt(WORLD);
        Founding after = founding();
        generate(after, 0);
        after.attempt(WORLD);

        assertThat(camps).isEmpty();
    }

    @Test
    void landThatWasNotGeneratedGetsNothing() {
        founding().attempt(WORLD);

        assertThat(camps).isEmpty();
    }

    @Test
    void aCellWhoseSurroundingsCannotBeReadWaitsAcrossARestartAndFoundsOnce() {
        wild.add(new Plant(new BlockSpot(WORLD, 1, 70, 1), "Plant_Grass_Lush"));
        loaded = true;
        claimed = null;
        generated().attempt(WORLD);
        assertThat(camps).isEmpty();
        assertThat(file.decided()).isEmpty();
        assertThat(file.waiting()).hasSize(1);

        claimed = false;
        wild.clear();
        Founding after = founding();
        after.attempt(WORLD);
        after.attempt(WORLD);

        // The plants are the ones written down when the land was new.
        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.plants()).hasSize(1));
    }

    @Test
    void plantsNotWrittenDownBeforeARestartAreNeverRead() {
        loaded = false;
        generated().attempt(WORLD);

        loaded = true;
        wild.add(new Plant(new BlockSpot(WORLD, 1, 70, 1), "Plant_Flower_Common_Red"));
        founding().attempt(WORLD);

        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.plants()).isEmpty());
    }

    // A spot on a hut plot of the cell at 0, 0.
    private static BlockSpot onPlot(int column) {
        int[] centre = Founding.spot(SEED, WORLD, 0, 0, TribeRules.standard().apart());
        int[] at = Surveyor.plots().get(column);
        return new BlockSpot(WORLD, centre[0] + at[0], 70, centre[1] + at[1]);
    }

    @Test
    void aPlantAPlayerPutsDownBeforeTheListIsWrittenIsNotWild() {
        Plant theirs = new Plant(onPlot(0), "Plant_Flower_Common_Red");
        Plant grown = new Plant(onPlot(1), "Plant_Grass_Lush");
        wild.add(theirs);
        wild.add(grown);
        loaded = true;
        Founding founding = generated();
        founding.placed(theirs.at());
        founding.attempt(WORLD);

        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.plants()).containsExactly(grown));
    }

    @Test
    void aPlantAPlayerPutsDownWhileTheCellWaitsIsNotWild() {
        Plant theirs = new Plant(onPlot(0), "Plant_Flower_Common_Red");
        Plant grown = new Plant(onPlot(1), "Plant_Grass_Lush");
        wild.add(theirs);
        wild.add(grown);
        loaded = true;
        claimed = null;
        Founding founding = generated();
        founding.attempt(WORLD);

        founding.placed(theirs.at());
        founding.attempt(WORLD);
        claimed = false;
        Founding after = founding();
        after.attempt(WORLD);
        after.attempt(WORLD);

        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.plants()).containsExactly(grown));
    }

    // The handler runs on the game's chunk threads: it may look a number up, and nothing else.
    @Test
    void theNewLandHandlerCallsNothingButTheSettings() {
        List<String> calls = new ArrayList<>();
        Founding founding = new Founding(
                counting(CellStore.class, calls),
                counting(CampStore.class, calls),
                counting(TribeLand.class, calls),
                counting(Settlers.class, calls),
                () -> {
                    calls.add("rules");
                    return rules;
                },
                counting(InstantSource.class, calls),
                (what, error) -> calls.add(what),
                modRules(),
                kinds);
        calls.clear();

        for (int cell = 0; cell < 100; cell++) {
            generate(founding, cell);
        }

        assertThat(calls).hasSize(100).containsOnly("rules");
    }

    private static <T> T counting(Class<T> port, List<String> calls) {
        return port.cast(java.lang.reflect.Proxy.newProxyInstance(
                port.getClassLoader(), new Class<?>[] {port}, (proxy, method, args) -> {
                    calls.add(port.getSimpleName() + "." + method.getName());
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return method.getReturnType() == java.util.Optional.class ? java.util.Optional.empty() : null;
                }));
    }

    @Test
    void newLandOnlyTakesANoteUntilTheWorldThreadLooks() {
        generated();

        assertThat(order).isEmpty();
        assertThat(file).isEqualTo(Cells.NONE);
    }

    @Test
    void aFoundingCutShortAfterItsCampIsSavedIsFinishedAtTheNextStart() {
        settles = null;
        assertThatThrownBy(() -> generated().attempt(WORLD)).hasMessage("crash");
        assertThat(camps).extracting(Camp::state).containsExactly(Camp.State.FOUNDING);

        settles = true;
        Founding after = founding();
        generate(after, 0);
        after.attempt(WORLD);
        after.attempt(WORLD);

        assertThat(camps).extracting(Camp::state).containsExactly(Camp.State.RUNNING);
        assertThat(order.stream().filter("members"::equals)).hasSize(1);
    }

    @Test
    void aCrashBeforeTheCampIsSavedLeavesNothingAndNeverASecondTry() {
        crashSaving = true;
        assertThatThrownBy(() -> generated().attempt(WORLD)).hasMessage("crash");

        crashSaving = false;
        Founding after = founding();
        generate(after, 0);
        after.attempt(WORLD);

        assertThat(camps).isEmpty();
        assertThat(order).doesNotContain("members");
        assertThat(file.decided()).hasSize(1);
    }

    @Test
    void membersThatCannotBeSavedLeaveNoHalfCamp() {
        settles = false;
        generated().attempt(WORLD);

        assertThat(camps).isEmpty();
        assertThat(reserved).isEmpty();
        assertThat(order).contains("deleted");
    }

    private void atOnce(Founding founding, String... worlds) {
        slow = 100;
        List<Thread> threads = new ArrayList<>();
        for (String world : worlds) {
            threads.add(new Thread(() -> founding.attempt(world)));
        }
        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @Test
    void theCampLimitHoldsWhenTwoWorldsFoundAtOnce() {
        rules = rules.withWorlds(Set.of(WORLD, "other")).withCampLimit(1);
        // The first is the Trork's own tribe and takes no place in the limit.
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, -9000, 70, 0)));
        Founding founding = generated();
        generateIn(founding, "other");

        atOnce(founding, WORLD, "other");

        assertThat(camps).hasSize(2);
        assertThat(file.decided()).hasSize(2);
    }

    private void decidedWithoutACamp(String why) {
        order.clear();
        file = Cells.NONE;
        camps.removeIf(c -> c.centre().x() != -9);
        generated().attempt(WORLD);

        assertThat(camps).as(why).isEmpty();
        assertThat(file.decided()).as(why).hasSize(1);
        assertThat(reserved).as(why).isEmpty();
    }

    @Test
    void eachRealRefusalDecidesTheCell() {
        TribeLand.Survey good = survey;
        survey = new TribeLand.Survey(70, false, true, false, 5);
        decidedWithoutACamp("no soil");
        survey = new TribeLand.Survey(70, true, false, false, 5);
        decidedWithoutACamp("not flat");
        survey = new TribeLand.Survey(70, true, true, true, 5);
        decidedWithoutACamp("water");
        survey = new TribeLand.Survey(70, true, true, false, 2);
        decidedWithoutACamp("too few trees");
        survey = good;
        claimed = true;
        decidedWithoutACamp("claim or home");
        claimed = false;
        room = 3;
        decidedWithoutACamp("no room for all of them");
        room = 100;
        int[] spot = Founding.spot(SEED, WORLD, 0, 0, 200);
        spawnX = spot[0];
        assertThat(spot[1]).isLessThan(200);
        rules = rules.withSpawnGap(200);
        decidedWithoutACamp("by the spawn point");
    }

    @Test
    void aCampTooNearAnotherOrOverTheLimitIsRefused() {
        int[] spot = Founding.spot(SEED, WORLD, 0, 0, 200);
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, spot[0] + 199, 70, spot[1])));
        generated().attempt(WORLD);
        assertThat(camps).hasSize(1);

        camps.clear();
        file = Cells.NONE;
        rules = rules.withCampLimit(1);
        // The first is the Trork's own tribe and takes no place in the limit.
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, -9000, 70, 0)));
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, -12000, 70, 0)));
        generated().attempt(WORLD);
        assertThat(camps).hasSize(2);
        assertThat(file.decided()).hasSize(1);
    }

    @Test
    void otherWorldsInstancesAndNewCampsOffNoteNothing() {
        Founding founding = founding();
        generateIn(founding, "nether");
        rules = rules.withWorlds(Set.of(WORLD, "instance-dungeon"));
        generateIn(founding, "instance-dungeon");
        rules = rules.withNewCamps(false);
        generate(founding, 0);

        assertThat(file).isEqualTo(Cells.NONE);
    }

    @Test
    void whileProgressIsStoppedNoCampIsFoundedAndTheLandStillWaits() {
        rules = rules.withProgress(false);
        Founding founding = generated();
        founding.attempt(WORLD);

        assertThat(camps).isEmpty();
        assertThat(file.waiting()).hasSize(1);
        assertThat(file.decided()).isEmpty();

        rules = rules.withProgress(true);
        founding.attempt(WORLD);
        assertThat(camps).hasSize(1);
    }

    private static int spotX(int cellX) {
        return Founding.spot(SEED, WORLD, cellX, 0, TribeRules.standard().apart())[0];
    }

    @Test
    void aCellStillBeingLookedAtKeepsItsTurnUntilItIsDoneOrStuck() {
        rules = rules.withCampLimit(10);
        Founding founding = founding();
        generate(founding, 0);
        generate(founding, 5);
        looking.add(spotX(0));
        looking.add(spotX(5));
        for (int i = 0; i < 4; i++) {
            founding.attempt(WORLD);
        }
        assertThat(surveyed).hasSize(4).containsOnly(surveyed.getFirst());

        int head = surveyed.getFirst();
        int other = head == spotX(0) ? spotX(5) : spotX(0);
        looking.clear();
        unreadable.add(head);
        founding.attempt(WORLD);

        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.centre().x()).isEqualTo(other));
        assertThat(forgotten).containsExactly(other);
    }

    @Test
    void oneCallLooksAtFewCellsAndReadsCampsAndSpawnsOnce() {
        Founding founding = founding();
        for (int cell = 0; cell < 20; cell++) {
            generate(founding, cell * 3);
            unreadable.add(spotX(cell * 3));
        }
        // The first calls also write down the plants, a few cells at a time.
        for (int call = 0; call < 3; call++) {
            founding.attempt(WORLD);
        }
        assertThat(file.waiting().values()).allMatch(waiting -> waiting.plants() != null);
        surveyed.clear();
        spawnReads = 0;
        loads = 0;

        founding.attempt(WORLD);
        assertThat(surveyed).hasSize(Founding.PER_CALL);
        assertThat(spawnReads).isOne();
        assertThat(loads).isOne();

        founding.attempt(WORLD);
        founding.attempt(WORLD);

        assertThat(new java.util.HashSet<>(surveyed)).hasSize(20);
        assertThat(loads).isEqualTo(3);
    }

    @Test
    void oneCallSavesTheCellsOnceForAllItsPlantsAndOnceForAllItsRefusals() {
        rules = rules.withCampLimit(1);
        // The first is the Trork's own tribe and takes no place in the limit.
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, -9000, 70, 0)));
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, -12000, 70, 0)));
        Founding founding = founding();
        for (int cell = 0; cell < Founding.PER_CALL; cell++) {
            generate(founding, cell * 3);
        }
        founding.attempt(WORLD);

        // The new notes with their plants, then their refusals.
        assertThat(order).containsExactly("cells 0", "cells " + Founding.PER_CALL);
    }

    @Test
    void nothingIsFoundedWhenTheCellsCannotBeSavedOrRead() {
        Founding founding = generated();
        cellsFull = true;
        founding.attempt(WORLD);
        assertThat(camps).isEmpty();
        assertThat(reserved).isEmpty();

        cellsFull = false;
        minutesPass(founding);
        assertThat(camps).hasSize(1);

        camps.clear();
        cellsBroken = true;
        Founding broken = founding();
        generate(broken, 1);
        broken.attempt(WORLD);
        assertThat(camps).isEmpty();
    }

    private void minutesPass(Founding founding) {
        now = now.plus(Duration.ofMinutes(1));
        founding.attempt(WORLD);
    }

    private void ticks(Founding founding, int count) {
        for (int i = 0; i < count; i++) {
            founding.attempt(WORLD);
        }
    }

    @Test
    void whileTheCampsCannotBeListedNothingIsDecidedOrFinished() {
        int[] spot = Founding.spot(SEED, WORLD, 0, 0, 200);
        Camp half = Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, -9000, 70, 0))
                .in(Camp.State.FOUNDING);
        camps.add(half);
        campsUnlisted = true;
        Founding founding = generated();
        ticks(founding, 3);

        assertThat(file.decided()).isEmpty();
        assertThat(file.waiting()).hasSize(1);
        assertThat(order).doesNotContain("members");

        campsUnlisted = false;
        founding.attempt(WORLD);
        assertThat(camps).hasSize(2).allSatisfy(c -> assertThat(c.state()).isEqualTo(Camp.State.RUNNING));
        assertThat(camps).anySatisfy(c -> assertThat(c.centre().x()).isEqualTo(spot[0]));
    }

    @Test
    void aCellSaveThatKeepsFailingIsTriedOnceAMinute() {
        claimed = true;
        cellsFull = true;
        Founding founding = generated();
        ticks(founding, 100);
        assertThat(cellSaves).isEqualTo(1);

        minutesPass(founding);
        ticks(founding, 100);
        assertThat(cellSaves).isEqualTo(2);
    }

    @Test
    void newLandThatCouldNotBeSavedIsSavedLater() {
        loaded = false;
        cellsFull = true;
        Founding founding = generated();
        founding.attempt(WORLD);

        cellsFull = false;
        minutesPass(founding);
        assertThat(file.waiting()).hasSize(1);
    }

    @Test
    void aHalfFoundedCampThatCannotBeSavedIsTriedOnceAMinute() {
        camps.add(Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot(WORLD, -9000, 70, 0))
                .in(Camp.State.FOUNDING));
        campsFull = true;
        Founding founding = founding();
        ticks(founding, 100);
        assertThat(campSaves).isEqualTo(1);

        campsFull = false;
        minutesPass(founding);
        assertThat(camps).singleElement().satisfies(c -> assertThat(c.state()).isEqualTo(Camp.State.RUNNING));
    }

    @Test
    void landWhoseCampCouldNotBeSavedWaitsAgain() {
        campsFull = true;
        Founding founding = generated();
        ticks(founding, 100);
        assertThat(camps).isEmpty();
        assertThat(campSaves).isEqualTo(1);
        assertThat(reserved).isEmpty();

        campsFull = false;
        minutesPass(founding);
        assertThat(camps).hasSize(1);
        assertThat(file.decided()).hasSize(1);
    }

    @Test
    void afterAFailedSaveTheSameCallTouchesNoMoreLand() {
        campsFull = true;
        Founding founding = generated();
        generate(founding, 5);
        founding.attempt(WORLD);

        assertThat(campSaves).isEqualTo(1);
    }

    private Set<String> raised() {
        Founding founding = founding();
        for (int cell = 0; cell < 6; cell++) {
            generate(founding, cell);
        }
        for (int i = 0; i < 6; i++) {
            founding.attempt(WORLD);
        }
        assertThat(camps).hasSizeGreaterThan(3);
        return camps.stream().map(Camp::kind).collect(java.util.stream.Collectors.toSet());
    }

    @Test
    void newLandRaisesOnlyTrorkWhenNoKindAsks() {
        kinds.register("mymod:kobold", Ranks.standard(), TreeKind.standard());

        assertThat(raised()).containsExactly(CampKinds.TRORK);
    }

    @Test
    void newLandAlsoRaisesAKindThatAsks() {
        kinds.register("mymod:kobold", Ranks.standard(), TreeKind.standard());
        assertThat(kinds.newLand("mymod:kobold", true)).isTrue();

        assertThat(raised()).containsExactlyInAnyOrder(CampKinds.TRORK, "mymod:kobold");
    }

    private final List<FoundingAnswer> answers = new ArrayList<>();

    private FoundingAnswer asked(int x) {
        Founding founding = founding();
        founding.foundHere(WORLD, x, 10, answers::add);
        founding.attempt(WORLD);
        return answers.getLast();
    }

    @Test
    void aRacesOwnTribeIgnoresTheCampLimitAndTakesNoPlaceInIt() {
        rules = rules.withCampLimit(0);
        Founding founding = founding();

        assertThat(founding.owe(CampKinds.TRORK, WORLD, 10, 10, answers::add)).isTrue();
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.FOUNDED);
        rules = rules.withCampLimit(1);
        assertThat(asked(5000)).isEqualTo(FoundingAnswer.FOUNDED);
        assertThat(asked(9000)).isEqualTo(FoundingAnswer.LIMIT);
    }

    @Test
    void withAVillageEveryCampRaisedForItsRaceCounts() {
        camps.add(Camp.founded(UUID.randomUUID(), Camp.VILLAGE, CampKinds.TRORK, new BlockSpot(WORLD, 5000, 70, 0)));
        camps.add(Camp.founded(UUID.randomUUID(), CampKinds.TRORK, CampKinds.TRORK, new BlockSpot(WORLD, 9000, 70, 0)));
        rules = rules.withCampLimit(1);

        assertThat(asked(10)).isEqualTo(FoundingAnswer.LIMIT);
    }

    @Test
    void aRaceThatGotACampMeanwhileIsOwedNoSecondOne() {
        camps.add(Camp.founded(UUID.randomUUID(), CampKinds.TRORK, CampKinds.TRORK, new BlockSpot(WORLD, 9000, 70, 0)));
        Founding founding = founding();

        founding.owe(CampKinds.TRORK, WORLD, 10, 10, answers::add);
        founding.attempt(WORLD);

        assertThat(camps).hasSize(1);
    }

    @Test
    void oneTribeOfAKindIsLookedForAtATimeAndAStillWorldDoesNotBlockTheRest() {
        Founding founding = founding();

        assertThat(founding.owe(CampKinds.TRORK, "still", 0, 0, answers::add)).isTrue();
        assertThat(founding.owe(CampKinds.TRORK, WORLD, 0, 0, answers::add)).isFalse();

        now = now.plus(Duration.ofMinutes(5));
        assertThat(founding.owe(CampKinds.TRORK, WORLD, 0, 0, answers::add)).isTrue();
    }

    @Test
    void theGamesVillagesDoNotCountTowardTheCampLimit() {
        camps.add(Camp.founded(UUID.randomUUID(), Camp.VILLAGE, "trork", new BlockSpot(WORLD, 5000, 70, 5000)));
        rules = rules.withCampLimit(1);

        assertThat(asked(10)).isNotEqualTo(FoundingAnswer.LIMIT);
    }

    @Test
    void anAdminFoundsOnOldLandWithAirOnlyEvenWithNewCampsOff() {
        rules = rules.withNewCamps(false);
        wild.add(new Plant(new BlockSpot(WORLD, 1, 70, 1), "Plant_Grass"));

        assertThat(asked(10)).isEqualTo(FoundingAnswer.FOUNDED);

        assertThat(camps).singleElement().satisfies(camp -> {
            assertThat(camp.plants()).isEmpty();
            assertThat(camp.members()).hasSize(4);
            assertThat(camp.state()).isEqualTo(Camp.State.RUNNING);
            assertThat(camp.centre()).isEqualTo(new BlockSpot(WORLD, 10, 70, 10));
        });
    }

    @Test
    void anAdminIsToldWhyNoCampWasFounded() {
        rules = rules.withProgress(false);
        assertThat(asked(10)).isEqualTo(FoundingAnswer.PROGRESS_STOPPED);
        rules = TribeRules.standard().withWorlds(Set.of("other"));
        assertThat(asked(10)).isEqualTo(FoundingAnswer.WORLD);
        rules = TribeRules.standard();
        rules = rules.withCampLimit(0);
        assertThat(asked(10)).isEqualTo(FoundingAnswer.LIMIT);
        rules = TribeRules.standard();
        survey = new TribeLand.Survey(70, true, true, true, 5);
        assertThat(asked(10)).isEqualTo(FoundingAnswer.WATER);
        survey = new TribeLand.Survey(70, false, true, false, 5);
        assertThat(asked(10)).isEqualTo(FoundingAnswer.SOIL);
        survey = new TribeLand.Survey(70, true, false, false, 5);
        assertThat(asked(10)).isEqualTo(FoundingAnswer.FLAT);
        survey = new TribeLand.Survey(70, true, true, false, 1);
        assertThat(asked(10)).isEqualTo(FoundingAnswer.TREES);
        survey = new TribeLand.Survey(70, true, true, false, 5);
        claimed = true;
        assertThat(asked(10)).isEqualTo(FoundingAnswer.CLAIM);
        claimed = false;
        room = 0;
        assertThat(asked(10)).isEqualTo(FoundingAnswer.CREATURES);
        room = 100;
        campsFull = true;
        assertThat(asked(10)).isEqualTo(FoundingAnswer.NOT_SAVED);
        assertThat(camps).isEmpty();
        assertThat(reserved).isEmpty();
    }

    @Test
    void aSpotThatWillNotDoIsLeftForANearbyOneAndTheAdminIsToldWhere() {
        spawnX = 10;
        List<BlockSpot> settled = new ArrayList<>();
        Founding founding = founding();

        founding.foundNear(CampKinds.TRORK, WORLD, 10, 10, (result, at) -> settled.add(at));
        founding.attempt(WORLD);
        assertThat(settled).hasSize(1).doesNotContainNull();

        long away = settled.getFirst().x() - 10L;
        long aside = settled.getFirst().z();
        assertThat(away * away + aside * aside).isGreaterThanOrEqualTo((long) rules.spawnGap() * rules.spawnGap());
        assertThat(Math.hypot(settled.getFirst().x() - 10, settled.getFirst().z() - 10))
                .isLessThanOrEqualTo(Founding.NEARBY);
        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.centre()).isEqualTo(settled.getFirst()));
    }

    @Test
    void aRacesTribeNeedsNoTreesButAWildCampDoes() {
        survey = new TribeLand.Survey(70, true, true, false, 0);
        Founding founding = founding();

        assertThat(asked(10)).isEqualTo(FoundingAnswer.TREES);
        founding.owe(CampKinds.TRORK, WORLD, 10, 10, answers::add);
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.TREES, FoundingAnswer.FOUNDED);
    }

    @Test
    void twoQuickPressesAskOnceAndNeverMakeASecondCamp() {
        Founding founding = founding();
        List<FoundingAnswer> second = new ArrayList<>();

        assertThat(founding.foundHere(WORLD, 10, 10, answers::add)).isTrue();
        assertThat(founding.foundHere(WORLD, 11, 10, second::add)).isFalse();
        founding.attempt(WORLD);
        assertThat(second).isEmpty();
        founding.attempt(WORLD);
        assertThat(founding.foundHere(WORLD, 11, 10, answers::add)).isTrue();
        founding.attempt(WORLD);

        assertThat(camps).hasSize(1);
        assertThat(answers).containsExactly(FoundingAnswer.FOUNDED, FoundingAnswer.NEAR_CAMP);
    }

    @Test
    void anAdminCampSettlesTheWaitingLandAroundIt() {
        loaded = false;
        Founding founding = generated();
        founding.attempt(WORLD);
        assertThat(file.waiting()).hasSize(1);
        Cells.Waiting waiting = file.waiting().values().iterator().next();
        loaded = true;
        unreadable.add(waiting.x());

        founding.foundHere(WORLD, waiting.x() + 5, waiting.z(), answers::add);
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.FOUNDED);
        assertThat(file.waiting()).isEmpty();
        camps.clear();
        unreadable.clear();
        generate(founding, 0);
        founding.attempt(WORLD);
        assertThat(camps).isEmpty();
    }

    @Test
    void landThatStaysUnreadIsGivenUpAfterAMinute() {
        looking.add(10);
        Founding founding = founding();
        founding.foundHere(WORLD, 10, 10, answers::add);
        founding.attempt(WORLD);
        now = now.plusSeconds(59);
        founding.attempt(WORLD);
        assertThat(answers).isEmpty();

        now = now.plusSeconds(1);
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.UNREADABLE);
        assertThat(forgotten).containsExactly(10);
        assertThat(camps).isEmpty();
    }

    @Test
    void theAdminsLookGoesBeforeTheWaitingCells() {
        Founding founding = generated();
        founding.foundHere(WORLD, 10, 10, answers::add);

        founding.attempt(WORLD);

        assertThat(surveyed.getFirst()).isEqualTo(10);
    }

    @Test
    void waitingLandBehindAnotherInTheQueueIsSettledWithTheAdminCamp() {
        Founding founding = founding();
        founding.attempt(WORLD);
        generate(founding, 5);
        generate(founding, 0);
        int[] blocker = Founding.spot(SEED, WORLD, 5, 0, rules.apart());
        int[] near = Founding.spot(SEED, WORLD, 0, 0, rules.apart());
        // The cell at the head of the queue keeps its turn, so the one behind it is never looked at.
        looking.add(blocker[0]);

        founding.foundHere(WORLD, near[0] + 5, near[1], answers::add);
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.FOUNDED);
        assertThat(file.waiting().values()).extracting(Cells.Waiting::x).containsExactly(blocker[0]);
    }

    @Test
    void anErrorInTheAdminsLookEndsTheRequestAndLetsTheWaitingCellsGoOn() {
        Founding founding = generated();
        surveyBreaks = 10_000;
        founding.foundHere(WORLD, 10_000, 10, answers::add);

        assertThatCode(() -> founding.attempt(WORLD)).doesNotThrowAnyException();
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.UNREADABLE);
        assertThat(logged).hasSize(1);
        assertThat(forgotten).contains(10_000);
        assertThat(camps).hasSize(1);
        assertThat(founding.foundHere(WORLD, 10_000, 10, answers::add)).isTrue();
    }

    @Test
    void anErrorAfterTheRoomWasReservedGivesItBack() {
        Founding founding = founding();
        crashSaving = true;
        founding.foundHere(WORLD, 10, 10, answers::add);
        assertThatCode(() -> founding.attempt(WORLD)).doesNotThrowAnyException();

        assertThat(answers).containsExactly(FoundingAnswer.UNREADABLE);
        assertThat(reserved).isEmpty();
        assertThat(camps).isEmpty();
    }

    @Test
    void anErrorAfterTheCampWasSavedTakesItDownAndLeavesTheLandWaiting() {
        loaded = false;
        Founding founding = generated();
        founding.attempt(WORLD);
        Cells.Waiting waiting = file.waiting().values().iterator().next();
        loaded = true;
        looking.add(waiting.x());
        settles = null;

        founding.foundHere(WORLD, waiting.x() + 5, waiting.z(), answers::add);
        assertThatCode(() -> founding.attempt(WORLD)).doesNotThrowAnyException();

        assertThat(answers).containsExactly(FoundingAnswer.UNREADABLE);
        assertThat(camps).isEmpty();
        assertThat(reserved).isEmpty();
        assertThat(file.waiting()).hasSize(1);
    }

    @Test
    void anAnswerThatThrowsDoesNoHarm() {
        Founding founding = founding();
        founding.foundHere(WORLD, 10, 10, result -> {
            throw new IllegalStateException("gone");
        });

        assertThatCode(() -> founding.attempt(WORLD)).doesNotThrowAnyException();

        assertThat(camps).hasSize(1);
        assertThat(logged).hasSize(1);
        assertThat(founding.foundHere(WORLD, 500, 10, answers::add)).isTrue();
    }

    @Test
    void aModsNoRefusesTheAdminWithItsReason() {
        forbidden = true;
        Founding founding = founding();

        founding.foundHere(WORLD, 10, 10, answers::add);
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.REFUSED);
        assertThat(camps).isEmpty();
        assertThat(reserved).isEmpty();
    }

    @Test
    void aModsNoDecidesNewLandForGood() {
        forbidden = true;
        Founding founding = generated();
        founding.attempt(WORLD);

        assertThat(camps).isEmpty();
        assertThat(reserved).isEmpty();
        assertThat(file.decided()).hasSize(1);
        assertThat(file.waiting()).isEmpty();
    }

    @Test
    void aRuleThatFailsLeavesTheLandWaitingAndAsksAgainAMinuteLater() {
        broken = at -> true;
        Founding founding = generated();
        founding.attempt(WORLD);

        assertThat(camps).isEmpty();
        assertThat(file.decided()).isEmpty();
        assertThat(file.waiting()).hasSize(1);

        broken = at -> false;
        now = now.plusSeconds(59);
        founding.attempt(WORLD);
        assertThat(ruleAsked).isEqualTo(1);

        now = now.plusSeconds(1);
        founding.attempt(WORLD);
        assertThat(camps).hasSize(1);
    }

    @Test
    void aCellWhoseRuleFailsDoesNotKeepAnotherFromItsTurn() {
        broken = at -> at.x() == spotX(0);
        Founding founding = founding();
        generate(founding, 0);
        founding.attempt(WORLD);

        // Queued behind the paused cell.
        generate(founding, 5);
        founding.attempt(WORLD);
        founding.attempt(WORLD);

        assertThat(camps)
                .singleElement()
                .satisfies(camp -> assertThat(camp.centre().x()).isEqualTo(spotX(5)));
        assertThat(file.waiting().values()).extracting(Cells.Waiting::x).containsExactly(spotX(0));
    }

    @Test
    void aFailingRuleTellsTheAdminTheCheckFailed() {
        broken = at -> true;
        Founding founding = founding();

        founding.foundHere(WORLD, 10, 10, answers::add);
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.CHECK_FAILED);
        assertThat(camps).isEmpty();
    }

    @Test
    void aModsKindIsFoundedUnderItsOwnName() {
        Founding founding = founding();
        kinds.register("mymod:kobold", kobolds(), List.of());

        founding.foundHere("mymod:kobold", WORLD, 10, 10, answers::add);
        founding.attempt(WORLD);

        assertThat(camps).singleElement().extracting(Camp::kind).isEqualTo("mymod:kobold");
    }

    // "chief" is a middle rank here, so writing the built-in names would show.
    private static Ranks kobolds() {
        return new Ranks(List.of(
                new TribeRank("digger", Text.of("Digger"), 0, Set.of(), 0, Duration.ZERO, 0),
                new TribeRank("chief", Text.of("Foreman"), 0, Set.of(), 5, Duration.ZERO, 0),
                new TribeRank("boss", Text.of("Boss"), 1, Set.of(TribeRank.Right.LEAD), 0, Duration.ZERO, 0)));
    }

    @Test
    void aNewCampStartsInTheTopAndBottomRanksOfItsOwnKind() {
        Founding founding = founding();
        kinds.register("mymod:kobold", kobolds(), List.of());

        founding.foundHere("mymod:kobold", WORLD, 10, 10, answers::add);
        founding.attempt(WORLD);

        List<String> ranks =
                camps.getFirst().members().stream().map(Member::rank).toList();
        assertThat(ranks.getFirst()).isEqualTo("boss");
        assertThat(ranks.subList(1, ranks.size())).isNotEmpty().containsOnly("digger");
    }

    @Test
    void aNewCampTakesTheRaceOfItsKind() {
        Founding founding = founding();
        kinds.register("mymod:kobold", kobolds(), List.of(), "mymod:kobolds");

        founding.foundHere("mymod:kobold", WORLD, 10, 10, answers::add);
        founding.attempt(WORLD);

        assertThat(camps).singleElement().extracting(Camp::race).isEqualTo("mymod:kobolds");
    }

    @Test
    void aKindTakenAwayBeforeTheFoundingGivesNoCamp() {
        Founding founding = founding();
        var registered = kinds.register("mymod:kobold", kobolds(), List.of());

        founding.foundHere("mymod:kobold", WORLD, 10, 10, answers::add);
        registered.close();
        founding.attempt(WORLD);

        assertThat(answers).containsExactly(FoundingAnswer.KIND_GONE);
        assertThat(camps).isEmpty();
    }

    @Test
    void anotherModFoundsACampAndOpensNewLandThroughTheApi() {
        kinds.register("mymod:kobold", Ranks.standard(), TreeKind.standard());
        Tribes api = new Tribes(kinds, null, null, null, founding(), null, null, null);

        assertThat(api.newLand("mymod:nobody", true)).isFalse();
        assertThat(api.newLand("mymod:kobold", true)).isTrue();
        assertThat(api.found("mymod:nobody", WORLD, 10, 10, answers::add)).isFalse();
        assertThat(api.found("mymod:kobold", WORLD, 10, 10, answers::add)).isTrue();
    }
}
