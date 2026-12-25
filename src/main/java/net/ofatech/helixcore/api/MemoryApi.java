package net.ofatech.helixcore.api;

import java.util.Map;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;

/**
 * What creatures remember about players. Get it with {@link HelixCoreApi#memory()}.
 *
 * <p>Only creatures registered with {@link CreatureMemory.Rules} remember, and only those in the world can be asked:
 * for any other, there is nothing to read and a change does nothing. A creature is named by
 * {@code PlayerId.of(itsEntityId)}.
 */
public interface MemoryApi {

    /**
     * @return how well the creature knows the player and what it thinks of them, already faded; zeros if it does not
     *     remember them
     */
    CreatureMemory.Row of(PlayerId creature, PlayerId player);

    /**
     * @return what the creature makes of the player now
     */
    CreatureMemory.View view(PlayerId creature, PlayerId player);

    /**
     * @param familiarity added to how well it knows the player, which stays from 0 to 1
     * @param regard added to what it thinks of them, which stays from -1 to 1
     */
    void change(PlayerId creature, PlayerId player, double familiarity, double regard);

    /**
     * @return every player the creature remembers, already faded
     */
    Map<PlayerId, CreatureMemory.Row> remembered(PlayerId creature);

    /**
     * Makes every creature forget a player, also those that are not loaded now.
     *
     * @return false when a part of it failed; the rest is done and the server log says what failed
     */
    boolean forget(PlayerId player);

    /**
     * @param listener told of each change after it happened, in order, on a thread that is not a world's
     */
    void onChange(Consumer<CreatureMemory.Change> listener);
}
