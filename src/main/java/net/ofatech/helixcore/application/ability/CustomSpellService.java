package net.ofatech.helixcore.application.ability;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.CustomSpell;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;

/** The spells players compose from the parts they have learnt, and casting them. */
public final class CustomSpellService {

    private static final String SOURCE = "custom-spell";

    private final Map<String, CustomSpell.Element> elements = new ConcurrentHashMap<>();
    private final Map<String, CustomSpell.Shape> shapes = new ConcurrentHashMap<>();
    private final Map<PlayerId, Instant> ready = new ConcurrentHashMap<>();
    private final StateStore<CustomSpell.State> store;
    private final PowersApi powers;
    private final Energy energy;
    private final ActionsApi actions;
    private final Clock clock;

    public CustomSpellService(
            StateStore<CustomSpell.State> store, PowersApi powers, Energy energy, ActionsApi actions, Clock clock) {
        this.store = store;
        this.powers = powers;
        this.energy = energy;
        this.actions = actions;
        this.clock = clock;
    }

    public void register(CustomSpell.Element element) {
        elements.put(element.id(), element);
    }

    public void register(CustomSpell.Shape shape) {
        shapes.put(shape.id(), shape);
    }

    /**
     * @return the parts a player has learnt, elements first, as "id (name)" for a list
     */
    public List<String> known(PlayerId player) {
        List<String> known = new java.util.ArrayList<>();
        new java.util.TreeMap<>(elements)
                .values().stream()
                        .filter(element -> powers.trait(player, element.id()) > 0)
                        .forEach(element -> known.add("element " + element.id() + " (" + element.name() + ")"));
        new java.util.TreeMap<>(shapes)
                .values().stream()
                        .filter(shape -> powers.trait(player, shape.id()) > 0)
                        .forEach(shape -> known.add("shape " + shape.id() + " (" + shape.name() + ")"));
        return known;
    }

    /**
     * Makes a spell the player's own, in place of the one they had.
     *
     * @return one line to tell the player
     */
    public String compose(PlayerId player, String elementId, String shapeId, int strength) {
        CustomSpell.Element element = elements.get(elementId);
        CustomSpell.Shape shape = shapes.get(shapeId);
        if (element == null || powers.trait(player, elementId) <= 0) {
            return "You have not learnt the element " + elementId + ".";
        }
        if (shape == null || powers.trait(player, shapeId) <= 0) {
            return "You have not learnt the shape " + shapeId + ".";
        }
        int most = (int) Math.max(1, powers.trait(player, CustomSpell.STRENGTH));
        if (strength < 1 || strength > most) {
            return "You can compose a spell of strength 1 to " + most + ".";
        }
        CustomSpell spell = new CustomSpell(elementId, shapeId, strength);
        store.save(player, new CustomSpell.State(spell));
        give(player, spell);
        Cost cost = spell.cost(element, shape);
        return "Your spell is " + element.name() + " " + shape.name() + " of strength " + strength + ": "
                + (long) cost.amount() + " " + cost.resource() + " a cast.";
    }

    /** Gives a player who joined the ability that casts their spell, if they have one. */
    public void load(PlayerId player) {
        give(player, store.load(player).spell());
    }

    private void give(PlayerId player, CustomSpell spell) {
        powers.set(
                player,
                SOURCE,
                spell == null ? List.of() : List.of(new Contribution.AbilityGrant(CustomSpell.ABILITY)));
    }

    /**
     * Casts the player's spell.
     *
     * @return one line to tell the player why it was not cast; empty if it was
     */
    public String cast(PlayerId player) {
        String refused = refusal(player);
        if (!refused.isEmpty()) {
            return refused;
        }
        CustomSpell spell = store.load(player).spell();
        CustomSpell.Element element = elements.get(spell.elementId());
        CustomSpell.Shape shape = shapes.get(spell.shapeId());
        Cost cost = spell.cost(element, shape);
        if (!energy.spend(player, cost.resource(), cost.amount())) {
            return "Your spell costs " + (long) cost.amount() + " " + cost.resource() + ".";
        }
        ready.put(player, clock.instant().plus(shape.cooldown()));
        // The element is the school, so spell power and reactions work as for any other cast.
        actions.cast(player, element.id(), java.time.Duration.ZERO, spell.actions(element, shape));
        return "";
    }

    /**
     * @return why the player's spell cannot be cast now; empty if it can
     */
    public String refusal(PlayerId player) {
        CustomSpell spell = store.load(player).spell();
        CustomSpell.Element element = spell == null ? null : elements.get(spell.elementId());
        CustomSpell.Shape shape = spell == null ? null : shapes.get(spell.shapeId());
        if (element == null || shape == null) {
            return "You have no spell of your own. Compose one with /hx-spell.";
        }
        // Parts can be lost: a spell made of one the player no longer knows cannot be cast.
        if (powers.trait(player, element.id()) <= 0 || powers.trait(player, shape.id()) <= 0) {
            return "You no longer know the parts of your spell.";
        }
        Instant now = clock.instant();
        Instant again = ready.get(player);
        if (again != null && now.isBefore(again)) {
            return "Your spell is not ready.";
        }
        Cost cost = spell.cost(element, shape);
        if (energy.available(player, cost.resource()) < cost.amount()) {
            return "Your spell costs " + (long) cost.amount() + " " + cost.resource() + ".";
        }
        return "";
    }

    /** Nothing is dropped for a player who left: a spell's cooldown outlives a visit, as an ability's does. */
    public void forget(PlayerId player) {}
}
