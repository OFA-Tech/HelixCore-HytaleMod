package net.ofatech.helixcore.application.genetics;

import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Refusals;

/** Tells a player what radiation does to their genes, and keeps each change in History. */
public final class GeneNews implements GeneChanges.Told {

    private final NotificationsApi notifications;
    private final HistoryApi history;
    private final Function<PlayerId, Set<String>> visible;

    private final Function<PlayerId, String> names;
    private final Consumer<String> errors;

    public GeneNews(
            NotificationsApi notifications,
            HistoryApi history,
            Function<PlayerId, Set<String>> visible,
            Function<PlayerId, String> names,
            Consumer<String> errors) {
        this.names = names;
        this.errors = errors;
        this.notifications = notifications;
        this.history = history;
        this.visible = visible;
    }

    @Override
    public void warn(PlayerId player) {
        say(player, Text.key("helixcore.genes.may_change", "Your genes may change. Medicine prevents it."));
    }

    @Override
    public void changed(PlayerId player, GeneticsService.GeneChanged change) {
        say(
                player,
                visible.apply(player).contains(change.gene())
                        ? Text.key("helixcore.genes.changed", "Radiation changed your gene {gene}.")
                                .with("gene", change.gene())
                        : Text.key("helixcore.genes.hidden_changed", "Radiation changed one of your hidden genes."));
        // For admins only: it names genes the player has not discovered.
        Result<Long> kept = history.record(
                "OFATech:HelixCore",
                Optional.empty(),
                names.apply(player) + " " + change.gene(),
                Text.key("helixcore.genes.history", "Radiation changed a gene"),
                change.before().first() + ", " + change.before().second(),
                change.after().first() + ", " + change.after().second(),
                true);
        if (!kept.isSuccess()) {
            errors.accept("History did not keep a gene change: " + kept.error().code());
        }
    }

    private void say(PlayerId player, Text text) {
        notifications.message(player, Refusals.said(player, text));
    }
}
