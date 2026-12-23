package net.ofatech.helixcore.domain.model.power;

/**
 * One thing a source gives a player while it applies. Expressed genes, bought skill nodes and other sources all
 * speak in contributions, so what a player has is always the sum of their sources and never a stored copy.
 */
public sealed interface Contribution {

    /** Lets the player use an ability. */
    record AbilityGrant(String abilityId) implements Contribution {}

    /** Adds a value to a trait; how values from several sources combine is the trait's stacking rule. */
    record TraitBonus(String traitId, double value) implements Contribution {}

    /** Marks the player as part of a kind of creature, for example {@code vampire}; species are rules over tags. */
    record SpeciesTag(String tag) implements Contribution {}

    /** Gives the player an energy to spend, for example {@code blood}. */
    record EnergyAccess(String resource) implements Contribution {}

    /**
     * Takes an energy away for as long as the source applies, the game's Mana included: a creature of blood that
     * cannot touch mana. A denied energy stays denied whatever else gives it.
     */
    record EnergyDenied(String resource) implements Contribution {}

    /** Sets a part of the player's appearance, for example feature {@code eyes} to {@code red}. */
    record Look(String feature, String value) implements Contribution {}

    /**
     * Leaves one of the game's particle effects on the holder, again and again, for as long as the contribution
     * lasts: the streak behind a speedster, the glow of a suit, the aura of a form.
     */
    record Trail(String effectId) implements Contribution {}
}
