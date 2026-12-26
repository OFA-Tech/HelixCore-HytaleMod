package net.ofatech.helixcore.application.creature;

import net.ofatech.helixcore.domain.model.creature.CreatureMemory.View;

/** How what a creature remembers ranks among, and speaks to, the game's own attitudes. */
public final class AttitudeRules {

    private AttitudeRules() {}

    public static int priority(int overrides) {
        // After scripted overrides, before spawn lineage and reputation (both 100) and species (200).
        return overrides + 50;
    }

    public static <T> T attitude(View seen, T hostile, T friendly) {
        if (seen == View.NONE) {
            return null;
        }
        return seen == View.HOSTILE ? hostile : friendly;
    }
}
