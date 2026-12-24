package net.ofatech.helixcore.api;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Tells your code what happens to players. Get it with {@link HelixCoreApi#signals()}.
 *
 * <pre>{@code
 * signals.listen("mymod", "kill", event -> event.what().ifPresent(role -> remember(event.player(), role)));
 * }</pre>
 *
 * <p>A listener hears what already happened: it cannot change or cancel it. Listeners run one at a time, in order, on
 * a thread of their own, so go to the world's thread before you touch the game, and do not wait: a slow listener
 * delays all others. At most 1024 events wait. When that is full, new events are not told to listeners, and the log
 * names the mod that took the most time. So do not count anything that must be right with a listener: use a quest or
 * a flag, which never miss a signal.
 */
public interface SignalsApi {

    /**
     * @param modId your mod, for the log
     * @param signal the exact name of the signal, as in {@link ActionsApi#on}
     * @param listener what it throws is logged once and stops nobody else
     * @return close it when your mod stops
     */
    Subscription listen(String modId, String signal, Consumer<Event> listener);

    /** One signal. Everything optional is filled only where HelixCore knows it. */
    interface Event {

        /** The name of the signal. */
        String name();

        /** Whom it is about. */
        PlayerId player();

        /** How many. */
        int amount();

        /** The entity on the other side: who was hit or killed, or who hurt or killed the player. */
        Optional<PlayerId> other();

        /** The NPC role of the other side, or {@code player}. */
        Optional<String> what();

        /** The damage that was done, after resistances. */
        OptionalDouble damage();

        /** The id of the game's damage cause. */
        Optional<String> cause();

        /** The id of the item it is about. */
        Optional<String> item();
    }
}
