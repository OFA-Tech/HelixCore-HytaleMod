package net.ofatech.helixcore.application.group;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.helixcore.domain.model.group.Relation;

/** The relationships between groups and the offers not yet answered. Has no lock: {@link GroupService} holds its own. */
final class Relations {

    private final List<Relation> all = new ArrayList<>();
    private final Set<Relation.Offer> offers = new LinkedHashSet<>();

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
        // A side is nothing to itself; without this, any of its relationships would match.
        return all.stream()
                .filter(relation -> !side.equals(other) && relation.has(side) && relation.has(other))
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
     * Offers a relationship, unless the other side offered the same.
     *
     * @return whether the other side did, so both agree now
     */
    boolean offer(String from, String to, Relation.Kind kind) {
        if (offers.contains(new Relation.Offer(to, from, kind, false))) {
            return true;
        }
        offers.add(new Relation.Offer(from, to, kind, false));
        return false;
    }

    /** Drops every offer between the two sides of a relationship. */
    void settleOffers(Relation relation) {
        offers.removeIf(offer -> relation.has(offer.from()) && relation.has(offer.to()));
    }

    void takeBack(String from, String to, Relation.Kind kind) {
        offers.remove(new Relation.Offer(from, to, kind, false));
    }

    /**
     * @return the open offers to a side, the oldest first
     */
    List<Relation.Offer> offersTo(String side) {
        return offers.stream().filter(offer -> offer.to().equals(side)).toList();
    }

    /**
     * Gives one side's relationships and offers to another, which has none of its own.
     *
     * @return the new id of each relationship, by its old one
     */
    Map<String, String> rename(String side, String heir) {
        Map<String, String> ids = new HashMap<>();
        for (Relation old : of(side)) {
            Map<String, Set<Relation.Benefit>> benefits = new HashMap<>();
            old.benefits().forEach((of, ticked) -> benefits.put(of.equals(side) ? heir : of, ticked));
            Relation next = new Relation(
                    heir,
                    old.other(side),
                    old.kind(),
                    old.since(),
                    old.by().equals(side) ? heir : old.by(),
                    old.fightsFrom(),
                    benefits);
            all.remove(old);
            all.add(next);
            ids.put(old.id(), next.id());
        }
        List<Relation.Offer> open = List.copyOf(offers);
        offers.clear();
        for (Relation.Offer offer : open) {
            offers.add(new Relation.Offer(
                    offer.from().equals(side) ? heir : offer.from(),
                    offer.to().equals(side) ? heir : offer.to(),
                    offer.kind(),
                    offer.accepted()));
        }
        return ids;
    }

    /** A side is no more: nothing points to it afterwards. */
    void drop(String side) {
        all.removeIf(relation -> relation.has(side));
        offers.removeIf(offer -> offer.from().equals(side) || offer.to().equals(side));
    }
}
