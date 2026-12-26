package net.ofatech.helixcore.application.rival;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.RivalsApi.What;
import net.ofatech.helixcore.application.Locks;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.creature.EncounterService;
import net.ofatech.helixcore.application.rival.RivalService.Blow;
import net.ofatech.helixcore.application.rival.RivalService.Stance;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.rival.Killer;
import net.ofatech.helixcore.domain.model.rival.Owed;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import net.ofatech.helixcore.domain.model.rival.RivalChoice;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import net.ofatech.helixcore.domain.ports.RivalFacts;
import net.ofatech.helixcore.domain.ports.RivalStore;
import net.ofatech.helixcore.domain.ports.RivalWorld;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A rival returning, and how each fight with it can end. */
class RivalVisitTest {

    private static final Instant START = Instant.parse("2026-12-24T12:00:00Z");
    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));
    private static final UUID GRAK = new UUID(1, 1);
    private static final List<Action> PRIZE = List.of(new Action.Xp(50));

    private Instant now = START;
    private List<Rival> file = new ArrayList<>();
    private boolean saving = true;
    private final Map<PlayerId, RivalChoice> choices = new HashMap<>();
    private final Set<PlayerId> offline = new HashSet<>();
    private final Set<PlayerId> fighting = new HashSet<>();
    private final Set<PlayerId> home = new HashSet<>();
    private final Set<PlayerId> dueling = new HashSet<>();
    private final Set<PlayerId> unreachable = new HashSet<>();
    private final Set<PlayerId> sheltered = new HashSet<>();
    private boolean on = true;
    private boolean room = true;
    private boolean failsOnceThere;
    private double roll = 0.05;
    private final List<String> told = new ArrayList<>();
    private List<Owed> debts = List.of();
    private boolean gone;
    private boolean throwing;
    private final List<String> errors = new ArrayList<>();
    private final List<PlayerId> paid = new ArrayList<>();
    private final List<String> tooSoon = new ArrayList<>();
    private final Map<UUID, String> bodies = new HashMap<>();
    private final List<State> savedOnArrival = new ArrayList<>();
    private final List<What> changes = new ArrayList<>();
    private final List<Map<String, String>> looks = new ArrayList<>();
    private final Set<UUID> loaded = new HashSet<>();
    private final Set<UUID> members = new HashSet<>();
    private RivalService rivals;
    private final List<String> locked = new ArrayList<>();
    private Runnable meanwhile = () -> {};

    @BeforeEach
    void start() {
        file = List.of(away(GRAK, ANA, 0));
        rivals = service();
    }

    private Rival away(UUID id, PlayerId player, int escapes) {
        return new Rival(
                id,
                player,
                "Example_Role",
                "Grak",
                7,
                List.of(),
                0,
                escapes,
                START.minus(Duration.ofHours(20)),
                false,
                new State.Away());
    }

    private RivalService service() {
        RivalService made = new RivalService(
                TestTables.fresh(),
                new RivalStore() {
                    @Override
                    public Collection<Rival> load() {
                        return file;
                    }

                    @Override
                    public List<Owed> owed() {
                        return debts;
                    }

                    @Override
                    public boolean save(Collection<Rival> all, Collection<Owed> owed) {
                        if (saving) {
                            file = List.copyOf(all);
                            debts = List.copyOf(owed);
                        }
                        return saving;
                    }
                },
                new StateStore<>() {
                    @Override
                    public RivalChoice load(PlayerId player) {
                        return choices.getOrDefault(player, RivalChoice.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, RivalChoice choice) {
                        choices.put(player, choice);
                    }
                },
                new RivalFacts() {
                    @Override
                    public int level(PlayerId player) {
                        Locks.note(locked, "level");
                        return 9;
                    }

                    @Override
                    public boolean dueling(PlayerId player) {
                        Locks.note(locked, "dueling");
                        return dueling.contains(player);
                    }

                    @Override
                    public boolean online(PlayerId player) {
                        return !offline.contains(player);
                    }

                    @Override
                    public boolean fighting(PlayerId player) {
                        return fighting.contains(player);
                    }

                    @Override
                    public boolean member(UUID creature) {
                        return members.contains(creature);
                    }

                    @Override
                    public boolean nearHome(PlayerId player) {
                        return home.contains(player);
                    }
                },
                (player, prize) -> {
                    if (wired != null) {
                        return wired.test(player, prize);
                    }
                    Locks.note(locked, "reward");
                    assertThat(prize.actions()).isEqualTo(PRIZE);
                    tooSoon.add(prize.tooSoon().fallbackText());
                    paid.add(player);
                    if (throwing) {
                        throw new IllegalStateException("broken");
                    }
                    return !gone;
                },
                () -> on,
                (player, line) -> {
                    Locks.note(locked, "notice");
                    told.add(line.fallbackText());
                },
                (message, cause) -> errors.add(message),
                new RandomGenerator() {
                    @Override
                    public long nextLong() {
                        return 0;
                    }

                    @Override
                    public double nextDouble() {
                        return roll;
                    }
                },
                new Clock() {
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
                });
        made.world(new RivalWorld() {
            @Override
            public boolean reachable(PlayerId player) {
                return !unreachable.contains(player);
            }

            @Override
            public boolean sheltered(PlayerId player) {
                Locks.note(locked, "sheltered");
                return sheltered.contains(player);
            }

            @Override
            public boolean appear(Rival rival, UUID body, String name, Map<String, String> look) {
                Locks.note(locked, "appear");
                meanwhile.run();
                file.stream()
                        .filter(saved -> saved.id().equals(rival.id()))
                        .forEach(saved -> savedOnArrival.add(saved.state()));
                if (room) {
                    bodies.put(body, name);
                    looks.add(look);
                }
                if (failsOnceThere) {
                    throw new IllegalStateException("no target");
                }
                return room;
            }

            @Override
            public CompletableFuture<Boolean> take(UUID creature, Function<Killer, CompletionStage<Boolean>> becomes) {
                if (!loaded.contains(creature)) {
                    return CompletableFuture.completedFuture(false);
                }
                return becomes.apply(killer(creature))
                        .thenApply(became -> became && loaded.remove(creature))
                        .toCompletableFuture();
            }

            @Override
            public void remove(UUID body) {
                bodies.remove(body);
            }
        });
        made.register(
                "mypack",
                0,
                "Example_Role",
                new RivalKind(
                        1, 2, List.of("Grak"), Map.of(), Map.of("Fire", new RivalKind.Art("Face", "Burn")), PRIZE));
        made.onChange(change -> {
            Locks.note(locked, "listener");
            changes.add(change.what());
        });
        return made;
    }

    private void tick() {
        rivals.tick((player, work) -> work.run());
    }

    private void pass(Duration time) {
        now = now.plus(time);
        tick();
    }

    private Rival grak() {
        return rivals.all().stream()
                .filter(rival -> rival.id().equals(GRAK))
                .findFirst()
                .orElseThrow();
    }

    private UUID arrived() {
        tick();
        pass(Duration.ofSeconds(60));
        return ((State.Out) grak().state()).body();
    }

    private static Killer killer(UUID body) {
        return new Killer(body, "Example_Role", 9, false, false, false, false);
    }

    private Blow hit(UUID body, PlayerId by, boolean deadly) {
        return rivals.hurt(body, Optional.of(by), "Fire", 5, deadly);
    }

    private final List<Runnable> disk = new ArrayList<>();
    private final List<Runnable> news = new ArrayList<>();

    private void queuedWriter() {
        rivals.writeOn(disk::add, Duration.ofHours(1), news::add);
    }

    @Test
    void aRewardTooSoonAfterAnotherIsToldAndItsDebtGone() {
        List<String> ran = new ArrayList<>();
        Map<PlayerId, EncounterReward.State> claims = new HashMap<>();
        claims.put(ANA, new EncounterReward.State(Map.of("rival:defeated", START.toEpochMilli())));
        List<String> notices = new ArrayList<>();
        wired = RivalService.paidBy(
                new EncounterService(
                        TestTables.fresh(),
                        new StateStore<>() {
                            @Override
                            public EncounterReward.State load(PlayerId player) {
                                return claims.getOrDefault(player, EncounterReward.State.EMPTY);
                            }

                            @Override
                            public void save(PlayerId player, EncounterReward.State state) {
                                claims.put(player, state);
                            }
                        },
                        player -> true,
                        (player, signal) -> ran.add(signal),
                        (player, actions) -> ran.add("actions"),
                        Clock.fixed(START.plusSeconds(3600), ZoneOffset.UTC),
                        (message, cause) -> errors.add(message)),
                (player, line) -> notices.add(line.fallbackText()));
        beaten();

        tick();

        assertThat(notices).singleElement().asString().contains("20 hours");
        assertThat(ran).isEmpty();
        assertThat(debts).isEmpty();
        assertThat(errors).isEmpty();
    }

    @Test
    void theFinalDefeatFiresItsSignalAndRunsItsActions() {
        List<String> ran = new ArrayList<>();
        Map<PlayerId, EncounterReward.State> claims = new HashMap<>();
        List<String> notices = new ArrayList<>();
        wired = RivalService.paidBy(
                new EncounterService(
                        TestTables.fresh(),
                        new StateStore<>() {
                            @Override
                            public EncounterReward.State load(PlayerId player) {
                                return claims.getOrDefault(player, EncounterReward.State.EMPTY);
                            }

                            @Override
                            public void save(PlayerId player, EncounterReward.State state) {
                                claims.put(player, state);
                            }
                        },
                        player -> true,
                        (player, signal) -> ran.add(signal),
                        (player, actions) -> ran.add("actions"),
                        Clock.fixed(START.plusSeconds(3600), ZoneOffset.UTC),
                        (message, cause) -> errors.add(message)),
                (player, line) -> notices.add(line.fallbackText()));
        beaten();

        tick();

        assertThat(ran).containsExactly("rival:defeated", "actions");
        assertThat(notices).isEmpty();
        assertThat(debts).isEmpty();
    }

    @Test
    void aRemovalTheDiskRefusesIsKeptAndPaidOnceItWorks() throws InterruptedException {
        beaten();
        rivals.writeOn(disk::add, Duration.ofMillis(5), news::add);
        saving = false;
        tickQueued();
        written();
        drain(worldWork);
        assertThat(paid).as("its removal is not on disk").isEmpty();

        saving = true;
        for (int turn = 0; turn < 100 && paid.isEmpty(); turn++) {
            Thread.sleep(10);
            written();
            tickQueued();
            written();
            drain(worldWork);
        }

        assertThat(paid).containsExactly(ANA);
        assertThat(debts).isEmpty();
    }

    private java.util.function.BiPredicate<PlayerId, net.ofatech.helixcore.application.rival.RivalService.Prize> wired;

    private static void drain(List<Runnable> queue) {
        while (!queue.isEmpty()) {
            queue.remove(0).run();
        }
    }

    private void written() {
        drain(disk);
        drain(news);
    }

    @Test
    void theBodyAppearsOnlyOnceItsRecordIsOnDisk() {
        tick();
        queuedWriter();
        pass(Duration.ofSeconds(60));

        assertThat(bodies).as("not on disk yet").isEmpty();
        written();
        assertThat(bodies).hasSize(1);
        assertThat(savedOnArrival).containsExactly(grak().state());
    }

    @Test
    void aWriteThatFailsBringsNoBodyAndSaysSoOnce() {
        tick();
        queuedWriter();
        told.clear();
        saving = false;
        pass(Duration.ofSeconds(60));
        written();

        assertThat(bodies).isEmpty();
        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(told).containsExactly("Grak lost your trail.");
    }

    @Test
    void whatChangedWhileTheRecordWasWrittenKeepsTheBodyAway() {
        tick();
        queuedWriter();
        pass(Duration.ofSeconds(60));
        fighting.add(ANA);
        written();

        assertThat(bodies).isEmpty();
        assertThat(grak().state()).isEqualTo(new State.Away());
    }

    @Test
    void theKillerIsTakenOutOnlyOnceItsRivalIsOnDisk() {
        queuedWriter();
        UUID wolf = new UUID(5, 5);
        loaded.add(wolf);
        CompletableFuture<Boolean> became = rivals.make(PlayerId.of(wolf), BO);

        assertThat(loaded).as("not on disk yet").containsExactly(wolf);
        assertThat(rivals.make(PlayerId.of(wolf), BO)).as("not a second one").isCompletedWithValue(false);
        written();
        assertThat(became).isCompletedWithValue(true);
        assertThat(loaded).isEmpty();
        assertThat(told).containsExactly("Grak is after you now.");
    }

    @Test
    void aKillerStaysWhenItsRivalCannotBeWritten() {
        queuedWriter();
        saving = false;
        UUID wolf = new UUID(5, 5);
        loaded.add(wolf);
        CompletableFuture<Boolean> became = rivals.make(PlayerId.of(wolf), BO);
        written();

        assertThat(became).isCompletedWithValue(false);
        assertThat(loaded).containsExactly(wolf);
        assertThat(rivals.of(BO)).isEmpty();
        assertThat(told).containsExactly("A rival could not be saved, so none was made.");
    }

    @Test
    void optingOutWhileARivalIsWrittenLeavesTheKillerAlone() {
        queuedWriter();
        UUID wolf = new UUID(5, 5);
        loaded.add(wolf);
        CompletableFuture<Boolean> became = rivals.make(PlayerId.of(wolf), BO);
        rivals.refuse(BO, true);
        written();

        assertThat(became).isCompletedWithValue(false);
        assertThat(loaded).containsExactly(wolf);
        assertThat(rivals.of(BO)).isEmpty();
    }

    @Test
    void itWarnsAMinuteAheadAndThenStandsThere() {
        tick();

        assertThat(grak().state()).isEqualTo(new State.Coming(START.plusSeconds(60)));
        assertThat(told).containsExactly("Grak has found your trail.");
        pass(Duration.ofSeconds(59));
        assertThat(bodies).isEmpty();
        pass(Duration.ofSeconds(1));

        UUID body = ((State.Out) grak().state()).body();
        assertThat(bodies).containsExactly(Map.entry(body, "Grak"));
        assertThat(savedOnArrival).as("saved before it stood there").containsExactly(new State.Out(body, false));
        assertThat(rivals.belongs(GRAK, body)).isTrue();
        assertThat(rivals.level(body)).as("no weaker than its player").hasValue(9);
    }

    @Test
    void itWaitsTwentyHoursAndNeedsLuck() {
        now = START.minusSeconds(1);
        tick();
        assertThat(grak().state()).isEqualTo(new State.Away());

        roll = 0.1;
        pass(Duration.ofSeconds(61));
        assertThat(grak().state()).isEqualTo(new State.Away());
        roll = 0.09;
        pass(Duration.ofSeconds(59));
        assertThat(grak().state()).as("it looks once a minute").isEqualTo(new State.Away());
        pass(Duration.ofSeconds(1));
        assertThat(grak().state()).isInstanceOf(State.Coming.class);
    }

    @Test
    void itDoesNotComeAtABadMoment() {
        for (Set<PlayerId> bad : List.of(offline, fighting, home, dueling, unreachable)) {
            bad.add(ANA);
            pass(Duration.ofSeconds(60));
            assertThat(grak().state()).isEqualTo(new State.Away());
            bad.clear();
        }
        assertThat(told).isEmpty();
    }

    @Test
    void theMomentIsCheckedAgainWhenItArrives() {
        for (Set<PlayerId> bad : List.of(fighting, home, dueling, unreachable)) {
            told.clear();
            tick();
            bad.add(ANA);
            pass(Duration.ofSeconds(60));

            assertThat(bodies).isEmpty();
            assertThat(grak()).isEqualTo(away(GRAK, ANA, 0));
            assertThat(told).containsExactly("Grak has found your trail.", "Grak lost your trail.");
            bad.clear();
            now = now.plusSeconds(60);
        }
    }

    @Test
    void noRivalArrivesWhereItsPlayerIsSheltered() {
        sheltered.add(ANA);
        tick();
        pass(Duration.ofSeconds(60));

        assertThat(grak().state()).isInstanceOf(State.Away.class);
        assertThat(bodies).isEmpty();
    }

    @Test
    void aRivalWhosePlayerReachesShelterLeaves() {
        arrived();
        sheltered.add(ANA);

        tick();

        assertThat(grak().state()).isInstanceOf(State.Away.class);
        assertThat(bodies).isEmpty();
        assertThat(locked).isEmpty();
    }

    @Test
    void optingOutDuringTheWarningCancelsTheVisit() {
        tick();
        assertThat(grak().state()).isInstanceOf(State.Coming.class);
        rivals.refuse(ANA, true);

        assertThat(grak().state()).isEqualTo(new State.Away());
        pass(Duration.ofSeconds(60));
        pass(Duration.ofHours(1));
        assertThat(bodies).isEmpty();
        assertThat(grak()).as("it waits, in case they change their mind").isEqualTo(away(GRAK, ANA, 0));
    }

    @Test
    void loggingOffDuringTheWarningCancelsTheVisitAlsoForOneWhoIsBackInTime() {
        tick();
        assertThat(grak().state()).isInstanceOf(State.Coming.class);
        rivals.left(ANA);
        roll = 1;

        assertThat(grak().state()).isEqualTo(new State.Away());
        pass(Duration.ofSeconds(60));
        assertThat(bodies).isEmpty();
    }

    @Test
    void aWarnedPlayerWhoIsGoneIsNotVisitedEvenIfNobodySaidSo() {
        tick();
        assertThat(grak().state()).isInstanceOf(State.Coming.class);
        offline.add(ANA);
        pass(Duration.ofSeconds(1));

        assertThat(grak().state()).isEqualTo(new State.Away());
    }

    @Test
    void withoutASaveOrAPlaceThereIsNoVisit() {
        tick();
        saving = false;
        pass(Duration.ofSeconds(60));
        assertThat(savedOnArrival).as("it was never put in the world").isEmpty();
        assertThat(grak()).isEqualTo(away(GRAK, ANA, 0));

        saving = true;
        room = false;
        pass(Duration.ofSeconds(60));
        pass(Duration.ofSeconds(60));
        assertThat(savedOnArrival).hasSize(1);
        assertThat(grak()).isEqualTo(away(GRAK, ANA, 0));
        assertThat(file).as("the file does not keep a visit that never was").containsExactly(away(GRAK, ANA, 0));
        assertThat(told).endsWith("Grak lost your trail.");
    }

    @Test
    void aBodyThatIsInTheWorldWhenTheArrivalFailsIsTakenOutAgain() {
        failsOnceThere = true;
        tick();
        pass(Duration.ofSeconds(60));

        assertThat(looks).hasSize(1);
        assertThat(bodies).isEmpty();
        assertThat(grak()).isEqualTo(away(GRAK, ANA, 0));
        assertThat(errors).singleElement().asString().contains("Grak");
    }

    @Test
    void onePlayerHasOneRivalOutAndTheServerTen() {
        List<Rival> many = new ArrayList<>(List.of(away(GRAK, ANA, 0), away(new UUID(1, 2), ANA, 0)));
        for (int i = 0; i < 12; i++) {
            many.add(away(new UUID(2, i), PlayerId.of(new UUID(5, i)), 0));
        }
        file = many;
        rivals = service();
        for (int minute = 0; minute < 3; minute++) {
            tick();
            now = now.plusSeconds(60);
        }

        assertThat(bodies).hasSize(10);
        assertThat(rivals.of(ANA))
                .filteredOn(one -> one.state() instanceof State.Out)
                .hasSizeLessThan(2);
    }

    @Test
    void itLeavesAfterFourMinutesWithoutItsPlayer() {
        UUID body = arrived();
        pass(Duration.ofSeconds(200));
        rivals.struck(body, ANA);
        pass(Duration.ofSeconds(200));
        hit(body, ANA, false);
        pass(Duration.ofSeconds(200));
        hit(body, BO, false);
        rivals.struck(body, BO);
        assertThat(bodies).hasSize(1);

        pass(Duration.ofSeconds(40));
        assertThat(bodies).isEmpty();
        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(grak().lastSeen()).isEqualTo(now);
        assertThat(grak().escapes()).isZero();
    }

    @Test
    void itsPlayerDyingToItIsAWin() {
        UUID body = arrived();

        assertThat(rivals.killed(ANA, killer(body)).join())
                .as("not a second rival")
                .isEmpty();
        assertThat(rivals.all()).hasSize(1);
        assertThat(grak().wins()).isEqualTo(1);
        assertThat(grak().level()).isEqualTo(10);
        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(bodies).isEmpty();
    }

    @Test
    void killingSomeoneElseIsNoWinAndMakesNoSecondRival() {
        UUID body = arrived();

        assertThat(rivals.killed(BO, killer(body)).join()).isEmpty();
        assertThat(rivals.all()).hasSize(1);
        assertThat(rivals.of(BO)).isEmpty();
        assertThat(grak().wins()).isZero();
        assertThat(grak().level()).isEqualTo(9);
        assertThat(grak().state()).as("it stays for its own player").isInstanceOf(State.Out.class);
        assertThat(bodies).hasSize(1);
    }

    @Test
    void itEscapesWithAScarAndPaysNothing() {
        UUID body = arrived();
        rivals.hurt(body, Optional.of(ANA), "Fire", 9, false);

        assertThat(rivals.hurt(body, Optional.of(ANA), "Slashing", 5, true)).isEqualTo(Blow.TURNED);
        assertThat(grak().scars()).containsExactly("Fire");
        assertThat(grak().escapes()).isEqualTo(1);
        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(file).containsExactly(grak());
        assertThat(bodies).isEmpty();
        assertThat(paid).isEmpty();
        assertThat(told).endsWith("Grak the Burned got away and will remember this.");
        assertThat(hit(body, ANA, true)).as("nothing drops while it leaves").isEqualTo(Blow.TURNED);
    }

    @Test
    void aBlowItsPlayerHadNoPartInDecidesNothing() {
        file = List.of(away(GRAK, ANA, 2));
        rivals = service();
        UUID body = arrived();
        rivals.struck(body, ANA);

        assertThat(hit(body, BO, true)).isEqualTo(Blow.TURNED);
        assertThat(grak().scars()).isEmpty();
        assertThat(grak().escapes()).isEqualTo(2);
        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(bodies).isEmpty();
        assertThat(paid).isEmpty();
    }

    private UUID lastVisit() {
        file = List.of(away(GRAK, ANA, 2));
        rivals = service();
        return arrived();
    }

    @Test
    void theLastDefeatPaysItsPlayerAndThoseWhoFoughtOrHealed() {
        UUID body = lastVisit();
        hit(body, ANA, false);
        synchronized (rivals) {
            Thread healing = new Thread(() -> rivals.healed(BO, ANA));
            healing.start();
            try {
                healing.join(200);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            assertThat(healing.isAlive())
                    .as("it waits for whoever changes the visits")
                    .isTrue();
        }
        rivals.healed(BO, ANA);
        rivals.healed(PlayerId.of(new UUID(0, 9)), CY);

        assertThat(rivals.hurt(body, Optional.empty(), "Fall", 50, true))
                .as("its player fought it, so also a fall ends it")
                .isEqualTo(Blow.LAST);
        tick();
        assertThat(paid).containsExactlyInAnyOrder(ANA, BO);
        assertThat(rivals.all()).isEmpty();
        assertThat(file).isEmpty();
        assertThat(told).endsWith("Grak is dead for good.");
    }

    // A creature's blow arrives under its owner's name.
    @Test
    void anOwnerWhoHitsBothThemselvesAndThroughACreatureIsPaidOnce() {
        UUID body = lastVisit();
        hit(body, ANA, false);
        hit(body, BO, false);
        hit(body, BO, false);

        assertThat(rivals.hurt(body, Optional.empty(), "Fall", 50, true)).isEqualTo(Blow.LAST);
        tick();
        assertThat(paid).containsExactlyInAnyOrder(ANA, BO);
    }

    @Test
    void theRivalsOwnPlayerFightingOnlyThroughACreatureCountsAsFighting() {
        UUID body = lastVisit();
        hit(body, ANA, false);

        assertThat(rivals.hurt(body, Optional.empty(), "Fall", 50, true)).isEqualTo(Blow.LAST);
        tick();
        assertThat(paid).containsExactly(ANA);
    }

    @Test
    void theLastDefeatPaysOnceAlsoWhenTheServerRestartsRightAfter() {
        UUID body = lastVisit();
        assertThat(hit(body, ANA, true)).isEqualTo(Blow.LAST);
        hit(body, ANA, true);
        rivals.removed(body);
        tick();
        assertThat(paid).containsExactly(ANA);

        rivals = service();
        assertThat(rivals.all()).isEmpty();
        assertThat(rivals.belongs(GRAK, body)).isFalse();
        hit(body, ANA, true);
        pass(Duration.ofDays(2));
        assertThat(paid).containsExactly(ANA);
    }

    @Test
    void whoeverCannotBePaidYetIsToldThatItIsDeadAndWhy() {
        UUID body = lastVisit();

        hit(body, ANA, true);
        tick();

        assertThat(tooSoon)
                .containsExactly("Grak is dead for good. You had a rival reward less than 20 hours ago, so you get"
                        + " none for this one.");
    }

    @Test
    void aLastDefeatThatCannotBeSavedPaysNothingAndItGoesAway() {
        UUID body = lastVisit();
        saving = false;

        assertThat(hit(body, ANA, true)).isEqualTo(Blow.TURNED);
        assertThat(paid).isEmpty();
        assertThat(errors).hasSize(1);
        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(grak().escapes()).isEqualTo(2);
        assertThat(bodies).isEmpty();

        rivals = service();
        assertThat(grak().state()).as("also after a restart").isEqualTo(new State.Away());
        assertThat(paid).isEmpty();
    }

    @Test
    void theBodyLeavesAtOnceWhenItsPlayerOrAnAdminSaysSo() {
        arrived();
        rivals.refuse(ANA, true);
        assertThat(bodies).as("opted out").isEmpty();
        assertThat(grak().state()).isEqualTo(new State.Away());
        rivals.refuse(ANA, false);

        now = now.plus(Duration.ofHours(20));
        arrived();
        on = false;
        tick();
        assertThat(bodies).as("switched off").isEmpty();
        assertThat(grak().state()).isEqualTo(new State.Away());
        on = true;

        now = now.plus(Duration.ofHours(20));
        arrived();
        assertThat(rivals.end(GRAK)).isTrue();
        assertThat(bodies).as("ended").isEmpty();
        assertThat(rivals.all()).isEmpty();
        assertThat(paid).isEmpty();
        assertThat(rivals.end(GRAK)).isFalse();
    }

    @Test
    void itLeavesWithItsPlayer() {
        arrived();
        rivals.left(ANA);
        var left = grak();
        rivals.left(ANA);

        assertThat(bodies).isEmpty();
        assertThat(grak()).isEqualTo(left);
        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(grak().lastSeen()).isEqualTo(now);
    }

    @Test
    void aBodyTakenAwayByAnythingElseDecidesNothing() {
        UUID body = arrived();
        hit(body, ANA, false);
        rivals.removed(body);

        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(grak().wins() + grak().escapes()).isZero();
        assertThat(rivals.belongs(GRAK, body)).isFalse();
    }

    @Test
    void theRewardWaitsUntilTheRivalsEndIsOnDisk() {
        UUID body = lastVisit();
        queuedWriter();

        assertThat(hit(body, ANA, true)).isEqualTo(Blow.LAST);
        assertThat(paid).as("not on disk yet").isEmpty();
        written();
        tick();
        assertThat(paid).as("its removal is not on disk yet").isEmpty();
        written();

        assertThat(paid).containsExactly(ANA);
    }

    private final List<Runnable> worldWork = new ArrayList<>();

    private void tickQueued() {
        rivals.tick((player, work) -> worldWork.add(work));
    }

    private void beaten() {
        UUID body = lastVisit();
        hit(body, ANA, true);
    }

    @Test
    void whoeverIsOfflineAtTheEndIsPaidWhenNextInAWorld() {
        UUID body = lastVisit();
        rivals.healed(BO, ANA);
        offline.add(BO);
        hit(body, ANA, true);
        tick();
        assertThat(paid).containsExactly(ANA);

        rivals = service();
        offline.remove(BO);
        tick();
        tick();

        assertThat(paid).containsExactly(ANA, BO);
        assertThat(debts).isEmpty();
    }

    @Test
    void whoeverLeavesBeforeAWriteIsDoneIsPaidOnReturn() {
        UUID body = lastVisit();
        queuedWriter();
        hit(body, ANA, true);
        offline.add(ANA);
        rivals.left(ANA);
        written();
        offline.remove(ANA);

        // And once more while the reward's removal is being written.
        tickQueued();
        offline.add(ANA);
        rivals.left(ANA);
        written();
        drain(worldWork);
        assertThat(paid).isEmpty();

        offline.remove(ANA);
        tickQueued();
        written();
        drain(worldWork);
        assertThat(paid).containsExactly(ANA);
    }

    @Test
    void aStopBetweenTheSaveAndThePaymentKeepsTheReward() {
        beaten();
        tickQueued();
        rivals.flush(Duration.ofSeconds(1));
        drain(worldWork);
        assertThat(paid).isEmpty();

        rivals = service();
        tick();

        assertThat(paid).containsExactly(ANA);
    }

    @Test
    void aRewardWhoseRemovalCannotBeSavedIsKeptAndNotPaid() {
        beaten();
        saving = false;
        tick();
        assertThat(paid).isEmpty();
        assertThat(debts).hasSize(1);

        saving = true;
        tick();

        assertThat(paid).containsExactly(ANA);
        assertThat(debts).isEmpty();
    }

    @Test
    void twoJoinsRightAfterEachOtherPayOnce() {
        beaten();
        tickQueued();
        rivals.left(ANA);
        tickQueued();
        rivals.left(ANA);
        rivals.left(ANA);
        tickQueued();
        tickQueued();
        drain(worldWork);
        tick();

        assertThat(paid).containsExactly(ANA);
    }

    @Test
    void aRewardWhoseKindIsNotThereWaitsUntilItIs() {
        debts = List.of(new Owed(GRAK, ANA, "Gone_Role", "Grak"));
        rivals = service();

        tick();
        assertThat(paid).isEmpty();
        assertThat(debts).hasSize(1);

        rivals.register("mypack", 0, "Gone_Role", new RivalKind(0, 2, List.of("Grak"), Map.of(), Map.of(), PRIZE));
        tick();

        assertThat(paid).containsExactly(ANA);
        assertThat(debts).isEmpty();
    }

    @Test
    void onePlayerIsOwedOnceForAKind() {
        debts = List.of(new Owed(new UUID(5, 5), ANA, "Example_Role", "Old"));
        gone = true;
        UUID body = lastVisit();
        offline.add(ANA);

        hit(body, ANA, true);

        assertThat(debts).extracting(Owed::name).containsExactly("Old");
        assertThat(told).anyMatch(line -> line.startsWith("You are already owed a reward for this kind of rival"));
    }

    @Test
    void aPaymentThatThrowsIsLoggedAndNotTriedAgain() {
        beaten();
        throwing = true;
        tick();
        tick();

        assertThat(paid).containsExactly(ANA);
        assertThat(errors).singleElement().asString().contains("Grak", ANA.toString());
        assertThat(debts).isEmpty();
    }

    @Test
    void aPlayerWhoWentOfflineBeforeThePaymentIsStillOwed() {
        beaten();
        gone = true;
        tick();
        assertThat(debts).hasSize(1);

        gone = false;
        tick();
        tick();

        assertThat(paid).as("asked twice, given once").containsExactly(ANA, ANA);
        assertThat(debts).isEmpty();
    }

    @Test
    void aPaymentTheWorldNeverRanIsAskedForAgain() {
        beaten();
        tickQueued();
        worldWork.clear();
        tick();
        assertThat(paid).isEmpty();

        rivals.left(ANA);
        tick();

        assertThat(paid).containsExactly(ANA);
    }

    @Test
    void otherModsHearWhatHappens() {
        rivals.killed(BO, killer(new UUID(7, 7))).join();
        offline.add(BO);
        UUID body = arrived();
        hit(body, ANA, true);
        now = now.plus(Duration.ofHours(20));
        body = arrived();
        rivals.killed(ANA, killer(body)).join();
        rivals.end(GRAK);

        assertThat(changes)
                .containsExactly(
                        What.MADE,
                        What.COMING,
                        What.ARRIVED,
                        What.ESCAPED,
                        What.COMING,
                        What.ARRIVED,
                        What.WON,
                        What.ENDED);
        assertThat(looks).as("the scar shows on the next body").containsExactly(Map.of(), Map.of("Face", "Burn"));
    }

    @Test
    void aListenerThatFailsHarmsNothing() {
        rivals.onChange(change -> {
            throw new NoClassDefFoundError("a mod that is gone");
        });
        tick();

        assertThat(grak().state()).isInstanceOf(State.Coming.class);
        assertThat(errors).hasSize(1);
    }

    @Test
    void sendingSkipsTheWaitAndTheRollButNotTheWarningOrThePlayersChoice() {
        now = START.minus(Duration.ofHours(19));
        roll = 1;
        rivals.refuse(ANA, true);
        assertThat(rivals.refused(ANA)).isTrue();
        assertThat(rivals.send(GRAK)).as("its player wants none").isFalse();
        rivals.refuse(ANA, false);
        on = false;
        assertThat(rivals.send(GRAK)).as("switched off").isFalse();
        on = true;
        offline.add(ANA);
        assertThat(rivals.send(GRAK)).as("nobody to warn").isFalse();
        offline.clear();

        assertThat(rivals.send(GRAK)).isTrue();
        assertThat(rivals.send(GRAK)).as("it is already coming").isFalse();
        assertThat(told).containsExactly("Grak has found your trail.");
        assertThat(bodies).isEmpty();
        pass(Duration.ofSeconds(60));
        assertThat(bodies).hasSize(1);
    }

    @Test
    void aModMakesARivalWithoutTheRollButWithinTheRules() {
        UUID wolf = new UUID(7, 7);
        rivals.register("mypack", 0, "Example_Role", new RivalKind(0, 2, List.of("Grak"), Map.of(), Map.of(), PRIZE));
        assertThat(rivals.make(PlayerId.of(wolf), BO)).as("not loaded").isCompletedWithValue(false);
        loaded.add(wolf);
        rivals.refuse(BO, true);
        assertThat(rivals.make(PlayerId.of(wolf), BO)).as("they want none").isCompletedWithValue(false);
        rivals.refuse(BO, false);
        assertThat(rivals.killed(BO, killer(wolf)).join())
                .as("the roll never succeeds")
                .isEmpty();

        assertThat(rivals.make(PlayerId.of(wolf), BO)).isCompletedWithValue(true);
        assertThat(rivals.of(BO)).singleElement().extracting(Rival::sent).isEqualTo(true);
        assertThat(loaded).isEmpty();
        UUID body = arrived();
        loaded.add(body);
        assertThat(rivals.make(PlayerId.of(body), CY)).as("a rival's own body").isCompletedWithValue(false);
    }

    @Test
    void aCampMemberThatKillsSomeoneDoesNotBecomeTheirRival() {
        UUID wolf = new UUID(7, 7);
        members.add(wolf);
        roll = 0;

        assertThat(rivals.killed(BO, killer(wolf)).join()).isEmpty();
        assertThat(rivals.of(BO)).isEmpty();

        members.clear();
        assertThat(rivals.killed(BO, killer(wolf)).join())
                .as("the same creature, in no camp")
                .isPresent();
    }

    @Test
    void aModCannotMakeARivalOfACampMember() {
        UUID wolf = new UUID(7, 7);
        loaded.add(wolf);
        members.add(wolf);

        assertThat(rivals.make(PlayerId.of(wolf), BO)).isCompletedWithValue(false);
        assertThat(rivals.of(BO)).isEmpty();
        assertThat(loaded).as("its body stays where it is").containsExactly(wolf);

        members.clear();
        assertThat(rivals.make(PlayerId.of(wolf), BO)).isCompletedWithValue(true);
    }

    @Test
    void anExcludedRoleMakesAndSendsNoRivals() {
        Subscription excluded = rivals.exclude("example_role");

        assertThat(rivals.killed(BO, killer(new UUID(7, 7))).join()).isEmpty();
        assertThat(rivals.send(GRAK)).isFalse();
        tick();
        assertThat(grak().state()).isEqualTo(new State.Away());
        excluded.close();
        assertThat(rivals.send(GRAK)).isTrue();
    }

    @Test
    void forgettingAPlayerEndsAllTheirRivals() {
        arrived();
        rivals.forget(ANA);

        assertThat(rivals.all()).isEmpty();
        assertThat(file).isEmpty();
        assertThat(bodies).isEmpty();
    }

    @Test
    void aRoleThatLooksLikeABossOrAPetIsWarnedAboutOnce() {
        rivals.warnAbout(role -> role.contains("boss"));
        assertThat(errors).isEmpty();
        RivalKind kind = new RivalKind(1, 2, List.of("Grak"), Map.of(), Map.of(), PRIZE);
        rivals.exclude("Other_Boss");
        rivals.register("mypack", 0, "other_boss", kind);
        assertThat(errors).as("it is excluded").isEmpty();

        rivals.register("mypack", 0, "my_boss", kind);
        rivals.register("mypack", 0, "my_boss", kind);
        rivals.warnAbout(role -> role.contains("boss"));
        assertThat(errors).singleElement().asString().contains("my_boss").contains("taken out of the world");
    }

    @Test
    void itHuntsItsPlayerAndLeavesOthersAloneUntilTheyHurtIt() {
        UUID body = arrived();

        assertThat(rivals.stance(body, ANA)).isEqualTo(Stance.HUNTS);
        assertThat(rivals.stance(body, BO)).isEqualTo(Stance.IGNORES);
        hit(body, BO, false);
        assertThat(rivals.stance(body, BO)).isEqualTo(Stance.USUAL);
        assertThat(rivals.stance(new UUID(9, 9), ANA)).isEqualTo(Stance.USUAL);
    }

    @Test
    void oneNotMetForThirtyDaysGivesUp() {
        now = START.minus(Duration.ofHours(20)).plus(Duration.ofDays(30));
        roll = 1;
        offline.add(ANA);
        tick();
        assertThat(rivals.all()).as("told only when they are there").hasSize(1);
        offline.clear();
        pass(Duration.ofSeconds(60));

        assertThat(rivals.all()).isEmpty();
        assertThat(file).isEmpty();
        assertThat(told).containsExactly("Grak gave up hunting you.");
    }

    // Adopting asks this: a rival's body is not a wild creature.
    @Test
    void theBodyOfARivalIsKnownWhileItIsOutAndWhileItTurnsIntoOne() {
        file = List.of(away(GRAK, ANA, 2));
        rivals = service();
        UUID body = arrived();
        UUID other = new UUID(5, 5);

        assertThat(rivals.isBody(body)).isTrue();
        assertThat(rivals.isBody(other)).isFalse();
        assertThat(rivals.killed(BO, killer(other)).join()).isPresent();
        assertThat(rivals.isBody(other))
                .as("turned into one, still in the world")
                .isTrue();
    }

    @Test
    void oneCreatureNeverBecomesTwoRivals() {
        rivals = service();
        assertThat(rivals.killed(BO, killer(new UUID(5, 5))).join()).isPresent();

        // Still in the world until its removal runs there.
        assertThat(rivals.killed(ANA, killer(new UUID(5, 5))).join()).isEmpty();
    }

    @Test
    void nothingLeavesTheServiceWithItsLockHeld() {
        file = List.of(away(GRAK, ANA, 2));
        rivals = service();
        UUID body = arrived();
        hit(body, ANA, false);
        hit(body, ANA, true);
        tick();
        rivals.killed(BO, killer(new UUID(5, 5))).join();
        rivals.all().forEach(rival -> rivals.end(rival.id()));

        assertThat(changes).isNotEmpty();
        assertThat(paid).isNotEmpty();
        Locks.assertNone(locked);
    }

    @Test
    void aPlayerWhoLeavesWhileItAppearsLeavesNoBodyBehind() {
        meanwhile = () -> rivals.left(ANA);
        tick();
        pass(Duration.ofSeconds(60));

        assertThat(grak().state()).isEqualTo(new State.Away());
        assertThat(bodies).isEmpty();
        assertThat(changes).doesNotContain(What.ARRIVED);
    }

    @Test
    void nothingAboutAPlayerIsAskedAndNoRoleJudgedUnderTheRivalsLock() {
        rivals.warnAbout(role -> {
            Locks.note(locked, "risky");
            return false;
        });
        rivals.register("demo", 0, "Other_Role", new RivalKind(1, 1, List.of("Morg"), Map.of(), Map.of(), PRIZE));
        rivals.killed(BO, new Killer(UUID.randomUUID(), "Other_Role", 5, false, false, false, false))
                .join();
        rivals.tick((player, work) -> work.run());

        Locks.assertNone(locked);
    }

    @Test
    void savingDoesNotWaitForTheDiskAndARivalsEndIsPaidOnceItIsThere() {
        List<Runnable> disk = new ArrayList<>();
        List<Runnable> then = new ArrayList<>();
        rivals.writeOn(disk::add, Duration.ofHours(1), then::add);

        assertThat(rivals.end(GRAK)).isTrue();

        assertThat(file).hasSize(1);
        assertThat(changes).isEmpty();
        disk.removeFirst().run();
        assertThat(file).isEmpty();
        assertThat(changes).isEmpty();
        then.removeFirst().run();
        assertThat(changes).containsExactly(What.ENDED);
    }

    @Test
    void whileTheDiskRefusesNothingElseIsEnded() {
        List<Runnable> disk = new ArrayList<>();
        List<Runnable> then = new ArrayList<>();
        rivals.writeOn(disk::add, Duration.ofHours(1), then::add);
        saving = false;
        rivals.killed(BO, killer(UUID.randomUUID()));
        disk.removeFirst().run();
        then.forEach(Runnable::run);

        assertThat(rivals.end(GRAK)).isFalse();
        assertThat(rivals.all()).extracting(Rival::id).contains(GRAK);
        assertThat(changes).doesNotContain(What.ENDED);
        saving = true;
        assertThat(rivals.flush(Duration.ZERO)).isFalse();
        disk.removeFirst().run();
        assertThat(rivals.flush(Duration.ZERO)).isTrue();
        assertThat(file).extracting(Rival::id).contains(GRAK);
    }
}
