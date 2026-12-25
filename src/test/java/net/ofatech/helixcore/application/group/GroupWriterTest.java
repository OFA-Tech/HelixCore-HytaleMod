package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** groups.json is written by one writer off the groups' lock; what relies on it waits for the write. */
@Timeout(20)
class GroupWriterTest {

    private final MemoryGroupStore store = new MemoryGroupStore();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final ExecutorService news = Executors.newSingleThreadExecutor();
    private final List<String> events = new CopyOnWriteArrayList<>();
    private final List<List<String>> writes = new CopyOnWriteArrayList<>();
    private final List<String> logged = new CopyOnWriteArrayList<>();
    private volatile CountDownLatch gate = new CountDownLatch(0);
    private final GroupService groups = service();

    @AfterEach
    void stop() {
        gate.countDown();
        writer.shutdownNow();
        news.shutdownNow();
    }

    private GroupService service() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        store.saving = () -> {
            await(gate);
            writes.add(List.of());
        };
        GroupService made = new GroupService(TestTables.fresh(), store, powers);
        made.announce(news, (message, cause) -> logged.add(message));
        made.writeOn(writer, Duration.ofMillis(20));
        made.onChange(change -> {
            // Founding a group makes it its owner's main one too; one event of the two is enough here.
            if (change.kind() != Group.Change.Kind.MAIN) {
                events.add(made.find(change.groupId()).map(Group::name).orElse("-") + " " + change.kind());
            }
        });
        return made;
    }

    private static PlayerId player(int number) {
        return PlayerId.of(new UUID(0, number));
    }

    private Group create(int number) {
        return groups.create(player(number), "party", "Group " + number).value();
    }

    private void hold() {
        gate = new CountDownLatch(1);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void settled() throws Exception {
        writer.submit(() -> {}).get(5, TimeUnit.SECONDS);
        news.submit(() -> {}).get(5, TimeUnit.SECONDS);
    }

    private String last() {
        return events.size() + " " + events.stream().limit(8).toList();
    }

    private void eventually(java.util.function.BooleanSupplier holds) throws InterruptedException {
        for (int i = 0; i < 500 && !holds.getAsBoolean(); i++) {
            Thread.sleep(10);
        }
        assertThat(holds.getAsBoolean())
                .as("events %s writes %s logged %s", last(), writes.size(), logged)
                .isTrue();
    }

    private List<String> saved() {
        return store.saved.groups().stream().map(Group::name).sorted().toList();
    }

    @Test
    void changesAndQuestionsDoNotWaitForAWriteAndABurstBecomesFewWrites() throws Exception {
        hold();
        for (int i = 1; i <= 5; i++) {
            create(i);
        }

        assertThat(groups.all()).hasSize(5);
        assertThat(groups.of(player(3))).isPresent();
        assertThat(groups.harm(player(1), player(2))).isNotNull();
        assertThat(saved()).isEmpty();

        gate.countDown();
        settled();
        assertThat(saved()).hasSize(5);
        assertThat(writes).hasSizeLessThanOrEqualTo(2);
    }

    @Test
    void aGroupIsGoneOnlyOnceThatIsOnDisk() throws Exception {
        Group group = create(1);
        settled();
        hold();

        groups.disband(player(1)).value();

        assertThat(groups.find(group.id())).isEmpty();
        assertThat(groups.gone(group.id())).isFalse();
        // Stopped here, the next start still has it.
        assertThat(saved()).containsExactly("Group 1");
        gate.countDown();
        settled();
        assertThat(groups.gone(group.id())).isTrue();
    }

    @Test
    void aGroupBeingWrittenForTheFirstTimeIsNotGoneEither() throws Exception {
        hold();
        Group group = create(1);
        eventually(() -> !groups.gone(group.id()));
        Thread.sleep(50);

        groups.disband(player(1)).value();

        assertThat(groups.gone(group.id())).isFalse();
        gate.countDown();
        eventually(() -> groups.gone(group.id()));
    }

    @Test
    void eventsGoOutAfterTheWriteInOrderAndASlowListenerStopsNoWrite() throws Exception {
        CountDownLatch slow = new CountDownLatch(1);
        groups.onChange(change -> await(slow));
        hold();
        create(1);
        create(2);
        news.submit(() -> {}).get(5, TimeUnit.SECONDS);
        assertThat(events).isEmpty();

        gate.countDown();
        eventually(() -> events.size() == 1);
        create(3);
        eventually(() -> saved().size() == 3);

        slow.countDown();
        eventually(() -> events.size() == 3);
        assertThat(events).containsExactly("Group 1 JOINED", "Group 2 JOINED", "Group 3 JOINED");
    }

    @Test
    void aFailedWriteIsRetriedAndNothingCountsAsSavedUntilOneSucceeds() throws Exception {
        Group group = create(1);
        settled();
        events.clear();
        store.kept = false;
        int before = writes.size();

        groups.disband(player(1)).value();

        eventually(() -> writes.size() >= before + 3);
        assertThat(groups.kept()).isFalse();
        assertThat(groups.gone(group.id())).isFalse();
        assertThat(events).isEmpty();
        store.kept = true;
        eventually(() -> groups.gone(group.id()));
        eventually(() -> events.equals(List.of("- LEFT")));
    }

    @Test
    void waitingEventsAreBoundedAndTheOldestGoOutRatherThanBeLost() throws Exception {
        hold();
        for (int i = 1; i <= GroupWriter.HELD_EVENTS / 2 + 2; i++) {
            create(i);
        }

        eventually(() -> events.size() == 2);
        assertThat(events).containsExactly("Group 1 JOINED", "Group 2 JOINED");
        assertThat(logged).singleElement().asString().contains("unsaved");

        gate.countDown();
        eventually(() -> events.size() == GroupWriter.HELD_EVENTS / 2 + 2);
    }

    @Test
    void aProtectedSaveHoldsNoEventsAndNothingIsEverGone() throws Exception {
        Group group = create(1);
        settled();
        store.kept = false;
        store.writable = false;
        events.clear();

        groups.disband(player(1)).value();

        eventually(() -> events.equals(List.of("- LEFT")));
        assertThat(groups.gone(group.id())).isFalse();
    }

    @Test
    void aStopWritesWhatIsLeftAndSaysWhenItCannot() throws Exception {
        store.kept = false;
        create(1);
        eventually(() -> !writes.isEmpty());
        store.kept = true;
        assertThat(groups.flush(Duration.ofSeconds(5))).isTrue();
        assertThat(saved()).containsExactly("Group 1");

        // A change after the stop is still written before the call returns.
        create(2);
        assertThat(saved()).containsExactly("Group 1", "Group 2");

        hold();
        List<Group> made = new ArrayList<>();
        Thread late = new Thread(() -> made.add(create(3)));
        late.start();
        // Its change is in and it waits for the writer, holding the groups' lock.
        Thread.sleep(200);
        assertThat(groups.flush(Duration.ofMillis(100))).isFalse();
        late.join(10_000);
        assertThat(made).hasSize(1);
    }
}
