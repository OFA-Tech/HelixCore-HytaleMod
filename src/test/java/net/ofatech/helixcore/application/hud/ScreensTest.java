package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import org.junit.jupiter.api.Test;

class ScreensTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void theAbilitiesTabListsEveryAbilityWhoseItIsAndItsSlot() {
        Map<PlayerId, PlayerAbilities> saved = new HashMap<>();
        AbilityService abilities = new AbilityService(TestTables.fresh(), new AbilityStore() {
            @Override
            public PlayerAbilities load(PlayerId player) {
                return saved.getOrDefault(player, PlayerAbilities.EMPTY);
            }

            @Override
            public void save(PlayerId player, PlayerAbilities state) {
                saved.put(player, state);
            }
        }, null, Clock.systemUTC());
        abilities.register(new Ability("demo:bite", "Bite", 0, null));
        abilities.register(new Ability("demo:howl", "Howl", 0, null));
        abilities.grant(ANA, "demo:bite");
        abilities.equip(ANA, 2, "demo:bite");

        assertThat(HubTabs.abilities(abilities).page(ANA).cards())
                .extracting(HubSession.Card::title, HubSession.Card::corner, HubSession.Card::note)
                .containsExactlyInAnyOrder(tuple("Bite", "Slot 2", "Yours"), tuple("Howl", "", "Not yours"));
    }

    @Test
    void theTraitsTabShowsTraitsAndLooks() {
        PowersApi powers = stub(PowersApi.class, Map.of(
                "traits", Map.of("move-speed", 1.5), "looks", Map.of("eyes", "red")));

        assertThat(HubTabs.traits(powers).page(ANA).cards())
                .extracting(HubSession.Card::corner, HubSession.Card::note)
                .containsExactly(tuple("1.5", ""), tuple("", "Red"));
    }

    @Test
    void theRacesTabOffersThePickerOnlyToACharacterWithoutDna() {
        Race vampire = new Race("demo:vampire", "Vampire", Map.of(), "Drinks blood.");
        GeneticsApi unpicked =
                stub(GeneticsApi.class, Map.of("races", List.of(vampire), "of", GeneticState.EMPTY));

        assertThat(HubTabs.races(unpicked).page(ANA).cards())
                .extracting(HubSession.Card::title, HubSession.Card::body, HubSession.Card::action)
                .containsExactly(tuple("Vampire", "Drinks blood.", HubSession.OPEN_RACES));
        assertThat(new HubSession(ANA, List.of(HubTabs.races(unpicked)))
                        .act(HubSession.OPEN_RACES)
                        .open())
                .isEqualTo("races");
    }

    private static <T> T stub(Class<T> type, Map<String, Object> answers) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> answers.get(method.getName())));
    }
}
