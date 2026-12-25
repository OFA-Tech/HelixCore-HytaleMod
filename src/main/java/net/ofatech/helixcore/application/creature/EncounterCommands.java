package net.ofatech.helixcore.application.creature;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.EncountersApi;
import net.ofatech.helixcore.api.EncountersApi.Running;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.Places;

/** What the encounter commands and the hub's Encounters tab do, and what they answer. */
public final class EncounterCommands {

    private final EncountersApi encounters;
    private final Places places;
    private final BiConsumer<PlayerId, String> tell;
    /** The runs each admin was last shown, in the order of their numbers. */
    private final Map<PlayerId, List<Running>> shown = new ConcurrentHashMap<>();

    /**
     * @param tell says something to a player in chat, from any thread; used for an answer that came later
     */
    public EncounterCommands(EncountersApi encounters, Places places, BiConsumer<PlayerId, String> tell) {
        this.encounters = encounters;
        this.places = places;
        this.tell = tell;
    }

    /** Lists the installed encounters and, with numbers, the running ones. */
    public String list(PlayerId admin) {
        List<Running> running = encounters.running();
        shown.put(admin, running);
        StringBuilder list = new StringBuilder(
                encounters.installed().isEmpty()
                        ? Refusals.said(
                                admin, Text.key("helixcore.encounter.none_installed", "No encounter is installed."))
                        : Refusals.said(
                                admin,
                                Text.key("helixcore.encounter.installed", "Installed: {list}")
                                        .with("list", String.join(", ", encounters.installed()))));
        if (running.isEmpty()) {
            list.append('\n')
                    .append(Refusals.said(admin, Text.key("helixcore.encounter.none_running", "None is running.")));
        }
        for (int i = 0; i < running.size(); i++) {
            list.append("\n")
                    .append(i + 1)
                    .append(". ")
                    .append(Refusals.said(
                            admin,
                            Text.key("helixcore.encounter.line", "{name} in {place}")
                                    .with("name", running.get(i).encounter(), "place", place(admin, running.get(i)))));
        }
        return list.toString();
    }

    /** Starts an encounter where the admin stands. */
    public String start(PlayerId admin, String encounter) {
        if (!encounters.installed().contains(encounter)) {
            return Refusals.said(
                    admin,
                    Text.key("helixcore.encounter.unknown", "There is no encounter {name}. See the Encounters tab.")
                            .with("name", encounter));
        }
        Optional<Home.Spot> here = places.where(admin);
        if (here.isEmpty()) {
            return Refusals.said(admin, Text.key("helixcore.encounter.no_world", "You are not in a world."));
        }
        return answer(
                admin,
                encounters
                        .start(encounter, here.get())
                        .thenApply(run -> run.isPresent()
                                ? Refusals.said(
                                        admin,
                                        Text.key("helixcore.encounter.started", "Started {name} here.")
                                                .with("name", encounter))
                                : Refusals.said(
                                        admin,
                                        Text.key(
                                                        "helixcore.encounter.not_started",
                                                        "Could not start {name}. The server log may say why.")
                                                .with("name", encounter))),
                Refusals.said(
                        admin,
                        Text.key(
                                        "helixcore.encounter.asked_start",
                                        "Asked {world} to start {name}. The answer comes in chat.")
                                .with("world", here.get().world(), "name", encounter)));
    }

    /**
     * @param number the number {@link #list} showed this admin, so a list that changed since cannot stop another run
     */
    public String stop(PlayerId admin, String number) {
        List<Running> running = shown.getOrDefault(admin, List.of());
        int index;
        try {
            index = Integer.parseInt(number) - 1;
        } catch (NumberFormatException e) {
            index = -1;
        }
        if (index < 0 || index >= running.size()) {
            return Refusals.said(
                    admin,
                    Text.key(
                                    "helixcore.encounter.no_number",
                                    "There is no encounter {number} in the list you were shown. Look at the list again.")
                            .with("number", number));
        }
        return stop(admin, running.get(index));
    }

    public String stop(PlayerId admin, Running run) {
        return answer(
                admin,
                encounters
                        .stop(run.run())
                        .thenApply(stopped -> stopped
                                ? Refusals.said(
                                        admin,
                                        Text.key("helixcore.encounter.stopped", "Stopped {name}.")
                                                .with("name", run.encounter()))
                                : Refusals.said(
                                        admin,
                                        Text.key("helixcore.encounter.not_running", "{name} is no longer running.")
                                                .with("name", run.encounter()))),
                Refusals.said(
                        admin,
                        Text.key(
                                        "helixcore.encounter.asked_stop",
                                        "Asked {world} to stop {name}. The answer comes in chat.")
                                .with("world", run.at().world(), "name", run.encounter())));
    }

    private String answer(PlayerId admin, CompletableFuture<String> answer, String asked) {
        if (answer.isDone()) {
            return answer.join();
        }
        answer.thenAccept(text -> tell.accept(admin, text));
        return asked;
    }

    public static String place(PlayerId reader, Running run) {
        Home.Spot at = run.at();
        return Refusals.said(
                reader,
                Text.key("helixcore.encounter.place", "{world} at {x}, {y}, {z}")
                        .with(
                                "world",
                                at.world(),
                                "x",
                                (long) Math.floor(at.x()),
                                "y",
                                (long) Math.floor(at.y()),
                                "z",
                                (long) Math.floor(at.z())));
    }
}
