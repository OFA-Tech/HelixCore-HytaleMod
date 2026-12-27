package net.ofatech.helixcore.application.ability;

import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.AbilitiesApi.AbilityGroup;
import net.ofatech.helixcore.application.Refusals;

/** What /hx-ability-groups answers: the switch asked for, if any, then every group. */
public final class AbilityGroupCommands {

    private AbilityGroupCommands() {}

    public static String run(PlayerId admin, AbilityService abilities, String turnOff, String turnOn) {
        for (boolean off : new boolean[] {true, false}) {
            String name = off ? turnOff : turnOn;
            if (name != null && !name.isBlank()) {
                var done = abilities.setGroupOff(name, off);
                if (done.isFailure()) {
                    return Refusals.said(admin, done.error());
                }
            }
        }
        return abilities.groups().stream().map(group -> line(admin, group)).collect(Collectors.joining("\n"));
    }

    private static String line(PlayerId admin, AbilityGroup group) {
        String state = Refusals.said(
                admin,
                group.off()
                        ? Text.key("helixcore.ability_groups.off", "off")
                        : Text.key("helixcore.ability_groups.on", "on"));
        String abilities = group.abilityIds().isEmpty()
                ? Refusals.said(admin, Text.key("helixcore.ability_groups.none", "not registered"))
                : String.join(", ", group.abilityIds());
        return Refusals.said(
                admin,
                Text.key("helixcore.ability_groups.line", "{name}: {state} - {abilities}")
                        .with("name", group.name(), "state", state, "abilities", abilities));
    }
}
