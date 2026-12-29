package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.hud.HubSession.Card;
import net.ofatech.helixcore.application.hud.HubSession.Page;
import net.ofatech.helixcore.application.hud.HubSession.Tab;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Growth;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.HutDesign;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TribeRank;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.CampWoods;
import net.ofatech.helixcore.domain.ports.Places;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeGround;
import net.ofatech.helixcore.infrastructure.persistence.JsonCampStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CampDriverTest {

    private static final UUID CHIEF = new UUID(0, 1);
    private static final UUID SECOND = new UUID(0, 2);
    private static final Duration TICK = Duration.ofSeconds(10);
    private static final BlockSpot CENTRE = new BlockSpot("default", 0, 64, 0);
    private static final String WOOD = "Wood_Oak_Trunk";
    private static final String WALL = "Cloth_Trork";
    private static final String SAPLING = "Plant_Sapling_Oak";
    private static final List<Piece> HUT = List.of(new Piece(0, 0, 0, WALL, 0), new Piece(0, 1, 0, WALL, 0));

    private final Map<UUID, Camp> files = new LinkedHashMap<>();
    private final Set<UUID> records = new HashSet<>(List.of(CHIEF, SECOND));
    private final Set<UUID> died = new HashSet<>();
    private final List<UUID> embodied = new ArrayList<>();
    private boolean cannotSave;
    private boolean cannotDelete;
    private boolean loaded = true;
    private int writes;
    private final List<String> logged = new ArrayList<>();

    private final List<UUID> toldDead = new java.util.ArrayList<>();
    private final CampStore store = new CampStore() {
        @Override
        public List<Camp> load() {
            return List.copyOf(files.values());
        }

        @Override
        public boolean save(Camp camp) {
            if (!cannotSave) {
                files.put(camp.id(), camp);
                writes++;
            }
            return !cannotSave;
        }

        @Override
        public void keep(Camp camp) {
            files.put(camp.id(), camp);
        }

        @Override
        public boolean delete(UUID id) {
            files.remove(id);
            return true;
        }

        @Override
        public void died(Camp camp, List<UUID> members) {
            toldDead.addAll(members);
        }
    };

    private final Set<String> roles = new HashSet<>();
    private final Set<UUID> answered = new HashSet<>();
    private final List<String> aimed = new ArrayList<>();

    private final Settlers settlers = new Settlers() {
        @Override
        public Optional<Of> member(UUID body) {
            return records.contains(body) ? Optional.of(new Of(camp.id(), body)) : Optional.empty();
        }

        @Override
        public boolean answeredFor(UUID body) {
            return answered.contains(body);
        }

        @Override
        public void aim(UUID member, UUID target) {
            aimed.add(member.getLeastSignificantBits() + ">" + target.getLeastSignificantBits());
        }

        @Override
        public Optional<List<UUID>> reserve(int count) {
            return Optional.empty();
        }

        @Override
        public boolean settle(List<UUID> ids, Camp camp) {
            return true;
        }

        @Override
        public void release(List<UUID> ids) {}

        @Override
        public List<UUID> dead(UUID camp) {
            return died.stream().filter(records::contains).toList();
        }

        @Override
        public boolean embody(UUID id, BlockSpot home) {
            embodied.add(id);
            return true;
        }

        @Override
        public boolean embody(UUID id, BlockSpot home, String role) {
            roles.add(role);
            return embody(id, home);
        }

        @Override
        public boolean delete(List<UUID> ids) {
            if (!cannotDelete) {
                records.removeAll(ids);
            }
            return !cannotDelete;
        }
    };

    private final Map<BlockSpot, String> blocks = new HashMap<>();
    private int allowance = Integer.MAX_VALUE;
    private int refusals;
    // Which of two camps asked for a block: the one near the centre, or the far one.
    private final Set<Boolean> builtThisTick = new HashSet<>();
    private List<Piece> design = HUT;

    private final TribeGround ground = new TribeGround() {
        @Override
        public boolean claimsUnreadable() {
            return false;
        }

        @Override
        public Cut cut(BlockSpot at, String block) {
            return blocks.remove(at, block) ? new Cut.Taken(Map.of(block, 1)) : new Cut.Gone();
        }

        @Override
        public Optional<String> block(BlockSpot at) {
            return Optional.of(blocks.getOrDefault(at, "Empty"));
        }

        @Override
        public Put put(BlockSpot at, String block, int rotation) {
            String there = blocks.get(at);
            if (there != null) {
                return there.equals(block) ? Put.DONE : Put.OCCUPIED;
            }
            // ControlCore answers Busy once a tick's changes are used up, which Ground turns into WAIT.
            builtThisTick.add(at.x() < 250);
            if (allowance <= 0) {
                refusals++;
                return Put.WAIT;
            }
            allowance--;
            blocks.put(at, block);
            return Put.DONE;
        }
    };

    private final List<BlockSpot> found = new ArrayList<>();
    private final Set<BlockSpot> unseen = new HashSet<>();
    private final Map<BlockSpot, CampWoods.Tree> standing = new LinkedHashMap<>();
    private final Set<BlockSpot> onPlot = new HashSet<>();
    private boolean plotsUnknown;

    private final List<String> woodTicks = new ArrayList<>();
    private int lookups;
    private final CampWoods woods = new CampWoods() {
        @Override
        public void tick(String world) {
            woodTicks.add(world);
        }

        @Override
        public Optional<List<Tree>> onPlots(Camp camp) {
            lookups++;
            return plotsUnknown
                    ? Optional.empty()
                    : Optional.of(standing.values().stream()
                            .filter(tree -> onPlot.contains(tree.base()) && blocks.containsKey(tree.base()))
                            .filter(tree -> WOOD.equals(blocks.get(tree.base())))
                            .toList());
        }

        @Override
        public Optional<BlockSpot> find(Camp camp) {
            return found.stream()
                    .filter(base -> WOOD.equals(blocks.get(base))
                            && !camp.work().trees().contains(base))
                    .findFirst();
        }

        @Override
        public Optional<Optional<Tree>> look(Camp camp, BlockSpot base) {
            if (unseen.contains(base)) {
                return Optional.empty();
            }
            return Optional.of(Optional.ofNullable(standing.get(base)).filter(t -> WOOD.equals(blocks.get(base))));
        }
    };

    /** A tree of two blocks standing at x. */
    private BlockSpot tree(int x) {
        BlockSpot base = new BlockSpot("default", x, 64, 20);
        BlockSpot top = new BlockSpot("default", x, 65, 20);
        blocks.put(base, WOOD);
        blocks.put(top, WOOD);
        standing.put(
                base,
                new CampWoods.Tree(base, SAPLING, List.of(Felling.Cell.of(top, WOOD), Felling.Cell.of(base, WOOD))));
        return base;
    }

    private TribeRules rules = TribeRules.standard().withHutLimit(0);
    private final Lumber lumber = new Lumber(store, ground, () -> rules);
    private final Builder builder = new Builder(store, ground, () -> rules);
    private final CampKinds kinds = new CampKinds();
    private static final String HOUSE = "Npc/Kobold/House.prefab.json";
    // Wider than the tent, so its plots lie further out.
    private static final List<Piece> BURROW =
            List.of(new Piece(-8, 0, 0, WALL, 0), new Piece(0, 0, 0, WALL, 0), new Piece(8, 0, 0, WALL, 0));
    private final Map<String, List<Piece>> prefabs = new HashMap<>();
    private final CampLooks looks = new CampLooks(
            role -> true, prefab -> Optional.ofNullable(prefabs.get(prefab)), () -> design, (message, error) -> {});
    private final CampAdmin admin = new CampAdmin(store, settlers, lumber, builder);
    private final CampDriver driver = new CampDriver(
            store,
            settlers,
            new CampLife(store, kinds, lumber, () -> rules),
            admin,
            lumber,
            builder,
            woods,
            kinds,
            looks,
            ground,
            () -> rules,
            (message, error) -> logged.add(message));

    private final Camp camp = Camp.founded(UUID.randomUUID(), "trork", "trork", CENTRE)
            .settled(
                    List.of(
                            new Member(CHIEF, "chief", Duration.ZERO, Duration.ZERO, 0),
                            new Member(SECOND, "worker", Duration.ZERO, Duration.ZERO, 0)),
                    List.of());

    private void tick() {
        driver.tick("default", TICK, c -> loaded, 10);
    }

    private Camp saved() {
        return files.get(camp.id());
    }

    private static final UUID GUARD = new UUID(0, 3);
    private static final UUID WOLF = new UUID(9, 9);

    private void guarded(Camp.State state) {
        records.add(GUARD);
        List<Member> members = new ArrayList<>(camp.members());
        members.add(new Member(GUARD, "warrior", Duration.ZERO, Duration.ZERO, 0));
        files.put(camp.id(), camp.settled(members, List.of()).in(state));
        tick();
        aimed.clear();
    }

    private double merit(UUID id) {
        return saved().members().stream()
                .filter(member -> member.id().equals(id))
                .findFirst()
                .orElseThrow()
                .merit();
    }

    @Test
    void warriorsGoAfterWhoeverHurtsAMember() {
        guarded(Camp.State.RUNNING);
        driver.struck(WOLF, SECOND, false);

        assertThat(aimed).containsExactly("3>9");
    }

    @Test
    void hittingACreatureThatAttacksTheCampGivesOneMeritPerMember() {
        guarded(Camp.State.RUNNING);
        double chief = merit(CHIEF);
        double guard = merit(GUARD);
        driver.struck(WOLF, SECOND, false);
        driver.struck(CHIEF, WOLF, false);
        driver.struck(CHIEF, WOLF, false);
        driver.struck(GUARD, WOLF, false);

        assertThat(merit(CHIEF)).isEqualTo(chief + 1);
        assertThat(merit(GUARD)).isEqualTo(guard + 1);
    }

    @Test
    void whoHasHurtAMemberLatelyIsListedAndThenForgotten() {
        guarded(Camp.State.RUNNING);
        Camp camp = files.values().iterator().next();
        driver.struck(WOLF, SECOND, false);
        assertThat(driver.attackers(camp)).containsExactly(WOLF);
        for (int i = 0; i < 4; i++) {
            tick();
        }
        assertThat(driver.attackers(camp)).isEmpty();
    }

    @Test
    void aCreatureThatHasNotAttackedLatelyGivesNoMerit() {
        guarded(Camp.State.RUNNING);
        double chief = merit(CHIEF);
        driver.struck(CHIEF, WOLF, false);
        assertThat(merit(CHIEF)).as("never attacked").isEqualTo(chief);

        driver.struck(WOLF, SECOND, false);
        for (int i = 0; i < 4; i++) {
            tick();
        }
        chief = merit(CHIEF);
        driver.struck(CHIEF, WOLF, false);
        assertThat(merit(CHIEF)).as("40 s ago").isEqualTo(chief);
    }

    @Test
    void aPlayerAndAPlayersCreatureAreFoughtButGiveNoMerit() {
        guarded(Camp.State.RUNNING);
        double chief = merit(CHIEF);
        UUID player = new UUID(0, 7);
        driver.struck(player, SECOND, false);
        driver.struck(CHIEF, player, true);
        answered.add(WOLF);
        driver.struck(WOLF, SECOND, false);
        driver.struck(CHIEF, WOLF, false);

        assertThat(merit(CHIEF)).isEqualTo(chief);
        assertThat(aimed).containsExactly("3>7", "3>9");
    }

    @Test
    void membersOfOneCampAreNotAttackersOfEachOther() {
        guarded(Camp.State.RUNNING);
        double chief = merit(CHIEF);
        driver.struck(CHIEF, SECOND, false);
        driver.struck(SECOND, CHIEF, false);

        assertThat(aimed).isEmpty();
        assertThat(merit(CHIEF)).isEqualTo(chief);
    }

    @Test
    void aStoppedCampFightsBackAndEarnsNothing() {
        guarded(Camp.State.STOPPED);
        double chief = merit(CHIEF);
        driver.struck(WOLF, SECOND, false);
        driver.struck(CHIEF, WOLF, false);

        assertThat(aimed).containsExactly("3>9");
        assertThat(merit(CHIEF)).isEqualTo(chief);
    }

    @Test
    void aDeadMemberLeavesTheCampAndTheRecordsOnceAndTheChiefHasAnHeir() {
        files.put(camp.id(), camp);
        died.add(CHIEF);
        for (int i = 0; i < 7; i++) {
            tick();
        }

        assertThat(saved().members()).extracting(Member::id).containsExactly(SECOND);
        assertThat(saved().members().getFirst().rank()).isEqualTo("chief");
        assertThat(saved().work().sinceRound()).isEqualTo(TICK.multipliedBy(7));
        assertThat(records).containsExactly(SECOND);
    }

    @Test
    void aStoppedCampLosesItsDeadAndNamesAnHeirToo() {
        files.put(camp.id(), camp.in(Camp.State.STOPPED));
        died.add(CHIEF);
        tick();

        assertThat(saved().members()).extracting(Member::rank).containsExactly("chief");
        assertThat(records).containsExactly(SECOND);
    }

    @Test
    void aCampOnLoadedLandPicksARipeBushWhenItsWorkIsDone() {
        rules = TribeRules.standard().withHutLimit(0);
        BlockSpot bush = new BlockSpot("default", 30, 64, 0);
        blocks.put(bush, Bush.BERRY.ripe());
        files.put(
                camp.id(),
                camp.grown(camp.growth().noting(List.of(bush)))
                        .working(new Camp.Work(Duration.ZERO, CampLife.FELLING, List.of())));
        for (int i = 0; i < 4; i++) {
            tick();
        }

        assertThat(saved().store()).containsEntry(Bush.BERRY.ripe(), 1);
        assertThat(blocks).containsEntry(bush, Bush.BERRY.block());
        assertThat(saved().work().banked()).isZero();
        assertThat(saved().members()).extracting(Member::merit).containsOnly(0.0);
    }

    // A camp whose kind names no Forage right picks exactly as today: the job never decides whether.
    @Test
    void aCampPicksEvenThoughItsKindNamesNoForagerRight() {
        kinds.register("mymod:foragerless", ranksWithNoForage(), List.of());
        Camp next =
                Camp.founded(camp.id(), "mymod:foragerless", "trork", CENTRE).settled(camp.members(), List.of());
        ripeBushAndBankedWork(next);
        ticks(4);

        assertThat(saved().store()).containsEntry(Bush.BERRY.ripe(), 1);
        assertThat(blocks).containsEntry(new BlockSpot("default", 30, 64, 0), Bush.BERRY.block());
        assertThat(saved().work().banked()).isZero();
    }

    // A camp with no living Forager picks exactly as today: the dead or gone Forager changes nothing.
    @Test
    void aCampPicksEvenThoughItsForagerIsDeadOrGone() {
        Camp next = camp.settled(List.of(camp.members().getFirst()), List.of());
        ripeBushAndBankedWork(next);
        ticks(4);

        assertThat(saved().store()).containsEntry(Bush.BERRY.ripe(), 1);
        assertThat(saved().members()).extracting(Member::id).containsExactly(CHIEF);
        assertThat(saved().work().banked()).isZero();
    }

    // Several Foragers: they take turns, the one with the least merit first.
    @Test
    void severalForagersPickAndTheLeastMeritOneIsTheForager() {
        UUID third = new UUID(0, 3);
        records.add(third);
        Camp next = camp.settled(
                List.of(
                        new Member(CHIEF, "chief", Duration.ZERO, Duration.ZERO, 0),
                        new Member(SECOND, "worker", Duration.ZERO, Duration.ZERO, 5),
                        new Member(third, "worker", Duration.ZERO, Duration.ZERO, 1)),
                List.of());
        ripeBushAndBankedWork(next);
        ticks(4);

        assertThat(saved().store()).containsEntry(Bush.BERRY.ripe(), 1);
        assertThat(driver.forager(camp.id())).map(Member::id).hasValue(third);
        records.remove(third);
    }

    @Test
    void aCampPicksAgainAfterARestart() {
        BlockSpot bush = new BlockSpot("default", 30, 64, 0);
        blocks.put(bush, Bush.BERRY.ripe());
        Camp next = camp.grown(camp.growth().noting(List.of(bush)))
                .working(new Camp.Work(Duration.ZERO, CampLife.FELLING, List.of()));
        JsonCampStore disk = fromFile(folder);
        disk.save(next);

        CampDriver restarted = driverOn(disk, ground);
        for (int i = 0; i < 4; i++) {
            restarted.tick("default", TICK, c -> true, 10);
        }
        Camp after = disk.load().getFirst();
        assertThat(after.store()).containsEntry(Bush.BERRY.ripe(), 1);
        assertThat(after.work().banked()).isZero();
        assertThat(restarted.forager(camp.id())).map(Member::id).hasValue(SECOND);
    }

    // The Forage right decides who picks: the living holder with the least merit. No right, no forager,
    // but the camp still picks.
    @Test
    void theForagerIsTheLivingHolderOfTheRightWithTheLeastMerit() {
        UUID third = new UUID(0, 3);
        records.add(third);
        files.put(
                camp.id(),
                camp.settled(
                        List.of(
                                new Member(CHIEF, "chief", Duration.ZERO, Duration.ZERO, 0),
                                new Member(SECOND, "worker", Duration.ZERO, Duration.ZERO, 5),
                                new Member(third, "worker", Duration.ZERO, Duration.ZERO, 1)),
                        List.of()));
        assertThat(driver.forager(camp.id())).map(Member::id).hasValue(third);

        kinds.register("mymod:no-forage", ranksWithNoForage(), List.of());
        files.put(
                camp.id(),
                Camp.founded(camp.id(), "mymod:no-forage", "trork", CENTRE)
                        .settled(
                                List.of(
                                        new Member(CHIEF, "chief", Duration.ZERO, Duration.ZERO, 0),
                                        new Member(SECOND, "worker", Duration.ZERO, Duration.ZERO, 0)),
                                List.of()));
        assertThat(driver.forager(camp.id())).isEmpty();

        records.remove(third);
    }

    @Test
    void aForagerPicksInACampWithNobodyWhoCuts() {
        TribeRank gatherer =
                new TribeRank("gatherer", Text.of("Gatherer"), 0, Set.of(TribeRank.Right.FORAGE), 0, Duration.ZERO, 0);
        TribeRank chief =
                new TribeRank("chief", Text.of("Chief"), 1, Set.of(TribeRank.Right.LEAD), 0, Duration.ZERO, 0);
        kinds.register("mymod:gatherers", new Ranks(List.of(gatherer, chief)), List.of());
        ripeBushAndBankedWork(Camp.founded(camp.id(), "mymod:gatherers", "trork", CENTRE)
                .settled(List.of(new Member(SECOND, "gatherer", Duration.ZERO, Duration.ZERO, 0)), List.of()));
        ticks(4);

        assertThat(saved().store()).containsEntry(Bush.BERRY.ripe(), 1);
    }

    private static Ranks ranksWithNoForage() {
        TribeRank worker = new TribeRank(
                "worker",
                Text.of("Worker"),
                0,
                Set.of(TribeRank.Right.CUT, TribeRank.Right.BUILD, TribeRank.Right.PLANT),
                0,
                Duration.ZERO,
                0);
        TribeRank chief = new TribeRank(
                "chief",
                Text.of("Chief"),
                1,
                Set.of(TribeRank.Right.LEAD, TribeRank.Right.CUT, TribeRank.Right.BUILD, TribeRank.Right.PLANT),
                0,
                Duration.ZERO,
                0);
        return new Ranks(List.of(worker, chief));
    }

    private void ripeBushAndBankedWork(Camp next) {
        BlockSpot bush = new BlockSpot("default", 30, 64, 0);
        blocks.put(bush, Bush.BERRY.ripe());
        files.put(
                camp.id(),
                next.grown(next.growth().noting(List.of(bush)))
                        .working(new Camp.Work(Duration.ZERO, CampLife.FELLING, List.of())));
    }

    @Test
    void aRemovedCampTakesTheRecordOfAHalfMadeMemberWithIt() {
        UUID coming = UUID.randomUUID();
        records.add(coming);
        files.put(camp.id(), camp.grown(camp.growth().expecting(coming)).in(Camp.State.REMOVING));
        for (int i = 0; i < 4; i++) {
            tick();
        }

        assertThat(records).doesNotContain(coming);
        assertThat(files).doesNotContainKey(camp.id());
    }

    @Test
    void theRecordStaysUntilTheCampIsSaved() {
        files.put(camp.id(), camp);
        died.add(SECOND);
        cannotSave = true;
        tick();
        assertThat(records).contains(SECOND);

        cannotSave = false;
        tick();
        assertThat(saved().members()).extracting(Member::id).containsExactly(CHIEF);
        assertThat(records).containsExactly(CHIEF);
    }

    @Test
    void aRecordLeftByACrashAfterTheCampWasSavedGoesAtTheNextTick() {
        files.put(camp.id(), camp);
        died.add(SECOND);
        cannotDelete = true;
        tick();
        assertThat(saved().members()).extracting(Member::id).containsExactly(CHIEF);

        cannotDelete = false;
        tick();
        assertThat(records).containsExactly(CHIEF);
    }

    @Test
    void theCampEndsWhenItsLastMemberDiesAndNotBeforeTheRecordsAreGone() {
        files.put(camp.id(), camp);
        died.addAll(List.of(CHIEF, SECOND));
        cannotDelete = true;
        tick();
        tick();
        assertThat(saved().state()).isEqualTo(Camp.State.REMOVING);
        assertThat(toldDead).containsExactlyInAnyOrder(CHIEF, SECOND);

        cannotDelete = false;
        tick();
        assertThat(files).isEmpty();
        assertThat(records).isEmpty();
        assertThat(embodied).isEmpty();
    }

    @Test
    void aCampWhoseMembersDieIsRememberedAsDiedOutNotAsRemoved() {
        var filed = new java.util.HashMap<String, Long>();
        LostTribes lost = new LostTribes(new net.ofatech.helixcore.domain.ports.LostStore() {
            @Override
            public java.util.Optional<java.util.Map<String, Long>> load() {
                return java.util.Optional.of(filed);
            }

            @Override
            public boolean save(java.util.Map<String, Long> saved) {
                filed.putAll(saved);
                return true;
            }
        });
        lost.today(5);
        admin.remember(lost);
        files.put(camp.id(), camp);
        died.addAll(List.of(CHIEF, SECOND));

        tick();

        assertThat(filed).containsEntry(camp.race(), 5L);
    }

    @Test
    void aLivingCampIsWrittenOnceAMinute() {
        files.put(camp.id(), camp);
        for (int i = 0; i < 12; i++) {
            tick();
        }

        assertThat(writes).isEqualTo(2);
        assertThat(saved().work().sinceRound()).isEqualTo(Duration.ofMinutes(2));
    }

    @Test
    void timeFromBeforeAStopIsNotCaughtUp() {
        files.put(camp.id(), camp);
        for (int i = 0; i < 5; i++) {
            tick();
        }
        rules = rules.withProgress(false);
        tick();
        rules = rules.withProgress(true);
        for (int i = 0; i < 5; i++) {
            tick();
        }
        assertThat(writes).isZero();
        tick();

        assertThat(saved().work().sinceRound()).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void membersAreGivenBodiesOnlyWhileTheLandIsLoaded() {
        files.put(camp.id(), camp.in(Camp.State.STOPPED));
        loaded = false;
        tick();
        assertThat(embodied).isEmpty();

        loaded = true;
        tick();
        assertThat(embodied).containsExactly(CHIEF, SECOND);
    }

    @Test
    void aCampBeingFoundedOrInAnotherWorldIsLeftAlone() {
        files.put(camp.id(), camp.in(Camp.State.FOUNDING));
        died.add(CHIEF);
        tick();
        driver.tick("other", TICK, c -> true, 10);
        files.put(camp.id(), camp);
        driver.tick("other", TICK, c -> true, 10);

        assertThat(saved()).isEqualTo(camp);
        assertThat(records).containsExactlyInAnyOrder(CHIEF, SECOND);
        assertThat(embodied).isEmpty();
    }

    private void ticks(int count) {
        for (int i = 0; i < count; i++) {
            tick();
        }
    }

    private double merit() {
        return saved().members().stream().mapToDouble(Member::merit).sum();
    }

    @Test
    void aTreeIsRememberedAndFelledAfterTenMinutesOfWork() {
        files.put(camp.id(), camp);
        BlockSpot base = tree(10);
        found.add(base);
        ticks(59);
        assertThat(saved().work().trees()).containsExactly(base);
        assertThat(blocks.get(base)).isEqualTo(WOOD);
        ticks(3);

        assertThat(saved().store()).containsEntry(WOOD, 2);
        assertThat(blocks.get(base)).isEqualTo(SAPLING);
        assertThat(saved().work().trees()).isEmpty();
        assertThat(merit()).isEqualTo(1);
    }

    @Test
    void anElderMakesTheWorkFaster() {
        Member elder = new Member(SECOND, "elder", Duration.ZERO, Duration.ZERO, 100);
        files.put(camp.id(), camp.settled(List.of(camp.members().getFirst(), elder), List.of()));
        BlockSpot base = tree(10);
        found.add(base);
        ticks(57);

        assertThat(saved().store()).containsEntry(WOOD, 2);
    }

    @Test
    void savedUpTimeIsSpentAtOnce() {
        BlockSpot base = tree(10);
        files.put(camp.id(), camp.working(new Camp.Work(Duration.ZERO, CampLife.FELLING, List.of(base))));
        ticks(2);

        assertThat(saved().store()).containsEntry(WOOD, 2);
        assertThat(saved().work().banked()).isZero();
    }

    @Test
    void aStopThrowsAwayTheWorkSoFar() {
        files.put(camp.id(), camp);
        found.add(tree(10));
        ticks(50);
        rules = rules.withProgress(false);
        ticks(50);
        rules = rules.withProgress(true);
        ticks(50);

        assertThat(saved().store()).isEmpty();
    }

    @Test
    void aGoneTreeIsForgottenAndCostsNothingAndOneUnseenWaits() {
        BlockSpot hidden = tree(10);
        BlockSpot gone = tree(12);
        BlockSpot good = tree(14);
        unseen.add(hidden);
        standing.remove(gone);
        files.put(camp.id(), camp.working(new Camp.Work(Duration.ZERO, CampLife.FELLING, List.of(hidden, gone, good))));
        ticks(3);

        assertThat(saved().work().trees()).containsExactly(hidden);
        assertThat(saved().store()).containsEntry(WOOD, 2);
    }

    @Test
    void anUnloadedCampCutsAndPlansNothing() {
        rules = rules.withHutLimit(2);
        BlockSpot base = tree(10);
        files.put(camp.id(), camp.working(new Camp.Work(Duration.ZERO, CampLife.FELLING, List.of(base))));
        loaded = false;
        ticks(100);

        assertThat(saved().store()).isEmpty();
        assertThat(saved().huts()).isEmpty();
        assertThat(blocks.get(base)).isEqualTo(WOOD);
    }

    @Test
    void anUnloadedCampWaitsForAtMostOneMemberAndMakesNothingElse() {
        loaded = false;
        files.put(camp.id(), camp);
        driver.tick("default", Duration.ofMinutes(10), c -> false, 1);
        assertThat(saved().growth().sinceMember()).isEqualTo(Duration.ofMinutes(10));

        files.put(camp.id(), saved().grown(Growth.NONE.waited(Duration.ofMinutes(25))));
        driverOn(store, ground).tick("default", Duration.ofHours(5), c -> false, 1);

        assertThat(saved().growth().sinceMember()).isEqualTo(Growth.BETWEEN_MEMBERS);
        assertThat(saved().members()).hasSameSizeAs(camp.members());
        assertThat(saved().store()).isEqualTo(camp.store());

        // A wait already past one member's, from loaded land, is not cut back.
        Duration longer = Growth.BETWEEN_MEMBERS.plusMinutes(5);
        files.put(camp.id(), saved().grown(Growth.NONE.waited(longer)));
        driverOn(store, ground).tick("default", Duration.ofHours(1), c -> false, 1);

        assertThat(saved().growth().sinceMember()).isEqualTo(longer);
    }

    @Test
    void aSavedWaitSurvivesARestartAndBringsOneMemberOnly() {
        JsonCampStore disk = fromFile(folder);
        disk.save(camp.with(Map.of(Bush.BERRY.food(), 2 * Growth.FOOD_FOR_MEMBER)));
        driverOn(disk, ground).tick("default", Duration.ofHours(5), c -> false, 1);

        JsonCampStore reread = fromFile(folder);
        assertThat(reread.load().getFirst().growth().sinceMember()).isEqualTo(Growth.BETWEEN_MEMBERS);
        driverOn(reread, ground).tick("default", Duration.ofHours(5), c -> false, 1);
        Camp still = fromFile(folder).load().getFirst();
        assertThat(still.growth().sinceMember()).isEqualTo(Growth.BETWEEN_MEMBERS);
        assertThat(still.members()).hasSameSizeAs(camp.members());
    }

    @Test
    void cuttingIsKeptAndNotWrittenOnEveryTick() {
        BlockSpot base = tree(10);
        files.put(camp.id(), camp.working(new Camp.Work(Duration.ZERO, CampLife.FELLING, List.of(base))));
        for (int i = 0; i < 4; i++) {
            driver.tick("default", TICK, c -> true, 1);
        }

        assertThat(saved().store()).containsEntry(WOOD, 2);
        // The debt, before the first block.
        assertThat(writes).isEqualTo(1);
    }

    @Test
    void aHutIsPlannedItsPlotTreeFelledForItAndItsLayersBuilt() {
        rules = rules.withHutLimit(1);
        BlockSpot spot = Hut.spots(CENTRE, 0, HUT).getFirst();
        blocks.put(spot, WOOD);
        onPlot.add(spot);
        standing.put(spot, new CampWoods.Tree(spot, SAPLING, List.of(Felling.Cell.of(spot, WOOD))));
        found.add(tree(10));
        files.put(camp.id(), camp);
        ticks(61);
        assertThat(blocks.getOrDefault(spot, "Empty")).isNotEqualTo(WOOD);
        assertThat(saved().huts()).hasSize(1);
        ticks(130);

        assertThat(saved().huts().getFirst().finished()).isTrue();
        assertThat(blocks.get(spot)).isEqualTo(WALL);
        // Two fellings and two layers.
        assertThat(merit()).isCloseTo(4, within(0.2));
    }

    @Test
    void aCampDoesNotBuildWhileItCannotTellWhatStandsOnThePlot() {
        rules = rules.withHutLimit(1);
        files.put(camp.id(), camp);
        plotsUnknown = true;
        ticks(3);

        assertThat(saved().huts()).isEmpty();
    }

    @Test
    void aHutUnderWayIsNotGivenUpWhileThePlotsTreesAreUnknown() {
        rules = rules.withHutLimit(1);
        BlockSpot spot = Hut.spots(CENTRE, 0, HUT).getFirst();
        blocks.put(spot, WOOD);
        onPlot.add(spot);
        standing.put(spot, new CampWoods.Tree(spot, SAPLING, List.of(Felling.Cell.of(spot, WOOD))));
        files.put(camp.id(), camp);
        tick();
        assertThat(saved().huts()).hasSize(1);
        plotsUnknown = true;
        ticks(3);

        assertThat(saved().huts()).hasSize(1);
    }

    @Test
    void theNextTreeTakesAnotherTenMinutes() {
        BlockSpot first = tree(10);
        BlockSpot second = tree(12);
        found.addAll(List.of(first, second));
        files.put(camp.id(), camp);
        ticks(100);

        assertThat(saved().store()).containsEntry(WOOD, 2);
        assertThat(blocks.get(second)).isEqualTo(WOOD);
    }

    @Test
    void savedUpTimeDoesNotPayForATreeThatCannotBeRemembered() {
        rules = rules.withHutLimit(1);
        BlockSpot spot = Hut.spots(CENTRE, 0, HUT).getFirst();
        blocks.put(spot, WOOD);
        onPlot.add(spot);
        standing.put(spot, new CampWoods.Tree(spot, SAPLING, List.of(Felling.Cell.of(spot, WOOD))));
        List<BlockSpot> full = new ArrayList<>();
        for (int x = 0; x < 32; x++) {
            full.add(new BlockSpot("default", x, 64, 40));
        }
        files.put(camp.id(), camp.working(new Camp.Work(Duration.ZERO, CampLife.FELLING, full)));
        ticks(3);

        assertThat(blocks.get(spot)).isEqualTo(WOOD);
    }

    private Camp stocked(Map<String, Integer> store) {
        return camp.stored(store).working(new Camp.Work(Duration.ZERO, CampLife.FELLING, List.of()));
    }

    private BlockSpot plotTree(int plot) {
        BlockSpot spot = Hut.spots(CENTRE, plot, HUT).getFirst();
        blocks.put(spot, WOOD);
        onPlot.add(spot);
        standing.put(spot, new CampWoods.Tree(spot, SAPLING, List.of(Felling.Cell.of(spot, WOOD))));
        return spot;
    }

    @Test
    void aStoreFullOfSomethingElseStillFellsAndBuilds() {
        rules = rules.withHutLimit(1);
        Map<String, Integer> store = new HashMap<>(Map.of("Ingredient_Fibre", Camp.STORE_EACH));
        for (int i = 1; i < Camp.STORE_KINDS; i++) {
            store.put("Ingredient_" + i, i + 1);
        }
        files.put(camp.id(), stocked(store));
        BlockSpot base = tree(10);
        found.add(base);
        ticks(5);

        assertThat(blocks.get(base)).isEqualTo(SAPLING);
        // The new trunk took the place of the smallest of the others.
        assertThat(saved().store()).doesNotContainKey("Ingredient_1").containsKey("Ingredient_2");
        assertThat(saved().huts()).singleElement().matches(Hut::finished);
    }

    @Test
    void aFullWoodStoreStillFellsTheTreeOnThePlotOfItsHut() {
        rules = rules.withHutLimit(1);
        BlockSpot spot = plotTree(0);
        files.put(camp.id(), stocked(Map.of(WOOD, Camp.STORE_EACH)));
        ticks(10);

        assertThat(saved().huts()).singleElement().matches(Hut::finished);
        assertThat(blocks.get(spot)).isEqualTo(WALL);
    }

    @Test
    void aFullWoodStoreDoesNotFellAnywhereElse() {
        BlockSpot base = tree(10);
        found.add(base);
        files.put(camp.id(), stocked(Map.of(WOOD, Camp.STORE_EACH)));
        ticks(100);

        assertThat(blocks.get(base)).isEqualTo(WOOD);

        // A hut under way on one plot does not let the tree on the other one be felled.
        rules = rules.withHutLimit(1);
        BlockSpot other = plotTree(1);
        // The hut is paid from the amber first, so the oak stays full.
        files.put(camp.id(), stocked(Map.of("Wood_Amber_Trunk", 10, WOOD, Camp.STORE_EACH)));
        ticks(10);

        assertThat(saved().huts()).singleElement().matches(Hut::finished);
        assertThat(blocks.get(other)).isEqualTo(WOOD);
    }

    @Test
    void aNewKindOfTrunkNeverPushesOutAnother() {
        Map<String, Integer> store = new HashMap<>(Map.of("Wood_Birch_Trunk", 1));
        for (int i = 1; i < Camp.STORE_KINDS; i++) {
            store.put("Ingredient_" + i, i + 1);
        }
        files.put(camp.id(), stocked(store));
        found.add(tree(10));
        ticks(5);

        assertThat(saved().store())
                .containsEntry("Wood_Birch_Trunk", 1)
                .containsEntry(WOOD, 2)
                .doesNotContainKey("Ingredient_1");
    }

    private UUID otherCamp(int x) {
        UUID member = UUID.randomUUID();
        records.add(member);
        Camp other = Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot("default", x, 64, 0))
                .settled(List.of(new Member(member, "chief", Duration.ZERO, Duration.ZERO, 0)), List.of());
        files.put(other.id(), other);
        return member;
    }

    @Test
    void oneLoadedCampATickInTurnAndEachGetsAllItsTime() {
        files.put(camp.id(), camp);
        UUID other = otherCamp(500);
        tick();
        assertThat(embodied).containsExactly(CHIEF, SECOND);
        tick();
        assertThat(embodied).containsExactly(CHIEF, SECOND, other);
        ticks(23);
        // 25 ticks: a camp that got only the tick of its own turn would have 12 at most.
        assertThat(files.values())
                .allSatisfy(c -> assertThat(c.work().sinceRound()).isGreaterThanOrEqualTo(TICK.multipliedBy(18)));
    }

    @Test
    void afterAFewUnloadedCampsTheTickEndsAndALoadedOneIsNotHeldUp() {
        for (int i = 0; i < 9; i++) {
            otherCamp(1000 + 100 * i);
        }
        files.put(camp.id(), camp);
        Runnable one = () -> driver.tick("default", TICK, c -> c.id().equals(camp.id()), 10);
        one.run();
        assertThat(embodied).isEmpty();
        one.run();
        assertThat(embodied).containsExactly(CHIEF, SECOND);
    }

    @Test
    void anErrorStopsOnlyThatCampsTurnAndIsReportedOnce() {
        UUID other = otherCamp(500);
        Camp bad = files.values().iterator().next();
        files.put(camp.id(), camp);
        AtomicBoolean broken = new AtomicBoolean(true);
        Predicate<Camp> loaded = c -> {
            if (broken.get() && c.id().equals(bad.id())) {
                throw new IllegalStateException("broken");
            }
            return true;
        };
        assertThatCode(() -> {
                    for (int i = 0; i < 4; i++) {
                        driver.tick("default", TICK, loaded, 10);
                    }
                })
                .doesNotThrowAnyException();

        assertThat(embodied).contains(CHIEF).doesNotContain(other);
        assertThat(logged).hasSize(1);

        // After a clean turn a new error is news again.
        broken.set(false);
        driver.tick("default", TICK, loaded, 10);
        driver.tick("default", TICK, loaded, 10);
        assertThat(embodied).contains(other);
        broken.set(true);
        driver.tick("default", TICK, loaded, 10);
        driver.tick("default", TICK, loaded, 10);
        assertThat(logged).hasSize(2);
    }

    @Test
    void nothingIsKeptAboutACampThatIsGone() {
        files.put(camp.id(), camp);
        tick();
        assertThat(driver.remembered()).isPositive();

        files.put(camp.id(), camp.in(Camp.State.REMOVING));
        ticks(3);

        assertThat(files).isEmpty();
        assertThat(driver.remembered()).isZero();
    }

    @Test
    void aCampHasAtMostOneTurnASecondAndTheTreesHearOfEveryTick() {
        files.put(camp.id(), camp);
        for (int i = 0; i < 30; i++) {
            driver.tick("default", Duration.ofMillis(100), c -> true, 10);
        }

        assertThat(lookups).isEqualTo(3);
        assertThat(woodTicks).hasSize(30);
    }

    @Test
    void aVillageOfTheGameIsNeverTendedNotedOrShownAsACamp() {
        Camp village = Camp.founded(camp.id(), Camp.VILLAGE, "trork", CENTRE);
        files.put(village.id(), village);

        driver.tick("default", TICK, any -> true, 16);
        driver.placed(Hut.middle(CENTRE, 0, 5), "Wood_Softwood_Planks");
        driver.placed(Hut.middle(CENTRE, 0, 5), "Plant_Sapling_Oak");

        assertThat(files.get(village.id())).isEqualTo(village);
        assertThat(embodied).isEmpty();
        assertThat(commands().at("default", CENTRE.x(), CENTRE.z())).isEmpty();
    }

    @Test
    void whatAPlayerPlacesOnAPlotIsWrittenDownAndASaplingAnywhereInReach() {
        files.put(camp.id(), camp);
        BlockSpot onPlot = Hut.middle(CENTRE, 0, 5);
        BlockSpot away = new BlockSpot("default", CENTRE.x(), CENTRE.y(), CENTRE.z() + 20);
        BlockSpot far = new BlockSpot("default", CENTRE.x(), CENTRE.y(), CENTRE.z() + 100);

        driver.placed(onPlot, "Wood_Softwood_Planks");
        driver.placed(away, "Wood_Softwood_Planks");
        assertThat(saved().placed()).containsExactly(onPlot);

        // The tent reaches five blocks from the middle of its plot.
        BlockSpot edge = new BlockSpot("default", onPlot.x(), onPlot.y(), onPlot.z() + 5);
        driver.placed(edge, "Wood_Softwood_Planks");
        assertThat(saved().placed()).containsExactly(onPlot, edge);

        driver.placed(away, "Plant_Sapling_Oak");
        driver.placed(far, "Plant_Sapling_Oak");
        driver.placed(new BlockSpot("other", away.x(), away.y(), away.z()), "Plant_Sapling_Oak");
        assertThat(saved().placed()).containsExactly(onPlot, edge, away);

        int before = writes;
        driver.placed(onPlot, "Wood_Softwood_Planks");
        assertThat(writes).isEqualTo(before);
    }

    @Test
    void aPlacementOnACornerPlotIsWrittenDownForATown() {
        BlockSpot corner = Hut.middle(CENTRE, 4, 5);
        files.put(camp.id(), camp);
        driver.placed(corner, "Wood_Softwood_Planks");
        assertThat(saved().placed()).isEmpty();

        files.put(camp.id(), camp.grown(camp.growth().toVillage().toTown()));
        driver.placed(corner, "Wood_Softwood_Planks");

        assertThat(saved().placed()).containsExactly(corner);
    }

    @Test
    void aCampBeingRemovedWritesNoPlacementDown() {
        files.put(camp.id(), camp.in(Camp.State.REMOVING));

        driver.placed(Hut.middle(CENTRE, 0, 5), "Wood_Softwood_Planks");

        assertThat(saved().placed()).isEmpty();
    }

    @Test
    void twoCampsBuildingKeepTheirWoodAndPlaceWhenTheTicksBlocksAreUsedUp() {
        rules = rules.withHutLimit(1);
        design = List.of(new Piece(0, 0, 0, WALL, 0), new Piece(1, 0, 0, WALL, 0), new Piece(0, 1, 0, WALL, 0));
        BlockSpot farCentre = new BlockSpot("default", 500, 64, 0);
        Camp near = camp.with(Map.of(WOOD, 10));
        Camp far = Camp.founded(UUID.randomUUID(), "trork", "trork", farCentre).with(Map.of(WOOD, 10));
        files.put(near.id(), near);
        files.put(far.id(), far);

        for (int i = 0; i < 40; i++) {
            builtThisTick.clear();
            allowance = 1;
            tick();
            assertThat(builtThisTick).hasSizeLessThanOrEqualTo(1);
        }

        assertThat(refusals).isPositive();
        for (Camp each : files.values()) {
            assertThat(each.huts()).singleElement().matches(Hut::finished);
            assertThat(each.lost()).isZero();
            assertThat(each.store()).containsEntry(WOOD, 7);
            Hut.spots(each.centre(), 0, design)
                    .forEach(spot -> assertThat(blocks).containsEntry(spot, WALL));
        }
    }

    private static final PlayerId ADMIN = PlayerId.of(new UUID(9, 9));

    @Test
    void anAdminAsksForAKindByItsIdAndAnUnknownOneIsSaid() {
        List<String> later = new java.util.ArrayList<>();

        assertThatCode(() -> assertThat(commands()
                                .found(
                                        net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID()),
                                        "mymod:nothing",
                                        java.util.Optional.of(new net.ofatech.helixcore.domain.model.world.Home.Spot(
                                                "default", 1, 70, 1)),
                                        null,
                                        (who, said) -> later.add(said)))
                        .contains("mymod:nothing"))
                .doesNotThrowAnyException();
    }

    private CampCommands commands() {
        return new CampCommands(driver, new CampAdmin(store, settlers, lumber, builder), store, kinds);
    }

    @Test
    void anAdminListsCampsWithNumberedMembers() {
        files.put(camp.id(), camp);
        CampCommands commands = commands();

        assertThat(commands.list(ADMIN)).isEqualTo("1. Camp at 0, 64, 0 in default: running. 1 Chief, 2 Worker");
    }

    @Test
    void anAdminStopsStartsAndRemovesACampByItsNumber() {
        files.put(camp.id(), camp);
        CampCommands commands = commands();

        assertThat(commands.stop(ADMIN, "1")).isEqualTo("No camp has that number; list the camps again.");
        commands.list(ADMIN);
        assertThat(commands.stop(ADMIN, "1")).isEqualTo("The camp is stopped.");
        assertThat(saved().state()).isEqualTo(Camp.State.STOPPED);
        assertThat(commands.stop(ADMIN, "1")).isEqualTo("The camp is stopped or going already.");
        assertThat(commands.start(ADMIN, "1")).isEqualTo("The camp goes on.");
        assertThat(saved().state()).isEqualTo(Camp.State.RUNNING);
        assertThat(commands.remove(ADMIN, "1")).isEqualTo("The camp is being removed.");
        assertThat(saved().state()).isEqualTo(Camp.State.REMOVING);
        assertThat(commands.remove(ADMIN, "1")).isEqualTo("The camp is being removed already.");
    }

    @Test
    void anAdminEndsACampsTieByItsNumber() {
        files.put(camp.id(), camp.tied(new Camp.Tie("g", new UUID(9, 9), 0)));
        CampCommands commands = commands();
        commands.list(ADMIN);

        assertThat(commands.untie(ADMIN, "1")).isEqualTo("That camp has no group now.");
        assertThat(files.get(camp.id()).tie()).isNull();
        assertThat(commands.untie(ADMIN, "1")).isEqualTo("No group has befriended that camp.");
    }

    @Test
    void theRemovalWarningSaysWhichCampAndWhatGoes() {
        files.put(camp.id(), camp);
        CampCommands commands = commands();
        assertThat(commands.removalWarning(ADMIN, "1")).isEmpty();
        commands.list(ADMIN);

        assertThat(commands.removalWarning(ADMIN, "1"))
                .contains(net.ofatech.controlcore.domain.model.text.Text.key(
                                "helixcore.tribe.remove_warning",
                                "Remove the {kind} camp at {x} {y} {z}? Its members ({n}), what they remember and its store "
                                        + "are deleted for good. Its huts stay as blocks.")
                        .with("kind", "Trork", "x", 0, "y", 64, "z", 0, "n", 2));
        assertThat(commands.rows(ADMIN).getFirst().removal())
                .isEqualTo("Remove the Trork camp at 0 64 0? Its members (2), what they remember and its store are "
                        + "deleted for good. Its huts stay as blocks.");
        commands.remove(ADMIN, "1");
        assertThat(commands.removalWarning(ADMIN, "1")).isEmpty();
    }

    @Test
    void anUnsavedOrHalfFoundedCampIsNotChanged() {
        files.put(camp.id(), camp);
        CampCommands commands = commands();
        commands.list(ADMIN);

        cannotSave = true;
        assertThat(commands.stop(ADMIN, "1")).isEqualTo("That could not be saved; try again.");
        cannotSave = false;
        files.put(camp.id(), camp.in(Camp.State.FOUNDING));
        assertThat(commands.remove(ADMIN, "1")).isEqualTo("That camp is not there to change.");
        assertThat(commands.rank(ADMIN, "1", "2", "elder")).isEqualTo("That camp is not there to change.");
        assertThat(saved().state()).isEqualTo(Camp.State.FOUNDING);
    }

    @Test
    void anAdminSetsAMembersRank() {
        files.put(camp.id(), camp);
        CampCommands commands = commands();
        commands.list(ADMIN);

        assertThat(commands.rank(ADMIN, "1", "3", "elder")).isEqualTo("That camp has no member with that number.");
        assertThat(commands.rank(ADMIN, "1", "2", "king"))
                .isEqualTo("There is no rank king. Ranks: worker, warrior, elder, chief.");
        assertThat(commands.rank(ADMIN, "1", "2", "chief")).isEqualTo("That member is now Chief.");
        assertThat(saved().members()).extracting(Member::rank).containsExactly("elder", "chief");
    }

    @Test
    void aMemberNumberMeansWhoeverWasShownUnderIt() {
        files.put(camp.id(), camp);
        CampCommands commands = commands();
        commands.list(ADMIN);
        files.put(camp.id(), camp.settled(List.of(camp.members().get(1)), List.of()));

        assertThat(commands.rank(ADMIN, "1", "1", "elder")).isEqualTo("That member is gone; list the camps again.");
        assertThat(saved().members()).extracting(Member::rank).containsExactly("worker");
        assertThat(commands.rank(ADMIN, "1", "2", "elder")).isEqualTo("That member is now Elder.");
        assertThat(saved().members()).extracting(Member::id, Member::rank).containsExactly(tuple(SECOND, "elder"));
    }

    @Test
    void aWrongNumberOrRankOnlyAnswers() {
        files.put(camp.id(), camp);
        CampCommands commands = commands();
        commands.list(ADMIN);

        assertThatCode(() -> {
                    assertThat(commands.stop(ADMIN, "2")).isEqualTo("No camp has that number; list the camps again.");
                    assertThat(commands.rank(ADMIN, "1", "0", "elder"))
                            .isEqualTo("That camp has no member with that number.");
                    assertThat(commands.rank(ADMIN, "1", "1", "king")).startsWith("There is no rank king.");
                    assertThat(commands.start(ADMIN, "1")).isEqualTo("The camp is not stopped.");
                })
                .doesNotThrowAnyException();
    }

    private boolean mayManage = true;

    private Tab campTab() {
        Tab empty = new Tab() {
            @Override
            public String id() {
                return "group-admin";
            }

            @Override
            public String name() {
                return "All groups";
            }

            @Override
            public Page page(PlayerId player) {
                return new Page("All groups", "", "", "", List.of(), List.of());
            }

            @Override
            public String act(PlayerId player, String action) {
                return "";
            }
        };
        return HubTabs.camps(empty, commands(), player -> mayManage);
    }

    private static Card card(Tab tab, String title, String button) {
        return tab.page(ADMIN).cards().stream()
                .filter(shown -> shown.title().equals(title) && shown.button().equals(button))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no card " + title + " / " + button));
    }

    private static String press(Tab tab, Card card, String typed) {
        return tab.slow(ADMIN, card.action(), card.stakes(), typed)
                .orElseThrow(() -> new AssertionError("not a camp press"))
                .work()
                .get();
    }

    @Test
    void theAllGroupsTabStopsStartsRanksAndRemovesACamp() {
        files.put(camp.id(), camp);
        Tab tab = campTab();

        assertThat(card(tab, "Camp at 0, 64, 0", "Stop").body()).contains("default", "running", "1 Chief, 2 Worker");
        assertThat(press(tab, card(tab, "Camp at 0, 64, 0", "Stop"), "")).isEqualTo("The camp is stopped.");
        assertThat(press(tab, card(tab, "Camp at 0, 64, 0", "Start"), "")).isEqualTo("The camp goes on.");
        Card second = card(tab, "Member 2: Worker", "Set rank");
        assertThat(second.asksText()).isTrue();
        assertThat(press(tab, second, " elder ")).isEqualTo("That member is now Elder.");
        assertThat(saved().members()).extracting(Member::rank).containsExactly("chief", "elder");
        Card remove = card(tab, "Remove camp at 0, 64, 0", "Remove");
        assertThat(remove.danger()).isTrue();
        assertThat(remove.body()).startsWith("Remove the Trork camp at 0 64 0?").contains("members (2)", "remember");
        assertThat(press(tab, remove, "")).isEqualTo("The camp is being removed.");
        assertThat(tab.page(ADMIN).cards()).extracting(Card::button).containsOnly("");
    }

    @Test
    void aVillageOfTheGameCannotBeStoppedStartedOrRemoved() {
        Camp village = Camp.founded(UUID.randomUUID(), Camp.VILLAGE, CampKinds.TRORK, camp.centre());
        files.put(village.id(), village);
        CampCommands commands = commands();
        String no = "That village is the game's own. The setting 'Native villages are camps' decides whether such"
                + " villages are recorded.";

        commands.list(ADMIN);
        assertThat(commands.removalWarning(ADMIN, "1")).isEmpty();
        assertThat(commands.stop(ADMIN, "1")).isEqualTo(no);
        assertThat(commands.start(ADMIN, "1")).isEqualTo(no);
        assertThat(commands.remove(ADMIN, "1")).isEqualTo(no);
        assertThat(campTab().page(ADMIN).cards()).extracting(Card::button).containsExactly("");
        assertThat(tribes().stop(village.id())).isFalse();
        assertThat(tribes().start(village.id())).isFalse();
        assertThat(tribes().remove(village.id())).isFalse();
        assertThat(files.get(village.id())).isEqualTo(village);
    }

    @Test
    void aMemberCardKeepsMeaningItsMember() {
        files.put(camp.id(), camp);
        Tab tab = campTab();
        Card first = card(tab, "Member 1: Chief", "Set rank");
        files.put(camp.id(), camp.settled(List.of(camp.members().get(1)), List.of()));

        assertThat(press(tab, first, "elder")).isEqualTo("That member is gone; list the camps again.");
        assertThat(saved().members()).extracting(Member::rank).containsExactly("worker");
    }

    @Test
    void someoneWithoutTheRightSeesAndDoesNothing() {
        files.put(camp.id(), camp);
        Tab tab = campTab();
        Card stop = card(tab, "Camp at 0, 64, 0", "Stop");
        mayManage = false;

        assertThat(tab.page(ADMIN).cards()).isEmpty();
        assertThat(tab.slow(ADMIN, stop.action(), "", "")).isEmpty();
        assertThat(saved().state()).isEqualTo(Camp.State.RUNNING);
    }

    @Test
    void theHomeCardTellsOfTheCampThePlayerStandsIn() {
        files.put(camp.id(), camp.settled(camp.members(), camp.plants()));
        CampCommands commands = commands();
        String world = camp.centre().world();
        double x = camp.centre().x();
        double z = camp.centre().z();

        CampCommands.Here here = commands.here(ADMIN, world, x + 16, z - 16).orElseThrow();
        assertThat(here.body()).doesNotContain("Knowledge");
        assertThat(here.title()).isEqualTo("Trork camp");
        assertThat(here.body()).isEqualTo("Members: 1 Chief, 2 Worker. Store: empty. Huts: 0 built. Forager: Worker.");
        assertThat(commands.here(ADMIN, world, x + 17, z)).isEmpty();
        assertThat(commands.here(ADMIN, world, x, z - 17)).isEmpty();
        assertThat(commands.here(ADMIN, "elsewhere", x, z)).isEmpty();
    }

    @Test
    void aRacesCampIsNamedAfterTheRaceAndNotItsId() {
        net.ofatech.helixcore.domain.model.genetics.Race folk =
                new net.ofatech.helixcore.domain.model.genetics.Race("mymod:kobold", "Clay Folk", java.util.Map.of());
        kinds.peoples(id -> java.util.Optional.of(folk), () -> java.util.List.of(folk), () -> true);
        Camp theirs = Camp.founded(camp.id(), "people:mymod:kobold", folk.id(), camp.centre());
        files.put(theirs.id(), theirs);
        CampCommands commands = commands();

        assertThat(commands.here(
                                ADMIN,
                                camp.centre().world(),
                                camp.centre().x(),
                                camp.centre().z())
                        .orElseThrow()
                        .title())
                .isEqualTo("Clay Folk camp");
        assertThat(commands.rows(ADMIN).getFirst().removal()).contains("Remove the Clay Folk camp");
    }

    @Test
    void theHomeCardShowsTheStoreAndTheHutBeingBuilt() {
        files.put(
                camp.id(),
                camp.stored(java.util.Map.of("Wood_Oak_Trunk", 12))
                        .housed(List.of(new Hut(0, 4, 4, 4), new Hut(1, 4, 2, 1)), 0, java.time.Duration.ZERO));

        assertThat(commands()
                        .here(
                                ADMIN,
                                camp.centre().world(),
                                camp.centre().x(),
                                camp.centre().z())
                        .orElseThrow()
                        .body())
                .isEqualTo("Members: 1 Chief, 2 Worker. Store: 12 Wood Oak Trunk. "
                        + "Huts: 1 built. Building: layer 2 of 4. Forager: Worker.");
    }

    @Test
    void theHomeCardStaysQuietWhenTheCampIsGoneBetweenItsTwoLooks() {
        files.put(camp.id(), camp);
        BlockSpot centre = camp.centre();
        Home.Spot inside = new Home.Spot(centre.world(), centre.x(), centre.y(), centre.z());
        AtomicReference<Home.Spot> at = new AtomicReference<>(inside);
        HomeCard card = CampHomeCard.of(commands(), ties(), places(at));

        assertThat(card.visibleTo().test(ADMIN)).isTrue();
        assertThat(card.card().apply(ADMIN).title().fallbackText()).isEqualTo("Trork camp");
        at.set(new Home.Spot(centre.world(), centre.x() + 100, centre.y(), centre.z()));

        assertThat(card.visibleTo().test(ADMIN)).isFalse();
        assertThatCode(() -> card.card().apply(ADMIN)).doesNotThrowAnyException();
        assertThat(card.card().apply(ADMIN).body().fallbackText()).isEqualTo("You are no longer in a camp.");
    }

    @Test
    void theHomeCardSaysThatACampIsATown() {
        files.put(camp.id(), camp);
        BlockSpot centre = camp.centre();
        HomeCard card = CampHomeCard.of(
                commands(),
                ties(),
                places(new AtomicReference<>(new Home.Spot(centre.world(), centre.x(), centre.y(), centre.z()))));
        assertThat(card.card().apply(ADMIN).body().fallbackText()).doesNotContain("This camp is a town.");

        files.put(camp.id(), camp.grown(camp.growth().toVillage().toTown()));

        assertThat(card.card().apply(ADMIN).body().fallbackText()).contains("This camp is a town.");
    }

    private net.ofatech.helixcore.application.group.GroupService groups;

    private static Places places(AtomicReference<Home.Spot> at) {
        return new Places() {
            @Override
            public Optional<Home.Spot> where(PlayerId player) {
                return Optional.of(at.get());
            }

            @Override
            public void move(PlayerId player, Home.Spot to) {}
        };
    }

    private CampTies ties() {
        if (groups == null) {
            groups = new net.ofatech.helixcore.application.group.GroupService(
                    net.ofatech.helixcore.application.TestTables.fresh(),
                    new net.ofatech.helixcore.application.group.MemoryGroupStore(),
                    (net.ofatech.helixcore.api.PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                            getClass().getClassLoader(),
                            new Class<?>[] {net.ofatech.helixcore.api.PowersApi.class},
                            (proxy, method, args) -> null),
                    (center, others, radius) -> Set.of(),
                    java.time.Clock.systemUTC());
            groups.register(new net.ofatech.helixcore.domain.model.group.Group.Type(
                    "clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 2, true, Map.of()));
        }
        var items = (net.ofatech.helixcore.domain.ports.PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.domain.ports.PlayerItems.class},
                (proxy, method, args) -> method.getName().equals("take") ? true : List.of());
        return new CampTies(
                driver::change,
                store,
                groups,
                items,
                (group, more) -> true,
                () -> 1,
                new CampRules((message, error) -> logged.add(message)),
                java.time.Clock.systemUTC(),
                (message, error) -> logged.add(message));
    }

    private static net.ofatech.controlcore.domain.model.hub.HubButton button(HomeCard card, PlayerId player) {
        return card.card().apply(player).button().orElseThrow();
    }

    private static String press(HomeCard card, PlayerId player, String button) {
        return card.onClick()
                .apply(net.ofatech.controlcore.domain.model.hub.HubClick.of(player, "home", button))
                .notice()
                .fallbackText();
    }

    @Test
    void theTradeCardShowsOnlyToTheTiedGroupsCreatureHoldersAndSaysWhyItRefuses() {
        files.put(camp.id(), camp);
        BlockSpot centre = camp.centre();
        AtomicReference<Home.Spot> at =
                new AtomicReference<>(new Home.Spot(centre.world(), centre.x(), centre.y(), centre.z()));
        CampTies ties = ties();
        HomeCard card = CampHomeCard.trade(commands(), ties, places(at));
        PlayerId member = PlayerId.of(new UUID(77, 77));
        PlayerId outsider = PlayerId.of(new UUID(88, 88));
        groups.load(ADMIN);
        groups.load(member);
        groups.load(outsider);
        String clan = groups.create(ADMIN, "clan", "Red Clan").value().id();
        groups.invite(ADMIN, clan, member);
        groups.accept(member, clan);
        assertThat(card.visibleTo().test(ADMIN)).isFalse();
        ties.befriend(ADMIN, camp.id());

        assertThat(card.visibleTo().test(ADMIN)).isTrue();
        assertThat(card.visibleTo().test(member)).isFalse();
        assertThat(card.visibleTo().test(outsider)).isFalse();
        assertThat(card.card().apply(member).button()).isEmpty();
        var buy = button(card, ADMIN);
        assertThat(buy.label().fallbackText()).isEqualTo("Buy 10 wood (10 berries)");
        assertThat(press(card, member, buy.id())).isEqualTo("Your rank in your group may not do this.");
        assertThat(press(card, ADMIN, buy.id())).isEqualTo("The camp has no wood to spare.");
        at.set(new Home.Spot(centre.world(), centre.x() + 100, centre.y(), centre.z()));
        assertThat(press(card, ADMIN, buy.id())).isEqualTo("You are not standing in a camp.");
    }

    @Test
    void theRaidCardShowsOnlyToAnEnemyStandingInTheCampWhileWarriorsFight() {
        files.put(camp.id(), camp);
        BlockSpot centre = camp.centre();
        Home.Spot inside = new Home.Spot(centre.world(), centre.x(), centre.y(), centre.z());
        AtomicReference<Home.Spot> at = new AtomicReference<>(inside);
        AtomicBoolean fighting = new AtomicBoolean(true);
        CampTies ties = ties();
        HomeCard card = CampHomeCard.raid(commands(), ties, places(at));
        PlayerId enemy = PlayerId.of(new UUID(88, 88));
        groups.load(ADMIN);
        groups.load(enemy);
        groups.create(ADMIN, "clan", "Red Clan");
        ties.befriend(ADMIN, camp.id());
        assertThat(card.visibleTo().test(enemy)).isFalse();
        ties.raids(new CampTies.Raids(
                fighting::get,
                (group, player) -> player.equals(enemy),
                places(at)::where,
                (player, raided) -> false,
                raided -> true,
                (player, raided) -> {}));

        assertThat(card.visibleTo().test(enemy)).isTrue();
        assertThat(card.visibleTo().test(ADMIN)).isFalse();
        var take = button(card, enemy);
        assertThat(take.label().fallbackText()).isEqualTo("Raid (10 wood)");
        fighting.set(false);
        assertThat(card.visibleTo().test(enemy)).isFalse();
        assertThat(press(card, enemy, take.id())).isEqualTo("Camps cannot be raided on this server.");
        fighting.set(true);
        at.set(new Home.Spot(centre.world(), centre.x() + 100, centre.y(), centre.z()));
        assertThat(card.visibleTo().test(enemy)).isFalse();
        assertThat(card.card().apply(enemy).button()).isEmpty();
        assertThat(press(card, enemy, take.id())).isEqualTo("You are not standing in a camp.");
    }

    @Test
    void theCardBefriendsFromInsideAndShowsTheCampAnywhereOnlyToItsGroupUntilTheyPart() {
        files.put(camp.id(), camp);
        BlockSpot centre = camp.centre();
        Home.Spot inside = new Home.Spot(centre.world(), centre.x(), centre.y(), centre.z());
        Home.Spot far = new Home.Spot(centre.world(), centre.x() + 100, centre.y(), centre.z());
        AtomicReference<Home.Spot> at = new AtomicReference<>(inside);
        CampTies ties = ties();
        HomeCard card = CampHomeCard.of(commands(), ties, places(at));
        PlayerId outsider = PlayerId.of(new UUID(77, 77));
        groups.load(ADMIN);
        groups.load(outsider);
        assertThat(card.card().apply(ADMIN).button()).isEmpty();
        groups.create(ADMIN, "clan", "Red Clan");

        var befriend = button(card, ADMIN);
        assertThat(befriend.danger()).isFalse();
        assertThat(card.card().apply(outsider).button()).isEmpty();
        assertThat(press(card, ADMIN, "befriend|" + new UUID(5, 5))).isEqualTo("You are not standing in a camp.");
        assertThat(files.get(camp.id()).tie()).isNull();
        at.set(far);
        assertThat(press(card, ADMIN, befriend.id())).isEqualTo("You are not standing in a camp.");
        at.set(inside);
        assertThat(press(card, ADMIN, befriend.id())).isEqualTo("Your group has befriended this camp.");

        at.set(far);
        assertThat(card.visibleTo().test(ADMIN)).isTrue();
        assertThat(card.visibleTo().test(outsider)).isFalse();
        assertThat(card.card().apply(ADMIN).body().fallbackText())
                .contains("Befriended by Red Clan.", "A claim of your own close to the camp stops its work.");
        at.set(inside);
        assertThat(card.card().apply(outsider).body().fallbackText())
                .contains("Befriended by Red Clan.")
                .doesNotContain("claim");
        BlockSpot north = new BlockSpot(centre.world(), centre.x(), centre.y(), centre.z() - 100);
        Camp neighbour =
                Camp.founded(UUID.randomUUID(), "trork", "trork", north).in(Camp.State.RUNNING);
        files.put(neighbour.id(), neighbour);
        at.set(inside);
        assertThat(card.card().apply(ADMIN).body().fallbackText())
                .contains("Nearby: Trork camp to the north, neutral.");
        assertThat(card.card().apply(outsider).body().fallbackText()).doesNotContain("Nearby");
        files.remove(neighbour.id());
        var part = button(card, ADMIN);
        assertThat(part.danger()).isTrue();
        assertThat(press(card, outsider, part.id())).isEqualTo("Your group has not befriended that camp.");

        at.set(far);
        assertThat(press(card, ADMIN, part.id())).isEqualTo("Your group and the camp have parted.");
        assertThat(card.visibleTo().test(ADMIN)).isFalse();
        assertThat(card.card().apply(ADMIN).body().fallbackText()).isEqualTo("You are no longer in a camp.");
        assertThat(card.card().apply(ADMIN).button()).isEmpty();
        assertThat(press(card, ADMIN, part.id())).isEqualTo("Your group has not befriended that camp.");
    }

    @Test
    void theApiBefriendsListsPartsAndUnties() {
        files.put(camp.id(), camp);
        Tribes api = tribes();
        groups.load(ADMIN);
        String clan = groups.create(ADMIN, "clan", "Red Clan").value().id();

        assertThat(api.befriend(ADMIN, camp.id())).isTrue();
        assertThat(api.of(clan)).extracting(Camp::id).containsExactly(camp.id());
        assertThat(api.part(ADMIN, camp.id())).isTrue();
        assertThat(api.of(clan)).isEmpty();
        assertThat(api.untie(camp.id())).isFalse();
        assertThat(api.befriend(ADMIN, camp.id())).isTrue();
        assertThat(api.untie(camp.id())).isTrue();
        assertThat(api.of(clan)).isEmpty();
    }

    private Tribes tribes() {
        return new Tribes(
                kinds,
                new CampNews(store, Runnable::run, (message, error) -> logged.add(message)),
                driver,
                new CampAdmin(store, settlers, lumber, builder),
                null,
                new CampRules((message, error) -> logged.add(message)),
                looks,
                ties());
    }

    private static Ranks kobolds() {
        TribeRank digger =
                new TribeRank("digger", Text.of("Digger"), 0, Set.of(TribeRank.Right.CUT), 0, Duration.ZERO, 0);
        TribeRank boss = new TribeRank("boss", Text.of("Boss"), 1, Set.of(TribeRank.Right.LEAD), 0, Duration.ZERO, 0);
        return new Ranks(List.of(digger, boss));
    }

    private Camp kobold() {
        return Camp.founded(camp.id(), "mymod:kobold", "trork", CENTRE).settled(camp.members(), List.of());
    }

    @Test
    void aCampWhoseModIsGoneLiesDormantButCanBeRemoved() {
        files.put(camp.id(), kobold());
        died.add(CHIEF);
        tick();

        assertThat(saved()).isEqualTo(kobold());
        assertThat(embodied).isEmpty();
        assertThat(tribes().rank(camp.id(), SECOND, "boss")).isFalse();

        assertThat(tribes().remove(camp.id())).isTrue();
        tick();
        tick();
        assertThat(files).isEmpty();
    }

    @Test
    void aModsKindWakesItsCampsAndRanksThemItsOwnWay() {
        files.put(camp.id(), kobold());
        var registered = tribes().register("mymod:kobold", kobolds(), List.of());

        assertThat(tribes().rank(camp.id(), SECOND, "chief")).isFalse();
        assertThat(tribes().rank(camp.id(), SECOND, "boss")).isTrue();
        assertThat(saved().members())
                .filteredOn(member -> member.id().equals(SECOND))
                .extracting(Member::rank)
                .containsExactly("boss");
        tick();
        assertThat(embodied).containsExactlyInAnyOrder(CHIEF, SECOND);

        registered.close();
        assertThat(tribes().ranks("mymod:kobold")).isEmpty();
    }

    @Test
    void theBuiltInKindCannotBeTakenOver() {
        assertThatThrownBy(() -> tribes().register("trork", kobolds(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anotherModStopsAndStartsACamp() {
        files.put(camp.id(), camp);

        assertThat(tribes().start(camp.id())).isFalse();
        assertThat(tribes().stop(camp.id())).isTrue();
        assertThat(tribes().find(camp.id())).get().extracting(Camp::state).isEqualTo(Camp.State.STOPPED);
        assertThat(tribes().stop(camp.id())).isFalse();
        assertThat(tribes().start(camp.id())).isTrue();
        assertThat(tribes().stop(UUID.randomUUID())).isFalse();
    }

    @Test
    void aRankCommandOnADormantCampSaysItsModIsNotLoaded() {
        files.put(camp.id(), kobold());

        assertThat(commands().rank(ADMIN, camp.id(), SECOND, "worker")).isEqualTo("That camp's mod is not loaded.");
        assertThat(tribes().rank(camp.id(), SECOND, "elder")).isFalse();
        assertThat(saved()).isEqualTo(kobold());
    }

    @Test
    void aModsKindNamesItsHeirByItsOwnRanks() {
        kinds.register("mymod:kobold", kobolds(), List.of());
        files.put(camp.id(), kobold());
        died.add(CHIEF);
        tick();

        assertThat(saved().members()).extracting(Member::rank).containsExactly("boss");
    }

    // Both ranks may do the same, and no name is one of the built-in ones.
    private BlockSpot koboldsAtATree(Set<TribeRank.Right> rights) {
        TribeRank digger = new TribeRank("digger", Text.of("Digger"), 0, rights, 0, Duration.ZERO, 0);
        TribeRank boss = new TribeRank("boss", Text.of("Boss"), 1, union(rights), 0, Duration.ZERO, 0);
        kinds.register("mymod:kobold", new Ranks(List.of(digger, boss)), List.of());
        files.put(camp.id(), kobold());
        BlockSpot base = tree(5);
        found.add(base);
        for (int i = 0; i < 200; i++) {
            tick();
        }
        return base;
    }

    private static Set<TribeRank.Right> union(Set<TribeRank.Right> rights) {
        Set<TribeRank.Right> all = new HashSet<>(rights);
        all.add(TribeRank.Right.LEAD);
        return all;
    }

    @Test
    void aModsKindCutsWithARankThatMay() {
        BlockSpot base = koboldsAtATree(Set.of(TribeRank.Right.CUT));

        assertThat(blocks.get(base)).isNotEqualTo(WOOD);
    }

    @Test
    void aModsKindDoesNotCutWithoutARankThatMay() {
        BlockSpot base = koboldsAtATree(Set.of());

        assertThat(blocks.get(base)).isEqualTo(WOOD);
    }

    private Camp kobolds(List<Hut> huts) {
        rules = rules.withHutLimit(2);
        Camp kobolds = Camp.founded(camp.id(), "trork", "mypack:kobold", CENTRE)
                .settled(camp.members(), List.of())
                .with(Map.of(WOOD, 100))
                .housed(huts, 0, Duration.ZERO);
        files.put(kobolds.id(), kobolds);
        return kobolds;
    }

    @Test
    void aCampOfARaceBuildsItsOwnPrefabOnAWiderPlot() {
        prefabs.put(HOUSE, BURROW);
        looks.register("mypack:kobold", "Kobold", HOUSE, "kobolds.json");
        kobolds(List.of());

        for (int i = 0; i < 20; i++) {
            tick();
        }

        assertThat(saved().huts()).extracting(Hut::prefab).containsOnly(HOUSE);
        assertThat(roles).containsExactly("Kobold");
        // Plots 10 from the centre, where the tent's are 7.
        assertThat(blocks.keySet()).extracting(BlockSpot::x).contains(2, 10, 18, -2, -10, -18);
    }

    @Test
    void aBlockPlacedOnARacesWiderPlotIsWrittenDown() {
        prefabs.put(HOUSE, BURROW);
        looks.register("mypack:kobold", "Kobold", HOUSE, "kobolds.json");
        kobolds(List.of());
        // Beyond the tent's plots, which end 12 from the centre.
        BlockSpot far = new BlockSpot("default", CENTRE.x() + 18, CENTRE.y(), CENTRE.z());

        driver.placed(far, "Wood_Softwood_Planks");

        assertThat(saved().placed()).containsExactly(far);
    }

    @Test
    void aHutWhosePrefabIsMissingIsLeftAloneUntilItIsBack() {
        Hut standing = new Hut(0, 1, 1, 1, true, HOUSE);
        kobolds(List.of(standing));
        Hut.spots(CENTRE, 0, BURROW).forEach(at -> blocks.put(at, WALL));
        int before = blocks.size();

        for (int i = 0; i < 5; i++) {
            tick();
        }

        assertThat(saved().huts()).containsExactly(standing);
        assertThat(saved().lost()).isZero();
        assertThat(saved().race()).isEqualTo("mypack:kobold");
        assertThat(blocks).hasSize(before);
        assertThat(embodied).contains(CHIEF, SECOND);
        assertThat(roles).containsExactly("Trork_Unarmed");

        prefabs.put(HOUSE, BURROW);
        looks.register("mypack:kobold", "Kobold", HOUSE, "kobolds.json");
        roles.clear();
        for (int i = 0; i < 20; i++) {
            tick();
        }

        assertThat(roles).containsExactly("Kobold");
        assertThat(saved().huts()).hasSize(2).contains(standing);
    }

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();

    private JsonCampStore fromFile(Path in) {
        return new JsonCampStore(
                file -> saves.file(file, JsonCampStore.FORMAT), in, (message, error) -> {}, Clock.systemUTC());
    }

    private CampDriver driverOn(CampStore on, TribeGround land) {
        Lumber cuts = new Lumber(on, land, () -> rules);
        Builder builds = new Builder(on, land, () -> rules);
        return new CampDriver(
                on,
                settlers,
                new CampLife(on, kinds, cuts, () -> rules),
                new CampAdmin(on, settlers, cuts, builds),
                cuts,
                builds,
                woods,
                kinds,
                looks,
                land,
                () -> rules,
                (message, error) -> logged.add(message));
    }

    // The server may die at any moment: the camp file holds the last save, the world any moment up to then that is not
    // older than what the camp remembers of its fellings.
    @Test
    void aRestartBetweenAnySavesNeverGainsOrPaysTwice() throws IOException {
        BlockSpot first = tree(10);
        BlockSpot second = tree(12);
        Camp start =
                camp.working(new Camp.Work(Duration.ZERO, CampLife.FELLING.multipliedBy(2), List.of(first, second)));
        Map<BlockSpot, String> grown = Map.copyOf(blocks);
        List<Map<BlockSpot, String>> lands = new ArrayList<>(List.of(grown));
        // The file after a save, and how many moments of the world had passed by then.
        List<Map.Entry<String, Integer>> written = new ArrayList<>();
        List<Integer> saveTicks = new ArrayList<>();
        List<Integer> landTicks = new ArrayList<>(List.of(0));
        int[] now = {0};
        Path file = folder.resolve("run").resolve(camp.id() + ".json");
        JsonCampStore disk = fromFile(file.getParent());
        CampStore watched = new CampStore() {
            @Override
            public List<Camp> load() {
                return disk.load();
            }

            @Override
            public boolean save(Camp next) {
                boolean saved = disk.save(next);
                try {
                    written.add(Map.entry(Files.readString(file), lands.size()));
                    saveTicks.add(now[0]);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return saved;
            }

            @Override
            public void keep(Camp next) {
                disk.keep(next);
            }

            @Override
            public boolean delete(UUID id) {
                return disk.delete(id);
            }
        };
        TribeGround land = new TribeGround() {
            @Override
            public boolean claimsUnreadable() {
                return false;
            }

            @Override
            public Cut cut(BlockSpot at, String block) {
                Cut cut = ground.cut(at, block);
                lands.add(Map.copyOf(blocks));
                landTicks.add(now[0]);
                return cut;
            }

            @Override
            public Optional<String> block(BlockSpot at) {
                return ground.block(at);
            }

            @Override
            public Put put(BlockSpot at, String block, int rotation) {
                Put put = ground.put(at, block, rotation);
                lands.add(Map.copyOf(blocks));
                landTicks.add(now[0]);
                return put;
            }
        };
        watched.save(start);
        CampDriver running = driverOn(watched, land);
        for (int i = 1; i <= 30; i++) {
            now[0] = i;
            running.tick("default", TICK, c -> true, 1);
        }
        assertThat(disk.load().getFirst().store()).containsEntry(WOOD, 4);

        int run = 0;
        for (int i = 0; i < written.size(); i++) {
            int until = i + 1 < written.size() ? written.get(i + 1).getValue() : lands.size();
            int remembered = (int) Duration.ofMinutes(4).dividedBy(TICK);
            int from = 0;
            while (from + 1 < until && landTicks.get(from + 1) < saveTicks.get(i) - remembered) {
                from++;
            }
            for (int j = from; j < until; j++) {
                Path again = Files.createDirectories(folder.resolve("again" + run++));
                Files.writeString(
                        again.resolve(camp.id() + ".json"), written.get(i).getKey());
                blocks.clear();
                blocks.putAll(lands.get(j));
                JsonCampStore reread = fromFile(again);
                CampDriver restarted = driverOn(reread, ground);
                for (int tick = 0; tick < 30; tick++) {
                    restarted.tick("default", TICK, c -> true, 1);
                }

                Camp after = reread.load().getFirst();
                String crash = "save " + i + ", world " + j;
                long down = grown.keySet().stream()
                        .filter(spot -> !WOOD.equals(blocks.get(spot)))
                        .count();
                assertThat((long) after.store().getOrDefault(WOOD, 0)).as(crash).isLessThanOrEqualTo(down);
                assertThat(after.work().banked())
                        .as(crash)
                        .isLessThanOrEqualTo(start.work().banked());
                assertThat(after.members().stream().mapToDouble(Member::merit).sum())
                        .as(crash)
                        .isLessThanOrEqualTo(2);
            }
        }
    }

    @Test
    void timeBankedWhileUnloadedIsNotBankedAgainAfterARestart() {
        JsonCampStore disk = fromFile(folder);
        disk.save(camp);
        CampDriver running = driverOn(disk, ground);
        for (int i = 0; i < 20; i++) {
            running.tick("default", TICK, c -> false, 1);
        }
        Duration before = fromFile(folder).load().getFirst().work().banked();
        assertThat(before).isPositive().isLessThanOrEqualTo(TICK.multipliedBy(20));

        assertThat(fromFile(folder).load().getFirst().work().banked()).isEqualTo(before);
    }

    @Test
    void aCampLearnsFromItsFinishedLayersAndThenRebuildsAHutBigger() {
        prefabs.put(HOUSE, BURROW);
        looks.register("mypack:kobold", "Kobold", null, "kobolds.json");
        kobolds(List.of());

        for (int i = 0; i < 40; i++) {
            tick();
        }
        double knowledge = saved().growth().knowledge();
        assertThat(knowledge).isGreaterThanOrEqualTo(2);
        assertThat(saved().huts()).extracting(Hut::prefab).containsExactly("", "");

        looks.learning("mypack:kobold", 1, List.of(new HutDesign(HOUSE, 1, 6)), "kobolds.json");
        for (int i = 0; i < 40; i++) {
            tick();
        }

        // One tent is rebuilt; the other waits six hours.
        assertThat(saved().huts()).extracting(Hut::prefab).containsExactlyInAnyOrder(HOUSE, "");
        assertThat(saved().huts()).allMatch(hut -> hut.finished() && hut.was() == null);
        assertThat(saved().growth().knowledge()).isGreaterThan(knowledge);
    }

    @Test
    void theHomeCardTellsWhatACampKnowsAndWhatItLearnsNext() {
        looks.learning("mypack:kobold", 1, List.of(new HutDesign(HOUSE, 10, 6)), "kobolds.json");
        kobolds(List.of());
        store.save(saved().grown(saved().growth().learned(3.5)));

        assertThat(commands()
                        .here(ADMIN, CENTRE.world(), CENTRE.x(), CENTRE.z())
                        .orElseThrow()
                        .body())
                .contains("Knowledge: 3. A bigger hut at 10.");
    }

    @Test
    void theHomeCardTellsWhatEveryCampLearnsAtFiftyAndAHundredAndFifty() {
        kobolds(List.of());
        store.save(saved().grown(saved().growth().learned(3)));
        assertThat(card()).contains("At 50 knowledge a new member costs 8 berries.");
        store.save(saved().grown(saved().growth().learned(47)));
        assertThat(card())
                .contains("A new member costs 8 berries.", "At 150, one more warrior.")
                .doesNotContain("At 50 knowledge");
        store.save(saved().grown(saved().growth().learned(100)));
        assertThat(card())
                .contains("A new member costs 8 berries.", "It has one more warrior place.")
                .doesNotContain("At 150");
    }

    @Test
    void aCampWhoseRanksCannotGainAWarriorSaysNothingOfOne() {
        TribeRank chief =
                new TribeRank("chief", Text.of("Chief"), 1, Set.of(TribeRank.Right.LEAD), 0, Duration.ZERO, 0);
        TribeRank gatherer =
                new TribeRank("gatherer", Text.of("Gatherer"), 0, Set.of(TribeRank.Right.FORAGE), 0, Duration.ZERO, 0);
        kinds.register("mymod:gatherers", new Ranks(List.of(gatherer, chief)), List.of());
        Camp plain = Camp.founded(camp.id(), "mymod:gatherers", "trork", CENTRE)
                .settled(List.of(new Member(SECOND, "gatherer", Duration.ZERO, Duration.ZERO, 0)), List.of());
        for (int knows : new int[] {50, 150}) {
            store.save(plain.grown(plain.growth().learned(knows)));
            assertThat(card()).contains("A new member costs 8 berries.").doesNotContain("warrior");
        }
    }

    private String card() {
        return commands()
                .here(ADMIN, CENTRE.world(), CENTRE.x(), CENTRE.z())
                .orElseThrow()
                .body();
    }

    @Test
    void anotherModGivesARaceItsLookAndHutsAndHearsOfChangesThroughTheApi() {
        prefabs.put(HOUSE, BURROW);
        CampNews news = new CampNews(store, Runnable::run, (message, error) -> logged.add(message));
        Tribes api = new Tribes(kinds, news, null, null, null, null, looks, null);
        List<Object> heard = new ArrayList<>();
        api.onChange(heard::add);

        api.registerLook("mymod:kobold", "Kobold", HOUSE, "kobolds.json");
        assertThat(api.look("mymod:kobold")).isEqualTo(new net.ofatech.helixcore.api.TribesApi.Look("Kobold", HOUSE));

        List<HutDesign> halls = List.of(new HutDesign(HOUSE, 0, 6));
        api.registerHuts("mymod:kobold", halls, "kobolds.json");
        assertThat(api.huts("mymod:kobold")).isEqualTo(halls);
        api.registerHuts("mymod:gnome", 2, halls, "gnomes.json");
        assertThat(api.huts("mymod:gnome")).isEqualTo(halls);

        api.register("mymod:kobold", Ranks.standard(), TreeKind.standard());
        api.replace("mymod:kobold", kobolds(), TreeKind.standard(), "mymod:kobold");
        assertThat(api.ranks("mymod:kobold")).contains(kobolds());

        assertThat(news.save(camp)).isTrue();
        assertThat(heard).isNotEmpty();
    }
}
