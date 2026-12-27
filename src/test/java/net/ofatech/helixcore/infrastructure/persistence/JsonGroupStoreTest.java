package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Faction;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.Relation.Benefit;
import net.ofatech.helixcore.domain.model.group.Relation.Kind;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.model.group.Waiting;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonGroupStoreTest {

    private static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID BO = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID CY = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final List<String> problems = new ArrayList<>();
    private Path file;
    private JsonGroupStore store;

    @BeforeEach
    void start() {
        file = folder.resolve("groups.json");
        store = open();
    }

    private JsonGroupStore open() {
        return new JsonGroupStore(
                saves.file(file, JsonGroupStore.FORMAT), file, (message, cause) -> problems.add(message));
    }

    private JsonGroupStore restarted() {
        saves.restart();
        return open();
    }

    /** A group as saved before saves had a version, allied with the ones named. */
    private static String old(String id, UUID owner, String allies) {
        return """
                {"id":"%1$s","name":"Pack %1$s","type":"pack","owner":"%2$s","ranks":{"%2$s":"alpha"},"xp":150,
                 "allies":[%3$s],"banned":{"%4$s":900},"open":true,"ownerSeen":700,"founded":500,
                 "joined":{"%2$s":500},"mains":{"%2$s":600}}""".formatted(id, owner, allies, CY);
    }

    private static Group now(String id, UUID owner) {
        return new Group(
                id,
                "Pack " + id,
                "pack",
                owner,
                Map.of(owner, "alpha"),
                150,
                Map.of(CY, 900L),
                true,
                700,
                500,
                Map.of(owner, 500L),
                Map.of(owner, 600L));
    }

    @Test
    void mutualAlliesBecomeOneRecord() throws IOException {
        String text = "[" + old("g2", ANA, "\"g1\"") + "," + old("g1", BO, "\"g2\"") + "]";
        Files.writeString(file, text);

        SavedGroups loaded = store.load();

        assertThat(loaded.groups()).containsExactly(now("g2", ANA), now("g1", BO));
        assertThat(loaded.relations()).containsExactly(new Relation("g1", "g2", Kind.ALLY, 0));
        assertThat(problems).isEmpty();
        assertThat(Files.readString(file)).doesNotContain("allies");
        assertThat(folder.resolve("groups.json.v0")).hasContent(text);
        assertThat(restarted().load()).isEqualTo(loaded);
    }

    @Test
    void anAllianceOnlyOneSideKnowsIsDropped() throws IOException {
        Files.writeString(file, "[" + old("g1", ANA, "\"g2\",\"gone\",\"g1\"") + "," + old("g2", BO, "") + "]");

        SavedGroups loaded = store.load();

        assertThat(loaded.groups()).hasSize(2);
        assertThat(loaded.relations()).isEmpty();
    }

    @Test
    void aSaveFromBeforeMainGroupsUpgradesToo() throws IOException {
        Files.writeString(file, """
                [{"id":"g1","name":"Night Pack","type":"pack","owner":"%1$s","ranks":{"%1$s":"alpha","%2$s":"beta"},
                  "xp":150,"open":true,"ownerSeen":700,"founded":500}]""".formatted(ANA, BO));

        assertThat(store.load().groups())
                .singleElement()
                .satisfies(group -> assertThat(group.mains()).isEqualTo(Map.of(ANA, 0L, BO, 0L)));
        assertThat(problems).isEmpty();
    }

    @Test
    void aDamagedEntryStaysInTheFile() throws IOException {
        Files.writeString(file, """
                [{"id":"g1","name":"One","owner":"%1$s","ranks":{"%1$s":"leader"},"mains":{}},
                 {"id":"g2","name":"Two","ranks":{}},
                 7,
                 {"id":"g3","name":"Three","owner":"%2$s","ranks":{"%2$s":"leader"},"mains":{}}]""".formatted(ANA, BO));

        SavedGroups loaded = store.load();
        assertThat(loaded.groups()).extracting(Group::name).containsExactly("One", "Three");
        assertThat(problems).hasSize(2);
        assertThat(problems.get(0)).contains("Two");
        assertThat(problems.get(1)).contains("number 3");

        store.save(loaded);
        problems.clear();

        assertThat(restarted().load()).isEqualTo(loaded);
        assertThat(problems).as("both are still there to be repaired").hasSize(2);
        assertThat(Files.readString(file)).contains("Two");
    }

    @Test
    void aDamagedRelationshipStaysInTheFileToo() {
        saves.file(file, JsonGroupStore.FORMAT).write("""
                {"groups":[],"relations":[{"first":"g1","second":"g2","kind":"FEUD","since":5}]}""");

        SavedGroups loaded = store.load();
        store.save(loaded);

        assertThat(loaded.relations()).isEmpty();
        assertThat(problems).singleElement().asString().contains("relationship number 1");
        assertThat(file).content().contains("FEUD");
    }

    @Test
    void aMissingListOfRelationshipsIsEmpty() {
        for (String relations : List.of("", ",\"relations\":null")) {
            saves.file(file, JsonGroupStore.FORMAT).write("""
                    {"groups":[{"id":"g1","name":"One","owner":"%1$s","ranks":{"%1$s":"leader"}}]%2$s}""".formatted(ANA, relations));

            SavedGroups loaded = restarted().load();

            assertThat(loaded.groups()).extracting(Group::name).containsExactly("One");
            assertThat(loaded.relations()).isEmpty();
        }
        assertThat(problems).isEmpty();
    }

    @Test
    void aMissingListOfGroupsIsDamage() {
        saves.file(file, JsonGroupStore.FORMAT).write("{\"relations\":[],\"note\":\"by hand\"}");

        assertThat(store.load()).isEqualTo(SavedGroups.EMPTY);

        assertThat(problems).singleElement().asString().contains("starting with none");
        assertThat(folder.resolve("groups.json.broken")).content().contains("by hand");
    }

    @Test
    void aDamagedGroupKeepsItsRelationships() throws IOException {
        String damaged = old("g2", BO, "\"g1\"").replace("\"owner\":\"" + BO + "\",", "");
        Files.writeString(file, "[" + old("g1", ANA, "\"g2\"") + "," + damaged + "]");

        SavedGroups loaded = store.load();
        assertThat(loaded.groups()).extracting(Group::id).containsExactly("g1");
        assertThat(loaded.relations()).as("nothing to be allied with yet").isEmpty();
        store.save(loaded);
        restarted().load();
        store = restarted();
        store.save(store.load());

        String repaired = Files.readString(file).replace("\"id\":\"g2\",", "\"id\":\"g2\",\"owner\":\"" + BO + "\",");
        Files.writeString(file, repaired);
        assertThat(restarted().load().relations()).containsExactly(new Relation("g1", "g2", Kind.ALLY, 0));
    }

    @Test
    void onlyAGroupThatMayStillBeInTheSaveIsUnread() throws IOException {
        String damaged = old("g2", BO, "").replace("\"owner\":\"" + BO + "\",", "");
        Files.writeString(file, "[" + old("g1", ANA, "") + "," + damaged + "]");
        store.load();

        assertThat(store.unread("g2")).isTrue();
        assertThat(store.unread("gone")).isFalse();
    }

    @Test
    void whenAnIdOrTheWholeFileCannotBeReadAnyGroupMayBeInIt() throws IOException {
        Files.writeString(file, "[7]");
        store.load();
        assertThat(store.unread("gone")).isTrue();

        saves.restart();
        Files.writeString(file, "{ broken");
        JsonGroupStore second =
                new JsonGroupStore(saves.file(file, JsonGroupStore.FORMAT), file, (message, cause) -> {});
        second.load();
        assertThat(second.unread("gone")).isTrue();
    }

    @Test
    void aRelationshipWithAGroupThatIsGoneIsNotKeptByTheStore() {
        Relation stale = new Relation("g1", "gone", Kind.ALLY, 5);
        store.save(new SavedGroups(List.of(now("g1", ANA)), List.of(stale)));

        store = restarted();
        assertThat(store.load().relations()).containsExactly(stale);
        store.save(new SavedGroups(List.of(now("g1", ANA)), List.of()));

        assertThat(file).content().doesNotContain("gone");
    }

    @Test
    void whatIsSavedComesBack() {
        Group group = new Group("g1", "Night Pack", Group.Type.PARTY, ANA, 500)
                .withMember(BO, "member", 600)
                .withMember(CY, "member", 600)
                .withMain(BO, 700)
                .withHidden(CY, true);
        SavedGroups all = new SavedGroups(
                List.of(group),
                List.of(
                        new Relation("g2", "g1", Kind.PARTNER, 5, "", 0, Map.of("g1", Set.of(Benefit.ONLINE))),
                        new Relation("g1", "g3", Kind.ALLY, 6),
                        new Relation("g1", "g4", Kind.RIVAL, 7, "g4", 0, Map.of()),
                        new Relation("g1", "g5", Kind.WAR, 8, "g1", 90, Map.of())),
                Map.of(BO, new Waiting(Set.of("g1|g5|8"), 700)));

        store.save(all);

        assertThat(restarted().load()).isEqualTo(all);
        assertThat(problems).isEmpty();
    }

    @Test
    void aDamagedWaitingEntryIsKeptUntilItsPlayerIsReleased() {
        saves.file(file, JsonGroupStore.FORMAT).write("""
                {"groups":[],"waiting":{"nobody":{"wars":[]},"%1$s":7,"%2$s":{"wars":["g1|g2|5"],"chosenAt":9}}}""".formatted(ANA, BO));

        assertThat(store.load().waiting()).isEqualTo(Map.of(BO, new Waiting(Set.of("g1|g2|5"), 9)));
        assertThat(problems).hasSize(2);
        assertThat(store.unreadWaiting()).containsExactly(ANA);
        assertThat(store.namelessWaiting()).isEqualTo(1);

        store.save(new SavedGroups(List.of(), List.of(), Map.of(ANA, new Waiting(Set.of("war"), 0))));
        assertThat(file).content().contains(ANA + "\":7", "nobody");
        store.save(SavedGroups.EMPTY);
        assertThat(file).content().doesNotContain(ANA.toString()).contains("nobody");
    }

    @Test
    void noQuestionWaitsForTheFileToBeWritten() throws Exception {
        store.load();
        var contracts = new JsonContractStore(
                saves.file(folder.resolve("contracts.json"), JsonContractStore.FORMAT),
                folder.resolve("contracts.json"),
                (message, cause) -> {});
        contracts.load();

        synchronized (store) {
            synchronized (contracts) {
                CompletableFuture.runAsync(() -> {
                            store.unread("g1");
                            store.heldBack("g1");
                            store.heldWars();
                            store.damagedGroups();
                            store.heldFactions();
                            store.nameless();
                            store.namelessWaiting();
                            contracts.damaged();
                        })
                        .get(5, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void everyFileThatCouldNotBeReadIsKeptAndNoneIsWrittenOver() throws IOException {
        for (String broken : new String[] {"{ \"first\": 1 }", "{ \"second\": 2 }"}) {
            saves.restart();
            saves.file(file, JsonGroupStore.FORMAT).write(broken);
            open().load();
            var again = open();
            again.load();
            again.save(SavedGroups.EMPTY);
        }

        try (var files = Files.list(folder)) {
            assertThat(files.filter(one -> one.getFileName().toString().startsWith("groups.json.broken"))
                            .map(JsonGroupStoreTest::read))
                    .hasSize(2)
                    .anyMatch(copy -> copy.contains("first"))
                    .anyMatch(copy -> copy.contains("second"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{ broken", "[1]"})
    void aFileWithNoCopyMadeOfItIsNotSavedOver(String broken) {
        List<String> written = new ArrayList<>();
        Save save = (Save) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {Save.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "read" -> Optional.of(broken);
                    case "state" -> Save.State.CURRENT;
                    default -> {
                        written.add(method.getName());
                        yield null;
                    }
                });
        Path gone = folder.resolve("missing").resolve("x.json");
        var groups = new JsonGroupStore(save, gone, (message, cause) -> {});
        var contracts = new JsonContractStore(save, gone, (message, cause) -> {});
        groups.load();
        contracts.load();

        groups.save(SavedGroups.EMPTY);
        assertThat(contracts.save(SavedContracts.EMPTY)).isFalse();

        assertThat(written).isEmpty();
        assertThat(groups.kept()).isFalse();
        assertThat(contracts.kept()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void anEarlierFormatIsStillRead(int version) {
        SaveFormat earlier = SaveFormat.version(version);
        for (int before = 0; before < version; before++) {
            earlier = earlier.upgrade(before, old -> old);
        }
        SavedGroups groups = new SavedGroups(List.of(now("g1", ANA)), List.of());
        saves.restart();
        var writer = new JsonGroupStore(saves.file(file, earlier), file, (message, cause) -> {});
        writer.load();
        writer.save(groups);

        assertThat(restarted().load()).isEqualTo(groups);
        assertThat(problems).isEmpty();
    }

    @Test
    void someoneWithADamagedWaitingEntryWaitsForEveryWarAndIsReleasedAfterThem() throws IOException {
        written("""
                "relations":[{"first":"g1","second":"g2","kind":"WAR","since":8,"by":"g1","startsAt":90}],
                "waiting":{"%s":7}""".formatted(BO));
        GroupService groups = service();

        assertThat(groups.waiting(PlayerId.of(BO))).isPresent();
        assertThat(groups.damaged().waiting()).isZero();
        groups.endWarByAdmin(groups.wars().getFirst().id()).value();

        assertThat(groups.waiting(PlayerId.of(BO))).isEmpty();
        assertThat(file).content().doesNotContain("\":7");
    }

    @Test
    void aWarThatIsHeldBackStillKeepsAMemberWaiting() throws IOException {
        written("""
                "relations":[{"first":"g1","second":"g9","kind":"WAR","since":8,"by":"g1","startsAt":90}]""");
        GroupService groups = service();

        groups.leave(PlayerId.of(BO), "g1").value();

        assertThat(groups.waiting(PlayerId.of(BO))).isPresent();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"first\":\"g1\",\"kind\":\"WAR\",\"since\":8}",
                "{\"first\":{},\"second\":\"g1\",\"kind\":\"WAR\",\"since\":8}"
            })
    void aDamagedWarWithOneReadableSideCountsAgainstItAndBarsNewWars(String war) throws IOException {
        written("\"relations\":[" + war + "]");
        GroupService groups = service();

        assertThat(groups.damaged().warsUnread()).isTrue();
        assertThat(groups.war(PlayerId.of(CY), "g2", "g1").error().code()).isEqualTo("Group.WarsUnread");
        assertThat(groups.factions()
                        .invite(PlayerId.of(CY), "g2", "g1", "Pact")
                        .error()
                        .code())
                .isEqualTo("Group.WarsUnread");
        groups.leave(PlayerId.of(BO), "g1").value();
        assertThat(groups.waiting(PlayerId.of(BO))).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"relations\":{\"odd\":1}", "\"factions\":\"by hand\""})
    void aWarListThatCannotBeReadBarsNewWarsAndJoiningAFaction(String part) throws IOException {
        written(part);
        GroupService groups = service();

        assertThat(groups.damaged().warsUnread()).isTrue();
        assertThat(groups.war(PlayerId.of(CY), "g2", "g1").error().code()).isEqualTo("Group.WarsUnread");
        assertThat(groups.factions()
                        .invite(PlayerId.of(CY), "g2", "g1", "Pact")
                        .error()
                        .code())
                .isEqualTo("Group.WarsUnread");
    }

    @Test
    void someoneWhoWaitsForAWarKeepsWaitingWhileTheWarsCannotAllBeRead() throws IOException {
        written("""
                "relations":[{"first":"g1","kind":"WAR","since":8}],
                "waiting":{"%s":{"wars":["g1|g2|8"],"chosenAt":0}}""".formatted(BO));

        assertThat(service().waiting(PlayerId.of(BO))).isPresent();
    }

    @Test
    void aDamagedWarWithBothSidesReadableBarsOnlyThem() throws IOException {
        written("""
                "relations":[{"first":"g1","second":"g9","kind":"WAR","since":8,"by":"g1","startsAt":90}]""");

        assertThat(service().damaged().warsUnread()).isFalse();
    }

    @Test
    void aStopBetweenAChangeAndItsWriteLeavesTheFileAsItWas() {
        written("\"relations\":[]");
        GroupService groups = service();
        groups.writeOn(never -> {}, java.time.Duration.ofSeconds(5));

        groups.disband(PlayerId.of(ANA), "g1").value();

        assertThat(groups.find("g1")).isEmpty();
        assertThat(groups.gone("g1")).isFalse();
        assertThat(restarted().load().groups()).extracting(Group::id).containsExactly("g1", "g2");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\"relations\":{\"odd\":1}",
                "\"relations\":\"by hand\"",
                "\"factions\":\"by hand\"",
                "\"relations\":[\"by hand\"]",
                "\"relations\":[{\"first\":\"g1\",\"second\":\"g2\"}]",
                "\"factions\":[7]"
            })
    void whatMayHideAWarStillDoesAfterASaveAndARestart(String part) {
        written(part);
        store.save(store.load());
        GroupService groups = new GroupService(TestTables.fresh(), store = restarted(), noPowers());

        assertThat(groups.damaged().warsUnread()).isTrue();
        assertThat(groups.war(PlayerId.of(CY), "g2", "g1").error().code()).isEqualTo("Group.WarsUnread");
    }

    @Test
    void aWarOfAFactionThatCannotBeToldApartSurvivesARestart() {
        written("\"factions\":\"by hand\",\"relations\":"
                + "[{\"first\":\"f1\",\"second\":\"g2\",\"kind\":\"WAR\",\"since\":8,\"by\":\"f1\"}]");
        store.save(store.load());
        store = restarted();
        store.save(store.load());

        assertThat(file).content().contains("\"f1\"");
    }

    @Test
    void aHealthyFileBlocksNothingAfterASaveAndARestart() {
        written("\"relations\":[]");
        store.save(store.load());
        GroupService groups = new GroupService(TestTables.fresh(), store = restarted(), noPowers());

        assertThat(groups.damaged().warsUnread()).isFalse();
    }

    // Ana leads g1 with Bo, whose main group it is not; g9 cannot be read.
    private void written(String more) {
        saves.file(file, JsonGroupStore.FORMAT).write("""
                {"groups":[
                 {"id":"g1","name":"One","type":"party","owner":"%1$s","ranks":{"%1$s":"leader","%2$s":"member"},
                  "mains":{"%1$s":1},"joined":{},"banned":{}},
                 {"id":"g2","name":"Two","type":"party","owner":"%3$s","ranks":{"%3$s":"leader"},
                  "mains":{"%3$s":1},"joined":{},"banned":{}},
                 {"id":"g9"}],%4$s}""".formatted(ANA, BO, CY, more));
    }

    private GroupService service() {
        return new GroupService(TestTables.fresh(), store = open(), noPowers());
    }

    private PowersApi noPowers() {
        return (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void aProtectedSaveIsReportedOnce() throws IOException {
        saves.restart();
        saves.file(
                        file,
                        SaveFormat.version(5)
                                .upgrade(0, old -> old)
                                .upgrade(1, old -> old)
                                .upgrade(2, old -> old)
                                .upgrade(3, old -> old)
                                .upgrade(4, old -> old))
                .write("{\"later\":true}");
        String newer = Files.readString(file);
        JsonGroupStore older = restarted();

        assertThat(older.load()).isEqualTo(SavedGroups.EMPTY);
        assertThat(older.kept()).isFalse();
        older.save(SavedGroups.EMPTY);
        older.save(SavedGroups.EMPTY);

        assertThat(older.kept()).isFalse();
        assertThat(problems).singleElement().asString().contains("Could not save the groups");
        assertThat(file).hasContent(newer);
    }

    private static Faction pact() {
        return new Faction("faction:p", "Pact", "g1", Map.of("g1", 5L, "g2", 9L));
    }

    private static SavedGroups two(Faction... factions) {
        return new SavedGroups(List.of(now("g1", ANA), now("g2", BO)), List.of(), Map.of(), List.of(factions));
    }

    @Test
    void factionsAreKept() {
        store.save(two(pact()));

        assertThat(restarted().load()).isEqualTo(two(pact()));
    }

    @Test
    void aBuildBeforeFactionsLeavesTheFileAlone() throws IOException {
        store.save(two(pact()));
        String newer = Files.readString(file);
        saves.restart();
        JsonGroupStore older = new JsonGroupStore(
                saves.file(file, SaveFormat.version(1).upgrade(0, old -> old)),
                file,
                (message, cause) -> problems.add(message));

        assertThat(older.load()).isEqualTo(SavedGroups.EMPTY);
        assertThat(older.kept()).isFalse();
        assertThat(older.unread("g1")).isTrue();
        older.save(SavedGroups.EMPTY);

        assertThat(file).hasContent(newer);
    }

    @Test
    void aDamagedFactionIsWrittenBackAndItsGroupsAndRelationsAreHeld() throws IOException {
        store.save(two(pact()));
        Relation war = new Relation("faction:p", "g3", Relation.Kind.WAR, 5);
        store.save(new SavedGroups(
                List.of(now("g1", ANA), now("g2", BO), now("g3", CY)), List.of(war), Map.of(), List.of(pact())));
        Files.writeString(file, Files.readString(file).replace("\"lead\":\"g1\"", "\"lead\":\"nobody\""));
        store = restarted();

        SavedGroups loaded = store.load();
        store.save(loaded);

        assertThat(loaded.factions()).isEmpty();
        assertThat(loaded.relations()).isEmpty();
        assertThat(store.heldBack("g1")).isTrue();
        assertThat(store.heldBack("g2")).isTrue();
        assertThat(store.heldBack("g3")).isFalse();
        assertThat(Files.readString(file)).contains("nobody", "\"faction:p\"", "Pact");
        assertThat(restarted().load().relations()).isEmpty();
    }

    @Test
    void aFactionWithADamagedGroupWaitsWhole() throws IOException {
        store.save(two(pact()));
        Files.writeString(file, Files.readString(file).replace("\"name\":\"Pack g2\"", "\"name\":\"\""));
        store = restarted();

        SavedGroups loaded = store.load();
        store.save(loaded);

        assertThat(loaded.factions()).isEmpty();
        assertThat(store.heldBack("g1")).isTrue();
        Files.writeString(file, Files.readString(file).replace("\"name\":\"\"", "\"name\":\"Pack g2\""));
        assertThat(restarted().load().factions()).containsExactly(pact());
    }

    @Test
    void aFileThatIsNoListIsKeptAndStartsWithNoGroups() throws IOException {
        Files.writeString(file, "{ broken");

        assertThat(store.load()).isEqualTo(SavedGroups.EMPTY);
        assertThat(store.kept()).isTrue();
        assertThat(saves.damaged()).isEqualTo(1);
    }

    @Test
    void leavingAGroupAlsoEndsItAsTheMainOne() {
        Group group = new Group("g1", "Night Pack", Group.Type.PARTY, ANA, 500)
                .withMember(BO, "member", 600)
                .withMain(BO, 7);

        assertThat(group.withoutMember(BO).mains()).containsOnlyKeys(ANA);
        assertThat(group.withoutMain(BO).mains()).containsOnlyKeys(ANA);
        assertThat(group.withoutMain(BO).members()).contains(BO);
        assertThat(group.withRank(BO, "officer").withXp(5).withOpen(true).mains())
                .isEqualTo(group.mains());
    }

    @Test
    void theWarsOfADamagedGroupAreNamedAndCounted() throws IOException {
        Relation war = new Relation("g1", "g2", Kind.WAR, 5, "g1", 90, Map.of());
        store.save(new SavedGroups(List.of(now("g1", ANA), now("g2", BO)), List.of(war)));
        Files.writeString(file, Files.readString(file).replace("\"name\":\"Pack g2\"", "\"name\":\"\""));
        store = restarted();

        store.load();

        assertThat(store.heldWars()).containsEntry("g1", Set.of(war.id()));
        assertThat(store.damagedGroups()).isEqualTo(1);
        assertThat(store.heldFactions()).isZero();
        assertThat(store.nameless()).isFalse();
    }

    @Test
    void theWarsOfAGroupWithoutAReadableIdAreKeptToo() throws IOException {
        Relation war = new Relation("g1", "g2", Kind.WAR, 5, "g1", 90, Map.of());
        store.save(new SavedGroups(List.of(now("g1", ANA), now("g2", BO)), List.of(war)));
        Files.writeString(file, Files.readString(file).replace("\"id\":\"g2\"", "\"id\":{}"));
        store = restarted();

        SavedGroups loaded = store.load();
        store.save(loaded);

        assertThat(store.nameless()).isTrue();
        assertThat(loaded.relations()).isEmpty();
        assertThat(store.heldWars()).containsEntry("g1", Set.of(war.id()));
        assertThat(file).content().contains("\"g2\"");
    }

    @Test
    void aBuildBeforeSecretMembershipsLeavesTheFileAlone() throws IOException {
        store.save(two(pact()));
        String newer = Files.readString(file);
        saves.restart();
        JsonGroupStore older = new JsonGroupStore(
                saves.file(file, SaveFormat.version(2).upgrade(0, old -> old).upgrade(1, old -> old)),
                file,
                (message, cause) -> problems.add(message));

        assertThat(older.load()).isEqualTo(SavedGroups.EMPTY);
        older.save(SavedGroups.EMPTY);

        assertThat(file).hasContent(newer);
    }

    @Test
    void aDamagedWaitingEntryInCapitalsIsNotWrittenTwice() throws IOException {
        UUID dee = UUID.fromString("abcdefab-0000-0000-0000-00000000000d");
        saves.file(file, JsonGroupStore.FORMAT)
                .write("{\"groups\":[],\"waiting\":{\"%s\":7}}"
                        .formatted(dee.toString().toUpperCase()));
        store.load();

        store.save(new SavedGroups(List.of(), List.of(), Map.of(dee, new Waiting(Set.of("war"), 0))));

        assertThat(Files.readString(file).toLowerCase()).containsOnlyOnce(dee.toString());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"\"relations\":{\"odd\":\"by hand\"}", "\"waiting\":[\"by hand\"]", "\"factions\":\"by hand\""})
    void aPartOfTheWrongShapeIsKeptAndDoesNotCostTheGroups(String part) throws IOException {
        written(part);

        SavedGroups loaded = store.load();
        assertThat(loaded.groups()).extracting(Group::id).containsExactly("g1", "g2");
        // A war or a faction may be in there, so no group is taken to be free of one. Waits are counted apart.
        boolean hides = !part.startsWith("\"waiting");
        assertThat(store.unread("g1")).isEqualTo(hides);
        if (hides) {
            assertThat(store.setAside()).contains("groups.json", part.substring(1, part.indexOf('"', 1)));
        }
        store.save(loaded);

        assertThat(file).content().contains("by hand");
        assertThat(restarted().load().groups()).hasSize(2);
        assertThat(file).content().contains("by hand");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{ broken", "[1]"})
    void theAdminsAreToldTheNameOfTheCopyUntilTheRestart(String broken) throws IOException {
        Path other = folder.resolve("contracts.json");
        for (Path each : new Path[] {file, other}) {
            // A save takes only JSON; what is not is put there by hand.
            if (broken.startsWith("[")) {
                saves.file(each, each == file ? JsonGroupStore.FORMAT : JsonContractStore.FORMAT)
                        .write(broken);
            } else {
                Files.writeString(each, broken);
            }
        }
        var contracts =
                new JsonContractStore(saves.file(other, JsonContractStore.FORMAT), other, (message, cause) -> {});

        store.load();
        contracts.load();

        String copy = broken.startsWith("[") ? ".broken" : "damaged saves";
        assertThat(store.setAside()).contains("groups.json could not be read", copy);
        assertThat(contracts.setAside()).contains("contracts.json could not be read", copy);
        store.save(SavedGroups.EMPTY);
        contracts.save(SavedContracts.EMPTY);
        var next = restarted();
        next.load();
        assertThat(next.setAside()).isEmpty();
    }

    @Test
    void theGroupServiceAnswersWhileTheFileIsBeingWritten() throws Exception {
        written("\"relations\":[]");
        GroupService groups = service();

        synchronized (store) {
            CompletableFuture.runAsync(() -> {
                        groups.damaged();
                        groups.waiting(PlayerId.of(BO));
                        groups.wars();
                        groups.of(PlayerId.of(BO));
                    })
                    .get(5, TimeUnit.SECONDS);
        }
    }
}
