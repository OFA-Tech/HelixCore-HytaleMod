package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.individual.Individual;

/** The game's side of adopted creatures. None of it may be called with a lock held: it waits for world threads. */
public interface WildCreatures {

    /**
     * @param record what our mark on the body names; null when it has none
     * @param barren whether it was revived once, so it leaves no loot, also after being released
     */
    record Wild(UUID body, String role, String world, Individual.Lived lived, UUID record, boolean barren) {

        public Wild(UUID body, String role, String world, Individual.Lived lived) {
            this(body, role, world, lived, null, false);
        }

        public Wild marked(UUID mark) {
            return new Wild(body, role, world, lived, mark, barren);
        }
    }

    /** The creature with this entity id, or why it cannot be adopted: gone, dead, a player, a summon. */
    Result<Wild> look(UUID body);

    /** The creature the player is looking at. */
    Optional<UUID> lookedAt(PlayerId player);

    /** The creatures around the player, nearest first. */
    List<UUID> near(PlayerId player, double range);

    /** As {@link #near}; empty when the player's world did not answer. */
    default Optional<List<UUID>> around(PlayerId player, double range) {
        return Optional.of(near(player, range));
    }

    /** Marks the body as the record's, and takes off it what the record now holds. */
    void claim(UUID body, UUID record);

    /** Whether this body is loaded in a world now; false for null. */
    boolean loaded(UUID body);

    /**
     * Makes a body beside the owner.
     *
     * @return the world it appeared in; empty when it did not
     */
    Optional<String> spawn(PlayerId owner, UUID body, UUID record, String role, String name, BooleanSupplier wanted);

    /**
     * Makes a camp member's body, marked as the camp's before it can be saved with its chunk.
     *
     * @return whether it is in the world
     */
    boolean stand(UUID body, UUID record, String role, BlockSpot at);

    /** The loaded creatures of this role near the spot; empty off that world's thread. */
    default List<UUID> wanderers(BlockSpot centre, String role, int radius) {
        return List.of();
    }

    /** Marks a wild body as a camp member's and cuts it loose from what would despawn it. */
    default void enlist(UUID body, UUID record) {
        claim(body, record);
    }

    /** Makes a loaded body return here when it strays. */
    void home(UUID body, BlockSpot at);

    /** Has a loaded body go after the target, if the target is in its world. */
    void aim(UUID body, UUID target);

    default void calm(UUID body, UUID target) {}

    /** Shows a new name over the body, if it is loaded. */
    void rename(UUID body, String name);

    /** Takes a loaded body out of the world: not a death, no drops. */
    void remove(UUID body);

    /** Puts level and memory back on a loaded body and takes our mark off. */
    void release(UUID body, Individual.Lived lived);
}
