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
import net.ofatech.helixcore.domain.model.group.Relation.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** War between groups, and who can hurt whom. */
class WarTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private final MemoryGroupStore store = new MemoryGroupStore();
    private final List<String> heard = new ArrayList<>();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private boolean allowed = true;
    private int warningHours = 24;
    private int declaredAtOnce = 1;
    private GroupService groups;
    private String ana;
    private String bo;
    private String cy;

    @BeforeEach
    void start() {
        groups = service();
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        cy = groups.create(CY, "clan", "Cy Clan").value().id();
    }

    private GroupService service() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService service =
                new GroupService(TestTables.fresh(), store, powers, (center, others, radius) -> Set.of(), new Clock() {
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
        service.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 2, true, Map.of()));
        service.wars(new WarRules() {
            @Override
            public boolean allowed() {
                return allowed;
            }

            @Override
            public int warningHours() {
                return warningHours;
            }

            @Override
            public int declaredAtOnce() {
                return declaredAtOnce;
            }
        });
        service.onRelation(
                change -> heard.add(change.step() + " " + change.relation().kind()));
        List.of(ANA, BO, CY).forEach(service::load);
        return service;
    }

    private void after(Duration time) {
        now = now.plus(time);
    }

    private void ally(PlayerId one, String first, PlayerId other, String second) {
        groups.offer(one, first, second, Kind.ALLY);
        groups.offer(other, second, first, Kind.ALLY);
    }

    /** Ana and Bo, each with a clan as their main group, are also in Cy's party. */
    private void shareAParty() {
        String party = groups.create(CY, "party", "Shared").value().id();
        for (PlayerId player : List.of(ANA, BO)) {
            groups.invite(CY, party, player);
            assertThat(groups.accept(player, party).isSuccess()).isTrue();
        }
    }

    @Test
    void warStartsAfterTheWarning() {
        ally(ANA, ana, BO, bo);
        shareAParty();

        Relation war = groups.war(ANA, ana, bo).value();

        assertThat(war.by()).isEqualTo(ana);
        assertThat(war.fightsFrom() - war.since())
                .isEqualTo(Duration.ofHours(24).toSeconds());
        after(Duration.ofHours(24).minusMinutes(1));
        groups.tick();
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SHARED_GROUP);
        assertThat(heard).doesNotContain("FIGHTING WAR");

        after(Duration.ofMinutes(1));
        assertThat(groups.harm(ANA, BO)).as("without waiting for a tick").isEqualTo(HarmRule.WAR);
        assertThat(groups.harm(BO, ANA)).isEqualTo(HarmRule.WAR);
        assertThat(groups.protectedFrom(ANA, BO)).isFalse();
        groups.tick();
        groups.tick();
        assertThat(heard).filteredOn("FIGHTING WAR"::equals).hasSize(1);
    }

    @Test
    void theFirstRuleThatFitsDecides() {
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SERVER_RULES);
        ally(ANA, ana, BO, bo);
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.ALLIED);
        assertThat(groups.protectedFrom(ANA, BO)).isTrue();
        shareAParty();
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SHARED_GROUP);
        assertThat(groups.protectedFrom(ANA, BO)).isTrue();
        assertThat(groups.harm(ANA, ANA)).isEqualTo(HarmRule.SERVER_RULES);
        warningHours = 0;
        groups.war(ANA, ana, bo);
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.WAR);
    }

    @Test
    void bothTypesMustAllowWar() {
        String party = groups.create(CY, "party", "Cy Party").value().id();

        assertThat(groups.war(ANA, ana, party).error().code()).isEqualTo("Group.NoWar");
        assertThat(groups.war(CY, party, ana).error().code()).isEqualTo("Group.NoWar");
        assertThat(groups.war(CY, ana, bo).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.wars()).isEmpty();
    }

    @Test
    void declaringOnAnAllyEndsTheAllianceFirst() {
        ally(ANA, ana, BO, bo);

        groups.war(ANA, ana, bo);

        assertThat(heard).containsExactly("MADE ALLY", "ENDED ALLY", "MADE WAR");
        assertThat(groups.offer(BO, bo, ana, Kind.ALLY).error().code()).isEqualTo("Group.AtWar");
        assertThat(groups.rival(BO, bo, ana).error().code()).isEqualTo("Group.AtWar");
        assertThat(groups.war(BO, bo, ana).error().code()).isEqualTo("Group.AtWar");
        assertThat(groups.end(ANA, ana, bo).error().code()).isEqualTo("Group.AtWar");
        assertThat(groups.relations(ana)).extracting(Relation::kind).containsExactly(Kind.WAR);
    }

    @Test
    void peaceNeedsBothAndLeavesThemNeutral() {
        assertThat(groups.peace(ANA, ana, bo).error().code()).isEqualTo("Group.NoRelation");
        groups.war(ANA, ana, bo);

        assertThat(groups.peace(ANA, ana, bo).value().accepted()).isFalse();
        assertThat(groups.wars()).hasSize(1);
        assertThat(groups.offers(BO, bo)).hasSize(1);
        assertThat(groups.peace(BO, bo, ana).value().accepted()).isTrue();

        assertThat(groups.relations(ana)).isEmpty();
        assertThat(groups.offers(BO, bo)).isEmpty();
        assertThat(store.saved.relations()).isEmpty();
        assertThat(heard).containsExactly("MADE WAR", "ENDED WAR");
    }

    @Test
    void theOnlyPeaceOfferIsAcceptedWhicheverGroupItCameFrom() {
        String second = groups.create(ANA, "clan", "Ana Second").value().id();
        groups.war(BO, bo, second);
        groups.peace(ANA, second, bo);

        assertThat(new AllianceCommands(groups).peace(BO, ANA, "Ana", ""))
                .isEqualTo("Bo Clan and Ana Second are at peace now.");
        assertThat(groups.wars()).isEmpty();
    }

    @Test
    void severalPeaceOffersAreListed() {
        declaredAtOnce = 0;
        String second = groups.create(ANA, "clan", "Ana Second").value().id();
        for (String theirs : List.of(ana, second)) {
            groups.war(BO, bo, theirs);
            groups.peace(ANA, theirs, bo);
        }

        assertThat(new AllianceCommands(groups).peace(BO, ANA, "Ana", ""))
                .isEqualTo("Ana offers Bo Clan peace from several groups: Ana Clan, Ana Second. Add --group=<name> to"
                        + " choose one.");
        assertThat(groups.wars()).hasSize(2);
    }

    @Test
    void aSideDeclaresOneWarAtATime() {
        groups.war(ANA, ana, bo);

        assertThat(groups.war(ANA, ana, cy).error().code()).isEqualTo("Group.TooManyWars");
        assertThat(groups.war(BO, bo, cy).isSuccess())
                .as("being declared on does not count")
                .isTrue();
        declaredAtOnce = 0;
        assertThat(groups.war(ANA, ana, cy).isSuccess()).as("no limit").isTrue();
    }

    @Test
    void warEndsWithEitherGroup() {
        groups.war(ANA, ana, bo);
        groups.disband(BO);
        assertThat(groups.wars()).isEmpty();

        groups.war(ANA, ana, cy);
        groups.disband(ANA);
        assertThat(groups.wars()).isEmpty();
        assertThat(heard).containsExactly("MADE WAR", "ENDED WAR", "MADE WAR", "ENDED WAR");
    }

    @Test
    void anAdminEndsAnyWar() {
        ally(BO, bo, CY, cy);
        Relation alliance = groups.relations(bo).getFirst();
        Relation war = groups.war(ANA, ana, bo).value();
        groups.peace(ANA, ana, bo);

        assertThat(groups.endWarByAdmin(alliance.id()).error().code())
                .as("only wars")
                .isEqualTo("Group.NoRelation");
        assertThat(groups.endWarByAdmin(war.id()).value()).isEqualTo(war);

        assertThat(groups.wars()).isEmpty();
        assertThat(groups.offers(BO, bo)).as("the offer of peace went with it").isEmpty();
        assertThat(groups.endWarByAdmin(war.id()).error().code()).isEqualTo("Group.NoRelation");
    }

    @Test
    void switchingWarsOffEndsThemAll() {
        groups.war(ANA, ana, bo);
        groups.war(BO, bo, cy);
        ally(ANA, ana, CY, cy);
        allowed = false;

        groups.tick();

        assertThat(groups.wars()).isEmpty();
        assertThat(heard).filteredOn("ENDED WAR"::equals).hasSize(2);
        assertThat(groups.relations(ana)).extracting(Relation::kind).containsExactly(Kind.ALLY);
        assertThat(groups.war(ANA, ana, bo).error().code()).isEqualTo("Group.NoWar");
    }

    @Test
    void changingTheWarningLeavesDeclaredWarsAlone() {
        Relation war = groups.war(ANA, ana, bo).value();
        warningHours = 0;

        groups.tick();

        assertThat(groups.wars()).containsExactly(war);
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SERVER_RULES);
    }

    @Test
    void aWarSurvivesARestart() {
        Relation war = groups.war(ANA, ana, bo).value();
        after(Duration.ofHours(1));
        groups = service();
        assertThat(groups.wars()).containsExactly(war);
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SERVER_RULES);

        after(Duration.ofHours(23));
        groups = service();
        heard.clear();
        groups.tick();

        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.WAR);
        assertThat(heard).as("it started while the server was off").isEmpty();
    }
}
