package net.ofatech.helixcore.application.rival;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.RivalsApi;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;

/** What the rival commands and the hub's admin tab do, and what they answer. */
public final class RivalCommands {

    private static final String GONE = "That rival is gone.";

    private final RivalsApi rivals;
    private final Function<UUID, String> names;
    /** The rivals each admin was last shown, in the order of their numbers. */
    private final Map<PlayerId, List<UUID>> shown = new ConcurrentHashMap<>();

    /**
     * @param names what to call a player; their id for one who is offline
     */
    public RivalCommands(RivalsApi rivals, Function<UUID, String> names) {
        this.rivals = rivals;
        this.names = names;
    }

    /** Lists every rival with a number. */
    public String list(PlayerId admin) {
        List<Rival> all = rivals.all();
        shown.put(admin, all.stream().map(Rival::id).toList());
        if (all.isEmpty()) {
            return "There are no rivals.";
        }
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            Rival rival = all.get(i);
            list.append(i == 0 ? "" : "\n")
                    .append(i + 1)
                    .append(". ")
                    .append(rivals.title(rival))
                    .append(", level ")
                    .append(rival.level())
                    .append(", hunts ")
                    .append(player(rival))
                    .append(": ")
                    .append(
                            switch (rival.state()) {
                                case State.Away away -> "away";
                                case State.Coming coming -> "on its way";
                                case State.Out out -> "out";
                                case State.Ended ended -> "ended";
                            });
        }
        return list.toString();
    }

    /**
     * @param number the number {@link #list} showed this admin, so a list that changed since cannot mean another rival
     */
    public String send(PlayerId admin, String number) {
        return numbered(admin, number, this::send);
    }

    /**
     * @param number the number {@link #list} showed this admin, so a list that changed since cannot mean another rival
     */
    public String end(PlayerId admin, String number) {
        return numbered(admin, number, this::end);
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
                ? "There is no rival " + number + " in the list you were shown. Use /hx-rivals."
                : action.apply(listed.get(index));
    }

    public String send(UUID id) {
        return known(id)
                .map(rival -> rivals.send(id)
                        ? rivals.title(rival) + " is on its way to " + player(rival) + "."
                        : rivals.title(rival) + " cannot be sent now. Rivals must be switched on, its player online and"
                                + " willing, its kind still allowed, and no other rival of theirs out.")
                .orElse(GONE);
    }

    public String end(UUID id) {
        return known(id)
                .map(rival -> rivals.end(id)
                        ? "Ended " + rivals.title(rival) + "."
                        : "Could not end " + rivals.title(rival) + ". The server log may say why.")
                .orElse(GONE);
    }

    /** Ends every rival of a player. */
    public String forget(PlayerId player) {
        rivals.forget(player);
        String name = names.apply(player.value());
        return rivals.of(player).isEmpty()
                ? name + " has no rivals any more."
                : "Could not end every rival of " + name + ". The server log may say why.";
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
