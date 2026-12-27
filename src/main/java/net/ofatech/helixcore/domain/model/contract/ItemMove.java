package net.ofatech.helixcore.domain.model.contract;

import java.util.UUID;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;

/**
 * One stack on its way between a player's bag and a contract or creature record. It is saved before anything moves and dropped once both
 * sides are on disk, so whatever a crash interrupts is still here afterwards.
 *
 * @param number higher than that of every earlier move; the same number is saved with the player's bag
 * @param contractId the contract it is handed in for; blank when it is collected
 * @param side the side that handed it in
 * @param owner the collection list it comes from, or goes to when the contract is over
 * @param at when it began, as a second since 1970
 */
public record ItemMove(
        long number,
        Way way,
        UUID player,
        String contractId,
        Contract.Side side,
        Contract.Part part,
        String owner,
        Stored item,
        int count,
        long at,
        UUID creature) {

    public ItemMove(
            long number,
            Way way,
            UUID player,
            String contractId,
            Contract.Side side,
            Contract.Part part,
            String owner,
            Stored item,
            int count,
            long at) {
        this(number, way, player, contractId, side, part, owner, item, count, at, null);
    }

    public static ItemMove gear(long number, Way way, UUID player, UUID creature, Stored item, long at) {
        Guard.notNull(creature, "creature");
        return new ItemMove(
                number,
                way,
                player,
                "",
                Contract.Side.PAYER,
                Contract.Part.PAYMENT,
                ownerOf(creature),
                item,
                1,
                at,
                creature);
    }

    public enum Way {
        /** Out of the bag, into a contract. */
        IN,
        /** Out of a collection list, into the bag. */
        OUT
    }

    /** What the player's file is known to say about a move. It is never saved: a restart makes it unknown. */
    public enum Seen {
        /** Still going on. */
        RUNNING,
        /** The bag changed, but the player could not be saved yet. */
        UNSAVED,
        MOVED,
        NOT_MOVED,
        UNKNOWN
    }

    public ItemMove {
        Guard.notNull(way, "way");
        Guard.notNull(player, "player");
        Guard.notNull(contractId, "contractId");
        Guard.notNull(side, "side");
        Guard.notNull(part, "part");
        Guard.notBlank(owner, "owner");
        Guard.notNull(item, "item");
        if (creature != null && (!contractId.isEmpty() || !owner.equals(ownerOf(creature)) || count != 1)) {
            throw new IllegalArgumentException("Invalid creature gear move");
        }
    }

    private static String ownerOf(UUID creature) {
        return "creature" + ":" + creature;
    }

    Contract.Held stack() {
        return new Contract.Held(number, side, part, item, count);
    }
}
