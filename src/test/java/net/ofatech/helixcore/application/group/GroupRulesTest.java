package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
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
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.ports.GroupStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GroupRulesTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));
    private static final PlayerId DEE = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000004"));

    private final Map<PlayerId, Map<String, List<Contribution>>> given = new HashMap<>();
    private final List<Group> saved = new ArrayList<>();
    /** Who is near whom; everyone in it is near everyone else in it. */
    private final Set<UUID> together = new HashSet<>();

    private final List<String> echoed = new ArrayList<>();
    private Instant now = Instant.parse("2026-11-29T12:00:00Z");
    private GroupService groups;

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        @SuppressWarnings("unchecked")
                        List<Contribution> gives = (List<Contribution>) args[2];
                        given.computeIfAbsent((PlayerId) args[0], id -> new HashMap<>())
                                .put((String) args[1], gives);
                    }
                    return null;
                });
        groups = new GroupService(
                TestTables.fresh(),
                new GroupStore() {
                    @Override
                    public Collection<Group> load() {
                        return List.copyOf(saved);
                    }

                    @Override
                    public void save(Collection<Group> all) {
                        saved.clear();
                        saved.addAll(all);
                    }
                },
                powers,
                (center, others, radius) -> {
                    Set<UUID> near = new HashSet<>();
                    if (together.contains(center)) {
                        others.stream().filter(together::contains).forEach(near::add);
                    }
                    return near;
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
        groups.register(new Group.Type("pack", "Pack", 3, List.of("beta", "second", "alpha"), true, true, 7));
        groups.echo(
                (player, signal, amount) -> echoed.add(player.value().toString().substring(35) + " " + signal));
        List.of(ANA, BO, CY, DEE).forEach(groups::load);
    }

    private List<Contribution> has(PlayerId player, String source) {
        return given.getOrDefault(player, Map.of()).getOrDefault(source, List.of());
    }

    private void pack(PlayerId... members) {
        groups.create(members[0], "pack", "Night Pack");
        for (int index = 1; index < members.length; index++) {
            groups.invite(members[0], members[index]);
            groups.accept(members[index]);
        }
    }

    @Test
    void aTypeSetsTheSizeTheRanksAndWhoIsNew() {
        assertThat(groups.create(ANA, "coven", "Circle").error().code()).isEqualTo("Group.UnknownType");
        pack(ANA, BO, CY);
        Group pack = groups.of(ANA).orElseThrow();

        assertThat(pack.ranks()).containsEntry(ANA.value(), "alpha").containsEntry(BO.value(), "beta");
        assertThat(groups.invite(ANA, DEE).error().code())
                .as("three is the pack's limit")
                .isEqualTo("Group.Full");

        assertThat(groups.promote(BO, CY, true).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.promote(ANA, DEE, true).error().code()).isEqualTo("Group.NotMember");
        assertThat(groups.promote(ANA, BO, true).value().ranks()).containsEntry(BO.value(), "second");
        assertThat(groups.promote(ANA, BO, true).error().code())
                .as("the top rank is the owner's alone")
                .isEqualTo("Group.NoSuchRank");
        assertThat(groups.promote(ANA, CY, false).error().code()).isEqualTo("Group.NoSuchRank");
    }

    @Test
    void theLeadGoesToTheBestRankedWhenTheOwnerLeavesOrIsHandedOver() {
        pack(ANA, BO, CY);
        groups.promote(ANA, CY, true);

        Group handed = groups.transfer(ANA, BO).value();
        assertThat(handed.owner()).isEqualTo(BO.value());
        assertThat(handed.ranks()).containsEntry(BO.value(), "alpha").containsEntry(ANA.value(), "second");

        groups.leave(BO);
        // ANA and CY are both seconds: the lowest id takes over.
        assertThat(groups.of(CY).orElseThrow().owner()).isEqualTo(ANA.value());
    }

    private void joins(PlayerId owner, PlayerId member) {
        now = now.plusSeconds(10);
        groups.invite(owner, member);
        groups.accept(member);
    }

    @Test
    void amongEqualsTheLongestStandingMemberTakesTheLead() {
        pack(ANA);
        joins(ANA, CY);
        joins(ANA, BO);

        groups.leave(ANA);

        assertThat(groups.of(BO).orElseThrow().owner())
                .as("CY joined first, though BO's id is lower")
                .isEqualTo(CY.value());
    }

    @Test
    void aNewRankKeepsTheTimeAMemberJoinedAndLeavingLosesIt() {
        pack(ANA);
        joins(ANA, CY);
        joins(ANA, BO);
        groups.promote(ANA, BO, true);
        groups.promote(ANA, CY, true);
        groups.transfer(ANA, CY);
        groups.transfer(CY, ANA);
        groups.leave(ANA);
        assertThat(groups.of(BO).orElseThrow().owner()).isEqualTo(CY.value());

        joins(CY, ANA);
        groups.promote(CY, ANA, true);
        groups.leave(CY);

        assertThat(groups.of(ANA).orElseThrow().owner())
                .as("ANA came back after BO joined")
                .isEqualTo(BO.value());
    }

    @Test
    void anExileCannotComeBackUntilTheBanEndsAndIsNotToldWhy() {
        pack(ANA, BO);
        groups.loners(List.of(new TraitBonus("demo:strength", -0.1)));

        assertThat(groups.kick(BO, ANA, Duration.ZERO).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.kick(ANA, ANA, Duration.ZERO).error().code()).isEqualTo("Group.NotMember");
        assertThat(groups.kick(ANA, BO, Duration.ofDays(7)).isSuccess()).isTrue();

        assertThat(groups.of(BO)).isEmpty();
        assertThat(has(BO, "loner")).containsExactly(new TraitBonus("demo:strength", -0.1));
        assertThat(groups.invite(ANA, BO).error().code()).isEqualTo("Group.Refused");
        assertThat(groups.invite(ANA, BO).error().description()).doesNotContain("ban");

        now = now.plus(Duration.ofDays(7)).plusSeconds(1);
        groups.invite(ANA, BO);
        assertThat(groups.accept(BO).isSuccess()).isTrue();
        assertThat(has(BO, "loner")).as("no longer alone").isEmpty();
    }

    @Test
    void anInvitationRunsOutAndAnOpenGroupTakesRequests() {
        pack(ANA);
        groups.invite(ANA, BO);
        now = now.plusSeconds(61);
        assertThat(groups.accept(BO).error().code()).isEqualTo("Group.NoInvitation");

        assertThat(groups.request(BO, DEE).error().code()).isEqualTo("Group.NotInOne");
        assertThat(groups.request(BO, ANA).error().code()).isEqualTo("Group.Closed");
        groups.open(ANA, true);
        assertThat(groups.request(BO, ANA).isSuccess()).isTrue();
        assertThat(groups.request(CY, ANA).isSuccess()).isTrue();

        assertThat(groups.answer(ANA, DEE, true).error().code()).isEqualTo("Group.NoInvitation");
        assertThat(groups.answer(ANA, CY, false).isSuccess()).isTrue();
        assertThat(groups.of(CY)).isEmpty();
        assertThat(groups.answer(ANA, CY, true).error().code())
                .as("a refusal used the request up")
                .isEqualTo("Group.NoInvitation");
        assertThat(groups.answer(ANA, BO, true).value().members()).contains(BO.value());
    }

    @Test
    void groupsThatAgreeToAnAllianceAndPartiesProtectTheirOwn() {
        pack(ANA, BO);
        groups.create(CY, "Day Party");
        groups.invite(CY, DEE);
        groups.accept(DEE);

        assertThat(groups.protectedFrom(ANA, BO))
                .as("packs allow friendly fire")
                .isFalse();
        assertThat(groups.protectedFrom(CY, DEE)).as("parties do not").isTrue();
        assertThat(groups.protectedFrom(ANA, DEE)).isFalse();

        groups.ally(ANA, CY);
        assertThat(groups.protectedFrom(ANA, DEE))
                .as("one side offering is no alliance")
                .isFalse();
        groups.ally(CY, ANA);
        assertThat(groups.protectedFrom(BO, DEE)).isTrue();
        assertThat(groups.protectedFrom(DEE, BO)).isTrue();

        groups.unally(CY, ANA);
        assertThat(groups.protectedFrom(BO, DEE)).isFalse();

        groups.ally(ANA, CY);
        groups.ally(CY, ANA);
        assertThat(groups.disband(BO).error().code()).isEqualTo("Group.NotOwner");
        groups.disband(CY);
        assertThat(groups.of(DEE)).isEmpty();
        assertThat(groups.of(ANA).orElseThrow().allies()).isEmpty();
    }

    @Test
    void aPerkCanNeedMembersNearbyAGroupTypeAndARank() {
        groups.register(new Group.Perk(
                "demo:pack-bonus",
                "Pack Bonus",
                Optional.of("pack"),
                1,
                0,
                1,
                64,
                "alpha",
                List.of(new TraitBonus("demo:health", 4)),
                List.of(new Scaling("demo:strength", 0, 0.05)),
                1));
        pack(ANA, BO, CY);
        groups.create(DEE, "Loner Party");

        groups.tick();
        assertThat(has(ANA, "group")).as("nobody near").isEmpty();

        together.addAll(Set.of(ANA.value(), BO.value(), CY.value(), DEE.value()));
        groups.tick();

        // Two betas are near, but only one counts toward the bonus.
        assertThat(has(ANA, "group"))
                .containsExactly(new TraitBonus("demo:health", 4), new TraitBonus("demo:strength", 0.05));
        assertThat(has(BO, "group")).as("a beta is below the perk's rank").isEmpty();
        assertThat(has(DEE, "group")).as("a party is not a pack").isEmpty();

        together.remove(ANA.value());
        groups.tick();
        assertThat(has(ANA, "group")).isEmpty();
    }

    @Test
    void aSharedSignalReachesTheMembersNearbyOnce() {
        pack(ANA, BO, CY);
        groups.share("kill", 48);
        // As in the running mod: a copy of the signal comes straight back in, and must not be shared again.
        groups.echo((player, signal, amount) -> {
            echoed.add(player.value().toString().substring(35) + " " + signal);
            groups.onSignal(player, signal, amount);
        });
        together.addAll(Set.of(ANA.value(), BO.value()));

        groups.onSignal(ANA, "kill", 1);
        groups.onSignal(ANA, "jump", 1);
        groups.onSignal(DEE, "kill", 1);

        assertThat(echoed).containsExactly("2 kill");

        groups.share("kill", 0);
        groups.onSignal(ANA, "kill", 1);
        assertThat(echoed).hasSize(1);
    }

    @Test
    void anOwnerWhoStaysAwayTooLongLosesTheLead() {
        pack(ANA, BO);
        groups.forget(ANA);

        now = now.plus(Duration.ofDays(6));
        groups.tick();
        assertThat(groups.of(BO).orElseThrow().owner()).isEqualTo(ANA.value());

        now = now.plus(Duration.ofDays(1));
        groups.tick();
        Group pack = groups.of(BO).orElseThrow();
        assertThat(pack.owner()).isEqualTo(BO.value());
        assertThat(pack.ranks()).containsEntry(ANA.value(), "second");
    }
}
