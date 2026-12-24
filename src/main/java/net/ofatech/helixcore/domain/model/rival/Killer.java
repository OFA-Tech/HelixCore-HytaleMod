package net.ofatech.helixcore.domain.model.rival;

import java.util.Locale;
import java.util.UUID;

/**
 * A creature that killed a player, with what decides whether it may be taken out of the world. A rival's first body
 * is removed, so one that belongs to a fight or to someone must never become a rival.
 *
 * @param body its entity id
 * @param role the game's NPC role
 * @param level its level
 * @param spawnedFor whether an encounter or a player brought it into the world
 * @param boss whether it is a boss
 * @param tamed whether it is a tamed animal
 * @param instance whether it stands in a world made for one visit, such as a dungeon
 */
public record Killer(
        UUID body, String role, int level, boolean spawnedFor, boolean boss, boolean tamed, boolean instance) {

    private static final String ROLES = "/roles/";

    /**
     * The game marks neither bosses nor tamed animals. What an encounter's file names counts as a boss; for the rest
     * only the names of their files tell.
     *
     * @param file the role's file, with its folders
     * @param cast whether the file of an encounter names the role
     */
    public static Killer of(
            UUID body, String role, int level, String file, boolean cast, boolean spawnedFor, boolean instance) {
        String path = file.replace('\\', '/').toLowerCase(Locale.ROOT);
        String named = path.substring(path.lastIndexOf(ROLES) + 1) + " " + role.toLowerCase(Locale.ROOT);
        if (!path.contains(ROLES)) {
            named = role.toLowerCase(Locale.ROOT);
        }
        return new Killer(
                body, role, level, spawnedFor, cast || named.contains("boss"), named.contains("tamed"), instance);
    }

    /**
     * @return whether it belongs to nobody and to no fight, so it may be taken out of the world
     */
    public boolean free() {
        return !(spawnedFor || boss || tamed || instance);
    }
}
