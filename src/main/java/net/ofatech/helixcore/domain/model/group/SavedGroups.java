package net.ofatech.helixcore.domain.model.group;

import java.util.List;

/**
 * Everything about groups that is kept between server runs, saved together so its parts never disagree.
 *
 * @param groups every group
 * @param relations every relationship between two of them
 */
public record SavedGroups(List<Group> groups, List<Relation> relations) {

    public static final SavedGroups EMPTY = new SavedGroups(List.of(), List.of());

    public SavedGroups {
        groups = List.copyOf(groups);
        relations = List.copyOf(relations);
    }
}
