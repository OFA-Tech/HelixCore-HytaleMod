package net.ofatech.helixcore.application.hud;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.api.ThemesApi;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.event.ThemeChosen;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.hud.Theme;

/** Which of HelixCore's looks each player gets, taken from the look they have in ControlCore. */
public final class HudLooks {

    private static final SettingId DEFAULT_LOOK = new SettingId("controlcore", "default-theme");

    private final ThemesApi themes;
    private volatile Theme fallback = Theme.GRIMOIRE;

    public HudLooks(ThemesApi themes) {
        this.themes = themes;
    }

    /** The player's look; Slate, another mod's look and a failed lookup get the fallback. */
    public Theme of(PlayerId player) {
        try {
            return switch (themes.of(player).id()) {
                case "grimoire" -> Theme.GRIMOIRE;
                case "blood-moon" -> Theme.BLOOD_MOON;
                case "azure" -> Theme.TENSURA;
                default -> fallback;
            };
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /** The look of players whose ControlCore look is none of HelixCore's; nothing is saved. */
    public void fallback(Theme next) {
        fallback = Objects.requireNonNull(next, "theme");
    }

    /**
     * Saves ControlCore's default look with the admin's own rights.
     *
     * @return empty for a name that is not grimoire, bloodmoon or tensura
     */
    public Optional<Result<Void>> serverDefault(PlayerId admin, String name) {
        String id = switch (name.toLowerCase(Locale.ROOT)) {
            case "grimoire" -> "grimoire";
            case "bloodmoon" -> "blood-moon";
            case "tensura" -> "azure";
            default -> null;
        };
        return Optional.ofNullable(id).map(known -> themes.actingFor(admin).setServerDefault(known));
    }

    /**
     * Redraws one player who chose a look, and everyone online when the server's default changes, which sends no
     * {@link ThemeChosen}.
     */
    public Subscription follow(
            ControlCoreEvents events, Supplier<? extends Iterable<PlayerId>> online, Consumer<PlayerId> redraw) {
        Subscription chosen = events.subscribe(ThemeChosen.class, event -> redraw.accept(event.player()));
        Subscription standard = events.subscribe(SettingChanged.class, event -> {
            if (event.id().equals(DEFAULT_LOOK)) {
                online.get().forEach(redraw);
            }
        });
        return () -> {
            chosen.close();
            standard.close();
        };
    }
}
