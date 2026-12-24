package net.ofatech.helixcore.infrastructure.persistence;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Reads what is saved on creatures, and reports each one that cannot be read only once. */
public final class CreatureSaves {

    private final BiConsumer<String, Throwable> errors;
    private final Set<UUID> reported = ConcurrentHashMap.newKeySet();

    public CreatureSaves(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    /**
     * @param text what is saved on the creature; blank for nothing yet
     */
    public CreatureSave read(UUID creature, String text) {
        return CreatureSave.read(text, (message, cause) -> {
            if (reported.add(creature)) {
                errors.accept("Creature " + creature + ": " + message, cause);
            }
        });
    }
}
