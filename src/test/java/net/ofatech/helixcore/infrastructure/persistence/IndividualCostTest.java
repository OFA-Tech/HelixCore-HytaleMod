package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.individual.Individual;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the server's limit of records costs, printed for the design: now, and with step 2's level and a full memory
 * of 16 players. The files are read back from the system's cache, so a cold disk is slower.
 */
class IndividualCostTest {

    private static final int RECORDS = 5000;

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();

    private JsonIndividualStore store() {
        return new JsonIndividualStore(
                file -> saves.file(file, JsonIndividualStore.FORMAT), folder, (message, error) -> {});
    }

    @Test
    void theServersLimitOfRecordsLoadsAtStart() throws IOException {
        measure("today's record", "");
        measure("with level and 16 rows of memory", memory());
    }

    private void measure(String shape, String extra) throws IOException {
        Individual first =
                new Individual(UUID.randomUUID(), UUID.randomUUID(), "helixcore:wolf", "Rex", UUID.randomUUID());
        store().save(first);
        Path written = folder.resolve(first.id() + ".json");
        String text = Files.readString(written);
        Files.delete(written);
        String id = first.id().toString();
        long bytes = 0;
        for (int i = 0; i < RECORDS; i++) {
            UUID next = UUID.randomUUID();
            String one = text.replace(id, next.toString());
            int owner = one.indexOf("\"owner\"");
            one = one.substring(0, owner) + extra + one.substring(owner);
            bytes += one.length();
            Files.writeString(folder.resolve(next + ".json"), one);
        }
        saves.restart();
        long before = used();

        long start = System.nanoTime();
        JsonIndividualStore store = store();
        List<Individual> read = store.load();
        long millis = (System.nanoTime() - start) / 1_000_000;

        // Today's load drops what it does not know, so the memories are made here as step 2 would keep them.
        List<CreatureMemory> memories = new ArrayList<>();
        if (!extra.isEmpty()) {
            read.forEach(one -> memories.add(rows()));
        }
        long held = used() - before;
        System.out.println(
                shape + ": " + millis + " ms, " + held / 1024 + " KiB held, " + bytes / 1024 + " KiB on disk");
        assertThat(read).hasSize(RECORDS);
        assertThat(memories.size()).isIn(0, RECORDS);
        assertThat(millis).isLessThan(60_000);
        try (var files = Files.list(folder)) {
            for (Path file : files.toList()) {
                Files.delete(file);
            }
        }
    }

    private static long used() {
        System.gc();
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static CreatureMemory rows() {
        Map<UUID, CreatureMemory.Row> rows = new HashMap<>();
        for (int i = 0; i < 16; i++) {
            rows.put(UUID.randomUUID(), new CreatureMemory.Row(0.5, -0.5, Instant.parse("2026-12-24T12:00:00.123Z")));
        }
        return new CreatureMemory(rows);
    }

    private static String memory() {
        return "\"level\":12,\"memory\":"
                + CreatureSave.read("", (message, error) -> {})
                        .with(12, rows())
                        .text()
                        .replaceAll("^.*\"memory\":", "")
                        .replaceAll("\\}$", "")
                + ",";
    }
}
