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
import net.ofatech.helixcore.api.FactionsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Faction;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.HarmRule;
import net.ofatech.helixcore.domain.model.group.Relation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What being in a faction does to wars, relationships and harm. */
class FactionSidesTest {

    private static final PlayerId ANA = player(1);
    private static final PlayerId BO = player(2);
    private static final PlayerId CY = player(3);
    private static final PlayerId DEE = player(4);

    private final MemoryGroupStore store = new MemoryGroupStore();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private GroupService groups;
    private FactionsApi factions;
    private String ana;
    private String bo;
    private String cy;
    private String dee;

    private static PlayerId player(int number) {
        return PlayerId.of(new UUID(0, number));
    }

    @BeforeEach
    void found() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(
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
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, Map.of()));
        groups.register(
                new Group.Type("horde", "Horde", 0, List.of("member", "chief"), true, true, 0, 3, true, Map.of()));
        List.of(ANA, BO, CY, DEE).forEach(groups::load);
        factions = groups.factions();
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        cy = groups.create(CY, "clan", "Cy Clan").value().id();
        dee = groups.create(DEE, "clan", "Dee Clan").value().id();
    }

    private Faction pact() {
        factions.invite(ANA, ana, bo, "Pact").value();
        return factions.accept(BO, bo, ana).value();
    }

    @Test
    void theFactionIsTheSideOfItsGroups() {
        Faction pact = pact();

        assertThat(groups.sideId(ana)).isEqualTo(pact.id());
        assertThat(groups.sideId(bo)).isEqualTo(pact.id());
        assertThat(groups.sideId(cy)).isEqualTo(cy);
        assertThat(groups.sideName(pact.id())).isEqualTo("Pact");
    }

    @Test
    void joiningAtWarIsRefused() {
        groups.war(CY, cy, ana).value();
        factions.invite(ANA, ana, bo, "Pact").value();

        assertThat(factions.accept(BO, bo, ana).error().code()).isEqualTo("Faction.AtWar");
        factions.invite(DEE, dee, cy, "Other").value();
        assertThat(factions.accept(CY, cy, dee).error().code()).isEqualTo("Faction.AtWar");
        assertThat(factions.all()).isEmpty();
    }

    @Test
    void leavingRemovingAndHandingOverAtWarAreRefused() {
        pact();
        groups.war(CY, cy, bo).value();

        assertThat(factions.leave(BO, bo).error().code()).isEqualTo("Faction.AtWar");
        assertThat(factions.remove(ANA, ana, bo).error().code()).isEqualTo("Faction.AtWar");
        assertThat(factions.lead(ANA, ana, bo).error().code()).isEqualTo("Faction.AtWar");
        assertThat(factions.all()).hasSize(1);
    }

    @Test
    void aFactionsWarKeepsTheMainGroupOfEveryMemberGroup() {
        String spare = groups.create(BO, "clan", "Spare Clan").value().id();
        pact();
        groups.war(CY, cy, ana).value();

        assertThat(groups.main(BO, spare).error().code()).isEqualTo("Group.MainLocked");
    }

    @Test
    void onlyTheLeadingGroupDecidesForTheFaction() {
        pact();

        assertThat(groups.war(BO, bo, cy).error().code()).isEqualTo("Faction.NotLead");
        assertThat(groups.offer(BO, bo, cy, Relation.Kind.ALLY).error().code()).isEqualTo("Faction.NotLead");
        assertThat(groups.rival(BO, bo, cy).error().code()).isEqualTo("Faction.NotLead");
        assertThat(groups.war(ANA, ana, cy).value().by()).isEqualTo(groups.sideId(ana));
    }

    @Test
    void groupsOfOneFactionCannotHurtEachOther() {
        pact();

        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SHARED_FACTION);
        assertThat(groups.protectedFrom(ANA, BO)).isTrue();
        assertThat(groups.harm(ANA, CY)).isEqualTo(HarmRule.SERVER_RULES);
    }

    @Test
    void friendlyFireInAFactionStays() {
        groups.disband(BO, bo).value();
        bo = groups.create(BO, "horde", "Bo Horde").value().id();
        pact();

        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SERVER_RULES);
    }

    @Test
    void joiningEndsTheGroupsOwnRelationsAndOffers() {
        groups.offer(BO, bo, cy, Relation.Kind.ALLY).value();
        groups.offer(CY, cy, bo, Relation.Kind.ALLY).value();
        groups.offer(DEE, dee, ana, Relation.Kind.PARTNER).value();

        pact();

        assertThat(groups.between(bo, cy)).isEmpty();
        assertThat(groups.offers(ANA, ana)).isEmpty();
        assertThat(store.saved.relations()).isEmpty();
    }

    @Test
    void theFoundersOwnRelationsEndToo() {
        groups.offer(ANA, ana, cy, Relation.Kind.ALLY).value();
        groups.offer(CY, cy, ana, Relation.Kind.ALLY).value();

        pact();

        assertThat(store.saved.relations()).isEmpty();
    }

    @Test
    void whatTheFactionSharedIsSharedByTheLastGroup() {
        pact();
        groups.offer(ANA, ana, cy, Relation.Kind.PARTNER).value();
        groups.offer(CY, cy, ana, Relation.Kind.PARTNER).value();
        groups.benefits(ANA, ana, cy, Set.of(Relation.Benefit.ONLINE)).value();
        groups.benefits(CY, cy, ana, Set.of(Relation.Benefit.ONLINE)).value();

        factions.leave(BO, bo).value();

        assertThat(groups.partnersOnline(CY, cy)).containsExactly(ANA.value());
    }

    @Test
    void aWarThatIsBeingFoughtIsNotAnnouncedAgain() {
        pact();
        groups.war(ANA, ana, cy).value();
        List<Relation.Step> heard = new ArrayList<>();
        now = now.plus(Duration.ofDays(3));
        groups.tick();
        groups.onRelation(change -> heard.add(change.step()));

        groups.disband(BO, bo).value();
        groups.tick();

        assertThat(heard).isEmpty();
    }

    @Test
    void theLastInviteeGoneLeavesTheWarToWhoRemains() {
        pact();
        groups.war(CY, cy, ana).value();

        groups.leave(BO, bo).value();

        assertThat(groups.waiting(BO)).isPresent();
    }

    @Test
    void theLastGroupInheritsTheWarAndWhoWaitedStillWaits() {
        Faction pact = pact();
        Relation war = groups.war(CY, cy, ana).value();

        groups.disband(BO, bo).value();

        assertThat(factions.all()).isEmpty();
        Relation next = groups.wars().getFirst();
        assertThat(groups.wars()).hasSize(1);
        assertThat(next.has(ana)).isTrue();
        assertThat(next.has(pact.id())).isFalse();
        assertThat(next.since()).isEqualTo(war.since());
        assertThat(next.by()).isEqualTo(cy);
        assertThat(groups.waiting(BO).orElseThrow().wars()).containsExactly(next.id());
        groups.tick();
        assertThat(groups.waiting(BO)).isPresent();
        assertThat(store.saved.relations()).containsExactly(next);
        assertThat(store.saved.factions()).isEmpty();
    }

    @Test
    void aWarTheFactionDeclaredStaysDeclaredByTheLastGroup() {
        pact();
        groups.war(ANA, ana, cy).value();

        groups.disband(ANA, ana).value();

        assertThat(groups.wars().getFirst().by()).isEqualTo(bo);
    }

    @Test
    void anOfferTheFactionMadeIsTheLastGroups() {
        pact();
        groups.offer(ANA, ana, cy, Relation.Kind.ALLY).value();

        factions.leave(BO, bo).value();

        List<Relation.Offer> offers = new ArrayList<>(groups.offers(CY, cy));
        assertThat(offers).extracting(Relation.Offer::from).containsExactly(ana);
    }

    @Test
    void aFactionEndedByAnAdminDropsItsRelations() {
        Faction pact = pact();
        groups.war(CY, cy, ana).value();

        factions.end(pact.id()).value();

        assertThat(groups.wars()).isEmpty();
        assertThat(store.saved.relations()).isEmpty();
    }

    private Faction three() {
        pact();
        factions.invite(ANA, ana, cy, "").value();
        return factions.accept(CY, cy, ana).value();
    }

    @Test
    void anAdminEndingAFactionAtWarSettlesThoseWhoWaited() {
        Faction three = three();
        groups.war(DEE, dee, ana).value();
        groups.leave(BO, bo).value();
        assertThat(groups.waiting(BO)).isPresent();

        factions.end(three.id()).value();

        assertThat(groups.waiting(BO)).isEmpty();
    }

    @Test
    void atWarNobodyLeavesAFactionOfThreeButAGroupCanDisband() {
        Faction three = three();
        groups.war(DEE, dee, ana).value();

        assertThat(factions.leave(BO, bo).error().code()).isEqualTo("Faction.AtWar");
        assertThat(factions.leave(ANA, ana).error().code()).isEqualTo("Faction.AtWar");
        groups.disband(BO, bo).value();

        assertThat(groups.wars())
                .singleElement()
                .satisfies(war -> assertThat(war.has(three.id())).isTrue());
        assertThat(groups.waiting(BO)).isPresent();
        assertThat(factions.leave(CY, cy).error().code()).isEqualTo("Faction.AtWar");
    }

    @Test
    void aGroupWhoseFactionCannotBeReadStartsNothingNew() {
        store.heldBack.add(bo);

        assertThat(groups.war(BO, bo, cy).error().code()).isEqualTo("Faction.Damaged");
        assertThat(groups.war(CY, cy, bo).error().code()).isEqualTo("Faction.Damaged");
        assertThat(groups.rival(BO, bo, cy).error().code()).isEqualTo("Faction.Damaged");
        assertThat(groups.offer(CY, cy, bo, Relation.Kind.ALLY).error().code()).isEqualTo("Faction.Damaged");
    }
}
