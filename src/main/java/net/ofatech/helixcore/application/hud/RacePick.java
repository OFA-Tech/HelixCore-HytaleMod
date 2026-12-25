package net.ofatech.helixcore.application.hud;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.genetics.Race;

/**
 * The steps of picking a race for a new character: the race, then each gene the race lets the player choose, then
 * a last look before it is final. Where the server allows mixed heritage, another bloodline can be added before
 * the last step. The page only shows what {@link #view} says and sends back what was clicked.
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
     * @param raceIds the races, in the order they were picked; more than one for mixed heritage
     * @param choices the allele picked for each gene the races let players choose, by gene id
     */
    public record Done(List<String> raceIds, Map<String, String> choices) {

        /** A pick of one race. */
        public Done(String raceId, Map<String, String> choices) {
            this(List.of(raceId), choices);
        }

        public Done {
            raceIds = List.copyOf(raceIds);
        }

        /**
         * @return the first race picked
         */
        public String raceId() {
            return raceIds.get(0);
        }
    }

    /** The button that makes the pick final. */
    public static final String CONFIRM = "!confirm";

    /** The button that goes back to the list of races and starts over. */
    public static final String BACK = "!back";

    /** The button that adds another bloodline to the one picked. */
    public static final String MORE = "!more";

    private final PlayerId player;
    private final List<Race> races;
    private final int most;
    private final Map<String, String> choices = new LinkedHashMap<>();
    // The bloodlines already settled on, when the character is of mixed heritage.
    private final List<Race> blood = new ArrayList<>();
    private Race race;

    /**
     * @param races the races to offer, in the order to show them
     */
    public RacePick(PlayerId player, List<Race> races) {
        this(player, races, 1);
    }

    /**
     * @param races the races to offer, in the order to show them
     * @param most how many races one character can be of: 1 for no mixing, 2 for hybrids, 3 for tribrids
     */
    public RacePick(PlayerId player, List<Race> races, int most) {
        this.player = player;
        this.races = List.copyOf(races);
        this.most = Math.max(1, most);
    }

    public View view() {
        if (race == null) {
            return new View(
                    blood.isEmpty()
                            ? Refusals.said(
                                    player,
                                    Text.key(
                                            "helixcore.race.intro",
                                            "Your race decides the DNA you start with. What you become after that is up to you."))
                            : Refusals.said(
                                    player,
                                    Text.key(
                                                    "helixcore.race.blood",
                                                    "Your blood so far: {names}. Choose another bloodline to mix with it.")
                                            .with("names", bloodlines())),
                    races.stream()
                            .filter(option -> !blood.contains(option))
                            .map(option -> new Option(option.id(), option.name()))
                            .toList());
        }
        if (pending().isEmpty()) {
            // The last step: a race is for good, so it is said once more and asked for.
            StringBuilder words = new StringBuilder(bloodlines());
            if (!race.description().isEmpty()) {
                words.append(": ").append(race.description());
            }
            if (!choices.isEmpty()) {
                words.append(' ')
                        .append(Refusals.said(
                                player,
                                Text.key("helixcore.race.chose", "You chose {choices}.")
                                        .with("choices", String.join(", ", choices.values()))));
            }
            words.append(' ')
                    .append(Refusals.said(
                            player, Text.key("helixcore.race.forever", "This cannot be changed afterwards.")));
            List<Option> options = new ArrayList<>();
            options.add(new Option(
                    CONFIRM,
                    Refusals.said(
                            player,
                            Text.key("helixcore.race.become", "Become {name}").with("name", names("-")))));
            if (blood.size() + 1 < most && blood.size() + 1 < races.size()) {
                options.add(new Option(
                        MORE, Refusals.said(player, Text.key("helixcore.race.add", "Add another bloodline"))));
            }
            options.add(
                    new Option(BACK, Refusals.said(player, Text.key("helixcore.race.back", "Choose another race"))));
            return new View(words.toString(), options);
        }
        String gene = pending().orElseThrow();
        return new View(
                Refusals.said(
                        player,
                        Text.key("helixcore.race.gene", "{race}: choose your {gene}.")
                                .with("race", race.name(), "gene", gene.substring(gene.indexOf(':') + 1))),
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
                    .filter(option -> option.id().equals(id) && !blood.contains(option))
                    .findFirst()
                    .orElse(null);
        } else if (pending().isEmpty()) {
            if (id.equals(CONFIRM)) {
                List<String> ids = new ArrayList<>(blood.stream().map(Race::id).toList());
                ids.add(race.id());
                return Optional.of(new Done(ids, Map.copyOf(choices)));
            }
            if (id.equals(MORE) && blood.size() + 1 < most) {
                blood.add(race);
                race = null;
            }
            if (id.equals(BACK)) {
                race = null;
                blood.clear();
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

    private String bloodlines() {
        List<String> names = List.of(names("\n").split("\n"));
        return names.stream()
                .reduce((first, second) -> Refusals.said(
                        player,
                        Text.key("helixcore.race.and", "{first} and {second}").with("first", first, "second", second)))
                .orElse("");
    }

    // The bloodlines settled on and the one being looked at, if one is, joined.
    private String names(String between) {
        List<String> names = new ArrayList<>(blood.stream().map(Race::name).toList());
        if (race != null) {
            names.add(race.name());
        }
        return String.join(between, names);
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
