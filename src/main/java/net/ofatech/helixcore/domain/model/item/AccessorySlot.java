package net.ofatech.helixcore.domain.model.item;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * A kind of extra equipment slot every player has, next to the game's armour: rings, a necklace, a belt.
 *
 * @param id unique id, for example {@code ring}
 * @param name the name players see
 * @param count how many slots of this kind a player has
 */
public record AccessorySlot(String id, String name, int count) {

    /**
     * An item kept in an accessory slot.
     *
     * @param itemId the game's id of the item
     * @param data the whole item as the game wrote it, so it comes back exactly as it went in
     */
    public record Stored(String itemId, String data) {

        public Stored {
            Guard.notBlank(itemId, "itemId");
            Guard.notNull(data, "data");
        }
    }

    /**
     * A player's accessories.
     *
     * @param items the item in each filled slot, by {@link #key}
     * @param waiting items that could not be handed back, until there is room
     */
    public record State(Map<String, Stored> items, List<Stored> waiting) {

        public static final State EMPTY = new State(Map.of());

        public State {
            // Gson leaves a missing field null.
            items = items == null ? Map.of() : Map.copyOf(items);
            waiting = waiting == null ? List.of() : List.copyOf(waiting);
        }

        public State(Map<String, Stored> items) {
            this(items, List.of());
        }
    }

    public AccessorySlot {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        if (count < 1 || id.contains("#")) {
            throw new DomainException("Accessory slot " + id + " needs a count of at least one and no # in its id");
        }
    }

    /**
     * @param index which slot of this kind, from 0
     * @return the name one slot is kept under, for example {@code ring#1}
     */
    public String key(int index) {
        return id + "#" + index;
    }

    /**
     * Puts an item in one slot of this kind.
     *
     * @param index which slot, from 0
     * @param item the item
     * @param fits the ids of the items that fit this kind of slot
     * @param state the player's accessories
     * @return the new accessories, or {@code Accessory.NoSuchSlot}, {@code Accessory.DoesNotFit} or
     *     {@code Accessory.SlotTaken}
     */
    public Result<State> put(int index, Stored item, Set<String> fits, State state) {
        if (index < 0 || index >= count) {
            return Result.failure(Error.validation(
                    "Accessory.NoSuchSlot",
                    Text.key("helixcore.refusal.accessory_no_such_slot_other", "There is no {name} slot there.")
                            .with("name", name)));
        }
        if (!fits.contains(item.itemId())) {
            return Result.failure(Error.validation(
                    "Accessory.DoesNotFit",
                    Text.key(
                                    "helixcore.refusal.accessory_does_not_fit_other",
                                    "That item does not go in a {name} slot.")
                            .with("name", name)));
        }
        if (state.items().containsKey(key(index))) {
            return Result.failure(Error.conflict(
                    "Accessory.SlotTaken",
                    Text.key("helixcore.refusal.accessory_slot_taken", "That {name} slot is taken.")
                            .with("name", name)));
        }
        Map<String, Stored> next = new HashMap<>(state.items());
        next.put(key(index), item);
        return Result.success(new State(next, state.waiting()));
    }

    /**
     * @param index which slot, from 0
     * @param state the player's accessories
     * @return the accessories without the item in that slot
     */
    public State without(int index, State state) {
        Map<String, Stored> next = new HashMap<>(state.items());
        next.remove(key(index));
        return new State(next, state.waiting());
    }
}
