package net.ofatech.helixcore.domain.model.rival;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ClaimInfo;

/** The choices about a rival's body that need none of the game's own calls. */
public final class RivalBody {

    private static final double NEAREST = 24;
    private static final double FARTHEST = 40;
    private static final int TRIES = 16;

    private RivalBody() {}

    /**
     * Tries places around the player until one takes the rival.
     *
     * @param random from 0 to below 1
     * @param stands whether the rival could be put at this x and z
     */
    public static boolean appear(double x, double z, DoubleSupplier random, BiPredicate<Double, Double> stands) {
        for (int i = 0; i < TRIES; i++) {
            double angle = random.getAsDouble() * 2 * Math.PI;
            double away = NEAREST + random.getAsDouble() * (FARTHEST - NEAREST);
            if (stands.test(x + Math.cos(angle) * away, z + Math.sin(angle) * away)) {
                return true;
            }
        }
        return false;
    }

    /** The game rounds a blow just before it takes it from the health. */
    public static boolean deadly(float health, float least, float damage) {
        return health - Math.round(damage) <= least;
    }

    /**
     * @param worn the attachment in each slot now; null for none
     * @param model the attachments the model has, by slot
     * @return what is worn with the scars' attachments swapped in; what the model does not have is left out
     */
    public static Map<String, String> shown(
            Map<String, String> worn, Map<String, ? extends Map<String, ?>> model, Map<String, String> look) {
        Map<String, String> shown = worn == null ? new HashMap<>() : new HashMap<>(worn);
        look.forEach((slot, attachment) -> {
            var set = model.get(slot);
            if (set != null && set.containsKey(attachment)) {
                shown.put(slot, attachment);
            }
        });
        return shown;
    }

    /** Whether a creature was made for someone rather than found: it then never becomes a rival. */
    public static boolean spawnedFor(boolean campMember, boolean lineage, boolean rival) {
        return campMember || lineage || rival;
    }

    /**
     * @param has whether the creature's role has a state of this name
     * @return the state in which it goes to the one it was given as its target; empty if it has none
     */
    public static Optional<String> chase(Predicate<String> has) {
        return Stream.of("Combat", "Alerted").filter(has).findFirst();
    }

    /**
     * Whether no rival may arrive at or attack a player on this land: a claim of the server, such as a protected
     * spawn, or of somebody else.
     *
     * @param unknown nobody can say which land is claimed
     */
    public static boolean sheltered(boolean unknown, Optional<ClaimInfo> claim, PlayerId player) {
        return unknown || claim.isPresent() && !claim.get().owner().equals(Optional.of(player));
    }

    /** A rival comes only for a living player outside an instance. */
    public static boolean reachable(boolean dead, boolean instance) {
        return !dead && !instance;
    }
}
