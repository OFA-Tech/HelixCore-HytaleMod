package net.ofatech.helixcore.application.power;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Who has been sent the light of dark vision, which only they see. */
public final class DarkVisionLights {

    public enum Change {
        NONE,
        SEND,
        REMOVE
    }

    private final Set<UUID> lit = ConcurrentHashMap.newKeySet();

    /** A light the player really carries replaced the lent one. */
    public void ownLight(UUID player) {
        lit.remove(player);
    }

    /**
     * @param sees whether their traits give dark vision
     * @param shownAnew whether the game is showing them their own body afresh, which drops what was added to it
     */
    public Change change(UUID player, boolean sees, boolean shownAnew) {
        if (sees) {
            return lit.add(player) || shownAnew ? Change.SEND : Change.NONE;
        }
        return lit.remove(player) ? Change.REMOVE : Change.NONE;
    }
}
