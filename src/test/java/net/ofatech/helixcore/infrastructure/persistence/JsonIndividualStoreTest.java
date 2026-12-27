package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.ports.IndividualStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonIndividualStoreTest {

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();

    private JsonIndividualStore store() {
        return new JsonIndividualStore(
                file -> saves.file(file, JsonIndividualStore.FORMAT), folder, (message, error) -> {});
    }

    @Test
    void aFolderThatCannotBeListedIsSaidToBeNotWhole() {
        var failing = new java.util.concurrent.atomic.AtomicBoolean(true);
        var store = new JsonIndividualStore(
                file -> saves.file(file, JsonIndividualStore.FORMAT), folder, (message, error) -> {}, path -> {
                    if (failing.get()) {
                        throw new IOException("no");
                    }
                    return Files.list(path);
                });

        store.load();
        assertThat(store.whole()).isFalse();

        failing.set(false);
        store.load();
        assertThat(store.whole()).isTrue();
    }

    @Test
    void aListingThatFailsHalfwayKeepsWhatItSawAndIsNotWhole() {
        Individual seen = some("Rex");
        assertThat(store().save(seen)).isTrue();
        var store = new JsonIndividualStore(
                file -> saves.file(file, JsonIndividualStore.FORMAT),
                folder,
                (message, error) -> {},
                path -> java.util.stream.Stream.of(file(seen), folder).peek(found -> {
                    if (found.equals(folder)) {
                        throw new java.io.UncheckedIOException(new IOException("no"));
                    }
                }));

        assertThat(org.junit.jupiter.api.Assertions.assertDoesNotThrow(store::load))
                .containsExactly(seen);
        assertThat(store.whole()).isFalse();
    }

    private static Individual some(String name) {
        return new Individual(UUID.randomUUID(), UUID.randomUUID(), "wolf", name, null);
    }

    @Test
    void anAdoptedCreaturesRecordKeepsWhereItsLevelCameFrom() {
        var lived = new Individual.Lived(55, CreatureMemory.EMPTY, true);
        var pet = Individual.adopted(UUID.randomUUID(), UUID.randomUUID(), "Boar", lived, null, "den");
        assertThat(store().save(pet)).isTrue();

        saves.restart();
        assertThat(store().load()).containsExactly(pet);
    }

    private Path file(Individual individual) {
        return folder.resolve(individual.id() + ".json");
    }

    // Every part a record of format 4 can have, spread over the three kinds of record.
    private static List<Individual> formatFour() {
        UUID player = new UUID(0, 1);
        var lived = new Individual.Lived(
                3,
                new CreatureMemory(Map.of(
                        new UUID(0, 9), new CreatureMemory.Row(0.5, -0.25, Instant.parse("2026-12-25T10:00:00Z")))));
        Individual summon = new Individual(new UUID(1, 1), player, "wolf", "Rex", new UUID(2, 1), lived);
        Individual dead = Individual.adopted(new UUID(1, 2), player, "Boar", lived, new UUID(2, 2), "default")
                .named("Bo")
                .died(Instant.parse("2026-12-25T11:00:00Z"));
        Individual held = Individual.adopted(new UUID(1, 3), null, "Wolf_Black", lived, null, "default")
                .heldBy("g1", player)
                .tied(List.of(
                        new Individual.Tie("parent", new UUID(1, 2), null),
                        new Individual.Tie("mymod:rider", null, player)))
                .noting(Map.of("mymod:saddle", "red"))
                .revived(new UUID(2, 3))
                .at(new UUID(2, 3), "default");
        return List.of(summon, dead, held);
    }

    @Test
    void theFilesWrittenByFormatFourAreReadSavedAndReadAgainWithNothingLost() throws IOException {
        for (Individual one : formatFour()) {
            String name = one.id() + ".json";
            Files.copy(Path.of("src/test/resources/individuals-format-4", name), folder.resolve(name));
        }
        JsonIndividualStore store = store();

        List<Individual> read = store.load();
        assertThat(read).containsExactlyInAnyOrderElementsOf(formatFour());
        read.forEach(one -> assertThat(store.save(one)).isTrue());
        saves.restart();
        assertThat(store().load()).containsExactlyInAnyOrderElementsOf(formatFour());
    }

    private static List<Individual> formatFive() {
        List<Individual> all = new java.util.ArrayList<>(formatFour());
        all.add(Individual.settled(new UUID(1, 4), new UUID(3, 1), "Trork_Unarmed", "default"));
        return all;
    }

    @Test
    void theFilesWrittenByFormatFiveAreSavedAsSixWithNothingLost() throws IOException {
        for (Individual one : formatFive()) {
            String name = one.id() + ".json";
            Files.copy(Path.of("src/test/resources/individuals-format-5", name), folder.resolve(name));
        }
        JsonIndividualStore store = store();

        List<Individual> read = store.load();
        assertThat(read).containsExactlyInAnyOrderElementsOf(formatFive());
        read.forEach(one -> assertThat(store.save(one)).isTrue());
        saves.restart();
        for (Individual one : formatFive()) {
            assertThat(Files.readString(file(one))).contains("\"saveVersion\": 6");
        }
        assertThat(store().load()).containsExactlyInAnyOrderElementsOf(formatFive());
    }

    @Test
    void aCreaturesKindComesBack() {
        Individual dragon = Individual.adopted(UUID.randomUUID(), UUID.randomUUID(), "Boar", null, null, "default")
                .of("mymod:dragon");
        JsonIndividualStore store = store();
        store.load();
        assertThat(store.save(dragon)).isTrue();
        saves.restart();

        assertThat(store().load()).containsExactly(dragon);
    }

    @Test
    void aCampsMemberComesBackWithItsCamp() {
        Individual member = Individual.settled(UUID.randomUUID(), UUID.randomUUID(), "Trork_Unarmed", "default");
        JsonIndividualStore store = store();
        store.load();
        assertThat(store.save(member)).isTrue();
        saves.restart();

        assertThat(store().load()).containsExactly(member);
    }

    @Test
    void levelAndMemoryComeBackAndAFileOfTheFirstVersionHasNone() throws IOException {
        var memory = new CreatureMemory(
                Map.of(UUID.randomUUID(), new CreatureMemory.Row(0.5, -0.25, Instant.parse("2026-12-25T10:00:00Z"))));
        Individual kept = some("Rex").living(new Individual.Lived(3, memory));
        Individual old = some("Bo");
        JsonIndividualStore store = store();
        store.load();
        store.save(kept);
        saves.file(file(old), SaveFormat.version(1))
                .write("{\"id\":\"" + old.id() + "\",\"owner\":\"" + old.owner()
                        + "\",\"summonId\":\"wolf\",\"name\":\"Bo\"}");
        saves.restart();

        assertThat(store().load()).containsExactlyInAnyOrder(kept, old);
    }

    @Test
    void anAdoptedCreatureComesBackWithItsRoleWorldAndDeathAndMayHaveNoOwner() {
        Individual wild = Individual.adopted(
                UUID.randomUUID(),
                null,
                "Wolf_Black",
                new Individual.Lived(2, CreatureMemory.EMPTY),
                UUID.randomUUID(),
                "default");
        Individual dead = Individual.adopted(UUID.randomUUID(), UUID.randomUUID(), "Boar", null, null, "default")
                .died(Instant.parse("2026-12-25T10:00:00Z"));
        JsonIndividualStore store = store();
        store.load();
        assertThat(store.save(wild)).isTrue();
        assertThat(store.save(dead)).isTrue();
        saves.restart();

        assertThat(store().load()).containsExactlyInAnyOrder(wild, dead);
    }

    @Test
    void aGroupsCreatureComesBackWithItsHeirTiesAndFieldsAndAFileOfTheSecondVersionHasNone() throws IOException {
        Individual held = Individual.adopted(UUID.randomUUID(), UUID.randomUUID(), "Boar", null, null, "default")
                .heldBy("g1", UUID.randomUUID())
                .tied(List.of(
                        new Individual.Tie("parent", UUID.randomUUID(), null),
                        new Individual.Tie("mymod:rider", null, UUID.randomUUID())))
                .noting(Map.of("mymod:saddle", "red"))
                .revived(UUID.randomUUID());
        Individual old = some("Bo");
        JsonIndividualStore store = store();
        store.load();
        assertThat(store.save(held)).isTrue();
        saves.file(file(old), SaveFormat.version(2).upgrade(1, data -> data))
                .write("{\"id\":\"" + old.id() + "\",\"owner\":\"" + old.owner()
                        + "\",\"summonId\":\"wolf\",\"name\":\"Bo\"}");
        saves.restart();

        assertThat(held.owner()).isNull();
        assertThat(Files.readString(file(held)).replace(" ", "")).contains("\"saveVersion\":6");
        assertThat(store().load()).containsExactlyInAnyOrder(held, old);
    }

    @Test
    void aDamagedRecordOfAGroupsCreatureIsNobodysOwn() throws IOException {
        Individual held = Individual.adopted(UUID.randomUUID(), null, "Boar", null, null, "default")
                .heldBy("g1", UUID.randomUUID());
        store().save(held);
        Files.writeString(file(held), "{\"group\":\"g1\",\"heir\":\"" + held.heir() + "\",\"role\":\"Boar\",");
        saves.restart();
        JsonIndividualStore store = store();
        store.load();

        assertThat(store.broken().get(held.id())).isEqualTo(new IndividualStore.Owner(null, null, "Boar"));
    }

    @Test
    void aDamagedAdoptedRecordSaysItsRole() throws IOException {
        Individual wild = Individual.adopted(UUID.randomUUID(), UUID.randomUUID(), "Boar", null, null, "default");
        store().save(wild);
        Files.writeString(file(wild), "{\"owner\":\"" + wild.owner() + "\",\"role\":\"Boar\",");
        saves.restart();
        JsonIndividualStore store = store();
        store.load();

        assertThat(store.broken().get(wild.id())).isEqualTo(new IndividualStore.Owner(wild.owner(), null, "Boar"));
    }

    @Test
    void whatIsSavedComesBackAfterARestartAndADeletedOneDoesNot() {
        Individual kept = some("Rex");
        Individual gone = some(null);
        JsonIndividualStore store = store();
        store.load();
        assertThat(store.save(kept)).isTrue();
        assertThat(store.save(gone)).isTrue();
        assertThat(store.delete(gone.id())).isTrue();
        saves.restart();

        assertThat(store().load()).containsExactly(kept);
    }

    @Test
    void aDamagedOrNewerFileIsCountedOnEveryStartAndDoesNotStopTheOthers() throws IOException {
        Individual good = some("Rex");
        Individual damaged = some("Bo");
        Individual newer = some("Cy");
        store().save(good);
        Files.writeString(file(damaged), "not json at all");
        Files.writeString(file(newer), "{\"version\":99,\"data\":{}}");

        for (int start = 0; start < 2; start++) {
            saves.restart();
            JsonIndividualStore store = store();
            assertThat(store.load()).containsExactly(good);
            assertThat(store.broken()).containsOnlyKeys(damaged.id(), newer.id());
        }
    }

    @Test
    void anEntryThatIsNotARecordIsBrokenAndLeftAsItIs() throws IOException {
        Individual other = some("Rex");
        saves.file(file(other), JsonIndividualStore.FORMAT).write("{\"id\":null}");
        String before = Files.readString(file(other));

        JsonIndividualStore store = store();

        assertThat(store.load()).isEmpty();
        assertThat(store.broken()).containsOnlyKeys(other.id());
        assertThat(Files.readString(file(other))).isEqualTo(before);
    }

    @Test
    void copiesLyingBesideAHealthyFileDoNotHideIt() throws IOException {
        Individual good = some("Rex");
        store().save(good);
        for (String end : new String[] {".v1", ".tmp", ".bak", ".broken-17"}) {
            Files.writeString(folder.resolve(file(good).getFileName() + end), "old");
        }

        JsonIndividualStore store = store();

        assertThat(store.load()).containsExactly(good);
        assertThat(store.broken()).isEmpty();
    }

    @Test
    void onlyAFileThatWasMovedAsideStandsForAMissingOne() throws IOException {
        Individual moved = some("Rex");
        Individual leftovers = some("Bo");
        Files.writeString(folder.resolve(file(moved).getFileName() + ".broken-17"), "old");
        Files.writeString(folder.resolve(file(leftovers).getFileName() + ".tmp"), "half");
        Files.writeString(folder.resolve(file(leftovers).getFileName() + ".bak"), "old");

        JsonIndividualStore store = store();

        assertThat(store.load()).isEmpty();
        assertThat(store.broken()).containsOnlyKeys(moved.id());
    }

    @Test
    void aDamagedRecordSaysWhoseItIsWhenThatCanStillBeRead() throws IOException {
        Individual newer = some("Rex");
        Individual lost = some("Bo");
        Files.writeString(
                file(newer), "{\"version\":99,\"data\":{\"owner\":\"" + newer.owner() + "\",\"summonId\":\"wolf\"}}");
        Files.writeString(file(lost), "not json at all");

        JsonIndividualStore store = store();
        store.load();

        assertThat(store.broken())
                .containsEntry(newer.id(), new IndividualStore.Owner(newer.owner(), "wolf"))
                .containsEntry(lost.id(), new IndividualStore.Owner(null, null));
    }

    @Test
    void aDamagedRecordIsNeitherSavedOverNorDeleted() throws IOException {
        Individual damaged = some("Rex");
        Files.writeString(file(damaged), "not json at all");
        JsonIndividualStore store = store();
        store.load();

        assertThat(store.save(damaged)).isFalse();
        assertThat(store.delete(damaged.id())).isFalse();
        assertThat(Files.readString(file(damaged))).isEqualTo("not json at all");
    }
}
