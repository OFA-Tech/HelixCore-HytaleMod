package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.IndividualsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Locks;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.contract.ContractRules;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.contract.GearCommands;
import net.ofatech.helixcore.application.contract.GearMoves;
import net.ofatech.helixcore.application.contract.ItemTransfers;
import net.ofatech.helixcore.application.contract.MemoryContractStore;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.IndividualStore;
import net.ofatech.helixcore.domain.ports.ItemMover;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NamedSummonTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());
    private static final PlayerId BO = PlayerId.of(UUID.randomUUID());

    private final AtomicLong millis = new AtomicLong();
    private final Bodies<UUID> bodies = new Bodies<>(millis::get, ref -> true);
    private final List<Summoner.Call> spawned = new ArrayList<>();
    private final List<IndividualsApi.Change> changes = new ArrayList<>();
    private final Map<UUID, Individual> files = new LinkedHashMap<>();
    private final Map<PlayerId, Summon.State> states = new LinkedHashMap<>();
    private boolean disk = true;
    private Runnable during = () -> {};
    private Runnable duringSave = () -> {};
    private final Map<UUID, IndividualStore.Owner> damaged = new LinkedHashMap<>();
    private Executor news = Runnable::run;
    private boolean room = true;
    private int perPlayer = 30;
    private int server = 5000;
    private SummonService summons;
    private GearCommands gearCommands;
    private Runnable duringLoad = () -> {};
    private int loads;
    private Runnable duringMana = () -> {};
    private Runnable duringGift = () -> {};
    private final Map<String, List<Contribution>> carried = new LinkedHashMap<>();

    private final List<String> underLock = new ArrayList<>();

    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.parse("2026-12-25T00:00:00Z").plusMillis(millis.get());
        }
    };

    private final UUID friend = UUID.randomUUID();

    private CreatureMemory knows(double regard) {
        return new CreatureMemory(Map.of(friend, new CreatureMemory.Row(0.5, regard, clock.instant())));
    }

    private Individual.Lived saved(Individual one) {
        return files.get(one.id()).lived();
    }

    private UUID out(Individual one) {
        summons.call(ANA, one.id());
        return spawned.getLast().body();
    }

    @Test
    void aNewBodyIsGivenWhatTheRecordKeptAndAnOldOneTeachesNothing() {
        own(1);
        Individual rex = named("Rex");
        UUID first = out(rex);
        assertThat(summons.lived(first)).isNull();
        summons.lives(first, new Individual.Lived(4, knows(-0.5)));
        summons.sendAway(ANA, rex.id());
        UUID second = out(rex);

        assertThat(summons.lived(second)).isEqualTo(new Individual.Lived(4, knows(-0.5)));
        assertThat(summons.lived(first)).isNull();
        summons.remembers(first, knows(0.9));
        assertThat(summons.lived(second).memory()).isEqualTo(knows(-0.5));
    }

    @Test
    void whatIsLearntIsWrittenAtMostEveryThirtySeconds() {
        own(1);
        Individual rex = named("Rex");
        UUID body = out(rex);
        summons.lives(body, new Individual.Lived(4, knows(0.1)));
        summons.keep();
        assertThat(saved(rex).memory()).isEqualTo(knows(0.1));
        CreatureMemory later = knows(0.2);
        summons.remembers(body, later);
        millis.addAndGet(29_999);
        summons.keep();
        assertThat(saved(rex).memory()).isNotEqualTo(later);
        millis.addAndGet(1);
        summons.keep();

        assertThat(saved(rex)).isEqualTo(new Individual.Lived(4, later));
    }

    @Test
    void aBodyThatLeavesIsWrittenAtTheNextRoundAndAFailedWriteIsTriedAgain() {
        own(1);
        Individual rex = named("Rex");
        UUID body = out(rex);
        summons.lives(body, new Individual.Lived(4, knows(0.1)));
        summons.keep();
        CreatureMemory later = knows(0.2);
        summons.remembers(body, later);
        disk = false;
        summons.bodyLeft(body);
        summons.keep();
        disk = true;
        millis.addAndGet(30_000);
        summons.keep();

        assertThat(saved(rex).memory()).isEqualTo(later);
    }

    @Test
    void forgettingAPlayerReachesARecordWithNoBodyAndIsWritten() {
        own(1);
        Individual rex = named("Rex");
        UUID body = out(rex);
        summons.lives(body, new Individual.Lived(4, knows(-0.5)));
        summons.sendAway(ANA, rex.id());
        summons.keep();

        summons.forgotten(friend, clock.instant());
        millis.addAndGet(30_000);
        summons.keep();

        assertThat(saved(rex)).isEqualTo(new Individual.Lived(4, CreatureMemory.EMPTY));
    }

    @Test
    void aRecordWhoseKindIsGoneCanStillBeReleased() {
        var kind = summons.register("test", 0, new Summon("elk", "Elk", "Elk", java.util.Optional.empty(), 1));
        summons.joined(ANA);
        summons.give(ANA, "elk");
        Individual bo = summons.name(ANA, "elk", "Bo").value();
        kind.close();

        assertThat(summons.release(ANA, bo.id()).isSuccess()).isTrue();
        assertThat(files).doesNotContainKey(bo.id());
    }

    @Test
    void aReleasedRecordIsNotWrittenBack() {
        own(1);
        Individual rex = named("Rex");
        UUID body = out(rex);
        summons.lives(body, new Individual.Lived(4, knows(0.1)));
        summons.release(ANA, rex.id());
        summons.remembers(body, knows(0.2));
        summons.keep();

        assertThat(files).isEmpty();
    }

    @Test
    void whatIsLearntWhileANameIsSavedIsNotLost() {
        own(1);
        Individual rex = named("Rex");
        UUID body = out(rex);
        summons.lives(body, new Individual.Lived(4, knows(0.1)));
        CreatureMemory later = knows(0.2);
        duringSave = () -> summons.remembers(body, later);
        summons.rename(ANA, rex.id(), "Max");

        assertThat(summons.find(rex.id()).orElseThrow().lived().memory()).isEqualTo(later);
    }

    @Test
    void aPlayerToldToBeForgottenIsForgottenByRecordsWithoutABody() {
        own(1);
        Individual rex = named("Rex");
        UUID body = out(rex);
        summons.lives(body, new Individual.Lived(4, knows(0.1)));
        summons.sendAway(ANA, rex.id());
        millis.addAndGet(1000);
        summons.forgotten(friend, clock.instant());
        summons.keep();

        assertThat(saved(rex).memory().rows()).isEmpty();
    }

    @Test
    void stoppingWritesEverythingAndGivesUpOnADiskThatHangs() throws InterruptedException {
        own(1);
        Individual rex = named("Rex");
        UUID body = out(rex);
        summons.lives(body, new Individual.Lived(4, knows(0.1)));
        summons.keep();
        CreatureMemory later = knows(0.2);
        summons.remembers(body, later);
        assertThat(summons.flush(Duration.ofSeconds(5))).isTrue();
        assertThat(saved(rex).memory()).isEqualTo(later);

        var hung = new CountDownLatch(1);
        var disk = Executors.newSingleThreadExecutor();
        summons.keepOn(disk);
        duringSave = () -> waitFor(hung);
        summons.remembers(body, knows(0.3));
        try {
            Assertions.assertTimeoutPreemptively(
                    Duration.ofSeconds(10),
                    () -> assertThat(summons.flush(Duration.ofMillis(100))).isFalse());
        } finally {
            hung.countDown();
            disk.shutdown();
            disk.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void aWriteUnderWayDoesNotBringAReleasedRecordBack() throws InterruptedException {
        own(1);
        Individual rex = named("Rex");
        UUID body = out(rex);
        summons.lives(body, new Individual.Lived(4, knows(0.1)));
        var writing = new CountDownLatch(1);
        var go = new CountDownLatch(1);
        var disk = Executors.newSingleThreadExecutor();
        summons.keepOn(disk);
        duringSave = () -> {
            writing.countDown();
            waitFor(go);
        };
        summons.keep();
        waitFor(writing);
        Thread release = new Thread(() -> summons.release(ANA, rex.id()));
        release.start();
        release.join(200);
        go.countDown();
        release.join();
        disk.shutdown();
        disk.awaitTermination(5, TimeUnit.SECONDS);

        assertThat(files).isEmpty();
    }

    private static void waitFor(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private final class World implements Summoner {
        @Override
        public boolean spawn(PlayerId owner, Call call, BooleanSupplier wanted) {
            Locks.note(underLock, "spawn");
            during.run();
            if (!room || !wanted.getAsBoolean()) {
                return false;
            }
            spawned.add(call);
            bodies.add(owner, call, "home", call.body(), call.body());
            return true;
        }

        @Override
        public int active(PlayerId owner, String summonId) {
            return bodies.active(owner, summonId);
        }

        @Override
        public List<Out> out(PlayerId owner, String summonId) {
            return bodies.out(owner, summonId);
        }

        @Override
        public void dismiss(PlayerId owner, UUID body) {
            Locks.note(underLock, "dismiss");
            bodies.dismiss(owner, body);
        }

        @Override
        public void dismiss(PlayerId owner) {
            bodies.dismiss(owner);
        }
    }

    private final IndividualStore store = new IndividualStore() {
        @Override
        public List<Individual> load() {
            return List.copyOf(files.values());
        }

        @Override
        public Map<UUID, IndividualStore.Owner> broken() {
            return damaged;
        }

        @Override
        public boolean save(Individual individual) {
            duringSave.run();
            if (disk) {
                files.put(individual.id(), individual);
            }
            return disk;
        }

        @Override
        public boolean delete(UUID id) {
            if (disk) {
                files.remove(id);
            }
            return disk;
        }
    };

    @BeforeEach
    void start() {
        summons = new SummonService(
                TestTables.fresh(),
                new World(),
                new StateStore<Summon.State>() {
                    @Override
                    public Summon.State load(PlayerId player) {
                        duringLoad.run();
                        loads++;
                        return states.getOrDefault(player, Summon.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Summon.State state) {
                        states.put(player, state);
                    }

                    @Override
                    public boolean trySave(PlayerId player, Summon.State state) {
                        during.run();
                        if (disk) {
                            save(player, state);
                        }
                        return disk;
                    }
                },
                (player, signal) -> {},
                clock);
        summons.records(store, () -> perPlayer, () -> server, task -> news.execute(task), (message, error) -> {});
        summons.register("test", 0, new Summon("wolf", "Wolf", "Wolf_Black", java.util.Optional.empty(), 3));
        summons.listen(changes::add);
        summons.log(logged::add);
        gearCommands = gearCommands();
    }

    private GearCommands gearCommands() {
        GroupService groups = new GroupService(
                TestTables.fresh(),
                new net.ofatech.helixcore.application.group.MemoryGroupStore(),
                (PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null));
        ContractService contracts = new ContractService(
                TestTables.fresh(), new MemoryContractStore(), groups, clock, (one, other) -> false);
        contracts.rules(new ContractRules() {
            @Override
            public int offerDays() {
                return 7;
            }

            @Override
            public int openAtOnce() {
                return 10;
            }

            @Override
            public boolean items() {
                return true;
            }

            @Override
            public boolean gear() {
                return false;
            }
        });
        ItemMover itemMover = new ItemMover() {
            @Override
            public CompletableFuture<Result<ItemMover.Stack>> inHand(PlayerId player, int most) {
                return CompletableFuture.completedFuture(Result.failure(
                        net.ofatech.controlcore.domain.result.Error.validation("Contract.NothingHeld", "")));
            }

            @Override
            public CompletableFuture<Boolean> take(PlayerId player, ItemMover.Stack exactly, long number) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> save(PlayerId player) {
                return CompletableFuture.completedFuture(true);
            }

            @Override
            public CompletableFuture<Optional<Long>> lastNumber(PlayerId player) {
                return CompletableFuture.completedFuture(Optional.of(0L));
            }
        };
        ItemTransfers transfers = new ItemTransfers(contracts, itemMover, Runnable::run, (message, cause) -> {});
        contracts.movesWith(transfers);
        GearMoves gear = new GearMoves(
                contracts,
                transfers,
                itemMover,
                store,
                groups,
                Runnable::run,
                (message, cause) -> {},
                item -> true,
                id -> false,
                null);
        return new GearCommands(commands(), gear, store, clock, (player, text) -> {});
    }

    private void own(int count) {
        for (int i = 0; i < count; i++) {
            summons.give(ANA, "wolf");
        }
    }

    private Individual wolfOut() {
        own(1);
        Individual one = summons.name(ANA, "wolf", "Rex").value();
        summons.call(ANA, one.id());
        return one;
    }

    @Test
    void oneCreatureTakesAnOrderWhileItIsOut() {
        Individual one = wolfOut();

        assertThat(summons.order(ANA, one.id(), Summon.Stance.STAY).isSuccess()).isTrue();

        assertThat(summons.stance(one.id())).isEqualTo(Summon.Stance.STAY);
        assertThat(summons.stances().ordered()).singleElement().satisfies(given -> {
            assertThat(given.owner()).isEqualTo(ANA);
            assertThat(given.stance()).isEqualTo(Summon.Stance.STAY);
        });

        summons.sendAway(ANA, one.id());
        assertThat(summons.order(ANA, one.id(), Summon.Stance.FOLLOW))
                .extracting(got -> got.isSuccess() ? null : got.error().code())
                .isEqualTo("Individual.NotHere");
        summons.call(ANA, one.id());
        assertThat(summons.stance(one.id())).as("a new body").isEqualTo(Summon.Stance.NONE);
    }

    @Test
    void aBodyThatGoesTakesItsOrderWithIt() {
        Individual one = wolfOut();
        java.util.List<Runnable> ways = java.util.List.of(
                () -> summons.sendAway(ANA, one.id()),
                () -> summons.dismiss(ANA),
                () -> summons.forget(ANA),
                () -> summons.died(summons.find(one.id()).orElseThrow().body()));
        for (int way = 0; way < ways.size(); way++) {
            summons.call(ANA, one.id());
            assertThat(summons.order(ANA, one.id(), Summon.Stance.STAY).isSuccess())
                    .as("way %d", way)
                    .isTrue();

            ways.get(way).run();

            assertThat(summons.stances().ordered()).as("way %d", way).isEmpty();
        }
    }

    @Test
    void nobodyOrdersAnothersCreature() {
        Individual one = wolfOut();

        assertThat(summons.order(BO, one.id(), Summon.Stance.STAY).isSuccess()).isFalse();
        assertThat(summons.stance(one.id())).isEqualTo(Summon.Stance.NONE);
    }

    @Test
    void theCommandTakesAnOrderByItsWordInAnyCase() {
        Individual one = wolfOut();

        assertThat(commands().order(ANA, "Rex", "Stay")).isEqualTo("Rex: stay.");
        assertThat(summons.stance(one.id())).isEqualTo(Summon.Stance.STAY);
        assertThat(commands().order(ANA, "Rex", "sit")).startsWith("The orders are");
        assertThat(summons.stance(one.id())).isEqualTo(Summon.Stance.STAY);
    }

    @Test
    void callingOneAgainCanBeMadeToWait() {
        Individual one = wolfOut();
        summons.sendAway(ANA, one.id());
        assertThat(summons.call(ANA, one.id()).isSuccess()).as("off unless set").isTrue();
        summons.sendAway(ANA, one.id());
        summons.callWait(() -> java.time.Duration.ofSeconds(60));

        millis.addAndGet(59_000);
        assertThat(summons.call(ANA, one.id()))
                .extracting(got -> got.isSuccess() ? null : got.error().code())
                .isEqualTo("Individual.CallWait");
        assertThat(summons.call(ANA, "wolf"))
                .extracting(got -> got.isSuccess() ? null : got.error().code())
                .as("calling the kind calls the same creature")
                .isEqualTo("Individual.CallWait");
        millis.addAndGet(1_000);
        assertThat(summons.call(ANA, one.id()).isSuccess()).isTrue();
    }

    @Test
    void aCallThatFailsStartsNoWait() {
        own(1);
        Individual one = summons.name(ANA, "wolf", "Rex").value();
        summons.sendAway(ANA, one.id());
        summons.callWait(() -> java.time.Duration.ofSeconds(60));
        room = false;
        assertThat(summons.call(ANA, one.id()).isSuccess()).isFalse();
        room = true;

        assertThat(summons.call(ANA, one.id()).isSuccess()).isTrue();
    }

    @Test
    void aNamingThatFailsOrThrowsGivesItsHeldPlaceBack() {
        own(3);
        perPlayer = 1;
        server = 1;
        disk = false;
        assertThat(code(summons.name(ANA, "wolf", "Rex"))).isEqualTo("Individual.NotSaved");
        disk = true;
        duringSave = () -> {
            throw new IllegalStateException("thrown");
        };
        assertThatThrownBy(() -> summons.name(ANA, "wolf", "Rex")).isInstanceOf(IllegalStateException.class);
        duringSave = () -> {};

        assertThat(summons.name(ANA, "wolf", "Rex").isSuccess()).isTrue();
    }

    private Individual named(String name) {
        return summons.name(ANA, "wolf", name).value();
    }

    private void unload(Summoner.Call call) {
        bodies.left(call.body(), call.body(), true);
        millis.addAndGet(60_000);
    }

    private static String code(Result<?> result) {
        return result.error().code();
    }

    @Test
    void aNameStaysOverARestartAndOnEveryBody() {
        own(1);
        Individual rex = named("  Rex ");
        summons.call(ANA, rex.id());
        summons.forget(ANA);
        start();
        summons.call(ANA, rex.id());

        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Rex");
        assertThat(spawned).extracting(Summoner.Call::name).containsExactly("Rex", "Rex");
        assertThat(spawned).extracting(Summoner.Call::body).doesNotHaveDuplicates();
        assertThat(spawned).extracting(Summoner.Call::record).containsOnly(rex.id());
    }

    @Test
    void aNameIsOneShortLineWithoutMarkup() {
        own(1);

        for (String bad : new String[] {"", "   ", "a".repeat(33), "two\nlines", "<b>Rex</b>", "{Rex}", null}) {
            assertThat(code(summons.name(ANA, "wolf", bad))).isEqualTo("Individual.BadName");
        }
        assertThat(summons.name(ANA, "wolf", "Zé d'Água II.").isSuccess()).isTrue();
        assertThat(code(summons.rename(ANA, summons.of(ANA).get(0).id(), "<Rex>")))
                .isEqualTo("Individual.BadName");
    }

    @Test
    void onlyOwnedSummonsCanBeNamed() {
        assertThat(code(summons.name(ANA, "wolf", "Rex"))).isEqualTo("Individual.NoneToName");
        assertThat(code(summons.name(ANA, "cat", "Rex"))).isEqualTo("Summon.Unknown");
        own(1);
        named("Rex");
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.NoneToName");
    }

    @Test
    void twoCallsMakeOneBodyAndAnUnloadedOneIsReplacedNotDoubled() {
        own(1);
        Individual rex = named("Rex");
        summons.call(ANA, rex.id());
        assertThat(code(summons.call(ANA, rex.id()))).isEqualTo("Individual.AlreadyOut");

        unload(spawned.get(0));
        assertThat(summons.call(ANA, rex.id()).isSuccess()).isTrue();
        assertThat(bodies.out(ANA, "wolf")).hasSize(1);
        assertThat(bodies.arrived(spawned.get(0).body(), rex.id(), "home", new Object(), UUID.randomUUID()))
                .isEqualTo(Bodies.Verdict.REMOVE);
    }

    @Test
    void aNamedSummonIsAwayOutOrInAnUnloadedArea() {
        own(1);
        Individual rex = named("Rex");
        assertThat(state(rex)).isEqualTo(IndividualsApi.Whereabouts.State.AWAY);

        summons.call(ANA, rex.id());
        assertThat(state(rex)).isEqualTo(IndividualsApi.Whereabouts.State.HERE);

        unload(spawned.get(0));
        assertThat(state(rex)).isEqualTo(IndividualsApi.Whereabouts.State.UNLOADED);
    }

    private IndividualsApi.Whereabouts.State state(Individual one) {
        return summons.whereabouts(one).state();
    }

    @Test
    void anUnloadedUnnamedOneIsReplacedAndNeverCostsAnOwnedOne() {
        own(1);
        summons.call(ANA, "wolf");
        assertThat(code(summons.call(ANA, "wolf"))).isEqualTo("Summon.NotOwned");

        unload(spawned.get(0));
        assertThat(summons.call(ANA, "wolf").isSuccess()).isTrue();

        assertThat(bodies.out(ANA, "wolf")).hasSize(1);
        assertThat(summons.owned(ANA)).containsEntry("wolf", 1);
    }

    @Test
    void namedOnesKeepTheirPlaceAndCallingTheKindFillsTheRest() {
        own(2);
        Individual rex = named("Rex");

        summons.call(ANA, "wolf");
        summons.call(ANA, "wolf");
        assertThat(code(summons.call(ANA, "wolf"))).isEqualTo("Summon.NotOwned");

        assertThat(spawned).extracting(Summoner.Call::record).containsExactly(null, rex.id());
    }

    @Test
    void namingWhileAllAreOutTakesAnUnnamedBodyBack() {
        own(1);
        summons.call(ANA, "wolf");

        Individual rex = named("Rex");

        assertThat(bodies.out(ANA, "wolf")).isEmpty();
        assertThat(summons.call(ANA, rex.id()).isSuccess()).isTrue();
    }

    @Test
    void nothingIsSpawnedWhenTheRecordCannotBeSaved() {
        own(2);
        Individual rex = named("Rex");
        disk = false;

        assertThat(code(summons.call(ANA, rex.id()))).isEqualTo("Individual.NotSaved");
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.NotSaved");
        assertThat(code(summons.release(ANA, rex.id()))).isEqualTo("Individual.NotSaved");
        assertThat(spawned).isEmpty();
        assertThat(summons.of(ANA)).containsExactly(rex);
    }

    @Test
    void afterAFailedSpawnTheRecordIsAway() {
        own(1);
        Individual rex = named("Rex");
        room = false;

        assertThat(code(summons.call(ANA, rex.id()))).isEqualTo("Summon.CannotSpawn");

        assertThat(files.get(rex.id()).body()).isNull();
        assertThat(bodies.out(ANA, "wolf")).isEmpty();
    }

    @Test
    void onlyTheOwnerChangesARecordAndReleasingKeepsTheSummon() {
        own(1);
        Individual rex = named("Rex");
        summons.call(ANA, rex.id());

        assertThat(code(summons.rename(BO, rex.id(), "Mine"))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.call(BO, rex.id()))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.sendAway(BO, rex.id()))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.release(BO, rex.id()))).isEqualTo("Individual.Unknown");

        assertThat(summons.release(ANA, rex.id()).isSuccess()).isTrue();
        assertThat(files).isEmpty();
        assertThat(bodies.out(ANA, "wolf")).isEmpty();
        assertThat(summons.owned(ANA)).containsEntry("wolf", 1);
    }

    @Test
    void sendingOneAwayLeavesTheOthersOut() {
        own(2);
        Individual rex = named("Rex");
        summons.call(ANA, rex.id());
        summons.call(ANA, "wolf");

        summons.sendAway(ANA, rex.id());

        assertThat(bodies.out(ANA, "wolf")).extracting(Summoner.Out::record).containsExactly((UUID) null);
    }

    @Test
    void anAdminTakesANameAway() {
        own(1);
        Individual rex = named("Rex");

        assertThat(summons.resetName(rex.id()).value().name()).isNull();
        assertThat(files.get(rex.id()).name()).isNull();
        assertThat(summons.all()).extracting(Individual::id).containsExactly(rex.id());
    }

    @Test
    void thereIsALimitPerPlayerAndForTheServer() {
        own(3);
        named("Rex");
        perPlayer = 1;
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.Full");
        perPlayer = 30;
        server = 1;
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.Full");
    }

    @Test
    void aFullServerSaysSoToThePlayerAndOnceInTheLog() {
        own(3);
        named("Rex");
        server = 1;

        Result<Individual> refused = summons.name(ANA, "wolf", "Bo");
        summons.name(ANA, "wolf", "Bo");

        assertThat(refused.error().toString()).contains("refusal.creature_server_full", "limit of");
        assertThat(logged).singleElement().asString().contains("limit of 1 named creatures");

        server = 2;
        named("Bo");
        summons.name(ANA, "wolf", "Cy");
        assertThat(logged).hasSize(2);
    }

    @Test
    void aDamagedAdoptedRecordTakesNoneOfTheOwnedSummons() {
        own(1);
        damaged.put(UUID.randomUUID(), new IndividualStore.Owner(ANA.value(), null, "Boar"));

        assertThat(summons.name(ANA, "wolf", "Rex").isSuccess()).isTrue();
    }

    @Test
    void aRecordIsASummonOrAnAdoptedCreatureNeverBoth() {
        assertThatThrownBy(() -> new Individual(
                        UUID.randomUUID(),
                        ANA.value(),
                        "wolf",
                        null,
                        null,
                        null,
                        "Wolf_Black",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        0,
                        null,
                        null))
                .hasMessageContaining("not both");
    }

    private void damage(PlayerId owner) {
        damaged.put(
                UUID.randomUUID(),
                new IndividualStore.Owner(owner == null ? null : owner.value(), owner == null ? null : "wolf"));
    }

    @Test
    void aDamagedRecordKeepsItsPlaceAmongTheOwnedOnes() {
        own(2);
        damage(ANA);

        named("Rex");
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.NoneToName");
        assertThat(summons.call(ANA, "wolf").isSuccess()).isTrue();
        assertThat(code(summons.call(ANA, "wolf"))).isEqualTo("Summon.NotOwned");
        assertThat(spawned).hasSize(1);
    }

    @Test
    void aDamagedRecordCountsTowardBothLimits() {
        own(3);
        damage(ANA);
        perPlayer = 1;
        assertThat(code(summons.name(ANA, "wolf", "Rex"))).isEqualTo("Individual.Full");
        perPlayer = 30;
        server = 1;
        assertThat(code(summons.name(ANA, "wolf", "Rex"))).isEqualTo("Individual.Full");
    }

    @Test
    void oneWithoutAReadableOwnerCountsForTheServerOnlyAndIsSaidSo() {
        own(1);
        damage(null);
        perPlayer = 1;
        server = 1;
        assertThat(code(summons.name(ANA, "wolf", "Rex"))).isEqualTo("Individual.Full");
        server = 2;

        assertThat(summons.name(ANA, "wolf", "Rex").isSuccess()).isTrue();
        assertThat(summons.damaged()).isEqualTo(new IndividualsApi.Damaged(1, 1));
    }

    @Test
    void aSavedNameThatWouldNotBeAcceptedIsNotShownAndTheRecordStays() {
        Individual edited = new Individual(UUID.randomUUID(), ANA.value(), "wolf", "<b>Rex</b>", null);
        files.put(edited.id(), edited);
        start();

        assertThat(summons.of(ANA))
                .singleElement()
                .satisfies(found -> assertThat(found.name()).isNull());
        assertThat(files.get(edited.id())).isEqualTo(edited);
    }

    @Test
    void aSavedChangeIsNotReportedAsFailedWhenNobodyCanBeTold() {
        own(1);
        news = task -> {
            throw new RejectedExecutionException("shutting down");
        };

        assertThat(summons.name(ANA, "wolf", "Rex").isSuccess()).isTrue();
    }

    @Test
    void aMissingOwnerIsRefusedNotThrown() {
        assertThat(code(summons.name(null, "wolf", "Rex"))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.rename(null, UUID.randomUUID(), "Rex"))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.call(null, UUID.randomUUID()))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.sendAway(null, UUID.randomUUID()))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.release(null, UUID.randomUUID()))).isEqualTo("Individual.Unknown");
        assertThat(summons.of(null)).isEmpty();
    }

    private boolean giftsFail;

    @Test
    void aStepThatFailsWhenTheOwnerLeavesStillForgetsThem() {
        partnerOut();
        everySecond();
        giftsFail = true;

        summons.forget(ANA);

        List<PlayerId> settled = new ArrayList<>();
        summons.tick((player, work) -> settled.add(player));
        assertThat(settled).doesNotContain(ANA);
    }

    @Test
    void oneOwnersFailureDoesNotEndTheRoundForTheOthers() {
        partnerOut();
        summons.joined(BO);
        summons.give(BO, "cat");
        summons.call(BO, "cat");
        List<String> asked = new ArrayList<>();
        duringMana = () -> {
            asked.add("asked");
            throw new IllegalStateException("a mod");
        };

        everySecond();

        assertThat(asked).hasSize(2);

        // In the game each share runs later, on a world thread, where nothing else would catch it.
        List<Runnable> later = new ArrayList<>();
        summons.tick((player, work) -> later.add(work));
        later.forEach(Runnable::run);
        assertThat(asked).hasSize(4);
    }

    @Test
    void nothingIsKeptForSomebodyWhoIsNotOnline() {
        partnerOut();

        summons.give(BO, "cat");
        summons.owned(BO);

        List<PlayerId> settled = new ArrayList<>();
        summons.tick((player, work) -> settled.add(player));
        assertThat(settled).containsExactly(ANA);
    }

    @Test
    void aKillWhoseCaptureFailsCanStillBeUsed() {
        summons.register("test", 0, new Summon("boar", "Boar", "Boar", java.util.Optional.of("Boar"), 1));
        summons.joined(ANA);
        summons.onSignal(ANA, "kill:Boar");
        disk = false;
        assertThat(code(summons.captureRecent(ANA))).isEqualTo("Summon.NotSaved");

        disk = true;

        assertThat(summons.captureRecent(ANA).isSuccess()).isTrue();
    }

    @Test
    void aFailedCaptureNeitherReplacesANewerKillNorBringsOneBackForSomebodyWhoLeft() {
        summons.register("test", 0, new Summon("boar", "Boar", "Boar", java.util.Optional.of("Boar"), 1));
        summons.register("test", 0, new Summon("elk", "Elk", "Elk", java.util.Optional.of("Elk"), 1));
        summons.joined(ANA);
        disk = false;
        summons.onSignal(ANA, "kill:Boar");
        during = () -> summons.onSignal(ANA, "kill:Elk");
        summons.captureRecent(ANA);
        during = () -> {};
        disk = true;

        assertThat(summons.captureRecent(ANA).value().id()).isEqualTo("elk");

        disk = false;
        summons.onSignal(ANA, "kill:Boar");
        during = () -> {
            summons.forget(ANA);
            summons.joined(ANA);
        };
        summons.captureRecent(ANA);
        during = () -> {};
        disk = true;

        assertThat(code(summons.captureRecent(ANA))).isEqualTo("Summon.NothingToCapture");
    }

    // A cat that gives its owner something and costs mana while it is out.
    private void partnerOut() {
        summons.bonds(
                (PowersApi) Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                            if (method.getName().equals("set")) {
                                if (giftsFail) {
                                    throw new IllegalStateException("a mod");
                                }
                                @SuppressWarnings("unchecked")
                                List<Contribution> gives = (List<Contribution>) args[2];
                                if (!gives.isEmpty()) {
                                    duringGift.run();
                                }
                                carried.put((String) args[1], gives);
                            }
                            return null;
                        }),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        duringMana.run();
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return true;
                    }
                },
                (player, title, body) -> {});
        summons.register(
                "test",
                0,
                new Summon("cat", "Cat", "Cat", java.util.Optional.empty(), 1)
                        .withBond(new Summon.Bond(
                                List.of(new Contribution.TraitBonus("spell-power", 0.2)),
                                java.util.Optional.of(new Cost("mana", 2)),
                                24,
                                0)));
        summons.joined(ANA);
        summons.give(ANA, "cat");
        summons.call(ANA, "cat");
    }

    private void everySecond() {
        summons.tick((player, work) -> work.run());
    }

    @Test
    void theWorldsDoNotWaitForEachOtherWhileUpkeepIsAsked() {
        partnerOut();
        duringMana = () -> meanwhile(() -> {
            duringMana = () -> {};
            summons.onSignal(BO, "kill:Wolf_Black");
            summons.of(ANA);
            summons.forget(BO);
        });

        everySecond();

        assertThat(carried.get("partner:cat")).isNotEmpty();
    }

    @Test
    void somebodyWhoLeavesWhileAGiftIsOnItsWayKeepsNothing() {
        partnerOut();
        duringGift = () -> {
            duringGift = () -> {};
            summons.forget(ANA);
        };

        everySecond();

        assertThat(carried.get("partner:cat")).isEmpty();
    }

    @Test
    void aKillHeardAfterSomebodyLeftIsNotKeptForThem() {
        partnerOut();
        summons.register("test", 0, new Summon("wolf", "Wolf", "Wolf", java.util.Optional.of("Wolf_Black"), 2));
        summons.forget(ANA);

        summons.onSignal(ANA, "kill:Wolf_Black");
        summons.joined(ANA);

        assertThat(code(summons.captureRecent(ANA))).isEqualTo("Summon.NothingToCapture");
    }

    @Test
    void leavingTakesTheGiftBack() {
        partnerOut();
        everySecond();

        summons.forget(ANA);
        assertThat(carried.get("partner:cat")).isEmpty();
        carried.clear();
        // Hytale can tell of one leave twice.
        summons.forget(ANA);

        assertThat(carried).isEmpty();
    }

    @Test
    void joiningReadsWhatAPlayerOwnsSoThatNoWorldHasTo() {
        own(2);
        start();
        summons.joined(ANA);
        int read = loads;

        summons.call(ANA, "wolf");

        assertThat(loads).isEqualTo(read);
        assertThat(spawned).hasSize(1);
    }

    @Test
    void whatIsReadAfterAPlayerLeftDoesNotBringThemBack() {
        duringLoad = () -> {
            duringLoad = () -> {};
            summons.forget(ANA);
        };
        summons.joined(ANA);
        int read = loads;

        summons.owned(ANA);

        assertThat(loads).isEqualTo(read + 1);
    }

    @Test
    void whatIsReadWaitsForNoWorld() {
        duringLoad = () -> meanwhile(() -> {
            duringLoad = () -> {};
            summons.of(ANA);
            summons.forget(BO);
        });

        assertThat(summons.give(ANA, "wolf").isSuccess()).isTrue();
    }

    @Test
    void aSummonThatCannotBeSavedIsNotGiven() {
        disk = false;

        assertThat(code(summons.give(ANA, "wolf"))).isEqualTo("Summon.NotSaved");
        assertThat(summons.owned(ANA)).isEmpty();
    }

    @Test
    void aDamagedRecordOfAnUnknownKindCountsAgainstEveryKind() {
        own(2);
        damaged.put(UUID.randomUUID(), new IndividualStore.Owner(ANA.value(), null));

        assertThat(summons.call(ANA, "wolf").isSuccess()).isTrue();
        assertThat(code(summons.call(ANA, "wolf"))).isEqualTo("Summon.NotOwned");
    }

    // What a world thread does while a spawn or a write is under way; it must not have to wait for either.
    private void meanwhile(Runnable work) {
        try {
            CompletableFuture.runAsync(work, task -> new Thread(task).start()).get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("waited for, or failed, on another thread", e);
        }
    }

    private void worldThreadWork() {
        during = () -> {};
        duringSave = () -> {};
        summons.onSignal(ANA, "kill:Wolf_Black");
        summons.tick((player, work) -> work.run());
        summons.of(ANA);
        summons.forget(BO);
    }

    @Test
    void nothingAWorldThreadNeedsWaitsForASpawnOrAWrite() {
        own(2);
        during = () -> meanwhile(this::worldThreadWork);
        assertThat(summons.call(ANA, "wolf").isSuccess()).isTrue();

        duringSave = () -> meanwhile(this::worldThreadWork);
        Individual rex = named("Rex");
        duringSave = () -> meanwhile(this::worldThreadWork);
        assertThat(summons.rename(ANA, rex.id(), "Max").isSuccess()).isTrue();
    }

    @Test
    void asSecondRequestWhileOneRunsIsRefusedAndOneBodyIsMade() {
        own(1);
        Individual rex = named("Rex");
        List<String> refused = new ArrayList<>();
        during = () -> meanwhile(() -> {
            during = () -> {};
            refused.add(code(summons.call(ANA, rex.id())));
            refused.add(code(summons.release(ANA, rex.id())));
            refused.add(code(summons.give(ANA, "wolf")));
        });

        assertThat(summons.call(ANA, rex.id()).isSuccess()).isTrue();

        assertThat(refused).containsOnly("Summon.Busy").hasSize(3);
        assertThat(spawned).hasSize(1);
    }

    @Test
    void anOwnerWhoLeftWhileTheWorldWasSlowGetsNoBody() {
        own(1);
        Individual rex = named("Rex");
        during = () -> summons.forget(ANA);

        assertThat(code(summons.call(ANA, rex.id()))).isEqualTo("Summon.CannotSpawn");

        assertThat(spawned).isEmpty();
        assertThat(files.get(rex.id()).body()).isNull();
    }

    @Test
    void theAllowedNumberIsAskedAgainWhenTheWorldGetsToIt() {
        own(1);
        during = () -> damage(ANA);

        assertThat(code(summons.call(ANA, "wolf"))).isEqualTo("Summon.CannotSpawn");

        assertThat(spawned).isEmpty();
    }

    @Test
    void aModMayActOnWhatItHears() {
        own(1);
        List<Boolean> done = new ArrayList<>();
        summons.listen(change -> {
            if (change.kind() == IndividualsApi.Change.Kind.MADE) {
                done.add(summons.rename(ANA, change.individual().id(), "Max").isSuccess());
            }
        });

        named("Rex");

        assertThat(done).containsExactly(true);
    }

    @Test
    void modsHearWhatChanged() {
        own(1);
        Individual rex = named("Rex");
        summons.rename(ANA, rex.id(), "Max");
        summons.release(ANA, rex.id());

        assertThat(changes)
                .extracting(change -> change.kind() + " " + change.individual().name())
                .containsExactly("MADE Rex", "CHANGED Max", "ENDED Max");
        assertThat(summons.find(rex.id())).isEmpty();
    }

    private final List<String> logged = new ArrayList<>();

    private Clock ticking() {
        return new Clock() {
            @Override
            public java.time.Instant instant() {
                return java.time.Instant.ofEpochMilli(millis.get());
            }

            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }
        };
    }

    private NameCommands commands() {
        return new NameCommands(
                summons,
                (player, text) -> {
                    Locks.note(underLock, "words");
                    return text.format(text.fallbackText());
                },
                logged::add,
                ticking());
    }

    @Test
    void theCommandsNameCallRenameAndSendAway() {
        own(2);
        NameCommands commands = commands();

        assertThat(commands.name(ANA, "wolf", "Rex")).isEqualTo("Your Wolf is called Rex now.");
        assertThat(commands.list(ANA)).isEqualTo("Rex (Wolf), away. Without a name: 1 Wolf.");
        assertThat(commands.call(ANA, "rex")).isEqualTo("Rex is at your side.");
        assertThat(commands.list(ANA)).startsWith("Rex (Wolf), out.");
        assertThat(commands.away(ANA, "Rex")).isEqualTo("Rex is sent away.");
        assertThat(commands.rename(ANA, "Rex", "Bruno")).isEqualTo("Rex is called Bruno now.");
        assertThat(commands.call(ANA, "Rex")).isEqualTo("You have no such creature.");
        Locks.assertNone(underLock);
    }

    @Test
    void anotherPlayersSummonIsNeverFound() {
        own(1);
        Individual rex = named("Rex");
        NameCommands commands = commands();
        String unknown = "You have no such creature.";

        for (String which : new String[] {"Rex", rex.id().toString()}) {
            assertThat(commands.call(BO, which)).isEqualTo(unknown);
            assertThat(commands.away(BO, which)).isEqualTo(unknown);
            assertThat(commands.rename(BO, which, "Mine")).isEqualTo(unknown);
            assertThat(commands.release(BO, which)).isEqualTo(unknown);
        }
        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Rex");
    }

    @Test
    void aSharedNameDoesNothingAndListsTheIds() {
        own(2);
        Individual first = named("Rex");
        Individual second = named("Rex");
        NameCommands commands = commands();
        String a = first.id().toString().substring(0, 8);
        String b = second.id().toString().substring(0, 8);

        assertThat(commands.rename(ANA, "Rex", "Bruno"))
                .isEqualTo("More than one is called Rex. Use an id instead: " + a + ", " + b + ".");
        assertThat(commands.rename(ANA, b, "Bruno")).isEqualTo("Rex is called Bruno now.");
        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Rex", "Bruno");
    }

    @Test
    void releasingTakesTwoUsesAndAsksAgainWhenTheConsequencesChanged() {
        own(1);
        named("Rex");
        NameCommands commands = commands();
        String warning = "Releasing Rex deletes the name and its record for good. You keep the Wolf, without a name.";
        String again = " Use the command again within 30 seconds to do it.";

        assertThat(commands.release(ANA, "Rex")).isEqualTo(warning + again);
        commands.call(ANA, "Rex");
        assertThat(commands.release(ANA, "Rex")).isEqualTo(warning + " Its body goes." + again);
        assertThat(summons.of(ANA)).hasSize(1);
        millis.addAndGet(31_000);
        NameCommands later = commands();
        assertThat(later.release(ANA, "Rex")).endsWith(again);
        assertThat(later.release(ANA, "Rex")).isEqualTo("Rex is released.");
        assertThat(summons.of(ANA)).isEmpty();
        Locks.assertNone(underLock);
    }

    @Test
    void aConfirmationRunsOut() {
        own(1);
        named("Rex");
        AtomicLong now = new AtomicLong();
        NameCommands commands =
                new NameCommands(summons, (player, text) -> text.format(text.fallbackText()), logged::add, new Clock() {
                    @Override
                    public java.time.ZoneId getZone() {
                        return java.time.ZoneOffset.UTC;
                    }

                    @Override
                    public Clock withZone(java.time.ZoneId zone) {
                        return this;
                    }

                    @Override
                    public java.time.Instant instant() {
                        return java.time.Instant.ofEpochSecond(now.get());
                    }
                });

        commands.release(ANA, "Rex");
        now.set(31);
        commands.release(ANA, "Rex");

        assertThat(summons.of(ANA)).hasSize(1);
    }

    @Test
    void anAdminsResetIsLogged() {
        own(1);
        Individual rex = named("Rex");
        PlayerId admin = PlayerId.of(UUID.randomUUID());

        NameCommands commands = commands();
        assertThat(commands.reset(admin, ANA, "Rex")).contains("Rex", "again");
        assertThat(logged).isEmpty();
        assertThat(commands.reset(admin, ANA, "Rex")).isEqualTo("The name Rex is taken away.");

        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly((String) null);
        assertThat(logged).singleElement().asString().contains("Rex", rex.id().toString(), admin.toString());
    }

    @Test
    void aModsResetIsLoggedWithWhoAsked() {
        own(1);
        Individual rex = named("Rex");

        summons.resetName(rex.id());

        assertThat(logged)
                .singleElement()
                .asString()
                .contains("Rex", rex.id().toString(), getClass().getName());
    }

    @Test
    void aResetAsksAgainWhenTheNameChangedOrTheAdminLeft() {
        own(1);
        Individual rex = named("Rex");
        PlayerId admin = PlayerId.of(UUID.randomUUID());
        NameCommands commands = commands();

        commands.reset(admin, ANA, rex.id().toString());
        summons.rename(ANA, rex.id(), "Bruno");
        assertThat(commands.reset(admin, ANA, rex.id().toString())).contains("Bruno", "again");
        commands.forget(admin);
        assertThat(commands.reset(admin, ANA, rex.id().toString())).contains("again");
        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Bruno");
    }

    @Test
    void oneAdminCannotConfirmWhatAnotherAsked() {
        own(1);
        named("Rex");
        NameCommands commands = commands();

        commands.reset(PlayerId.of(UUID.randomUUID()), ANA, "Rex");

        assertThat(commands.reset(PlayerId.of(UUID.randomUUID()), ANA, "Rex")).contains("again");
        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Rex");
    }

    @Test
    void aNameNeedsALetterOrADigit() {
        own(1);
        for (String bad : new String[] {"\u0301\u0301", "...", "- '"}) {
            assertThat(code(summons.name(ANA, "wolf", bad))).as(bad).isEqualTo("Individual.BadName");
        }
        assertThat(summons.name(ANA, "wolf", "7").isSuccess()).isTrue();
    }

    @Test
    void aShortStartOfAnIdMeansNobody() {
        own(1);
        Individual rex = named("Rex");

        assertThat(commands().call(ANA, rex.id().toString().substring(0, 7))).isEqualTo("You have no such creature.");
    }

    @Test
    void aNameThatIsAlsoTheStartOfAnotherIdActsOnNeither() {
        own(2);
        Individual rex = named("Rex");
        String start = rex.id().toString().substring(0, 8);
        Individual other = named(start);

        assertThat(commands().call(ANA, start))
                .contains("More than one", start, other.id().toString().substring(0, 8));
        assertThat(spawned).isEmpty();
    }

    @Test
    void whatWasAskedAboutOneCreatureConfirmsNoOtherAndNobodyElse() {
        own(2);
        Individual first = named("Rex");
        Individual second = named("Rex");
        summons.give(BO, "wolf");
        summons.name(BO, "wolf", "Rex");
        NameCommands commands = commands();

        commands.release(ANA, first.id().toString());
        assertThat(commands.release(ANA, second.id().toString())).contains("again");
        assertThat(commands.release(BO, "Rex")).contains("again");

        assertThat(summons.of(ANA)).hasSize(2);
        assertThat(summons.of(BO)).hasSize(1);
    }

    @Test
    void theAdminHubShowsSomeNamesSaysHowManyMoreAndSearches() {
        for (int i = 10; i < 35; i++) {
            PlayerId owner = PlayerId.of(UUID.randomUUID());
            summons.give(owner, "wolf");
            summons.name(owner, "wolf", "Wolf" + i);
        }
        HubSession admin = adminHub(PlayerId.of(UUID.randomUUID()), () -> true);

        var cards = admin.view().page().cards();
        assertThat(cards.stream().filter(card -> card.action().startsWith("named-reset|")))
                .hasSize(20);
        assertThat(cards).extracting(HubSession.Card::body).anyMatch(body -> body.startsWith("5 more"));

        HubSession.View found = admin.act("named-search", "wolf3");
        found = admin.told(found.work().get());
        assertThat(found.page().cards().stream().filter(card -> card.action().startsWith("named-reset|")))
                .extracting(HubSession.Card::title)
                .containsExactly("Wolf30", "Wolf31", "Wolf32", "Wolf33", "Wolf34");
        found = admin.told(admin.act("named-search", "ana").work().get());
        assertThat(found.page().cards().stream().filter(card -> card.action().startsWith("named-reset|")))
                .hasSize(20);
    }

    private HubSession hub(PlayerId player) {
        return new HubSession(player, List.of(HubTabs.summons(summons, commands(), gearCommands)));
    }

    private static HubSession.Card card(HubSession.View view, String action) {
        return view.page().cards().stream()
                .filter(card -> card.action().startsWith(action))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "no card " + action + " in " + view.page().cards()));
    }

    @Test
    void theHubNamesFromATextFieldOffThePageThread() {
        own(1);
        HubSession hub = hub(ANA);
        assertThat(card(hub.view(), "named-name|wolf").asksText()).isTrue();

        HubSession.View pressed = hub.act("named-name|wolf", "Rex");

        assertThat(pressed.notice()).isEqualTo("One moment.");
        assertThat(files).isEmpty();
        String said = pressed.work().get();
        assertThat(hub.told(said).notice()).isEqualTo("Your Wolf is called Rex now.");
        assertThat(files.values()).extracting(Individual::name).containsExactly("Rex");
        Locks.assertNone(underLock);
    }

    @Test
    void theHubCallsRenamesAndSendsAway() {
        own(1);
        Individual rex = named("Rex");
        HubSession hub = hub(ANA);

        assertThat(hub.act("named-call|" + rex.id()).work().get()).isEqualTo("Rex is at your side.");
        assertThat(hub.act("named-away|" + rex.id()).work().get()).isEqualTo("Rex is sent away.");
        assertThat(hub.act("named-rename|" + rex.id(), "<b>").work().get()).startsWith("A name has");
        assertThat(hub.act("named-rename|" + rex.id(), "Bruno").work().get()).isEqualTo("Rex is called Bruno now.");
        Locks.assertNone(underLock);
    }

    @Test
    void theHubReleasesOnTheSecondPressAndAsksAgainWhenTheConsequencesChanged() {
        own(1);
        Individual rex = named("Rex");
        HubSession hub = hub(ANA);
        String release = "named-release|" + rex.id();

        assertThat(hub.act(release).work()).isNull();
        summons.call(ANA, rex.id());
        HubSession.View again = hub.act(release);

        assertThat(again.work()).isNull();
        assertThat(card(again, release).body()).endsWith("Its body goes.");
        assertThat(hub.act(release).work().get()).isEqualTo("Rex is released.");
        assertThat(summons.of(ANA)).isEmpty();
    }

    @Test
    void aReleaseThatWouldDoMoreByTheTimeItRunsIsNotDone() {
        own(1);
        Individual rex = named("Rex");
        HubSession hub = hub(ANA);
        String release = "named-release|" + rex.id();
        hub.act(release);
        var work = hub.act(release).work();

        summons.call(ANA, rex.id());

        assertThat(work.get()).endsWith("Its body goes.");
        assertThat(summons.of(ANA)).hasSize(1);
    }

    @Test
    void theHubShowsAndChangesOnlyYourOwn() {
        own(1);
        Individual rex = named("Rex");

        HubSession.View pressed = hub(BO).act("named-release|" + rex.id());

        assertThat(pressed.page().cards()).isEmpty();
        assertThat(pressed.notice()).isEqualTo("That is no longer available.");
        assertThat(pressed.work()).isNull();
    }

    private HubSession adminHub(PlayerId admin, BooleanSupplier allowed) {
        HubSession.Tab plain = new HubSession.Tab() {
            @Override
            public String id() {
                return "admin";
            }

            @Override
            public String name() {
                return "Admin";
            }

            @Override
            public HubSession.Page page(PlayerId player) {
                return new HubSession.Page("Admin", "", "", "", List.of(), List.of());
            }

            @Override
            public String act(PlayerId player, String action) {
                return "";
            }
        };
        return new HubSession(
                admin,
                List.of(HubTabs.namedAdmin(
                        plain, commands(), summons, id -> "Ana", name -> ANA, player -> allowed.getAsBoolean())));
    }

    @Test
    void anAdminTakesANameInTheHubWithTwoPresses() {
        own(1);
        Individual rex = named("Rex");
        AtomicBoolean allowed = new AtomicBoolean(true);
        HubSession hub = adminHub(BO, allowed::get);
        String reset = "named-reset|" + rex.id();

        assertThat(card(hub.view(), reset).body()).isEqualTo("Ana's Wolf: Rex");
        assertThat(hub.act(reset).work()).isNull();
        var work = hub.act(reset).work();
        allowed.set(false);
        assertThat(work.get()).isEqualTo("You may not do that.");
        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Rex");

        allowed.set(true);
        hub.act(reset);
        var late = hub.act(reset).work();
        summons.rename(ANA, rex.id(), "Bruno");
        assertThat(late.get()).isEqualTo("The name changed meanwhile. Look again.");
        hub.act(reset);
        assertThat(hub.act(reset).work().get()).isEqualTo("The name Bruno is taken away.");
        assertThat(logged).hasSize(1);
        Locks.assertNone(underLock);
    }

    @Test
    void theButtonsOfAKindRunOffThePageThreadToo() {
        own(1);
        named("Rex");
        HubSession hub = hub(ANA);

        var call = hub.act("summon|wolf").work();
        assertThat(spawned).isEmpty();
        assertThat(call.get()).isEqualTo("Wolf is at your side.");
        var dismiss = hub.act("summon-none").work();
        assertThat(bodies.out(ANA, "wolf")).isNotEmpty();
        assertThat(dismiss.get()).isEqualTo("Your summons are gone.");
        assertThat(bodies.out(ANA, "wolf")).isEmpty();
    }

    @Test
    void aSecondPressWhileOneRunsIsToldItIsBusy() {
        own(3);
        HubSession hub = hub(ANA);

        var first = hub.act("named-name|wolf", "Rex").work();
        var second = hub.act("named-name|wolf", "Bruno").work();

        assertThat(second.get()).isEqualTo("Your summons are busy. Try again.");
        assertThat(first.get()).isEqualTo("Your Wolf is called Rex now.");
        assertThat(summons.of(ANA)).hasSize(1);
        assertThat(hub.act("named-name|wolf", "Bruno").work().get()).isEqualTo("Your Wolf is called Bruno now.");
    }

    @Test
    void busyEndsAfterAnErrorAndWhenThePlayerLeaves() {
        NameCommands names =
                new NameCommands(summons, (player, text) -> text.fallback(), line -> {}, java.time.Clock.systemUTC());
        var failing = names.once(ANA, () -> {
            throw new IllegalStateException("broke");
        });
        org.assertj.core.api.Assertions.assertThatThrownBy(failing::get).hasMessage("broke");

        var left = names.once(ANA, () -> "first");
        assertThat(names.once(ANA, () -> "second").get()).isNotEqualTo("second");
        assertThat(names.once(BO, () -> "other").get()).isEqualTo("other");
        names.forget(ANA);
        var after = names.once(ANA, () -> "third");

        // The press from before leaving ends, and takes nothing from the one made since.
        assertThat(left.get()).isEqualTo("first");
        assertThat(names.once(ANA, () -> "fourth").get()).isNotEqualTo("fourth");
        assertThat(after.get()).isEqualTo("third");
    }

    @Test
    void theAdminsResetIsAlsoOnePressAtATime() {
        own(1);
        Individual rex = named("Rex");
        HubSession hub = adminHub(BO, () -> true);
        String reset = "named-reset|" + rex.id();
        hub.act(reset);
        var first = hub.act(reset).work();

        hub.act(reset);
        var second = hub.act(reset).work();

        assertThat(second.get()).isEqualTo("Your summons are busy. Try again.");
        first.get();
        assertThat(summons.of(ANA)).extracting(Individual::name).containsOnlyNulls();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            ints = {
                0x3164, 0x115F, 0x1160, 0xFFA0, 0x034F, 0x17B4, 0x17B5, 0x180B, 0x180D, 0x180F, 0xFE00, 0xFE0F, 0xE0100
            })
    void aNameWithSomethingNobodyCanSeeIsRefused(int unseen) {
        assertThat(Individual.clean("Re" + Character.toString(unseen) + "x")).isEmpty();
        assertThat(Individual.clean(Character.toString(unseen))).isEmpty();
    }

    @Test
    void aNameInSingleQuotesIsTriedAsTypedFirst() {
        own(2);
        Individual rex = named("Rex");
        Individual quoted = named("'Rex'");
        NameCommands commands = commands();

        assertThat(commands.away(ANA, "'Rex'")).isEqualTo("'Rex' is sent away.");
        commands.releaseShown(ANA, quoted.id().toString(), commands.warning(ANA, quoted));
        assertThat(commands.away(ANA, "'Rex'")).isEqualTo("Rex is sent away.");
        assertThat(summons.of(ANA)).containsExactly(rex);
    }

    // The words are looked up between the check and the change: there the owner renames.
    private NameCommands renamingAt(String key, UUID id) {
        boolean[] renamed = {false};
        return new NameCommands(
                summons,
                (player, text) -> {
                    String said = text.format(text.fallbackText());
                    if (text.key().equals(java.util.Optional.of(key)) && armed && !renamed[0]) {
                        renamed[0] = true;
                        summons.rename(ANA, id, "Bruno");
                    }
                    return said;
                },
                line -> {},
                Clock.systemUTC());
    }

    private boolean armed;

    @Test
    void aRenameBetweenTheAdminsCheckAndTheResetKeepsTheNewName() {
        own(1);
        Individual rex = named("Rex");
        NameCommands commands = renamingAt("helixcore.creature.reset_warning", rex.id());
        commands.reset(BO, ANA, "Rex");
        armed = true;

        assertThat(commands.reset(BO, ANA, "Rex")).contains("changed");
        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Bruno");
    }

    @Test
    void aRenameBetweenTheCheckAndTheReleaseKeepsTheCreature() {
        own(1);
        Individual rex = named("Rex");
        NameCommands commands = renamingAt("helixcore.creature.release_warning", rex.id());
        commands.release(ANA, "Rex");
        armed = true;

        assertThat(commands.release(ANA, "Rex")).contains("Bruno");
        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Bruno");
    }

    @Test
    void aConfirmationLastsThirtySeconds() {
        own(1);
        named("Rex");
        NameCommands commands = commands();

        commands.release(ANA, "Rex");
        millis.addAndGet(31_000);
        assertThat(commands.release(ANA, "Rex")).contains("again");
        assertThat(summons.of(ANA)).hasSize(1);
        millis.addAndGet(30_000);
        assertThat(commands.release(ANA, "Rex")).isEqualTo("Rex is released.");
    }

    @Test
    void theAdminHubReadsAllTheNamesOncePerPress() {
        for (int i = 0; i < 5000; i++) {
            PlayerId owner = PlayerId.of(new UUID(7, i));
            summons.give(owner, "wolf");
            summons.name(owner, "wolf", "Wolf" + i);
        }
        assertThat(summons.all()).hasSize(5000);
        // The rights are asked once for each time the names are read.
        int[] reads = {0};
        HubSession admin = adminHub(BO, () -> ++reads[0] > 0);
        String reset = admin.view().page().cards().stream()
                .map(HubSession.Card::action)
                .filter(action -> action.startsWith("named-reset|"))
                .findFirst()
                .orElseThrow();

        for (String press : List.of(reset, reset, "named-search")) {
            reads[0] = 0;
            admin.act(press, "wolf1");
            assertThat(reads[0]).as(press).isEqualTo(1);
        }
    }

    @Test
    void sendingAllAwaySaysWhetherAnyWasOut() {
        own(1);
        assertThat(summons.sendAway(ANA)).isFalse();
        assertThat(summons.call(ANA, "wolf").isSuccess()).isTrue();
        assertThat(summons.sendAway(ANA)).isTrue();
        assertThat(summons.sendAway(ANA)).isFalse();
    }

    @Test
    void aKindThatWandersOffIsRefusedAsASummonAndTheLogSaysWhy() {
        summons.register("pack", 0, new Summon("shaman", "Shaman", "Wolf_Trork_Shaman", java.util.Optional.empty(), 1));

        assertThat(summons.give(ANA, "shaman").isSuccess()).isFalse();
        assertThat(logged)
                .anySatisfy(line -> assertThat(line).contains("shaman", "Wolf_Trork_Shaman", "wanders off by itself"));
    }
}
