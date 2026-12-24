package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.ports.GroupStore;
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
    private final List<Group> saved = new ArrayList<>();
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
                new GroupStore() {
                    @Override
                    public Collection<Group> load() {
                        return List.copyOf(saved);
                    }

                    @Override
                    public void save(Collection<Group> all) {
                        saved.clear();
                        saved.addAll(all);
                    }
                },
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
        saved.clear();
        saved.addAll(List.of(first, second));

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
