package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.FormsApi.Learned;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.Test;

class LearnedFormsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());

    private final java.util.Map<PlayerId, PlayerAbilities> granted = new java.util.HashMap<>();
    private final AbilityService abilities = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return granted.getOrDefault(player, PlayerAbilities.EMPTY);
                }

                @Override
                public void save(PlayerId player, PlayerAbilities now) {
                    granted.put(player, now);
                }
            },
            new Energy() {
                @Override
                public double available(PlayerId player, String energyId) {
                    return 0;
                }

                @Override
                public boolean spend(PlayerId player, String energyId, double amount) {
                    return false;
                }
            },
            Clock.systemUTC());
    private final FormService forms =
            new FormService(TestTables.fresh(), quiet(PowersApi.class), (player, signal) -> {}, Clock.systemUTC());

    LearnedFormsTest() {
        forms.learnFrom(abilities);
    }

    private static <T> T quiet(Class<T> type) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> null));
    }

    private Subscription form(String id) {
        return forms.register("demo", 0, Form.of(id, id, List.of()));
    }

    private void ability(String id, Action... onUse) {
        abilities.register(new ScriptedAbility(
                quiet(ActionsApi.class), new ScriptedAbility.Spec(id, Activation.PRESS).onUse(List.of(onUse))));
    }

    private static Action enter(String formId) {
        return new Action.EnterForm(formId);
    }

    @Test
    void aFormIsLearnedWhileAnAbilityThatEntersItIsOwned() {
        form("demo:wolf");
        ability("demo:howl", enter("demo:wolf"));
        assertThat(forms.learned(ANA)).isEmpty();

        abilities.grant(ANA, "demo:howl");
        assertThat(forms.learned(ANA))
                .containsExactly(new Learned(forms.registered().get(0), "demo:howl"));

        abilities.revoke(ANA, "demo:howl");
        assertThat(forms.learned(ANA)).isEmpty();
    }

    @Test
    void twoAbilitiesForOneFormMakeOneEntryForTheFirstById() {
        form("demo:wolf");
        ability("demo:b", enter("demo:wolf"));
        ability("demo:a", enter("demo:wolf"));
        abilities.grant(ANA, "demo:b");
        abilities.grant(ANA, "demo:a");

        assertThat(forms.learned(ANA)).extracting(Learned::abilityId).containsExactly("demo:a");
    }

    @Test
    void aFormNoOwnedAbilityEntersIsNotLearnedEvenWhileWorn() {
        form("demo:curse");
        forms.enter(ANA, "demo:curse");

        assertThat(forms.learned(ANA)).isEmpty();
    }

    @Test
    void aRemovedFormIsNotLearned() {
        Subscription wolf = form("demo:wolf");
        form("demo:bear");
        ability("demo:shift", enter("demo:wolf"), enter("demo:bear"));
        abilities.grant(ANA, "demo:shift");

        wolf.close();

        assertThat(forms.learned(ANA)).extracting(one -> one.form().id()).containsExactly("demo:bear");
    }

    @Test
    void aFormEnteredInsideAConditionARepeatOrADelayCounts() {
        form("demo:a");
        form("demo:b");
        form("demo:c");
        form("demo:d");
        Condition day = (player, facts) -> true;
        ability(
                "demo:shift",
                new Action.If(day, List.of(enter("demo:a")), List.of(enter("demo:b"))),
                new Action.Repeat(2, java.time.Duration.ofSeconds(1), List.of(enter("demo:c"))),
                new Action.After(java.time.Duration.ofSeconds(1), List.of(enter("demo:d"))));
        abilities.grant(ANA, "demo:shift");

        assertThat(forms.learned(ANA))
                .extracting(one -> one.form().id())
                .containsExactly("demo:a", "demo:b", "demo:c", "demo:d");
    }
}
