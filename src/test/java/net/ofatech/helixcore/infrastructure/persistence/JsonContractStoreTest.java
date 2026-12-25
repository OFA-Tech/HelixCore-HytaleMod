package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonContractStoreTest {

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final List<String> problems = new ArrayList<>();
    private Path file;

    @BeforeEach
    void file() {
        file = folder.resolve("contracts.json");
    }

    private JsonContractStore open() {
        return new JsonContractStore(
                saves.file(file, JsonContractStore.FORMAT), file, (message, cause) -> problems.add(message));
    }

    private static Contract fighters(String id) {
        return new Contract(
                id,
                new Contract.Offer(
                        Contract.HIRED_FIGHTERS,
                        Side.DOER,
                        List.of(new Contract.Owed(Side.PAYER, Part.PAYMENT, "Gold", 10)),
                        "target",
                        3,
                        7),
                Map.of(
                        Side.PAYER, new Party("a", "Payers", new UUID(0, 1), true),
                        Side.DOER, new Party("b", "Doers", new UUID(0, 2), true)),
                Contract.State.SIGNED,
                100,
                200,
                List.of(new Contract.Held(5, Side.PAYER, Part.PAYMENT, new Stored("Gold", "{\"Wear\":1}"), 10)),
                2,
                Map.of(new UUID(0, 9), 300L),
                Set.of(Side.DOER),
                List.of(new Contract.Entry(100, "Doers offered it")));
    }

    @Test
    void everythingComesBackAsItWas() {
        SavedContracts all = new SavedContracts(List.of(fighters("one"), fighters("two")));

        assertThat(open().save(all)).isTrue();
        saves.restart();

        assertThat(open().load()).isEqualTo(all);
        assertThat(problems).isEmpty();
    }

    @Test
    void oneDamagedContractStaysInTheFileAndTheOthersLoad() throws IOException {
        open().save(new SavedContracts(List.of(fighters("one"), fighters("two"))));
        Files.writeString(file, Files.readString(file).replaceFirst("\"days\":\\s*7", "\"days\":700"));
        saves.restart();

        JsonContractStore store = open();
        SavedContracts loaded = store.load();
        assertThat(loaded.contracts()).containsExactly(fighters("two"));
        assertThat(problems).hasSize(1);

        store.save(loaded);
        assertThat(Files.readString(file)).contains("700").contains("\"one\"");
    }

    @Test
    void anEntryWithoutBothPartiesInFullIsSetAsideAndTheOthersStillEnd() throws IOException {
        Clock clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC);
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService groups = new GroupService(
                TestTables.fresh(), new MemoryGroupStore(), powers, (center, others, radius) -> Set.of(), clock);
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, Map.of()));
        PlayerId ana = PlayerId.of(new UUID(0, 1));
        PlayerId bo = PlayerId.of(new UUID(0, 2));
        groups.load(ana);
        groups.load(bo);
        Contract healthy = new Contract(
                "healthy",
                new Contract.Offer(Contract.NON_AGGRESSION, Side.PAYER, List.of(), "", 0, 7),
                Map.of(
                        Side.PAYER,
                                new Party(
                                        groups.create(ana, "clan", "Ana Clan")
                                                .value()
                                                .id(),
                                        "A",
                                        ana.value(),
                                        true),
                        Side.DOER,
                                new Party(
                                        groups.create(bo, "clan", "Bo Clan")
                                                .value()
                                                .id(),
                                        "B",
                                        bo.value(),
                                        true)),
                Contract.State.SIGNED,
                100,
                200,
                List.of(),
                0,
                Map.of(),
                Set.of(),
                List.of(new Contract.Entry(100, "offered")));
        open().save(new SavedContracts(List.of(healthy)));

        JsonObject all = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        JsonArray contracts = all.getAsJsonObject("data").getAsJsonArray("contracts");
        JsonObject good = contracts.get(0).getAsJsonObject();
        Map<String, Consumer<JsonObject>> faults = Map.of(
                "no-parties", bad -> bad.remove("parties"),
                "one-side", bad -> bad.getAsJsonObject("parties").remove("DOER"),
                "no-group", bad -> party(bad).remove("groupId"),
                "no-owner", bad -> party(bad).remove("owner"));
        faults.forEach((id, fault) -> {
            JsonObject bad = good.deepCopy();
            bad.addProperty("id", id);
            fault.accept(bad);
            contracts.add(bad);
        });
        Files.writeString(file, all.toString());
        saves.restart();

        JsonContractStore store = open();
        ContractService service = new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> false);
        service.tick();

        assertThat(service.all()).extracting(Contract::id).containsExactly("healthy");
        assertThat(service.all().getFirst().state()).isEqualTo(Contract.State.FULFILLED);
        assertThat(store.damaged()).isEqualTo(faults.size());
        assertThat(Files.readString(file)).contains(faults.keySet().toArray(String[]::new));
    }

    private static JsonObject party(JsonObject contract) {
        return contract.getAsJsonObject("parties").getAsJsonObject("DOER");
    }

    private static SavedContracts withItems() {
        Contract.Held stack = new Contract.Held(6, Side.PAYER, Part.PAYMENT, new Stored("Gold", "{}"), 10);
        ItemMove move = new ItemMove(
                7,
                ItemMove.Way.IN,
                new UUID(0, 1),
                "one",
                Side.PAYER,
                Part.PAYMENT,
                SavedContracts.ofGroup("a"),
                new Stored("Gold", "{}"),
                10,
                400);
        return new SavedContracts(
                List.of(fighters("one")),
                List.of(new SavedContracts.Listed(SavedContracts.ofGroup("a"), stack)),
                List.of(move),
                7);
    }

    @Test
    void listsAndUnfinishedMovesComeBackAsTheyWere() {
        assertThat(open().save(withItems())).isTrue();
        saves.restart();

        assertThat(open().load()).isEqualTo(withItems());
        assertThat(problems).isEmpty();
    }

    @Test
    void aFileFromBeforeThereWereItemsLoads() throws IOException {
        Files.writeString(file, "{\"saveVersion\": 1, \"data\": {\"contracts\": []}}");

        assertThat(open().load()).isEqualTo(SavedContracts.EMPTY);
        assertThat(problems).isEmpty();
    }

    @Test
    void aDamagedMoveStaysInTheFile() throws IOException {
        open().save(withItems());
        Files.writeString(file, Files.readString(file).replaceFirst("\"way\":\\s*\"IN\"", "\"way\":\"SIDEWAYS\""));
        saves.restart();

        JsonContractStore store = open();
        SavedContracts loaded = store.load();
        assertThat(loaded.moves()).isEmpty();
        assertThat(loaded.lists()).hasSize(1);
        assertThat(problems).hasSize(1);
        assertThat(store.damaged()).isEqualTo(1);

        store.save(loaded);
        assertThat(Files.readString(file)).contains("SIDEWAYS");
    }

    @Test
    void aNewerVersionIsNeverWrittenOver() throws IOException {
        String newer = "{\"saveVersion\": 99, \"data\": {}}";
        Files.writeString(file, newer);

        JsonContractStore store = open();
        assertThat(store.load()).isEqualTo(SavedContracts.EMPTY);
        assertThat(store.kept()).isFalse();

        assertThat(store.save(new SavedContracts(List.of(fighters("one"))))).isFalse();
        assertThat(store.save(SavedContracts.EMPTY)).isFalse();
        assertThat(Files.readString(file)).isEqualTo(newer);
        assertThat(problems).hasSize(1);
    }

    @Test
    void aFileWithoutTheListIsKeptBesideItself() throws IOException {
        Files.writeString(file, "{\"saveVersion\": 1, \"data\": {}}");

        assertThat(open().load()).isEqualTo(SavedContracts.EMPTY);

        assertThat(problems).hasSize(1);
        try (var files = Files.list(folder)) {
            assertThat(files.map(path -> path.getFileName().toString()))
                    .anyMatch(name -> name.startsWith("contracts.json.broken"));
        }
    }

    @Test
    void aFileThatCannotBeReadAtAllIsSaidToBeUnreadAndAnEmptyServerIsNot() throws java.io.IOException {
        JsonContractStore none = open();
        none.load();
        org.assertj.core.api.Assertions.assertThat(none.unread()).isFalse();

        java.nio.file.Files.writeString(file, "{\"saveVersion\": 1, \"data\": {\"contracts\": 5}}");
        saves.restart();
        JsonContractStore broken = open();
        broken.load();
        org.assertj.core.api.Assertions.assertThat(broken.unread()).isTrue();
    }

    @Test
    void aDamagedDealNamesTheGroupsItIsBetween() throws IOException {
        open().save(new SavedContracts(List.of(fighters("one"))));
        Files.writeString(file, Files.readString(file).replaceFirst("\"SIGNED\"", "\"LOST\""));
        saves.restart();

        JsonContractStore store = open();
        store.load();

        assertThat(store.unread(java.util.Set.of("a"), java.util.Set.of("b"))).isTrue();
        assertThat(store.unread(java.util.Set.of("b", "x"), java.util.Set.of("target")))
                .isTrue();
        assertThat(store.unread(java.util.Set.of("a"), java.util.Set.of("x"))).isFalse();
        assertThat(store.unread()).isFalse();
    }

    @Test
    void aDamagedDealWithoutReadableGroupsMayBeAnybodys() throws IOException {
        Files.writeString(file, "{\"saveVersion\": 1, \"data\": {\"contracts\": [7]}}");

        JsonContractStore store = open();
        store.load();

        assertThat(store.unread(java.util.Set.of("a"), java.util.Set.of("x"))).isTrue();
    }
}
