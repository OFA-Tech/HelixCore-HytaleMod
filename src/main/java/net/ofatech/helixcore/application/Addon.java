package net.ofatech.helixcore.application;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** One registration of another mod's code. Whatever it throws stops nobody else, and is logged once. */
public final class Addon {

    private final String name;
    private final BiConsumer<String, Throwable> errors;
    private final AtomicBoolean failed = new AtomicBoolean();

    /**
     * @param name what it is and whose, for the log
     * @param errors receives the first thing it throws
     */
    public Addon(String name, BiConsumer<String, Throwable> errors) {
        this.name = name;
        this.errors = errors;
    }

    public String name() {
        return name;
    }

    public void run(Runnable work) {
        ask(() -> {
            work.run();
            return true;
        });
    }

    /**
     * @return its answer; empty if it threw or answered null
     */
    public <T> Optional<T> ask(Supplier<T> question) {
        try {
            return Optional.ofNullable(question.get());
        } catch (RuntimeException | LinkageError e) {
            if (failed.compareAndSet(false, true)) {
                errors.accept("Something is wrong in " + name + "; this is logged once", e);
            }
            return Optional.empty();
        }
    }
}
