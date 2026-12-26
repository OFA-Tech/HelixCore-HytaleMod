package net.ofatech.helixcore.application.need;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.need.Weakness;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class WeaknessesBuiltInsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, List<Contribution>> carried = new HashMap<>();
    private final List<Action> ran = new ArrayList<>();
    private final List<String> warned = new ArrayList<>();
    private boolean inSunlight;
    private boolean night;
    private boolean swimming;
    private int moonPhase = -1;
    private String weakTo = "";

    private final PowersApi powers = (PowersApi) java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("energies")) {
                    return Set.of();
                }
                if (method.getName().equals("trait")) {
                    return hasWeak((String) args[1]) ? 1.0 : 0.0;
                }
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    carried.put((PlayerId) args[0] + " " + args[1], gives);
                }
                return null;
            });

    private boolean hasWeak(String id) {
        return (" " + weakTo + " ").contains(" " + id + " ");
    }

    private final NeedService needs = new NeedService(
            TestTables.fresh(),
            new EnergyService(
                    TestTables.fresh(),
                    new Energy() {
                        @Override
                        public double available(PlayerId player, String resource) {
                            return 0;
                        }

                        @Override
                        public boolean spend(PlayerId player, String resource, double amount) {
                            return true;
                        }
                    },
                    new StateStore<>() {
                        @Override
                        public Resource.State load(PlayerId player) {
                            return Resource.State.EMPTY;
                        }

                        @Override
                        public void save(PlayerId player, Resource.State state) {}
                    },
                    (player, energy) -> false,
                    (player, energy) -> false,
                    Clock.systemUTC()),
            powers,
            new PlayerFacts() {
                @Override
                public boolean inSunlight(PlayerId player) {
                    return inSunlight;
                }

                @Override
                public double healthFraction(PlayerId player) {
                    return 1;
                }

                @Override
                public boolean night(PlayerId player) {
                    return night;
                }

                @Override
                public int moonPhase(PlayerId player) {
                    return moonPhase;
                }

                @Override
                public boolean moving(PlayerId player, String state) {
                    return "swimming".equals(state) && swimming;
                }
            },
            (player, actions) -> ran.addAll(actions),
            (player, title, body) -> warned.add(title + ": " + body));

    @Test
    void aPlayerGrantedNoneOfTheBuiltInsHasNoWeaknessAndNoEffect() {
        WeaknessesBuiltIns.register(needs);
        needs.load(ANA);
        needs.tick();
        assertThat(ran).isEmpty();
        assertThat(carried).isEmpty();
        assertThat(needs.weaknessesOf(ANA)).isEmpty();
    }

    @Test
    void theWarningAndTheListAreInThePlayersWords() {
        net.ofatech.helixcore.application.Refusals.words((player, text) -> "pt " + text.fallbackText());
        try {
            WeaknessesBuiltIns.register(needs);
            weakTo = " helixcore:sunburn ";
            needs.load(ANA);
            inSunlight = true;
            needs.tick();
            assertThat(warned).containsExactly("pt Sunburn: pt The sun burns you.");
            assertThat(needs.weaknessesOf(ANA).keySet()).containsExactly("pt Sunburn");
        } finally {
            net.ofatech.helixcore.application.Refusals.words((player, text) -> text.fallbackText());
        }
    }

    @Test
    void sunburnHarmsOnlyInSunlight() {
        WeaknessesBuiltIns.register(needs);
        weakTo = " helixcore:sunburn ";
        needs.load(ANA);

        inSunlight = false;
        needs.tick();
        assertThat(ran).isEmpty();

        inSunlight = true;
        needs.tick();
        assertThat(ran).containsExactly(new Action.Damage(Action.Target.SELF, 0, 1));

        inSunlight = false;
        ran.clear();
        needs.tick();
        assertThat(ran).isEmpty();
    }

    @Test
    void nightFrailWeakensOnlyAtNight() {
        WeaknessesBuiltIns.register(needs);
        weakTo = " helixcore:night-frail ";
        needs.load(ANA);
        String key = ANA.value() + " weakness:helixcore:night-frail";

        night = true;
        needs.tick();
        assertThat(carried.get(key)).containsExactly(new TraitBonus("helixcore:strength", -0.25));

        night = false;
        needs.tick();
        assertThat(carried.get(key)).isEmpty();
    }

    @Test
    void waterSickSlowsOnlyWhileSwimming() {
        WeaknessesBuiltIns.register(needs);
        weakTo = " helixcore:water-sick ";
        needs.load(ANA);
        String key = ANA.value() + " weakness:helixcore:water-sick";

        swimming = true;
        needs.tick();
        assertThat(carried.get(key)).containsExactly(new TraitBonus("helixcore:move-speed", 0.7));

        swimming = false;
        needs.tick();
        assertThat(carried.get(key)).isEmpty();
    }

    @Test
    void frostAndFireWeakAlwaysHurtMore() {
        WeaknessesBuiltIns.register(needs);
        weakTo = " helixcore:frost-weak helixcore:fire-weak ";
        needs.load(ANA);

        needs.tick();
        assertThat(carried.get(ANA.value() + " weakness:helixcore:frost-weak"))
                .containsExactly(new TraitBonus("helixcore:resistance-ice", -0.5));
        assertThat(carried.get(ANA.value() + " weakness:helixcore:fire-weak"))
                .containsExactly(new TraitBonus("helixcore:resistance-fire", -0.5));

        weakTo = "";
        needs.tick();
        assertThat(carried.get(ANA.value() + " weakness:helixcore:frost-weak")).isEmpty();
        assertThat(carried.get(ANA.value() + " weakness:helixcore:fire-weak")).isEmpty();
    }

    @Test
    void moonMadOnlyOnTheFullMoon() {
        WeaknessesBuiltIns.register(needs);
        weakTo = " helixcore:moon-mad ";
        needs.load(ANA);
        String key = ANA.value() + " weakness:helixcore:moon-mad";
        List<Contribution> mad = List.of(
                new TraitBonus("helixcore:strength", 0.25),
                new TraitBonus("helixcore:resistance-physical", -0.25),
                new TraitBonus("helixcore:resistance-slashing", -0.25),
                new TraitBonus("helixcore:resistance-bludgeoning", -0.25),
                new TraitBonus("helixcore:resistance-projectile", -0.25),
                new TraitBonus("helixcore:resistance-fire", -0.25),
                new TraitBonus("helixcore:resistance-ice", -0.25),
                new TraitBonus("helixcore:resistance-poison", -0.25),
                new TraitBonus("helixcore:resistance-lightning", -0.25),
                new TraitBonus("helixcore:resistance-fall", -0.25));

        moonPhase = 0;
        needs.tick();
        assertThat(carried.get(key)).isNullOrEmpty();

        night = true;
        needs.tick();
        assertThat(carried.get(key)).containsExactly(mad.toArray(new Contribution[0]));

        moonPhase = 1;
        needs.tick();
        assertThat(carried.get(key)).isEmpty();
    }

    @Test
    void aPackWithTheSameIdReplacesTheBuiltIn() {
        WeaknessesBuiltIns.register(needs);
        weakTo = " helixcore:sunburn ";
        needs.load(ANA);
        inSunlight = true;
        needs.tick();
        assertThat(needs.weaknessesOf(ANA).keySet()).containsExactly("Sunburn");

        needs.register(
                "mypack",
                0,
                new Weakness(
                        "helixcore:sunburn",
                        "Pack Sunburn",
                        GeneTrigger.Condition.inSunlight(),
                        "",
                        List.of(new Action.Damage(Action.Target.SELF, 0, 5)),
                        List.of()));
        ran.clear();
        needs.tick();
        assertThat(needs.weaknessesOf(ANA).keySet()).containsExactly("Pack Sunburn");
        assertThat(ran).containsExactly(new Action.Damage(Action.Target.SELF, 0, 5));
    }
}
