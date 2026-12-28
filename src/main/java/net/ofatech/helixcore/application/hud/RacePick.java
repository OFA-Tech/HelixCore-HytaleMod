package net.ofatech.helixcore.application.hud;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.RaceGifts;
import net.ofatech.helixcore.domain.model.power.Contribution;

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
     * @param colour the body part and the colour id this choice gives it, to draw as a swatch
     */
    public record Option(String id, String label, Optional<Contribution.Look> colour) {

        public Option(String id, String label) {
            this(id, label, Optional.empty());
        }
    }

    /**
     * What the picker shows now.
     *
     * @param info one line saying what is being picked
     * @param options the buttons, in order
     * @param gives what the race being looked at gives, a line each; empty before one is picked
     */
    public record View(String info, List<Option> options, List<String> gives) {}

    /**
     * What a race gives, ready to be said.
     *
     * @param traits each trait's value, resistances among them
     * @param abilities the names of the abilities
     * @param chance whether more is decided by chance
     */
    public record Preview(Map<String, Double> traits, List<String> abilities, boolean chance) {}

    public static Preview preview(
            RaceGifts gifts,
            Function<List<Contribution>, Map<String, Double>> combined,
            Function<String, String> abilityName) {
        Map<String, Double> traits = new java.util.LinkedHashMap<>(combined.apply(gifts.gives()));
        Map<String, Double> scales = gifts.scales();
        traits.replaceAll((id, value) -> value * scales.getOrDefault(id, scales.getOrDefault("*", 1.0)));
        return new Preview(
                traits,
                gifts.gives().stream()
                        .filter(Contribution.AbilityGrant.class::isInstance)
                        .map(given -> ((Contribution.AbilityGrant) given).abilityId())
                        .distinct()
                        .map(abilityName)
                        .toList(),
                gifts.chance());
    }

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

    private BiFunction<String, String, Optional<Contribution.Look>> colours = (gene, allele) -> Optional.empty();

    /** @param colours the colour an allele gives, asked by gene id and allele id */
    public RacePick colouredBy(BiFunction<String, String, Optional<Contribution.Look>> colours) {
        this.colours = colours;
        return this;
    }

    private BiFunction<String, Map<String, String>, Preview> previews =
            (race, picked) -> new Preview(Map.of(), List.of(), false);

    /** Makes this a race reset: what is lost is said, and Confirm has to be pressed twice. */
    public RacePick resetting(net.ofatech.helixcore.application.Confirmations twice) {
        this.twice = twice;
        return this;
    }

    private net.ofatech.helixcore.application.Confirmations twice;
    // Confirm was pressed once on this pick.
    private boolean asked;

    /** @param previews what a race gives, asked by race id and the alleles picked so far */
    public RacePick showing(BiFunction<String, Map<String, String>, Preview> previews) {
        this.previews = previews;
        return this;
    }

    private List<String> gives() {
        Preview preview = previews.apply(race.id(), choices);
        List<String> lines = new ArrayList<>();
        preview.traits()
                .forEach((id, value) -> lines.add(HubTabs.label(id) + ": "
                        + BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()));
        if (!preview.abilities().isEmpty()) {
            lines.add(Refusals.said(
                    player,
                    Text.key("helixcore.race.abilities", "Abilities: {names}")
                            .with("names", String.join(", ", preview.abilities()))));
        }
        if (preview.chance()) {
            lines.add(Refusals.said(player, Text.key("helixcore.race.chance", "Some of it is left to chance.")));
        }
        if (!lines.isEmpty()) {
            Text heading = blood.isEmpty()
                    ? Text.key("helixcore.race.gives", "{race} gives:")
                    : Text.key("helixcore.race.gives_alone", "{race} on its own gives:");
            lines.add(0, Refusals.said(player, heading.with("race", shown(race))));
        }
        return lines;
    }

    /** @return the first colour among what an allele gives, as a part and a colour id; size and model have none */
    public static Optional<Contribution.Look> colourOf(List<Contribution> gives) {
        return gives.stream()
                .filter(given -> given instanceof Contribution.Look look
                        && !look.feature().equals("scale")
                        && !look.feature().equals("model"))
                .map(given -> (Contribution.Look) given)
                .map(look -> {
                    // A whole part is written asset.colour or asset.colour.variant.
                    String[] parts = look.value().split("\\.");
                    return new Contribution.Look(look.feature(), parts.length > 1 ? parts[1] : parts[0]);
                })
                .findFirst();
    }

    public View view() {
        if (race == null) {
            return new View(
                    blood.isEmpty()
                            ? Refusals.said(
                                    player,
                                    twice != null
                                            ? Text.key(
                                                    "helixcore.race.reset_intro",
                                                    "Choosing a new race makes you lose your old race, genes and what they gave. Level, skills, creatures, groups and items stay. Closing this page changes nothing and keeps the item.")
                                            : Text.key(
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
                            .map(option -> new Option(option.id(), shown(option)))
                            .toList(),
                    List.of());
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
                            player,
                            twice == null
                                    ? Text.key("helixcore.race.forever", "This cannot be changed afterwards.")
                                    : Text.key(
                                            "helixcore.race.reset_lose",
                                            "You will lose your old race, genes and what they gave.")));
            if (asked) {
                words.append(' ')
                        .append(Refusals.said(
                                player,
                                Text.key(
                                        "helixcore.race.reset_again",
                                        "Press the button again within 30 seconds to do it.")));
            }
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
            return new View(words.toString(), options, gives());
        }
        String gene = pending().orElseThrow();
        return new View(
                Refusals.said(
                        player,
                        Text.key("helixcore.race.gene", "{race}: choose your {gene}.")
                                .with("race", shown(race), "gene", gene.substring(gene.indexOf(':') + 1))),
                ((Race.Chosen) race.loci().get(gene))
                        .options().stream()
                                .map(allele -> new Option(allele, allele, colours.apply(gene, allele)))
                                .toList(),
                gives());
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
                // Named by this page too: a first press on a page since closed does not count here.
                String what = System.identityHashCode(this) + names(",") + new java.util.TreeMap<>(choices);
                if (twice != null && !twice.confirmed(player, what)) {
                    asked = true;
                    return Optional.empty();
                }
                List<String> ids = new ArrayList<>(blood.stream().map(Race::id).toList());
                ids.add(race.id());
                return Optional.of(new Done(ids, Map.copyOf(choices)));
            }
            asked = false;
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

    private String shown(Race one) {
        return Refusals.said(player, one.nameText());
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
        List<String> names = new ArrayList<>(blood.stream().map(this::shown).toList());
        if (race != null) {
            names.add(shown(race));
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
