package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Group.Permission;
import net.ofatech.helixcore.domain.ports.GroupStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What each rank of a group may do. */
class GroupPermissionTest {

    private static final PlayerId ALPHA = player(1);
    private static final PlayerId BETA = player(2);
    private static final PlayerId OTHER_BETA = player(3);
    private static final PlayerId CUB = player(4);
    private static final PlayerId STRANGER = player(5);

    private static final List<String> RANKS = List.of("cub", "beta", "alpha");

    private GroupService groups;
    private String pack;
    private String strangers;

    private static PlayerId player(int number) {
        return PlayerId.of(new UUID(0, number));
    }

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(
                TestTables.fresh(),
                new GroupStore() {
                    @Override
                    public Collection<Group> load() {
                        return List.of();
                    }

                    @Override
                    public void save(Collection<Group> all) {}
                },
                powers);
        groups.register(type(Map.of(
                Permission.INVITE, "beta",
                Permission.ANSWER, "beta",
                Permission.KICK, "beta",
                Permission.RANKS, "beta",
                Permission.RELATIONS, "beta",
                Permission.EDIT, "beta")));
        pack = groups.create(ALPHA, "pack", "Red Pack").value().id();
        strangers = groups.create(STRANGER, "party", "Strangers").value().id();
        List.of(BETA, OTHER_BETA, CUB).forEach(member -> {
            groups.invite(ALPHA, pack, member);
            groups.accept(member, pack);
        });
        groups.promote(ALPHA, pack, BETA, true);
        groups.promote(ALPHA, pack, OTHER_BETA, true);
    }

    private static Group.Type type(Map<Permission, String> permissions) {
        return new Group.Type("pack", "Pack", 0, RANKS, true, true, 0, 1, false, permissions);
    }

    private static String code(Result<?> result) {
        return result.isSuccess() ? "" : result.error().code();
    }

    private String rank(PlayerId member) {
        return groups.find(pack).orElseThrow().ranks().get(member.value());
    }

    private List<String> everyCallBy(PlayerId player) {
        return List.of(
                code(groups.invite(player, pack, STRANGER)),
                code(groups.answer(player, pack, STRANGER, true)),
                code(groups.kick(player, pack, CUB, Duration.ZERO)),
                code(groups.promote(player, pack, CUB, true)),
                code(groups.open(player, pack, true)),
                code(groups.ally(player, pack, strangers)),
                code(groups.unally(player, pack, strangers)));
    }

    @Test
    void aTypeThatSaysNothingKeepsEverythingForTheOwner() {
        groups.register(type(Map.of()));

        assertThat(everyCallBy(BETA)).containsOnly("Group.NotOwner");
        assertThat(groups.may(ALPHA, pack, Permission.INVITE)).isTrue();
        assertThat(groups.may(BETA, pack, Permission.INVITE)).isFalse();
    }

    @Test
    void aRankCanBeTrustedWithEachPermission() {
        assertThat(code(groups.open(BETA, pack, true))).isEmpty();
        groups.request(STRANGER, pack);
        assertThat(groups.requests(BETA, pack)).containsExactly(STRANGER);
        assertThat(code(groups.answer(BETA, pack, STRANGER, true))).isEmpty();
        assertThat(code(groups.kick(BETA, pack, STRANGER, Duration.ZERO))).isEmpty();
        assertThat(code(groups.invite(BETA, pack, STRANGER))).isEmpty();
        assertThat(code(groups.ally(BETA, pack, strangers))).isEmpty();
        assertThat(code(groups.ally(STRANGER, strangers, pack))).isEmpty();
        assertThat(code(groups.unally(BETA, pack, strangers))).isEmpty();

        assertThat(groups.may(BETA, pack, Permission.KICK)).isTrue();
        assertThat(groups.may(BETA, pack, Permission.CONTRACTS)).isFalse();
    }

    @Test
    void aLowerRankIsToldTheirRankIsNotEnough() {
        groups.open(ALPHA, pack, true);
        groups.request(STRANGER, pack);

        assertThat(everyCallBy(CUB)).containsOnly("Group.NoPermission");
        assertThat(groups.requests(CUB, pack)).isEmpty();
        assertThat(groups.may(CUB, pack, Permission.INVITE)).isFalse();
    }

    @Test
    void whoIsNotAMemberMayDoNothing() {
        assertThat(everyCallBy(STRANGER)).containsOnly("Group.NotOwner");
        assertThat(groups.may(STRANGER, pack, Permission.INVITE)).isFalse();
        assertThat(groups.may(ALPHA, "no such group", Permission.INVITE)).isFalse();
    }

    @Test
    void nobodyActsOnAnEqualOrHigherRank() {
        assertThat(code(groups.kick(BETA, pack, OTHER_BETA, Duration.ZERO))).isEqualTo("Group.NoPermission");
        assertThat(code(groups.kick(BETA, pack, ALPHA, Duration.ZERO))).isEqualTo("Group.NoPermission");
        assertThat(code(groups.promote(BETA, pack, OTHER_BETA, false))).isEqualTo("Group.NoPermission");
        assertThat(code(groups.promote(BETA, pack, ALPHA, false))).isEqualTo("Group.NoPermission");
        assertThat(groups.find(pack).orElseThrow().members()).hasSize(4);
        assertThat(rank(OTHER_BETA)).isEqualTo("beta");
    }

    @Test
    void nobodyRaisesAnyoneToTheirOwnRank() {
        assertThat(code(groups.promote(BETA, pack, CUB, true))).isEqualTo("Group.NoSuchRank");
        assertThat(rank(CUB)).isEqualTo("cub");

        assertThat(code(groups.promote(ALPHA, pack, CUB, true))).isEmpty();
        assertThat(rank(CUB)).isEqualTo("beta");
    }

    @Test
    void onlyTheOwnerHandsOverOrDisbands() {
        assertThat(code(groups.transfer(BETA, pack, CUB))).isEqualTo("Group.NotOwner");
        assertThat(code(groups.disband(BETA, pack))).isEqualTo("Group.NotOwner");
        assertThat(code(groups.transfer(ALPHA, pack, BETA))).isEmpty();
        assertThat(code(groups.disband(BETA, pack))).isEmpty();
    }

    @Test
    void theOwnerOfATypeWithOneRankStillRemovesMembers() {
        groups.register(new Group.Type("guild", "Guild", 0, List.of("member"), true, true, 0));
        String guild = groups.create(ALPHA, "guild", "Guild").value().id();
        groups.invite(ALPHA, guild, CUB);
        groups.accept(CUB, guild);

        assertThat(code(groups.kick(ALPHA, guild, CUB, Duration.ZERO))).isEmpty();
    }

    @Test
    void aPermissionForAnUnknownRankIsRefused() {
        assertThatThrownBy(() -> type(Map.of(Permission.KICK, "betta")))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("betta");
    }
}
