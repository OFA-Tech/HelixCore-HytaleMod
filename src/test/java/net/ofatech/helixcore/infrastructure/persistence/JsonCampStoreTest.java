package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Growth;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonCampStoreTest {

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();

    private JsonCampStore store() {
        return new JsonCampStore(
                file -> saves.file(file, JsonCampStore.FORMAT), folder, (message, error) -> {}, Clock.systemUTC());
    }

    private static Camp camp() {
        BlockSpot spot = new BlockSpot("default", 1, 64, 2);
        var member = new Member(UUID.randomUUID(), "chief", Duration.ofHours(1), Duration.ofHours(2), 1.5);
        var cell = new Felling.Cell(spot, "Wood_Oak_Trunk", Map.of("wood", 1), true);
        var debt = new Felling(spot, "Plant_Sapling_Oak", List.of(cell), Duration.ofSeconds(3), true, true);
        var planted = new Felling(spot, null, List.of(cell), Duration.ZERO, false, false);
        Camp founded = Camp.founded(UUID.randomUUID(), "trork", "trork", spot);
        // As it comes back from its file, so that a round trip can be compared.
        return new Camp(
                        founded.id(),
                        "trork",
                        "trork",
                        spot,
                        Camp.State.STOPPED,
                        List.of(member),
                        Map.of("wood", 7),
                        List.of(debt),
                        List.of(planted),
                        List.of(new Plant(spot, "Plant_Grass_Lush")),
                        List.of(new Hut(1, 3, 1, 0, true)),
                        List.of(new Plant(spot, "Plant_Sapling_Oak")),
                        List.of(spot),
                        1,
                        Duration.ofHours(5),
                        new Camp.Work(Duration.ofMinutes(7), Duration.ofMinutes(20), List.of(spot)))
                .restarted();
    }

    // A camp with a full creature group and many player placements. The design's budget is 1 s; the limit here is ten
    // times that, so a busy machine does not fail it.
    @ParameterizedTest
    @ValueSource(ints = {30, 1000})
    void loadingManyCampFilesStaysWellUnderTheLimit(int count) {
        List<Member> members = IntStream.range(0, 32)
                .mapToObj(i -> new Member(UUID.randomUUID(), "worker", Duration.ZERO, Duration.ZERO, 0))
                .toList();
        List<BlockSpot> placed = IntStream.range(0, 256)
                .mapToObj(i -> new BlockSpot("default", i, 64, 0))
                .toList();
        JsonCampStore store = store();
        store.load();
        Camp like = camp();
        for (int i = 0; i < count; i++) {
            assertThat(store.save(new Camp(
                            UUID.randomUUID(),
                            like.kind(),
                            like.race(),
                            like.centre(),
                            like.state(),
                            members,
                            like.store(),
                            like.debts(),
                            like.recent(),
                            like.plants(),
                            like.huts(),
                            like.cleared(),
                            placed,
                            like.lost(),
                            like.rest(),
                            like.work())))
                    .isTrue();
        }
        saves.restart();

        long start = System.nanoTime();
        List<Camp> loaded = store().load();
        Duration took = Duration.ofNanos(System.nanoTime() - start);

        System.out.println("loaded " + count + " camp files in " + took.toMillis() + " ms");
        assertThat(loaded).hasSize(count);
        assertThat(took).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void aCampComesBackWhole() {
        Camp camp = camp();
        JsonCampStore store = store();
        store.load();
        assertThat(store.save(camp)).isTrue();
        saves.restart();

        assertThat(store().load()).containsExactly(camp);
    }

    @Test
    void aGrownCampComesBackWholeAndAnOlderFileLoadsAsNotGrown() throws IOException {
        Camp camp = camp();
        Camp grown = camp.grown(new Growth(true, Duration.ofMinutes(3), List.of(camp.centre()), UUID.randomUUID()));
        JsonCampStore store = store();
        store.load();
        store.save(grown);
        saves.restart();
        assertThat(store().load()).containsExactly(grown);

        saves.restart();
        try (var files = Files.walk(folder)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String text = Files.readString(file);
                int from = text.indexOf("\"growth\"");
                if (from >= 0) {
                    Files.writeString(
                            file,
                            text.replace("\"growth\"", "\"unused\"").replaceFirst("(\"version\"\\s*:\\s*)3", "$11"));
                }
            }
        }
        assertThat(store().load()).singleElement().extracting(Camp::growth).isEqualTo(Growth.NONE);
    }

    // camps-format-2.json was written by the code before camps could be befriended, with every field filled.
    @Test
    void aFormatTwoFileLoadsWholeAndNotBefriended() throws IOException {
        UUID id = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
        try (var fixture = getClass().getResourceAsStream("/camps-format-2.json")) {
            Files.copy(fixture, folder.resolve(id + ".json"));
        }

        Camp camp = store().load().getFirst();

        assertThat(camp.tie()).isNull();
        assertThat(camp.id()).isEqualTo(id);
        assertThat(camp.members()).singleElement().extracting(Member::merit).isEqualTo(1.5);
        assertThat(camp.store()).containsEntry("wood", 7);
        assertThat(camp.debts()).hasSize(2);
        assertThat(camp.plants()).hasSize(1);
        assertThat(camp.huts()).containsExactly(new Hut(1, 3, 1, 0, true, "demo:hut", "Wood_Old"));
        assertThat(camp.cleared()).hasSize(1);
        assertThat(camp.placed()).hasSize(1);
        assertThat(camp.lost()).isEqualTo(1);
        assertThat(camp.rest()).isEqualTo(Duration.ofHours(5));
        assertThat(camp.work().banked()).isEqualTo(Duration.ofMinutes(20));
        assertThat(camp.growth().knowledge()).isEqualTo(2.5);
    }

    // camps-format-3.json was written by the code before towns, with every field filled.
    @Test
    void aFormatThreeFileLoadsWholeAndIsNoTown() throws IOException {
        UUID id = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
        try (var fixture = getClass().getResourceAsStream("/camps-format-3.json")) {
            Files.copy(fixture, folder.resolve(id + ".json"));
        }

        Camp camp = store().load().getFirst();

        assertThat(camp.growth().village()).isTrue();
        assertThat(camp.growth().town()).isFalse();
        assertThat(camp.growth().knowledge()).isEqualTo(2.5);
        assertThat(camp.tie().group()).isEqualTo("group");
    }

    @Test
    void aTownIsStillOneAfterItIsReadAgain() {
        Camp camp = camp();
        JsonCampStore store = store();
        store.load();
        assertThat(store.save(camp.grown(camp.growth().toTown()))).isTrue();

        assertThat(store().load().getFirst().growth().town()).isTrue();
    }

    @Test
    void theTieIsSavedAndKeptAndCanBeAskedForByCamp() {
        Camp camp = camp();
        Camp tied = camp.tied(new Camp.Tie("group", UUID.randomUUID(), 1234));
        JsonCampStore store = store();
        store.load();
        assertThat(store.tiedTo(camp.id())).isEmpty();
        assertThat(store.save(tied)).isTrue();
        assertThat(store.tiedTo(camp.id())).contains("group");
        // An older HelixCore must see that this file is newer than it knows.
        assertThat(folder.resolve(camp.id() + ".json")).content().contains("\"saveVersion\": 4");
        saves.restart();

        JsonCampStore again = store();
        assertThat(again.load()).containsExactly(tied);
        assertThat(again.tiedTo(camp.id())).contains("group");
        again.keep(tied.tied(null));
        assertThat(again.tiedTo(camp.id())).isEmpty();
        again.keep(tied);
        assertThat(again.tiedTo(camp.id())).contains("group");
        assertThat(again.save(tied.tied(null))).isTrue();
        assertThat(again.tiedTo(camp.id())).isEmpty();
        again.save(tied);
        assertThat(again.delete(camp.id())).isTrue();
        assertThat(again.tiedTo(camp.id())).isEmpty();
    }

    @Test
    void everyCopyOfACampKeepsItsTie() {
        Camp.Tie tie = new Camp.Tie("group", UUID.randomUUID(), 1234);
        Camp camp = camp().tied(tie);
        BlockSpot spot = new BlockSpot("default", 9, 64, 9);

        assertThat(List.of(
                        camp.in(Camp.State.RUNNING),
                        camp.stored(Map.of()),
                        camp.owing(List.of(), List.of()),
                        camp.settled(List.of(), List.of()),
                        camp.housed(List.of(), 0, Duration.ZERO),
                        camp.clearing(List.of()),
                        camp.noted(spot),
                        camp.working(Camp.Work.NONE),
                        camp.grown(Growth.NONE),
                        camp.with(Map.of("wood", 1)),
                        camp.restarted(),
                        camp.aged(Duration.ofMinutes(1))))
                .allSatisfy(copy -> assertThat(copy.tie()).isEqualTo(tie));
    }

    @Test
    void aDamagedOrNewerFileIsLeftAloneAndTheOthersLoad() throws IOException {
        Camp good = camp();
        UUID damaged = UUID.randomUUID();
        UUID newer = UUID.randomUUID();
        JsonCampStore store = store();
        store.load();
        store.save(good);
        Files.writeString(folder.resolve(damaged + ".json"), "{\"id\":");
        saves.file(
                        folder.resolve(newer + ".json"),
                        SaveFormat.version(4)
                                .upgrade(1, old -> old)
                                .upgrade(2, old -> old)
                                .upgrade(3, old -> old))
                .write("{\"id\":\"" + newer + "\"}");
        saves.restart();

        JsonCampStore again = store();
        assertThat(again.load()).containsExactly(good);
        for (UUID id : List.of(damaged, newer)) {
            Camp other = Camp.founded(id, "trork", "trork", good.centre());
            assertThat(again.save(other)).as("save over " + id).isFalse();
            assertThat(again.delete(id)).as("delete " + id).isFalse();
        }
        assertThat(Files.readString(folder.resolve(newer + ".json"))).doesNotContain("trork");
    }

    @Test
    void aKeptCampIsHeldWithoutAWriteAndADeletedOneStaysGone() {
        Camp camp = camp();
        JsonCampStore store = store();
        store.save(camp);
        Camp more = camp.stored(Map.of("wood", 9));
        store.keep(more);
        assertThat(store.load()).containsExactly(more);
        saves.restart();
        assertThat(store().load()).containsExactly(camp);

        store.delete(camp.id());
        store.keep(more);
        assertThat(store.load()).isEmpty();
    }

    @Test
    void aRemovedCampsFileGoes() {
        Camp camp = camp();
        JsonCampStore store = store();
        store.load();
        store.save(camp);

        assertThat(store.delete(camp.id())).isTrue();
        saves.restart();
        assertThat(store().load()).isEmpty();
    }

    @Test
    void theCampsAreReadFromDiskOnceAndThenFollowSavesAndDeletes() throws IOException {
        Camp first = camp();
        Camp second = camp();
        JsonCampStore before = store();
        before.save(first);
        before.save(second);
        Files.writeString(folder.resolve(UUID.randomUUID() + ".json"), "{\"id\":");
        saves.restart();
        var reads = new AtomicInteger();
        var store = new JsonCampStore(
                file -> counting(saves.file(file, JsonCampStore.FORMAT), reads),
                folder,
                (message, error) -> {},
                Clock.systemUTC());

        for (int tick = 0; tick < 100; tick++) {
            assertThat(store.load()).containsExactlyInAnyOrder(first, second);
        }
        assertThat(reads).hasValue(3);

        Camp third = camp();
        Camp changed = first.in(Camp.State.RUNNING);
        assertThat(store.save(third)).isTrue();
        assertThat(store.save(changed)).isTrue();
        assertThat(store.delete(second.id())).isTrue();
        assertThat(store.load()).containsExactlyInAnyOrder(changed, third);
        // The new camp's file was never read.
        assertThat(reads).hasValue(3);
    }

    @Test
    void aDamagedFileIsNotWrittenOverByASaveThatComesBeforeTheFirstLoad() throws IOException {
        UUID id = UUID.randomUUID();
        Files.writeString(folder.resolve(id + ".json"), "{\"id\":");

        JsonCampStore store = store();
        assertThat(store.save(Camp.founded(id, "trork", "trork", camp().centre())))
                .isFalse();
        assertThat(store.delete(id)).isFalse();
    }

    @Test
    void aFolderThatCannotBeListedIsTriedAgainNowAndThenAndReportedOnce() {
        Camp camp = camp();
        JsonCampStore written = store();
        written.save(camp);
        saves.restart();
        var now = new AtomicReference<>(Instant.parse("2026-12-26T00:00:00Z"));
        var failing = new AtomicBoolean(true);
        var listings = new AtomicInteger();
        List<String> reported = new ArrayList<>();
        var store = new JsonCampStore(
                file -> saves.file(file, JsonCampStore.FORMAT),
                folder,
                (message, error) -> reported.add(message),
                now::get,
                path -> {
                    listings.incrementAndGet();
                    if (failing.get()) {
                        throw new IOException("no");
                    }
                    return Files.list(path);
                });

        for (int tick = 0; tick < 100; tick++) {
            assertThat(store.load()).isEmpty();
        }
        assertThat(store.save(camp)).isFalse();
        assertThat(store.readable()).isFalse();
        assertThat(listings).hasValue(1);

        now.set(now.get().plus(JsonCampStore.LIST_AGAIN));
        store.load();
        assertThat(listings).hasValue(2);
        assertThat(reported).hasSize(1);

        failing.set(false);
        now.set(now.get().plus(JsonCampStore.LIST_AGAIN));
        assertThat(store.load()).containsExactly(camp);
        assertThat(store.readable()).isTrue();
    }

    @Test
    void aSaveThatKeepsFailingIsReportedOnceUntilOneWorks() throws IOException {
        List<String> reported = new ArrayList<>();
        var store = new JsonCampStore(
                file -> saves.file(file, JsonCampStore.FORMAT),
                folder,
                (message, error) -> reported.add(message),
                Clock.systemUTC());
        Camp camp = camp();
        Camp other = camp();
        store.load();
        Path blocked = folder.resolve(camp.id() + ".json");
        Files.createDirectories(blocked.resolve("in the way"));

        for (int i = 0; i < 3; i++) {
            assertThat(store.save(camp)).isFalse();
        }
        assertThat(reported).hasSize(1);

        assertThat(store.save(other)).isTrue();
        assertThat(store.save(camp)).isFalse();
        assertThat(reported).hasSize(1);

        Files.delete(blocked.resolve("in the way"));
        assertThat(store.delete(camp.id())).isTrue();
        Path again = folder.resolve(other.id() + ".json");
        Files.delete(again);
        Files.createDirectories(again.resolve("in the way"));
        assertThat(store.save(other)).isFalse();
        assertThat(reported).hasSize(2);
    }

    private static Save counting(Save save, AtomicInteger reads) {
        return (Save) Proxy.newProxyInstance(
                Save.class.getClassLoader(), new Class<?>[] {Save.class}, (proxy, method, args) -> {
                    if (method.getName().equals("read")) {
                        reads.incrementAndGet();
                    }
                    return method.invoke(save, args);
                });
    }

    @Test
    void savingOrKeepingACampDoesNotMoveItInTheList() {
        JsonCampStore store = store();
        store.load();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Camp camp = camp();
            ids.add(camp.id());
            assertThat(store.save(camp)).isTrue();
        }
        store.save(store.load().get(3));
        store.keep(store.load().get(7).stored(Map.of("wood", 1)));

        assertThat(store.load()).extracting(Camp::id).containsExactlyElementsOf(ids);
    }
}
