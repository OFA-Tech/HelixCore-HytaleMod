package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.SignalsApi.Event;
import net.ofatech.helixcore.application.progress.SignalService.Details;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class SignalServiceTest {

    @Test
    void aSignalIsListenedToOnlyWhileAModListensToIt() {
        SignalService service = new SignalService(Runnable::run, System::nanoTime, (message, error) -> {});
        assertThat(service.listens("hit")).isFalse();
        var listening = service.listen("mymod", "hit", event -> {});
        assertThat(service.listens("hit")).isTrue();
        assertThat(service.listens("hurt")).isFalse();
        listening.close();
        assertThat(service.listens("hit")).isFalse();
    }

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId WOLF = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    private final Deque<Runnable> queue = new ArrayDeque<>();
    private final List<String> heard = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private long now;
    private final SignalService signals =
            new SignalService(queue::add, () -> now, (message, error) -> errors.add(message));

    @Test
    void aListenerHearsItsSignalWithEverythingKnownAboutIt() {
        List<Event> events = new ArrayList<>();
        signals.listen("mymod", "kill", events::add);

        signals.tell(ANA, "kill", 1, new Details(WOLF, "Wolf", 7.0, "Physical", null));
        signals.tell(ANA, "kill:Wolf", 1, Details.NONE);
        assertThat(events).as("never on the thread that fired it").isEmpty();
        runAll();

        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.name()).isEqualTo("kill");
            assertThat(event.player()).isEqualTo(ANA);
            assertThat(event.amount()).isEqualTo(1);
            assertThat(event.other()).contains(WOLF);
            assertThat(event.what()).contains("Wolf");
            assertThat(event.damage()).hasValue(7);
            assertThat(event.cause()).contains("Physical");
            assertThat(event.item()).isEmpty();
        });
    }

    @Test
    void aSignalWithNothingMoreKnownHasEmptyDetails() {
        List<Event> events = new ArrayList<>();
        signals.listen("mymod", "level-up", events::add);
        signals.tell(ANA, "level-up", 2, Details.NONE);
        runAll();
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.amount()).isEqualTo(2);
            assertThat(event.other()).isEqualTo(Optional.empty());
            assertThat(event.damage()).isEqualTo(OptionalDouble.empty());
        });
    }

    @Test
    void nothingIsQueuedThatNobodyListensTo() {
        Subscription closed = signals.listen("mymod", "kill", noting("mymod"));
        signals.tell(ANA, "hit", 1, Details.NONE);
        assertThat(queue).isEmpty();
        closed.close();
        signals.tell(ANA, "kill", 1, Details.NONE);
        assertThat(queue).isEmpty();
    }

    @Test
    void aClosedListenerHearsNothingMoreNotEvenWhatWaits() {
        Subscription closed = signals.listen("one", "kill", noting("one"));
        signals.listen("two", "kill", noting("two"));
        signals.tell(ANA, "kill", 1, Details.NONE);
        closed.close();
        runAll();
        assertThat(heard).containsExactly("two kill 1");
    }

    @Test
    void aListenerThatThrowsIsLoggedOnceAndStopsNobodyElse() {
        signals.listen("broken", "kill", event -> {
            throw new NoClassDefFoundError("gone");
        });
        signals.listen("mymod", "kill", noting("mymod"));
        signals.tell(ANA, "kill", 1, Details.NONE);
        signals.tell(ANA, "kill", 2, Details.NONE);
        runAll();
        assertThat(heard).containsExactly("mymod kill 1", "mymod kill 2");
        assertThat(errors).singleElement().asString().contains("broken").contains("kill");
    }

    @Test
    void aFullQueueDropsTheNewEventsAndNamesTheSlowestModOnce() {
        signals.listen("quick", "kill", event -> now += 1);
        signals.listen("turtle", "kill", event -> now += 50);
        fill();
        queue.remove().run();
        signals.tell(ANA, "kill", 1, Details.NONE);
        assertThat(queue).as("one was done, so one more fits").hasSize(1024);
        assertThat(errors).isEmpty();

        signals.tell(ANA, "kill", 1, Details.NONE);
        signals.tell(ANA, "kill", 1, Details.NONE);
        assertThat(queue).hasSize(1024);
        assertThat(errors).singleElement().asString().contains("turtle").doesNotContain("quick");
        runAll();

        fill();
        queue.remove().run();
        fill();
        assertThat(errors).as("once for each mod").hasSize(1);
        runAll();
        signals.tell(ANA, "kill", 1, Details.NONE);
        assertThat(queue).as("there is room again").hasSize(1);
    }

    @Test
    void aListenerThatNeverEndsIsNamedWhileItStillRuns() {
        signals.listen("quick", "kill", event -> now += 5);
        signals.listen("stuck", "kill", event -> {
            now += 1000;
            // It is still running while a fight goes on.
            fill();
        });
        signals.tell(ANA, "kill", 1, Details.NONE);
        queue.remove().run();
        assertThat(queue).as("the running one counts too").hasSize(1023);
        assertThat(errors).singleElement().asString().contains("stuck");
    }

    @Test
    void timeFromBeforeTheQueueWasLastEmptyDoesNotCount() {
        Subscription old = signals.listen("old", "kill", event -> now += 1000);
        signals.tell(ANA, "kill", 1, Details.NONE);
        runAll();
        old.close();
        signals.listen("turtle", "kill", event -> now += 50);
        fill();
        queue.remove().run();
        fill();
        assertThat(errors).singleElement().asString().contains("turtle");
    }

    @Test
    void aServerThatStopsRefusesQuietly() {
        boolean[] stopping = {true};
        SignalService signals = new SignalService(
                work -> {
                    if (stopping[0]) {
                        throw new RejectedExecutionException();
                    }
                    queue.add(work);
                },
                () -> now,
                (message, error) -> errors.add(message));
        signals.listen("mymod", "kill", noting("mymod"));
        for (int i = 0; i < 2000; i++) {
            signals.tell(ANA, "kill", 1, Details.NONE);
        }
        assertThat(errors).isEmpty();

        stopping[0] = false;
        signals.tell(ANA, "kill", 1, Details.NONE);
        assertThat(queue).as("what was refused holds no place").hasSize(1);
    }

    @Test
    void aListenerMayWaitForAnotherThreadThatUsesTheSignals() {
        signals.listen("mymod", "kill", event -> {
            Thread other = new Thread(() -> {
                signals.listen("mymod", "death", noting("late"));
                signals.tell(ANA, "death", 1, Details.NONE);
            });
            other.start();
            try {
                other.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        signals.tell(ANA, "kill", 1, Details.NONE);
        runAll();
        assertThat(heard).containsExactly("late death 1");
    }

    // More than fits.
    private void fill() {
        for (int i = 0; i < 1100; i++) {
            signals.tell(ANA, "kill", 1, Details.NONE);
        }
    }

    private void runAll() {
        while (!queue.isEmpty()) {
            queue.remove().run();
        }
    }

    private java.util.function.Consumer<Event> noting(String name) {
        return event -> heard.add(name + " " + event.name() + " " + event.amount());
    }
}
