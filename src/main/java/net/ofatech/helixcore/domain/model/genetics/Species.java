package net.ofatech.helixcore.domain.model.genetics;

import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A kind of creature, defined as a set of species tags. A character is never assigned a species: they are the
 * species whose tags their expressed genes add up to, so a vampire who gains wolf genes becomes the hybrid by
 * itself.
 *
 * @param id unique id, for example {@code mymod:hybrid}
 * @param name the name players see
 * @param tags the tags a character must all have
 */
public record Species(String id, String name, Set<String> tags) {

    public Species {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        tags = Set.copyOf(Guard.notNull(tags, "tags"));
        if (tags.isEmpty()) {
            throw new DomainException("Species " + id + " needs at least one tag");
        }
    }

    /**
     * @param tags the species tags a character has
     * @param known every registered species
     * @return the species that matches the most of the character's tags (the first by id on a tie), or empty
     */
    public static Optional<Species> of(Set<String> tags, Collection<Species> known) {
        return known.stream()
                .filter(species -> tags.containsAll(species.tags()))
                .max(Comparator.<Species>comparingInt(species -> species.tags().size())
                        .thenComparing(Species::id, Comparator.reverseOrder()));
    }
}
