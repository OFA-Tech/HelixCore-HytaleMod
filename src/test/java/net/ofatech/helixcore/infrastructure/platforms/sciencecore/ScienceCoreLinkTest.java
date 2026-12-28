package net.ofatech.helixcore.infrastructure.platforms.sciencecore;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.genetics.GeneSickness;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.need.Air;
import net.ofatech.helixcore.domain.model.need.Stronger;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.sciencecore.api.RadiationGuard;
import net.ofatech.sciencecore.api.RadiationRating;
import net.ofatech.sciencecore.api.ScienceCoreApi;
import net.ofatech.sciencecore.api.ScienceCoreEvents;
import net.ofatech.sciencecore.domain.event.Subscription;
import net.ofatech.sciencecore.domain.science.Gas;
import org.junit.jupiter.api.Test;

class ScienceCoreLinkTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final UUID BO = new UUID(0, 2);
    private static final PlayerId ANA_HERE = PlayerId.of(ANA);
    private static final String GENERAL = "multiversaltale:radiation";
    private static final String GAMMA = "sciencecore:gamma";
    private static final String COSMIC = "sciencecore:cosmic";

    private final Map<String, Double> traits = new HashMap<>();
    private final List<Object> sets = new ArrayList<>();
    private final Map<Class<?>, Object> offered = new HashMap<>();
    private final List<Runnable> stops = new ArrayList<>();
    private final List<Air> given = new ArrayList<>();

    private final PowersApi powers = fake(PowersApi.class, (name, args) -> switch (name) {
        case "traits" -> Map.copyOf(traits);
        case "trait" -> traits.getOrDefault((String) args[1], 0.0);
        case "find" -> Optional.empty();
        case "energies" -> java.util.Set.of();
        case "set" -> {
            sets.add(args[2]);
            yield null;
        }
        default -> null;
    });

    private final NeedService needs = new NeedService(
            TestTables.fresh(), null, powers, null, (player, actions) -> {}, (player, title, body) -> {});

    // Only Bo's owner-to-Ana pair is protected, so a swapped argument shows.
    private final GroupsApi groups = fake(
            GroupsApi.class,
            (name, args) ->
                    name.equals("protectedFrom") && args[0].equals(PlayerId.of(BO)) && args[1].equals(ANA_HERE));

    private ScienceCoreApi science() {
        ScienceCoreEvents events = fake(ScienceCoreEvents.class, (name, args) -> (Subscription) () -> {});
        return fake(ScienceCoreApi.class, (name, args) -> events);
    }

    private final LinkContext context = new LinkContext() {
        @Override
        public <E extends DomainEvent> void subscribe(Class<E> type, Consumer<? super E> listener) {}

        @Override
        public <S> void offer(Class<S> service, int priority, S provider) {
            offered.put(service, provider);
        }

        @Override
        public void run(Runnable work) {
            work.run();
        }

        @Override
        public void onStop(Runnable cleanup) {
            stops.add(cleanup);
        }
    };

    private static <T> T fake(Class<T> type, java.util.function.BiFunction<String, Object[], Object> answer) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, args) -> answer.apply(method.getName(), args)));
    }

    @Test
    void theAirOfAnUnlistedZoneTakesScienceCoresSharesUntilTheLinkStops() {
        ScienceCoreLink.start(context, needs, groups, science(), given::add, new GeneSickness(null));
        assertThat(given)
                .containsExactly(new Air(Map.of(
                        "nitrogen", Gas.EARTH_AIR.get("N2"),
                        "oxygen", Gas.EARTH_AIR.get("O2"),
                        "argon", Gas.EARTH_AIR.get("Ar"),
                        "carbon-dioxide", Gas.EARTH_AIR.get("CO2"))));
        assertThat(Air.EARTH).as("the fallback uses the same shares").isEqualTo(given.get(0));

        stops.forEach(Runnable::run);
        // The same value twice today, so only the count shows the hand-back.
        assertThat(given).hasSize(2).last().isEqualTo(Air.EARTH);
    }

    @Test
    void aScienceCoreWithoutTheEarthsAirKeepsTheBuiltInShares() {
        ScienceCoreLink.earthAir(
                () -> {
                    throw new NoSuchFieldError("EARTH_AIR");
                },
                given::add);
        assertThat(given).isEmpty();
    }

    private Optional<Double> factor(String kind) {
        if (offered.isEmpty()) {
            ScienceCoreLink.start(context, needs, groups, science(), needs::earth, new GeneSickness(null));
        }
        return ((RadiationRating) offered.get(RadiationRating.class))
                .factor(net.ofatech.sciencecore.domain.model.PlayerId.of(ANA), kind);
    }

    private void is(String rating, String danger) {
        traits.put("helixcore:danger-" + rating + "-" + danger, 1.0);
    }

    @Test
    void theRaceIsTheShareOfTheDoseItsBodyTakes() {
        assertThat(factor(GAMMA)).as("nothing to say").isEmpty();

        is("immune", GAMMA);
        assertThat(factor(GAMMA)).contains(0.0);
        traits.clear();
        is("resistant", GAMMA);
        assertThat(factor(GAMMA)).contains(0.5);
        is("weak", GAMMA);
        assertThat(factor(GAMMA)).as("they cancel").contains(1.0);
        traits.clear();
        is("weak", GAMMA);
        assertThat(factor(GAMMA)).contains(2.0);
    }

    @Test
    void theGeneralRadiationDangerCountsForEveryKindThatSaysNothingItself() {
        is("weak", GENERAL);
        is("immune", COSMIC);

        assertThat(factor(GAMMA)).contains(2.0);
        assertThat(factor("mymod:beta")).contains(2.0);
        assertThat(factor(COSMIC)).as("the kind's own word wins").contains(0.0);

        is("weak", GAMMA);
        assertThat(factor(GAMMA)).as("said twice, counted once").contains(2.0);
    }

    @Test
    void aStrongerRaceTakesNoDoseAndGetsItsBonusOnceBesideASource() {
        needs.register(new Stronger("sunborn", GENERAL, List.of(new TraitBonus("strength", 4))));
        traits.put("sunborn", 1.0);
        needs.load(ANA_HERE);

        assertThat(factor(GAMMA)).contains(0.0);
        needs.tick();
        assertThat(sets).containsExactly(List.of(new TraitBonus("strength", 4)));

        needs.exposed(ANA_HERE, GENERAL, 1);
        factor(GAMMA);
        needs.tick();
        assertThat(sets).as("nothing added by the second meter").hasSize(1);
    }

    @Test
    void placesAreFedByTheModThatOwnsThemAndNotFromHere() {
        needs.register(new Stronger("sunborn", GENERAL, List.of(new TraitBonus("strength", 4))));
        traits.put("sunborn", 1.0);
        needs.load(ANA_HERE);

        assertThat(factor(COSMIC)).contains(0.0);
        needs.tick();
        assertThat(sets).isEmpty();

        needs.exposed(ANA_HERE, GENERAL, 0.5);
        factor(COSMIC);
        needs.tick();
        assertThat(sets).as("the place's own strength").containsExactly(List.of(new TraitBonus("strength", 2)));
    }

    @Test
    void aStrongerKindFeedsWhileAnotherHarms() {
        needs.register(new Stronger("starborn", COSMIC, List.of(new TraitBonus("speed", 2))));
        traits.put("starborn", 1.0);
        is("weak", GENERAL);
        needs.load(ANA_HERE);

        assertThat(factor(GAMMA)).contains(2.0);
        needs.tick();
        assertThat(sets).as("harm feeds nothing").isEmpty();
        assertThat(factor(COSMIC)).contains(0.0);
        needs.tick();
        assertThat(sets).containsExactly(List.of(new TraitBonus("speed", 2)));
    }

    @Test
    void theGuardRefusesOnlyWhereGroupsProtectTheVictimFromTheOwner() {
        ScienceCoreLink.start(context, needs, groups, science(), needs::earth, new GeneSickness(null));
        var guard = (RadiationGuard) offered.get(RadiationGuard.class);
        var ana = net.ofatech.sciencecore.domain.model.PlayerId.of(ANA);
        var bo = net.ofatech.sciencecore.domain.model.PlayerId.of(BO);

        assertThat(guard.allows(ana, Optional.of(bo))).isFalse();
        assertThat(guard.allows(bo, Optional.of(ana))).isTrue();
        assertThat(guard.allows(ana, Optional.empty())).as("nobody knows whose").isTrue();
    }
}
