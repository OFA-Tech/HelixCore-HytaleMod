package net.ofatech.helixcore.application.rival;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.RivalsApi;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;

/** What the rival commands and the hub's admin tab do, and what they answer. */
public final class RivalCommands {

    private final RivalsApi rivals;
    private final Function<UUID, String> names;
    private volatile BiFunction<PlayerId, Text, String> words = (player, text) -> text.fallbackText();
    /** The rivals each admin was last shown, in the order of their numbers. */
    private final Map<PlayerId, List<UUID>> shown = new ConcurrentHashMap<>();

    /**
     * @param names what to call a player; their id for one who is offline
     */
    public RivalCommands(RivalsApi rivals, Function<UUID, String> names) {
        this.rivals = rivals;
        this.names = names;
    }

    public void words(BiFunction<PlayerId, Text, String> translator) {
        words = translator;
    }

    /** Lists every rival with a number. */
    public String list(PlayerId admin) {
        List<Rival> all = rivals.all();
        shown.put(admin, all.stream().map(Rival::id).toList());
        if (all.isEmpty()) {
            return words.apply(admin, Text.key("helixcore.rival.none", "There are no rivals."));
        }
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            Rival rival = all.get(i);
            Text state = switch (rival.state()) {
                case State.Away away -> Text.key("helixcore.rival.state_away", "away");
                case State.Coming coming -> Text.key("helixcore.rival.state_coming", "on its way");
                case State.Out out -> Text.key("helixcore.rival.state_out", "out");
                case State.Ended ended -> Text.key("helixcore.rival.state_ended", "ended");
            };
            list.append(i == 0 ? "" : "\n")
                    .append(words.apply(
                            admin,
                            Text.key("helixcore.rival.row", "{number}. {name}, level {level}, hunts {player}: {state}")
                                    .with(
                                            "number", i + 1,
                                            "name", rivals.title(rival),
                                            "level", rival.level(),
                                            "player", player(rival),
                                            "state", words.apply(admin, state))));
        }
        return list.toString();
    }

    /**
     * @param number the number {@link #list} showed this admin, so a list that changed since cannot mean another rival
     */
    public String send(PlayerId admin, String number) {
        return numbered(admin, number, id -> send(admin, id));
    }

    /**
     * @param number the number {@link #list} showed this admin, so a list that changed since cannot mean another rival
     */
    public String end(PlayerId admin, String number) {
        return numbered(admin, number, id -> end(admin, id));
    }

    private String numbered(PlayerId admin, String number, Function<UUID, String> action) {
        List<UUID> listed = shown.getOrDefault(admin, List.of());
        int index;
        try {
            index = Integer.parseInt(number) - 1;
        } catch (NumberFormatException e) {
            index = -1;
        }
        return index < 0 || index >= listed.size()
                ? words.apply(
                        admin,
                        Text.key(
                                        "helixcore.rival.no_number",
                                        "There is no rival {number} in the list you were shown. Look at the list again.")
                                .with("number", number))
                : action.apply(listed.get(index));
    }

    public String send(PlayerId admin, UUID id) {
        Text said = known(id)
                .map(rival -> (rivals.send(id)
                                ? Text.key("helixcore.rival.sent", "{name} is on its way to {player}.")
                                : Text.key(
                                        "helixcore.rival.not_sent",
                                        "{name} cannot be sent now. Rivals must be switched on, its player online and willing, its kind still allowed, and no other rival of theirs out."))
                        .with("name", rivals.title(rival), "player", player(rival)))
                .orElse(Text.key("helixcore.rival.gone", "That rival is gone."));
        return words.apply(admin, said);
    }

    public String end(PlayerId admin, UUID id) {
        Text said = known(id)
                .map(rival -> {
                    String name = rivals.title(rival);
                    return (rivals.end(id)
                                    ? Text.key("helixcore.rival.ended", "Ended {name}.")
                                    : Text.key(
                                            "helixcore.rival.not_ended",
                                            "Could not end {name}. The server log may say why."))
                            .with("name", name);
                })
                .orElse(Text.key("helixcore.rival.gone", "That rival is gone."));
        return words.apply(admin, said);
    }

    /** Ends every rival of a player. */
    public String forget(PlayerId admin, PlayerId player) {
        rivals.forget(player);
        String name = names.apply(player.value());
        Text said = rivals.of(player).isEmpty()
                ? Text.key("helixcore.rival.forgotten", "{name} has no rivals any more.")
                : Text.key(
                        "helixcore.rival.not_forgotten",
                        "Could not end every rival of {name}. The server log may say why.");
        return words.apply(admin, said.with("name", name));
    }

    /**
     * @return what to call the player it hunts
     */
    public String player(Rival rival) {
        return names.apply(rival.player().value());
    }

    private Optional<Rival> known(UUID id) {
        return rivals.all().stream().filter(rival -> rival.id().equals(id)).findFirst();
    }
}
