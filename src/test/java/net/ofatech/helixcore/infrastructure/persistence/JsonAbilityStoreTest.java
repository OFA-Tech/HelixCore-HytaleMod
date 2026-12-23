package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.api.PlayerDataApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import org.junit.jupiter.api.Test;

class JsonAbilityStoreTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, String> values = new HashMap<>();
    private final PlayerDataApi data = new PlayerDataApi() {
        @Override
        public Optional<String> get(PlayerId player, String modId, String key) {
            return Optional.ofNullable(values.get(player + "|" + modId + "|" + key));
        }

        @Override
        public void put(PlayerId player, String modId, String key, String value) {
            values.put(player + "|" + modId + "|" + key, value);
        }

        @Override
        public Set<String> keys(PlayerId player, String modId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void removeAll(PlayerId player) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void remove(PlayerId player, String modId, String key) {
            values.remove(player + "|" + modId + "|" + key);
        }
    };
    private final JsonAbilityStore store = new JsonAbilityStore(data);

    @Test
    void aPlayerWithoutSavedAbilitiesStartsEmpty() {
        assertThat(store.load(ANA)).isEqualTo(PlayerAbilities.EMPTY);
    }

    @Test
    void whatIsSavedIsLoadedBackUnchanged() {
        PlayerAbilities abilities = new PlayerAbilities(
                Set.of("demo:jab", "demo:aura"),
                Map.of(
                        "demo:jab", new AbilityInstance(3.5, Instant.parse("2026-11-28T12:00:03.250Z"), false),
                        "demo:aura", new AbilityInstance(0, Instant.MIN, true)),
                Map.of(1, "demo:jab", 4, "demo:aura"));

        store.save(ANA, abilities);

        assertThat(store.load(ANA)).isEqualTo(abilities);
    }

    @Test
    void unreadableDataIsKeptAsideNotOverwritten() {
        data.put(ANA, "helixcore", "abilities", "{not json");

        PlayerAbilities loaded = store.load(ANA);
        store.save(ANA, loaded);

        assertThat(loaded).isEqualTo(PlayerAbilities.EMPTY);
        assertThat(data.get(ANA, "helixcore", "abilities.broken")).contains("{not json");
    }
}
