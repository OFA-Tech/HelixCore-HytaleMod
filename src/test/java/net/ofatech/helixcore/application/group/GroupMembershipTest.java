package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Players in several groups at once, one of them their main one. */
class GroupMembershipTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));
    private static final PlayerId DEE = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000004"));

    private static final Map<String, Trait> TRAITS = Map.of(
            "demo:health", new Trait("demo:health", Trait.Stacking.ADD, 0),
            "demo:gills", new Trait("demo:gills", Trait.Stacking.MAX, 0));

    private final Map<PlayerId, Map<String, List<Contribution>>> given = new HashMap<>();
    private final MemoryGroupStore store = new MemoryGroupStore();
    /** Everyone in it is near everyone else in it. */
    private final Set<UUID> together = new HashSet<>();

    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private GroupService groups;

    @BeforeEach
    void start() {
        groups = service();
        List.of(ANA, BO, CY, DEE).forEach(groups::load);
    }

    private GroupService service() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        @SuppressWarnings("unchecked")
                        List<Contribution> gives = (List<Contribution>) args[2];
                        given.computeIfAbsent((PlayerId) args[0], id -> new HashMap<>())
                                .put((String) args[1], gives);
                    }
                    if (method.getName().equals("find")) {
                        return Optional.ofNullable(TRAITS.get(args[0]));
                    }
                    return null;
                });
        GroupService service = new GroupService(
                TestTables.fresh(),
                store,
                powers,
                (center, others, radius) -> {
                    Set<UUID> near = new HashSet<>();
                    if (together.contains(center)) {
                        others.stream().filter(together::contains).forEach(near::add);
                    }
                    return near;
                },
                new Clock() {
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
        service.register(new Group.Type("pack", "Pack", 0, List.of("beta", "alpha"), true, true, 7));
        service.register(new Group.Type("guild", "Guild", 0, List.of("member", "master"), true, true, 0, 0));
        return service;
    }

    private void after(Duration time) {
        now = now.plus(time);
    }

    /** Founds a group a minute after whatever came before. */
    private String found(PlayerId owner, String type, String name, PlayerId... members) {
        after(Duration.ofMinutes(1));
        String id = groups.create(owner, type, name).value().id();
        for (PlayerId member : members) {
            join(id, member);
        }
        return id;
    }

    // Works whichever group is the owner's main one.
    private void join(String id, PlayerId member) {
        Group group = groups.find(id).orElseThrow();
        PlayerId owner = PlayerId.of(group.owner());
        String main = groups.of(owner).orElseThrow().id();
        groups.mainByAdmin(owner, id);
        groups.invite(owner, member);
        assertThat(groups.accept(member).isSuccess()).isTrue();
        groups.mainByAdmin(owner, main);
    }

    private String main(PlayerId player) {
        return groups.of(player).orElseThrow().name();
    }

    private List<String> all(PlayerId player) {
        return groups.all(player).stream().map(Group::name).toList();
    }

    private void limits(int perType, int perPlayer, int percent) {
        groups.limits(new GroupLimits() {
            @Override
            public int perType(Group.Type type) {
                return perType;
            }

            @Override
            public int perPlayer() {
                return perPlayer;
            }

            @Override
            public int otherBonusPercent() {
                return percent;
            }
        });
    }

    @Test
    void aPlayerCanJoinOneGroupOfEachKind() {
        found(ANA, "party", "Day Party");
        found(ANA, "pack", "Night Pack");

        assertThat(all(ANA)).containsExactly("Day Party", "Night Pack");
        assertThat(main(ANA)).isEqualTo("Day Party");
        assertThat(all(BO)).isEmpty();
    }

    @Test
    void theLimitsOfTheTypeAndOfThePlayerHold() {
        String party = found(ANA, "party", "Day Party", BO);

        assertThat(groups.create(ANA, "party", "Second").error().code()).isEqualTo("Group.AlreadyInOne");
        assertThat(groups.invite(ANA, BO).error().code()).isEqualTo("Group.AlreadyMember");

        limits(1, 1, 0);
        assertThat(groups.create(ANA, "pack", "Night Pack").error().code()).isEqualTo("Group.TooMany");

        limits(0, 0, 0);
        assertThat(groups.create(ANA, "party", "Second").isSuccess()).isTrue();
        assertThat(groups.of(ANA).orElseThrow().id()).isEqualTo(party);
    }

    @Test
    void aTypeCanAllowAnyNumberOfItsGroups() {
        found(ANA, "guild", "Smiths");
        found(ANA, "guild", "Bakers");
        found(ANA, "guild", "Tailors");

        assertThat(all(ANA)).containsExactly("Smiths", "Bakers", "Tailors");
    }

    @Test
    void loweringALimitRemovesNobody() {
        found(ANA, "party", "Day Party");
        found(ANA, "pack", "Night Pack");
        limits(1, 1, 0);

        assertThat(service().all(ANA)).hasSize(2);
        assertThat(all(ANA)).hasSize(2);
        assertThat(groups.create(ANA, "guild", "Smiths").error().code()).isEqualTo("Group.TooMany");
    }

    @Test
    void theMainGroupChangesOnceADay() {
        String party = found(ANA, "party", "Day Party");
        String pack = found(ANA, "pack", "Night Pack");
        String other = found(BO, "pack", "Other Pack");

        assertThat(groups.main(ANA, other).error().code()).isEqualTo("Group.NotMember");
        assertThat(groups.main(ANA, "nowhere").error().code()).isEqualTo("Group.NotMember");
        assertThat(groups.main(ANA, pack).isSuccess()).isTrue();
        assertThat(all(ANA)).containsExactly("Night Pack", "Day Party");

        after(Duration.ofHours(24).minusSeconds(1));
        assertThat(groups.main(ANA, party).error().code()).isEqualTo("Group.MainTooSoon");
        assertThat(groups.mainByAdmin(ANA, party).isSuccess()).isTrue();
        assertThat(main(ANA)).isEqualTo("Day Party");
        assertThat(groups.main(ANA, pack).error().code())
                .as("an admin's change leaves the player's own limit as it was")
                .isEqualTo("Group.MainTooSoon");

        after(Duration.ofSeconds(1));
        assertThat(groups.main(ANA, pack).isSuccess()).isTrue();
        assertThat(service().of(ANA).orElseThrow().id()).as("it is saved").isEqualTo(pack);
    }

    @Test
    void choosingTheMainGroupAgainUsesNothingUp() {
        String party = found(ANA, "party", "Day Party");
        String pack = found(ANA, "pack", "Night Pack");

        assertThat(groups.main(ANA, party).isSuccess()).isTrue();
        assertThat(groups.main(ANA, pack).isSuccess()).isTrue();
    }

    // A pack as saved before join times were kept: Gson leaves the fields it does not find null.
    private void loadOldPack(PlayerId owner, PlayerId... betas) {
        Map<UUID, String> ranks = new HashMap<>(Map.of(owner.value(), "alpha"));
        List.of(betas).forEach(beta -> ranks.put(beta.value(), "beta"));
        store.holds(new Group("old", "Old Pack", "pack", owner.value(), ranks, 0, null, false, 0, 0, null, null));
        groups = service();
        List.of(ANA, BO, CY, DEE).forEach(groups::load);
    }

    @Test
    void whoJoinedBeforeJoinTimesWereKeptInheritsBeforeANewerMember() {
        loadOldPack(ANA, CY);
        groups.invite(ANA, BO);
        groups.accept(BO);

        groups.leave(ANA);

        assertThat(groups.find("old").orElseThrow().owner())
                .as("BO joined later, though BO's id is lower")
                .isEqualTo(CY.value());
    }

    @Test
    void amongMembersFromBeforeJoinTimesTheLowestIdInherits() {
        loadOldPack(DEE, CY, BO, ANA);

        groups.leave(DEE);
        assertThat(groups.find("old").orElseThrow().owner()).isEqualTo(ANA.value());

        groups.leave(ANA);
        assertThat(groups.find("old").orElseThrow().owner()).isEqualTo(BO.value());
    }

    @Test
    void losingTheMainGroupMovesItToTheLongestHeldOne() {
        String party = found(ANA, "party", "Day Party", BO);
        String pack = found(ANA, "pack", "Night Pack", BO);
        String smiths = found(ANA, "guild", "Smiths", BO);
        found(ANA, "guild", "Bakers", BO);
        groups.main(BO, smiths);

        groups.leave(BO);
        assertThat(main(BO)).as("by leaving").isEqualTo("Day Party");
        assertThat(groups.main(BO, pack).error().code())
                .as("the daily limit moves with it")
                .isEqualTo("Group.MainTooSoon");

        groups.kick(ANA, BO, Duration.ZERO);
        assertThat(main(BO)).as("by being removed").isEqualTo("Night Pack");

        groups.mainByAdmin(ANA, pack);
        groups.disband(ANA);
        assertThat(main(BO)).as("by the group ending").isEqualTo("Bakers");
        assertThat(groups.of(ANA).orElseThrow().id()).isEqualTo(party);
    }

    @Test
    void aSaveWithTwoMainGroupsOrNoneIsPutRight() {
        UUID ana = ANA.value();
        UUID bo = BO.value();
        Group first = new Group("g1", "First", Group.Type.PARTY, ana, 900).withMember(bo, "member", 950);
        Group second = new Group("g2", "Second", Group.Type.PARTY, ana, 100).withMember(bo, "member", 150);
        store.holds(first, second);

        GroupService loaded = service();

        assertThat(loaded.of(ANA).orElseThrow().name())
                .as("two: the first in the file")
                .isEqualTo("First");
        assertThat(loaded.of(BO).orElseThrow().name())
                .as("none: the one held longest")
                .isEqualTo("Second");
        assertThat(loaded.find("g2").orElseThrow().mains()).containsOnlyKeys(bo);
        assertThat(loaded.find("g1").orElseThrow().mains()).containsOnlyKeys(ana);
    }

    @Test
    void anAbsentOwnersReturnCountsForEveryGroupTheyOwn() {
        String party = found(ANA, "party", "Day Party");
        String pack = found(ANA, "pack", "Night Pack", BO);

        after(Duration.ofDays(1));
        groups.forget(ANA);
        long left = now.getEpochSecond();
        assertThat(groups.find(party).orElseThrow().ownerSeen()).isEqualTo(left);
        assertThat(groups.find(pack).orElseThrow().ownerSeen()).isEqualTo(left);

        after(Duration.ofDays(6));
        groups.tick();
        assertThat(groups.find(pack).orElseThrow().owner()).isEqualTo(ANA.value());
        groups.load(ANA);
        assertThat(groups.find(pack).orElseThrow().ownerSeen()).isEqualTo(now.getEpochSecond());
    }

    private void perk(String type, Contribution... gives) {
        groups.register(
                new Group.Perk("demo:" + type, type, Optional.of(type), 1, 0, 0, 0, "", List.of(gives), List.of(), 0));
    }

    private void nearbyPerk(String type, double perMember) {
        groups.register(new Group.Perk(
                "demo:near-" + type,
                type,
                Optional.of(type),
                1,
                0,
                0,
                32,
                "",
                List.of(),
                List.of(new Scaling("demo:health", 0, perMember)),
                0));
    }

    private static Contribution health(double value) {
        return new Contribution.TraitBonus("demo:health", value);
    }

    private List<Contribution> bonuses(PlayerId player) {
        return given.get(player).get("group");
    }

    @Test
    void onlyTheMainGroupGivesByDefault() {
        perk("party", health(4));
        perk("pack", health(10));
        found(ANA, "party", "Day Party");
        found(ANA, "pack", "Night Pack");

        assertThat(bonuses(ANA)).containsExactly(health(4));
    }

    @Test
    void aShareOfTheOtherGroupsNumbersCanBeAllowed() {
        limits(1, 5, 50);
        perk("party", health(4));
        perk(
                "pack",
                health(10),
                new Contribution.AbilityGrant("demo:howl"),
                new Contribution.TraitBonus("demo:gills", 1),
                new Contribution.TraitBonus("demo:unknown", 1));
        found(ANA, "party", "Day Party");
        found(ANA, "pack", "Night Pack");

        assertThat(bonuses(ANA)).containsExactly(health(4), health(5));
    }

    @Test
    void changingTheMainGroupMovesTheBonuses() {
        perk("party", health(4));
        perk("pack", health(10));
        found(ANA, "party", "Day Party");
        String pack = found(ANA, "pack", "Night Pack");

        groups.main(ANA, pack);

        assertThat(bonuses(ANA)).containsExactly(health(10));
    }

    @Test
    void updatingOneGroupKeepsTheNearbyBonusOfAnother() {
        limits(1, 5, 100);
        nearbyPerk("party", 1);
        nearbyPerk("pack", 10);
        found(ANA, "party", "Day Party", BO);
        String pack = found(ANA, "pack", "Night Pack", BO);
        together.addAll(Set.of(ANA.value(), BO.value()));

        groups.tick();
        assertThat(bonuses(ANA)).containsExactly(health(1), health(10));

        join(pack, CY);
        assertThat(bonuses(ANA)).containsExactly(health(1), health(10));

        groups.forget(BO);
        groups.load(BO);
        assertThat(bonuses(BO)).as("who was near is not kept for one who left").isEmpty();
    }

    /** Shares kills, worth 5 experience each, and keeps who heard a copy; a copy comes back in as a signal. */
    private List<PlayerId> shareKills() {
        List<PlayerId> heard = new ArrayList<>();
        groups.reward("kill", 5);
        groups.share("kill", 32);
        groups.echo((player, signal, amount) -> {
            heard.add(player);
            groups.onSignal(player, signal, amount);
        });
        return heard;
    }

    private long xp(String id) {
        return groups.find(id).orElseThrow().xp();
    }

    @Test
    void experienceGoesToTheMainGroupOnly() {
        groups.reward("kill", 5);
        String party = found(ANA, "party", "Day Party");
        String pack = found(ANA, "pack", "Night Pack");

        groups.onSignal(ANA, "kill", 2);

        assertThat(xp(party)).isEqualTo(10);
        assertThat(xp(pack)).isZero();
    }

    @Test
    void aSharedSignalReachesEachCompanionOnceOverAllGroups() {
        List<PlayerId> heard = shareKills();
        found(ANA, "party", "Day Party", BO);
        found(ANA, "pack", "Night Pack", BO, CY);
        together.addAll(Set.of(ANA.value(), BO.value(), CY.value(), DEE.value()));

        groups.onSignal(ANA, "kill", 1);

        assertThat(heard).containsExactlyInAnyOrder(BO, CY);
        assertThat(groups.companions(ANA)).containsExactlyInAnyOrder(BO.value(), CY.value());
    }

    @Test
    void aRepeatedSignalEarnsExperienceOnlyWithTheSameMainGroup() {
        shareKills();
        String party = found(ANA, "party", "Day Party", BO);
        String pack = found(ANA, "pack", "Night Pack", CY);
        together.addAll(Set.of(ANA.value(), BO.value(), CY.value()));

        groups.onSignal(ANA, "kill", 1);

        assertThat(xp(party)).as("Ana's own and Bo's copy").isEqualTo(10);
        assertThat(xp(pack)).as("Cy's copy, whose main group is another").isZero();
    }

    /** Bo's main group is Ana's clan, which Cy's clan declares war on; Bo is in Ana's party too, and leaves the clan. */
    private String boWaitsForAWar() {
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), true, true, 0, 1, true, Map.of()));
        String clan = found(ANA, "clan", "Ana Clan", BO);
        String party = found(ANA, "party", "Day Party", BO);
        String other = found(CY, "clan", "Cy Clan");
        assertThat(groups.war(CY, other, clan).isSuccess()).isTrue();
        groups.leave(BO, clan);
        return party;
    }

    @Test
    void whoHasNoMainGroupGetsNoBonuses() {
        limits(1, 5, 100);
        perk("party", health(4));
        groups.loners(List.of(health(-1)));
        String party = boWaitsForAWar();

        assertThat(bonuses(BO)).isEmpty();
        assertThat(given.get(BO).get("loner")).as("they are in a group").isEmpty();

        groups.leave(BO, party);
        assertThat(given.get(BO).get("loner")).as("in no group at all").containsExactly(health(-1));
        assertThat(groups.waiting(BO)).isPresent();

        join(party, BO);
        assertThat(given.get(BO).get("loner")).isEmpty();
        assertThat(bonuses(BO)).isEmpty();

        groups.endWarByAdmin(groups.wars().getFirst().id());
        assertThat(bonuses(BO)).containsExactly(health(4));
    }

    @Test
    void whoIsInNoMainGroupStillSharesSignals() {
        List<PlayerId> heard = shareKills();
        String party = boWaitsForAWar();
        together.addAll(Set.of(ANA.value(), BO.value()));

        groups.onSignal(BO, "kill", 1);

        assertThat(heard).containsExactly(ANA);
        assertThat(xp(party)).as("it earns no group experience").isZero();
        assertThat(xp(groups.of(ANA).orElseThrow().id())).isZero();
    }

    @Test
    void sharingAnyGroupWithoutFriendlyFireProtects() {
        String pack = found(ANA, "pack", "Night Pack", BO);
        assertThat(groups.protectedFrom(ANA, BO)).isFalse();

        found(ANA, "party", "Day Party", BO);

        assertThat(groups.of(ANA).orElseThrow().id()).isEqualTo(pack);
        assertThat(groups.protectedFrom(ANA, BO)).isTrue();
    }

    @Test
    void anAllianceCountsBetweenMainGroups() {
        found(ANA, "pack", "Night Pack");
        found(BO, "pack", "Day Pack");
        groups.ally(ANA, BO);
        groups.ally(BO, ANA);
        assertThat(groups.protectedFrom(ANA, BO)).isTrue();

        String guild = found(ANA, "guild", "Smiths");
        groups.mainByAdmin(ANA, guild);

        assertThat(groups.protectedFrom(ANA, BO)).isFalse();
        assertThat(groups.protectedFrom(BO, ANA)).isFalse();
    }

    @Test
    void invitationsFromTwoGroupsStayOpenTogether() {
        String party = found(ANA, "party", "Day Party");
        String pack = found(BO, "pack", "Night Pack");
        groups.invite(ANA, party, CY);
        after(Duration.ofSeconds(40));
        groups.invite(BO, pack, CY);
        assertThat(groups.invitations(CY)).extracting(Group::id).containsExactly(party, pack);

        after(Duration.ofSeconds(30));
        assertThat(groups.invitations(CY)).extracting(Group::id).containsExactly(pack);
        assertThat(groups.accept(CY, party).error().code()).isEqualTo("Group.NoInvitation");
        assertThat(groups.accept(CY, pack).isSuccess()).isTrue();
        assertThat(groups.invitations(CY)).isEmpty();
    }

    @Test
    void acceptingWithoutAGroupTakesTheNewestInvitation() {
        String party = found(ANA, "party", "Day Party");
        String pack = found(BO, "pack", "Night Pack");
        groups.invite(ANA, party, CY);
        groups.invite(BO, pack, CY);
        groups.invite(ANA, party, CY);

        assertThat(groups.accept(CY).value().id()).isEqualTo(party);
        assertThat(groups.accept(CY).value().id()).isEqualTo(pack);
        assertThat(groups.accept(CY).error().code()).isEqualTo("Group.NoInvitation");
    }

    @Test
    void aRequestToOneGroupIsNotAnsweredByAnother() {
        String party = found(ANA, "party", "Day Party");
        String pack = found(ANA, "pack", "Night Pack");
        assertThat(groups.request(BO, pack).error().code()).isEqualTo("Group.Closed");
        assertThat(groups.request(BO, "nowhere").error().code()).isEqualTo("Group.NotFound");
        groups.open(ANA, pack, true);
        assertThat(groups.request(BO, pack).isSuccess()).isTrue();

        assertThat(groups.requests(ANA, pack)).containsExactly(BO);
        assertThat(groups.requests(ANA, party)).isEmpty();
        assertThat(groups.requests(CY, pack)).as("only its owner sees them").isEmpty();
        assertThat(groups.answer(ANA, party, BO, true).error().code()).isEqualTo("Group.NoInvitation");
        assertThat(groups.answer(ANA, pack, BO, true).isSuccess()).isTrue();
        assertThat(all(BO)).containsExactly("Night Pack");
        assertThat(groups.requests(ANA, pack)).isEmpty();
    }

    @Test
    void theOwnerOfTwoGroupsActsOnTheOneNamed() {
        String party = found(ANA, "party", "Day Party", BO);
        String pack = found(ANA, "pack", "Night Pack", BO, CY);

        assertThat(groups.kick(BO, pack, CY, Duration.ZERO).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.kick(ANA, pack, CY, Duration.ZERO).isSuccess()).isTrue();
        assertThat(groups.transfer(ANA, pack, BO).isSuccess()).isTrue();
        assertThat(groups.find(party).orElseThrow().owner()).isEqualTo(ANA.value());
        assertThat(groups.find(pack).orElseThrow().owner()).isEqualTo(BO.value());

        assertThat(groups.promote(ANA, party, BO, true).isSuccess()).isTrue();
        assertThat(groups.leave(ANA, pack).isSuccess()).isTrue();
        assertThat(groups.leave(ANA, pack).error().code()).isEqualTo("Group.NotMember");
        assertThat(groups.disband(BO, pack).isSuccess()).isTrue();
        assertThat(groups.disband(BO, party).error().code()).isEqualTo("Group.NotOwner");
        assertThat(all(ANA)).containsExactly("Day Party");
    }

    private List<String> allies(String groupId) {
        return groups.relations(groupId).stream()
                .map(relation -> relation.other(groupId))
                .toList();
    }

    @Test
    void anAllianceOutlivesARestartAndIsForgottenWithAGroupThatIsGone() {
        String pack = found(ANA, "pack", "Night Pack");
        String other = found(BO, "pack", "Other Pack");
        groups.ally(ANA, pack, other);
        groups.ally(BO, other, pack);
        long made = groups.relations(pack).getFirst().since();
        after(Duration.ofMinutes(1));
        groups.ally(BO, other, pack);

        assertThat(service().relations(pack))
                .as("offering it again changes nothing")
                .containsExactly(new Relation(pack, other, Relation.Kind.ALLY, made));
        assertThat(groups.offers(ANA, pack)).isEmpty();

        store.saved = new SavedGroups(List.of(groups.find(pack).orElseThrow()), groups.relations(pack));
        assertThat(service().relations(pack)).isEmpty();
    }

    @Test
    void anAllianceNeedsBothOwnersForTheGroupsNamed() {
        String party = found(ANA, "party", "Day Party");
        String pack = found(ANA, "pack", "Night Pack");
        String other = found(BO, "pack", "Other Pack");
        String third = found(CY, "pack", "Third Pack");

        assertThat(groups.ally(BO, pack, other).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.ally(ANA, pack, "nowhere").error().code()).isEqualTo("Group.NotFound");
        groups.ally(ANA, pack, other);
        groups.ally(ANA, pack, third);
        groups.ally(BO, other, party);
        assertThat(allies(pack)).isEmpty();

        groups.ally(BO, other, pack);
        groups.ally(CY, third, pack);
        assertThat(allies(pack)).containsExactlyInAnyOrder(other, third);
        assertThat(allies(party)).isEmpty();

        groups.unally(ANA, pack, other);
        assertThat(allies(other)).isEmpty();
        groups.leave(CY, third);
        assertThat(allies(pack)).as("a group that ended is nobody's ally").isEmpty();
    }

    @Test
    void otherModsHearOfJoiningLeavingAndMainChanges() {
        List<Group.Change> heard = new ArrayList<>();
        groups.onChange(heard::add);

        String party = found(ANA, "party", "Day Party");
        assertThat(heard)
                .containsExactly(
                        change(Group.Change.Kind.JOINED, ANA, party), change(Group.Change.Kind.MAIN, ANA, party));

        String pack = found(ANA, "pack", "Night Pack");
        heard.clear();
        groups.main(ANA, pack);
        assertThat(heard).containsExactly(change(Group.Change.Kind.MAIN, ANA, pack));

        groups.invite(ANA, pack, BO);
        groups.accept(BO);
        heard.clear();
        groups.disband(ANA, pack);
        assertThat(heard)
                .containsExactlyInAnyOrder(
                        change(Group.Change.Kind.LEFT, ANA, pack),
                        change(Group.Change.Kind.MAIN, ANA, party),
                        change(Group.Change.Kind.LEFT, BO, pack));
    }

    private static Group.Change change(Group.Change.Kind kind, PlayerId player, String groupId) {
        return new Group.Change(kind, player.value(), groupId);
    }

    @Test
    void aFailingListenerStopsNothing() {
        List<String> problems = new ArrayList<>();
        List<Group.Change> heard = new ArrayList<>();
        groups.announce(Runnable::run, (message, cause) -> problems.add(message));
        groups.onChange(change -> {
            throw new IllegalStateException("broken mod");
        });
        // A listener that calls back in sees the change already made.
        groups.onChange(change -> {
            assertThat(groups.all(ANA)).hasSize(1);
            heard.add(change);
        });

        assertThat(groups.create(ANA, "Day Party").isSuccess()).isTrue();

        assertThat(heard).hasSize(2);
        assertThat(problems).hasSize(2);
    }

    @Test
    void theSelectionFallsBackToTheMainGroup() {
        assertThat(groups.selected(ANA)).isEmpty();
        String party = found(ANA, "party", "Day Party");
        String pack = found(ANA, "pack", "Night Pack");
        assertThat(groups.selected(ANA).orElseThrow().id()).isEqualTo(party);

        assertThat(groups.select(ANA, "nowhere").error().code()).isEqualTo("Group.NotMember");
        assertThat(groups.select(ANA, pack).isSuccess()).isTrue();
        assertThat(groups.selected(ANA).orElseThrow().id()).isEqualTo(pack);

        groups.leave(ANA, pack);
        assertThat(groups.selected(ANA).orElseThrow().id()).isEqualTo(party);
    }

    @Test
    void changingTheShareWorksOutTheBonusesAgain() {
        perk("pack", health(10));
        found(ANA, "party", "Day Party");
        found(ANA, "pack", "Night Pack");
        assertThat(bonuses(ANA)).isEmpty();

        limits(1, 5, 50);
        groups.refresh();

        assertThat(bonuses(ANA)).containsExactly(health(5));
    }

    @Test
    void onlyWhoIsInNoGroupAtAllIsALoner() {
        List<Contribution> penalty = List.of(new Contribution.TraitBonus("demo:strength", -0.1));
        groups.loners(penalty);
        found(ANA, "party", "Day Party");
        found(ANA, "pack", "Night Pack");

        groups.leave(ANA);
        assertThat(given.get(ANA).get("loner")).isEmpty();
        groups.leave(ANA);
        assertThat(given.get(ANA).get("loner")).isEqualTo(penalty);
    }
}
