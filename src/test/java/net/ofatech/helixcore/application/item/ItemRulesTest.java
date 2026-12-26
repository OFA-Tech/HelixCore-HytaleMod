package net.ofatech.helixcore.application.item;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import org.junit.jupiter.api.Test;

class ItemRulesTest {

    @org.junit.jupiter.api.Test
    void whatABagHasNoRoomForIsDroppedOnceAndOnlyThat() {
        for (int room : new int[] {0, 2, 5, 9}) {
            var held = new java.util.concurrent.atomic.AtomicInteger();
            var dropped = new java.util.ArrayList<Integer>();
            ItemRules.handOut(
                    5,
                    count -> {
                        held.addAndGet(Math.min(room, count));
                        return count - Math.min(room, count);
                    },
                    rest -> rest == 0,
                    dropped::add);
            org.assertj.core.api.Assertions.assertThat(held.get()).isEqualTo(Math.min(room, 5));
            org.assertj.core.api.Assertions.assertThat(dropped)
                    .isEqualTo(room < 5 ? java.util.List.of(5 - room) : java.util.List.of());
        }
    }

    private static class Bag implements ItemRules.Slots {
        final List<ItemCost> slots = new ArrayList<>(List.of(new ItemCost("Wood", 3), new ItemCost("Stone", 5)));
        int stuck = -1;
        boolean full;

        @Override
        public int size() {
            return slots.size();
        }

        @Override
        public Optional<ItemCost> at(int slot) {
            return Optional.ofNullable(slots.get(slot));
        }

        @Override
        public Optional<BooleanSupplier> remove(int slot, int count) {
            if (slot == stuck) {
                return Optional.empty();
            }
            ItemCost before = slots.get(slot);
            slots.set(slot, before.count() == count ? null : new ItemCost(before.itemId(), before.count() - count));
            return Optional.of(() -> {
                if (!full) {
                    slots.set(slot, before);
                }
                return !full;
            });
        }
    }

    private final List<ItemCost> lost = new ArrayList<>();

    @Test
    void everythingIsTakenOrNothing() {
        Bag bag = new Bag();
        assertThat(ItemRules.count(bag, "wood")).isEqualTo(3);
        // A short take moves nothing at all, so a bag that would refuse a put-back loses nothing.
        bag.full = true;
        assertThat(ItemRules.takeAll(bag, List.of(new ItemCost("wood", 2), new ItemCost("stone", 6)), lost::add))
                .isFalse();
        assertThat(lost).isEmpty();
        bag.full = false;
        assertThat(bag.slots).containsExactly(new ItemCost("Wood", 3), new ItemCost("Stone", 5));
        assertThat(ItemRules.takeAll(bag, List.of(new ItemCost("wood", 2), new ItemCost("WOOD", 1)), lost::add))
                .isTrue();
        assertThat(bag.slots).containsExactly(null, new ItemCost("Stone", 5));
    }

    @Test
    void whatCameOutOfAHalfTakeGoesBackAndWhatCannotIsReported() {
        Bag bag = new Bag();
        bag.stuck = 1;
        List<ItemCost> both = List.of(new ItemCost("wood", 2), new ItemCost("stone", 1));
        assertThat(ItemRules.takeAll(bag, both, lost::add)).isFalse();
        assertThat(bag.slots).containsExactly(new ItemCost("Wood", 3), new ItemCost("Stone", 5));
        assertThat(lost).isEmpty();

        bag.full = true;
        assertThat(ItemRules.takeAll(bag, both, lost::add)).isFalse();
        assertThat(lost).containsExactly(new ItemCost("Wood", 2));
    }

    @Test
    void onlyABreakableItemThatLostDurabilityIsUsed() {
        assertThat(ItemRules.used(false, 9, 10)).isTrue();
        assertThat(ItemRules.used(false, 10, 10)).isFalse();
        assertThat(ItemRules.used(true, 9, 10)).isFalse();
    }

    @Test
    void aStackIsStillHeldWhenThereIsEnoughOfTheSameOne() {
        assertThat(ItemRules.stillHeld(3, 3, () -> true)).isTrue();
        assertThat(ItemRules.stillHeld(4, 3, () -> true)).isTrue();
        assertThat(ItemRules.stillHeld(2, 3, () -> true)).isFalse();
        assertThat(ItemRules.stillHeld(3, 3, () -> false)).isFalse();
    }

    @Test
    void anItemTurnsOnItsLastDay() {
        assertThat(ItemRules.turned(10, 12, 3)).isFalse();
        assertThat(ItemRules.turned(10, 13, 3)).isTrue();
    }
}
