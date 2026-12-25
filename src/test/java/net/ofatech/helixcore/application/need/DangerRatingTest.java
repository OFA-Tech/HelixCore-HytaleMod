package net.ofatech.helixcore.application.need;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.need.Rating;
import net.ofatech.helixcore.domain.model.need.Stronger;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Trait;
import org.junit.jupiter.api.Test;

class DangerRatingTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final String SUN = "multiversaltale:radiation";
    private static final String COLD = "multiversaltale:cold";

    private final Map<String, Double> traits = new HashMap<>();
    private final Map<String, Trait> registered = new HashMap<>(Map.of(
            "speed", new Trait("speed", Trait.Stacking.MULTIPLY, 1),
            "glow", new Trait("glow", Trait.Stacking.MAX, 0)));
    private final List<Object> sets = new ArrayList<>();

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "traits":
                        return Map.copyOf(traits);
                    case "trait":
                        return traits.getOrDefault((String) args[1], 0.0);
                    case "find":
                        return Optional.ofNullable(registered.get((String) args[0]));
                    case "energies":
                        return java.util.Set.of();
                    case "set":
                        assertThat(args[1]).isEqualTo("stronger");
                        sets.add(args[2]);
                        return null;
                    default:
                        return null;
                }
            });

    private final NeedService needs = new NeedService(
            TestTables.fresh(), null, powers, null, (player, actions) -> {}, (player, title, body) -> {});

    private Optional<Rating> rating(String danger) {
        return needs.rating(ANA, danger);
    }

    private Object carried() {
        return sets.isEmpty() ? List.of() : sets.getLast();
    }

    private void sunBorn(String trait, String danger, TraitBonus... gives) {
        needs.register(new Stronger(trait, danger, List.of(gives)));
        traits.put(trait, 1.0);
    }

    @Test
    void traitsSayTheRatingAndStrongerBeatsImmuneBeatsTheRest() {
        assertThat(rating(SUN)).as("nothing to say").isEmpty();

        traits.put("helixcore:danger-weak-" + SUN, 1.0);
        assertThat(rating(SUN)).contains(Rating.WEAK);
        traits.put("helixcore:danger-resistant-" + SUN, 1.0);
        assertThat(rating(SUN)).as("they cancel").contains(Rating.NORMAL);
        traits.remove("helixcore:danger-weak-" + SUN);
        assertThat(rating(SUN)).contains(Rating.RESISTANT);
        traits.put("helixcore:danger-immune-" + SUN, 1.0);
        assertThat(rating(SUN)).contains(Rating.IMMUNE);
        assertThat(rating(COLD)).isEmpty();

        sunBorn("sunborn", SUN);
        assertThat(rating(SUN)).contains(Rating.STRONGER);
        traits.remove("sunborn");
        assertThat(rating(SUN)).as("the race is gone").contains(Rating.IMMUNE);
    }

    @Test
    void bonusesGrowInStepsAreSetOnlyOnAStepAndEndWhenTheCallsStop() {
        sunBorn("sunborn", SUN, new TraitBonus("strength", 4), new TraitBonus("speed", 1.8), new TraitBonus("glow", 1));
        needs.load(ANA);

        needs.exposed(ANA, SUN, 0.3);
        needs.tick();
        assertThat(carried())
                .as("half a step counts as the step, and on/off is whole")
                .isEqualTo(List.of(
                        new TraitBonus("glow", 1), new TraitBonus("speed", 1.4), new TraitBonus("strength", 2)));

        needs.exposed(ANA, SUN, 0.45);
        needs.tick();
        assertThat(sets).as("same step, nothing rewritten").hasSize(1);

        needs.exposed(ANA, SUN, 1);
        needs.tick();
        assertThat(carried())
                .isEqualTo(List.of(
                        new TraitBonus("glow", 1), new TraitBonus("speed", 1.8), new TraitBonus("strength", 4)));

        needs.tick();
        assertThat(sets).as("one missed call does not flicker").hasSize(2);
        needs.tick();
        needs.tick();
        assertThat(carried()).isEqualTo(List.of());

        needs.exposed(ANA, SUN, 0);
        needs.tick();
        assertThat(carried()).isEqualTo(List.of());
    }

    @Test
    void twoDangersDoNotAddUpTheSameBonusAndTheLargerCounts() {
        sunBorn("sunborn", SUN, new TraitBonus("strength", 4), new TraitBonus("speed", 1.2));
        sunBorn("frostborn", COLD, new TraitBonus("strength", 1), new TraitBonus("speed", 0.5));
        needs.load(ANA);

        needs.exposed(ANA, SUN, 1);
        needs.exposed(ANA, COLD, 1);
        needs.tick();

        assertThat(carried()).isEqualTo(List.of(new TraitBonus("speed", 0.5), new TraitBonus("strength", 4)));
    }

    @Test
    void losingTheTraitDeathOrLeavingEndsItAndItNeverKeepsItselfAlive() {
        sunBorn(
                "sunborn",
                SUN,
                new TraitBonus("sunborn", 1),
                new TraitBonus("frostborn", 1),
                new TraitBonus("helixcore:danger-immune-" + COLD, 1),
                new TraitBonus("strength", 4));
        sunBorn("frostborn", COLD);
        traits.remove("frostborn");
        needs.load(ANA);
        List<TraitBonus> only = List.of(new TraitBonus("strength", 4));

        needs.exposed(ANA, SUN, 1);
        needs.tick();
        assertThat(carried()).as("no traits that would feed stronger").isEqualTo(only);

        traits.remove("sunborn");
        needs.tick();
        assertThat(carried()).isEqualTo(List.of());

        traits.put("sunborn", 1.0);
        needs.tick();
        needs.endExposure(ANA);
        needs.tick();
        assertThat(carried()).as("death or a change of world").isEqualTo(List.of());

        needs.exposed(ANA, SUN, 1);
        needs.tick();
        needs.forget(ANA);
        needs.exposed(ANA, SUN, 1);
        needs.load(ANA);
        int before = sets.size();
        needs.tick();
        assertThat(sets).as("nothing of before leaving comes back").hasSize(before);
    }
}
