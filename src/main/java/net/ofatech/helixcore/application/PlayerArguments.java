package net.ofatech.helixcore.application;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;

/** What a command's player argument means. */
public final class PlayerArguments {

    private PlayerArguments() {}

    /** An id, also of a player who is away, or else the name of one who is online; null for neither. */
    public static PlayerId byNameOrId(String player, Function<String, Optional<PlayerId>> online) {
        try {
            return PlayerId.of(UUID.fromString(player));
        } catch (IllegalArgumentException e) {
            return online.apply(player).orElse(null);
        }
    }

    /** @return the id of the known player with this name, whatever its case */
    public static Optional<PlayerId> known(String name, Map<PlayerId, String> names) {
        return names.entrySet().stream()
                .filter(entry -> entry.getValue().equalsIgnoreCase(name))
                .map(Map.Entry::getKey)
                .findFirst();
    }
}
