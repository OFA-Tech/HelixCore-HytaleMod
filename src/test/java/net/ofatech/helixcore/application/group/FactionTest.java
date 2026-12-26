package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Founding, joining, leaving and leading factions. */
class FactionTest {

    private static final PlayerId ANA = player(1);
    private static final PlayerId BO = player(2);
    private static final PlayerId CY = player(3);
    private static final PlayerId DEE = player(4);

    private final MemoryGroupStore store = new MemoryGroupStore();
    private final List<String> heard = new ArrayList<>();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private GroupService groups;
    private FactionsApi factions;
    private String ana;
    private String bo;
    private String cy;

    private static PlayerId player(int number) {
        return PlayerId.of(new UUID(0, number));
    }

    private GroupService start() {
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
        return service;
    }

    @BeforeEach
    void found() {
        groups = start();
        factions = groups.factions();
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        cy = groups.create(CY, "clan", "Cy Clan").value().id();
        factions.onChange(change -> heard.add(change.step().toString()));
    }

    private Faction pact() {
        factions.invite(ANA, ana, bo, "Pact").value();
        return factions.accept(BO, bo, ana).value();
    }

    private Faction three() {
        pact();
        now = now.plusSeconds(10);
        factions.invite(ANA, ana, cy, "").value();
        return factions.accept(CY, cy, ana).value();
    }

    // Group ids are random, so the one that joins first is made the one with the later id: an order that ignores
    // join times then picks the other one every time.
    private String longestStandingFirst() {
        boolean boFirst = bo.compareTo(cy) > 0;
        String first = boFirst ? bo : cy;
        String second = boFirst ? cy : bo;
        factions.invite(ANA, ana, first, "Pact").value();
        factions.accept(boFirst ? BO : CY, first, ana).value();
        now = now.plusSeconds(10);
        factions.invite(ANA, ana, second, "").value();
        factions.accept(boFirst ? CY : BO, second, ana).value();
        return first;
    }

    @Test
    void foundingNeedsBoth() {
        assertThat(factions.invite(ANA, ana, bo, " Pact ").value()).isEqualTo(new Faction.Invite(ana, bo, "", "Pact"));
        assertThat(factions.all()).isEmpty();
        assertThat(factions.invites(BO, bo)).hasSize(1);
        assertThat(factions.invites(ANA, bo)).as("not theirs to answer").isEmpty();

        Faction pact = factions.accept(BO, bo, ana).value();

        assertThat(pact.id()).startsWith("faction:");
        assertThat(pact.name()).isEqualTo("Pact");
        assertThat(pact.lead()).isEqualTo(ana);
        assertThat(pact.joined()).containsOnlyKeys(ana, bo);
        assertThat(factions.of(bo)).contains(pact);
        assertThat(store.saved.factions()).containsExactly(pact);
        assertThat(factions.invites(BO, bo)).isEmpty();
        assertThat(heard).containsExactly("FOUNDED");
    }

    @Test
    void onlyGroupsThatCanGoToWarJoin() {
        String party = groups.create(DEE, "party", "Dee Party").value().id();

        assertThat(factions.invite(ANA, ana, party, "Pact").error().code()).isEqualTo("Faction.TypeCannotJoin");
        assertThat(factions.invite(DEE, party, ana, "Pact").error().code()).isEqualTo("Faction.TypeCannotJoin");
    }

    @Test
    void withoutThePermissionNothingHappens() {

        groups.invite(ANA, ana, DEE).value();
        groups.accept(DEE, ana).value();
        assertThat(groups.find(ana).orElseThrow().members()).contains(DEE.value());

        assertThat(factions.invite(DEE, ana, bo, "Pact").isSuccess()).isFalse();
        factions.invite(ANA, ana, bo, "Pact").value();
        assertThat(factions.accept(ANA, bo, ana).isSuccess()).isFalse();
        factions.accept(BO, bo, ana).value();
        assertThat(factions.leave(DEE, ana).isSuccess()).isFalse();
        assertThat(factions.remove(DEE, ana, bo).isSuccess()).isFalse();
        assertThat(factions.lead(DEE, ana, bo).isSuccess()).isFalse();
    }

    @Test
    void nobodyAcceptsWhatWasNotOffered() {
        assertThat(factions.accept(BO, bo, ana).error().code()).isEqualTo("Faction.NoInvite");
    }

    @Test
    void aGroupIsInOneFactionOnly() {
        factions.invite(CY, cy, bo, "Coven").value();
        pact();

        assertThat(factions.invites(BO, bo))
                .as("joining drops the other offers")
                .isEmpty();
        assertThat(factions.accept(BO, bo, cy).error().code()).isEqualTo("Faction.NoInvite");
        assertThat(factions.invite(CY, cy, bo, "Coven").error().code()).isEqualTo("Faction.AlreadyIn");
    }

