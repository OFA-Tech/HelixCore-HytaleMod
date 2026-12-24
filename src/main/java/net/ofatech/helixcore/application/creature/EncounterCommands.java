package net.ofatech.helixcore.application.creature;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EncountersApi;
import net.ofatech.helixcore.api.EncountersApi.Running;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.Places;

/** What the encounter commands and the hub's Encounters tab do, and what they answer. */
public final class EncounterCommands {

    private final EncountersApi encounters;
    private final Places places;
    /** The runs each admin was last shown, in the order of their numbers. */
    private final Map<PlayerId, List<Running>> shown = new ConcurrentHashMap<>();

    public EncounterCommands(EncountersApi encounters, Places places) {
        this.encounters = encounters;
        this.places = places;
    }

    /** Lists the installed encounters and, with numbers, the running ones. */
    public String list(PlayerId admin) {
        List<Running> running = encounters.running();
        shown.put(admin, running);
        StringBuilder list = new StringBuilder(
                encounters.installed().isEmpty()
                        ? "No encounter is installed."
                        : "Installed: " + String.join(", ", encounters.installed()));
        if (running.isEmpty()) {
            list.append("\nNone is running.");
        }
        for (int i = 0; i < running.size(); i++) {
            list.append("\n")
                    .append(i + 1)
                    .append(". ")
                    .append(running.get(i).encounter())
                    .append(" in ")
                    .append(place(running.get(i)));
        }
        return list.toString();
    }

    /** Starts an encounter where the admin stands. */
    public String start(PlayerId admin, String encounter) {
        if (!encounters.installed().contains(encounter)) {
            return "There is no encounter " + encounter + ". Use /hx-encounters.";
        }
        Optional<Home.Spot> here = places.where(admin);
        if (here.isEmpty()) {
            return "You are not in a world.";
        }
        return encounters.start(encounter, here.get()).isPresent()
                ? "Started " + encounter + " here."
                : "Could not start " + encounter + ". The server log may say why.";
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
            return "There is no encounter " + number + " in the list you were shown. Use /hx-encounters.";
        }
        return stop(running.get(index));
    }

    public String stop(Running run) {
        return encounters.stop(run.run())
                ? "Stopped " + run.encounter() + "."
                : run.encounter() + " is no longer running.";
    }

    public static String place(Running run) {
        Home.Spot at = run.at();
        return at.world() + " at " + (long) Math.floor(at.x()) + ", " + (long) Math.floor(at.y()) + ", "
                + (long) Math.floor(at.z());
    }
}
