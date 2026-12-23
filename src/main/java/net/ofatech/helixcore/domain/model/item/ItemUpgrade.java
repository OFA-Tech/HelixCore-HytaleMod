package net.ofatech.helixcore.domain.model.item;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * An item that can be made better: armour that is reinforced, a blade that is imbued. A player raises their
 * level with the item, one level at a time, for a price; each level adds to what the item gives them while they
 * hold it, wear it or keep it in an accessory slot.
 *
 * <p>The level is the player's with that kind of item, not the one item's: a second sword of the same kind is
 * as good in their hands, and one they give away starts at the level of whoever takes it.
 *
 * @param itemId the game's id of the item
 * @param levels the highest level, 1 or more
 * @param price an energy one level costs, such as a currency; level two costs twice that, and so on
 * @param items items one level costs, taken from the inventory; multiplied the same way
 * @param perLevel what each level gives: a trait bonus counts once for every level, anything else from the
 *     first level on
 */
public record ItemUpgrade(
        String itemId, int levels, Optional<Cost> price, List<ItemCost> items, List<Contribution> perLevel) {

    /**
     * What is saved about one player's upgrades.
     *
     * @param levels their level with each item, by item id
     */
    public record State(Map<String, Integer> levels) {

        public static final State EMPTY = new State(Map.of());

        public State {
            // Gson leaves a missing field null.
            levels = levels == null ? Map.of() : Map.copyOf(levels);
        }

        public State with(String itemId, int level) {
            Map<String, Integer> next = new HashMap<>(levels);
            next.put(itemId, level);
            return new State(next);
        }
    }

    public ItemUpgrade {
        Guard.notBlank(itemId, "itemId");
        Guard.notNull(price, "price");
        items = List.copyOf(items);
        perLevel = List.copyOf(perLevel);
        if (levels < 1) {
            throw new DomainException("The upgrade of " + itemId + " needs at least one level");
        }
    }

    /**
     * @param level the player's level with the item
     * @return what the item gives on top at that level
     */
    public List<Contribution> at(int level) {
        if (level <= 0) {
            return List.of();
        }
        return perLevel.stream()
                .map(give -> give instanceof Contribution.TraitBonus bonus
                        ? (Contribution) new Contribution.TraitBonus(bonus.traitId(), bonus.value() * level)
                        : give)
                .toList();
    }
}
