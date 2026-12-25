package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.HarmRule;
import net.ofatech.helixcore.domain.model.group.Relation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What every part of groups does when two of them are on one side. */
class SideRuleTest {

    private static final PlayerId ANA = player(1);
    private static final PlayerId BO = player(2);
    private static final PlayerId CY = player(3);
    private static final PlayerId DEE = player(4);

    private final MemoryGroupStore store = new MemoryGroupStore();
    private final List<String> told = new ArrayList<>();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private GroupService groups;
    private String ana;
    private String bo;
    private String cy;
    private String dee;
    private String pact;

    private static PlayerId player(int number) {
        return PlayerId.of(new UUID(0, number));
    }

    private GroupService service() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService service = new GroupService(
                TestTables.fresh(), store, powers, (center, others, radius) -> Set.copyOf(others), new Clock() {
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
        service.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 2, true, Map.of()));
        List.of(ANA, BO, CY, DEE).forEach(service::load);
        Sides.byFaction(service);
        return service;
    }

    @BeforeEach
    void start() {
        groups = service();
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        cy = groups.create(CY, "clan", "Cy Clan").value().id();
        dee = groups.create(DEE, "clan", "Dee Clan").value().id();
        groups.factions().invite(ANA, ana, bo, "Pact");
        pact = groups.factions().accept(BO, bo, ana).value().id();
    }

    private void war() {
        assertThat(groups.war(ANA, ana, dee).isSuccess()).isTrue();
        now = now.plus(Duration.ofDays(3));
    }

    @Test
    void aSideHasItsGroupsAndItsName() {
        war();

        assertThat(groups.groupsOf(pact)).extracting(Group::id).containsExactlyInAnyOrder(ana, bo);
        assertThat(groups.sideName(pact)).isEqualTo("Pact");
        assertThat(groups.relations(bo)).hasSize(1);
        assertThat(groups.between(bo, dee)).isPresent();
        assertThat(groups.harm(BO, DEE)).isEqualTo(HarmRule.WAR);
    }

    @Test
    void groupsOnOneSideAreNotAtWar() {
        war();

        assertThat(groups.between(ana, bo)).isEmpty();
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SERVER_RULES);
    }

    @Test
    void aSideOffersItselfNothing() {
        assertThat(groups.offer(ANA, ana, bo, Relation.Kind.ALLY).error().code())
                .isEqualTo("Group.SameSide");
        assertThat(groups.war(ANA, ana, bo).error().code()).isEqualTo("Group.SameSide");
        assertThat(groups.rival(ANA, ana, bo).error().code()).isEqualTo("Group.SameSide");
        assertThat(groups.wars()).isEmpty();
    }

    @Test
    void endingAnAllianceTakesTheSidesOfferBack() {
        groups.offer(ANA, ana, dee, Relation.Kind.ALLY);

        groups.unally(BO, bo, dee);

        assertThat(groups.offer(DEE, dee, ana, Relation.Kind.ALLY).value().accepted())
                .isFalse();
    }

    @Test
    void aMemberGroupThatDisbandsLeavesTheSidesWar() {
        groups.factions().invite(ANA, ana, cy, "");
        groups.factions().accept(CY, cy, ana);
        war();

        groups.disband(BO, bo);

        assertThat(groups.wars()).hasSize(1);
        assertThat(groups.between(cy, dee)).isPresent();
    }

    @Test
    void partnersSeeEveryGroupOnTheSide() {
        groups.offer(ANA, ana, dee, Relation.Kind.PARTNER);
        groups.offer(DEE, dee, ana, Relation.Kind.PARTNER);
        groups.benefits(BO, bo, dee, Set.of(Relation.Benefit.ONLINE));
        groups.benefits(DEE, dee, bo, Set.of(Relation.Benefit.ONLINE));

        assertThat(groups.partnersOnline(DEE, dee)).containsExactlyInAnyOrder(ANA.value(), BO.value());
    }

    @Test
    void anOfferOfTheSideIsAcceptedThroughAnyMemberOfIt() {
        groups.invite(BO, bo, CY);
        groups.accept(CY, bo);
        groups.offer(ANA, ana, dee, Relation.Kind.ALLY);
        DiplomacyCommands commands = new DiplomacyCommands(groups, player -> true, Clock.systemUTC());

        assertThat(commands.ally(DEE, CY, "Cy", "")).contains("allies now");
    }

    @Test
    void everyGroupOnTheSideHearsOfItsWar() {
        RelationNews news = new RelationNews(groups, (player, title, text) -> told.add(player.value() + " " + text));
        groups.onRelation(news::changed);

        war();

        assertThat(told).anyMatch(line -> line.startsWith(BO.value() + " Pact declared war on Dee Clan."));
    }

    @Test
    void aSidesWarSurvivesARestart() {
        war();

        groups = service();

        assertThat(groups.relations(bo)).hasSize(1);
        assertThat(groups.sideName(pact)).isEqualTo("Pact");
    }
}
