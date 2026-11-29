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
public record PlayerAbilities(Set<String> granted, Map<String, AbilityInstance> instances, Map<Integer, String> slots) {

    public static final PlayerAbilities EMPTY = new PlayerAbilities(Set.of(), Map.of(), Map.of());

    public PlayerAbilities {
        granted = Set.copyOf(granted);
        instances = Map.copyOf(instances);
        slots = Map.copyOf(slots);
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
        return new PlayerAbilities(next, instances, slots);
    }

    /** Takes the ability out of every slot; mastery is kept for when the ability comes back. */
    public PlayerAbilities withoutSlots(String abilityId) {
        Map<Integer, String> next = new HashMap<>(slots);
        next.values().removeIf(abilityId::equals);
        return new PlayerAbilities(granted, instances, next);
    }

    public PlayerAbilities withInstance(String abilityId, AbilityInstance instance) {
        Map<String, AbilityInstance> next = new HashMap<>(instances);
        next.put(abilityId, instance);
        return new PlayerAbilities(granted, next, slots);
    }

    public PlayerAbilities withSlot(int slot, String abilityId) {
        Map<Integer, String> next = new HashMap<>(slots);
        next.put(slot, abilityId);
        return new PlayerAbilities(granted, instances, next);
    }
}
