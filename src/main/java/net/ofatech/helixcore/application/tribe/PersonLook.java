package net.ofatech.helixcore.application.tribe;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The face, hair and clothes of a person of a race's camp. The game does not save the skin of an NPC, so it is saved
 * here with the body and put back each time the body loads.
 */
public final class PersonLook {

    /** The game role of a person: the body of a race that has no role of its own. */
    public static final String ROLE = "HelixCore_Person";

    /** The parts of a game skin, in the order they are saved. */
    public static final int PARTS = 20;

    private static final String VERSION = "1";

    /** @param save what to save with the body, or null when what is saved already says it */
    public record Restored<S>(S skin, String save) {}

    private final Runnable unreadable;
    private boolean told;

    /** @param unreadable told once, the first time a saved look cannot be used */
    public PersonLook(Runnable unreadable) {
        this.unreadable = unreadable;
    }

    /**
     * @param saved what was saved with the body, or null for a new body
     * @param build the skin these parts make, or empty when the game no longer has one of them
     * @param fresh a newly generated look, its parts {@link #PARTS} long
     */
    public <S> Restored<S> restore(
            String saved, Function<List<String>, Optional<S>> build, Supplier<List<String>> fresh) {
        if (saved != null) {
            Optional<S> kept = read(saved).flatMap(build);
            if (kept.isPresent()) {
                return new Restored<>(kept.get(), null);
            }
            tell();
        }
        List<String> parts = fresh.get();
        return new Restored<>(build.apply(parts).orElseThrow(), write(parts));
    }

    private synchronized void tell() {
        if (!told) {
            told = true;
            unreadable.run();
        }
    }

    // A part the skin does not wear is null, saved as nothing.
    static String write(List<String> parts) {
        StringBuilder text = new StringBuilder(VERSION);
        parts.forEach(part -> text.append(';').append(part == null ? "" : part));
        return text.toString();
    }

    static Optional<List<String>> read(String saved) {
        String[] split = saved.split(";", -1);
        if (split.length != PARTS + 1 || !split[0].equals(VERSION)) {
            return Optional.empty();
        }
        List<String> parts = new ArrayList<>();
        for (int i = 1; i < split.length; i++) {
            parts.add(split[i].isEmpty() ? null : split[i]);
        }
        return Optional.of(parts);
    }
}
