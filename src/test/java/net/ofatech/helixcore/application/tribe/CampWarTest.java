package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.application.group.WarRules;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CampWarTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(1, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(2, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(3, 3));
    private static final UUID WARRIOR = new UUID(0, 7);
    private static final UUID WORKER = new UUID(0, 8);
    private static final Duration SECOND = Duration.ofSeconds(1);

    private Instant now = Instant.parse("2026-12-27T12:00:00Z");
    private final MemoryGroupStore saved = new MemoryGroupStore();
    private GroupService groups;
    private String clan;
    private String foes;
    private int warning;
    private boolean wars = true;
    private boolean on = true;
    private boolean pvp = true;
    private boolean loaded = true;
    private boolean progress = true;
    private final Set<UUID> defending = new java.util.HashSet<>();
    private final List<CampWar.Near> near = new ArrayList<>();
    private final Map<UUID, Camp> files = new LinkedHashMap<>();
    // What each warrior is pointed at.
    private final Map<UUID, UUID> targets = new LinkedHashMap<>();
    private final List<String> logged = new ArrayList<>();
    private final CampRules mods = new CampRules((what, error) -> logged.add(what));
    private CampWar war;
    private Camp camp;

    private final CampStore store = new CampStore() {
        @Override
        public List<Camp> load() {
            return List.copyOf(files.values());
        }

        @Override
        public boolean save(Camp next) {
            files.put(next.id(), next);
            return true;
        }

        @Override
        public boolean delete(UUID id) {
            return files.remove(id) != null;
        }
    };

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(TestTables.fresh(), saved, powers, (center, others, radius) -> Set.of(), new Clock() {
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
        });
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 2, true, Map.of()));
        groups.wars(new WarRules() {
            @Override
            public boolean allowed() {
                return wars;
            }

            @Override
            public int warningHours() {
                return warning;
            }

            @Override
            public int declaredAtOnce() {
                return 0;
            }
        });
        List.of(ANA, BO, CY).forEach(groups::load);
        clan = groups.create(ANA, "clan", "Ana Clan").value().id();
        foes = groups.create(BO, "clan", "Bo Clan").value().id();
        camp = Camp.founded(UUID.randomUUID(), CampKinds.TRORK, "trork", new BlockSpot("default", 0, 64, 0))
                .settled(List.of(member(WARRIOR, "warrior"), member(WORKER, "worker")), List.of())
                .tied(new Camp.Tie(clan, ANA.value(), 0));
        files.put(camp.id(), camp);
        Settlers settlers = (Settlers) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Settlers.class}, (proxy, method, args) -> {
                    if (method.getName().equals("aim")) {
                        targets.put((UUID) args[0], (UUID) args[1]);
                    } else if (method.getName().equals("near")) {
                        return args[0].equals(List.of(WARRIOR)) && args[2].equals(16.0);
                    } else if (method.getName().equals("calm")) {
                        targets.remove((UUID) args[0], (UUID) args[1]);
                    }
                    return null;
                });
        war = new CampWar(
                store,
                new CampKinds(),
                settlers,
                groups::atWarWith,
                () -> on,
                () -> TribeRules.standard().withProgress(progress),
                mods,
                one -> defending);
    }

    private static Member member(UUID id, String rank) {
        return new Member(id, rank, Duration.ZERO, Duration.ZERO, 0);
    }

    private void declare() {
        assertThat(groups.war(ANA, clan, foes).isSuccess()).isTrue();
    }

    private void stands(PlayerId player, double x) {
        near.removeIf(one -> one.player().equals(player.value()));
        near.add(new CampWar.Near(player.value(), x + 0.5, 64, 0.5, false));
    }

    private void pass() {
        war.tick("default", SECOND, one -> loaded, () -> pvp, () -> List.copyOf(near));
    }

    private void fighting() {
        declare();
        stands(BO, 10);
        pass();
        assertThat(targets).containsOnly(Map.entry(WARRIOR, BO.value()));
    }

    @Test
    void aCampIsGuardedByItsWarriorsAloneAndWorksOnlyWhileItRuns() {
        assertThat(war.guards(BO, camp)).isTrue();
        assertThat(war.works(camp)).isTrue();
        assertThat(war.works(camp.in(Camp.State.STOPPED))).isFalse();
    }

    @Test
    void warriorsGoForAWarEnemyWithinSixteenBlocksAndWorkersDoNot() {
        declare();
        stands(BO, 17);
        pass();
        assertThat(targets).isEmpty();
        stands(BO, 16);
        pass();
        assertThat(targets).containsOnly(Map.entry(WARRIOR, BO.value()));
    }

    @Test
    void theNearestEnemyIsTheOne() {
        declare();
        groups.invite(BO, foes, CY);
        groups.accept(CY, foes);
        stands(BO, 12);
        stands(CY, 5);
        pass();
        assertThat(targets.get(WARRIOR)).isEqualTo(CY.value());
    }

    @Test
    void nobodyIsAttackedWithoutAWar() {
        stands(BO, 3);
        stands(ANA, 3);
        stands(CY, 3);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void anUntiedCampAttacksNobody() {
        files.put(camp.id(), camp.tied(null));
        declare();
        stands(BO, 3);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void theWarningTimeIsWaitedOut() {
        warning = 2;
        declare();
        stands(BO, 3);
        pass();
        assertThat(targets).isEmpty();
        now = now.plus(Duration.ofHours(2));
        pass();
        assertThat(targets).containsKey(WARRIOR);
    }

    @Test
    void nothingStartsWhileTheSettingIsOffAndTurningItOffEndsIt() {
        fighting();
        on = false;
        pass();
        assertThat(targets).isEmpty();
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void whereThereIsNoPvpNothingStarts() {
        pvp = false;
        declare();
        stands(BO, 3);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void aStoppedCampStartsNothingAndLetsGo() {
        fighting();
        files.put(camp.id(), camp.in(Camp.State.STOPPED));
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void allTribesStoppedStartsNothing() {
        progress = false;
        declare();
        stands(BO, 3);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void anUnloadedCampStartsNothing() {
        loaded = false;
        declare();
        stands(BO, 3);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void theTargetIsKeptUpToTheMarginAndDroppedBeyondIt() {
        fighting();
        stands(BO, 24);
        pass();
        assertThat(targets).containsKey(WARRIOR);
        stands(BO, 25);
        pass();
        assertThat(targets).isEmpty();
        stands(BO, 20);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void theDeadAreDroppedAndNotPickedAgain() {
        fighting();
        near.set(0, new CampWar.Near(BO.value(), 10.5, 64, 0.5, true));
        pass();
        assertThat(targets).isEmpty();
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void whoLeavesTheWorldIsDropped() {
        fighting();
        near.clear();
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void peaceEndsIt() {
        fighting();
        groups.peace(ANA, clan, foes);
        groups.peace(BO, foes, clan);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void warsSwitchedOffEndIt() {
        fighting();
        wars = false;
        groups.tick();
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void partingEndsIt() {
        fighting();
        files.put(camp.id(), camp.tied(null));
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void aDisbandedGroupEndsIt() {
        fighting();
        assertThat(groups.disband(ANA, clan).isSuccess()).isTrue();
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void aRemovedCampLetsGo() {
        fighting();
        files.clear();
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void aPlayerWhoHitAMemberStaysATargetWhenTheWarEndsIt() {
        fighting();
        defending.add(BO.value());
        on = false;
        pass();
        assertThat(targets).containsKey(WARRIOR);
    }

    @Test
    void warriorsBusyWithAnotherAttackerAreLeftToIt() {
        UUID wolf = new UUID(9, 9);
        defending.add(wolf);
        targets.put(WARRIOR, wolf);
        declare();
        stands(BO, 3);
        pass();
        assertThat(targets.get(WARRIOR)).isEqualTo(wolf);
    }

    @Test
    void aModsNoMeansNoAttack() {
        mods.add(new CampRule() {
            @Override
            public boolean mayAttack(Camp one, PlayerId player) {
                return false;
            }
        });
        declare();
        stands(BO, 3);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void aModThatFailsMeansNoAttackAndIsLoggedOnce() {
        mods.add(new CampRule() {
            @Override
            public boolean mayAttack(Camp one, PlayerId player) {
                throw new IllegalStateException("broken");
            }
        });
        declare();
        stands(BO, 3);
        pass();
        pass();
        assertThat(targets).isEmpty();
        assertThat(logged).hasSize(1);
    }

    @Test
    void unreadableGroupsMeanNothingStarts() {
        declare();
        stands(BO, 3);
        saved.warsUnread = true;
        pass();
        assertThat(targets).isEmpty();
        saved.warsUnread = false;
        saved.heldBack.add(clan);
        pass();
        assertThat(targets).isEmpty();
    }

    @Test
    void mainRunsItEveryTickBehindTheSetting() throws java.io.IOException {
        assertThat(java.nio.file.Files.readString(
                                java.nio.file.Path.of("src/main/java/net/ofatech/helixcore/Main.java"))
                        .replaceAll("\\s+", ""))
                .contains("groupsAtStop::atWarWith,rules::warriorsFight,rules,mods,driver::attackers")
                .contains("campWar.tick(")
                .contains("()->HytaleCamps.pvp(world),()->HytaleCamps.players(world)");
    }

    @Test
    void itLooksOnceASecond() {
        declare();
        stands(BO, 3);
        war.tick("default", Duration.ofMillis(500), one -> true, () -> true, () -> List.copyOf(near));
        assertThat(targets).isEmpty();
        war.tick("default", Duration.ofMillis(500), one -> true, () -> true, () -> List.copyOf(near));
        assertThat(targets).containsKey(WARRIOR);
    }
}
