package net.ofatech.helixcore.domain.model.genetics;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A preset a player picks to start a character: it only decides the DNA they begin with. What they are afterwards
 * follows from that DNA and whatever changes it later.
 *
 * @param id unique id, for example {@code mymod:vampire}
 * @param name the name players see
 * @param loci how each gene of the starting DNA is filled, by gene id
 * @param description a sentence or two for the player who is about to pick it; may be empty
 */
public record Race(String id, String name, Map<String, Locus> loci, String description) {

    private static final Text HUMAN_NAME = Text.key("helixcore.race.human", "Human");

    /** The race that exists by itself: no genes, so a player of it carries no DNA. */
    public static final Race HUMAN = new Race("helixcore:human", HUMAN_NAME.fallbackText(), Map.of());

    private static final Text TRORK_NAME = Text.key("helixcore.race.trork", "Trork");

    // The numbers are Trork_Warrior's 61 health and speed 8 against the nine peoples' middle, 74 and 8.
    public static final Gene TRORK_GENE = Gene.of(
            "helixcore:trork",
            new Gene.Allele(
                    "trork",
                    0,
                    List.of(
                            new Contribution.Look("model", "HelixCore_Trork"),
                            new Contribution.TraitBonus("helixcore:max-health", -13))));

    public static final Race TRORK = new Race(
            "helixcore:trork", TRORK_NAME.fallbackText(), Map.of(TRORK_GENE.id(), new Fixed("trork", "trork")));

    /** The races HelixCore ships, as opposed to those of packs and mods. */
    public static final List<Race> SHIPPED = List.of(HUMAN, TRORK);

    /** The name to show: translated for HelixCore's own race, as written for one of a pack or mod. */
    public Text nameText() {
        return equals(HUMAN) ? HUMAN_NAME : equals(TRORK) ? TRORK_NAME : Text.of(name);
    }

    /** A race with no description. */
    public Race(String id, String name, Map<String, Locus> loci) {
        this(id, name, loci, "");
    }

    /**
     * @return this race with words for the player who is about to pick it
     */
    public Race withDescription(String words) {
        return new Race(id, name, loci, words);
    }

    /** How one gene of a new character is filled. */
    public sealed interface Locus {}

    /** Always these two alleles. */
    public record Fixed(String first, String second) implements Locus {}

    /**
     * Each of the two alleles is drawn on its own from weighted options, so rare alleles can hide in a character.
     *
     * @param weights the chance weight of each allele id; weights must be positive
     */
    public record Rolled(Map<String, Integer> weights) implements Locus {

        public Rolled {
            weights = Map.copyOf(new LinkedHashMap<>(Guard.notNull(weights, "weights")));
            if (weights.isEmpty() || weights.values().stream().anyMatch(weight -> weight <= 0)) {
                throw new DomainException("A rolled gene needs options with positive weights");
            }
        }
    }

    /**
     * The player picks one of the options and carries it twice; the first option is used when they pick nothing.
     *
     * @param options the allele ids to pick from
     */
    public record Chosen(List<String> options) implements Locus {

        public Chosen {
            options = List.copyOf(Guard.notNull(options, "options"));
            if (options.isEmpty()) {
                throw new DomainException("A chosen gene needs at least one option");
            }
        }
    }

    public Race {
        description = description == null ? "" : description;
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        loci = Map.copyOf(Guard.notNull(loci, "loci"));
    }
}
