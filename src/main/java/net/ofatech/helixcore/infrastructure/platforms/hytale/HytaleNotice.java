package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.hud.Theme;
import net.ofatech.helixcore.domain.ports.NoticeHud;

/** Draws a notice as one card at the top of the screen. */
public final class HytaleNotice implements NoticeHud {

    private static final String KEY = "HelixCore_Notice";

    private final Supplier<Theme> theme;
    private final BiConsumer<String, Throwable> errors;

    /**
     * @param theme the look to draw with, asked on every notice
     * @param errors receives what went wrong while drawing
     */
    public HytaleNotice(Supplier<Theme> theme, BiConsumer<String, Throwable> errors) {
        this.theme = theme;
        this.errors = errors;
    }

    @Override
    public void show(PlayerId player, String title, String body) {
        HytaleHuds.onWorldThread(player, errors, "a notice", (playerRef, hud) -> {
            if (hud.getCustomHud(KEY) instanceof Card existing) {
                existing.title = title;
                existing.body = body;
                UICommandBuilder commands = new UICommandBuilder();
                fill(commands, title, body);
                existing.update(false, commands);
            } else {
                hud.addCustomHud(playerRef, new Card(playerRef, title, body));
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

        Card(PlayerRef playerRef, String title, String body) {
            super(playerRef, KEY, 41);
            this.title = title;
            this.body = body;
        }

        @Override
        protected void build(UICommandBuilder commands) {
            commands.append(theme.get().layout("Notice.ui"));
            fill(commands, title, body);
        }
    }
}
