package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.api.TribesApi;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import org.junit.jupiter.api.Test;

class VillagesTest {

    private final List<Camp> saved = new ArrayList<>();
    private boolean readable = true;
    private boolean on = true;
    private final CampStore store = new CampStore() {
        @Override
        public List<Camp> load() {
            return readable ? List.copyOf(saved) : List.of();
        }

        @Override
        public boolean readable() {
            return readable;
        }

        @Override
        public boolean save(Camp camp) {
            saved.add(camp);
            return true;
        }

        @Override
        public boolean delete(UUID id) {
            return saved.removeIf(camp -> camp.id().equals(id));
        }
    };
    private final Villages villages = new Villages(store, TribeRules::standard, () -> on, kinds()::villageRace);

    private static final Race GOBLIN = new Race("mymod:goblin", "Goblin", java.util.Map.of());

    private static CampKinds kinds() {
        CampKinds kinds = new CampKinds();
        kinds.peoples(id -> java.util.Optional.of(GOBLIN), () -> List.of(GOBLIN), () -> true);
        kinds.registerPeople(GOBLIN.id(), new TribesApi.People(true, List.of(), "Goblin_"));
        return kinds;
    }

    @Test
    void aRaceThatNamesItsVillagesHasThemRecordedApartFromTheTrorks() {
        marker("Trork_Warrior", 0, 0);
        marker("Goblin_Miner", 10, 0);
        marker("Trork_Hunter", 0, 10);
        marker("Feran_Longtooth", 5, 5);
        assertThat(saved).isEmpty();
        marker("Goblin_Thief", 20, 0);
        marker("Goblin_Lobber", 10, 10);

        assertThat(saved).singleElement().satisfies(village -> {
            assertThat(village.kind()).isEqualTo(Camp.VILLAGE);
            assertThat(village.race()).isEqualTo(GOBLIN.id());
        });
    }

    private void marker(String id, int x, int z) {
        villages.marker(id, new BlockSpot("default", x, 70, z));
    }

    @Test
    void threeTrorkMarkersCloseTogetherAreRecordedOnceAsATrorkCampWithNobodyInIt() {
        marker("Trork_Warrior", 0, 0);
        marker("Trork_Hunter", 30, 0);
        assertThat(saved).isEmpty();
        marker("Trork_Guard", 0, 30);

        assertThat(saved).hasSize(1);
        Camp village = saved.getFirst();
        assertThat(village.kind()).isEqualTo(Camp.VILLAGE);
        assertThat(village.race()).isEqualTo(CampKinds.TRORK);
        assertThat(village.centre()).isEqualTo(new BlockSpot("default", 10, 70, 10));
        assertThat(village.state()).isEqualTo(Camp.State.RUNNING);
        assertThat(village.members()).isEmpty();

        marker("Trork_Brawler", 20, 20);
        marker("Trork_Warrior", 0, 0);
        assertThat(saved).hasSize(1);
    }

    @Test
    void theLastMarkerToLoadMayBeAtTheEdge() {
        marker("Trork_Warrior", 0, 0);
        marker("Trork_Hunter", 40, 0);
        marker("Trork_Guard", 80, 0);

        assertThat(saved).hasSize(1);
    }

    @Test
    void lonePostsAndOtherPeoplesAreNoVillage() {
        marker("Trork_Sentry", 0, 0);
        marker("Trork_Sentry", 100, 0);
        marker("Trork_Sentry", 200, 0);
        marker("Trork_Sentry", 200, 0);
        marker("Feran_T1", 500, 0);
        marker("Feran_T2", 510, 0);
        marker("Feran_T3", 520, 0);

        assertThat(saved).isEmpty();
    }

    @Test
    void nothingIsRecordedWhenSwitchedOffInAnotherWorldOrWhileCampsCannotBeRead() {
        on = false;
        trio(0);
        on = true;
        for (int x = 0; x < 3; x++) {
            villages.marker("Trork_Warrior", new BlockSpot("instance-1", x, 70, 0));
        }
        readable = false;
        trio(1000);

        assertThat(saved).isEmpty();
    }

    @Test
    void landThatHasACampAlreadyGetsNoSecondOne() {
        saved.add(
                Camp.founded(UUID.randomUUID(), CampKinds.TRORK, CampKinds.TRORK, new BlockSpot("default", 60, 70, 0)));

        trio(0);

        assertThat(saved).hasSize(1);
    }

    @Test
    void noModCanTurnVillagesIntoGrowingCamps() {
        CampKinds kinds = new CampKinds();

        assertThatThrownBy(() -> kinds.register(Camp.VILLAGE, Ranks.standard(), TreeKind.standard()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> kinds.replace(Camp.VILLAGE, Ranks.standard(), TreeKind.standard()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void trio(int x) {
        marker("Trork_Warrior", x, 0);
        marker("Trork_Hunter", x + 10, 0);
        marker("Trork_Guard", x + 20, 0);
    }
}
