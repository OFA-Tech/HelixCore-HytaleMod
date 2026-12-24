package net.ofatech.helixcore.application.group;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.helixcore.domain.model.group.Relation;

/** The relationships between groups and the offers not yet answered. Has no lock: {@link GroupService} holds its own. */
final class Relations {

    private record Offer(String from, String to) {}

    private final List<Relation> all = new ArrayList<>();
    private final Set<Offer> offers = new LinkedHashSet<>();

    Relations(List<Relation> saved) {
        saved.forEach(this::set);
    }

    List<Relation> all() {
        return List.copyOf(all);
    }

    List<Relation> of(String side) {
        return all.stream().filter(relation -> relation.has(side)).toList();
    }

    Optional<Relation> between(String side, String other) {
        return all.stream()
                .filter(relation -> relation.has(side) && relation.has(other))
                .findFirst();
    }

    /** Makes this what the two sides are to each other, in place of what they were. */
    void set(Relation relation) {
        clear(relation.first(), relation.second());
        all.add(relation);
    }

    void clear(String side, String other) {
        all.removeIf(relation -> relation.has(side) && relation.has(other));
    }

    /**
     * Offers an alliance, or accepts the one the other side offered.
     *
     * @return whether it was accepted
     */
    boolean offer(String from, String to) {
        if (offers.remove(new Offer(to, from))) {
            offers.remove(new Offer(from, to));
            return true;
        }
        offers.add(new Offer(from, to));
        return false;
    }

    void takeBack(String from, String to) {
        offers.remove(new Offer(from, to));
    }

    /**
     * @return the sides whose offer to this one is open, the oldest offer first
     */
    List<String> offersTo(String side) {
        return offers.stream()
                .filter(offer -> offer.to().equals(side))
                .map(Offer::from)
                .toList();
    }

    /** A side is no more: nothing points to it afterwards. */
    void drop(String side) {
        all.removeIf(relation -> relation.has(side));
        offers.removeIf(offer -> offer.from().equals(side) || offer.to().equals(side));
    }
}
