package net.ofatech.helixcore.domain.model.hud;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;

/**
 * What one ability slot shows on the HUD.
 *
 * @param slot the slot number, from 1
 * @param key the keys that use the slot, as text
 * @param name the ability's name; empty for an empty slot
 * @param state what the slot can do right now
 * @param secondsLeft whole seconds of cooldown left, rounded up; zero unless cooling down
 * @param mastery the player's mastery of the ability, rounded down
 * @param icon the ability's picture as {@code Ability.icon()} gives it; empty if it has none
 */
public record SlotView(int slot, String key, String name, State state, long secondsLeft, int mastery, String icon) {

    /** A slot whose ability has no picture. */
    public SlotView(int slot, String key, String name, State state, long secondsLeft, int mastery) {
        this(slot, key, name, state, secondsLeft, mastery, "");
    }

    /** What a slot can do right now. */
    public enum State {
        EMPTY,
        READY,
        /** A toggle that is on. */
        ON,
        COOLDOWN,
        /** A charged ability that is gathering; {@code secondsLeft} is how long it has been charging. */
        CHARGING,
        /** Something other than its cooldown or cost stops the ability for now, such as a daily limit. */
        LOCKED,
        /** The slot holds an ability no mod registers any more. */
        MISSING
    }

    /**
     * Builds every slot of a player. Pure: it reads no clock or store.
     *
     * @param abilities the player's abilities
     * @param find looks a registered ability up by id
     * @param keys the key text of a slot number
     * @param now the moment to show
     * @param slots how many slots there are
     * @return one view per slot, in order
     */
    public static List<SlotView> all(
            PlayerAbilities abilities,
            Function<String, Optional<Ability>> find,
            IntFunction<String> keys,
            Instant now,
            int slots) {
        return all(abilities, find, keys, now, slots, ability -> false);
    }

    /**
     * Builds every slot of a player, knowing which abilities are locked for now.
     *
     * @param locked whether something other than its cooldown or cost stops an ability
     * @see #all(PlayerAbilities, Function, IntFunction, Instant, int)
     */
    public static List<SlotView> all(
            PlayerAbilities abilities,
            Function<String, Optional<Ability>> find,
            IntFunction<String> keys,
            Instant now,
            int slots,
            Predicate<Ability> locked) {
        return all(abilities, find, keys, now, slots, locked, ability -> -1);
    }

    /**
     * Builds every slot of a player, knowing which abilities are locked and which are charging.
     *
     * @param locked whether something other than its cooldown or cost stops an ability
     * @param charging how many whole seconds an ability has been charging; negative if it is not
     * @see #all(PlayerAbilities, Function, IntFunction, Instant, int)
     */
    public static List<SlotView> all(
            PlayerAbilities abilities,
            Function<String, Optional<Ability>> find,
            IntFunction<String> keys,
            Instant now,
            int slots,
            Predicate<Ability> locked,
            ToLongFunction<Ability> charging,
            Function<Ability, String> name) {
        List<SlotView> views = new ArrayList<>();
        for (int slot = 1; slot <= slots; slot++) {
            String id = abilities.slots().get(slot);
            String key = keys.apply(slot);
            if (id == null) {
                views.add(new SlotView(slot, key, "", State.EMPTY, 0, 0));
                continue;
            }
            Optional<Ability> ability = find.apply(id);
            if (ability.isEmpty()) {
                views.add(new SlotView(slot, key, id, State.MISSING, 0, 0));
                continue;
            }
            AbilityInstance instance = abilities.instance(id);
            int mastery = (int) instance.mastery();
            String slotName = name.apply(ability.get());
            String icon = ability.get().icon();
            long gathering = charging.applyAsLong(ability.get());
            if (gathering >= 0) {
                views.add(new SlotView(slot, key, slotName, State.CHARGING, gathering, mastery, icon));
            } else if (instance.toggled()) {
                views.add(new SlotView(slot, key, slotName, State.ON, 0, mastery, icon));
            } else if (now.isBefore(instance.cooldownUntil())) {
                long millis = Duration.between(now, instance.cooldownUntil()).toMillis();
                views.add(new SlotView(slot, key, slotName, State.COOLDOWN, (millis + 999) / 1000, mastery, icon));
            } else if (locked.test(ability.get())) {
                views.add(new SlotView(slot, key, slotName, State.LOCKED, 0, mastery, icon));
            } else {
                views.add(new SlotView(slot, key, slotName, State.READY, 0, mastery, icon));
            }
        }
        return List.copyOf(views);
    }

    /** Builds every slot of a player, showing each ability's name as registered. */
    public static List<SlotView> all(
            PlayerAbilities abilities,
            Function<String, Optional<Ability>> find,
            IntFunction<String> keys,
            Instant now,
            int slots,
            Predicate<Ability> locked,
            ToLongFunction<Ability> charging) {
        return all(abilities, find, keys, now, slots, locked, charging, Ability::displayName);
    }
}
