package net.ofatech.helixcore.domain.model.action;

import java.time.Duration;

/**
 * One thing an ability does, as data: what scripted abilities and data packs are made of. A list of actions runs
 * in order for the player who used the ability.
 */
public sealed interface Action {

    /** Who an action reaches. */
    enum Target {
        /** The player themselves. */
        SELF,
        /** The living thing the player looks at, within the action's range. */
        LOOKED_AT,
        /** Every living thing within the action's range of the player, the player excluded. */
        AROUND,
        /** The other members of the player's group within the action's range; never the player. */
        GROUP
    }

    /** Hurts the targets. */
    record Damage(Target target, double range, double amount) implements Action {}

    /** Gives health back to the targets. */
    record Heal(Target target, double range, double amount) implements Action {}

    /** Puts one of the game's entity effects on the targets for a while. */
    record Effect(Target target, double range, String effectId, Duration time) implements Action {}

    /**
     * Throws the player: a dash, a leap, a knock-back of themselves.
     *
     * @param forward speed along where they look, in blocks per second; negative goes backwards
     * @param up speed upwards, in blocks per second
     */
    record Launch(double forward, double up) implements Action {}

    /** Pushes the targets away from the player at a speed in blocks per second; negative pulls them in. */
    record Push(Target target, double range, double speed) implements Action {}

    /** Shoots one of the game's projectiles from the player along where they look. */
    record Projectile(String projectileId) implements Action {}

    /** Shows one of the game's particle effects at the player. */
    record Particles(String effectId) implements Action {}

    /** Plays one of the game's sounds at the player, for everyone nearby. */
    record Sound(String soundId) implements Action {}

    /** Plays one of the player model's animations. */
    record Animation(String animationId) implements Action {}

    /** Adds to one of the player's energies; negative takes away. */
    record AddEnergy(String resource, double amount) implements Action {}

    /** Gives the player a trait bonus for a while. */
    record Bonus(String traitId, double value, Duration time) implements Action {}

    /** Puts the player in a form. */
    record EnterForm(String formId) implements Action {}

    /** Ends the player's form. */
    record LeaveForm() implements Action {}

    /** Gives the player an item of the game; what does not fit their inventory is not given. */
    record GiveItem(String itemId, int quantity) implements Action {}

    /** Gives the player experience. */
    record Xp(long amount) implements Action {}

    /** Gives the player an affliction, such as a venom, from its beginning. */
    record Afflict(String afflictionId) implements Action {}

    /** Ends an affliction of the player. */
    record Cure(String afflictionId) implements Action {}

    /** Shows the player a hidden node of a skill tree. */
    record Reveal(String treeId, String nodeId) implements Action {}

    /** Moves one of the player's standings, such as karma; negative takes away. */
    record Standing(String standingId, double amount) implements Action {}

    /** Unlocks an option of a group, such as a class or a title, for the player. */
    record Unlock(String choiceId) implements Action {}

    /** Calls one of the player's summons to their side. */
    record Summon(String summonId) implements Action {}

    /** Sends the player's summons away. */
    record Dismiss() implements Action {}

    /** Captures a summon from what the player killed last, as a shadow is raised from the fallen. */
    record Capture() implements Action {}

    /** Sends the player into a new copy of one of the game's instance worlds, such as a dungeon. */
    record EnterInstance(String instanceId) implements Action {}

    /** Brings the player back from the instance world they are in. */
    record LeaveInstance() implements Action {}

    /** Fires a signal for quests. */
    record Signal(String name, int amount) implements Action {}
}
