package net.ofatech.helixcore.domain.ports;

import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;

/** The NPCs in the world, for using and talking to them. Neither call waits for a world. */
public interface NpcWorld {

    /** The prompt for NPCs of this role may have changed: show, change or hide it on those that are loaded. */
    void promptChanged(String role);

    /**
     * @param found hears the role of the NPC, if it is in the player's world
     */
    void role(PlayerId player, PlayerId npc, Consumer<String> found);
}
