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

    /** The shapes a construct can take. */
    enum Shape {
        /** A wall two blocks ahead, as wide and as high as the size. */
        WALL,
        /** A square floor under the player's feet. */
        PLATFORM,
        /** A walkway two blocks wide ahead of the player, three times the size long, at foot level. */
        BRIDGE,
        /** A column two blocks ahead, as high as the size. */
        PILLAR,
        /** A hollow half sphere around the player, the size its radius. */
        DOME
    }

    /**
     * Conjures blocks in a shape in front of the player, which vanish again: a wall, a bridge, a dome. Only
     * empty space is filled, and only the blocks that are still the construct's are taken away.
     *
     * @param shape the shape
     * @param blockId the id of the kind of block, as the game names it
     * @param size how large it is, from 1 to {@link #LARGEST}; anything else is brought into that range
     * @param lasts how long it stays, up to {@link #LONGEST}
     */
    record Construct(Shape shape, String blockId, int size, Duration lasts) implements Action {

        /** The largest size a construct can have. */
        public static final int LARGEST = 6;

        /** The longest a construct can stay. */
        public static final Duration LONGEST = Duration.ofMinutes(2);

        public Construct {
            size = Math.max(1, Math.min(LARGEST, size));
            lasts = lasts.compareTo(LONGEST) > 0 ? LONGEST : lasts.isNegative() ? Duration.ZERO : lasts;
        }

        /**
         * Where the construct's blocks go. Pure: it knows nothing of the world.
         *
         * @param forwardX the way the player faces along x: -1, 0 or 1
         * @param forwardZ the way the player faces along z: -1, 0 or 1; one of the two is zero
         * @return each block as x, y and z counted from the block the player's feet are in
         */
        public java.util.List<int[]> cells(int forwardX, int forwardZ) {
            // To the player's right, a quarter turn from forward.
            int rightX = -forwardZ;
            int rightZ = forwardX;
            int half = size / 2;
            java.util.List<int[]> cells = new java.util.ArrayList<>();
            switch (shape) {
                case WALL -> {
                    for (int side = -half; side <= half; side++) {
                        for (int up = 0; up < size; up++) {
                            cells.add(new int[] {2 * forwardX + side * rightX, up, 2 * forwardZ + side * rightZ});
                        }
                    }
                }
                case PLATFORM -> {
                    for (int x = -half; x <= half; x++) {
                        for (int z = -half; z <= half; z++) {
                            cells.add(new int[] {x, -1, z});
                        }
                    }
                }
                case BRIDGE -> {
                    for (int ahead = 1; ahead <= size * 3; ahead++) {
                        for (int side = 0; side <= 1; side++) {
                            cells.add(
                                    new int[] {ahead * forwardX + side * rightX, -1, ahead * forwardZ + side * rightZ});
                        }
                    }
                }
                case PILLAR -> {
                    for (int up = 0; up < size; up++) {
                        cells.add(new int[] {2 * forwardX, up, 2 * forwardZ});
                    }
                }
                case DOME -> {
                    for (int x = -size; x <= size; x++) {
                        for (int y = 0; y <= size; y++) {
                            for (int z = -size; z <= size; z++) {
                                if (Math.round(Math.sqrt(x * x + y * y + z * z)) == size) {
                                    cells.add(new int[] {x, y, z});
                                }
                            }
                        }
                    }
                }
            }
            return cells;
        }
    }

    /**
     * Conjures the construct the player designed and chose (see {@link Blueprint}), out of this block.
     *
     * @param blockId the id of the kind of block, as the game names it
     * @param lasts how long it stays, up to {@link Construct#LONGEST}
     */
    record Design(String blockId, Duration lasts) implements Action {}

    /**
     * Lifts the creature or player the player looks at and holds it in front of them wherever they look, until
     * a {@link Hurl}.
     *
     * @param range how far away it can be grabbed, in blocks
     * @param distance how far in front of the player it is held, in blocks
     */
    record Grab(double range, double distance) implements Action {}

    /** Throws what the player holds with a {@link Grab} the way they look; a speed of zero just lets go. */
    record Hurl(double speed) implements Action {}

    /** Unlocks the next stage of one of the player's evolving weapons, if it is ready. */
    record Evolve(String weaponId) implements Action {}

    /** Releases one of the player's evolving weapons one stage further. */
    record Release(String weaponId) implements Action {}

    /** Puts one of the player's evolving weapons back into its first stage. */
    record Seal(String weaponId) implements Action {}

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
