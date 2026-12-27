package net.ofatech.helixcore.application.ability;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.ports.PlayerFacts;

/**
 * Ready-made powers HelixCore ships under its own ids. Nobody has them unless a content pack or an addon grants
 * one, so they change no one's play. A pack with the same id replaces a built-in.
 */
public final class AbilitiesBuiltIns {

    // Named as an admin types them to switch one off.
    private enum Group {
        Movement,
        Combat,
        Senses,
        Healing
    }

    /** The built-in powers' groups by the name an admin switches them off with, and what a player reads. */
    public static final Map<String, Text> GROUP_NAMES = Map.of(
            Group.Movement.name(), Text.key("helixcore.ability_group.movement", "Movement"),
            Group.Combat.name(), Text.key("helixcore.ability_group.combat", "Combat"),
            Group.Senses.name(), Text.key("helixcore.ability_group.senses", "Senses"),
            Group.Healing.name(), Text.key("helixcore.ability_group.healing", "Healing"));

    private AbilitiesBuiltIns() {}

    public static List<Ability> register(AbilityService abilities, ActionsApi actions, PlayerFacts facts) {
        List<Ability> ready = new ArrayList<>();
        ready(
                ready,
                abilities,
                new ScriptedAbility(
                        actions,
                        new ScriptedAbility.Spec("helixcore:second-wind", Activation.PRESS)
                                .group(Group.Healing.name())
                                .name(Text.key("helixcore.ability.second_wind.name", "Second Wind"))
                                .description(Text.key(
                                        "helixcore.ability.second_wind.description",
                                        "Heal yourself, ready again after a long cooldown."))
                                .cooldown(Duration.ofSeconds(300))
                                .onUse(List.of(new Action.Heal(Action.Target.SELF, 0, 20)))));
        ready(
                ready,
                abilities,
                new ScriptedAbility(
                        actions,
                        new ScriptedAbility.Spec("helixcore:leap", Activation.PRESS)
                                .group(Group.Movement.name())
                                .name(Text.key("helixcore.ability.leap.name", "Leap"))
                                .description(Text.key(
                                        "helixcore.ability.leap.description", "Launch yourself forward and up."))
                                .cooldown(Duration.ofSeconds(10))
                                .movesUser(true)
                                .onUse(List.of(new Action.Launch(15, 8)))));
        ready(
                ready,
                abilities,
                new ScriptedAbility(
                        actions,
                        new ScriptedAbility.Spec("helixcore:shove", Activation.PRESS)
                                .group(Group.Combat.name())
                                .name(Text.key("helixcore.ability.shove.name", "Shove"))
                                .description(Text.key(
                                        "helixcore.ability.shove.description", "Push away what is in front of you."))
                                .cooldown(Duration.ofSeconds(8))
                                .onUse(List.of(new Action.Push(Action.Target.LOOKED_AT, 6, 12)))));
        Ability nightEyes = new ScriptedAbility(
                actions,
                new ScriptedAbility.Spec("helixcore:night-eyes", Activation.PRESS)
                        .group(Group.Senses.name())
                        .name(Text.key("helixcore.ability.night_eyes.name", "Night Eyes"))
                        .description(Text.key("helixcore.ability.night_eyes.description", "See in the dark at night."))
                        .onUse(List.of(new Action.Bonus("helixcore:dark-vision", 1, Duration.ofSeconds(600)))));
        ready(
                ready,
                abilities,
                new ScriptedAbility(
                        actions,
                        new ScriptedAbility.Spec("helixcore:sense-life", Activation.PRESS)
                                .group(Group.Senses.name())
                                .name(Text.key("helixcore.ability.sense_life.name", "Sense Life"))
                                .description(Text.key(
                                        "helixcore.ability.sense_life.description",
                                        "Marks creatures near you for a few seconds."))
                                .cooldown(Duration.ofSeconds(20))
                                .onUse(List.of(new Action.Effect(
                                        Action.Target.CREATURES_AROUND,
                                        8,
                                        "Bear_Voidtaken_Charge_VFX",
                                        Duration.ofSeconds(6))))));
        // Held against this instance, so a pack that replaces the id sets its own rule.
        ready(ready, abilities, nightEyes);
        abilities.beforeUse((player, ability) -> ability == nightEyes && !facts.night(player)
                ? Optional.of(
                        Refusals.said(player, Text.key("helixcore.answer.only_at_night", "That only works at night.")))
                : Optional.empty());
        return ready;
    }

    private static void ready(List<Ability> ready, AbilityService abilities, Ability ability) {
        ready.add(ability);
        abilities.register("helixcore", Entries.BUILT_IN, ability);
        abilities.listOnlyWhenOwned(ability);
    }
}
