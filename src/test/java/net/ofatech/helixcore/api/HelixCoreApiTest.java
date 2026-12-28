package net.ofatech.helixcore.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class HelixCoreApiTest {

    @Test
    void beforeSetupGetThrowsAndFindIsEmpty() {
        HelixCoreApi.Holder.publish(null);

        assertThat(HelixCoreApi.find()).isEmpty();
        assertThatThrownBy(HelixCoreApi::get).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void thePublishedApiIsFoundUntilItIsCleared() {
        var api = (HelixCoreApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> null);

        HelixCoreApi.Holder.publish(api);
        try {
            assertThat(HelixCoreApi.find().orElse(null) == api).isTrue();
            assertThat(HelixCoreApi.get() == api).isTrue();
        } finally {
            HelixCoreApi.Holder.publish(null);
        }
        assertThat(HelixCoreApi.find()).isEmpty();
    }

    // Main needs the game to run, so it is read.
    @Test
    void theModPublishesItAtSetupAndClearsItAtShutdown() throws IOException {
        String main = Files.readString(Path.of("src/main/java/net/ofatech/helixcore/Main.java"));
        int shutdown = main.indexOf("protected void shutdown()");

        assertThat(main.substring(0, shutdown)).contains("HelixCoreApi.Holder.publish(api);");
        assertThat(main.substring(shutdown, main.indexOf("\n    }", shutdown)))
                .contains("HelixCoreApi.Holder.publish(null);");
    }

    // What the looks then do with it is HudLooksTest.
    @Test
    void theThemeAModGivesReachesTheLooks() throws IOException {
        assertThat(Files.readString(Path.of("src/main/java/net/ofatech/helixcore/Main.java")))
                .containsPattern("public void theme\\(Theme next\\) \\{\\s*hudLooks\\.fallback\\(next\\);");
    }
}
