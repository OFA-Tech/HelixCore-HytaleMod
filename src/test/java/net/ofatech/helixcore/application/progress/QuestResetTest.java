package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Routine;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonPacks;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class QuestResetTest {

    private static final PlayerId ANA = new PlayerId(java.util.UUID.randomUUID());
    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final List<Action> PENALTY = List.of(new Action.Damage(Action.Target.SELF, 0, 5));

    /** A store that can refuse to write, as a damaged or newer save does. */
    private static final class Kept<T> implements StateStore<T> {
        private final Map<PlayerId, T> saved = new HashMap<>();
        private final T empty;
        boolean refuses;

        Kept(T empty) {
            this.empty = empty;
        }

        @Override
        public T load(PlayerId player) {
            return saved.getOrDefault(player, empty);
        }

        @Override
        public void save(PlayerId player, T state) {
            trySave(player, state);
        }

        @Override
        public boolean trySave(PlayerId player, T state) {
            if (!refuses) {
                saved.put(player, state);
            }
            return !refuses;
        }
    }

    private final Kept<SkillTree.State> skills = new Kept<>(SkillTree.State.EMPTY);
    private final Kept<Quest.State> quests = new Kept<>(Quest.State.EMPTY);
    private final Kept<Routine.State> routines = new Kept<>(Routine.State.EMPTY);
    private final List<List<Action>> penalties = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private final boolean[] keeps = {true};
    // A Wednesday, noon in UTC.
    private Instant now = Instant.parse("2026-12-02T12:00:00Z");
    private PowerService powers;
    private ProgressService progress;

    @BeforeEach
    void start() {
        AbilityService abilities = new AbilityService(
                TestTables.fresh(),
                new AbilityStore() {
                    @Override
                    public PlayerAbilities load(PlayerId player) {
                        return PlayerAbilities.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, PlayerAbilities value) {}
                },
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 0;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return true;
                    }
                },
                Clock.systemUTC());
        powers = new PowerService(TestTables.fresh(), abilities, (player, values) -> {});
        powers.register(new Trait("demo:health", Trait.Stacking.ADD, 0));
        join();
    }

    // A new service over the same saves, as after a restart.
    private void join() {
        Clock clock = new Clock() {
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
                return now;
            }
        };
        progress = new ProgressService(TestTables.fresh(), skills, quests, routines, powers, clock);
        progress.register(new Quest(
                "demo:hunt", "Hunt", List.of(new Quest.Task("kill", 2)), 3, List.of(new TraitBonus("demo:health", 5))));
        progress.onPenalty((player, actions) -> penalties.add(actions));
        progress.onClaimedAtReset((player, quest) -> told.add(quest.id()));
        progress.saveable(player -> keeps[0]);
    }

    private void daily() {
        progress.register(Routine.daily("demo:hunt", PENALTY));
    }

    private void comeAndTick() {
        progress.load(ANA);
        progress.tick();
    }

    private void kill(int times) {
        progress.signal(ANA, "kill", times);
    }

    private int count() {
        return progress.quests(ANA).progress().get("demo:hunt").getOrDefault("kill", 0);
    }

    private void at(String when) {
        now = ZonedDateTime.parse(when).toInstant();
        progress.tick();
    }

    @Test
    void whetherProgressIsKeptIsAskedOnlyWhenAQuestIsDueAndOncePerPlayer() {
        progress.register(new Quest(
                "demo:fish",
                "Fish",
                List.of(new Quest.Task("catch", 1)),
                1,
                List.of(new TraitBonus("demo:health", 1))));
        daily();
        progress.register(Routine.daily("demo:fish", PENALTY));
        int[] asked = {0};
        progress.saveable(player -> {
            asked[0]++;
            return true;
        });
        comeAndTick();
        asked[0] = 0;

        at("2026-12-02T13:00:00Z");
        assertThat(asked[0]).as("nothing due").isZero();

        at("2026-12-03T00:00:00Z");
        assertThat(asked[0]).as("two quests due").isEqualTo(1);
        assertThat(penalties).hasSize(2);
    }

    @Test
    void aDailyQuestStartsOverAtTheServersHourInItsZone() {
        daily();
        progress.resetAt(() -> new Routine.Reset(KOLKATA, 4));
        comeAndTick();
        kill(1);

        at("2026-12-03T03:59:59+05:30[Asia/Kolkata]");
        assertThat(count()).isEqualTo(1);

        at("2026-12-03T04:00:00+05:30[Asia/Kolkata]");
        assertThat(count()).isZero();
        assertThat(penalties).containsExactly(PENALTY);
    }

    @Test
    void aWeeklyQuestStartsOverOnMondayAtTheServersHour() {
        progress.register(Routine.weekly("demo:hunt", PENALTY));
        progress.resetAt(() -> new Routine.Reset(KOLKATA, 4));
        comeAndTick();
        kill(1);

        at("2026-12-03T12:00:00+05:30[Asia/Kolkata]");
        at("2026-12-07T03:59:59+05:30[Asia/Kolkata]");
        assertThat(count()).isEqualTo(1);

        at("2026-12-07T04:00:00+05:30[Asia/Kolkata]");
        assertThat(count()).isZero();
        assertThat(penalties).containsExactly(PENALTY);
    }

    @Test
    void aFinishedQuestIsClaimedForThePlayerOnceAndItsGiftStays() {
        daily();
        comeAndTick();
        kill(2);

        at("2026-12-03T00:00:00Z");
        progress.tick();

        assertThat(progress.skills(ANA).points()).isEqualTo(3);
        assertThat(told).containsExactly("demo:hunt");
        assertThat(penalties).isEmpty();
        assertThat(count()).isZero();
        assertThat(progress.quests(ANA).claimed()).isEmpty();
        assertThat(powers.trait(ANA, "demo:health")).isEqualTo(5);
    }

    @Test
    void aQuestClaimedByHandKeepsItsGiftAfterTheResetAndIsNotPaidAgain() {
        daily();
        comeAndTick();
        kill(2);
        assertThat(progress.claim(ANA, "demo:hunt").isSuccess()).isTrue();

        at("2026-12-03T00:00:00Z");

        assertThat(progress.skills(ANA).points()).isEqualTo(3);
        assertThat(told).isEmpty();
        assertThat(powers.trait(ANA, "demo:health")).isEqualTo(5);
    }

    @Test
    void awayForAMonthCostsNoPenaltyAndStillPaysTheFinishedQuest() {
        daily();
        comeAndTick();
        kill(1);
        now = now.plus(Duration.ofDays(30));
        join();
        daily();
        comeAndTick();
        assertThat(penalties).isEmpty();

        kill(2);
        now = now.plus(Duration.ofDays(30));
        join();
        daily();
        comeAndTick();
        progress.tick();

        assertThat(progress.skills(ANA).points()).isEqualTo(3);
        assertThat(told).containsExactly("demo:hunt");
        assertThat(penalties).isEmpty();
    }

    @Test
    void anEveryRoutineAwayPastAWholePeriodCostsNoPenalty() {
        progress.register(new Routine("demo:hunt", Duration.ofHours(1), PENALTY));
        comeAndTick();

        now = now.plus(Duration.ofHours(2));
        progress.tick();

        assertThat(penalties).isEmpty();
    }

    @Test
    void aRepeatableQuestWaitsAfterItsClaimAndIsStartedAgainByThePlayer() {
        progress.register(Routine.repeatable("demo:hunt", Duration.ofHours(1)));
        comeAndTick();
        assertThat(progress.quests(ANA).progress()).isEmpty();
        progress.start(ANA, "demo:hunt");
        kill(2);
        now = now.plus(Duration.ofDays(2));
        progress.tick();
        assertThat(progress.claim(ANA, "demo:hunt").isSuccess()).isTrue();

        now = now.plus(Duration.ofHours(1).minusSeconds(1));
        progress.tick();
        assertThat(progress.quests(ANA).claimed()).contains("demo:hunt");

        now = now.plusSeconds(1);
        progress.tick();
        assertThat(progress.quests(ANA).claimed()).isEmpty();
        assertThat(progress.quests(ANA).progress()).isEmpty();
        assertThat(powers.trait(ANA, "demo:health")).isEqualTo(5);

        progress.start(ANA, "demo:hunt");
        kill(2);
        assertThat(progress.claim(ANA, "demo:hunt").isSuccess()).isTrue();
        assertThat(progress.skills(ANA).points()).isEqualTo(6);
    }

    @Test
    void whileProgressIsNotKeptNothingStartsOverAndTheRewardIsPaidLaterOnce() {
        daily();
        comeAndTick();
        kill(2);
        keeps[0] = false;

        at("2026-12-03T00:00:00Z");
        assertThat(count()).isEqualTo(2);
        assertThat(progress.skills(ANA).points()).isZero();

        keeps[0] = true;
        progress.tick();
        progress.tick();
        assertThat(progress.skills(ANA).points()).isEqualTo(3);
        assertThat(count()).isZero();
    }

    @Test
    void aRefusedWriteAtResetNeitherLosesTheRewardNorPaysItTwice() {
        daily();
        comeAndTick();
        kill(2);

        skills.refuses = true;
        at("2026-12-03T00:00:00Z");
        assertThat(count()).isEqualTo(2);
        assertThat(progress.skills(ANA).points()).isZero();

        skills.refuses = false;
        quests.refuses = true;
        progress.tick();
        assertThat(count()).isEqualTo(2);
        assertThat(progress.skills(ANA).points()).isZero();
        assertThat(skills.load(ANA).points()).isZero();
        assertThat(told).isEmpty();

        quests.refuses = false;
        progress.tick();
        progress.tick();
        assertThat(progress.skills(ANA).points()).isEqualTo(3);
        assertThat(told).containsExactly("demo:hunt");
    }

    @Test
    void savesFromBeforeHaveNothingEarned() {
        Quest.State old = new Gson().fromJson("{\"progress\":{},\"claimed\":[\"demo:hunt\"]}", Quest.State.class);

        assertThat(old.claimed()).containsExactly("demo:hunt");
        assertThat(old.earned()).isEmpty();
    }

    @Test
    void aRoutineSaysHowItRepeats() {
        assertThat(new Routine("a:b", Duration.ofHours(2), List.of()).kind()).isEqualTo(Routine.Kind.EVERY);
        assertThat(Routine.repeatable("a:b", Duration.ZERO).period()).isZero();
        assertThatThrownBy(() -> Routine.repeatable("a:b", Duration.ofSeconds(-1)))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new Routine("a:b", Duration.ofHours(1), PENALTY, Routine.Kind.REPEATABLE))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void aPackDeclaresOneResetOrARepeatableWait() {
        List<Routine> read = new ArrayList<>();
        var progressApi = (ProgressApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ProgressApi.class}, (proxy, method, args) -> {
                    read.add((Routine) args[2]);
                    return null;
                });
        var api = (HelixCoreApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> progressApi);

        var problems = new JsonPacks(api).load("quests.json", """
                {"routines": [{"quest": "a:d", "reset": "daily"}, {"quest": "a:w", "reset": "weekly"},
                              {"quest": "a:r", "repeatAfter": 0}, {"quest": "a:e", "every": 60},
                              {"quest": "a:x"}, {"quest": "a:y", "reset": "hourly"},
                              {"quest": "a:z", "every": 60, "reset": "daily"}]}""");

        assertThat(problems).hasSize(3);
        assertThat(read)
                .containsExactly(
                        Routine.daily("a:d", List.of()),
                        Routine.weekly("a:w", List.of()),
                        Routine.repeatable("a:r", Duration.ZERO),
                        new Routine("a:e", Duration.ofMinutes(1), List.of()));
    }

    @Test
    void aZoneNobodyKnowsAndAnHourOutsideTheDayAreUtcMidnight() {
        assertThat(Routine.Reset.of("Mars/Olympus", 30)).isEqualTo(new Routine.Reset(ZoneOffset.UTC, 0));
        assertThat(Routine.Reset.of(" Asia/Kolkata ", 4)).isEqualTo(new Routine.Reset(KOLKATA, 4));
    }
}
