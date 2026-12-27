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
        /** Every living creature within the action's range of the player; never a player. */
        CREATURES_AROUND,
        /** The other members of the player's group within the action's range; never the player. */
        GROUP,
        /**
         * Whoever the player is linked to by a {@link Link}, wherever they stand in the same world; the range
         * is not looked at. Nobody, if the player has no link or it has run out.
         */
        LINKED
    }

    /** Hurts the targets. */
    record Damage(Target target, double range, double amount) implements Action {}

    /** Changes how well the creatures among the targets know the player, and what they think of them. */
    record Regard(Target target, double range, double familiarity, double regard) implements Action {}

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

    /**
     * Gives the targets a trait bonus for a while: the way a move silences, roots, slows, weakens or guards.
     * Only players and the creatures that hold powers can carry one. The newest of the same trait replaces the
     * older, and its time is counted in whole seconds.
     *
     * @param target who it reaches
     * @param range how far, in blocks
     * @param traitId the trait, such as {@code helixcore:silenced}
     * @param value the bonus
     * @param time how long it lasts
     */
    record Status(Target target, double range, String traitId, double value, Duration time) implements Action {}

    /**
     * Puts stacks of a mark on the targets. A mark belongs to the one who placed it and fades after a time;
     * a {@link Burst} spends it.
     *
     * @param target who it reaches
     * @param range how far, in blocks
     * @param markId the kind of mark, such as {@code mymod:thunder}
     * @param stacks how many to add
     * @param max the most one target can carry
     * @param lasts how long the mark stays after the last stack was added
     */
    record Mark(Target target, double range, String markId, int stacks, int max, Duration lasts) implements Action {}

    /**
     * Hurts the targets and spends the player's marks on them: each takes the base damage plus the damage for
     * every stack it carried, and loses the stacks.
     *
     * @param target who it reaches
     * @param range how far, in blocks
     * @param markId the kind of mark to spend
     * @param amount the damage with no stacks
     * @param perStack the damage added for each stack
     */
    record Burst(Target target, double range, String markId, double amount, double perStack) implements Action {}

    /**
     * Takes back the nodes of a skill tree the player bought and returns their skill points: a respec, to sell
     * in a shop or give from a quest.
     *
     * @param treeId the tree
     */
    record Respec(String treeId) implements Action {}

    /**
     * Does one list of actions or another, by something that is true of the player right now: a move that is a
     * dive in the air and a sweep on the ground, a finisher only below half health.
     *
     * @param when what to ask
     * @param then what to do while it holds
     * @param otherwise what to do while it does not
     */
    record If(
            net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition when,
            java.util.List<Action> then,
            java.util.List<Action> otherwise)
            implements Action {

        public If {
            then = java.util.List.copyOf(then);
            otherwise = java.util.List.copyOf(otherwise);
        }
    }

    /**
     * Makes the player the holder of a one-holder power, if nobody holds it.
     *
     * @param uniqueId the power
     */
    record Claim(String uniqueId) implements Action {}

    /**
     * Lets go of a one-holder power the player holds.
     *
     * @param uniqueId the power
     */
    record Renounce(String uniqueId) implements Action {}

    /**
     * Tells every partner the player has out what to do: assist, be passive, or come back.
     *
     * @param order the order
     */
    record OrderPartners(net.ofatech.helixcore.domain.model.summon.Summon.Order order) implements Action {}

    /**
     * Does a list of actions several times, a beat apart: a barrage of punches, a volley, a pulse. The first
     * time is at once.
     *
     * @param times how many times, from 1 to 40
     * @param every the time between two of them, at least 50 milliseconds
     * @param actions what to do each time
     */
    record Repeat(int times, Duration every, java.util.List<Action> actions) implements Action {

        public Repeat {
            actions = java.util.List.copyOf(actions);
            if (times < 1 || times > 40 || every.toMillis() < 50) {
                throw new net.ofatech.controlcore.domain.guard.DomainException(
                        "A repeat runs 1 to 40 times, at least 50 milliseconds apart");
            }
        }
    }

    /**
     * Does a list of actions after a wait: the blast that follows the wind-up, the second stage of a move.
     *
     * @param delay how long to wait, up to a minute
     * @param actions what to do then
     */
    record After(Duration delay, java.util.List<Action> actions) implements Action {

        public After {
            actions = java.util.List.copyOf(actions);
            if (delay.isNegative() || delay.toSeconds() > 60) {
                throw new net.ofatech.controlcore.domain.guard.DomainException("A wait is from nothing to a minute");
            }
        }
    }

    /**
     * Sets or clears a flag of the whole server: a floor cleared, a seal broken, an age begun. Everyone's
     * requirements and conditions can ask for it.
     *
     * @param name the flag
     * @param on whether it is set
     */
    record Flag(String name, boolean on) implements Action {}

    /**
     * Marks a place as found by the player, so they can travel to it.
     *
     * @param waypointId the place
     */
    record Discover(String waypointId) implements Action {}

    /**
     * Sends the player to a place they have found, for its fee: a teleport crystal, a gate.
     *
     * @param waypointId the place
     */
    record Travel(String waypointId) implements Action {}

    /**
     * Takes items from what the player carries, all or none. Nothing else is stopped if they are missing: put
     * it inside an {@link If} with {@code hasItem} when the rest depends on it.
     *
     * @param itemId the game's id of the item
     * @param quantity how many
     */
    record TakeItem(String itemId, int quantity) implements Action {}

    /**
     * Makes one of the player's ages older or younger: an elder's blood, a draught of youth.
     *
     * @param agingId the age
     * @param days how many days to add; negative to take them away
     */
    record Age(String agingId, long days) implements Action {}

    /**
     * Works the rite whose centre the player looks at, as using that block would: the clap that sets off a
     * circle from a few steps away. Nothing happens if they look at no block that is a rite's centre.
     *
     * @param range how far the centre can be, in blocks
     */
    record WorkRite(double range) implements Action {}

    /**
     * Raises the player's level with the item in their hand by one, for the price its upgrade names: what an
     * anvil, a forge master or an enchanting table does.
     */
    record Upgrade() implements Action {}

    /**
     * Ties the player to the one they look at for a while, so that actions with the target {@link Target#LINKED}
     * reach them from anywhere in the same world: a curse, a voodoo doll, a tracking seal. A new link replaces
     * the old. A holder with the trait {@code helixcore:warded} above zero cannot be linked.
     *
     * @param range how far the one linked can be when the link is made, in blocks
     * @param time how long the link holds
     */
    record Link(double range, Duration time) implements Action {}

    /**
     * Gives the targets an affliction from its beginning: a curse is an affliction someone else gave you, with
     * its stages and its cure. Only players can carry one. A holder with {@code helixcore:warded} above zero
     * is passed over.
     *
     * @param target who it reaches
     * @param range how far, in blocks
     * @param afflictionId the affliction
     */
    record Curse(Target target, double range, String afflictionId) implements Action {}

    /**
     * Rolls one of the player's genes again, as their race rolls it for a new character: a new grimoire, a new
     * magic. Nothing happens for a gene their race fixes or lets them choose.
     *
     * @param geneId the gene
     */
    record Reroll(String geneId) implements Action {}

    /**
     * Ends what moves have put on the targets: the statuses others gave them, every mark they carry and the
     * game's effects on them. On enemies it strips their guards; with {@code SELF} it cleanses the player.
     *
     * @param target who it reaches
     * @param range how far, in blocks
     */
    record Dispel(Target target, double range) implements Action {}

    /**
     * Gives the player, for a while, the ability the one they look at used last: copy magic. Nothing happens
     * if they look at nobody who has used an ability.
     *
     * @param range how far the one copied can be, in blocks
     * @param time how long the copy is kept
     */
    record Copy(double range, Duration time) implements Action {}

    /**
     * Takes the player's camera on a short shot around them and gives it back: the cut an ultimate or a
     * transformation gets. Only the player's own camera moves.
     *
     * @param shot {@code orbit} circles them once, {@code front} pulls in on their face, {@code above} rises
     *     over them
     * @param distance how far the camera stays from them, in blocks
     * @param time how long the shot lasts
     */
    record Cinematic(String shot, double distance, Duration time) implements Action {

        public Cinematic {
            if (!java.util.Set.of("orbit", "front", "above").contains(shot)) {
                throw new net.ofatech.controlcore.domain.guard.DomainException(
                        "A cinematic shot is orbit, front or above, not " + shot);
            }
        }
    }

    /**
     * Shakes the camera of the players it reaches: the weight of a blow, the rumble of a cast. Creatures have
     * no camera and are passed over.
     *
     * @param target who it reaches; {@code SELF} for the player's own camera
     * @param range how far, in blocks
     * @param effectId the id of one of the game's camera effects, such as {@code Battleaxe_Bash}
     * @param intensity how strong, 1 being the effect as the game made it
     */
    record Shake(Target target, double range, String effectId, double intensity) implements Action {}

    /**
     * Opens a training drill for the player.
     *
     * @param drillId the drill
     */
    record Train(String drillId) implements Action {}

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

    /** Hands the player a "choose one" offer. */
    record Offer(String offerId) implements Action {}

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

    /**
     * An action of an addon, registered with {@code api.kinds()}.
     *
     * @param kind its id, such as {@code mymod:shockwave}
     * @param values what the pack or the code wrote for it
     */
    record Custom(String kind, net.ofatech.helixcore.domain.model.kind.Values values) implements Action {

        public Custom {
            net.ofatech.helixcore.domain.model.kind.Values.kindId(kind);
        }
    }
}
