package net.ofatech.helixcore.application.genetics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.Gene.Allele;
import net.ofatech.helixcore.domain.model.genetics.Genome.Pair;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.infrastructure.persistence.JsonGeneExposureStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonGeneticsStore;
import net.ofatech.helixcore.infrastructure.persistence.PlayerValues;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GeneChangesTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final GeneChanges.Sickness EARLY = new GeneChanges.Sickness(2.5, true, false, false, false);
    private static final GeneChanges.Sickness ILL = new GeneChanges.Sickness(2.5, true, true, false, false);
    private static final GeneChanges.Sickness WAITING = new GeneChanges.Sickness(2.5, true, true, true, false);
    private static final GeneChanges.Sickness TREATED = new GeneChanges.Sickness(0.7, true, true, false, true);
    private static final GeneChanges.Sickness WELL = new GeneChanges.Sickness(0, false, false, false, false);

    private final PlayerValues data = new TestSaves().players();
    private final List<String> told = new ArrayList<>();
    private boolean on = true;
    private double roll = 0;
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private GeneticsService genetics;
    private GeneChanges changes;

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
                clock());
        PlayerFacts facts = new PlayerFacts() {
            @Override
            public boolean inSunlight(PlayerId player) {
                return false;
            }

            @Override
            public double healthFraction(PlayerId player) {
                return 1;
            }

            @Override
            public boolean night(PlayerId player) {
                return false;
            }
        };
        genetics = new GeneticsService(
                TestTables.fresh(),
                new JsonGeneticsStore(data),
                new PowerService(TestTables.fresh(), abilities, (player, values) -> {}),
                facts,
                new java.util.Random(5),
                clock());
        genetics.register(Gene.of(
                        "demo:open",
                        new Allele("a", 0, List.of()),
                        new Allele("b", 0, List.of()),
                        new Allele("c", 0, List.of()))
                .openToRadiation());
        genetics.mutate(ANA, "demo:open", "a", "a");
        changes = restarted();
    }

    private Clock clock() {
        return new Clock() {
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
    }

    private GeneChanges restarted() {
        return changes(new JsonGeneExposureStore(data));
    }

    private GeneChanges changes(net.ofatech.helixcore.domain.ports.GeneExposureStore store) {
        return new GeneChanges(genetics, store, () -> on, () -> 0.01, () -> roll, clock(), new GeneChanges.Told() {
            @Override
            public void warn(PlayerId player) {
                told.add("warned");
            }

            @Override
            public void changed(PlayerId player, GeneticsService.GeneChanged change) {
                told.add("changed " + change.gene());
            }
        });
    }

    private void seconds(int count, GeneChanges.Sickness sickness) {
        for (int i = 0; i < count; i++) {
            changes.second(ANA, sickness);
        }
    }

    private boolean changed() {
        return !genetics.of(ANA).genome().pairs().get("demo:open").equals(new Pair("a", "a"));
    }

    @Test
    void theWarningComesFirstAndNothingHappensForTenMinutesAfterIt() {
        seconds(1, ILL);
        assertThat(told).containsExactly("warned");
        seconds(599, ILL);
        assertThat(changed()).isFalse();

        seconds(1, ILL);

        assertThat(changed()).isTrue();
        assertThat(told).containsExactly("warned", "changed demo:open");
    }

    @Test
    void theRollWaitsForTheIllnessAndStillComesWhenTheIllnessEndsFirst() {
        seconds(900, EARLY);
        assertThat(changed()).isFalse();
        seconds(1, ILL);
        assertThat(changed()).isTrue();

        genetics.restore(ANA);
        now = now.plus(Duration.ofDays(31));
        changes = restarted();
        seconds(1, WELL);
        seconds(100, ILL);
        seconds(600, WELL);
        assertThat(changed()).isTrue();
    }

    @Test
    void aSmallDoseOrNoOpenGeneGivesNoWarning() {
        seconds(700, new GeneChanges.Sickness(2.4, true, true, false, false));
        genetics.adopt(ANA, net.ofatech.helixcore.domain.model.genetics.Genome.EMPTY);
        seconds(700, ILL);

        assertThat(told).isEmpty();
    }

    @Test
    void theSettingOffMeansNoWarningAndNoRollAndDropsWhatWasPending() {
        on = false;
        seconds(700, ILL);
        assertThat(told).isEmpty();

        on = true;
        seconds(10, ILL);
        on = false;
        seconds(700, ILL);
        assertThat(changed()).isFalse();
        on = true;
        seconds(600, ILL);
        assertThat(changed()).as("warned anew, so the wait starts over").isFalse();
    }

    @Test
    void medicineBeforeTheRollPreventsItForThisSickness() {
        seconds(300, ILL);
        seconds(700, TREATED);
        seconds(700, ILL);
        assertThat(changed()).isFalse();

        seconds(1, WELL);
        seconds(300, ILL);
        changes.medicine(ANA);
        seconds(700, ILL);
        assertThat(changed()).isFalse();

        seconds(1, WELL);
        seconds(601, ILL);
        assertThat(changed()).isTrue();
    }

    @Test
    void theWaitStandsStillWhileTheSicknessWaits() {
        seconds(300, ILL);
        seconds(900, WAITING);
        seconds(300, ILL);
        assertThat(changed()).isFalse();
        seconds(1, ILL);
        assertThat(changed()).isTrue();
    }

    @Test
    void deathCancelsIt() {
        seconds(600, ILL);
        changes.died(ANA);
        seconds(1, WELL);

        assertThat(changed()).isFalse();
    }

    @Test
    void aSicknessThatVanishesBeforeTheIllnessIsForgotten() {
        seconds(300, EARLY);
        seconds(1, WELL);
        seconds(400, ILL);

        assertThat(changed()).isFalse();
        assertThat(told).containsExactly("warned", "warned");
    }

    @Test
    void oneRollForEachSicknessEvenAcrossARestart() {
        roll = 0.5;
        seconds(601, ILL);
        roll = 0;
        changes = restarted();
        seconds(700, ILL);
        assertThat(changed()).isFalse();

        seconds(1, WELL);
        seconds(601, ILL);
        assertThat(changed()).isTrue();
    }

    @Test
    void nothingChangesWhenTheRollCannotBeSaved() {
        changes = changes(new net.ofatech.helixcore.domain.ports.GeneExposureStore() {
            @Override
            public net.ofatech.helixcore.domain.model.genetics.GeneExposure load(PlayerId player) {
                return net.ofatech.helixcore.domain.model.genetics.GeneExposure.NONE;
            }

            @Override
            public boolean save(PlayerId player, net.ofatech.helixcore.domain.model.genetics.GeneExposure exposure) {
                return false;
            }
        });

        seconds(700, ILL);

        assertThat(changed()).isFalse();
    }

    @Test
    void aGeneChangedOnPurposeAfterwardsIsNotPutBack() {
        seconds(601, ILL);
        genetics.mutate(ANA, "demo:open", "b", "b");

        assertThat(genetics.restore(ANA).isFailure()).isTrue();
        assertThat(genetics.of(ANA).genome().pairs().get("demo:open")).isEqualTo(new Pair("b", "b"));
    }

    @Test
    void aPurposeThatChangesNothingKeepsTheOriginal() {
        seconds(601, ILL);
        Pair made = genetics.of(ANA).genome().pairs().get("demo:open");
        genetics.mutate(ANA, "demo:open", made.first(), made.second());

        assertThat(genetics.restore(ANA).isSuccess()).isTrue();
        assertThat(changed()).isFalse();
    }

    @Test
    void aGenePassedOnAfterwardsIsNotPutBack() {
        PlayerId giver = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
        seconds(601, ILL);
        Pair made = genetics.of(ANA).genome().pairs().get("demo:open");
        // An allele the receiver does not carry, so passing it on must change the pair.
        String other = made.first().equals("b") || made.second().equals("b") ? "c" : "b";
        genetics.mutate(giver, "demo:open", other, other);
        genetics.transmit(giver, ANA, List.of("demo:open"));
        Pair passed = genetics.of(ANA).genome().pairs().get("demo:open");
        assertThat(List.of(passed.first(), passed.second())).contains(other);

        genetics.restore(ANA);

        assertThat(genetics.of(ANA).genome().pairs().get("demo:open")).isEqualTo(passed);
    }

    @Test
    void aRestartDoesNotSkipTheWait() {
        seconds(300, ILL);
        changes = restarted();
        seconds(299, ILL);
        assertThat(changed()).isFalse();
        seconds(31, ILL);
        assertThat(changed()).isTrue();
        assertThat(told).containsExactly("warned", "changed demo:open");
    }

    @Test
    void atMostOneChangeInThirtyRealDaysEvenAcrossARestart() {
        seconds(601, ILL);
        seconds(1, WELL);
        genetics.restore(ANA);
        now = now.plus(Duration.ofDays(29));
        changes = restarted();
        seconds(700, ILL);
        assertThat(changed()).isFalse();
        assertThat(told).containsExactly("warned", "changed demo:open");

        seconds(1, WELL);
        now = now.plus(Duration.ofDays(1));
        seconds(601, ILL);
        assertThat(changed()).isTrue();
    }

    @Test
    void racesOfOneCharacterAreOneOrMore() {
        assertThat(genetics.mixing()).isEqualTo(1);
        genetics.mixing(3);
        assertThat(genetics.mixing()).isEqualTo(3);
        genetics.mixing(0);
        assertThat(genetics.mixing()).isEqualTo(1);
    }
}
