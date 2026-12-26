package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.genetics.GeneticsService;
import net.ofatech.helixcore.application.genetics.LineageText;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LineageTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));

    @TempDir
    Path directory;

    private final TestSaves saves = new TestSaves();

    private JsonGeneticsStore store() {
        Path file = directory.resolve("lineage.json");
        return new JsonGeneticsStore(saves.players(), saves.file(file, SavedJson.FORMAT), file, (what, error) -> {});
    }

    private GeneticsService genetics(JsonGeneticsStore store) {
        return new GeneticsService(TestTables.fresh(), store, null, null, new Random(1), Clock.systemUTC());
    }

    private static GeneticState sired(PlayerId by) {
        return GeneticState.EMPTY.withSire(by.value());
    }

    @Test
    void thoseSiredAreFoundAfterARestartWithoutAnyoneOnline() {
        JsonGeneticsStore store = store();
        store.save(BO, sired(ANA));
        store.save(CY, sired(ANA));
        saves.restart();

        GeneticsService genetics = genetics(store());

        assertThat(genetics.sired(ANA)).containsExactly(BO, CY);
        assertThat(genetics.sire(BO)).contains(ANA);
        assertThat(genetics.sire(ANA)).isEmpty();
    }

    @Test
    void siresSavedBeforeTheyWereListedAreReadOnceFromEveryone() {
        new JsonGeneticsStore(saves.players()).save(BO, sired(ANA));
        GeneticsService genetics = genetics(store());
        assertThat(genetics.sired(ANA)).as("no one is known yet").isEmpty();

        genetics.everyone(() -> List.of(ANA, BO));
        assertThat(genetics.sired(ANA)).containsExactly(BO);

        saves.restart();
        assertThat(genetics(store()).sired(ANA)).containsExactly(BO);
    }

    @Test
    void someoneWhoseRecordNoLongerSaysSoIsNotListed() {
        JsonGeneticsStore store = store();
        store.save(BO, sired(ANA));
        store.save(BO, sired(CY));

        assertThat(genetics(store).sired(ANA)).isEmpty();
        assertThat(genetics(store).sired(CY)).containsExactly(BO);
    }

    @Test
    void theLineNamesBothSidesAndSaysUnknownForAPlayerTheServerForgot() {
        JsonGeneticsStore store = store();
        store.save(ANA, sired(CY));
        store.save(BO, sired(ANA));
        GeneticsService genetics = genetics(store);

        assertThat(LineageText.of(ANA, ANA, genetics, () -> Map.of(BO, "Bo"), 8))
                .isEqualTo("Sired by someone unknown. Sired: Bo.");
        assertThat(LineageText.of(ANA, BO, genetics, () -> Map.of(ANA, "Ana"), 8))
                .isEqualTo("Sired by Ana.");
        store.save(CY, sired(ANA));
        assertThat(LineageText.of(ANA, ANA, genetics, () -> Map.of(BO, "Bo", CY, "Cy"), 1))
                .isEqualTo("Sired by Cy. Sired: Bo and 1 more.");
    }

    @Test
    void anOfflinePlayerIsFoundByNameWhateverItsCase() {
        Map<PlayerId, String> names = Map.of(ANA, "Ana", BO, "Bo");

        assertThat(net.ofatech.helixcore.application.PlayerArguments.known("bO", names))
                .contains(BO);
        assertThat(net.ofatech.helixcore.application.PlayerArguments.known("Cy", names))
                .isEmpty();
    }
}
