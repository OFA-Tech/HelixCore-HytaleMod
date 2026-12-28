package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.ports.AbilityStore;

/** Keeps each player's abilities as one JSON value among the player's saved values. */
public final class JsonAbilityStore implements AbilityStore {

    private static final String KEY = "abilities";
    private static final Gson GSON = SavedJson.GSON;

    private final PlayerValues data;

    public JsonAbilityStore(PlayerValues data) {
        this.data = data;
        data.uses(KEY);
    }

    // loadouts is absent in data saved before forms kept their own slots.
    private record Saved(
            List<String> granted,
            Map<String, SavedInstance> instances,
            Map<Integer, String> slots,
            Map<String, Map<Integer, String>> loadouts) {}

    /** {@code cooldownUntil} is in milliseconds since 1970, or absent for an ability that never cooled down. */
    // The last three are absent in data saved before modes and daily limits existed.
    private record SavedInstance(
            double mastery, Long cooldownUntil, boolean toggled, String mode, Long usesDay, Integer uses) {}

    @Override
    public PlayerAbilities load(PlayerId player) {
        Optional<String> json = data.get(player, KEY);
        if (json.isEmpty()) {
            return PlayerAbilities.EMPTY;
        }
        try {
            Saved saved = GSON.fromJson(json.get(), Saved.class);
            Map<String, AbilityInstance> instances = new HashMap<>();
            saved.instances()
                    .forEach((id, instance) -> instances.put(
                            id,
                            new AbilityInstance(
                                    instance.mastery(),
                                    instance.cooldownUntil() == null
                                            ? Instant.MIN
                                            : Instant.ofEpochMilli(instance.cooldownUntil()),
                                    instance.toggled(),
                                    instance.mode(),
                                    instance.usesDay() == null ? 0 : instance.usesDay(),
                                    instance.uses() == null ? 0 : instance.uses())));
            return new PlayerAbilities(Set.copyOf(saved.granted()), instances, saved.slots(), saved.loadouts())
                    .recovered();
        } catch (JsonParseException | NullPointerException e) {
            // Keep what could not be read, so the next save does not destroy it.
            data.keepBroken(player, KEY, json.get());
            return PlayerAbilities.EMPTY;
        }
    }

    @Override
    public void save(PlayerId player, PlayerAbilities abilities) {
        Map<String, SavedInstance> instances = new HashMap<>();
        abilities
                .instances()
                .forEach((id, instance) -> instances.put(
                        id,
                        new SavedInstance(
                                instance.mastery(),
                                instance.cooldownUntil().equals(Instant.MIN)
                                        ? null
                                        : instance.cooldownUntil().toEpochMilli(),
                                instance.toggled(),
                                instance.mode().isEmpty() ? null : instance.mode(),
                                instance.uses() == 0 ? null : instance.usesDay(),
                                instance.uses() == 0 ? null : instance.uses())));
        data.put(
                player,
                KEY,
                () -> GSON.toJson(new Saved(
                        List.copyOf(abilities.granted()), instances, abilities.slots(), abilities.loadouts())));
    }
}
