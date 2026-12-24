package net.ofatech.helixcore.application.kind;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.KindsApi.ConditionKind;
import net.ofatech.helixcore.api.KindsApi.ContributionKind;
import net.ofatech.helixcore.api.KindsApi.RequirementKind;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.kind.KindsService.Type;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;
import net.ofatech.helixcore.domain.model.kind.Values;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import org.junit.jupiter.api.Test;

class KindsServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final Values SIX = new Values(Map.of("radius", 6));

    private final Deque<Runnable> world = new ArrayDeque<>();
    private final List<String> calls = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final KindsService kinds = new KindsService(
            TestTables.fresh(),
            (holder, work) -> {
                world.add(work);
                return true;
            },
            (message, error) -> errors.add(message));

    private final PlayerFacts facts = new PlayerFacts() {
        @Override
        public boolean inSunlight(PlayerId player) {
            return true;
        }

        @Override
        public double healthFraction(PlayerId player) {
            return 1;
        }

        @Override
        public boolean night(PlayerId player) {
            return false;
        }

        @Override
        public Optional<Boolean> is(PlayerId player, String kind, Values values) {
            return kinds.holds(player, kind, values);
        }
    };

    @Test
    void anActionRunsOnTheWorldOfItsHolderWithWhatThePackWrote() {
        kinds.action("mymod", 0, "mymod:wave", (holder, values) -> calls.add(holder + " " + values.number("radius")));

        kinds.run(ANA, new Action.Custom("mymod:wave", SIX));
        assertThat(calls).as("not before the world runs it").isEmpty();
        runAll();
        assertThat(calls).containsExactly(ANA + " 6.0");
    }

    @Test
    void aMissingOrFailingActionIsSkippedAndLoggedOnceUntilItIsRegisteredAgain() {
        Action.Custom wave = new Action.Custom("mymod:wave", SIX);
        kinds.run(ANA, wave);
        runAll();
        assertThat(errors).as("a missing one is told of at start").isEmpty();

        for (int time = 0; time < 2; time++) {
            kinds.action("mymod", 0, "mymod:wave", (holder, values) -> {
                throw new NoClassDefFoundError("gone");
            });
            kinds.run(ANA, wave);
            kinds.run(ANA, wave);
            runAll();
        }
        assertThat(errors).hasSize(2).allMatch(error -> error.contains("mymod:wave") && error.contains("mymod"));
    }

    @Test
    void aRequirementOfAMissingOrFailingKindIsNotMet() {
        Requirement.Custom elder = new Requirement.Custom("mymod:elder", SIX, "an elder");
        assertThat(kinds.unmet(ANA, elder)).contains("Needs mymod, which is not on this server");

        kinds.requirement("mymod", 0, "mymod:elder", (player, values) -> values.number("radius") > 5);
        assertThat(kinds.unmet(ANA, elder)).isEmpty();
        assertThat(kinds.unmet(ANA, new Requirement.Custom("mymod:elder", new Values(Map.of("radius", 1)), "an elder")))
                .contains("Requires an elder");

        RequirementKind broken = (player, values) -> {
            throw new IllegalStateException("broken");
        };
        kinds.requirement("mymod", 0, "mymod:elder", broken);
        assertThat(kinds.unmet(ANA, elder)).isPresent();
        assertThat(errors).hasSize(1);
    }

    @Test
    void aConditionNobodyCanAnswerIsFalseAlsoBehindNot() {
        Condition full = Condition.is("mymod:full", Values.NONE);
        assertThat(full.holds(ANA, facts)).isFalse();
        assertThat(full.not().holds(ANA, facts)).isFalse();
        assertThat(full.not().and(Condition.inSunlight()).holds(ANA, facts)).isFalse();
        assertThat(full.or(Condition.atNight()).not().holds(ANA, facts)).isFalse();

        kinds.condition("mymod", 0, "mymod:full", (player, values) -> false);
        assertThat(full.holds(ANA, facts)).isFalse();
        assertThat(full.not().holds(ANA, facts)).isTrue();

        ConditionKind broken = (player, values) -> {
            throw new IllegalStateException("broken");
        };
        kinds.condition("mymod", 0, "mymod:full", broken);
        assertThat(full.not().holds(ANA, facts)).isFalse();
        assertThat(full.not().holds(ANA, facts)).isFalse();
        assertThat(errors).hasSize(1);
    }

    @Test
    void aContributionIsAppliedOnceForEqualFieldsAndUndoneWithItsLastSource() {
        PowerService powers = powers();
        kinds.contribution("mymod", 0, "mymod:aura", noting("aura"));
        Contribution.Custom aura = new Contribution.Custom("mymod:aura", SIX);

        powers.set(ANA, "genes", List.of(aura));
        powers.set(ANA, "skills", List.of(aura));
        runAll();
        assertThat(calls).containsExactly("aura 6.0");

        powers.set(ANA, "genes", List.of());
        runAll();
        assertThat(calls).hasSize(1);
        powers.set(ANA, "skills", List.of());
        runAll();
        assertThat(calls).containsExactly("aura 6.0", "aura undo 6.0");
    }

    @Test
    void aContributionStartsWhenItsKindComesAndStopsWhenItGoes() {
        PowerService powers = powers();
        powers.set(ANA, "genes", List.of(new Contribution.Custom("mymod:aura", SIX)));
        runAll();
        assertThat(calls).isEmpty();

        Subscription entry = kinds.contribution("mymod", 0, "mymod:aura", noting("aura"));
        runAll();
        assertThat(calls).containsExactly("aura 6.0");
        entry.close();
        runAll();
        assertThat(calls).containsExactly("aura 6.0", "aura undo 6.0");
    }

    @Test
    void aSuppressedContributionIsNotApplied() {
        PowerService powers = powers();
        kinds.contribution("mymod", 0, "mymod:aura", noting("aura"));
        powers.suppress(ANA, "curse", Set.of("mymod:aura"));
        powers.set(ANA, "genes", List.of(new Contribution.Custom("mymod:aura", SIX)));
        runAll();
        assertThat(calls).isEmpty();
    }

    @Test
    void anEntryIsCheckedByItsKind() {
        assertThat(kinds.problem(Type.CONTRIBUTION, "mymod:aura", SIX))
                .hasValueSatisfying(problem -> assertThat(problem).contains("mymod:aura"));
        kinds.contribution("mymod", 0, "mymod:aura", new ContributionKind() {
            @Override
            public Optional<String> check(Values values) {
                return values.number("radius") > 9 ? Optional.of("radius is too large") : Optional.empty();
            }

            @Override
            public void apply(PlayerId holder, Values values) {}

            @Override
            public void undo(PlayerId holder, Values values) {}
        });
        assertThat(kinds.problem(Type.CONTRIBUTION, "mymod:aura", SIX)).isEmpty();
        assertThat(kinds.problem(Type.CONTRIBUTION, "mymod:aura", new Values(Map.of("radius", 10))))
                .contains("radius is too large");
        assertThat(kinds.problem(Type.CONTRIBUTION, "mymod:aura", Values.NONE)).contains("radius is missing");
        assertThat(kinds.problem(Type.ACTION, "mymod:aura", SIX))
                .as("another type")
                .isPresent();
        assertThat(errors).as("told by the problem already").isEmpty();
    }

    @Test
    void anIdWithoutItsModIsRefused() {
        assertThatThrownBy(() -> kinds.action("mymod", 0, "wave", (holder, values) -> {}))
                .isInstanceOf(DomainException.class);
    }

    private PowerService powers() {
        AbilityStore nothing = new AbilityStore() {
            @Override
            public PlayerAbilities load(PlayerId player) {
                return PlayerAbilities.EMPTY;
            }

            @Override
            public void save(PlayerId player, PlayerAbilities value) {}
        };
        Energy free = (Energy) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Energy.class}, (proxy, method, args) -> 0.0);
        PowerService powers = new PowerService(
                TestTables.fresh(),
                new AbilityService(TestTables.fresh(), nothing, free, Clock.systemUTC()),
                (player, values) -> {});
        powers.lasting(
                (holder, work) -> {
                    world.add(work);
                    return true;
                },
                Runnable::run,
                (message, error) -> errors.add(message));
        powers.kinds(kinds);
        return powers;
    }

    private ContributionKind noting(String name) {
        return new ContributionKind() {
            @Override
            public void apply(PlayerId holder, Values values) {
                calls.add(name + " " + values.number("radius"));
            }

            @Override
            public void undo(PlayerId holder, Values values) {
                calls.add(name + " undo " + values.number("radius"));
            }
        };
    }

    private void runAll() {
        while (!world.isEmpty()) {
            world.poll().run();
        }
    }
}
