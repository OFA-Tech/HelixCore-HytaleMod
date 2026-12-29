package net.ofatech.helixcore.application.tribe;

import java.util.List;

/** Where worlds are, as far as the server can tell. */
public interface NativePlaces {

    String EARTH = "multiversaltale:earth";

    /** @return the id of the place the world is, then of everything that place is in; empty for a world that is none */
    List<String> of(String world);

    /** Whether a world or a place has this name, open or not. */
    boolean knows(String name);

    /** With no name the server knows, the normal worlds: those that are no place of their own, and Earth. */
    default boolean isNative(List<String> home, String world) {
        List<String> known = home.stream().filter(this::knows).toList();
        List<String> at = of(world);
        if (known.isEmpty()) {
            return at.isEmpty() || at.getFirst().equals(EARTH);
        }
        return known.contains(world) || at.stream().anyMatch(known::contains);
    }
}
