package net.ofatech.helixcore.application.hud;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.helixcore.domain.model.genetics.Race;

/**
 * The steps of picking a race: the race first, then one allele for each gene the race lets the player choose.
 * One per open picker; not thread-safe.
 */
public final class RacePick {

    /**
     * One button.
     *
     * @param id what a click on it sends to {@link #click}
     * @param label the text on it
     */
    public record Option(String id, String label) {}

    /**
     * What the picker shows now.
     *
     * @param info one line saying what is being picked
     * @param options the buttons, in order
     */
    public record View(String info, List<Option> options) {}

    /**
     * The finished pick.
     *
     * @param raceId the race
     * @param choices the allele picked for each gene the race lets players choose, by gene id
     */
    public record Done(String raceId, Map<String, String> choices) {}

    private final List<Race> races;
    private final Map<String, String> choices = new LinkedHashMap<>();
    private Race race;

    /** The button that makes the pick final. */
    public static final String CONFIRM = "!confirm";

    /** The button that goes back to the list of races. */
    public static final String BACK = "!back";

    /**
     * @param races the races to offer, in the order to show them
     */
    public RacePick(List<Race> races) {
        this.races = List.copyOf(races);
    }

    public View view() {
        if (race == null) {
            return new View(
                    "Your race decides the DNA you start with. What you become after that is up to you.",
                    races.stream()
                            .map(option -> new Option(option.id(), option.name()))
                            .toList());
        }
        if (pending().isEmpty()) {
            // The last step: a race is for good, so it is said once more and asked for.
            StringBuilder words = new StringBuilder(race.name());
            if (!race.description().isEmpty()) {
                words.append(": ").append(race.description());
            }
            if (!choices.isEmpty()) {
                words.append(" You chose ")
                        .append(String.join(", ", choices.values()))
                        .append('.');
            }
            words.append(" This cannot be changed afterwards.");
            return new View(
                    words.toString(),
                    List.of(new Option(CONFIRM, "Become " + race.name()), new Option(BACK, "Choose another race")));
        }
        String gene = pending().orElseThrow();
        return new View(
                race.name() + ": choose your " + gene.substring(gene.indexOf(':') + 1) + ".",
                ((Race.Chosen) race.loci().get(gene))
                        .options().stream()
                                .map(allele -> new Option(allele, allele))
                                .toList());
    }

    /**
     * @param id the id of the button clicked; one that is not showing changes nothing
     * @return the finished pick once it is confirmed, else empty and {@link #view} has the next step
     */
    public Optional<Done> click(String id) {
        if (race == null) {
            race = races.stream()
                    .filter(option -> option.id().equals(id))
                    .findFirst()
                    .orElse(null);
        } else if (pending().isEmpty()) {
            if (id.equals(CONFIRM)) {
                return Optional.of(new Done(race.id(), Map.copyOf(choices)));
            }
            if (id.equals(BACK)) {
                race = null;
                choices.clear();
            }
        } else {
            pending()
                    .filter(gene ->
                            ((Race.Chosen) race.loci().get(gene)).options().contains(id))
                    .ifPresent(gene -> choices.put(gene, id));
        }
        return Optional.empty();
    }

    // Genes in id order, so the steps come in the same order every time; one option is no choice.
    private Optional<String> pending() {
        return race.loci().entrySet().stream()
                .filter(locus -> locus.getValue() instanceof Race.Chosen chosen
                        && chosen.options().size() > 1
                        && !choices.containsKey(locus.getKey()))
                .map(Map.Entry::getKey)
                .sorted()
                .findFirst();
    }
}
