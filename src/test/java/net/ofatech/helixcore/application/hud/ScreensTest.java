package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.progress.LevelService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class ScreensTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void theAbilitiesTabListsEveryAbilityWhoseItIsAndItsSlot() {
        Map<PlayerId, PlayerAbilities> saved = new HashMap<>();
        AbilityService abilities = new AbilityService(
                TestTables.fresh(),
                new AbilityStore() {
                    @Override
                    public PlayerAbilities load(PlayerId player) {
                        return saved.getOrDefault(player, PlayerAbilities.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, PlayerAbilities state) {
                        saved.put(player, state);
                    }
                },
                null,
                Clock.systemUTC());
        abilities.register(named("demo:bite", "Bite"));
        abilities.register(named("demo:howl", "Howl"));
        abilities.grant(ANA, "demo:bite");
        abilities.setSlot(ANA, 2, "demo:bite");

        assertThat(HubTabs.abilities(abilities).page(ANA).cards())
                .extracting(HubSession.Card::title, HubSession.Card::corner, HubSession.Card::note)
                .containsExactlyInAnyOrder(tuple("Bite", "Slot 2", "Yours"), tuple("Howl", "", "Not yours"));
    }

    @Test
    void theTraitsTabShowsTraitsAndLooks() {
        PowersApi powers =
                stub(PowersApi.class, Map.of("traits", Map.of("move-speed", 1.5), "looks", Map.of("eyes", "red")));

        assertThat(HubTabs.traits(powers).page(ANA).cards())
                .extracting(HubSession.Card::corner, HubSession.Card::note)
                .containsExactly(tuple("1.5", ""), tuple("", "Red"));
    }

    @Test
    void theRacesTabOffersThePickerOnlyToACharacterWithoutDna() {
        Race vampire = new Race("demo:vampire", "Vampire", Map.of(), "Drinks blood.");
        GeneticsApi unpicked = stub(GeneticsApi.class, Map.of("of", GeneticState.EMPTY));

        assertThat(HubTabs.races(unpicked, () -> List.of(vampire)).page(ANA).cards())
                .extracting(HubSession.Card::title, HubSession.Card::body, HubSession.Card::action)
                .containsExactly(tuple("Vampire", "Drinks blood.", HubSession.OPEN_RACES));
        GeneticsApi picked = stub(
                GeneticsApi.class,
                Map.of(
                        "of",
                        GeneticState.EMPTY.withGenome(new Genome(Map.of("demo:gene", new Genome.Pair("a", "b"))))));
        assertThat(HubTabs.races(picked, () -> List.of(vampire)).page(ANA).cards())
                .extracting(HubSession.Card::action)
                .containsExactly("");
        assertThat(new HubSession(ANA, List.of(HubTabs.races(unpicked, () -> List.of(vampire))))
                        .act(HubSession.OPEN_RACES)
                        .open())
                .isEqualTo("races");
    }

    @Test
    void theCharacterTabSpendsTheAmountOnThePressedCard() {
        Map<PlayerId, Leveling.State> saved = new HashMap<>();
        LevelService levels = new LevelService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Leveling.State load(PlayerId player) {
                        return saved.getOrDefault(player, Leveling.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Leveling.State state) {
                        saved.put(player, state);
                    }
                },
                stub(PowersApi.class, Map.of()),
                stub(ProgressApi.class, Map.of()));
        levels.configure(new Leveling(3, 100, 2, 3, 1));
        levels.register(new Attribute("demo:agility", "Agility", 10, List.of()));
        levels.load(ANA);
        levels.addXp(ANA, 100_000);
        int points = levels.of(ANA).points();

        HubTabs.character(levels, null, null, null, null, null, null, null).act(ANA, "attr|demo:agility|3");

        assertThat(levels.of(ANA).points()).isEqualTo(points - 3);
        assertThat(levels.of(ANA).attributes()).containsEntry("demo:agility", 3);
    }

    @Test
    void spendingSeveralPointsAtOnceTakesTwoPressesAndOnePointTakesOne() {
        Map<PlayerId, Leveling.State> saved = new HashMap<>();
        LevelService levels = new LevelService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Leveling.State load(PlayerId player) {
                        return saved.getOrDefault(player, Leveling.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Leveling.State state) {
                        saved.put(player, state);
                    }
                },
                stub(PowersApi.class, Map.of()),
                stub(ProgressApi.class, Map.of()));
        levels.configure(new Leveling(3, 100, 2, 3, 1));
        levels.register(new Attribute("demo:agility", "Agility", 10, List.of()));
        levels.load(ANA);
        levels.addXp(ANA, 100_000);
        int points = levels.of(ANA).points();
        HubSession.Tab real = HubTabs.character(levels, null, null, null, null, null, null, null);
        HubSession hub = new HubSession(ANA, List.of(new HubSession.Tab() {
            @Override
            public String id() {
                return real.id();
            }

            @Override
            public String name() {
                return real.name();
            }

            @Override
            public HubSession.Page page(PlayerId player) {
                return new HubSession.Page("", "", "", "", List.of(), HubTabs.attributeCards(levels, player));
            }

            @Override
            public String act(PlayerId player, String action) {
                return real.act(player, action);
            }
        }));
        hub.act("attr|demo:agility");
        assertThat(levels.of(ANA).points()).isEqualTo(points - 1);

        HubSession.Card all = HubTabs.attributeCards(levels, ANA).get(1);
        assertThat(all.body()).contains((points - 1) + " points", "Agility");
        hub.act(all.action());
        assertThat(levels.of(ANA).points()).isEqualTo(points - 1);
        hub.act(all.action());
        assertThat(levels.of(ANA).points()).isZero();
    }

    private static Ability named(String id, String name) {
        return new Ability(id, Activation.PRESS) {
            @Override
            public String displayName() {
                return name;
            }

            @Override
            public void onUse(PlayerId player, AbilityUse use) {}
        };
    }

    @Test
    void aCharacterWithNoDnaIsAskedForARaceOnlyWhenThereIsOne() {
        List<Race> races = List.of(new Race("demo:vampire", "Vampire", Map.of(), ""));
        GeneticsApi unpicked = stub(GeneticsApi.class, Map.of("of", GeneticState.EMPTY));
        GeneticsApi picked = stub(
                GeneticsApi.class,
                Map.of(
                        "of",
                        GeneticState.EMPTY.withGenome(new Genome(Map.of("demo:gene", new Genome.Pair("a", "b"))))));

        assertThat(HubTabs.asksForRace(unpicked, races, ANA, true)).isTrue();
        assertThat(HubTabs.asksForRace(unpicked, List.of(), ANA, true)).isFalse();
        assertThat(HubTabs.asksForRace(picked, races, ANA, true)).isFalse();
    }

    @Test
    void aPlayerFromBeforeTheShippedRacesIsAskedOnlyForAPackOrModRace() {
        Race pack = new Race("demo:vampire", "Vampire", Map.of(), "");
        GeneticsApi unpicked = stub(GeneticsApi.class, Map.of("of", GeneticState.EMPTY));

        assertThat(HubTabs.asksForRace(unpicked, List.of(Race.HUMAN), ANA, false))
                .isFalse();
        assertThat(HubTabs.asksForRace(unpicked, List.of(Race.HUMAN), ANA, true))
                .isTrue();
        assertThat(HubTabs.asksForRace(unpicked, List.of(Race.HUMAN, pack), ANA, false))
                .isTrue();
    }

    @Test
    void aPickedHumanIsNotAskedAgain() {
        GeneticsApi human = stub(
                GeneticsApi.class,
                Map.of(
                        "of",
                        new GeneticState(
                                Genome.EMPTY, Map.of(), Set.of(), Optional.empty(), Optional.of("helixcore:human"))));

        assertThat(HubTabs.asksForRace(human, List.of(Race.HUMAN), ANA, true)).isFalse();
        assertThat(HubTabs.races(human, () -> List.of(Race.HUMAN)).page(ANA).cards())
                .noneMatch(card -> card.toString().contains("Open picker"));
    }

    private static <T> T stub(Class<T> type, Map<String, Object> answers) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> answers.get(method.getName())));
    }
}
