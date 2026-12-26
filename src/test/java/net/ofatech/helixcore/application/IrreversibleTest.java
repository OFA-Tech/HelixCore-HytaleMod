package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import net.ofatech.controlcore.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

class IrreversibleTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());

    private Instant now = Instant.parse("2026-12-25T00:00:00Z");
    private String group = "wolves";
    private final List<String> done = new ArrayList<>();

    private final Irreversible irreversible = new Irreversible(
            new Confirmations(new Clock() {
                @Override
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    return now;
                }
            }),
            (player, text) -> text.format(text.fallbackText()),
            player -> group);

    private BiFunction<PlayerId, List<String>, String> guarded(String command) {
        return irreversible.guard(command, (player, args) -> {
            done.add(command + args);
            return "done";
        });
    }

    @Test
    void theSecondUseSoonEnoughActsAndSaysFirstWhatWouldHappen() {
        var kick = guarded("hx-group-kick");

        assertThat(kick.apply(ANA, List.of("Bo"))).contains("Bo", "Use the command again within 30 seconds");
        assertThat(done).isEmpty();
        assertThat(kick.apply(ANA, List.of("Bo"))).isEqualTo("done");
        assertThat(done).containsExactly("hx-group-kick[Bo]");
    }

    @Test
    void anotherTargetAnotherGroupOrTooLateAsksAgain() {
        var kick = guarded("hx-group-kick");

        kick.apply(ANA, List.of("Bo"));
        assertThat(kick.apply(ANA, List.of("Cy"))).contains("Cy");
        group = "bears";
        assertThat(kick.apply(ANA, List.of("Cy"))).isNotEqualTo("done");
        now = now.plusSeconds(31);
        assertThat(kick.apply(ANA, List.of("Cy"))).isNotEqualTo("done");
        assertThat(done).isEmpty();
    }

    @Test
    void aCommandThatLosesSomethingOnlySometimesAsksOnlyThen() {
        irreversible.onlyWhen("hx-construct-save", (player, args) -> args.get(0).equals("kept"));
        var save = guarded("hx-construct-save");

        assertThat(save.apply(ANA, List.of("new", "3"))).isEqualTo("done");
        assertThat(save.apply(ANA, List.of("kept", "3"))).contains("kept", "replaced");
    }

    @Test
    void otherCommandsActAtOnce() {
        assertThat(guarded("hx-group-open").apply(ANA, List.of())).isEqualTo("done");
    }

    @Test
    void everyGuardedCommandIsOneTheGameRegisters() throws IOException {
        Path source = Path.of("src/main/java/net/ofatech/helixcore");
        String registered = Files.readString(source.resolve("Main.java"))
                + Files.readString(source.resolve("application/runtime/HelixCommands.java"));

        assertThat(Irreversible.commands())
                .isNotEmpty()
                .allSatisfy(name -> assertThat(registered)
                        // Only these ways of registering put the guard on; slowCommand and register do not.
                        .containsPattern("(\\b(command|groupCommand)|commands\\.add)\\(\\s*\"" + name + "\","));
        assertThat(registered).contains("irreversible.guard(name, handler)");
    }

    @Test
    void aCommandWithItsOwnWarningSaysItAndAsksAgainWhenItChanges() {
        List<String> done = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicReference<String> camp =
                new java.util.concurrent.atomic.AtomicReference<>("A");
        irreversible.asks(
                "hx-tribe-remove",
                (player, args) -> java.util.Optional.ofNullable(camp.get())
                        .map(name -> net.ofatech.controlcore.domain.model.text.Text.of("Remove camp " + name + "?")));
        var remove = irreversible.guard("hx-tribe-remove", (player, args) -> {
            done.add(args.get(0));
            return "removed";
        });
        var admin = net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID());

        assertThat(remove.apply(admin, List.of("1"))).startsWith("Remove camp A?");
        camp.set("B");
        assertThat(remove.apply(admin, List.of("1"))).startsWith("Remove camp B?");
        assertThat(done).isEmpty();
        assertThat(remove.apply(admin, List.of("1"))).isEqualTo("removed");
        camp.set(null);
        assertThat(remove.apply(admin, List.of("2"))).isEqualTo("removed");
        assertThat(done).containsExactly("1", "2");
    }
}
