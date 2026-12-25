package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EnergyServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, Double> mana = new HashMap<>(Map.of("mana", 50.0));
    private final Map<PlayerId, Resource.State> saved = new HashMap<>();
    private final Set<String> owned = new HashSet<>(Set.of("blood", "rage"));
    private final Set<String> denied = new HashSet<>();
    private Instant now = Instant.parse("2026-11-28T12:00:00Z");
    private EnergyService energies;

    @BeforeEach
    void start() {
        energies = new EnergyService(
                TestTables.fresh(),
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return mana.getOrDefault(resource, 0.0);
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        mana.merge(resource, -amount, Double::sum);
                        return true;
                    }
                },
                new StateStore<>() {
                    @Override
                    public Resource.State load(PlayerId player) {
                        return saved.getOrDefault(player, Resource.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Resource.State state) {
                        saved.put(player, state);
                    }
                },
                (player, resource) -> owned.contains(resource),
                (player, resource) -> denied.contains(resource),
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
        energies.register(new Resource("blood", "Blood", 20, 0));
        energies.register(new Resource("rage", "Rage", 100, -5));
        energies.register(new Resource("chi", "Chi", 10, 2));
    }

    @Test
    void aCostCanBePaidIfTheEnergyIsThereOrComesBack() {
        owned.add("chi");
        energies.spend(ANA, "chi", 10);
        energies.spend(ANA, "blood", 15);

        assertThat(energies.canPay(ANA, new Cost("blood", 5))).isTrue();
        assertThat(energies.canPay(ANA, new Cost("blood", 6)))
                .as("blood never comes back by itself")
                .isFalse();
        assertThat(energies.canPay(ANA, new Cost("chi", 8)))
                .as("empty, but it fills up")
                .isTrue();
        assertThat(energies.canPay(ANA, new Cost("chi", 11)))
                .as("more than a full pool")
                .isFalse();
        assertThat(energies.canPay(ANA, new Cost("mana", 50))).isTrue();
        assertThat(energies.canPay(ANA, new Cost("mana", 51))).isFalse();

        denied.add("chi");
        assertThat(energies.canPay(ANA, new Cost("chi", 1))).isFalse();
        denied.clear();
        owned.remove("chi");
        assertThat(energies.canPay(ANA, new Cost("chi", 1))).isFalse();
    }

    @Test
    void aDeniedEnergyLeavesTheStatusLine() {
        energies.register(new Resource("blood", "Blood", 20, 0));
        assertThat(energies.summary(ANA)).contains("Blood");

        denied.add("blood");

        assertThat(energies.summary(ANA)).doesNotContain("Blood");
    }

    @Test
    void manaIsLeftToTheGame() {
        energies.spend(ANA, "mana", 20);

        assertThat(energies.available(ANA, "mana")).isEqualTo(30);
        assertThat(saved).isEmpty();
    }

    @Test
    void anEnergyStartsFullIsSpentAndIsRefilledByWhatThePlayerDoes() {
        assertThat(energies.available(ANA, "blood")).isEqualTo(20);

        energies.spend(ANA, "blood", 15);
        energies.add(ANA, "blood", 4);
        now = now.plusSeconds(3600);

        assertThat(energies.available(ANA, "blood")).isEqualTo(9);

        energies.add(ANA, "blood", 500);
        energies.spend(ANA, "blood", 5);
        assertThat(energies.spend(ANA, "blood", 500)).as("more than there is").isFalse();
        assertThat(energies.available(ANA, "blood")).isPositive();
    }

    @Test
    void regenerationAndDrainFollowTheClockWithoutTicking() {
        owned.add("chi");
        energies.spend(ANA, "chi", 10);
        energies.add(ANA, "rage", -40);

        now = now.plusMillis(2500);
        assertThat(energies.available(ANA, "chi")).isEqualTo(5);
        assertThat(energies.available(ANA, "rage")).isEqualTo(47.5);

        now = now.plusSeconds(60);
        assertThat(energies.available(ANA, "chi")).isEqualTo(10);
        assertThat(energies.available(ANA, "rage")).isZero();
    }

    @Test
    void aPlayerWithoutAnEnergyHasNoneOfItAndCannotBeGivenIt() {
        energies.add(ANA, "chi", 5);

        assertThat(energies.available(ANA, "chi")).isZero();
        assertThat(saved).isEmpty();
    }

    @Test
    void aDeniedEnergyCannotBeSpentEvenTheGamesMana() {
        denied.add("mana");
        denied.add("blood");

        assertThat(energies.available(ANA, "mana")).isZero();
        assertThat(energies.available(ANA, "blood")).isZero();
        assertThat(energies.available(ANA, "rage")).isEqualTo(100);
    }

    @Test
    void amountsSurviveARestart() {
        energies.spend(ANA, "blood", 12);

        start();

        assertThat(energies.available(ANA, "blood")).isEqualTo(8);
    }
}
