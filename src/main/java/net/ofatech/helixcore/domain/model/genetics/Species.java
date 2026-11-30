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
 * <p>Mixed blood follows from that. A player with the tags of two species is both, and is called by both
 * names, unless a species is registered for the two tags together: that one then stands for the mix, as a
 * hybrid, and its gifts replace those of the two. The same holds for three, four or any number.
 *
 * @param id unique id, for example {@code mymod:hybrid}
 * @param name the name players see
 * @param tags the species tags a player needs, all of them
 * @param gives what a player has for being of it, on top of what their genes give; for the gifts only a
 *     hybrid has, or a weakness of one bloodline that the mix is free of
 */
public record Species(String id, String name, Set<String> tags, List<Contribution> gives) {

    /** A species that gives nothing of its own. */
    public Species(String id, String name, Set<String> tags) {
        this(id, name, tags, List.of());
    }

    public Species {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        tags = Set.copyOf(Guard.notNull(tags, "tags"));
        gives = List.copyOf(Guard.notNull(gives, "gives"));
        if (tags.isEmpty()) {
            throw new DomainException("Species " + id + " needs at least one tag");
        }
    }

    /**
     * Every species a player with those tags is of, leaving out the ones a more particular species stands for:
     * with the tags of a vampire and a werewolf, the two of them, or the hybrid alone where one is registered.
     *
     * @param tags the player's species tags
     * @param known the registered species
     * @return the species, in name order; empty for a player of none
     */
    public static List<Species> all(Set<String> tags, Collection<Species> known) {
        List<Species> matched = known.stream()
                .filter(species -> tags.containsAll(species.tags()))
                .toList();
        return matched.stream()
                .filter(species -> matched.stream()
                        .noneMatch(other -> other != species
                                && other.tags().size() > species.tags().size()
                                && other.tags().containsAll(species.tags())))
                .sorted(Comparator.comparing(Species::name).thenComparing(Species::id))
                .toList();
    }

    /**
     * What a player with those tags is: the one species they are of, or, for mixed blood nobody registered a
     * species for, a blend made on the spot that is named after all of them and gives what each gives.
     *
     * @param tags the player's species tags
     * @param known the registered species
     * @return the species; empty for a player of none
     */
    public static Optional<Species> of(Set<String> tags, Collection<Species> known) {
        List<Species> all = all(tags, known);
        if (all.size() <= 1) {
            return all.stream().findFirst();
        }
        Set<String> blended = new LinkedHashSet<>();
        List<Contribution> gives = new ArrayList<>();
        for (Species species : all) {
            blended.addAll(species.tags());
            gives.addAll(species.gives());
        }
        return Optional.of(new Species(
                String.join("+", all.stream().map(Species::id).toList()),
                String.join("-", all.stream().map(Species::name).toList()),
                blended,
                gives));
    }

    /**
     * @return how many bloodlines meet in this species: 1 for a pure one, 2 for a hybrid, 3 for a tribrid
     */
    public int bloodlines() {
        return tags.size();
    }
}
