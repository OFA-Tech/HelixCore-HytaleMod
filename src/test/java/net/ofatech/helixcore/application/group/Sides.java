package net.ofatech.helixcore.application.group;

import net.ofatech.helixcore.domain.model.group.Faction;

/** Makes factions count as sides, which the running mod does not do yet. */
public final class Sides {

    private Sides() {}

    public static void byFaction(GroupService groups) {
        groups.sideRule(id -> groups.factions().of(id).map(Faction::id).orElse(id));
    }
}
