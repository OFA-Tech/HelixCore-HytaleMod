package net.ofatech.helixcore.application.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** The order in which a stack is moved, numbered and written, and what each failure may answer. */
class MoveStepsTest {

    private final List<Throwable> errors = new ArrayList<>();
    private int held = 10;
    private int number = 4;
    private Runnable change = () -> held -= 3;
    private CompletableFuture<?> file = CompletableFuture.completedFuture(null);
    private boolean uncountable;

    private CompletableFuture<Boolean> run() {
        return MoveSteps.run(
                () -> {
                    if (uncountable && held != 10) {
                        throw new LinkageError("count");
                    }
                    return held;
                },
                () -> {
                    int old = number;
                    number = 5;
                    return () -> number = old;
                },
                change,
                () -> file,
                errors::add);
    }

    @Test
    void aMoveIsNumberedAndWritten() {
        change = () -> {
            assertThat(number).as("numbered before the change").isEqualTo(5);
            held -= 3;
        };

        assertThat(run()).isCompletedWithValue(true);
        assertThat(number).isEqualTo(5);
    }

    @Test
    void whenNothingChangedTheOldNumberIsBack() {
        change = () -> {};

        assertThat(run()).isCompletedWithValue(false);
        assertThat(number).isEqualTo(4);
    }

    @Test
    void anErrorAfterTheBagChangedIsNotNothingMoved() {
        change = () -> {
            held -= 3;
            throw new LinkageError("listener");
        };

        assertThat(run()).isCompletedWithValue(true);
        assertThat(errors).hasSize(1);
    }

    @Test
    void aFailingErrorHandlerChangesNothingAboutTheAnswer() {
        assertThat(MoveSteps.run(
                        () -> held,
                        () -> () -> {
                            throw new IllegalStateException("gone");
                        },
                        () -> {
                            held -= 3;
                            throw new LinkageError("listener");
                        },
                        () -> file,
                        error -> {
                            throw new IllegalStateException("log");
                        }))
                .isCompletedWithValue(true);
        assertThat(MoveSteps.run(
                        () -> held,
                        () -> () -> {
                            throw new IllegalStateException("gone");
                        },
                        () -> {},
                        () -> file,
                        error -> {
                            throw new IllegalStateException("log");
                        }))
                .isCompletedWithValue(false);
    }

    @Test
    void anErrorThatChangedNothingMovedNothing() {
        change = () -> {
            throw new LinkageError("listener");
        };

        assertThat(run()).isCompletedWithValue(false);
        assertThat(number).isEqualTo(4);
    }

    @Test
    void aBagThatCannotBeCountedAfterwardsLeavesTheMoveUncertain() {
        uncountable = true;

        assertThat(run()).isCompletedExceptionally();
    }

    @Test
    void aWriteThatThrowsLeavesTheMoveUncertain() {
        file = null;

        assertThat(run()).isCompletedExceptionally();
    }

    @Test
    void anOldNumberThatCannotBePutBackStillMeansNothingMoved() {
        assertThat(MoveSteps.run(
                        () -> held,
                        () -> () -> {
                            throw new IllegalStateException("gone");
                        },
                        () -> {},
                        () -> file,
                        errors::add))
                .isCompletedWithValue(false);
        assertThat(errors).hasSize(1);
    }
}
