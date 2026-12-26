package net.ofatech.helixcore.domain.model.genetics;

/**
 * Where one player stands with radiation changing their genes.
 *
 * @param warned told that their genes may change, and not yet decided
 * @param waited seconds since the warning, counting only while online and the sickness not waiting
 * @param ill the illness has started
 * @param over this sickness is decided, by the roll or by medicine
 * @param changedAt when their genes last changed, in milliseconds since 1970; 0 for never
 */
public record GeneExposure(boolean warned, int waited, boolean ill, boolean over, long changedAt) {

    public static final GeneExposure NONE = new GeneExposure(false, 0, false, false, 0);

    /** A new start that remembers only the last change. */
    public GeneExposure cleared() {
        return new GeneExposure(false, 0, false, false, changedAt);
    }
}
