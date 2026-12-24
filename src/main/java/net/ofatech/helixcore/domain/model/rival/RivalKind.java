package net.ofatech.helixcore.domain.model.rival;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;

/**
 * How a kind of creature becomes a rival.
 *
 * @param chance how likely one is to become a rival when it kills a player, 0 to 1
 * @param escapes how many killing blows a rival survives
 * @param names what a rival may be called
 * @param titles what a scar adds to its name, by the kind of damage; the usual kinds have a title without this
 * @param actions run for everyone who is paid when one is beaten for good
 */
public record RivalKind(
        double chance, int escapes, List<String> names, Map<String, String> titles, List<Action> actions) {

    /** By the ids of the game's own kinds of damage. */
    private static final Map<String, String> USUAL = Map.of(
            "Physical", "the Scarred",
            "Slashing", "the Cut",
            "Bludgeoning", "the Broken",
            "Projectile", "the Pierced",
            "Fire", "the Burned",
            "Ice", "the Frostbitten",
            "Lightning", "the Thunderstruck",
            "Poison", "the Poisoned");

    public RivalKind {
        names = List.copyOf(Guard.notNull(names, "names"));
        titles = Map.copyOf(Guard.notNull(titles, "titles"));
        actions = List.copyOf(Guard.notNull(actions, "actions"));
        if (!(chance >= 0 && chance <= 1) || escapes < 0 || names.isEmpty()) {
            throw new DomainException(
                    "A kind of rival needs a chance from 0 to 1, zero or more escapes and at least one name");
        }
    }

    /**
     * @return its name with the title of its newest scar that has one
     */
    public String fullName(Rival rival) {
        return rival.scars().reversed().stream()
                .map(scar -> titles.getOrDefault(scar, USUAL.get(scar)))
                .filter(Objects::nonNull)
                .findFirst()
                .map(title -> rival.name() + " " + title)
                .orElse(rival.name());
    }
}
