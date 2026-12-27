package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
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
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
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
    void theFilesWrittenByFormatFiveAreSavedAsSevenWithNothingLost() throws IOException {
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
            assertThat(Files.readString(file(one))).contains("\"saveVersion\": 7");
        }
        assertThat(store().load()).containsExactlyInAnyOrderElementsOf(formatFive());
    }

    private static List<Individual> formatSix() {
        UUID player = new UUID(0, 1);
        var lived = new Individual.Lived(
                3,
                new CreatureMemory(Map.of(
                        new UUID(0, 9), new CreatureMemory.Row(0.5, -0.25, Instant.parse("2026-12-25T10:00:00Z")))));
        Individual adopted = Individual.adopted(new UUID(1, 1), player, "Boar", lived, new UUID(2, 1), "default")
                .named("Rex");
        Individual held = Individual.adopted(new UUID(1, 2), null, "Wolf_Black", lived, null, "default")
                .heldBy("g1", player);
        Individual member = Individual.settled(new UUID(1, 3), new UUID(3, 1), "Trork_Unarmed", "default");
        Individual kind = Individual.adopted(new UUID(1, 4), player, "Boar", null, null, "default")
                .of("mymod:dragon");
        Individual revived = Individual.adopted(new UUID(1, 5), player, "Boar", lived, new UUID(2, 5), "default")
                .died(Instant.parse("2026-12-25T11:00:00Z"))
                .revived(new UUID(2, 6));
        return List.of(adopted, held, member, kind, revived);
    }

    @Test
    void theFilesWrittenByFormatSixLoadWithNoGearAndAreSavedAsSeven() throws IOException {
        for (Individual one : formatSix()) {
            String name = one.id() + ".json";
            Files.copy(Path.of("src/test/resources/individuals-format-6", name), folder.resolve(name));
        }
        JsonIndividualStore store = store();

        List<Individual> read = store.load();
        assertThat(read).containsExactlyInAnyOrderElementsOf(formatSix());
        assertThat(read).allSatisfy(one -> assertThat(one.gear()).isEmpty());
        read.forEach(one -> assertThat(store.save(one)).isTrue());
        saves.restart();
        for (Individual one : formatSix()) {
            assertThat(Files.readString(file(one))).contains("\"saveVersion\": 7");
        }
        assertThat(store().load()).containsExactlyInAnyOrderElementsOf(formatSix());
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
        assertThat(Files.readString(file(held)).replace(" ", "")).contains("\"saveVersion\":7");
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

    private static final String ITEM = """
            {"itemId":"removed:amulet","data":"{\\\"durability\\\":3,\\\"mod\\\":{\\\"key\\\":\\\"雪\\\"}}"}
            """.strip();

    private void fixture(Individual one, int version, String extra) throws IOException {
        Files.writeString(file(one), """
                {"saveVersion":%d,"data":{"id":"%s","owner":"%s","role":"Wolf_Black","name":"Rex","body":"%s",%s}}
                """.formatted(version, one.id(), one.owner(), one.body(), extra));
    }

    private static Individual wolf() {
        return Individual.adopted(UUID.randomUUID(), UUID.randomUUID(), "Wolf_Black", null, UUID.randomUUID(), null)
                .named("Rex");
    }

    private JsonObject data(Individual one) throws IOException {
        return JsonParser.parseString(Files.readString(file(one)))
                .getAsJsonObject()
                .getAsJsonObject("data");
    }

    @Test
    void threeWholeItemsIncludingMissingModsAndIdenticalStacksSurviveChangeAndRestart() throws IOException {
        Individual one = wolf();
        String gear = "[" + ITEM + "," + ITEM + "," + ITEM + "]";
        fixture(one, 7, "\"gear\":" + gear);
        var store = store();
        assertThat(store.load()).hasSize(1);
        assertThat(store.save(store.load().getFirst().named("Bo"))).isTrue();
        saves.restart();

        assertThat(store().load()).extracting(Individual::name).containsExactly("Bo");
        assertThat(data(one).get("gear")).isEqualTo(JsonParser.parseString(gear));
    }

    @Test
    void endingWritesTheWaitingListInPlaceAndNeitherRetryNorAStaleWriterCanBringItBack() throws IOException {
        Individual one = wolf();
        fixture(one, 7, "\"gear\":[" + ITEM + "]");
        var store = store();
        assertThat(store.load()).hasSize(1);
        Individual live = store.load().getFirst();
        assertThat(store.delete(one.id())).isTrue();
        assertThat(file(one)).exists();
        assertThat(data(one).get("ended")).isEqualTo(new JsonPrimitive(true));
        assertThat(data(one).get("gear")).isEqualTo(JsonParser.parseString("[" + ITEM + "]"));
        assertThat(data(one).get("owner").getAsString()).isEqualTo(one.owner().toString());
        String waiting = Files.readString(file(one));
        saves.restart();

        var restarted = store();
        assertThat(restarted.load()).isEmpty();
        assertThat(restarted.broken()).isEmpty();
        assertThat(restarted.save(live)).isFalse();
        assertThat(restarted.delete(one.id())).isTrue();
        assertThat(Files.readString(file(one))).isEqualTo(waiting);
    }

    @Test
    void failedEndLeavesLastGoodRecordAndGearLiveAfterRestart() throws IOException {
        Individual one = wolf();
        fixture(one, 7, "\"gear\":[" + ITEM + "]");
        String before = Files.readString(file(one));
        var store = store();
        assertThat(store.load()).hasSize(1);
        Path temporary = Files.createDirectory(folder.resolve(one.id() + ".json.tmp"));
        assertThat(store.delete(one.id())).isFalse();
        assertThat(Files.readString(file(one))).isEqualTo(before);
        saves.restart();
        var restarted = store();
        assertThat(restarted.load()).hasSize(1);
        Files.delete(temporary);
        assertThat(restarted.delete(one.id())).isTrue();
        assertThat(data(one).get("gear")).isEqualTo(JsonParser.parseString("[" + ITEM + "]"));
    }

    @Test
    void deathAndRevivalKeepGearInTheLivingRecord() throws IOException {
        Individual one = wolf();
        fixture(one, 7, "\"gear\":[" + ITEM + "]");
        var store = store();
        assertThat(store.load()).hasSize(1);
        Instant death = Instant.parse("2026-12-25T11:00:00Z");
        assertThat(store.save(store.load().getFirst().died(death))).isTrue();
        saves.restart();
        var restarted = store();
        assertThat(restarted.load()).extracting(Individual::diedAt).containsExactly(death);
        assertThat(restarted.save(restarted.load().getFirst().revived(UUID.randomUUID())))
                .isTrue();
        saves.restart();

        assertThat(store().load()).extracting(Individual::revivals).containsExactly(1);
        assertThat(data(one).get("gear")).isEqualTo(JsonParser.parseString("[" + ITEM + "]"));
    }

    @Test
    void badGearAndNewerRecordsAreNeitherWrittenOverNorDeleted() throws IOException {
        String tooMany = "\"gear\":[" + String.join(",", java.util.Collections.nCopies(4, ITEM)) + "]";
        for (String extra : List.of(tooMany, "\"gear\":[{\"itemId\":\"mod:item\"}]", "\"gear\":[{\"data\":\"{}\"}]")) {
            Individual one = wolf();
            fixture(one, 7, extra);
            assertProtected(one);
        }
        Individual newer = wolf();
        fixture(newer, 8, "\"gear\":[" + ITEM + "]");
        assertProtected(newer);
    }

    private void assertProtected(Individual one) throws IOException {
        String before = Files.readString(file(one));
        saves.restart();
        var store = store();
        assertThat(store.load()).extracting(Individual::id).doesNotContain(one.id());
        assertThat(store.broken()).containsKey(one.id());
        assertThat(store.save(one)).isFalse();
        assertThat(store.delete(one.id())).isFalse();
        try (var files = Files.list(folder)) {
            assertThat(files.filter(file ->
                            file.getFileName().toString().startsWith(one.id().toString())))
                    .anySatisfy(file -> assertThat(Files.readString(file)).isEqualTo(before));
        }
    }

    @Test
    void aStoreThatHasNotLoadedStillKeepsTheGearWhenItEndsARecord() throws IOException {
        Individual one = wolf();
        fixture(one, 7, "\"gear\":[" + ITEM + "]");
        saves.restart();

        assertThat(store().delete(one.id())).isTrue();
        assertThat(data(one).get("ended")).isEqualTo(new JsonPrimitive(true));
        saves.restart();
        assertThat(store().delete(one.id())).isTrue();
        assertThat(data(one).get("gear")).isEqualTo(JsonParser.parseString("[" + ITEM + "]"));
    }

    @Test
    void anOrdinarySaveKeepsTheGearMoveReceipt() throws IOException {
        Individual one = wolf();
        fixture(one, 7, "\"gearMoves\":[42]");
        saves.restart();
        var store = store();
        Individual loaded = store.load().getFirst();

        assertThat(store.save(loaded)).isTrue();
        assertThat(data(one).get("gearMoves").toString()).isEqualTo("[42]");
    }

    @Test
    void aSaveOfAnOlderCopyKeepsTheGearAGearMoveWrote() {
        Individual one = wolf();
        var store = store();
        assertThat(store.save(one)).isTrue();
        var item = new net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored("Gold", "{}");
        assertThat(store.moveGear(one.id(), 1, item, true)).isTrue();
        assertThat(store.save(one)).isTrue();

        assertThat(store.find(one.id()).orElseThrow().gear()).containsExactly(item);
    }

    @Test
    void aRecordThatCannotBeReadIsNotDeletedByAStoreThatHasNotLoaded() throws IOException {
        Individual one = wolf();
        Files.writeString(file(one), "{\"saveVersion\":7,\"data\":{\"gear\":");

        assertThat(store().delete(one.id())).isFalse();
    }

    @Test
    void olderHelixCoreCannotReadOrReplaceGear() throws IOException {
        Individual one = new Individual(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "wolf",
                "Rex",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                Map.of(),
                0,
                null,
                null,
                List.of(new Stored("removed:amulet", "{\"durability\":3}")));
        assertThat(store().save(one)).isTrue();
        String before = Files.readString(file(one));
        saves.restart();
        var older = saves.file(
                file(one),
                SaveFormat.version(6)
                        .upgrade(1, old -> old)
                        .upgrade(2, old -> old)
                        .upgrade(3, old -> old)
                        .upgrade(4, old -> old)
                        .upgrade(5, old -> old));
        assertThat(older.read()).isEmpty();
        assertThat(older.state()).isEqualTo(net.ofatech.controlcore.api.Save.State.NEWER);
        assertThat(older.write("{}").isFailure()).isTrue();
        assertThat(Files.readString(file(one))).isEqualTo(before);
    }
}
