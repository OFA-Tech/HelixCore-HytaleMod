package net.ofatech.helixcore.domain.model.group;

import java.util.HashMap;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * Groups joined into one. A faction has no players of its own and gives no bonuses.
 *
 * @param id unique id, starting with {@code faction:}
 * @param name what players call it
 * @param lead the id of the member group that decides for it
 * @param joined by group id: every member group, and since which second
 */
public record Faction(String id, String name, String lead, Map<String, Long> joined) {

    public Faction {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notBlank(lead, "lead");
        joined = Map.copyOf(Guard.notNull(joined, "joined"));
        if (!joined.containsKey(lead)) {
            throw new DomainException("Faction " + id + " is led by a group that is not in it");
        }
    }

    public Faction with(String groupId, long at) {
        Map<String, Long> next = new HashMap<>(joined);
        next.put(groupId, at);
        return new Faction(id, name, lead, next);
    }

    /** Without that group; when it led, the longest-standing one left leads,
     * and of those that joined at the same moment the one with the lowest id. At least one must be left. */
    public Faction without(String groupId) {
        Map<String, Long> next = new HashMap<>(joined);
        next.remove(groupId);
        String heir = next.containsKey(lead)
                ? lead
                : next.entrySet().stream()
                        .min(Map.Entry.<String, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                        .map(Map.Entry::getKey)
                        .orElse(lead);
        return new Faction(id, name, heir, next);
    }

    public Faction ledBy(String groupId) {
        return new Faction(id, name, groupId, joined);
    }

    /**
     * An offer to join, or to found a faction together.
     *
     * @param from the group that offers
     * @param to the group that may accept
     * @param factionId the faction to join; blank when the two would found one
     * @param name the faction's name
     */
    public record Invite(String from, String to, String factionId, String name) {}

    /**
     * Something that happened to a faction.
     *
     * @param step what happened
     * @param faction as it is now; for one that ended, as it was before
     * @param groupId the group that founded with the other, joined, left or took the lead; blank when the whole
     *     faction ended by an admin
     */
    public record Change(Step step, Faction faction, String groupId) {

        public enum Step {
            FOUNDED,
            JOINED,
            LEFT,
            LEAD,
            ENDED
        }
    }
}
