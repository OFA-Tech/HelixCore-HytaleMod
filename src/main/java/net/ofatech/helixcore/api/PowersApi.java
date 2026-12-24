package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Trait;

/**
 * Powers: what sources give players while they apply. A source is anything with its own reason to give, such as
 * a race, an item worn or a blessing; HelixCore's own sources are {@code genes}, {@code skills} and
 * {@code quests}. Get it with {@link HelixCoreApi#powers()}.
 *
 * <pre>{@code
 * powers.set(playerId, "mymod:crown", List.of(
 *         new Contribution.AbilityGrant("mymod:command"),
 *         new Contribution.TraitBonus("helixcore:max-health", 20)));
 * powers.set(playerId, "mymod:crown", List.of()); // the crown came off
 * }</pre>
 */
public interface PowersApi {

    /**
     * Registers a trait; registering the same id again replaces it.
     *
     * @param trait the trait
     */
    default void register(Trait trait) {
        register(HelixCoreApi.UNNAMED_MOD, 0, trait);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param trait what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Trait trait);

    /**
     * @param traitId a trait's id
     * @return the trait, if it is registered
     */
    Optional<Trait> find(String traitId);

    /** What a trait does in the game, written by the mod that invented it. */
    interface TraitEffect {

        /**
         * The holder's total changed, or the game put the holder back to its defaults, as it does on entering a
         * world. Set what the value means, never add to what is there: this can be called twice with one value.
         * Do not change your own trait from here: that is a change, so this is called again, for ever if it changes
         * the trait every time.
         *
         * @param holder a player, or a creature that holds powers
         * @param value the total of every source, never the trait's base
         */
        void apply(PlayerId holder, double value);

        /**
         * Take the effect away: the total is back at the trait's base, another effect took over, this one was
         * closed, or the holder left. The holder may already be gone. Not called when the server stops.
         */
        void undo(PlayerId holder);
    }

    /**
     * Gives a trait an effect in the game. Without one, a trait you invent is only a number that needs and code can
     * read. On one of HelixCore's own traits it comes on top of what that trait already does.
     *
     * <p>Both methods run on the thread of the holder's world, one at a time for each holder; {@code undo} for a
     * holder who left runs on a background thread. One that throws is logged once and stops nobody else's.
     *
     * @param modId your mod's id
     * @param priority with several effects on one trait, only the one with the highest is used
     * @param traitId the trait's id
     * @param effect what it does
     * @return close it when your mod stops; {@code undo} then follows for everyone who had the effect
     */
    Subscription effect(String modId, int priority, String traitId, TraitEffect effect);
    /**
     * Replaces everything one source gives a player; an empty list removes the source. Not saved: set it again
     * when the player joins.
     *
     * @param player the player
     * @param source your source's name, for example {@code mymod:crown}
     * @param contributions what the source gives now
     */
    void set(PlayerId player, String source, List<Contribution> contributions);

    /**
     * @param player the player
     * @return everything every source gives the player now
     */
    List<Contribution> of(PlayerId player);

    /**
     * @param player the player
     * @param traitId a trait's id
     * @return the trait's value for the player; zero for an unregistered trait
     */
    double trait(PlayerId player, String traitId);

    /**
     * Takes things away from a player whatever gives them: a trait, an ability, an energy, a look or a trail,
     * each by its id. It lasts until the same source is given an empty set. A hybrid that does not burn in the
     * sun is the trait that burns, removed for as long as they are a hybrid.
     *
     * @param player the player
     * @param source who removes them, such as {@code species}
     * @param ids the ids of what the player is not to have
     */
    default void suppress(PlayerId player, String source, java.util.Set<String> ids) {}

    /**
     * Makes traits of a player count for more or less, whatever gives them: a hybrid with half the strength of
     * each bloodline. The factors of every source multiply.
     *
     * @param player the player
     * @param source who scales them, such as {@code species}
     * @param factors what each trait's total is multiplied by, by trait id; {@code *} is every trait not named
     */
    default void scale(PlayerId player, String source, java.util.Map<String, Double> factors) {}

    /**
     * @param player the player
     * @return the value of every registered trait for the player
     */
    Map<String, Double> traits(PlayerId player);

    Set<String> speciesTags(PlayerId player);

    Set<String> energies(PlayerId player);

    /**
     * @param player the player
     * @return the energies a source takes from the player, which they cannot spend whatever else gives them
     */
    Set<String> deniedEnergies(PlayerId player);

    /**
     * @param player the player
     * @return the player's appearance values by feature
     */
    Map<String, String> looks(PlayerId player);
}
