package net.ofatech.helixcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class WaitedTest {

    private static final Duration SHORT = Duration.ofMillis(50);

    private final AtomicInteger ran = new AtomicInteger();

    @Test
    void workThatWasGivenUpDoesNothingWhenItsTurnComes() {
        List<Runnable> queued = new ArrayList<>();

        assertThat(Waited.on(queued::add, ran::incrementAndGet, -1, SHORT)).isEqualTo(-1);
        queued.forEach(Runnable::run);

        assertThat(ran).hasValue(0);
    }

    @Test
    void workThatHasBegunIsNeverReportedAsFailed() {
        CountDownLatch begun = new CountDownLatch(1);

        String answer = Waited.on(
                work -> new Thread(work).start(),
                () -> {
                    begun.countDown();
                    try {
                        new CountDownLatch(1).await(300, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                    return "done";
                },
                "failed",
                SHORT);

        assertThat(answer).isEqualTo("done");
    }

    @Test
    void workThatThrowsOrCannotBeQueuedAnswersAsAbsent() {
        assertThat(Waited.on(
                        Runnable::run,
                        () -> {
                            throw new IllegalStateException("no");
                        },
                        "absent",
                        SHORT))
                .isEqualTo("absent");
        assertThat(Waited.on(
                        work -> {
                            throw new IllegalStateException("closing");
                        },
                        () -> "done",
                        "absent",
                        SHORT))
                .isEqualTo("absent");
    }
}
