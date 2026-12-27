package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.contract.MemoryContractStore;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.infrastructure.persistence.JsonIndividualStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GroupEndedLeaderCleanUpTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));

    private static final Stored GOLD = new Stored("Gold", "{}");
    private static final Stored IRON = new Stored("Iron", "{}");

    private final MemoryGroupStore store = new MemoryGroupStore();
    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            GroupEndedLeaderCleanUpTest.class.getClassLoader(),
            new Class<?>[] {PowersApi.class},
            (proxy, method, args) -> null);
    private final GroupService groups = service();

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private Runnable onAsk = () -> {};

    private GroupService service() {
        return new GroupService(TestTables.fresh(), store, powers);
    }

    private String createAndEnd(PlayerId owner, String name) {
        Group group = groups.create(owner, name).value();
        assertThat(groups.disband(owner, group.id()).isSuccess()).isTrue();
        return group.id();
    }

    private Individual creature(String groupId, UUID heir, Stored... gear) {
        return Individual.adopted(
                        UUID.randomUUID(),
                        null,
                        "Wolf",
                        new Individual.Lived(1, CreatureMemory.EMPTY, false),
                        null,
                        "den")
                .heldBy(groupId, heir)
                .withGear(List.of(gear));
    }

    private JsonIndividualStore store(GroupService service) {
        JsonIndividualStore records = new JsonIndividualStore(
                file -> saves.file(file, JsonIndividualStore.FORMAT), folder, (message, error) -> {});
        records.load();
        service.creatureRecords(records);
        return records;
    }

    private void write(Individual individual) {
        assertThat(store(groups).save(individual)).isTrue();
    }

    private void saved() {
        store(groups);
        groups.contractsReadable(() -> {
            onAsk.run();
            return true;
        });
    }

    @Test
    void aThousandPartiesWithoutGearLeaveNoEntries() {
        List<String> ended = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            ended.add(createAndEnd(ANA, "Party " + i));
        }
        saved();
        groups.cleanUpEndedLeaders();
        for (String id : ended) {
            assertThat(groups.savedLastLeader(id)).isEmpty();
        }
    }

    @Test
    void anEntryWithWaitingGearSurvivesCleanUpAndRestart() {
        String group = createAndEnd(ANA, "Pack");
        Individual rex = creature(group, ANA.value(), GOLD);
        write(rex);
        assertThat(store(groups).delete(rex.id())).isTrue(); // released: the record ends and the gear waits
        saved();
        groups.cleanUpEndedLeaders();

        GroupService restarted = service();
        store(restarted);
        restarted.cleanUpEndedLeaders();
        assertThat(restarted.savedLastLeader(group)).contains(ANA.value());
    }

    @Test
    void aLivingCreatureWithGearOfAnEndedGroupKeepsIt() {
        String group = createAndEnd(ANA, "Pack");
        write(creature(group, ANA.value(), GOLD));
        saved();
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());
    }

    @Test
    void anOpenGearMoveKeepsIt() {
        String group = createAndEnd(ANA, "Pack");
        groups.openGearMove(id -> id.equals(group));
        saved();
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());
    }

    @Test
    void oneUnreadableRecordRemovesNothing() throws IOException {
        String group = createAndEnd(ANA, "Pack");
        Files.writeString(folder.resolve(UUID.randomUUID() + ".json"), "not a record");
        saved();
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());
    }

    @Test
    void recordsNotYetReadRemoveNothing() {
        String group = createAndEnd(ANA, "Pack");
        groups.creatureRecords(new JsonIndividualStore(
                file -> saves.file(file, JsonIndividualStore.FORMAT), folder, (message, error) -> {}));
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());
    }

    @Test
    void unreadContractsRemoveNothing() {
        String group = createAndEnd(ANA, "Pack");
        groups.contractsReadable(() -> false);
        store(groups);
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());
    }

    @Test
    void aProtectedContractsFileRemovesNothing() {
        String group = createAndEnd(ANA, "Pack");
        MemoryContractStore file = new MemoryContractStore();
        file.unread = true; // protected, or written by a newer version
        ContractService contracts = new ContractService(
                TestTables.fresh(), file, groups, java.time.Clock.systemUTC(), (one, other) -> false);
        store(groups);
        groups.contractsReadable(contracts::readInFull);
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());
    }

    @Test
    void aGroupEndingDuringTheCleanUpKeepsItsEntry() {
        String g1 = createAndEnd(ANA, "One");
        String g2 = createAndEnd(BO, "Two");
        Group g3 = groups.create(CY, "Three").value();

        onAsk = () -> groups.disband(CY, g3.id());
        saved();
        groups.cleanUpEndedLeaders();

        assertThat(groups.savedLastLeader(g1)).isEmpty();
        assertThat(groups.savedLastLeader(g2)).isEmpty();
        assertThat(groups.savedLastLeader(g3.id())).contains(CY.value());
    }

    @Test
    void theEntryGoesAfterTheLastItemIsCollectedAndNotAfterTheFirstOfTwo() {
        String group = createAndEnd(ANA, "Pack");
        Individual rex = creature(group, ANA.value(), GOLD, IRON);
        write(rex);
        saved();
        JsonIndividualStore records = store(groups);
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());

        // Take one of two: still gear, entry stays.
        assertThat(records.moveGear(rex.id(), 1, IRON, false)).isTrue();
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());

        // Take the last: no gear, entry goes.
        assertThat(records.moveGear(rex.id(), 2, GOLD, false)).isTrue();
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).isEmpty();
    }

    @Test
    void aFailedGroupsWriteLosesNothing() {
        String group = createAndEnd(ANA, "Pack");
        saved();
        store.kept = false;
        groups.cleanUpEndedLeaders();
        assertThat(groups.savedLastLeader(group)).contains(ANA.value());
    }
}
