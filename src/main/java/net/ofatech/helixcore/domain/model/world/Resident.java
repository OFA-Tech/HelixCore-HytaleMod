package net.ofatech.helixcore.domain.model.world;

import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A townsperson who moves into a home once there is one free: a merchant, a healer, a trainer. There is one of
 * each on the server, and each takes one room.
 *
 * @param id unique id, such as {@code mymod:merchant}
 * @param name what players see
 * @param role the game's NPC role that is spawned for them
 * @param flag a flag of the server that must be set before they come, such as a boss beaten; empty for one who
 *     comes at once
 */
public record Resident(String id, String name, String role, String flag) {

    public Resident {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notBlank(role, "role");
        flag = flag == null ? "" : flag;
    }
}
