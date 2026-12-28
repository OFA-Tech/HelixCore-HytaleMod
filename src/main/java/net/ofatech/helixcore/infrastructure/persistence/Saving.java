package net.ofatech.helixcore.infrastructure.persistence;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.Save;

/** One store's saves. Anything that goes wrong is a failed save, told once until the store recovers. */
final class Saving {

    private final BiConsumer<String, Throwable> errors;
    // Files that are still there with older contents: the store has not recovered while one is.
    private final Set<Path> behind = new HashSet<>();
    private boolean told;

    Saving(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    /** @param json built in here, so that a value that cannot be written as JSON is a failed save too */
    synchronized boolean write(Save save, Supplier<String> json, String what, Path file) {
        Throwable cause;
        try {
            var written = save.write(json.get());
            if (written.isSuccess()) {
                forget(file);
                return true;
            }
            cause = new IllegalStateException(written.error().code());
        } catch (Exception | LinkageError e) {
            cause = e;
        }
        if (file != null && Files.exists(file)) {
            behind.add(file);
        }
        if (!told) {
            told = true;
            errors.accept("Could not save " + what + (file == null ? "" : " to " + file), cause);
        }
        return false;
    }

    /** A file that is gone, or written, holds nothing old any more. */
    synchronized void forget(Path file) {
        behind.remove(file);
        if (behind.isEmpty()) {
            told = false;
        }
    }

    synchronized boolean kept() {
        return !told;
    }
}
