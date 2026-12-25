package net.ofatech.helixcore.application.ability;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.domain.model.ability.CustomSpell;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Action.Target;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** A spell put together from learnt parts costs and does what its parts say. */
class CustomSpellServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, Double> traits = new HashMap<>();
    private final Map<PlayerId, CustomSpell.State> saved = new HashMap<>();
    private final List<Action> cast = new ArrayList<>();
    private double mana = 100;

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] {PowersApi.class},
            (proxy, method, args) -> method.getName().equals("trait") ? traits.getOrDefault(args[1], 0.0) : null);

    private boolean refuses;

    @Test
    void aSpellIsComposedFromLearntPartsAndCastForWhatTheyCost() {
        CustomSpellService spells = new CustomSpellService(
                new StateStore<>() {
                    @Override
                    public CustomSpell.State load(PlayerId player) {
                        return saved.getOrDefault(player, CustomSpell.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, CustomSpell.State state) {
                        saved.put(player, state);
                    }
                },
                powers,
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return mana;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        if (refuses) {
                            return false;
                        }
                        mana -= amount;
                        return true;
                    }
                },
                new ActionsApi() {
                    @Override
                    public void run(PlayerId player, List<Action> actions) {
                        cast.addAll(actions);
                    }

                    @Override
                    public void on(String signal, List<Action> actions) {}
                },
                Clock.systemUTC());
        spells.register(new CustomSpell.Element("fire", "Fire", "mana", 5, 4, "burning", Optional.empty()));
        spells.register(new CustomSpell.Shape("burst", "Burst", Target.AROUND, 5, 2, Duration.ofMinutes(1)));

        assertThat(spells.cast(ANA)).startsWith("You have no spell");
        assertThat(spells.compose(ANA, "fire", "burst", 1)).isEqualTo("You have not learnt the element fire.");
        traits.put("fire", 1.0);
        traits.put("burst", 1.0);
        assertThat(spells.compose(ANA, "fire", "burst", 3)).isEqualTo("You can compose a spell of strength 1 to 1.");
        traits.put(CustomSpell.STRENGTH, 3.0);
        assertThat(spells.compose(ANA, "fire", "burst", 3))
                .isEqualTo("Your spell is Fire Burst of strength 3: 30 mana a cast.");

        refuses = true;
        assertThat(spells.cast(ANA)).isEqualTo("Your spell costs 30 mana.");
        assertThat(cast).as("nothing without the charge").isEmpty();
        refuses = false;
        assertThat(spells.cast(ANA)).isEmpty();
        assertThat(mana).isEqualTo(70);
        assertThat(cast)
                .containsExactly(
                        new Action.Damage(Target.AROUND, 5, 12),
                        new Action.Mark(Target.AROUND, 5, "burning", 3, 5, Duration.ofSeconds(10)));
        assertThat(spells.cast(ANA)).as("the shape's cooldown").isEqualTo("Your spell is not ready.");

        composedOnTheSpellTab(spells);

        spells.forget(ANA);
        traits.put("fire", 0.0);
        assertThat(spells.cast(ANA)).isEqualTo("You no longer know the parts of your spell.");
    }

    private void composedOnTheSpellTab(CustomSpellService spells) {
        HubSession.Tab tab = HubTabs.spell(spells);
        assertThat(tab.page(ANA).cards())
                .extracting(HubSession.Card::action)
                .contains("element|fire", "shape|burst", "stronger", "weaker", "compose");

        tab.act(ANA, "element|fire");
        tab.act(ANA, "shape|burst");
        tab.act(ANA, "stronger");
        for (int press = 0; press < 5; press++) {
            tab.act(ANA, "stronger");
        }
        tab.act(ANA, "weaker");

        assertThat(tab.act(ANA, "compose")).isEqualTo("Your spell is Fire Burst of strength 2: 20 mana a cast.");
        assertThat(spells.of(ANA)).contains(new CustomSpell("fire", "burst", 2));
    }
}
