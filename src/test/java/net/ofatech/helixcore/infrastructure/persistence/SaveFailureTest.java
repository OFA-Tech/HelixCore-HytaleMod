package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.genetics.GeneExposure;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Cells;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every store: a save that throws is a failed save, not an error for the caller. */
class SaveFailureTest {

    private static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final PlayerId PLAYER = new PlayerId(ANA);

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final List<String> problems = new ArrayList<>();
    private final BiConsumer<String, Throwable> errors = (message, cause) -> problems.add(message);
    private final AtomicBoolean broken = new AtomicBoolean();

    private Save breakable(Save real) {
        return (Save) Proxy.newProxyInstance(
                Save.class.getClassLoader(), new Class<?>[] {Save.class}, (proxy, method, args) -> {
                    if (broken.get() && method.getName().equals("write")) {
                        throw new IllegalStateException("cannot write");
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private Save file(String name) {
        return breakable(saves.file(folder.resolve(name), SavedJson.FORMAT));
    }

    private PlayerValues players() {
        TestSaves real = new TestSaves();
        PlayerValues data =
                new PlayerValues((player, key) -> breakable(real.player(player, key, SavedJson.FORMAT)), player -> {});
        data.onUnsaved(errors);
        return data;
    }

    // Saves, breaks, saves twice, recovers, breaks again: one report for each outage and the old text stays.
    private void reportsOncePerOutage(String store, Runnable save) throws IOException {
        broken.set(false);
        problems.clear();
        save.run();
        Map<Path, String> before = contents();
        broken.set(true);
        assertThatCode(save::run).as(store).doesNotThrowAnyException();
        assertThatCode(save::run).as(store).doesNotThrowAnyException();
        assertThat(problems).as(store).hasSize(1);
        assertThat(contents()).as(store).isEqualTo(before);
        broken.set(false);
        save.run();
        broken.set(true);
        save.run();
        assertThat(problems).as(store).hasSize(2);
    }

    private Map<Path, String> contents() throws IOException {
        Map<Path, String> all = new java.util.HashMap<>();
        try (var files = Files.walk(folder)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                all.put(file, Files.readString(file));
            }
        }
        return all;
    }

    @Test
    void oneFileStores() throws IOException {
        Path at = folder.resolve("x");
        var bonds = new JsonBondStore(file("bonds.json"), at, errors);
        reportsOncePerOutage("bonds", () -> bonds.save(List.of()));
        var homes = new JsonHomeStore(file("homes.json"), at, errors);
        reportsOncePerOutage("homes", () -> homes.save(List.of()));
        var flags = new FileFlagStore(file("flags.json"), at, errors);
        reportsOncePerOutage("flags", () -> flags.save(Set.of("a")));
        var forgotten = new FileForgottenStore(file("forgotten.json"), at, errors);
        reportsOncePerOutage("forgotten", () -> forgotten.save(Map.of(ANA, Instant.EPOCH)));
        var uniques = new FileUniqueStore(file("uniques.json"), at, errors);
        reportsOncePerOutage("uniques", () -> uniques.save(Map.of("a", List.of(ANA))));
        var constructs = new JsonConstructStore(file("constructs.json"), at, errors);
        reportsOncePerOutage("constructs", () -> constructs.save(List.of()));
        var maximums = new JsonMaximumStore(file("maximums.json"), at, errors);
        reportsOncePerOutage("maximums", () -> maximums.save(List.of()));
        var rivals = new JsonRivalStore(file("rivals.json"), at, errors);
        reportsOncePerOutage("rivals", () -> rivals.save(List.of(), List.of()));
        var cells = new JsonCellStore(file("cells.json"), errors);
        reportsOncePerOutage("cells", () -> cells.save(Cells.NONE));
    }

    @Test
    void storesThatSayWhetherTheyAreKept() throws IOException {
        var groups = new JsonGroupStore(file("groups.json"), folder.resolve("x"), errors);
        reportsOncePerOutage("groups", () -> groups.save(SavedGroups.EMPTY));
        assertThat(groups.kept()).isFalse();
        var contracts = new JsonContractStore(file("contracts.json"), folder.resolve("x"), errors);
        reportsOncePerOutage("contracts", () -> contracts.save(SavedContracts.EMPTY));
        assertThat(contracts.kept()).isFalse();
    }

    @Test
    void oneFilePerRecordStores() throws IOException {
        var camps = new JsonCampStore(
                path -> breakable(saves.file(path, SavedJson.FORMAT)),
                folder.resolve("camps"),
                errors,
                () -> Instant.EPOCH);
        Camp camp = Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot("default", 0, 70, 0));
        reportsOncePerOutage("camps", () -> camps.save(camp));
        var creatures = new JsonIndividualStore(
                path -> breakable(saves.file(path, SavedJson.FORMAT)), folder.resolve("individuals"), errors);
        Individual one = Individual.settled(ANA, camp.id(), "Trork", "default");
        reportsOncePerOutage("creatures", () -> creatures.save(one));
    }

    @Test
    void playerValues() throws IOException {
        var state = new JsonStateStore<>(players(), "notes", String.class, "");
        reportsOncePerOutage("state", () -> state.save(PLAYER, "a"));
        var abilities = new JsonAbilityStore(players());
        reportsOncePerOutage("abilities", () -> abilities.save(PLAYER, PlayerAbilities.EMPTY));
        var exposure = new JsonGeneExposureStore(players());
        reportsOncePerOutage("exposure", () -> exposure.save(PLAYER, GeneExposure.NONE));
        var genetics = new JsonGeneticsStore(players());
        reportsOncePerOutage("genetics", () -> genetics.save(PLAYER, GeneticState.EMPTY));
    }

    @Test
    void theLineageIndex() throws IOException {
        var genetics = new JsonGeneticsStore(saves.players(), file("lineage.json"), folder.resolve("x"), errors);
        GeneticState e = GeneticState.EMPTY;
        Optional<UUID> sire = Optional.of(ANA);
        int[] child = {0};
        // Each save names a new child, so each one writes the index.
        reportsOncePerOutage(
                "lineage",
                () -> genetics.save(
                        new PlayerId(new UUID(9, child[0]++)),
                        new GeneticState(
                                e.genome(), e.expression(), e.revealed(), sire, e.race(), e.originals(), e.human())));
    }
}
