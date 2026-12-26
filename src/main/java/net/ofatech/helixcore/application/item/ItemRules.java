package net.ofatech.helixcore.application.item;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.need.Aging;

/** How items are counted, taken and aged, apart from the game's containers. */
public final class ItemRules {

    public interface Slots {
        int size();

        /** The item in a slot; empty for an empty slot. */
        Optional<ItemCost> at(int slot);

        /** Takes some of a slot's item; empty if it did not, else what puts it back and says whether it could. */
        Optional<BooleanSupplier> remove(int slot, int count);
    }

    /** What ageing does to an inventory. */
    public interface Ageing {
        int size();

        /** The item in a slot; empty for an empty slot. */
        Optional<ItemCost> at(int slot);

        /** The day the item in a slot was first carried; {@code null} before it has one. */
        Long since(int slot);

        void date(int slot, long day);

        void become(int slot, String itemId, int count);
    }

    private ItemRules() {}

    /**
     * Dates what is newly carried and turns what has been carried long enough, the whole stack at once.
     *
     * @param rules by item id in lower case
     * @return how many stacks turned
     */
    public static int age(Ageing items, Map<String, Aging.OfItem> rules, long today) {
        int turned = 0;
        for (int slot = 0; slot < items.size(); slot++) {
            Optional<ItemCost> stack = items.at(slot);
            Aging.OfItem rule = stack.map(one -> rules.get(one.itemId().toLowerCase(Locale.ROOT)))
                    .orElse(null);
            if (rule == null) {
                continue;
            }
            Long since = items.since(slot);
            if (since == null) {
                items.date(slot, today);
            } else if (turned(since, today, rule.days())) {
                items.become(slot, rule.becomes(), stack.get().count());
                turned++;
            }
        }
        return turned;
    }

    /** Puts a stack away and drops what {@code store} hands back as not fitting, so none of it is lost. */
    public static <S> void handOut(S stack, UnaryOperator<S> store, Predicate<S> empty, Consumer<S> drop) {
        S rest = store.apply(stack);
        if (!empty.test(rest)) {
            drop.accept(rest);
        }
    }

    public static int count(Slots slots, String itemId) {
        int found = 0;
        for (int slot = 0; slot < slots.size(); slot++) {
            found += slots.at(slot)
                    .filter(stack -> itemId.equalsIgnoreCase(stack.itemId()))
                    .map(ItemCost::count)
                    .orElse(0);
        }
        return found;
    }

    /**
     * All or nothing: what came out of a take that stopped half way goes back.
     *
     * @param lost told of what could not go back
     * @return whether everything was taken
     */
    public static boolean takeAll(Slots slots, List<ItemCost> items, Consumer<ItemCost> lost) {
        Map<String, Integer> wanted = new HashMap<>();
        items.forEach(item -> wanted.merge(item.itemId().toLowerCase(Locale.ROOT), item.count(), Integer::sum));
        if (wanted.entrySet().stream().anyMatch(item -> count(slots, item.getKey()) < item.getValue())) {
            return false;
        }
        List<Map.Entry<ItemCost, BooleanSupplier>> removed = new ArrayList<>();
        boolean done = false;
        try {
            for (int slot = 0; slot < slots.size(); slot++) {
                Optional<ItemCost> stack = slots.at(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                String id = stack.get().itemId().toLowerCase(Locale.ROOT);
                int here = Math.min(wanted.getOrDefault(id, 0), stack.get().count());
                if (here > 0) {
                    ItemCost taken = new ItemCost(stack.get().itemId(), here);
                    slots.remove(slot, here).ifPresent(back -> {
                        removed.add(Map.entry(taken, back));
                        wanted.merge(id, -taken.count(), Integer::sum);
                    });
                }
            }
            done = wanted.values().stream().allMatch(left -> left == 0);
        } finally {
            if (!done) {
                removed.forEach(one -> {
                    if (!one.getValue().getAsBoolean()) {
                        lost.accept(one.getKey());
                    }
                });
            }
        }
        return done;
    }

    public static boolean used(boolean unbreakable, double durability, double most) {
        return !unbreakable && durability < most;
    }

    /** Whether the stack in hand still holds what was looked at. {@code same} is asked only if there is enough. */
    public static boolean stillHeld(int inHand, int wanted, BooleanSupplier same) {
        return inHand >= wanted && same.getAsBoolean();
    }

    /** Whether an item first carried on one day has turned by another. */
    public static boolean turned(long since, long today, long days) {
        return today - since >= days;
    }
}
