package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FactionCommandsTest {

    private static final PlayerId ANA = player(1);
    private static final PlayerId BO = player(2);
    private static final PlayerId CY = player(3);
    private static final PlayerId ADMIN = player(9);

    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private GroupService groups;
    private FactionCommands commands;
    private final MemoryGroupStore store = new MemoryGroupStore();
    private DiplomacyCommands diplomacy;
    private String anas;
    private String bos;
    private String cys;

    private static PlayerId player(int number) {
        return PlayerId.of(new UUID(0, number));
    }

    @BeforeEach
    void found() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        Clock clock = new Clock() {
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
        };
        groups = new GroupService(
                TestTables.fresh(), store, powers, (center, others, radius) -> java.util.Set.of(), clock);
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, Map.of()));
        groups.register(new Group.Type(
                "coven", "Coven", 0, List.of("member", "elder"), false, true, 0, 3, true, Map.of(), true));
        List.of(ANA, BO, CY).forEach(groups::load);
        anas = groups.create(ANA, "clan", "Ana Clan").value().id();
        bos = groups.create(BO, "clan", "Bo Clan").value().id();
        cys = groups.create(CY, "clan", "Cy Clan").value().id();
        // A translator that shows what it was asked for.
        diplomacy = new DiplomacyCommands(groups, player -> true, clock);
        commands = new FactionCommands(
                groups,
                diplomacy,
                (player, text) -> text.key()
                                .filter(key -> key.startsWith("helixcore.refusal."))
                                .map(key -> "[" + key + "] ")
                                .orElse("")
                        + text.fallbackText(),
                clock);
    }

    private void pact() {
        commands.invite(ANA, BO, "Bo", "", "Pact");
        commands.accept(BO, ANA, "Ana", "");
        commands.accept(BO, ANA, "Ana", "");
    }

    @Test
    void joiningSaysWhatEndsAndIsDoneTheSecondTime() {
        groups.offer(BO, bos, cys, Relation.Kind.ALLY);
        groups.offer(CY, cys, bos, Relation.Kind.ALLY);
        assertThat(commands.invite(ANA, BO, "Bo", "", "Pact"))
                .isEqualTo("Bo Clan is asked to found Pact with Ana Clan.");

        assertThat(commands.accept(BO, ANA, "Ana", ""))
                .contains("Founding Pact", "Bo Clan's alliance with Cy Clan", "again");
        assertThat(groups.factions().all()).isEmpty();

        assertThat(commands.accept(BO, ANA, "Ana", "")).isEqualTo("Bo Clan and Ana Clan founded Pact.");
        assertThat(groups.between(bos, cys)).isEmpty();
    }

    @Test
    void theSecondTimeHasToComeSoonAndBeAboutTheSameThing() {
        commands.invite(ANA, BO, "Bo", "", "Pact");
        commands.accept(BO, ANA, "Ana", "");
        now = now.plusSeconds(31);
        commands.accept(BO, ANA, "Ana", "");

        assertThat(groups.factions().all()).isEmpty();
        assertThat(commands.leave(BO)).contains("[helixcore.refusal.faction_not_in]");
    }

    @Test
    void refusalsAreAskedForInThePlayersLanguage() {
        assertThat(commands.accept(BO, ANA, "Ana", ""))
                .isEqualTo("[helixcore.refusal.faction_no_invite] That group has not offered this.");
        assertThat(commands.invite(ANA, BO, "Bo", "", "x")).startsWith("[helixcore.refusal.faction_bad_name]");
    }

    @Test
    void theFactionIsShownWithItsLeadAndGroups() {
        assertThat(commands.show(ANA)).isEqualTo("Ana Clan is in no faction.");
        commands.invite(ANA, BO, "Bo", "", "Pact");
        assertThat(commands.show(BO)).isEqualTo("Bo Clan is in no faction. Offered to it: Pact from Ana Clan.");
        commands.accept(BO, ANA, "Ana", "");
        commands.accept(BO, ANA, "Ana", "");

        assertThat(commands.show(BO)).isEqualTo("Pact, led by Ana Clan: Ana Clan, Bo Clan.");
    }

    @Test
    void leavingAsksFirstAndSaysThatTheFactionEnds() {
        pact();

        assertThat(commands.leave(BO)).contains("Pact", "ends", "again");
        assertThat(groups.factions().all()).hasSize(1);
        assertThat(commands.leave(BO)).isEqualTo("Bo Clan left Pact.");
        assertThat(groups.factions().all()).isEmpty();
    }

    @Test
    void theLeadRemovesAndHandsOverByGroupName() {
        pact();
        commands.invite(ANA, CY, "Cy", "", "");
        commands.accept(CY, ANA, "Ana", "");
        commands.accept(CY, ANA, "Ana", "");

        assertThat(commands.remove(ANA, "No Clan")).startsWith("[helixcore.refusal.faction_not_member]");
        assertThat(commands.lead(BO, "Cy Clan")).startsWith("[helixcore.refusal.faction_not_lead]");
        assertThat(commands.remove(ANA, "cy clan")).isEqualTo("Cy Clan is out of Pact.");
        assertThat(commands.lead(ANA, "Bo Clan")).isEqualTo("Bo Clan leads Pact now.");
    }

    @Test
    void anAdminIsToldWhichWarsEndBeforeAFactionIsEnded() {
        pact();
        groups.war(ANA, anas, cys);

        assertThat(commands.end(ADMIN, "pact")).contains("war with Cy Clan", "again");
        assertThat(groups.wars()).hasSize(1);
        assertThat(commands.end(ADMIN, "pact")).isEqualTo("Pact has ended.");
        assertThat(groups.wars()).isEmpty();
        assertThat(commands.end(ADMIN, "pact")).startsWith("[helixcore.refusal.faction_not_found]");
    }

    @Test
    void aHiddenMembershipIsShownOnlyAfterAWarning() {
        String coven = groups.create(CY, "coven", "Night Coven").value().id();
        groups.invite(CY, coven, ANA);
        groups.accept(ANA, coven);

        assertThat(commands.hide(ANA, "Night Coven", true))
                .isEqualTo("Nobody outside Night Coven can see that you are in it.");
        assertThat(commands.main(ANA, "Night Coven")).contains("everybody", "again");
        assertThat(groups.find(coven).orElseThrow().hidden()).contains(ANA.value());
        assertThat(commands.main(ANA, "Night Coven")).isEqualTo("Night Coven is your main group now.");
    }

    @Test
    void showingAGroupAgainEndsTheSecret() {
        String coven = groups.create(CY, "coven", "Night Coven").value().id();
        groups.invite(CY, coven, ANA);
        groups.accept(ANA, coven);
        commands.hide(ANA, "Night Coven", true);

        assertThat(commands.hide(ANA, "Night Coven", false))
                .isEqualTo("Everybody can see that you are in Night Coven now.");
        assertThat(groups.find(coven).orElseThrow().hidden()).isEmpty();
    }

    @Test
    void onlySecretGroupsThePlayerNeitherLeadsNorHasAsMainCanBeHidden() {
        String coven = groups.create(CY, "coven", "Night Coven").value().id();
        groups.invite(CY, coven, ANA);
        groups.accept(ANA, coven);

        assertThat(commands.hideable(ANA)).extracting(Group::id).containsExactly(coven);
        assertThat(commands.hideable(CY)).isEmpty();
        groups.invite(CY, cys, ANA);
        groups.accept(ANA, cys);
        assertThat(commands.hideable(ANA)).extracting(Group::id).containsExactly(coven);
        assertThat(commands.hide(ANA, "Ana Clan", true)).startsWith("[helixcore.refusal.group_not_secret]");
    }

    @Test
    void aWarningAboutOneThingDoesNotConfirmAnother() {
        pact();
        String coven = groups.create(CY, "coven", "Night Coven").value().id();
        groups.invite(CY, coven, BO);
        groups.accept(BO, coven);
        commands.hide(BO, "Night Coven", true);

        assertThat(commands.main(BO, "Night Coven")).contains("again");
        assertThat(commands.leave(BO)).contains("again");
        assertThat(groups.factions().all()).hasSize(1);
    }

    private void ally(PlayerId one, String ours, PlayerId other, String theirs) {
        groups.offer(one, ours, theirs, Relation.Kind.ALLY);
        groups.offer(other, theirs, ours, Relation.Kind.ALLY);
    }

    @Test
    void joiningAsksAgainWhenWhatItWouldDoHasChanged() {
        commands.invite(ANA, BO, "Bo", "", "Pact");
        commands.accept(BO, ANA, "Ana", "");
        ally(ANA, anas, CY, cys);

        assertThat(commands.accept(BO, ANA, "Ana", "")).contains("Cy Clan", "again");
        assertThat(groups.factions().all()).isEmpty();
        assertThat(commands.accept(BO, ANA, "Ana", "")).isEqualTo("Bo Clan and Ana Clan founded Pact.");
    }

    @Test
    void joiningWhatNoLongerHoldsShowsItAgain() {
        commands.invite(ANA, BO, "Bo", "", "Pact");
        String shown = commands.joining(BO, bos, anas);
        ally(ANA, anas, CY, cys);

        assertThat(commands.join(BO, bos, anas, shown)).contains("Cy Clan", "again");
        assertThat(groups.factions().all()).isEmpty();
        assertThat(commands.join(BO, bos, anas, commands.joining(BO, bos, anas)))
                .isEqualTo("Bo Clan and Ana Clan founded Pact.");
    }

    @Test
    void leavingAsksAgainWhenWhatItWouldDoHasChanged() {
        pact();
        commands.leave(BO);
        ally(ANA, anas, CY, cys);

        assertThat(commands.leave(BO)).contains("Cy Clan", "again");
        assertThat(groups.factions().all()).hasSize(1);
        assertThat(commands.leave(BO)).isEqualTo("Bo Clan left Pact.");
    }

    @Test
    void endingAFactionAsksAgainWhenAWarStartedInBetween() {
        pact();
        commands.end(ADMIN, "pact");
        groups.war(ANA, anas, cys);

        assertThat(commands.end(ADMIN, "pact")).contains("war with Cy Clan", "again");
        assertThat(groups.factions().all()).hasSize(1);
        assertThat(commands.end(ADMIN, "pact")).isEqualTo("Pact has ended.");
    }

    @Test
    void declaringWarAsksAgainWhenWhatItWouldDoHasChanged() {
        diplomacy.war(ANA, CY, "Cy", "");
        ally(ANA, anas, CY, cys);

        assertThat(diplomacy.war(ANA, CY, "Cy", "")).contains("alliance ends", "again");
        assertThat(groups.wars()).isEmpty();
        now = now.plusSeconds(10);
        assertThat(diplomacy.war(ANA, CY, "Cy", "")).contains("declared war");
    }

    @Test
    void declaringWarAsksAgainWhenTheOtherSideGrew() {
        diplomacy.war(ANA, CY, "Cy", "");
        groups.factions().invite(CY, cys, bos, "Horde");
        groups.factions().accept(BO, bos, cys);

        assertThat(diplomacy.war(ANA, CY, "Cy", "")).contains("Horde", "Bo Clan", "again");
        assertThat(groups.wars()).isEmpty();
    }

    @Test
    void leavingDuringAWarIsRefusedWithoutAskingFirst() {
        pact();
        groups.war(ANA, anas, cys);

        assertThat(commands.leave(BO)).startsWith("[helixcore.refusal.faction_at_war]");
    }

    @Test
    void onlyTheLeadingGroupDeclaresTheFactionsWar() {
        pact();

        assertThat(groups.war(BO, bos, cys).error().code()).isEqualTo("Faction.NotLead");
        assertThat(diplomacy.war(BO, CY, "Cy", "")).doesNotContain("again");
        assertThat(groups.wars()).isEmpty();
    }

    @Test
    void acceptingDuringAWarIsRefusedWithoutAskingFirst() {
        commands.invite(ANA, BO, "Bo", "", "Pact");
        groups.war(ANA, anas, cys);

        assertThat(commands.accept(BO, ANA, "Ana", "")).startsWith("[helixcore.refusal.faction_at_war]");
    }

    @Test
    void aWarThatEndsBetweenTheQuestionAndTheJoinDoesNotJoin() {
        commands.invite(ANA, BO, "Bo", "", "Pact");
        store.heldWars.put(bos, java.util.Set.of("war"));
        store.afterHeldWars = () -> store.heldWars.clear();

        assertThat(commands.accept(BO, ANA, "Ana", "")).contains("again");
        assertThat(groups.factions().all()).isEmpty();
    }

    @Test
    void theDamagedCountsWaitForNoSave() throws Exception {
        synchronized (groups) {
            java.util.concurrent.CompletableFuture.supplyAsync(groups::damaged)
                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
        }
    }
}
