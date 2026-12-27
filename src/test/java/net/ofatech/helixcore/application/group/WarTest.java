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
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** War between groups, and who can hurt whom. */
class WarTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));
    private static final PlayerId DEE = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000004"));

    private final MemoryGroupStore store = new MemoryGroupStore();
    private final List<String> heard = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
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
        service.tellWaiting((player, text) -> told.add(text));
        List.of(ANA, BO, CY, DEE).forEach(service::load);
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
    void aGroupIsItsOwnSide() {
        assertThat(groups.sideId(ana)).isEqualTo(ana);
        assertThat(groups.sideName(ana)).isEqualTo("Ana Clan");
        assertThat(groups.sideName("nobody")).isEmpty();
        assertThat(groups.groupsOf(ana)).extracting(Group::id).containsExactly(ana);
        assertThat(groups.groupsOf("nobody")).isEmpty();
    }

    @Test
    void theRelationOfTwoGroupsIsFoundFromEither() {
        assertThat(groups.between(ana, bo)).isEmpty();

        groups.war(ANA, ana, bo);

        assertThat(groups.between(ana, bo)).map(Relation::kind).contains(Kind.WAR);
        assertThat(groups.between(bo, ana)).isEqualTo(groups.between(ana, bo));
        assertThat(groups.between(ana, cy)).isEmpty();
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

        assertThat(new DiplomacyCommands(groups, player -> true, java.time.Clock.systemUTC()).peace(BO, ANA, "Ana", ""))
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

        assertThat(new DiplomacyCommands(groups, player -> true, java.time.Clock.systemUTC()).peace(BO, ANA, "Ana", ""))
                .isEqualTo("Ana offers Bo Clan peace from several groups: Ana Clan, Ana Second. Add --group=<name> to"
                        + " choose one.");
        assertThat(groups.wars()).hasSize(2);
    }

    @Test
    void aSideDeclaresOneWarAtATime() {
        groups.war(ANA, ana, bo);

        var second = groups.war(ANA, ana, cy);
        assertThat(second.isSuccess()).as("refused at the limit").isFalse();
        assertThat(second.error().code()).isEqualTo("Group.TooManyWars");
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

    private void join(PlayerId owner, String groupId, PlayerId player) {
        groups.invite(owner, groupId, player);
        assertThat(groups.accept(player, groupId).isSuccess()).isTrue();
        after(Duration.ofMinutes(1));
    }

    /** Dee's main group is Ana's clan, and Cy's clan the other; Bo's is at war with Ana's. */
    private Relation deeInAWar() {
        join(ANA, ana, DEE);
        join(CY, cy, DEE);
        return groups.war(BO, bo, ana).value();
    }

    private String mainOf(PlayerId player) {
        return groups.of(player).map(Group::name).orElse("none");
    }

    @Test
    void theMainGroupDecidesForAPlayerInBothGroupsOfAWar() {
        warningHours = 0;
        join(ANA, ana, DEE);
        join(CY, cy, DEE);
        ally(CY, cy, BO, bo);
        assertThat(groups.war(CY, cy, ana).isSuccess()).isTrue();

        assertThat(groups.harm(CY, DEE)).isEqualTo(HarmRule.WAR);
        assertThat(groups.harm(DEE, CY)).isEqualTo(HarmRule.WAR);
        assertThat(groups.harm(ANA, DEE)).isEqualTo(HarmRule.SHARED_GROUP);
        assertThat(groups.harm(DEE, BO)).as("an ally of the other group").isEqualTo(HarmRule.SERVER_RULES);

        groups.mainByAdmin(DEE, cy);

        assertThat(groups.harm(ANA, DEE)).isEqualTo(HarmRule.WAR);
        assertThat(groups.harm(CY, DEE)).isEqualTo(HarmRule.SHARED_GROUP);
        assertThat(groups.harm(DEE, BO)).isEqualTo(HarmRule.ALLIED);
    }

    @Test
    void theMainGroupIsLockedFromTheDeclarationOn() {
        String second = groups.create(ANA, "clan", "Ana Second").value().id();
        groups.war(CY, cy, second);

        assertThat(groups.main(ANA, second).error().code()).isEqualTo("Group.MainLocked");
        assertThat(groups.main(ANA, bo).error().code()).isEqualTo("Group.NotMember");
        assertThat(groups.main(ANA, ana).isSuccess()).as("it is already").isTrue();
        assertThat(groups.mainByAdmin(ANA, second).isSuccess()).isTrue();
        assertThat(mainOf(ANA)).isEqualTo("Ana Second");
    }

    @Test
    void whoLeavesDuringAWarHasNoMainGroupUntilItEnds() {
        warningHours = 0;
        Relation war = deeInAWar();
        assertThat(groups.harm(BO, DEE)).isEqualTo(HarmRule.WAR);

        groups.leave(DEE);

        assertThat(mainOf(DEE)).isEqualTo("none");
        assertThat(groups.waiting(DEE).orElseThrow().wars()).containsExactly(war.id());
        assertThat(groups.harm(BO, DEE)).as("no side").isEqualTo(HarmRule.SERVER_RULES);
        assertThat(groups.selected(DEE).orElseThrow().id()).isEqualTo(cy);
        groups.create(DEE, "party", "Dee Party");
        join(ANA, ana, DEE);
        assertThat(mainOf(DEE)).as("a group founded or joined meanwhile").isEqualTo("none");
        assertThat(groups.main(DEE, cy).error().code()).isEqualTo("Group.MainLocked");
        assertThat(groups.mainByAdmin(DEE, cy).isSuccess()).isTrue();
        assertThat(mainOf(DEE)).isEqualTo("Cy Clan");
        assertThat(groups.waiting(DEE)).isEmpty();
    }

    @Test
    void losingAPeacefulMainGroupWaitsForTheWarOfAnother() {
        join(CY, cy, DEE);
        join(ANA, ana, DEE);
        Relation war = groups.war(BO, bo, ana).value();

        groups.kick(CY, cy, DEE, Duration.ZERO);

        assertThat(mainOf(DEE)).isEqualTo("none");
        assertThat(groups.waiting(DEE).orElseThrow().wars()).containsExactly(war.id());
    }

    @Test
    void theLongestHeldGroupBecomesMainWhenTheWarsEnd() {
        List<Group.Change> changes = new ArrayList<>();
        Relation first = deeInAWar();
        groups.war(CY, cy, ana);
        groups.leave(DEE);
        groups.create(DEE, "party", "Dee Party");
        groups.onChange(changes::add);

        groups.endWarByAdmin(first.id());
        assertThat(mainOf(DEE)).as("one war is left").isEqualTo("none");
        groups.peace(CY, cy, ana);
        groups.peace(ANA, ana, cy);

        assertThat(mainOf(DEE)).isEqualTo("Cy Clan");
        assertThat(groups.waiting(DEE)).isEmpty();
        assertThat(changes).containsExactly(new Group.Change(Group.Change.Kind.MAIN, DEE.value(), cy));
    }

    @Test
    void disbandingEndsTheWarAndTheWait() {
        deeInAWar();
        groups.leave(DEE);

        groups.disband(BO);
        assertThat(mainOf(DEE)).isEqualTo("Cy Clan");

        groups.war(CY, cy, ana);
        groups.disband(CY);
        assertThat(groups.waiting(DEE)).as("the war ended with their group").isEmpty();
    }

    @Test
    void theLastMemberLeavingEndsTheWaitToo() {
        deeInAWar();
        groups.leave(DEE);

        groups.leave(BO);

        assertThat(mainOf(DEE)).isEqualTo("Cy Clan");
    }

    @Test
    void leavingEverythingKeepsTheDailyLimit() {
        join(ANA, ana, DEE);
        join(CY, cy, DEE);
        groups.main(DEE, cy);
        groups.leave(DEE, ana);
        groups.leave(DEE, cy);
        assertThat(groups.waiting(DEE)).isEmpty();
        assertThat(told).isEmpty();
        groups = service();
        groups.tick();

        join(ANA, ana, DEE);
        join(CY, cy, DEE);

        assertThat(mainOf(DEE)).isEqualTo("Ana Clan");
        assertThat(groups.main(DEE, cy).error().code()).isEqualTo("Group.MainTooSoon");
        after(Duration.ofHours(24));
        assertThat(groups.main(DEE, cy).isSuccess()).isTrue();
    }

    @Test
    void waitingSurvivesARestart() {
        deeInAWar();
        groups.leave(DEE);
        var waiting = groups.waiting(DEE);

        groups = service();
        assertThat(waiting).isPresent();
        assertThat(groups.waiting(DEE)).isEqualTo(waiting);
        assertThat(mainOf(DEE)).isEqualTo("none");

        store.saved = new SavedGroups(store.saved.groups(), List.of(), store.saved.waiting());
        groups = service();
        assertThat(groups.waiting(DEE)).as("the war is gone").isEmpty();
        assertThat(mainOf(DEE)).isEqualTo("Cy Clan");
    }

    @Test
    void whoLosesTheirMainGroupIsToldWhy() {
        deeInAWar();
        String why = "You lost your main group during a war. You get a new one when this war ends: Bo Clan against"
                + " Ana Clan. Until then your group bonuses are paused.";

        groups.leave(DEE);
        groups.tick();
        assertThat(told).containsExactly(why);
        assertThat(groups.waitingText(DEE)).contains(why);
        assertThat(groups.waitingText(ANA)).isEmpty();

        groups.forget(DEE);
        groups.load(DEE);
        assertThat(told).as("again when they join").containsExactly(why, why);

        join(CY, cy, BO);
        groups.mainByAdmin(BO, cy);
        groups.forget(BO);
        told.clear();
        groups.kick(CY, cy, BO, Duration.ZERO);
        assertThat(told).as("offline").isEmpty();
        groups.load(BO);
        assertThat(told).containsExactly(why);
    }

    @Test
    void everyWarTheyWaitForIsNamed() {
        deeInAWar();
        groups.war(CY, cy, ana);

        groups.leave(DEE);

        assertThat(groups.waitingText(DEE).orElseThrow())
                .contains("when these wars end: ")
                .contains("Bo Clan against Ana Clan")
                .contains("Cy Clan against Ana Clan");
    }

    @Test
    void anOfferToSomeoneWithoutAMainGroupSaysSo() {
        deeInAWar();
        groups.leave(DEE);

        assertThat(new DiplomacyCommands(groups, player -> true, java.time.Clock.systemUTC()).ally(BO, DEE, "Dee", ""))
                .isEqualTo("Dee has no main group now. Add --group=<name> to name one of their groups.");
    }
}
