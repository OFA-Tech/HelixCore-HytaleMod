package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.contract.ContractWords;
import net.ofatech.helixcore.application.contract.MemoryContractStore;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.HarmRule;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Trait;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Secret memberships, and every place one could show to somebody outside the group. */
class HiddenMembershipTest {

    private static final PlayerId ANA = player(1);
    private static final PlayerId BO = player(2);
    private static final PlayerId CY = player(3);

    private final MemoryGroupStore store = new MemoryGroupStore();
    private final Map<String, List<?>> given = new HashMap<>();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private GroupService groups;
    private DiplomacyCommands commands;
    // Ana leads the coven, which Bo is in; Bo's main group is his own clan; Cy is an outsider with a clan.
    private String coven;
    private String bos;
    private String cys;

    private static PlayerId player(int number) {
        return PlayerId.of(new UUID(0, number));
    }

    @BeforeEach
    void found() {
        groups = service();
        List.of(ANA, BO, CY).forEach(groups::load);
        coven = groups.create(ANA, "coven", "Night Coven").value().id();
        bos = groups.create(BO, "clan", "Bo Clan").value().id();
        cys = groups.create(CY, "clan", "Cy Clan").value().id();
        join(ANA, coven, BO);
    }

    private GroupService service() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        given.put(args[0] + "|" + args[1], (List<?>) args[2]);
                    }
                    return method.getName().equals("find")
                            ? Optional.of(new Trait("speed", Trait.Stacking.ADD, 0))
                            : null;
                });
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
        service.register(new Group.Type(
                "coven", "Coven", 0, List.of("member", "chief"), false, true, 0, 0, true, Map.of(), true));
        service.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, Map.of()));
        service.register(
                new Group.Type("solo", "Solo", 0, List.of("member", "chief"), false, true, 0, 1, false, Map.of()));
        commands = new DiplomacyCommands(service, player -> true, Clock.systemUTC());
        return service;
    }

    private void join(PlayerId owner, String groupId, PlayerId player) {
        assertThat(groups.invite(owner, groupId, player).isSuccess()).isTrue();
        assertThat(groups.accept(player, groupId).isSuccess()).isTrue();
    }

    private void hideBo() {
        assertThat(groups.hide(BO, coven, true).isSuccess()).isTrue();
    }

    private Group group(String id) {
        return groups.find(id).orElseThrow();
    }

    private static Collection<String> ids(List<Group> all) {
        return all.stream().map(Group::id).toList();
    }

    @Test
    void onlyASecretTypeLetsAMemberWhoseMainGroupItIsNotHide() {
        join(ANA, coven, CY);

        assertThat(groups.hide(ANA, coven, true).error().code()).isEqualTo("Group.OwnerShows");
        assertThat(groups.hide(BO, bos, true).error().code()).isEqualTo("Group.NotSecret");
        assertThat(groups.hide(BO, cys, true).isSuccess()).isFalse();
        groups.main(CY, coven).value();
        assertThat(groups.hide(CY, coven, true).error().code()).isEqualTo("Group.MainShows");

        hideBo();
        assertThat(group(coven).hidden()).containsExactly(BO.value());
        groups.hide(BO, coven, false).value();
        assertThat(group(coven).hidden()).isEmpty();
    }

    @Test
    void choosingItAsMainOrReceivingTheLeadShowsIt() {
        hideBo();
        groups.main(BO, coven).value();
        assertThat(group(coven).hidden()).isEmpty();

        groups.main(ANA, coven);
        join(ANA, coven, CY);
        groups.hide(CY, coven, true).value();
        groups.transfer(ANA, coven, CY).value();

        assertThat(group(coven).hidden()).isEmpty();
    }

    @Test
    void anAdminCannotMakeAHiddenGroupTheMainOne() {
        hideBo();

        assertThat(groups.mainByAdmin(BO, coven).error().code()).isEqualTo("Group.Hidden");
        assertThat(group(coven).hidden()).containsExactly(BO.value());
    }

    @Test
    void theOwnerCanHandTheGroupOverAndThenHide() {
        groups.create(ANA, "clan", "Ana Clan");
        groups.transfer(ANA, coven, BO).value();
        groups.main(ANA, groups.all(ANA).getLast().id()).value();

        assertThat(groups.hide(ANA, coven, true).isSuccess()).isTrue();
    }

    @Test
    void theAutomaticMainGroupNeverShowsAHiddenOne() {
        hideBo();
        groups.leave(BO, bos).value();

        assertThat(groups.of(BO)).isEmpty();
        assertThat(group(coven).hidden()).containsExactly(BO.value());
    }

    @Test
    void afterAWarNoHiddenGroupBecomesTheMainOne() {
        hideBo();
        // Bo's clan lives on without him, and so does its war.
        groups.load(player(4));
        join(BO, bos, player(4));
        groups.war(CY, cys, bos).value();
        groups.leave(BO, bos).value();
        assertThat(groups.waiting(BO)).isPresent();

        groups.endWarByAdmin(groups.wars().getFirst().id()).value();

        assertThat(groups.waiting(BO)).isEmpty();
        assertThat(groups.of(BO)).isEmpty();
    }

    @Test
    void loadingASaveMakesNoHiddenGroupTheMainOne() {
        store.holds(new Group(
                "g",
                "Hollow",
                "coven",
                ANA.value(),
                Map.of(ANA.value(), "chief", BO.value(), "member"),
                0,
                Map.of(),
                false,
                0,
                0,
                Map.of(),
                Map.of(),
                Set.of(BO.value())));
        groups = service();

        assertThat(groups.of(BO)).isEmpty();
        assertThat(group("g").hidden()).containsExactly(BO.value());
    }

    @Test
    void aHiddenMemberGetsNoShareAndCountsForNobodysBonus() {
        groups.limits(new GroupLimits() {
            @Override
            public int perType(Group.Type type) {
                return type.perPlayer();
            }

            @Override
            public int perPlayer() {
                return 5;
            }

            @Override
            public int otherBonusPercent() {
                return 50;
            }
        });
        groups.register(
                new Group.Perk("together", "Together", 0, 2, List.of(new Contribution.TraitBonus("speed", 10))));
        groups.register(new Group.Perk(
                "close",
                "Close",
                Optional.empty(),
                0,
                0,
                1,
                10,
                "",
                List.of(new Contribution.TraitBonus("speed", 4)),
                List.of(),
                0));
        groups.tick();
        assertThat(bonus(ANA)).isEqualTo(14);
        assertThat(bonus(BO)).isEqualTo(7);

        hideBo();
        groups.tick();

        assertThat(bonus(ANA)).isZero();
        assertThat(bonus(BO)).isZero();
    }

    @Test
    void hidingAndShowingChangeTheBonusAtOnce() {
        groups.limits(new GroupLimits() {
            @Override
            public int perType(Group.Type type) {
                return type.perPlayer();
            }

            @Override
            public int perPlayer() {
                return 5;
            }

            @Override
            public int otherBonusPercent() {
                return 50;
            }
        });
        // A perk that asks for nobody else, so only the hiding can take it away.
        groups.register(new Group.Perk("always", "Always", 0, 0, List.of(new Contribution.TraitBonus("speed", 10))));
        groups.tick();
        groups.refresh();
        assertThat(bonus(BO)).isEqualTo(15);

        hideBo();
        // His own clan still gives 10; only the share from the coven goes.
        assertThat(bonus(BO)).isEqualTo(10);
        assertThat(bonus(ANA)).isEqualTo(10);

        groups.hide(BO, coven, false).value();
        assertThat(bonus(BO)).isEqualTo(15);
    }

    private double bonus(PlayerId player) {
        return given.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(player + "|"))
                .flatMap(entry -> entry.getValue().stream())
                .filter(Contribution.TraitBonus.class::isInstance)
                .mapToDouble(one -> ((Contribution.TraitBonus) one).value())
                .sum();
    }

    // Leak table: limit errors.
    @Test
    void anInvitationAtTheLimitLooksLikeAnyOtherAndOnlyTheInvitedLearnsWhy() {
        String mine = groups.create(ANA, "solo", "Ana Solo").value().id();
        groups.create(CY, "solo", "Cy Solo").value();

        var full = groups.invite(ANA, mine, CY);
        var free = groups.invite(ANA, mine, BO);

        assertThat(full).isEqualTo(free);
        assertThat(groups.accept(CY, mine).error().code()).isEqualTo("Group.AlreadyInOne");
    }

    @Test
    void anApprovalAtTheLimitAnswersTheSameAndOnlyTheAskerIsTold() {
        List<String> told = new ArrayList<>();
        groups.tellRefused((player, why) -> told.add(player.equals(CY) ? why : "somebody else"));
        // Said in the asker's language.
        groups.words((player, text) -> player.equals(CY) ? "[" + text.key().orElse("") + "]" : "");
        String mine = groups.create(ANA, "solo", "Ana Solo").value().id();
        groups.open(ANA, mine, true);
        groups.request(CY, mine).value();
        groups.create(CY, "solo", "Cy Solo").value();

        var answered = groups.answer(ANA, mine, CY, true);

        assertThat(answered.isSuccess()).isTrue();
        assertThat(ids(groups.all(CY))).doesNotContain(mine);
        assertThat(told)
                .singleElement()
                .asString()
                .isEqualTo("[helixcore.refusal.group_join_failed] [helixcore.refusal.group_already_in_one]");
        assertThat(groups.requests(ANA, mine)).isEmpty();
    }

    // Leak table: commands that name a player and a group.
    @Test
    void aHiddenGroupNamedInACommandAnswersLikeAnUnknownOne() {
        hideBo();

        assertThat(commands.ally(CY, BO, "Bo", "Night Coven"))
                .isEqualTo(commands.ally(CY, BO, "Bo", "No Such").replace("No Such", "Night Coven"));
        assertThat(commands.war(CY, BO, "Bo", "Night Coven")).isEqualTo("Bo is in no group called Night Coven.");
    }

    @Test
    void aPlayerWithOnlyHiddenGroupsReadsAsInNone() {
        hideBo();
        groups.leave(BO, bos);

        assertThat(commands.rival(CY, BO, "Bo", "")).isEqualTo("Bo is in no group.");
    }

    @Test
    void anOfferFromAHiddenGroupIsNotFoundByItsHiddenMember() {
        groups.offer(ANA, coven, cys, Relation.Kind.ALLY).value();
        hideBo();

        assertThat(commands.ally(CY, BO, "Bo", "Night Coven")).isEqualTo("Bo is in no group called Night Coven.");
    }

    // Leak table: asking to join a player's group.
    @Test
    void askingToJoinAPlayersGroupNeverReachesAHiddenOne() {
        hideBo();
        groups.leave(BO, bos);

        assertThat(groups.request(CY, BO).error().description()).isEqualTo("That player has no main group.");
    }

    // Leak table: partners.
    @Test
    void partnersDoNotSeeAHiddenMemberOnline() {
        groups.offer(ANA, coven, cys, Relation.Kind.PARTNER).value();
        groups.offer(CY, cys, coven, Relation.Kind.PARTNER).value();
        groups.benefits(ANA, coven, cys, Set.of(Relation.Benefit.ONLINE)).value();
        groups.benefits(CY, cys, coven, Set.of(Relation.Benefit.ONLINE)).value();
        assertThat(groups.partnersOnline(CY, cys)).containsExactlyInAnyOrder(ANA.value(), BO.value());

        hideBo();

        assertThat(groups.partnersOnline(CY, cys)).containsExactly(ANA.value());
    }

    // Leak table: who protects whom. A hit that does nothing can be noticed; the reason is never told.
    @Test
    void anOutsiderHearsNothingOfASharedHiddenGroup() {
        hideBo();

        assertThat(groups.harm(CY, BO)).isEqualTo(HarmRule.SERVER_RULES);
        assertThat(commands.why(CY, BO, "Bo")).doesNotContain("share", "Coven");
        assertThat(groups.harm(ANA, BO)).isEqualTo(HarmRule.SHARED_GROUP);
        assertThat(groups.protectedFrom(BO, ANA)).isTrue();
    }

    // Leak table: the group tab, invitation counts and relation pages of an outsider.
    @Test
    void anOutsidersPagesCountAndNameNoHiddenMember() {
        groups.offer(ANA, coven, cys, Relation.Kind.PARTNER).value();
        groups.offer(CY, cys, coven, Relation.Kind.PARTNER).value();
        hideBo();
        PlayerId dee = player(4);
        groups.load(dee);
        groups.invite(ANA, coven, dee).value();
        var contracts = new ContractService(
                TestTables.fresh(), new MemoryContractStore(), groups, Clock.systemUTC(), (one, other) -> false);
        var tab = HubTabs.group(
                groups,
                contracts,
                new ContractWords(contracts, groups),
                null,
                new net.ofatech.helixcore.application.group.FactionCommands(
                        groups,
                        new net.ofatech.helixcore.application.group.DiplomacyCommands(
                                groups, p -> true, java.time.Clock.systemUTC()),
                        (p, text) -> text.fallbackText(),
                        java.time.Clock.systemUTC()),
                id -> id.equals(BO.value()) ? "Bo" : "x");

        assertThat(tab.page(dee).cards())
                .filteredOn(card -> card.title().equals("Invitation to Night Coven"))
                .singleElement()
                .asString()
                .contains("1 member(s)");
        assertThat(tab.page(CY).toString()).doesNotContain("Bo");
    }

    // Leak table: contract history and contract pages. They name groups, never who acted for one.
    @Test
    void aContractSignedByAHiddenMemberNamesOnlyTheGroups() {
        groups.register(new Group.Type(
                "coven",
                "Coven",
                0,
                List.of("member", "chief"),
                false,
                true,
                0,
                0,
                true,
                Map.of(Group.Permission.CONTRACTS, "member"),
                true));
        hideBo();
        var contracts = new ContractService(
                TestTables.fresh(), new MemoryContractStore(), groups, Clock.systemUTC(), (one, other) -> false);
        var offer = new Contract.Offer(Contract.NON_AGGRESSION, Contract.Side.PAYER, List.of(), "", 0, 7);

        String id = contracts.offer(BO, coven, cys, offer).value().id();
        contracts.sign(BO, coven, id).value();
        Contract signed = contracts.sign(CY, cys, id).value();

        assertThat(signed.history())
                .extracting(Contract.Entry::text)
                .containsExactly("Night Coven offered it", "Night Coven signed it", "Cy Clan signed it");
        var tab = HubTabs.group(
                groups,
                contracts,
                new ContractWords(contracts, groups),
                null,
                new net.ofatech.helixcore.application.group.FactionCommands(
                        groups,
                        new net.ofatech.helixcore.application.group.DiplomacyCommands(
                                groups, p -> true, java.time.Clock.systemUTC()),
                        (p, text) -> text.fallbackText(),
                        java.time.Clock.systemUTC()),
                player -> player.equals(BO.value()) ? "Bo" : "x");
        assertThat(tab.page(CY).toString()).contains("Night Coven").doesNotContain("Bo,", "Bo ", BO.toString());
    }

    // Leak table: members see each other.
    @Test
    void membersStillSeeAHiddenMember() {
        hideBo();
        var contracts = new ContractService(
                TestTables.fresh(), new MemoryContractStore(), groups, Clock.systemUTC(), (one, other) -> false);
        var tab = HubTabs.group(
                groups,
                contracts,
                new ContractWords(contracts, groups),
                null,
                new net.ofatech.helixcore.application.group.FactionCommands(
                        groups,
                        new net.ofatech.helixcore.application.group.DiplomacyCommands(
                                groups, p -> true, java.time.Clock.systemUTC()),
                        (p, text) -> text.fallbackText(),
                        java.time.Clock.systemUTC()),
                id -> id.equals(BO.value()) ? "Bo" : "x");

        assertThat(tab.page(ANA).toString()).contains("Bo");
        assertThat(ids(groups.visible(ANA, BO))).contains(coven);
        assertThat(ids(groups.visible(BO, BO))).contains(coven);
        assertThat(groups.companions(ANA)).contains(BO.value());
    }

    // Leak table: the API. Mods get everything, with a mark; visible() answers for a viewer.
    @Test
    void theApiGivesModsEverythingAndAViewerOnlyWhatTheyMaySee() {
        hideBo();

        assertThat(ids(groups.all(BO))).containsExactlyInAnyOrder(bos, coven);
        assertThat(group(coven).members()).contains(BO.value());
        assertThat(group(coven).shows(BO.value(), CY.value())).isFalse();
        assertThat(ids(groups.visible(CY, BO))).containsExactly(bos);
        assertThat(groups.of(BO).orElseThrow().id()).isEqualTo(bos);
    }

    @Test
    void anEventForAHiddenMembershipReachesModsWithTheMarkReadable() {
        List<Group.Change> heard = new ArrayList<>();
        groups.onChange(heard::add);
        hideBo();

        groups.leave(BO, coven).value();

        assertThat(heard).contains(new Group.Change(Group.Change.Kind.LEFT, BO.value(), coven));
        assertThat(group(coven).hidden()).isEmpty();
    }

    @Test
    void aHiddenMembershipIsStillHiddenAfterARestart() {
        hideBo();
        now = now.plus(Duration.ofDays(1));

        groups = service();

        assertThat(group(coven).hidden()).containsExactly(BO.value());
    }

    // Leak table: name tags, chat and ControlCore's History. HelixCore puts no group in any of them; code that
    // starts to has to decide what happens to hidden members, and change this test.
    @Test
    void nothingWritesNameTagsChatLinesOrHistory() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file :
                    files.filter(one -> one.toString().endsWith(".java")).toList()) {
                String code = Files.readString(file);
                assertThat(code).as(file.toString()).doesNotContain("setFormatter");
                // A gene change in History names a player and a gene, never a group.
                if (!file.endsWith("GeneNews.java") && !file.endsWith("Main.java")) {
                    assertThat(code).as(file.toString()).doesNotContain("HistoryApi", ".history().record");
                }
                if (!file.endsWith("HytaleEncounters.java")) {
                    assertThat(code).as(file.toString()).doesNotContain("new Nameplate(");
                }
            }
        }
    }

    @Test
    void anOutsiderCannotTellThatASecretGroupIsFull() {
        groups.register(new Group.Type(
                "lodge", "Lodge", 2, List.of("member", "chief"), false, true, 0, 0, true, Map.of(), true));
        String lodge = groups.create(ANA, "lodge", "Lodge").value().id();
        groups.invite(ANA, lodge, BO).value();
        groups.invite(ANA, lodge, CY).value();
        groups.open(ANA, lodge, true).value();
        groups.accept(BO, lodge).value();
        assertThat(groups.request(CY, lodge).error().code())
                .as("full to be seen")
                .isEqualTo("Group.Full");
        groups.hide(BO, lodge, true).value();

        assertThat(groups.accept(CY, lodge).error().code()).isEqualTo("Group.Refused");
        assertThat(groups.request(CY, lodge).isSuccess()).isTrue();
        assertThat(groups.answer(ANA, lodge, CY, true).error().code()).isEqualTo("Group.Full");
        assertThat(groups.requests(ANA, lodge)).as("kept, to be approved later").containsExactly(CY);
        assertThat(groups.invite(ANA, lodge, CY).error().code()).isEqualTo("Group.Full");
        assertThat(groups.request(BO, lodge).error().code()).isEqualTo("Group.Full");
        assertThat(group(lodge).members()).as("no way in goes over the maximum").hasSize(2);
    }

    @Test
    void twinGroupsWithTheSameMembersToBeSeenAnswerAnOutsiderAlike() {
        groups.register(new Group.Type(
                "lodge", "Lodge", 2, List.of("member", "chief"), false, true, 0, 0, true, Map.of(), true));
        String full = groups.create(ANA, "lodge", "Full Lodge").value().id();
        String roomy = groups.create(BO, "lodge", "Roomy Lodge").value().id();
        groups.invite(ANA, full, BO).value();
        groups.accept(BO, full).value();
        groups.hide(BO, full, true).value();
        groups.open(ANA, full, true).value();
        groups.open(BO, roomy, true).value();

        assertThat(groups.request(CY, full).isSuccess()).isTrue();
        assertThat(groups.request(CY, roomy).isSuccess()).isTrue();
    }

    @Test
    void whoIsHiddenStaysHiddenWhenTheTypeStopsBeingSecretAndCanStillShowThemselves() {
        hideBo();
        groups = service();
        groups.register(new Group.Type(
                "coven", "Coven", 0, List.of("member", "chief"), false, true, 0, 0, true, Map.of(), false));
        groups.load(BO);
        var factions = new FactionCommands(groups, commands, (p, text) -> text.fallbackText(), Clock.systemUTC());

        assertThat(group(coven).hidden()).containsExactly(BO.value());
        assertThat(factions.hideable(BO)).extracting(Group::id).contains(coven);
        assertThat(factions.hide(BO, "Night Coven", false)).contains("Everybody can see");
        assertThat(factions.hideable(BO)).extracting(Group::id).doesNotContain(coven);
    }

    @Test
    void whoWaitsForAWarThatCannotBeReadKeepsWaiting() {
        Group pack = new Group(
                        "g1",
                        "Pack",
                        new Group.Type(
                                "coven",
                                "Coven",
                                0,
                                List.of("member", "chief"),
                                false,
                                true,
                                0,
                                0,
                                true,
                                Map.of(),
                                true),
                        ANA.value(),
                        1)
                .withMember(BO.value(), "member", 5);
        store.holds(pack);
        store.saved = new net.ofatech.helixcore.domain.model.group.SavedGroups(
                List.of(pack),
                List.of(),
                Map.of(BO.value(), new net.ofatech.helixcore.domain.model.group.Waiting(Set.of("g1|g2|5"), 1)));
        store.heldWars.put("g2", Set.of("g1|g2|5"));

        groups = service();
        groups.tick();

        assertThat(group("g1").mains()).doesNotContainKey(BO.value());
        assertThat(groups.waiting(BO)).isPresent();
        assertThat(groups.waitingText(BO).orElseThrow()).contains("cannot be read");
    }

    @Test
    void theWarOfAFactionWithNoGroupLeftStillKeepsItsWaiterWaiting() {
        String war = "faction:gone|g2|5";
        store.saved = new net.ofatech.helixcore.domain.model.group.SavedGroups(
                List.of(),
                List.of(new Relation("faction:gone", "g2", Relation.Kind.WAR, 5, "g2", 90, Map.of())),
                Map.of(BO.value(), new net.ofatech.helixcore.domain.model.group.Waiting(Set.of(war), 1)),
                List.of(new net.ofatech.helixcore.domain.model.group.Faction(
                        "faction:gone", "Gone", "nobody", Map.of("nobody", 1L, "nobody-else", 2L))));

        groups = service();
        groups.tick();

        assertThat(groups.waiting(BO)).isPresent();
    }

    @Test
    void aSecretGroupFilledByMembersAnOutsiderSeesStillAnswersFull() {
        groups.register(new Group.Type(
                "lodge", "Lodge", 2, List.of("member", "chief"), false, true, 0, 0, true, Map.of(), true));
        String lodge = groups.create(ANA, "lodge", "Lodge").value().id();
        groups.invite(ANA, lodge, BO).value();
        groups.accept(BO, lodge).value();
        groups.open(ANA, lodge, true).value();

        assertThat(groups.request(CY, lodge).error().code()).isEqualTo("Group.Full");

        // One of the two is hidden: the outsider sees room, and is answered as if there were.
        groups.hide(BO, lodge, true).value();
        assertThat(groups.request(CY, lodge).isSuccess()).isTrue();
    }
}
