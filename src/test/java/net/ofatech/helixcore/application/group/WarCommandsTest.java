package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.Relation.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the commands for rivals, war and its rules answer. */
class WarCommandsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private static final PlayerId DI = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000004"));

    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private boolean pvp = true;
    private GroupService groups;
    private DiplomacyCommands commands;
    private String ana;
    private String bo;
    private String cy;

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        Clock clock = new Clock() {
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
        };
        groups = new GroupService(
                TestTables.fresh(), new MemoryGroupStore(), powers, (center, others, radius) -> Set.of(), clock);
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 2, true, Map.of()));
        commands = new DiplomacyCommands(groups, player -> pvp, clock);
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        cy = groups.create(CY, "clan", "Cy Clan").value().id();
    }

    private void ally() {
        groups.offer(ANA, ana, bo, Kind.ALLY);
        groups.offer(BO, bo, ana, Kind.ALLY);
    }

    private String war() {
        return commands.war(ANA, BO, "Bo", "");
    }

    private void after(int seconds) {
        now = now.plusSeconds(seconds);
    }

    private static final String AGAIN = "Use the command again within 30 seconds to do it.";

    private void asksTwice(java.util.function.Supplier<String> use, java.util.function.BooleanSupplier done) {
        assertThat(use.get()).endsWith(AGAIN);
        assertThat(done.getAsBoolean()).isFalse();
        after(31);
        assertThat(use.get()).endsWith(AGAIN);
        assertThat(done.getAsBoolean()).isFalse();
        after(30);
        assertThat(use.get()).doesNotEndWith(AGAIN);
        assertThat(done.getAsBoolean()).isTrue();
    }

    @Test
    void neutralAsksFirstAndForTheSameGroup() {
        commands.rival(ANA, BO, "Bo", "");
        commands.rival(ANA, CY, "Cy", "");

        assertThat(commands.neutral(ANA, BO, "Bo", "")).isEqualTo("Your rivalry with Bo Clan ends. " + AGAIN);
        assertThat(commands.neutral(ANA, CY, "Cy", "")).endsWith(AGAIN);
        assertThat(groups.relations(ana)).hasSize(2);

        asksTwice(
                () -> commands.neutral(ANA, BO, "Bo", ""),
                () -> groups.relations(ana).size() == 1);
    }

    @Test
    void takingAnOfferBackAsksFirst() {
        commands.partner(ANA, BO, "Bo", "");

        asksTwice(
                () -> commands.neutral(ANA, BO, "Bo", ""),
                () -> groups.offers(BO, bo).isEmpty());
    }

    @Test
    void unallyAsksFirstAndAgainWhenWhatItEndsChanged() {
        groups.offer(ANA, ana, bo, Kind.ALLY);
        assertThat(commands.unally(ANA, BO, "Bo", "")).endsWith(AGAIN);
        groups.offer(BO, bo, ana, Kind.ALLY);

        asksTwice(
                () -> commands.unally(ANA, BO, "Bo", ""),
                () -> groups.relations(ana).isEmpty());
    }

    @Test
    void leavingAsksFirstAndForTheSameGroup() {
        groups.invite(ANA, ana, DI);
        groups.accept(DI, ana);
        groups.invite(BO, bo, DI);
        groups.accept(DI, bo);
        groups.select(DI, ana);
        assertThat(commands.leave(DI)).isEqualTo("You leave Ana Clan. " + AGAIN);
        groups.select(DI, bo);
        assertThat(commands.leave(DI)).isEqualTo("You leave Bo Clan. " + AGAIN);

        after(31);
        asksTwice(
                () -> commands.leave(DI),
                () -> !groups.find(bo).orElseThrow().ranks().containsKey(DI.value()));
        assertThat(groups.find(ana).orElseThrow().ranks()).containsKey(DI.value());
    }

    @Test
    void disbandingAsksFirstAndTellsWhatElseEnds() {
        commands.stakes((player, group) -> " Also ends: this.", (player, group) -> "");
        assertThat(commands.disband(ANA))
                .isEqualTo("Disbanding Ana Clan ends it for every member. Also ends: this. " + AGAIN);
        commands.stakes((player, group) -> "", (player, group) -> "");

        asksTwice(() -> commands.disband(ANA), () -> groups.find(ana).isEmpty());
    }

    @Test
    void whoMayNotIsRefusedAtOnce() {
        groups.invite(ANA, ana, DI);
        groups.accept(DI, ana);

        assertThat(commands.disband(DI)).doesNotContain(AGAIN);
        assertThat(commands.neutral(DI, BO, "Bo", "")).doesNotContain(AGAIN);
    }

    @Test
    void everyAnswerNamesBothGroups() {
        assertThat(commands.neutral(ANA, BO, "Bo", "")).isEqualTo("Ana Clan and Bo Clan are neutral already.");
        commands.partner(ANA, BO, "Bo", "");
        commands.neutral(ANA, BO, "Bo", "");
        assertThat(commands.neutral(ANA, BO, "Bo", "")).isEqualTo("What Ana Clan offered Bo Clan is taken back.");
        assertThat(groups.offers(BO, bo)).isEmpty();

        assertThat(commands.rival(ANA, BO, "Bo", "")).isEqualTo("Bo Clan is a rival of Ana Clan now.");
        assertThat(commands.neutral(BO, ANA, "Ana", ""))
                .isEqualTo("Bo Clan and Ana Clan: Only the group that declared the rivalry can end it.");
        commands.neutral(ANA, BO, "Bo", "");
        assertThat(commands.neutral(ANA, BO, "Bo", "")).isEqualTo("Ana Clan and Bo Clan are neutral now.");

        assertThat(commands.peace(ANA, BO, "Bo", "")).startsWith("Ana Clan and Bo Clan: ");
        groups.war(ANA, ana, bo);
        for (String refused : List.of(
                war(),
                commands.rival(ANA, BO, "Bo", ""),
                commands.neutral(ANA, BO, "Bo", ""),
                commands.partner(ANA, BO, "Bo", ""))) {
            assertThat(refused).startsWith("Ana Clan and Bo Clan: ");
        }
    }

    @Test
    void anotherGroupCanBeNamed() {
        groups.create(BO, "clan", "Bo Second");

        assertThat(commands.rival(ANA, BO, "Bo", "bo second")).isEqualTo("Bo Second is a rival of Ana Clan now.");
        assertThat(commands.rival(ANA, BO, "Bo", "Nobody")).isEqualTo("Bo is in no group called Nobody.");
    }

    @Test
    void declaringWarNeedsTheCommandTwice() {
        assertThat(war()).endsWith("Use the command again within 30 seconds to declare it.");
        assertThat(groups.wars()).isEmpty();

        commands.war(ANA, CY, "Cy", "");
        war();
        assertThat(groups.wars()).as("another target starts over").isEmpty();

        after(31);
        war();
        assertThat(groups.wars()).as("too late").isEmpty();

        after(30);
        assertThat(war()).isEqualTo("Ana Clan declared war on Bo Clan. The fighting starts in 24 hours.");
        assertThat(groups.wars()).extracting(Relation::by).containsExactly(ana);
    }

    @Test
    void theWarTextSaysWhatItCosts() {
        assertThat(war())
                .isEqualTo(
                        "War of Ana Clan against Bo Clan: the fighting starts in 24 hours. Until the war ends, nobody"
                                + " in either group can change their main group. Use the command again within 30 seconds to"
                                + " declare it.");
        ally();
        pvp = false;
        after(60);
        assertThat(war())
                .contains("Their alliance ends at once.")
                .contains("PvP is off in this world, so nobody can be hurt here even at war.");
    }

    @Test
    void aWarThatCannotBeIsRefusedTheFirstTime() {
        groups.war(ANA, ana, cy);

        assertThat(war()).isEqualTo("Ana Clan and Bo Clan: Your group cannot declare another war at the same time.");
    }

    @Test
    void whyNamesTheRule() {
        assertThat(commands.why(ANA, BO, "Bo"))
                .isEqualTo("You against Bo: groups have no say, the server's rules decide."
                        + " Bo against you: groups have no say, the server's rules decide.");
        ally();
        assertThat(commands.why(ANA, BO, "Bo"))
                .isEqualTo("You against Bo: no harm, your main groups are allied."
                        + " Bo against you: no harm, your main groups are allied.");
        groups.invite(BO, bo, ANA);
        groups.accept(ANA, bo);
        assertThat(commands.why(BO, ANA, "Ana"))
                .isEqualTo("You against Ana: no harm, you share a group."
                        + " Ana against you: no harm, you share a group.");
        groups.war(ANA, ana, bo);
        after((int) Duration.ofHours(24).toSeconds());
        assertThat(commands.why(ANA, BO, "Bo"))
                .isEqualTo("You against Bo: your main groups are at war, so no group protects anyone."
                        + " Bo against you: your main groups are at war, so no group protects anyone.");
        pvp = false;
        assertThat(commands.why(ANA, BO, "Bo")).endsWith(" PvP is off in this world.");
    }

    @Test
    void bothSidesAreToldAndWhoJoinsLearnsOfTheEnemy() {
        List<String> told = new java.util.ArrayList<>();
        RelationNews news = new RelationNews(
                groups, (player, title, text) -> told.add((player.equals(ANA) ? "Ana" : "Bo") + ": " + text));
        groups.onRelation(news::changed);
        groups.load(ANA);
        ally();
        assertThat(told).as("Bo is offline").containsExactly("Ana: Ana Clan and Bo Clan are allies now.");

        groups.load(BO);
        told.clear();
        groups.war(ANA, ana, bo);
        assertThat(told)
                .contains(
                        "Ana: Ana Clan and Bo Clan are no longer allies.",
                        "Bo: Ana Clan declared war on Bo Clan. The fighting starts in 24 hours.");

        told.clear();
        news.joined(BO);
        assertThat(told).containsExactly("Bo: Bo Clan is at war with Ana Clan. The fighting starts in 24 hours.");

        told.clear();
        after((int) Duration.ofHours(24).toSeconds());
        groups.tick();
        news.joined(BO);
        assertThat(told)
                .containsOnlyOnce("Ana: The war between Ana Clan and Bo Clan has begun.")
                .endsWith("Bo: Bo Clan is at war with Ana Clan.");

        told.clear();
        groups.endWarByAdmin(groups.wars().getFirst().id());
        news.joined(BO);
        assertThat(told)
                .containsExactlyInAnyOrder(
                        "Ana: The war between Ana Clan and Bo Clan is over.",
                        "Bo: The war between Ana Clan and Bo Clan is over.");
    }

    @Test
    void anAdminEndsTheWarTheyWereShown() {
        assertThat(commands.wars(CY)).isEqualTo("There are no wars.");
        groups.war(ANA, ana, bo);
        groups.war(BO, bo, cy);
        assertThat(commands.endWar(CY, "1"))
                .isEqualTo("There is no war 1 in the list you were shown. Look at the list again.");
        assertThat(commands.wars(CY))
                .isEqualTo("1. Ana Clan against Bo Clan, in 24 hours\n2. Bo Clan against Cy Clan, in 24 hours");

        groups.endWarByAdmin(groups.wars().getFirst().id());

        assertThat(commands.endWar(CY, "1")).isEqualTo("That war is over already.");
        assertThat(commands.endWar(CY, "2")).isEqualTo("The war of Bo Clan against Cy Clan is over.");
        assertThat(groups.wars()).isEmpty();
        assertThat(commands.endWar(CY, "x")).startsWith("There is no war x");
    }
}
