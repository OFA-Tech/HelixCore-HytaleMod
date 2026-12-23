package net.ofatech.helixcore.domain.model.genetics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A kind of creature a player can be. A species is a rule over species tags: a player is of it while they have
 * all of its tags, which come from their expressed genes. So nothing says "this player is a vampire"; their
 * genes do, and what they are changes when their genes or the expression of them changes.
 *
 * <p>Mixed blood follows from that. A player with the tags of two species is both and keeps everything of
 * both. A species registered for the two tags together names the mix, as a hybrid, and says only how the mix
 * differs: what it adds ({@code gives}) and what it takes away ({@code removes}). Nothing of the bloodlines
 * has to be written again. The same holds for three, four or any number.
 *
 * @param id unique id, for example {@code mymod:hybrid}
 * @param name the name players see
 * @param tags the species tags a player needs, all of them
 * @param gives what a player has for being of it, on top of what their genes and their other species give
 * @param removes ids of what a player of it does not have, whatever would give it: a trait, an ability, an
 *     energy, a look or a trail. A hybrid that does not burn in the sun removes the trait that burns
 * @param scales what a player of it has more or less of: a factor for a trait's total, by trait id, with
 *     {@code *} for every trait not named. Whether mixed blood is weaker or stronger is the author's to say:
 *     {@code {"*": 0.5}} halves a hybrid, {@code {"mymod:fury": 2}} doubles one trait
 */
public record Species(
        String id,
        String name,
        Set<String> tags,
        List<Contribution> gives,
        List<String> removes,
        java.util.Map<String, Double> scales) {

    /** A species that scales nothing. */
    public Species(String id, String name, Set<String> tags, List<Contribution> gives, List<String> removes) {
        this(id, name, tags, gives, removes, java.util.Map.of());
    }

    /** A species that adds and removes nothing of its own. */
    public Species(String id, String name, Set<String> tags) {
        this(id, name, tags, List.of(), List.of());
    }

    /** A species that removes nothing. */
    public Species(String id, String name, Set<String> tags, List<Contribution> gives) {
        this(id, name, tags, gives, List.of());
    }

    public Species {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        tags = Set.copyOf(Guard.notNull(tags, "tags"));
        gives = List.copyOf(Guard.notNull(gives, "gives"));
        removes = List.copyOf(Guard.notNull(removes, "removes"));
        scales = java.util.Map.copyOf(Guard.notNull(scales, "scales"));
        if (tags.isEmpty()) {
            throw new DomainException("Species " + id + " needs at least one tag");
        }
    }

    /**
     * The species a player with those tags is called by, leaving out the ones a more particular species names:
     * with the tags of a vampire and a werewolf, the two of them, or the hybrid alone where one is registered.
     *
     * @param tags the player's species tags
     * @param known the registered species
     * @return the species, in name order; empty for a player of none
     */
    public static List<Species> all(Set<String> tags, Collection<Species> known) {
        List<Species> matched = matching(tags, known);
        return matched.stream()
                .filter(species -> matched.stream()
                        .noneMatch(other -> other != species
                                && other.tags().size() > species.tags().size()
                                && other.tags().containsAll(species.tags())))
                .toList();
    }

    // Every species whose tags the player has, the bloodlines and the mixes alike, in name order.
    private static List<Species> matching(Set<String> tags, Collection<Species> known) {
        return known.stream()
                .filter(species -> tags.containsAll(species.tags()))
                .sorted(Comparator.comparing(Species::name).thenComparing(Species::id))
                .toList();
    }

    /**
     * What a player with those tags is. Its name is that of the most particular species they are of, or, for
     * mixed blood nobody registered a species for, the names of all of them joined. Its gifts and removals are
     * those of every species they are of together: each bloodline's, and the mix's own on top.
     *
     * @param tags the player's species tags
     * @param known the registered species
     * @return the species; empty for a player of none
     */
    public static Optional<Species> of(Set<String> tags, Collection<Species> known) {
        List<Species> matched = matching(tags, known);
        if (matched.isEmpty()) {
            return Optional.empty();
        }
        if (matched.size() == 1) {
            return Optional.of(matched.get(0));
        }
        List<Species> named = all(tags, known);
        Set<String> blended = new LinkedHashSet<>();
        List<Contribution> gives = new ArrayList<>();
        Set<String> removes = new LinkedHashSet<>();
        java.util.Map<String, Double> scales = new java.util.TreeMap<>();
        for (Species species : matched) {
            blended.addAll(species.tags());
            gives.addAll(species.gives());
            removes.addAll(species.removes());
            species.scales().forEach((trait, factor) -> scales.merge(trait, factor, (a, b) -> a * b));
        }
        return Optional.of(new Species(
                String.join("+", named.stream().map(Species::id).toList()),
                String.join("-", named.stream().map(Species::name).toList()),
                blended,
                gives,
                List.copyOf(removes),
                scales));
    }

    /**
     * @return how many bloodlines meet in this species: 1 for a pure one, 2 for a hybrid, 3 for a tribrid
     */
    public int bloodlines() {
        return tags.size();
    }
}
