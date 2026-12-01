package net.ofatech.helixcore.domain.model.ability;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Everything saved about one player's abilities.
 *
 * @param granted ids of the abilities the player may use
 * @param instances the player's state per ability id; abilities never used are absent
 * @param slots the ability id in each slot number; empty slots are absent
 */
public record PlayerAbilities(
        Set<String> granted,
        Map<String, AbilityInstance> instances,
        Map<Integer, String> slots,
        Map<String, Map<Integer, String>> loadouts) {

    /** A player with no slots kept for a form. */
    public PlayerAbilities(Set<String> granted, Map<String, AbilityInstance> instances, Map<Integer, String> slots) {
        this(granted, instances, slots, Map.of());
    }

    public static final PlayerAbilities EMPTY = new PlayerAbilities(Set.of(), Map.of(), Map.of());

    public PlayerAbilities {
        granted = Set.copyOf(granted);
        instances = Map.copyOf(instances);
        slots = Map.copyOf(slots);
        // Absent in what was saved before forms kept their own slots.
        loadouts = loadouts == null ? Map.of() : Map.copyOf(loadouts);
    }

    public AbilityInstance instance(String abilityId) {
        return instances.getOrDefault(abilityId, AbilityInstance.FRESH);
    }

    public PlayerAbilities withGranted(String abilityId) {
        return withGrant(abilityId, true);
    }

    public PlayerAbilities withGrant(String abilityId, boolean granted) {
        Set<String> next = new HashSet<>(this.granted);
        if (granted) {
            next.add(abilityId);
        } else {
            next.remove(abilityId);
        }
        return new PlayerAbilities(next, instances, slots, loadouts);
    }

    /** Takes the ability out of every slot; mastery is kept for when the ability comes back. */
    public PlayerAbilities withoutSlots(String abilityId) {
        Map<Integer, String> next = new HashMap<>(slots);
        next.values().removeIf(abilityId::equals);
        return new PlayerAbilities(granted, instances, next, loadouts);
    }

    public PlayerAbilities withInstance(String abilityId, AbilityInstance instance) {
        Map<String, AbilityInstance> next = new HashMap<>(instances);
        next.put(abilityId, instance);
        return new PlayerAbilities(granted, next, slots, loadouts);
    }

    public PlayerAbilities withSlot(int slot, String abilityId) {
        Map<Integer, String> next = new HashMap<>(slots);
        next.put(slot, abilityId);
        return new PlayerAbilities(granted, instances, next, loadouts);
    }

    /**
     * Changes which set of slots is in use: the slots as they are now are kept under one name, and those kept
     * under the other come back. A name with nothing kept under it leaves the slots as they are, so the first
     * time in a form a player starts from what they had.
     *
     * @param from the name the present slots are kept under, such as a form's id; empty for no form
     * @param to the name of the slots to bring back
     */
    public PlayerAbilities withLoadout(String from, String to) {
        Map<String, Map<Integer, String>> kept = new HashMap<>(loadouts);
        kept.put(from, slots);
        Map<Integer, String> back = kept.getOrDefault(to, slots);
        if (to.isEmpty()) {
            // Their own slots are in use again: nothing is kept for "no form" until the next form.
            kept.remove(to);
        }
        return new PlayerAbilities(granted, instances, back, kept);
    }

    /**
     * What was saved while the player was in a form, read back when they are in none: their own slots return.
     * Forms are not kept between visits, so slots kept for "no form" can only mean the server stopped with the
     * player in one.
     */
    public PlayerAbilities recovered() {
        if (!loadouts.containsKey("")) {
            return this;
        }
        Map<String, Map<Integer, String>> kept = new HashMap<>(loadouts);
        Map<Integer, String> own = kept.remove("");
        return new PlayerAbilities(granted, instances, own, kept);
    }
}
