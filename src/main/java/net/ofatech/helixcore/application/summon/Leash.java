package net.ofatech.helixcore.application.summon;

/** What a summon's bond to its owner does, apart from the game. */
public final class Leash {

    private Leash() {}

    /** The part of a hit that a sharing summon passes to its owner. */
    public static float passed(float amount, double shared) {
        return (float) (amount * shared);
    }

    /**
     * Whether a summon this far from its owner is brought to them.
     *
     * @param recall the owner calls all of them, whatever their leash
     * @param leash how far this kind may go; 0 for no limit
     */
    public static boolean brings(double distance, boolean recall, double leash) {
        return recall ? distance > 0 : leash > 0 && distance > leash;
    }
}
