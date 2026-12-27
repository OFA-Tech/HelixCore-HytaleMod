package net.ofatech.helixcore.application.ability;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.power.FrozenStays;
import net.ofatech.helixcore.application.runtime.HelixCommands;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import org.junit.jupiter.api.Test;

class AbilitiesBuiltInsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void theBuiltInPowersAreRegisteredAndNobodyOwnsThem() {
        AbilityService abilities = service();
        ActionsApi actions = nullActions();
        AbilitiesBuiltIns.register(abilities, actions, facts());

        assertThat(abilities.find("helixcore:second-wind")).isPresent();
        assertThat(abilities.find("helixcore:leap")).isPresent();
        assertThat(abilities.find("helixcore:shove")).isPresent();
        assertThat(abilities.find("helixcore:night-eyes")).isPresent();
        assertThat(abilities.owns(ANA, "helixcore:leap")).isFalse();
        assertThat(abilities.use(ANA, "helixcore:leap").error().code()).isEqualTo("Ability.NotOwned");
    }

    @Test
    void everyBuiltInIsInAGroupThatHasItsOwnWords() {
        AbilityService abilities = service();
        AbilitiesBuiltIns.register(abilities, nullActions(), facts());

        assertThat(abilities.registered())
                .extracting(ability -> ability.id() + " " + ability.group())
                .containsExactly(
                        "helixcore:leap Movement",
                        "helixcore:night-eyes Senses",
                        "helixcore:second-wind Healing",
                        "helixcore:sense-life Senses",
                        "helixcore:shove Combat");
        assertThat(AbilitiesBuiltIns.GROUP_NAMES.keySet())
                .containsExactlyInAnyOrder("Movement", "Senses", "Healing", "Combat");
    }

    @Test
    void secondWindHealsWithALongCooldown() {
        ScriptedAbility secondWind = serviceFind("helixcore:second-wind");
        assertThat(secondWind.cooldown(null)).isEqualTo(Duration.ofSeconds(300));
        assertThat(secondWind.uses().get(0)).containsExactly(new Action.Heal(Action.Target.SELF, 0, 20));
    }

    @Test
    void leapMovesItsUserAndIsRefusedToAFrozenPlayer() {
        ScriptedAbility leap = serviceFind("helixcore:leap");
        assertThat(leap.movesUser()).isTrue();
        assertThat(leap.cooldown(null)).isEqualTo(Duration.ofSeconds(10));
        assertThat(leap.uses().get(0)).containsExactly(new Action.Launch(15, 8));

        FrozenStays frozen = new FrozenStays(uuid -> true, player -> {}, Clock.systemUTC());
        assertThat(frozen.holdsBack(ANA, leap)).contains(FrozenStays.FROZEN);

        FrozenStays awake = new FrozenStays(uuid -> false, player -> {}, Clock.systemUTC());
        assertThat(awake.holdsBack(ANA, leap)).isEmpty();
    }

    @Test
    void shovePushesWhatIsInFront() {
        ScriptedAbility shove = serviceFind("helixcore:shove");
        assertThat(shove.uses().get(0)).containsExactly(new Action.Push(Action.Target.LOOKED_AT, 6, 12));
        assertThat(shove.cooldown(null)).isEqualTo(Duration.ofSeconds(8));
    }

    @Test
    void nightEyesGrantsDarkVision() {
        ScriptedAbility nightEyes = serviceFind("helixcore:night-eyes");
        assertThat(nightEyes.uses().get(0))
                .containsExactly(new Action.Bonus("helixcore:dark-vision", 1, Duration.ofSeconds(600)));
    }

    @Test
    void senseLifeMarksCreaturesAndNotPlayers() {
        ScriptedAbility senseLife = serviceFind("helixcore:sense-life");
        assertThat(senseLife.cooldown(null)).isEqualTo(Duration.ofSeconds(20));
        assertThat(senseLife.uses().get(0))
                .containsExactly(new Action.Effect(
                        Action.Target.CREATURES_AROUND, 8, "Bear_Voidtaken_Charge_VFX", Duration.ofSeconds(6)));
    }

    @Test
    void aPackWithTheSameIdReplacesTheBuiltIn() {
        AbilityService abilities = service();
        ActionsApi actions = nullActions();
        AbilitiesBuiltIns.register(abilities, actions, facts());

        assertThat(abilities.find("helixcore:leap").get().movesUser()).isTrue();

        abilities.register(
                "mypack",
                0,
                new ScriptedAbility(
                        actions, new ScriptedAbility.Spec("helixcore:leap", Activation.PRESS).movesUser(false)));
        assertThat(abilities.find("helixcore:leap").get().movesUser()).isFalse();
    }

    @Test
    void nightEyesWorksOnlyAtNightAndAPackReplacementIsNotHeldBack() {
        AbilityService abilities = service();
        ActionsApi actions = nullActions();
        AbilitiesBuiltIns.register(abilities, actions, facts());
        abilities.grant(ANA, "helixcore:night-eyes");

        assertThat(abilities.use(ANA, "helixcore:night-eyes").error().code()).isEqualTo("Ability.Refused");
        night = true;
        assertThat(abilities.use(ANA, "helixcore:night-eyes").isSuccess()).isTrue();

        night = false;
        abilities.register(
                "mypack",
                0,
                new ScriptedAbility(actions, new ScriptedAbility.Spec("helixcore:night-eyes", Activation.PRESS)));
        assertThat(abilities.use(ANA, "helixcore:night-eyes").isSuccess()).isTrue();
    }

    @Test
    void onlyABuiltInNobodyGaveIsLeftOffThePlayersLists() {
        AbilityService abilities = service();
        ActionsApi actions = nullActions();
        AbilitiesBuiltIns.register(abilities, actions, facts());
        abilities.register(
                "mymod", 0, new ScriptedAbility(actions, new ScriptedAbility.Spec("mymod:other", Activation.PRESS)));
        abilities.register(
                "mypack",
                0,
                new ScriptedAbility(actions, new ScriptedAbility.Spec("helixcore:shove", Activation.PRESS)));

        assertThat(abilities.listed(ANA))
                .extracting(net.ofatech.helixcore.domain.model.ability.Ability::id)
                .containsExactly("helixcore:shove", "mymod:other");

        abilities.grant(ANA, "helixcore:leap");
        assertThat(abilities.listed(ANA))
                .extracting(net.ofatech.helixcore.domain.model.ability.Ability::id)
                .containsExactly("helixcore:leap", "helixcore:shove", "mymod:other");

        assertThat(HelixCommands.abilityPicks(abilities, ANA, "hx-use"))
                .containsExactly("helixcore:leap", "helixcore:shove", "mymod:other");
        assertThat(HelixCommands.abilityPicks(abilities, ANA, "hx-slot")).doesNotContain("helixcore:sense-life");
        assertThat(HelixCommands.abilityPicks(abilities, ANA, "hx-revoke")).contains("helixcore:sense-life");
        assertThat(HelixCommands.abilityPicks(abilities, ANA, "hx-grant")).contains("helixcore:sense-life");
    }

    private boolean night;

    private PlayerFacts facts() {
        return (PlayerFacts) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PlayerFacts.class}, (proxy, method, args) -> night);
    }

    private AbilityService service() {
        return new AbilityService(
                TestTables.fresh(),
                new AbilityStore() {
                    @Override
                    public PlayerAbilities load(PlayerId holder) {
                        return PlayerAbilities.EMPTY;
                    }

                    @Override
                    public void save(PlayerId holder, PlayerAbilities value) {}
                },
                new Energy() {
                    @Override
                    public double available(PlayerId holder, String resource) {
                        return 0;
                    }

                    @Override
                    public boolean spend(PlayerId holder, String resource, double amount) {
                        return true;
                    }
                },
                Clock.systemUTC());
    }

    private ScriptedAbility serviceFind(String id) {
        AbilityService abilities = service();
        ActionsApi actions = nullActions();
        AbilitiesBuiltIns.register(abilities, actions, facts());
        return (ScriptedAbility) abilities.find(id).orElseThrow(() -> new AssertionError("missing " + id));
    }

    private static ActionsApi nullActions() {
        return (ActionsApi) java.lang.reflect.Proxy.newProxyInstance(
                AbilitiesBuiltInsTest.class.getClassLoader(),
                new Class<?>[] {ActionsApi.class},
                (proxy, method, args) -> null);
    }
}
