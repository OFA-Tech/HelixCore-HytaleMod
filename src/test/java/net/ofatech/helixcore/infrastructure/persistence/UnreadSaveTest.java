package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.Optional;
import net.ofatech.controlcore.api.Save;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** A save that could not be read may hold anything, so both stores must say so. */
class UnreadSaveTest {

    @ParameterizedTest
    @EnumSource(
            value = Save.State.class,
            names = {"DAMAGED", "NEWER", "UNREADABLE"})
    void isSaidByBothStores(Save.State state) {
        Save save = (Save) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {Save.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "read" -> Optional.empty();
                    case "state" -> state;
                    default -> null;
                });
        var groups = new JsonGroupStore(save, Path.of("groups.json"), (message, cause) -> {});
        var contracts = new JsonContractStore(save, Path.of("contracts.json"), (message, cause) -> {});
        groups.load();
        contracts.load();

        assertThat(groups.unread("any")).isTrue();
        assertThat(contracts.unread()).isTrue();
    }
}
