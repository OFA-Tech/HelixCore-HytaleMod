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

    /**
     * @param bonds the leash and shared damage of each kind of summon
     * @return whether anybody's summons need looking at
     */
    public static boolean watches(java.util.Collection<double[]> bonds) {
        return bonds.stream().anyMatch(bond -> bond[0] > 0);
    }

    /**
     * Brings to their owner those in the owner's world that {@link #brings} says.
     *
     * @param here whether a summon is in the owner's world
     */
    public static <S> void bring(
            Iterable<S> summons,
            java.util.function.Predicate<S> here,
            java.util.function.ToDoubleFunction<S> distance,
            java.util.function.ToDoubleFunction<S> leash,
            boolean recall,
            java.util.function.Consumer<S> bring) {
        for (S summon : summons) {
            if (here.test(summon) && brings(distance.applyAsDouble(summon), recall, leash.applyAsDouble(summon))) {
                bring.accept(summon);
            }
        }
    }

    /** Whether a hit on a summon is split with its owner. */
    public static boolean shares(double shared, boolean cancelled, float amount) {
        return shared > 0 && Strikes.counts(cancelled, amount);
    }
}
