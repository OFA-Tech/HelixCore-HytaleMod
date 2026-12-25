package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import org.junit.jupiter.api.Test;

/** A save of the groups that holds their lock for long is logged, so a real server shows it. */
class SlowSaveTest {

    private Instant now = Instant.EPOCH;

    @Test
    void aSaveOverFiftyMillisecondsIsLoggedAtMostOnceAMinute() {
        MemoryGroupStore store = new MemoryGroupStore();
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService groups =
                new GroupService(TestTables.fresh(), store, powers, (center, others, radius) -> Set.of(), new Clock() {
                    @Override
                    public Instant instant() {
                        return now;
                    }

                    @Override
                    public ZoneId getZone() {
                        return ZoneOffset.UTC;
                    }

                    @Override
                    public Clock withZone(ZoneId zone) {
                        return this;
                    }
                });
        List<String> logged = new ArrayList<>();
        groups.announce(Runnable::run, (message, cause) -> logged.add(message));

        store.saving = () -> now = now.plusMillis(50);
        create(groups, 1);
        assertThat(logged).isEmpty();

        store.saving = () -> now = now.plusMillis(51);
        create(groups, 2);
        create(groups, 3);
        assertThat(logged).singleElement().asString().contains("51 ms");

        now = now.plusSeconds(60);
        create(groups, 4);
        assertThat(logged).hasSize(2);
    }

    private static void create(GroupService groups, int number) {
        assertThat(groups.create(PlayerId.of(new UUID(0, number)), "party", "Group " + number)
                        .isSuccess())
                .isTrue();
    }
}
