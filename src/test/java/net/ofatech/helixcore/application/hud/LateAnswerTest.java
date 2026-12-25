package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class LateAnswerTest {

    private final List<String> page = new ArrayList<>();
    private final List<String> chat = new ArrayList<>();
    private final List<Throwable> errors = new ArrayList<>();
    private final List<Runnable> fallbacks = new ArrayList<>();
    private boolean open = true;
    private Executor slow = Runnable::run;
    private Executor world = Runnable::run;

    private void answer(Supplier<String> work) {
        LateAnswer.give(
                work, slow, world, fallbacks::add, () -> open, page::add, chat::add, () -> "failed", errors::add);
    }

    private void timeRunsOut() {
        fallbacks.forEach(Runnable::run);
    }

    @Test
    void theAnswerGoesOnTheOpenPageOnce() {
        answer(() -> "done");
        timeRunsOut();

        assertThat(page).containsExactly("done");
        assertThat(chat).isEmpty();
    }

    @Test
    void aClosedPageGetsItInChat() {
        open = false;
        answer(() -> "done");

        assertThat(page).isEmpty();
        assertThat(chat).containsExactly("done");
    }

    @Test
    void aWorldThatRefusesOrNeverRunsItLeavesItToChat() {
        world = task -> {
            throw new IllegalStateException("closing");
        };
        answer(() -> "refused");
        List<Runnable> queued = new ArrayList<>();
        world = queued::add;
        answer(() -> "dropped");
        timeRunsOut();
        queued.forEach(Runnable::run);

        assertThat(chat).containsExactly("refused", "dropped");
        assertThat(page).isEmpty();
    }

    @Test
    void workThatFailsInAnyWayOrNeverStartsIsSaidInChat() {
        List<Runnable> queued = new ArrayList<>();
        slow = queued::add;
        answer(() -> {
            throw new AssertionError("broken");
        });
        queued.forEach(Runnable::run);
        slow = task -> {
            throw new RejectedExecutionException("stopping");
        };
        answer(() -> "never");

        assertThat(chat).containsExactly("failed", "failed");
        assertThat(errors).hasSize(2);
    }
}
