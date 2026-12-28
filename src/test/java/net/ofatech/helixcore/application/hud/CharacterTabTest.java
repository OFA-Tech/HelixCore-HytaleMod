package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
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
import net.ofatech.helixcore.application.need.AfflictionService;
import net.ofatech.helixcore.application.need.AgingService;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.application.progress.ChoiceService;
import net.ofatech.helixcore.application.progress.LevelService;
import net.ofatech.helixcore.application.progress.StandingService;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** The whole Character tab over its real services; only what reaches into the game is stood in for. */
class CharacterTabTest {

    private final PlayerId ana = PlayerId.of(UUID.randomUUID());

    private final PowersApi powers = quiet(PowersApi.class);
    private final LevelService levels =
            new LevelService(TestTables.fresh(), memory(Leveling.State.EMPTY), powers, quiet(ProgressApi.class));
    private final ChoiceService choices =
            new ChoiceService(TestTables.fresh(), memory(Choice.State.EMPTY), powers, (player, signal) -> {});
    private final StandingService standings = new StandingService(TestTables.fresh(), memory(Standing.State.EMPTY));
    private final EnergyService energies = new EnergyService(
            TestTables.fresh(),
            quiet(Energy.class),
            memory(net.ofatech.helixcore.domain.model.power.Resource.State.EMPTY),
            (player, energy) -> false,
            (player, energy) -> false,
            Clock.systemUTC());

    @SuppressWarnings("unchecked")
    private static <T> T quiet(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> gives = method.getReturnType();
            if (gives == boolean.class) {
                return false;
            }
            if (gives == long.class) {
                return 0L;
            }
            if (gives == int.class) {
                return 0;
            }
            if (gives == double.class) {
                return 0.0;
            }
            if (gives == Set.class) {
                return Set.of();
            }
            return gives == List.class ? List.of() : gives == Optional.class ? Optional.empty() : null;
        });
    }

    private static <T> StateStore<T> memory(T empty) {
        Map<PlayerId, T> saved = new HashMap<>();
        return new StateStore<>() {
            @Override
            public T load(PlayerId player) {
                return saved.getOrDefault(player, empty);
            }

            @Override
            public void save(PlayerId player, T value) {
                saved.put(player, value);
            }
        };
    }

    private java.util.function.Function<PlayerId, String> lineage = player -> "";

    private Optional<Species> species = Optional.of(new Species("demo:vampire", "Vampire", Set.of("vampire")));
    private Optional<String> race = Optional.empty();

    private HubSession.Tab tab() {
        var needs = new NeedService(
                TestTables.fresh(),
                energies,
                powers,
                quiet(PlayerFacts.class),
                (player, done) -> {},
                (player, title, body) -> {});
        var afflictions = new AfflictionService(
                TestTables.fresh(),
                memory(net.ofatech.helixcore.domain.model.need.Affliction.State.EMPTY),
                powers,
                (player, done) -> {},
                (player, title, body) -> {},
                Clock.systemUTC());
        var aging = new AgingService(
                TestTables.fresh(),
                memory(net.ofatech.helixcore.domain.model.need.Aging.State.EMPTY),
                powers,
                quiet(PlayerFacts.class),
                quiet(PlayerItems.class),
                (player, done) -> {},
                (player, signal) -> {},
                (player, title, body) -> {},
                null,
                Path.of("age-overrides.json"),
                null);
        GeneticState dna = new GeneticState(
                new Genome(Map.of("demo:night_eyes", new Genome.Pair("keen", "none"))),
                Map.of(),
                Set.of(),
                Optional.empty(),
                race,
                Map.of());
        GeneticsApi genetics = (GeneticsApi) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {GeneticsApi.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "of" -> dna;
                    case "visibleGenes" -> Set.of("demo:night_eyes");
                    case "expression" -> Optional.of(Expression.ACTIVE);
                    case "species" -> species;
                    case "races" -> Race.SHIPPED;
                    default -> null;
                });
        return HubTabs.character(levels, choices, genetics, energies, standings, afflictions, needs, aging, lineage);
    }

    @Test
    void itShowsLevelRankAttributesGeneStandingAndChoicesAndAPressChooses() {
        levels.configure(new Leveling(3, 100, 2, 3, 1));
        levels.register(new Leveling.Attribute("demo:agility", "Agility", 10, List.of()));
        levels.register(new Leveling.Rank("demo:adept", "Adept", 2, List.of()));
        standings.register("demo", 0, new Standing("demo:fame", "Fame", 0, 10, List.of()));
        choices.register(new Choice("demo:class", "demo:mage", "Mage", true, List.of()));
        choices.register(new Choice("demo:class", "demo:king", "King", false, List.of()));
        levels.load(ana);
        levels.addXp(ana, 100_000);
        HubSession.Tab tab = tab();

        HubSession.Page page = tab.page(ana);

        assertThat(page.title()).isEqualTo("Vampire");
        assertThat(page.subtitle()).isEqualTo("Rank Adept");
        assertThat(page.numeral()).isEqualTo("3");
        assertThat(page.bars()).hasSize(1);
        assertThat(page.cards())
                .extracting(HubSession.Card::title, HubSession.Card::note, HubSession.Card::action)
                .contains(
                        org.assertj.core.groups.Tuple.tuple("Agility", "", "attr|demo:agility"),
                        org.assertj.core.groups.Tuple.tuple("Night eyes", "Active", ""),
                        org.assertj.core.groups.Tuple.tuple("Mage", "", "choose|demo:mage"),
                        org.assertj.core.groups.Tuple.tuple("King", "Locked", ""));
        assertThat(page.cards()).extracting(HubSession.Card::title).contains("Fame");

        tab.act(ana, "attr|demo:agility");
        assertThat(levels.of(ana).attributes()).containsEntry("demo:agility", 1);

        assertThat(tab.act(ana, "choose|demo:mage")).isEqualTo("You are now Mage.");
        assertThat(tab.page(ana).subtitle()).isEqualTo("Rank Adept - Mage");
        assertThat(tab.page(ana).cards())
                .filteredOn(card -> card.title().equals("Mage"))
                .extracting(HubSession.Card::action)
                .containsExactly("");
        assertThat(tab.act(ana, "choose|demo:king")).isEqualTo("You have not unlocked King yet.");
    }

    @Test
    void withNoSpeciesTheTitleIsTheRaceAndOnlyWithNeitherSaysSo() {
        levels.load(ana);
        species = Optional.empty();

        race = Optional.of(Race.TRORK.id());
        assertThat(tab().page(ana).title()).isEqualTo("Trork");

        race = Optional.of(Race.HUMAN.id() + "+" + Race.TRORK.id());
        assertThat(tab().page(ana).title()).isEqualTo("Human, Trork");

        race = Optional.of("gone:race");
        assertThat(tab().page(ana).title()).isEqualTo("No species");

        race = Optional.empty();
        assertThat(tab().page(ana).title()).isEqualTo("No species");
    }

    @Test
    void theLineageCardShowsOnlyWhenThereIsSomethingToSay() {
        levels.load(ana);
        assertThat(tab().page(ana).cards()).extracting(HubSession.Card::title).doesNotContain("Lineage");

        lineage = player -> "Sired by Bo.";

        assertThat(tab().page(ana).cards())
                .filteredOn(card -> card.title().equals("Lineage"))
                .extracting(HubSession.Card::toString)
                .singleElement()
                .asString()
                .contains("Sired by Bo.");
    }
}