    @Test
    void onlyTheLeadingGroupInvitesRemovesAndHandsOver() {
        pact();

        assertThat(factions.invite(BO, bo, cy, "").error().code()).isEqualTo("Faction.NotLead");
        assertThat(factions.remove(BO, bo, ana).error().code()).isEqualTo("Faction.NotLead");
        assertThat(factions.lead(BO, bo, ana).error().code()).isEqualTo("Faction.NotLead");

        assertThat(factions.lead(ANA, ana, bo).value().lead()).isEqualTo(bo);
        assertThat(factions.invite(BO, bo, cy, "").isSuccess()).isTrue();
        assertThat(factions.lead(BO, bo, cy).error().code()).isEqualTo("Faction.NotMember");
        assertThat(factions.remove(BO, bo, cy).error().code()).isEqualTo("Faction.NotMember");
        assertThat(factions.remove(BO, bo, bo).error().code()).isEqualTo("Faction.NotMember");
    }

    @Test
    void anOfferFromAGroupThatNoLongerLeadsIsDead() {
        pact();
        factions.invite(ANA, ana, cy, "").value();
        factions.lead(ANA, ana, bo).value();

        assertThat(factions.accept(CY, cy, ana).error().code()).isEqualTo("Faction.NoInvite");
    }

    @Test
    void aNameIsTakenByFactionsAndGroupsWhateverTheCapitals() {
        assertThat(factions.invite(ANA, ana, bo, "cy clan").error().code()).isEqualTo("Faction.NameTaken");
        assertThat(factions.invite(ANA, ana, bo, "x").error().code()).isEqualTo("Faction.BadName");
        factions.invite(CY, cy, ana, "Pact").value();
        factions.invite(ANA, ana, bo, "Moon").value();
        groups.create(DEE, "clan", "MOON").value();

        assertThat(factions.accept(BO, bo, ana).error().code()).isEqualTo("Faction.NameTaken");

        factions.invite(ANA, ana, bo, "Pact").value();
        factions.accept(BO, bo, ana).value();
        assertThat(groups.create(DEE, "clan", "pact").error().code()).isEqualTo("Group.NameTaken");
    }

    @Test
    void theLeadPassesToTheLongestStandingGroup() {
        String longest = longestStandingFirst();

        Faction left = factions.leave(ANA, ana).value();

        assertThat(left.lead()).isEqualTo(longest);
        assertThat(left.joined()).containsOnlyKeys(bo, cy);
        assertThat(store.saved.factions()).containsExactly(left);
        assertThat(heard).containsExactly("FOUNDED", "JOINED", "LEFT");
    }

    @Test
    void theLeadingGroupDisbandingPassesTheLeadToo() {
        String longest = longestStandingFirst();

        groups.disband(ANA, ana).value();

        assertThat(factions.all()).singleElement().extracting(Faction::lead).isEqualTo(longest);
        assertThat(store.saved.factions()).containsExactlyElementsOf(factions.all());
    }

    @Test
    void oneGroupLeftEndsTheFaction() {
        pact();

        factions.remove(ANA, ana, bo).value();

        assertThat(factions.all()).isEmpty();
        assertThat(factions.of(ana)).isEmpty();
        assertThat(store.saved.factions()).isEmpty();
        assertThat(heard).containsExactly("FOUNDED", "LEFT", "ENDED");
    }

    @Test
    void anAdminEndsAFaction() {
        Faction pact = three();

        assertThat(factions.end(pact.id()).value()).isEqualTo(pact);

        assertThat(factions.all()).isEmpty();
        assertThat(factions.end(pact.id()).error().code()).isEqualTo("Faction.NotFound");
    }

    @Test
    void aRestartKeepsTheFaction() {
        Faction pact = three();

        assertThat(start().factions().all()).containsExactly(pact);
    }

    @Test
    void aGroupThatIsGoneFromTheSaveLeavesItsFaction() {
        three();
        store.saved = new net.ofatech.helixcore.domain.model.group.SavedGroups(
                store.saved.groups().stream().filter(g -> !g.id().equals(ana)).toList(),
                List.of(),
                Map.of(),
                store.saved.factions());

        assertThat(start().factions().all()).singleElement().satisfies(left -> {
            assertThat(left.lead()).isEqualTo(bo);
            assertThat(left.joined()).containsOnlyKeys(bo, cy);
        });
    }

    @Test
    void aSavedFactionWhoseLeadIsGoneIsLedByTheLongestStandingGroup() {
        String longest = longestStandingFirst();
        store.saved = new net.ofatech.helixcore.domain.model.group.SavedGroups(
                store.saved.groups().stream().filter(g -> !g.id().equals(ana)).toList(),
                List.of(),
                Map.of(),
                store.saved.factions());

        assertThat(start().factions().all())
                .singleElement()
                .extracting(Faction::lead)
                .isEqualTo(longest);
    }

