package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation.Kind;
import net.ofatech.helixcore.domain.model.individual.Individual;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A creature's hit on a player, judged by who answers for the creature. */
class CreatureHarmTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));
    private static final UUID BODY = UUID.fromString("00000000-0000-0000-0000-0000000000b0");

    private GroupService groups;
    private String clan;
    // The body is told apart by a ref for a summon, and by its id for a saved creature.
    private PlayerId summoner;
    private Individual record;
    // Live bodies of the members of befriended camps, and the group each camp is tied to.
    private final Map<UUID, String> befriended = new java.util.HashMap<>();
    private CreatureHarm<String> harm;

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(
                TestTables.fresh(),
                new MemoryGroupStore(),
                powers,
                (center, others, radius) -> Set.of(),
                Clock.systemUTC());
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 2, true, Map.of()));
        groups.register(
                new Group.Type("brawl", "Brawl", 0, List.of("member", "chief"), true, true, 0, 2, true, Map.of()));
        groups.wars(new WarRules() {
            @Override
            public boolean allowed() {
                return true;
            }

            @Override
            public int warningHours() {
                return 0;
            }

            @Override
            public int declaredAtOnce() {
                return 1;
            }
        });
        List.of(ANA, BO, CY).forEach(groups::load);
        harm = new CreatureHarm<>(
                ref -> ref.equals("summon") ? Optional.ofNullable(summoner) : Optional.empty(),
                body -> body.equals(BODY) ? Optional.ofNullable(record) : Optional.empty(),
                groups,
                body -> Optional.ofNullable(befriended.get(body)));
    }

    @Test
    void aPlayerTheirCreaturesAndAGroupsCreatureArePlayersOwnAndAWildOneIsNot() {
        assertThat(harm.playersOwn(ANA.value(), null, null)).isTrue();
        summoner = ANA;
        assertThat(harm.playersOwn(null, "summon", null)).isTrue();
        summoner = null;
        assertThat(harm.playersOwn(null, "wolf", BODY)).isFalse();

        record = creature(ANA);
        assertThat(harm.playersOwn(null, "wolf", BODY)).isTrue();
        record = creature((PlayerId) null).heldBy(group(BO, "clan", "Ash"), BO.value());
        assertThat(harm.playersOwn(null, "wolf", BODY)).isTrue();
    }

    private String group(PlayerId owner, String type, String name) {
        return groups.create(owner, type, name).value().id();
    }

    private void join(PlayerId owner, String group, PlayerId player) {
        groups.invite(owner, group, player);
        assertThat(groups.accept(player, group).isSuccess()).isTrue();
    }

    private static Individual creature(PlayerId owner) {
        return Individual.adopted(
                UUID.randomUUID(), owner == null ? null : owner.value(), "Wolf", null, BODY, "default");
    }

    private boolean summonSpares(PlayerId target) {
        return harm.spared(null, "summon", UUID.randomUUID(), target.value());
    }

    private boolean adoptedSpares(PlayerId target) {
        return harm.spared(null, "other", BODY, target.value());
    }

    @Test
    void aSummonAndAnAdoptedCreatureSpareWhomTheirOwnerMayNotHarm() {
        clan = group(ANA, "clan", "Ana Clan");
        join(ANA, clan, BO);
        summoner = ANA;
        record = creature(ANA);

        assertThat(summonSpares(BO)).isTrue();
        assertThat(adoptedSpares(BO)).isTrue();
        assertThat(summonSpares(CY)).isFalse();
        assertThat(adoptedSpares(CY)).isFalse();
    }

    @Test
    void alliesAreSparedAndWarIsNot() {
        String first = group(ANA, "clan", "Ana Clan");
        String second = group(BO, "clan", "Bo Clan");
        String third = group(CY, "clan", "Cy Clan");
        groups.offer(ANA, first, second, Kind.ALLY);
        groups.offer(BO, second, first, Kind.ALLY);
        groups.war(ANA, first, third);
        summoner = ANA;
        record = creature(ANA);

        assertThat(summonSpares(BO)).isTrue();
        assertThat(adoptedSpares(BO)).isTrue();
        assertThat(summonSpares(CY)).isFalse();
        assertThat(adoptedSpares(CY)).isFalse();
    }

    @Test
    void friendlyFireLetsTheCreatureHit() {
        clan = group(ANA, "brawl", "Brawlers");
        join(ANA, clan, BO);
        summoner = ANA;

        assertThat(summonSpares(BO)).isFalse();
    }

    @Test
    void aGroupsCreatureIsJudgedByTheGroup() {
        String first = group(ANA, "clan", "Ana Clan");
        String second = group(BO, "clan", "Bo Clan");
        record = creature(null).heldBy(first, ANA.value());

        assertThat(adoptedSpares(ANA)).isTrue();
        assertThat(adoptedSpares(BO)).isFalse();
        groups.offer(ANA, first, second, Kind.ALLY);
        groups.offer(BO, second, first, Kind.ALLY);
        assertThat(adoptedSpares(BO)).isTrue();
        groups.war(ANA, first, second);
        assertThat(adoptedSpares(BO)).isFalse();
    }

    @Test
    void aCreatureOfNobodyAndAnOwnersOwnAreLeftToTheGame() {
        summoner = ANA;
        record = creature(null);

        assertThat(adoptedSpares(BO)).isFalse();
        assertThat(summonSpares(ANA)).isFalse();
        assertThat(harm.spared(null, "other", UUID.randomUUID(), BO.value())).isFalse();
        assertThat(harm.spared(null, "other", null, BO.value())).isFalse();
    }

    @Test
    void thePlayerWhoAnswersForAHit() {
        summoner = ANA;
        record = creature(BO);

        assertThat(harm.answers(CY.value(), "summon", BODY)).contains(CY.value());
        assertThat(harm.answers(null, "summon", BODY)).contains(ANA.value());
        assertThat(harm.answers(null, "other", BODY)).contains(BO.value());
        record = creature(null).heldBy("some-group", ANA.value());
        assertThat(harm.answers(null, "other", BODY)).isEmpty();
    }

    private boolean hurtsNot(PlayerId hitter, boolean pvp) {
        return harm.sparedCreature(hitter.value(), "other", UUID.randomUUID(), "other", BODY, () -> pvp);
    }

    @Test
    void anothersAdoptedCreatureIsHurtOnlyWithPvpOnAndByWhomTheGroupsAllow() {
        clan = group(ANA, "clan", "Ana Clan");
        join(ANA, clan, BO);
        record = creature(ANA);

        assertThat(hurtsNot(CY, false)).as("stranger, pvp off").isTrue();
        assertThat(hurtsNot(CY, true)).as("stranger, pvp on").isFalse();
        assertThat(hurtsNot(BO, true)).as("groupmate, pvp on").isTrue();
        assertThat(hurtsNot(ANA, false)).as("the owner").isFalse();
    }

    @Test
    void anothersSummonIsCoveredTooAndSoIsAHitByACreature() {
        summoner = ANA;
        record = creature(CY);

        // Cy's saved creature strikes Ana's summon.
        assertThat(harm.sparedCreature(null, "other", BODY, "summon", UUID.randomUUID(), () -> false))
                .isTrue();
        assertThat(harm.sparedCreature(null, "other", BODY, "summon", UUID.randomUUID(), () -> true))
                .isFalse();
        record = creature(ANA);
        // Ana's own creature against Ana's summon.
        assertThat(harm.sparedCreature(null, "other", BODY, "summon", UUID.randomUUID(), () -> false))
                .isFalse();
    }

    @Test
    void aGroupsCreatureStrikesAnothersCreatureAsAMemberWould() {
        clan = group(BO, "clan", "Bo Clan");
        join(BO, clan, CY);
        record = creature(null).heldBy(clan, BO.value());
        summoner = ANA;

        assertThat(harm.sparedCreature(null, "other", BODY, "summon", UUID.randomUUID(), () -> false))
                .isTrue();
        assertThat(harm.sparedCreature(null, "other", BODY, "summon", UUID.randomUUID(), () -> true))
                .isFalse();
        summoner = CY;
        assertThat(harm.sparedCreature(null, "other", BODY, "summon", UUID.randomUUID(), () -> true))
                .isTrue();
    }

    private static final UUID CAMPER = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID OTHER_CAMPER = UUID.fromString("00000000-0000-0000-0000-0000000000c2");

    private boolean camperSpares(PlayerId target) {
        return harm.spared(null, "camper", CAMPER, target.value());
    }

    private boolean spareCamper(UUID player, String ref, UUID body) {
        return harm.sparedCreature(player, ref, body, "camper", CAMPER, () -> true);
    }

    @Test
    void aBefriendedCampAndItsGroupsMembersCannotHurtEachOther() {
        clan = group(ANA, "clan", "Ana Clan");
        join(ANA, clan, BO);
        assertThat(camperSpares(BO)).as("before the tie").isFalse();
        assertThat(spareCamper(BO.value(), "other", UUID.randomUUID()))
                .as("before the tie")
                .isFalse();

        befriended.put(CAMPER, clan);
        assertThat(camperSpares(BO)).isTrue();
        assertThat(camperSpares(CY)).as("a stranger").isFalse();
        assertThat(spareCamper(BO.value(), "other", UUID.randomUUID())).isTrue();
        assertThat(spareCamper(CY.value(), "other", UUID.randomUUID()))
                .as("a stranger")
                .isFalse();
        // A member's summon, and its own target.
        summoner = BO;
        assertThat(spareCamper(null, "summon", UUID.randomUUID()))
                .as("a member's summon")
                .isTrue();
        assertThat(harm.sparedCreature(null, "camper", CAMPER, "summon", UUID.randomUUID(), () -> true))
                .as("against a member's summon")
                .isTrue();
        summoner = CY;
        assertThat(spareCamper(null, "summon", UUID.randomUUID()))
                .as("a stranger's summon")
                .isFalse();
        assertThat(harm.sparedCreature(null, "camper", CAMPER, "summon", UUID.randomUUID(), () -> false))
                .as("a camp is wild to a stranger, with PvP off too")
                .isFalse();
        assertThat(harm.sparedCreature(null, "wolf", UUID.randomUUID(), "camper", CAMPER, () -> false))
                .as("a wild creature")
                .isFalse();
    }

    @Test
    void aBefriendedCampFollowsItsGroupsAlliancesWarsAndEnd() {
        String first = group(ANA, "clan", "Ana Clan");
        String second = group(BO, "clan", "Bo Clan");
        befriended.put(CAMPER, first);
        record = creature(null).heldBy(second, BO.value());
        assertThat(camperSpares(BO)).isFalse();
        assertThat(spareCamper(null, "other", BODY))
                .as("another group's creature")
                .isFalse();
        befriended.put(OTHER_CAMPER, second);
        assertThat(spareCamper(null, "other", OTHER_CAMPER)).isFalse();

        groups.offer(ANA, first, second, Kind.ALLY);
        groups.offer(BO, second, first, Kind.ALLY);
        assertThat(camperSpares(BO)).isTrue();
        assertThat(spareCamper(BO.value(), "other", UUID.randomUUID())).isTrue();
        assertThat(spareCamper(null, "other", BODY)).as("an ally's creature").isTrue();
        assertThat(spareCamper(null, "other", OTHER_CAMPER))
                .as("an ally's camp")
                .isTrue();

        groups.war(ANA, first, second);
        assertThat(camperSpares(BO)).isFalse();
        assertThat(spareCamper(BO.value(), "other", UUID.randomUUID())).isFalse();
        assertThat(spareCamper(null, "other", BODY)).isFalse();
        assertThat(spareCamper(null, "other", OTHER_CAMPER)).isFalse();

        record = creature(null).heldBy(first, ANA.value());
        befriended.put(OTHER_CAMPER, first);
        assertThat(spareCamper(null, "other", BODY))
                .as("its own group's creature")
                .isTrue();
        assertThat(spareCamper(null, "other", OTHER_CAMPER))
                .as("the group's other camp")
                .isTrue();
        assertThat(groups.disband(ANA, first).isSuccess()).isTrue();
        assertThat(camperSpares(ANA)).isFalse();
        assertThat(spareCamper(ANA.value(), "other", UUID.randomUUID())).isFalse();
        assertThat(spareCamper(null, "other", OTHER_CAMPER)).isFalse();
    }

    @Test
    void aWarLetsBothSidesHarmEvenForAMemberOfTheBefriendingGroup() {
        String second = group(BO, "clan", "Bo Clan");
        String first = group(ANA, "clan", "Ana Clan");
        join(ANA, first, BO);
        befriended.put(CAMPER, first);
        assertThat(camperSpares(BO)).isTrue();
        assertThat(spareCamper(BO.value(), "other", UUID.randomUUID())).isTrue();

        assertThat(groups.war(ANA, first, second).isSuccess()).isTrue();

        assertThat(camperSpares(BO)).as("the camp harms them").isFalse();
        assertThat(spareCamper(BO.value(), "other", UUID.randomUUID()))
                .as("they harm the camp")
                .isFalse();
    }

    @Test
    void aBefriendedCampOfAFriendlyFireGroupMayBeHit() {
        clan = group(ANA, "brawl", "Brawlers");
        befriended.put(CAMPER, clan);
        record = creature(null).heldBy(clan, ANA.value());

        assertThat(camperSpares(ANA)).isFalse();
        assertThat(spareCamper(ANA.value(), "other", UUID.randomUUID())).isFalse();
        assertThat(spareCamper(null, "other", BODY)).isFalse();
    }

    @Test
    void wildCreaturesAreNotCovered() {
        record = null;
        assertThat(hurtsNot(CY, false)).as("a wild victim").isFalse();
        record = creature(null);
        assertThat(hurtsNot(CY, false)).as("a saved creature of nobody").isFalse();
        summoner = ANA;
        assertThat(harm.sparedCreature(null, "other", UUID.randomUUID(), "summon", UUID.randomUUID(), () -> false))
                .as("a wild attacker")
                .isFalse();
    }
}
