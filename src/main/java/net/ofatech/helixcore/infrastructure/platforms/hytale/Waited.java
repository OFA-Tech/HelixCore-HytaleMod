package net.ofatech.helixcore.infrastructure.platforms.hytale;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** Work handed to another thread and waited for. */
final class Waited {

    private Waited() {}

    /**
     * Runs the work on the other thread and waits. Work that has not begun within {@code patience} is given up and
     * does nothing when its turn comes; work that has begun is waited for, so its answer is never lost. One atomic
     * state decides which of the two it is.
     *
     * @return the work's answer, or {@code absent} when it was given up, could not be queued or threw
     */
    static <T> T on(Executor where, Supplier<T> work, T absent, Duration patience) {
        AtomicBoolean taken = new AtomicBoolean();
        CompletableFuture<T> answer;
        try {
            answer = CompletableFuture.supplyAsync(() -> taken.compareAndSet(false, true) ? work.get() : absent, where);
        } catch (RuntimeException e) {
            return absent;
        }
        try {
            return answer.get(patience.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            return absent;
        } catch (TimeoutException e) {
            // Decided below.
        }
        if (taken.compareAndSet(false, true)) {
            return absent;
        }
        try {
            return answer.join();
        } catch (CompletionException e) {
            return absent;
        }
    }
}