    @Test
    void ofGroupsThatJoinedAtTheSameMomentTheLowestIdTakesTheLead() {
        Map<String, Long> joined = new java.util.HashMap<>();
        for (char id = 'a'; id <= 'z'; id++) {
            joined.put(String.valueOf(id), 1L);
        }

        assertThat(new Faction("f", "Pact", "a", joined).without("a").lead()).isEqualTo("b");
    }

    @Test
    void whatIsLeftOutOfASavedFactionIsSaid() {
        Faction pact = three();
        store.saved = new net.ofatech.helixcore.domain.model.group.SavedGroups(
                store.saved.groups().stream().filter(g -> !g.id().equals(ana)).toList(),
                List.of(),
                Map.of(),
                store.saved.factions());
        List<String> said = new ArrayList<>();

        start().announce(Runnable::run, (message, cause) -> said.add(message));

        assertThat(said).singleElement().asString().contains(pact.name(), ana, "no longer exists");
    }

    @Test
    void aSavedFactionWithOneGroupLeftIsSaidToBeGone() {
        pact();
        store.saved = new net.ofatech.helixcore.domain.model.group.SavedGroups(
                store.saved.groups().stream().filter(g -> !g.id().equals(bo)).toList(),
                List.of(),
                Map.of(),
                store.saved.factions());
        List<String> said = new ArrayList<>();

        GroupService restarted = start();
        restarted.announce(Runnable::run, (message, cause) -> said.add(message));

        assertThat(restarted.factions().all()).isEmpty();
        assertThat(said).hasSize(2).anyMatch(line -> line.contains("Pact") && line.contains("fewer than two"));
    }

    @Test
    void anAdminEndingAFactionIsSavedAndTold() {
        Faction pact = pact();
        heard.clear();

        factions.end(pact.id()).value();

        assertThat(store.saved.factions()).isEmpty();
        assertThat(heard).containsExactly("ENDED");
    }

    @Test
    void aNewLeadIsSavedAndTold() {
        pact();
        heard.clear();

        Faction next = factions.lead(ANA, ana, bo).value();

        assertThat(store.saved.factions()).containsExactly(next);
        assertThat(heard).containsExactly("LEAD");
    }

    @Test
    void ofTwoGroupsThatJoinedTogetherTheSameOneAlwaysLeads() {
        pact();
        factions.invite(ANA, ana, cy, "").value();
        factions.accept(CY, cy, ana).value();

        // Both bo and cy joined at the same moment as each other: the clock has not moved.
        assertThat(factions.leave(ANA, ana).value().lead()).isEqualTo(bo.compareTo(cy) < 0 ? bo : cy);
    }

    @Test
    void offersOfAndToAGroupThatIsGoneGoWithIt() {
        factions.invite(ANA, ana, bo, "Pact").value();
        factions.invite(CY, cy, ana, "Coven").value();

        groups.disband(ANA, ana).value();

        assertThat(factions.invites(BO, bo)).isEmpty();
    }

    @Test
    void aGroupOfAFactionThatCouldNotBeReadJoinsNoOther() {
        store.heldBack.add(ana);

        assertThat(factions.invite(ANA, ana, bo, "Pact").error().code()).isEqualTo("Faction.Damaged");
        assertThat(factions.invite(BO, bo, ana, "Pact").error().code()).isEqualTo("Faction.Damaged");
    }

    @Test
    void theOneGroupLeftInASavedFactionTakesOverItsWars() {
        pact();
        groups.war(CY, cy, ana).value();
        store.saved = new net.ofatech.helixcore.domain.model.group.SavedGroups(
                store.saved.groups().stream().filter(g -> !g.id().equals(bo)).toList(),
                store.saved.relations(),
                Map.of(),
                store.saved.factions());

        GroupService restarted = start();

        assertThat(restarted.wars()).singleElement().satisfies(war -> {
            assertThat(war.has(ana)).isTrue();
            assertThat(war.has(cy)).isTrue();
        });
    }

    @Test
    void aSavedFactionWithNoGroupLeftStaysInTheSaveWithItsWars() {
        Faction pact = pact();
        groups.war(CY, cy, ana).value();
        store.saved = new net.ofatech.helixcore.domain.model.group.SavedGroups(
                store.saved.groups().stream().filter(g -> g.id().equals(cy)).toList(),
                store.saved.relations(),
                Map.of(),
                store.saved.factions());

        GroupService restarted = start();
        restarted.create(DEE, "clan", "Dee Clan").value();

        assertThat(restarted.wars()).isEmpty();
        assertThat(restarted.factions().all()).isEmpty();
        assertThat(store.saved.factions()).containsExactly(pact);
        assertThat(store.saved.relations()).anyMatch(war -> war.has(pact.id()));
    }
}
