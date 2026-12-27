package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.hud.Theme;
import net.ofatech.helixcore.domain.ports.NoticeHud;

/** Draws a notice as one card at the top of the screen. */
public final class HytaleNotice implements NoticeHud {

    private static final String KEY = "HelixCore_Notice";

    private final Function<PlayerId, Theme> theme;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param theme each player's look, asked on every notice
     * @param errors receives what went wrong while drawing
     */
    public HytaleNotice(Function<PlayerId, Theme> theme, BiConsumer<String, Throwable> errors) {
        this.theme = theme;
        this.errors = errors;
    }

    @Override
    public void show(PlayerId player, String title, String body) {
        HytaleHuds.onWorldThread(player, errors, "a notice", (playerRef, hud) -> {
            Theme look = theme.apply(player);
            Card existing = hud.getCustomHud(KEY) instanceof Card shown ? shown : null;
            if (existing != null && existing.look.equals(look)) {
                existing.title = title;
                existing.body = body;
                UICommandBuilder commands = new UICommandBuilder();
                fill(commands, title, body);
                existing.update(false, commands);
                return;
            }
            if (existing != null) {
                hud.removeCustomHud(playerRef, KEY);
            }
            hud.addCustomHud(playerRef, new Card(playerRef, look, title, body));
        });
    }

    /** Builds a showing notice again if the player's look is no longer the one it was built with. */
    public void restyle(PlayerId player) {
        HytaleHuds.onWorldThread(player, errors, "a notice", (playerRef, hud) -> {
            Theme look = theme.apply(player);
            if (hud.getCustomHud(KEY) instanceof Card shown && !shown.look.equals(look)) {
                hud.removeCustomHud(playerRef, KEY);
                hud.addCustomHud(playerRef, new Card(playerRef, look, shown.title, shown.body));
            }
        });
    }

    @Override
    public void hide(PlayerId player) {
        HytaleHuds.onWorldThread(player, errors, "a notice", (playerRef, hud) -> hud.removeCustomHud(playerRef, KEY));
    }

    private static void fill(UICommandBuilder commands, String title, String body) {
        commands.set("#NoticeTitle.Text", title);
        commands.set("#NoticeBody.Text", body);
    }

    private final class Card extends CustomUIHud {

        private volatile String title;
        private volatile String body;
        private final Theme look;

        Card(PlayerRef playerRef, Theme look, String title, String body) {
            super(playerRef, KEY, 41);
            this.look = look;
            this.title = title;
            this.body = body;
        }

        @Override
        protected void build(UICommandBuilder commands) {
            commands.append(look.layout("Notice.ui"));
            fill(commands, title, body);
        }
    }
}
