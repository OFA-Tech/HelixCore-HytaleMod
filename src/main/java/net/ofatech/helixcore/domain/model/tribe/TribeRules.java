package net.ofatech.helixcore.domain.model.tribe;

import java.util.Set;

/**
 * The settings for tribes.
 *
 * @param apart least distance between camps, and the width of a cell
 * @param spawnGap least distance from a world's spawn point
 * @param members how many a camp starts with
 */
public record TribeRules(
        boolean newCamps, Set<String> worlds, int campLimit, int apart, int spawnGap, int members, int trees) {

    public static final int CLAIM_MARGIN = 32;

    public TribeRules {
        worlds = Set.copyOf(worlds);
    }

    public static TribeRules standard() {
        return new TribeRules(true, Set.of("default"), 30, 200, 64, 4, 3);
    }

    /** Instances are refused whatever the list says. */
    public boolean allows(String world) {
        return worlds.contains(world) && !world.startsWith("instance-");
    }

    public TribeRules withNewCamps(boolean next) {
        return new TribeRules(next, worlds, campLimit, apart, spawnGap, members, trees);
    }

    public TribeRules withWorlds(Set<String> next) {
        return new TribeRules(newCamps, next, campLimit, apart, spawnGap, members, trees);
    }

    public TribeRules withCampLimit(int next) {
        return new TribeRules(newCamps, worlds, next, apart, spawnGap, members, trees);
    }

    public TribeRules withSpawnGap(int next) {
        return new TribeRules(newCamps, worlds, campLimit, apart, next, members, trees);
    }
}
