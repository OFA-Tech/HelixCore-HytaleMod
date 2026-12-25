package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.ports.BondStore;
import org.junit.jupiter.api.Test;

/** A bond two players make, that deepens with the days and gives while they are together. */
class BondServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private Instant now = Instant.parse("2026-11-30T12:00:00Z");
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
    private boolean together = true;
    private PlayerId deaf;
    private final List<Bond> saved = new ArrayList<>();
    private final List<String> signals = new ArrayList<>();
    private final Map<String, List<Contribution>> carried = new HashMap<>();

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    carried.put(((PlayerId) args[0]).value().toString().substring(35) + " " + args[1], gives);
                }
                return null;
            });

    private BondService service() {
        BondService bonds = new BondService(
                TestTables.fresh(),
                new BondStore() {
                    @Override
                    public Collection<Bond> load() {
                        return List.copyOf(saved);
                    }

                    @Override
                    public boolean save(Collection<Bond> all) {
                        if (refusing) {
                            return false;
                        }
                        saved.clear();
                        saved.addAll(all);
                        return true;
                    }
                },
                powers,
                (player, other) -> together && !player.equals(other),
                (player, signal) -> signals.add(player.value().toString().substring(35) + " " + signal),
                (player, title, body) -> {
                    if (player.equals(deaf)) {
                        throw new IllegalStateException("broken notice");
                    }
                },
                clock);
        bonds.register(new Bond.Kind(
                "oath",
                "Blood Oath",
                1,
                16,
                List.of(
                        new Bond.Stage("New", 0, "", List.of()),
                        new Bond.Stage("Sworn", 30, "Sworn.", List.of(new TraitBonus("strength", 0.2))))));
        return bonds;
    }

    @Test
    void aNoticeThatFailsCostsNeitherTheOtherTheirEndNorItsPowers() {
        BondService bonds = service();
        bonds.offer(ANA, BO, "oath");
        bonds.accept(BO);
        now = now.plusSeconds(31L * 86_400);
        bonds.tick(ANA);
        bonds.tick(BO);
        deaf = ANA;
        signals.clear();

        assertThatThrownBy(() -> bonds.end(ANA, BO, "oath")).hasMessage("broken notice");

        assertThat(carried.get("1 bond:oath:" + BO.value())).isEmpty();
        assertThat(carried.get("2 bond:oath:" + ANA.value())).isEmpty();
        assertThat(signals).containsExactly("1 bond-broken:oath", "2 bond-broken:oath");
    }

    @Test
    void aBondThatEndsWhileTheDistanceIsAskedGivesNothing() {
        BondService bonds = service();
        bonds.offer(ANA, BO, "oath");
        bonds.accept(BO);
        now = now.plusSeconds(31L * 86_400);
        bonds.distance((player, other) -> {
            bonds.end(ANA, BO, "oath");
            return 0;
        });

        bonds.tick(ANA);

        assertThat(carried.getOrDefault("1 bond:oath:" + BO.value(), List.of())).isEmpty();
    }

    @Test
    void stoppingWithADiskThatHangsGivesUpInTime() {
        BondService bonds = service();
        var hung = new java.util.concurrent.CountDownLatch(1);
        var disk = java.util.concurrent.Executors.newSingleThreadExecutor();
        disk.execute(() -> {
            try {
                hung.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        bonds.writeOn(disk, java.time.Duration.ofSeconds(5));
        try {
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), () -> {
                bonds.offer(ANA, BO, "oath");
                assertThat(bonds.accept(BO).isSuccess()).isTrue();
                assertThat(bonds.flush(java.time.Duration.ofMillis(100))).isFalse();
            });
        } finally {
            hung.countDown();
            disk.shutdown();
        }
    }

    @Test
    void aBondSaveThatFailsIsWrittenOnceTheDiskWorks() {
        BondService bonds = service();
        List<Runnable> disk = new java.util.concurrent.CopyOnWriteArrayList<>();
        bonds.writeOn(disk::add, java.time.Duration.ofHours(1));
        refusing = true;
        bonds.offer(ANA, BO, "oath");

        assertThat(bonds.accept(BO).isSuccess()).isTrue();
        List.copyOf(disk).forEach(Runnable::run);
        disk.clear();
        assertThat(saved).isEmpty();

        refusing = false;
        Thread stop = new Thread(() -> bonds.flush(java.time.Duration.ofSeconds(5)));
        stop.start();
        while (disk.isEmpty() && stop.isAlive()) {
            Thread.onSpinWait();
        }
        List.copyOf(disk).forEach(Runnable::run);

        assertThat(saved).hasSize(1);
    }

    private boolean refusing;

    @Test
    void savingABondWaitsForNoDisk() {
        BondService bonds = service();
        List<Runnable> disk = new ArrayList<>();
        bonds.writeOn(disk::add, java.time.Duration.ofSeconds(5));
        bonds.offer(ANA, BO, "oath");

        assertThat(bonds.accept(BO).isSuccess()).isTrue();
        assertThat(saved).isEmpty();

        List.copyOf(disk).forEach(Runnable::run);
        assertThat(saved).hasSize(1);
        assertThat(bonds.flush(java.time.Duration.ofSeconds(1))).isTrue();
    }

    @Test
    void aBondIsAgreedGrowsOldGivesWhileTheTwoAreTogetherAndCanBeBroken() {
        BondService bonds = service();

        assertThat(bonds.offer(ANA, ANA, "oath").error().code()).isEqualTo("Bonds.Self");
        assertThat(bonds.offer(ANA, BO, "nope").error().code()).isEqualTo("Bonds.Unknown");
        assertThat(bonds.accept(BO).error().code()).isEqualTo("Bonds.NoOffer");
        assertThat(bonds.offer(ANA, BO, "oath").isSuccess()).isTrue();
        assertThat(bonds.accept(BO).isSuccess()).isTrue();
        assertThat(signals).containsExactly("1 bond:oath", "2 bond:oath");
        assertThat(bonds.offer(ANA, BO, "oath").error().code()).isEqualTo("Bonds.Already");
        assertThat(bonds.offer(CY, ANA, "oath").error().code())
                .as("one oath each")
                .isEqualTo("Bonds.Full");

        bonds.tick(ANA);
        assertThat(carried.get("1 bond:oath:" + BO.value()))
                .as("too young to give")
                .isEmpty();

        now = now.plusSeconds(31L * 86_400);
        assertThat(bonds.age(ANA, BO, "oath")).isEqualTo(31);
        bonds.tick(ANA);
        bonds.tick(BO);
        assertThat(carried.get("1 bond:oath:" + BO.value())).containsExactly(new TraitBonus("strength", 0.2));
        assertThat(carried.get("2 bond:oath:" + ANA.value())).containsExactly(new TraitBonus("strength", 0.2));
        assertThat(signals).as("told once, to both").endsWith("1 bond-stage:oath:Sworn", "2 bond-stage:oath:Sworn");
        int told = signals.size();

        together = false;
        bonds.tick(ANA);
        assertThat(carried.get("1 bond:oath:" + BO.value()))
                .as("apart: nothing")
                .isEmpty();

        BondService restarted = service();
        together = true;
        restarted.tick(ANA);
        assertThat(restarted.age(ANA, BO, "oath")).as("kept across a restart").isEqualTo(31);
        assertThat(signals).as("and its stage is not told again").hasSize(told);

        assertThat(restarted.end(BO, ANA, "oath")).as("either can break it").isTrue();
        assertThat(carried.get("1 bond:oath:" + BO.value())).isEmpty();
        assertThat(restarted.age(ANA, BO, "oath")).isEqualTo(-1);
        assertThat(saved).isEmpty();
    }

    @Test
    void aGroupHasAnAgeFromTheDayItWasMade() {
        Group group = new Group("g", "Pack", Group.Type.PARTY, ANA.value(), 1_000_000);
        assertThat(group.ageDays(1_000_000 + 3L * 86_400 + 5)).isEqualTo(3);
        assertThat(group.withXp(10).ageDays(1_000_000 + 86_400))
                .as("a copy keeps its founding")
                .isEqualTo(1);
    }

    @Test
    void theBondsTabShowsTheStageAndEndsOnlyOnTheSecondPress() {
        BondService bonds = service();
        bonds.offer(ANA, BO, "oath");
        bonds.accept(BO);
        now = now.plusSeconds(31L * 86_400);
        var hub = new net.ofatech.helixcore.application.hud.HubSession(
                ANA, List.of(net.ofatech.helixcore.application.hud.HubTabs.bonds(bonds, id -> "Bo")), clock);
        var card = hub.view().page().cards().get(0);

        assertThat(card.body()).isEqualTo("Sworn");
        assertThat(card.corner()).isEqualTo("Blood Oath, 31 day(s)");
        assertThat(hub.act(card.action()).notice()).isEqualTo("Press End again to confirm.");
        assertThat(bonds.of(ANA)).hasSize(1);
        assertThat(hub.act(card.action()).notice()).isEqualTo("The bond is ended.");
        assertThat(bonds.of(ANA)).isEmpty();
    }
}
