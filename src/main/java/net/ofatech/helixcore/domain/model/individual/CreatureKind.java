package net.ofatech.helixcore.domain.model.individual;

import java.time.Duration;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * A kind of adopted creature that another mod registers.
 *
 * @param id such as {@code mymod:dragon}
 * @param name what players read; give it a language key so each player reads their own
 * @param role the NPC role its bodies have; its level range is the one {@code api.creatures()} gives that role
 * @param returns whether players can bring a dead one back
 * @param returnAfter how long after death they can; null for the server's own wait
 * @param ownerMayRelease whether its owner may release it while it is alive or can still return
 */
public record CreatureKind(
        String id, Text name, String role, boolean returns, Duration returnAfter, boolean ownerMayRelease) {

    public CreatureKind {
        Guard.notBlank(id, "id");
        Guard.notNull(name, "name");
        Guard.notBlank(role, "role");
        if (returnAfter != null && returnAfter.isNegative()) {
            throw new IllegalArgumentException("the wait to return cannot be negative");
        }
    }
}
