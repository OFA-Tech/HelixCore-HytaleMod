package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.action.Blueprint;
import net.ofatech.helixcore.domain.ports.ConstructWorld;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** Constructs a player designs: saved as a shape, chosen, rebuilt and deleted. */
class ConstructServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private List<Blueprint.Cell> standing = List.of();
    private final List<String> built = new ArrayList<>();
    private final Map<PlayerId, Blueprint.State> saved = new HashMap<>();

    private final ConstructService designs = new ConstructService(
            new StateStore<>() {
                @Override
                public Blueprint.State load(PlayerId player) {
                    return saved.getOrDefault(player, Blueprint.State.EMPTY);
                }

                @Override
                public void save(PlayerId player, Blueprint.State state) {
                    saved.put(player, state);
                }
            },
            new ConstructWorld() {
                @Override
                public List<Blueprint.Cell> scan(PlayerId player, int size) {
                    return standing;
                }

                @Override
                public void build(PlayerId player, List<Blueprint.Cell> cells, String blockId, Duration lasts) {
                    built.add(cells.size() + " of " + blockId);
                }
            });

    @Test
    void aPlayerSavesAShapeChoosesItAndTheirPowerBuildsIt() {
        assertThat(designs.summon(ANA, "Light", Duration.ofSeconds(5)).error().code())
                .isEqualTo("Constructs.NoneChosen");
        assertThat(designs.save(ANA, "Hammer", 3).error().code())
                .as("nothing stands there")
                .isEqualTo("Constructs.Empty");
        assertThat(designs.save(ANA, "bad/name", 3).error().code()).isEqualTo("Constructs.BadName");
        assertThat(designs.save(ANA, "Hammer", 10).error().code()).isEqualTo("Constructs.BadSize");

        standing = List.of(new Blueprint.Cell(2, 0, 0), new Blueprint.Cell(2, 1, 0), new Blueprint.Cell(2, 2, -1));
        assertThat(designs.save(ANA, "Hammer", 3).isSuccess()).isTrue();
        assertThat(designs.of(ANA).chosen()).as("the newest is the chosen one").isEqualTo("Hammer");

        standing = List.of(new Blueprint.Cell(3, 0, 0));
        designs.save(ANA, "Wedge", 3);
        designs.summon(ANA, "Light", Duration.ofSeconds(5));
        designs.choose(ANA, "hammer");
        designs.summon(ANA, "Light", Duration.ofSeconds(5));
        assertThat(built).containsExactly("1 of Light", "3 of Light");

        assertThat(designs.delete(ANA, "Hammer").isSuccess()).isTrue();
        assertThat(designs.of(ANA).chosen())
                .as("deleting the chosen one leaves none chosen")
                .isEmpty();
        assertThat(designs.choose(ANA, "Hammer").error().code()).isEqualTo("Constructs.Unknown");
        assertThat(saved.get(ANA).saved()).extracting(Blueprint::name).containsExactly("Wedge");
    }

    @Test
    void deletingAsksAgainWhenTheShapeWasSavedAgain() {
        standing = List.of(new Blueprint.Cell(2, 0, 0));
        designs.save(ANA, "Hammer", 1);
        var tab = net.ofatech.helixcore.application.hud.HubTabs.constructs(designs);
        String shown = tab.page(ANA).cards().getFirst().stakes();

        standing = List.of(new Blueprint.Cell(3, 0, 0));
        designs.save(ANA, "Hammer", 3);

        assertThat(tab.page(ANA).cards().getFirst().stakes()).isNotEqualTo(shown);
    }

    @Test
    void aPlayerKeepsOnlySoManyAndAShapeTurnsWithThem() {
        standing = List.of(new Blueprint.Cell(2, 0, 0));
        for (int number = 1; number <= Blueprint.MOST_SAVED; number++) {
            assertThat(designs.save(ANA, "Shape " + number, 1).isSuccess()).isTrue();
        }
        assertThat(designs.save(ANA, "One more", 1).error().code()).isEqualTo("Constructs.Full");
        assertThat(designs.save(ANA, "Shape 1", 1).isSuccess())
                .as("saving over a name is not one more")
                .isTrue();

        List<Blueprint.Cell> many = new ArrayList<>();
        for (int index = 0; index <= Blueprint.MOST_CELLS; index++) {
            many.add(new Blueprint.Cell(2 + index, 0, 0));
        }
        standing = many;
        assertThat(designs.save(ANA, "Shape 2", 9).error().code()).isEqualTo("Constructs.TooLarge");

        // Three ahead, one up, two to the right: facing +x, right is +z; facing -z, right is +x.
        Blueprint.Cell cell = new Blueprint.Cell(3, 1, 2);
        assertThat(cell.placed(1, 0)).containsExactly(3, 1, 2);
        assertThat(cell.placed(0, -1)).containsExactly(2, 1, -3);
        assertThat(cell.placed(-1, 0)).containsExactly(-3, 1, -2);
    }

    @Test
    void theSecondPressDeletesTheShapeShown() {
        standing = List.of(new Blueprint.Cell(2, 0, 0));
        designs.save(ANA, "Hammer", 1);
        var tab = net.ofatech.helixcore.application.hud.HubTabs.constructs(designs);
        var session = new net.ofatech.helixcore.application.hud.HubSession(ANA, List.of(tab));
        assertThat(tab.page(ANA).cards()).extracting(card -> card.title()).containsExactly("Hammer");
        String delete = tab.page(ANA).cards().getFirst().action();

        session.act(delete);
        session.act(delete);

        assertThat(saved.get(ANA).saved()).isEmpty();
    }

    @Test
    void theSecondPressDoesNotDeleteAShapeThatWasSavedAgain() {
        standing = List.of(new Blueprint.Cell(2, 0, 0));
        designs.save(ANA, "Hammer", 1);
        var tab = net.ofatech.helixcore.application.hud.HubTabs.constructs(designs);
        var session = new net.ofatech.helixcore.application.hud.HubSession(ANA, List.of(tab));
        String delete = tab.page(ANA).cards().getFirst().action();
        session.act(delete);
        standing = List.of(new Blueprint.Cell(3, 0, 0));
        designs.save(ANA, "Hammer", 3);

        assertThat(session.act(delete).notice()).contains("again");
        assertThat(saved.get(ANA).saved()).hasSize(1);
    }

    @Test
    void anotherModSavesChoosesListsAndDeletes() {
        net.ofatech.helixcore.api.ConstructsApi api = designs;
        standing = List.of(new Blueprint.Cell(1, 0, 0));

        assertThat(api.save(ANA, "Wall", 3).isSuccess()).isTrue();
        api.save(ANA, "Gate", 3);
        assertThat(api.choose(ANA, "wall").value().name()).isEqualTo("Wall");
        assertThat(api.of(ANA).chosen()).isEqualTo("Wall");
        assertThat(api.delete(ANA, "Gate").value().name()).isEqualTo("Gate");
        assertThat(api.of(ANA).saved()).extracting(Blueprint::name).containsExactly("Wall");
        assertThatThrownBy(() -> api.of(ANA).saved().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThat(api.delete(ANA, "Gate").error().code()).isEqualTo("Constructs.Unknown");
    }
}
