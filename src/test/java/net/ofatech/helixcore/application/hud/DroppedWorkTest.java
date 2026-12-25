package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.summon.NameCommands;
import org.junit.jupiter.api.Test;

/** A press whose work is dropped before it runs must not leave the player busy. */
class DroppedWorkTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));

    private final NameCommands names =
            new NameCommands(null, (player, text) -> text.fallback(), line -> {}, Clock.systemUTC());

    private void assertFree() {
        assertThat(names.once(ANA, () -> "next").get()).isEqualTo("next");
    }

    @Test
    void anExecutorThatRefusesTheWork() {
        LateAnswer.give(
                names.once(ANA, () -> "first"),
                task -> {
                    throw new RejectedExecutionException("stopping");
                },
                Runnable::run,
                task -> {},
                () -> true,
                said -> {},
                said -> {},
                () -> "failed",
                error -> {});

        assertFree();
    }

    @Test
    void aPageThatCannotBeDrawnAfterThePress() {
        boolean[] broken = {false};
        HubSession hub = new HubSession(ANA, List.of(new HubSession.Tab() {
            @Override
            public String id() {
                if (broken[0]) {
                    throw new IllegalStateException("cannot draw");
                }
                return "Summons";
            }

            @Override
            public String name() {
                if (broken[0]) {
                    throw new IllegalStateException("cannot draw");
                }
                return "Summons";
            }

            @Override
            public HubSession.Page page(PlayerId player) {
                return new HubSession.Page(
                        "",
                        "",
                        "",
                        "",
                        List.of(),
                        List.of(HubSession.Card.press(
                                HubSession.Suit.values()[0],
                                "Rex",
                                "",
                                "",
                                HubSession.Mark.values()[0],
                                "Call",
                                "call")));
            }

            @Override
            public String act(PlayerId player, String action) {
                return "";
            }

            @Override
            public Optional<HubSession.Slow> slow(PlayerId player, String action, String stakes, String text) {
                Supplier<String> work = names.once(player, () -> "called");
                broken[0] = true;
                return Optional.of(new HubSession.Slow("One moment.", work));
            }
        }));

        assertThatThrownBy(() -> hub.act("call")).hasMessage("cannot draw");

        assertFree();
    }

    // The two that need the game: they can only be read.
    @Test
    void theCommandAndTheHubDropWhatTheyCannotHandOver() throws IOException {
        for (String file : List.of("HxCommand", "HytaleHub")) {
            assertThat(Files.readString(Path.of(
                            "src/main/java/net/ofatech/helixcore/infrastructure/platforms/hytale/" + file + ".java")))
                    .as(file)
                    .contains("Droppable.drop(");
        }
    }
}
