package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;

/** The creatures each player has met and defeated. */
public interface BestiaryApi {

    /** How far a player got with one entry. It only goes up, until a reset. */
    enum Discovery {
        SEEN,
        DEFEATED
    }

    /**
     * One block of an entry's page.
     *
     * @param value the value of a {@link Kind#FACT}, otherwise {@code null}
     */
    record Part(Kind kind, Text text, Text value) {
        public enum Kind {
            HEADING,
            PARAGRAPH,
            FACT
        }
    }

    /**
     * @param id {@code mod:key}, at most 48 characters
     * @param group the heading the entry sits under
     * @param hint shown while the entry is unknown
     * @param roles the NPC roles that count for it
     * @param seen shown once seen
     * @param defeated shown once defeated; at most 40 parts in both lists together
     */
    record Entry(
            String id, Text name, Text group, Text hint, List<String> roles, List<Part> seen, List<Part> defeated) {
        public Entry {
            roles = List.copyOf(roles);
            seen = List.copyOf(seen);
            defeated = List.copyOf(defeated);
        }
    }

    /** Hears a change to what a player knows; empty means the entry is unknown again. */
    @FunctionalInterface
    interface Listener {
        void changed(PlayerId player, String entryId, Optional<Discovery> now);
    }

    /**
     * Adds an entry. Of several with one id, the higher priority is used. A role that two entries list counts for one of
     * them only.
     *
     * @return close it to take the entry out; what players know of it stays saved
     * @throws IllegalArgumentException if the id or the number of parts breaks a limit, or 500 entries are registered
     */
    Subscription register(String modId, int priority, Entry entry);

    /** The entries in use, by id. */
    Map<String, Entry> entries();

    /** What a player knows, by entry id, including entries whose mod is not loaded now. */
    Map<String, Discovery> of(PlayerId player);

    /**
     * Unlocks an entry for a player, who may be offline.
     *
     * @return false if there is no such entry or the player already got that far
     */
    boolean mark(PlayerId player, String entryId, Discovery discovery);

    /**
     * Makes an entry unknown to a player again.
     *
     * @return false if the player did not know it
     */
    boolean reset(PlayerId player, String entryId);

    Subscription onChange(Listener listener);
}
