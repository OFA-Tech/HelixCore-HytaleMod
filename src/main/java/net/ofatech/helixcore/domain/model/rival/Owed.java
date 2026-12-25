package net.ofatech.helixcore.domain.model.rival;

import java.util.UUID;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/** A reward one player has coming for a rival beaten for good, kept until it can be paid. */
public record Owed(UUID rival, PlayerId player, String role, String name) {

    public Owed {
        Guard.notNull(rival, "rival");
        Guard.notNull(player, "player");
        Guard.notBlank(role, "role");
        Guard.notBlank(name, "name");
    }
}
