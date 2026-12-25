package net.ofatech.helixcore.application.contract;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** The order in which a platform changes a bag, numbers the move and writes the player. */
public final class MoveSteps {

    private MoveSteps() {}

    /**
     * Runs on the thread that owns the bag. Only what throws before the change may be thrown from here; afterwards
     * a failure never reads as "nothing moved", which would lose the stack or double it.
     *
     * @param count how many of the moving kind the bag holds
     * @param mark puts the move's number on the player and gives back how to put the old one back
     * @param change moves the stack
     * @param write saves the player
     * @return whether it moved and is written; fails when the bag may have changed and the file is uncertain
     */
    public static CompletableFuture<Boolean> run(
            IntSupplier count,
            Supplier<Runnable> mark,
            Runnable change,
            Supplier<CompletableFuture<?>> write,
            Consumer<Throwable> errors) {
        int before = count.getAsInt();
        Runnable unmark = mark.get();
        try {
            change.run();
        } catch (Throwable e) {
            // Whoever listens to the bag may throw after it changed, so only the count can tell.
            report(errors, e);
        }
        try {
            if (count.getAsInt() != before) {
                return write.get().thenApply(written -> true);
            }
        } catch (Throwable e) {
            return CompletableFuture.failedFuture(e);
        }
        try {
            // A number without its move would read as "moved" from the file if our own write then failed.
            unmark.run();
        } catch (Throwable e) {
            report(errors, e);
        }
        return CompletableFuture.completedFuture(false);
    }

    private static void report(Consumer<Throwable> errors, Throwable failure) {
        try {
            errors.accept(failure);
        } catch (Throwable ignored) {
            // A log that fails changes nothing about what moved.
        }
    }
}
