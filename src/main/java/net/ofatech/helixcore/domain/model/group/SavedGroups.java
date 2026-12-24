package net.ofatech.helixcore.domain.model.group;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything about groups that is kept between server runs, saved together so its parts never disagree.
 *
 * @param groups every group
 * @param relations every relationship between two of them
 * @param waiting by player: who has no main group for now
 * @param factions every faction
 */
public record SavedGroups(
        List<Group> groups, List<Relation> relations, Map<UUID, Waiting> waiting, List<Faction> factions) {

    public static final SavedGroups EMPTY = new SavedGroups(List.of(), List.of());

    /** No factions. */
    public SavedGroups(List<Group> groups, List<Relation> relations, Map<UUID, Waiting> waiting) {
        this(groups, relations, waiting, List.of());
    }

    /** Nobody waits for a main group. */
    public SavedGroups(List<Group> groups, List<Relation> relations) {
        this(groups, relations, Map.of());
    }

    public SavedGroups {
        groups = List.copyOf(groups);
        relations = List.copyOf(relations);
        waiting = Map.copyOf(waiting);
        factions = List.copyOf(factions);
    }
}
