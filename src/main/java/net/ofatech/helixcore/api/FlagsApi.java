package net.ofatech.helixcore.api;

import java.util.Set;

/**
 * Flags of the whole server: a floor cleared, a seal broken, an age begun. They are the progress everyone
 * shares. A skill node, a weapon stage or any other requirement can ask for one, and so can a condition.
 */
public interface FlagsApi {

    /**
     * Sets or clears a flag. Setting one that was clear fires the signal {@code flag:<name>} for every player
     * online, so a quest can count it.
     *
     * @return whether it changed
     */
    boolean set(String name, boolean on);

    boolean has(String name);

    /**
     * @return every flag that is set, in name order
     */
    Set<String> all();
}
