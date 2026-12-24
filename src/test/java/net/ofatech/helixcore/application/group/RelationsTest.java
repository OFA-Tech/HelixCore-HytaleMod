package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.Relation.Benefit;
import net.ofatech.helixcore.domain.model.group.Relation.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Partners, allies and rivals. */
class RelationsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private final MemoryGroupStore store = new MemoryGroupStore();
    private final List<String> heard = new ArrayList<>();
    private GroupService groups;
    private String ana;
    private String bo;

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(
                TestTables.fresh(),
                store,
                powers,
                (center, others, radius) -> Set.copyOf(others),
                Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC));
        groups.register(new Group.Type("pack", "Pack", 0, List.of("beta", "alpha"), true, true, 0));
        List.of(ANA, BO, CY).forEach(groups::load);
        ana = groups.create(ANA, "party", "Ana Party").value().id();
        bo = groups.create(BO, "party", "Bo Party").value().id();
        groups.onRelation(
                change -> heard.add(change.step() + " " + change.relation().kind()));
    }

    private void agree(Kind kind) {
        assertThat(groups.offer(ANA, ana, bo, kind).value().accepted()).isFalse();
        assertThat(groups.offer(BO, bo, ana, kind).value().accepted()).isTrue();
    }

    private Relation only() {
        assertThat(groups.relations(ana)).hasSize(1).isEqualTo(groups.relations(bo));
        return groups.relations(ana).getFirst();
    }

    private void bothTick(Benefit benefit) {
        groups.benefits(ANA, ana, bo, Set.of(benefit));
        groups.benefits(BO, bo, ana, Set.of(benefit));
    }

    @Test
    void aPartnershipNeedsBoth() {
        assertThat(groups.offer(ANA, ana, bo, Kind.PARTNER).value())
                .isEqualTo(new Relation.Offer(ana, bo, Kind.PARTNER, false));
        assertThat(groups.relations(ana)).isEmpty();
        assertThat(groups.offers(BO, bo)).containsExactly(new Relation.Offer(ana, bo, Kind.PARTNER, false));
        assertThat(groups.offers(ANA, bo)).as("not theirs to answer").isEmpty();

        groups.offer(BO, bo, ana, Kind.PARTNER);

        assertThat(only().kind()).isEqualTo(Kind.PARTNER);
        assertThat(groups.offers(BO, bo)).isEmpty();
        assertThat(store.saved.relations()).containsExactly(only());
        assertThat(groups.protectedFrom(ANA, BO)).isFalse();
    }

    @Test
    void anOfferOfOneKindDoesNotAcceptAnother() {
        groups.offer(ANA, ana, bo, Kind.PARTNER);

        assertThat(groups.offer(BO, bo, ana, Kind.ALLY).value().accepted()).isFalse();

        assertThat(groups.relations(ana)).isEmpty();
        assertThat(groups.offers(ANA, ana)).extracting(Relation.Offer::kind).containsExactly(Kind.ALLY);
    }

    @Test
    void onlyWhatBothAgreeToIsOffered() {
        assertThat(groups.offer(ANA, ana, bo, Kind.RIVAL).error().code()).isEqualTo("Group.NotOffered");
        assertThat(groups.offer(ANA, ana, bo, Kind.WAR).error().code()).isEqualTo("Group.NotOffered");
    }

    @Test
    void onlyWhoMayManageRelationshipsCan() {
        assertThat(groups.offer(CY, ana, bo, Kind.PARTNER).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.rival(CY, ana, bo).error().code()).isEqualTo("Group.NotOwner");
        agree(Kind.PARTNER);
        assertThat(groups.end(CY, ana, bo).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.benefits(CY, ana, bo, Set.of()).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.rival(ANA, ana, "gone").error().code()).isEqualTo("Group.NotFound");
    }

    @Test
    void aRivalNeedsOnlyOneSideAndOnlyThatSideEndsIt() {
        assertThat(groups.rival(ANA, ana, bo).value().by()).isEqualTo(ana);
        assertThat(only().kind()).isEqualTo(Kind.RIVAL);
        assertThat(groups.protectedFrom(ANA, BO)).isFalse();

        assertThat(groups.rival(BO, bo, ana).value().by())
                .as("they are rivals already")
                .isEqualTo(ana);
        assertThat(groups.end(BO, bo, ana).error().code()).isEqualTo("Group.NotYours");
        assertThat(groups.end(ANA, ana, bo).isSuccess()).isTrue();
        assertThat(groups.relations(bo)).isEmpty();
        assertThat(groups.end(ANA, ana, bo).error().code()).isEqualTo("Group.NoRelation");
    }

    @Test
    void aRivalryLeavesASharedGroupProtected() {
        String shared = groups.create(CY, "party", "Shared").value().id();
        groups.leave(ANA);
        groups.leave(BO);
        for (PlayerId player : List.of(ANA, BO)) {
            groups.invite(CY, shared, player);
            groups.accept(player, shared);
        }
        String first = groups.create(ANA, "pack", "Ana Pack").value().id();
        String second = groups.create(BO, "pack", "Bo Pack").value().id();
        groups.main(ANA, first);
        groups.main(BO, second);

        groups.rival(ANA, first, second);

        assertThat(groups.protectedFrom(ANA, BO)).isTrue();
    }

    @Test
    void twoSidesHaveOneRelationshipAtATime() {
        agree(Kind.PARTNER);
        groups.offer(ANA, ana, bo, Kind.PARTNER);
        agree(Kind.ALLY);
        groups.rival(BO, bo, ana);

        assertThat(only().kind()).isEqualTo(Kind.RIVAL);
        assertThat(heard).containsExactly("MADE PARTNER", "ENDED PARTNER", "MADE ALLY", "ENDED ALLY", "MADE RIVAL");
    }

    @Test
    void unallyEndsOnlyAnAlliance() {
        agree(Kind.PARTNER);

        groups.unally(ANA, ana, bo);
        assertThat(only().kind()).isEqualTo(Kind.PARTNER);

        agree(Kind.ALLY);
        groups.unally(ANA, ana, bo);
        assertThat(groups.relations(ana)).isEmpty();
        assertThat(heard).endsWith("ENDED ALLY");
    }

    @Test
    void onlyBenefitsBothTickedCount() {
        assertThat(groups.benefits(ANA, ana, bo, Set.of()).error().code()).isEqualTo("Group.NoRelation");
        agree(Kind.PARTNER);
        assertThat(groups.partnersOnline(ANA, ana)).isEmpty();

        groups.benefits(ANA, ana, bo, Set.of(Benefit.ONLINE));
        assertThat(groups.partnersOnline(ANA, ana)).isEmpty();
        assertThat(groups.partnersOnline(BO, bo)).isEmpty();

        groups.benefits(BO, bo, ana, Set.of(Benefit.ONLINE, Benefit.SIGNALS));
        assertThat(groups.partnersOnline(ANA, ana)).containsExactly(BO.value());
        assertThat(groups.partnersOnline(BO, bo)).containsExactly(ANA.value());
        assertThat(groups.partnersOnline(CY, ana)).as("not a member").isEmpty();
        assertThat(store.saved.relations()).containsExactly(only());

        groups.forget(BO);
        assertThat(groups.partnersOnline(ANA, ana)).isEmpty();
    }

    @Test
    void tickingABenefitLeavesAnOpenOfferAlone() {
        agree(Kind.PARTNER);
        groups.offer(ANA, ana, bo, Kind.ALLY);

        groups.benefits(BO, bo, ana, Set.of(Benefit.ONLINE));

        assertThat(groups.offers(BO, bo)).extracting(Relation.Offer::kind).containsExactly(Kind.ALLY);
    }

    @Test
    void aSharedSignalReachesPartnersWithoutExperience() {
        List<PlayerId> reached = new ArrayList<>();
        groups.reward("kill", 50);
        groups.share("kill", 32);
        groups.echo((player, signal, amount) -> {
            reached.add(player);
            groups.onSignal(player, signal, amount);
        });
        agree(Kind.PARTNER);
        groups.onSignal(ANA, "kill", 1);
        assertThat(reached).as("nothing is shared yet").isEmpty();

        bothTick(Benefit.SIGNALS);
        groups.onSignal(ANA, "kill", 1);

        assertThat(reached).containsExactly(BO);
        assertThat(groups.find(ana).orElseThrow().xp()).isEqualTo(100);
        assertThat(groups.find(bo).orElseThrow().xp()).isZero();
        assertThat(groups.companions(ANA)).as("powers do not reach partners").isEmpty();
    }

    @Test
    void endingAGroupEndsItsRelationshipsAndOffers() {
        String cy = groups.create(CY, "party", "Cy Party").value().id();
        agree(Kind.PARTNER);
        groups.offer(ANA, ana, cy, Kind.ALLY);

        groups.disband(ANA);

        assertThat(groups.relations(bo)).isEmpty();
        assertThat(groups.offers(CY, cy)).isEmpty();
        assertThat(store.saved.relations()).isEmpty();
        assertThat(heard).containsExactly("MADE PARTNER", "ENDED PARTNER");
    }

    @Test
    void theOnlyPartnerOfferIsAcceptedWhicheverGroupItCameFrom() {
        String pack = groups.create(ANA, "pack", "Ana Pack").value().id();
        groups.offer(ANA, pack, bo, Kind.PARTNER);
        groups.offer(ANA, ana, bo, Kind.ALLY);

        assertThat(new DiplomacyCommands(groups, player -> true, java.time.Clock.systemUTC())
                        .partner(BO, ANA, "Ana", ""))
                .isEqualTo("Bo Party and Ana Pack are partners now.");
        assertThat(groups.relations(bo)).extracting(Relation::kind).containsExactly(Kind.PARTNER);
    }

    @Test
    void severalPartnerOffersAreListed() {
        String pack = groups.create(ANA, "pack", "Ana Pack").value().id();
        groups.offer(ANA, ana, bo, Kind.PARTNER);
        groups.offer(ANA, pack, bo, Kind.PARTNER);

        assertThat(new DiplomacyCommands(groups, player -> true, java.time.Clock.systemUTC())
                        .partner(BO, ANA, "Ana", ""))
                .isEqualTo("Ana offers Bo Party a partnership from several groups: Ana Party, Ana Pack. Add"
                        + " --group=<name> to choose one.");
        assertThat(groups.relations(bo)).isEmpty();
    }
}
