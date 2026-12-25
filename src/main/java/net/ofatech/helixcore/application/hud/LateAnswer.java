package net.ofatech.helixcore.application.hud;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The answer to a slow press, given exactly once: on the page if it can still take it, else in chat. */
public final class LateAnswer {

    private LateAnswer() {}

    /** Runs the work and says its answer. An answer that cannot be sent is not called a failure of the work. */
    public static void say(
            Supplier<String> work, Consumer<String> chat, Supplier<String> failed, Consumer<Throwable> errors) {
        String said;
        try {
            said = work.get();
        } catch (Throwable broken) {
            errors.accept(broken);
            said = null;
        }
        try {
            chat.accept(said != null ? said : failed.get());
        } catch (Throwable unsent) {
            errors.accept(unsent);
        }
    }

    /**
     * @param slow runs the work
     * @param world runs what draws on the page
     * @param fallback runs a task a little later, for a world that took the drawing and never ran it
     * @param open whether the page is still there, asked in the world
     * @param failed what to say when the work failed or never started
     */
    public static void give(
            Supplier<String> work,
            Executor slow,
            Executor world,
            Executor fallback,
            BooleanSupplier open,
            Consumer<String> page,
            Consumer<String> chat,
            Supplier<String> failed,
            Consumer<Throwable> errors) {
        try {
            slow.execute(() -> {
                String said;
                try {
                    said = work.get();
                } catch (Throwable broken) {
                    errors.accept(broken);
                    chat.accept(failed.get());
                    return;
                }
                deliver(said, world, fallback, open, page, chat, errors);
            });
        } catch (Throwable refused) {
            Droppable.drop(work);
            errors.accept(refused);
            chat.accept(failed.get());
        }
    }

    private static void deliver(
            String said,
            Executor world,
            Executor fallback,
            BooleanSupplier open,
            Consumer<String> page,
            Consumer<String> chat,
            Consumer<Throwable> errors) {
        AtomicBoolean given = new AtomicBoolean();
        Runnable inChat = () -> {
            if (given.compareAndSet(false, true)) {
                chat.accept(said);
            }
        };
        try {
            world.execute(() -> {
                if (!given.compareAndSet(false, true)) {
                    // Chat had it: the page still says to wait.
                    if (open.getAsBoolean()) {
                        page.accept("");
                    }
                    return;
                }
                try {
                    if (open.getAsBoolean()) {
                        page.accept(said);
                        return;
                    }
                } catch (Throwable broken) {
                    errors.accept(broken);
                }
                chat.accept(said);
            });
            fallback.execute(inChat);
        } catch (Throwable refused) {
            inChat.run();
        }
    }
}
