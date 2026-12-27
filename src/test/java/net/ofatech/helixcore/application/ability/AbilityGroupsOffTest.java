package net.ofatech.helixcore.application.ability;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import org.junit.jupiter.api.Test;

class AbilityGroupsOffTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final String OFF = "Turned off on this server.";

    private final List<String> used = new ArrayList<>();
    private final List<String> off = new ArrayList<>();
    private double mana = 100;
    private final java.util.Map<PlayerId, PlayerAbilities> saved = new java.util.HashMap<>();

    private final AbilityService abilities = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return saved.getOrDefault(player, PlayerAbilities.EMPTY);
                }

                @Override
                public void save(PlayerId player, PlayerAbilities now) {
                    saved.put(player, now);
                }
            },
            new Energy() {
                @Override
                public double available(PlayerId player, String energyId) {
                    return mana;
                }

                @Override
                public boolean spend(PlayerId player, String energyId, double amount) {
                    mana -= amount;
                    return true;
                }
            },
            Clock.systemUTC());

    private final class Jab extends Ability {

        private final String category;
        private final String group;

        Jab(String id, String category, String group) {
            super(id, Activation.PRESS);
            this.category = category;
            this.group = group;
            abilities.register("demo", 0, this);
            abilities.grant(ANA, id);
        }

        @Override
        public String category() {
            return category;
        }

        @Override
        public String group() {
            return group;
        }

        @Override
        public java.util.Optional<Cost> cost() {
            return java.util.Optional.of(new Cost("mana", 30));
        }

        @Override
        public int dailyUses() {
            return 1;
        }

        @Override
        public void onUse(PlayerId player, AbilityUse use) {
            used.add(id());
        }
    }

    private AbilityGroupsOffTest() {
        abilities.turnedOff(() -> off, names -> {
            off.clear();
            off.addAll(names);
            abilities.groupsChanged();
            return net.ofatech.controlcore.domain.result.Result.success();
        });
        new Jab("demo:punch", "Demo", "Fists");
        new Jab("demo:kick", "Demo", "Feet");
        new Jab("demo:wave", "Other", "Fists");
    }

    private static PlayerItems holding(String itemId, List<String> taken) {
        return (PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                PlayerItems.class.getClassLoader(), new Class<?>[] {PlayerItems.class}, (proxy, method, args) -> {
                    if (method.getName().equals("held")) {
                        return java.util.Optional.of(itemId);
                    }
                    taken.add(method.getName());
                    return true;
                });
    }

    private String refusal(String abilityId) {
        return abilities.use(ANA, abilityId).isSuccess()
                ? ""
                : abilities.use(ANA, abilityId).error().code();
    }

    @Test
    void aPressInAnOffGroupSpendsNothing() {
        off.add("Demo");

        assertThat(refusal("demo:punch")).isEqualTo("Ability.Refused");
        assertThat(abilities.locked(ANA, "demo:punch")).contains(OFF);
        assertThat(mana).isEqualTo(100);
        assertThat(used).isEmpty();
        off.clear();
        assertThat(refusal("demo:punch"))
                .as("no cooldown or daily use was taken")
                .isEmpty();
    }

    @Test
    void namesMatchIgnoringCaseAndAnUnknownNameDoesNothing() {
        off.add("dEMO/fISTS");
        off.add("nobody/here");

        assertThat(refusal("demo:punch")).isEqualTo("Ability.Refused");
        assertThat(refusal("demo:kick")).isEmpty();
    }

    @Test
    void oneGroupOffLeavesTheRestOfItsCategoryAndTheSameGroupElsewhereOn() {
        off.add("Demo/Fists");

        assertThat(abilities.usable(ANA, ability -> true))
                .extracting(Ability::id)
                .containsExactlyInAnyOrder("demo:kick", "demo:wave");
    }

    @Test
    void aCategoryOffCoversAllItsGroups() {
        off.add("Demo");

        assertThat(abilities.usable(ANA, ability -> true))
                .extracting(Ability::id)
                .containsExactly("demo:wave");
    }

    @Test
    void slotsIncantationsAndScrollsAreRefusedAndTheScrollStays() {
        abilities.setSlot(ANA, 1, "demo:punch");
        abilities.scroll("Scroll_Of_Punch", "demo:punch");
        List<String> taken = new ArrayList<>();
        abilities.inventory(holding("Scroll_Of_Punch", taken));
        off.add("Demo");

        assertThat(abilities.useSlot(ANA, 1).isFailure()).isTrue();
        var read = abilities.read(ANA);
        assertThat(read.isFailure()).isTrue();
        assertThat(read.error().code()).isEqualTo("Ability.Refused");
        assertThat(taken).isEmpty();
        assertThat(used).isEmpty();
    }

    private final class Aura extends Ability {

        Aura(String id, Activation activation, String category) {
            super(id, activation);
            this.category = category;
            abilities.register("demo", 0, this);
            abilities.grant(ANA, id);
        }

        private final String category;

        @Override
        public String category() {
            return category;
        }

        @Override
        public void onUse(PlayerId player, AbilityUse use) {
            used.add(id() + " " + use.kind());
        }

        @Override
        public void onCombo(PlayerId player, net.ofatech.helixcore.domain.model.combo.ComboMatch match) {
            used.add(id() + " COMBO");
        }
    }

    private boolean toggled(String abilityId) {
        return abilities.of(ANA).instance(abilityId).toggled();
    }

    @Test
    void aToggleGoesOffWithItsGroupAndStaysOff() {
        new Aura("demo:aura", Activation.TOGGLE, "Demo");
        new Aura("demo:glow", Activation.TOGGLE, "Other");
        abilities.use(ANA, "demo:aura");
        abilities.use(ANA, "demo:glow");
        used.clear();

        off.add("Demo");
        abilities.groupsChanged();

        assertThat(toggled("demo:aura")).isFalse();
        assertThat(toggled("demo:glow")).isTrue();
        assertThat(used).containsExactly("demo:aura TOGGLED_OFF");
        off.clear();
        abilities.groupsChanged();
        assertThat(toggled("demo:aura")).isFalse();
    }

    @Test
    void aPlayerWhoWasAwayHasTheToggleSwitchedOffOnJoining() {
        new Aura("demo:aura", Activation.TOGGLE, "Demo");
        abilities.use(ANA, "demo:aura");
        abilities.forget(ANA);

        off.add("Demo");
        abilities.switchOffGroups(ANA);

        assertThat(toggled("demo:aura")).isFalse();
    }

    @Test
    void aGroupTurnedOffAndOnWhileAwayLeavesTheToggleOn() {
        new Aura("demo:aura", Activation.TOGGLE, "Demo");
        abilities.use(ANA, "demo:aura");
        abilities.forget(ANA);

        off.add("Demo");
        abilities.groupsChanged();
        off.clear();
        abilities.groupsChanged();
        abilities.switchOffGroups(ANA);

        assertThat(toggled("demo:aura")).isTrue();
    }

    @Test
    void aComboWhoseResultIsOffDoesNotFire() {
        new Aura("demo:jab", Activation.PRESS, "Other");
        new Aura("demo:uppercut", Activation.PRESS, "Demo");
        abilities.register(
                "demo",
                0,
                new net.ofatech.helixcore.domain.model.combo.Combo(
                        "demo:finisher",
                        List.of(
                                net.ofatech.helixcore.domain.model.combo.ComboStep.of(
                                        "demo:jab", java.time.Duration.ofHours(1)),
                                net.ofatech.helixcore.domain.model.combo.ComboStep.of(
                                        "demo:jab", java.time.Duration.ofHours(1))),
                        "demo:uppercut"));
        List<String> signals = new ArrayList<>();
        abilities.onSignal((player, signal) -> signals.add(signal));
        off.add("Demo");

        abilities.use(ANA, "demo:jab");
        abilities.use(ANA, "demo:jab");

        assertThat(used).containsExactly("demo:jab PRESSED", "demo:jab PRESSED");
        assertThat(signals).doesNotContain("combo:demo:finisher");
    }

    @Test
    void aChargeStartedBeforeTheSwitchIsRefusedAndDropped() {
        new Aura("demo:beam", Activation.CHARGE, "Demo");
        abilities.use(ANA, "demo:beam");
        off.add("Demo");
        used.clear();

        assertThat(abilities.use(ANA, "demo:beam").isFailure()).isTrue();
        assertThat(abilities.charging(ANA, "demo:beam")).isEmpty();
        assertThat(used).isEmpty();
    }

    @Test
    void theApiListsEveryCategoryGroupAndKeptName() {
        off.add("demo/fists");
        off.add("Gone");

        assertThat(abilities.groups())
                .extracting(group -> group.name() + " " + group.abilityIds() + " " + group.off())
                .containsExactly(
                        "Demo [demo:kick, demo:punch] false",
                        "Demo/Feet [demo:kick] false",
                        "Demo/Fists [demo:punch] true",
                        "Gone [] true",
                        "Other [demo:wave] false",
                        "Other/Fists [demo:wave] false");
        assertThat(abilities.isOff("demo:punch")).isTrue();
        assertThat(abilities.isOff("demo:kick")).isFalse();
        assertThat(abilities.isOff("demo:nothing")).isFalse();
    }

    @Test
    void theApiTurnsAGroupOffOnceAndOnAgainByAnyCasing() {
        assertThat(abilities.setGroupOff(" demo/FISTS ", true).isSuccess()).isTrue();
        abilities.setGroupOff("Demo/Fists", true);
        assertThat(off).containsExactly("Demo/Fists");

        abilities.setGroupOff("DEMO/fists", false);
        assertThat(off).isEmpty();
        assertThat(abilities.setGroupOff("  ", true).isFailure()).isTrue();
        assertThat(off).isEmpty();
    }

    @Test
    void theAdminCommandListsAndSwitches() {
        assertThat(AbilityGroupCommands.run(ANA, abilities, "", "")).contains("Demo/Fists: on - demo:punch");

        assertThat(AbilityGroupCommands.run(ANA, abilities, "Demo", ""))
                .contains("Demo: off - demo:kick, demo:punch", "Demo/Fists: off - demo:punch", "Other: on - demo:wave");
        assertThat(off).containsExactly("Demo");

        assertThat(AbilityGroupCommands.run(ANA, abilities, "Later", "")).contains("Later: off - not registered");
        AbilityGroupCommands.run(ANA, abilities, "", "Demo");
        assertThat(off).containsExactly("Later");
    }

    @Test
    void theRealSettingSwitchesTogglesOffAndKeepsWhatTheApiSaves() {
        var setting = AbilityGroupSettings.register(realSettings(), abilities);
        new Aura("demo:aura", Activation.TOGGLE, "Demo");
        abilities.use(ANA, "demo:aura");

        assertThat(setting.get()).isEmpty();
        assertThat(setting.set(List.of("Demo")).isSuccess()).isTrue();

        assertThat(toggled("demo:aura")).isFalse();
        assertThat(refusal("demo:punch")).isEqualTo("Ability.Refused");
        assertThat(abilities.setGroupOff("Other", true).isSuccess()).isTrue();
        assertThat(setting.get()).containsExactly("Demo", "Other");
    }

    private static <T> T nothing(Class<T> type) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
                    Class<?> result = method.getReturnType();
                    if (result == java.util.Optional.class) {
                        return java.util.Optional.empty();
                    }
                    return result == java.util.Map.class ? java.util.Map.of() : null;
                }));
    }

    private static net.ofatech.controlcore.domain.ports.config.SettingStore memoryStore() {
        var saved = new java.util.HashMap<Object, String>();
        return (net.ofatech.controlcore.domain.ports.config.SettingStore) java.lang.reflect.Proxy.newProxyInstance(
                AbilityGroupsOffTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.controlcore.domain.ports.config.SettingStore.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> java.util.Optional.ofNullable(saved.get(args[0]));
                    case "put" -> {
                        saved.put(args[0], (String) args[1]);
                        yield null;
                    }
                    case "remove" -> {
                        saved.remove(args[0]);
                        yield null;
                    }
                    case "all" -> java.util.Map.copyOf(saved);
                    default -> null;
                });
    }

    // ControlCore's own registry, so validation, saving and change notices are the game's.
    private static net.ofatech.controlcore.api.SettingsApi realSettings() {
        var bus = new net.ofatech.controlcore.application.event.DomainEventBus(
                nothing(net.ofatech.controlcore.domain.ports.system.Log.class));
        var registry = new net.ofatech.controlcore.application.settings.SettingsRegistry(
                memoryStore(),
                new net.ofatech.helixcore.infrastructure.persistence.TestSaves().data(),
                bus,
                bus,
                nothing(net.ofatech.controlcore.domain.ports.system.Log.class),
                new net.ofatech.controlcore.application.settings.ModNames());
        return (net.ofatech.controlcore.api.SettingsApi) java.lang.reflect.Proxy.newProxyInstance(
                AbilityGroupsOffTest.class.getClassLoader(),
                new Class<?>[] {net.ofatech.controlcore.api.SettingsApi.class},
                (proxy, method, args) -> registry.register(
                        (net.ofatech.controlcore.domain.model.settings.SettingDefinition<?>) args[0]));
    }
}
