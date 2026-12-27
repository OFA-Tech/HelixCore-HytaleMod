package net.ofatech.helixcore.application.hud;

import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;

/** One tab per player, kept between calls and dropped when the player leaves. */
public final class PlayerTabs {

    private final Supplier<HubSession.Tab> fresh;
    private final java.util.Map<PlayerId, HubSession.Tab> tabs;

    public PlayerTabs(Supplier<HubSession.Tab> fresh) {
        this.fresh = fresh;
        this.tabs = new java.util.concurrent.ConcurrentHashMap<>();
    }

    /** The player's tab: the same one every time until {@link #forget}. */
    public HubSession.Tab of(PlayerId player) {
        return tabs.computeIfAbsent(player, p -> fresh.get());
    }

    /** Drops the player's tab; a rejoining player starts fresh. */
    public void forget(PlayerId player) {
        tabs.remove(player);
    }
}
