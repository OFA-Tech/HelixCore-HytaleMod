package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampChange;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.FoundingAnswer;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;

/** Camps of creatures that gather wood and build. Get it with {@link HelixCoreApi#tribes()}. */
public interface TribesApi {

    /**
     * Adds a kind of camp. Its camps lie dormant, and are kept, while the kind is not registered. New land only ever
     * raises the built-in {@code trork} kind.
     *
     * @param kind an id of your mod's own, such as {@code mymod:kobold}
     * @param trees the trees its camps may cut
     * @return closing it takes the kind away again
     * @throws IllegalArgumentException if the id is taken
     */
    Subscription register(String kind, Ranks ranks, List<TreeKind> trees);

    /**
     * Changes a kind of your own, or adds it, in one step, so its camps are never without it. Closing the registration
     * it replaced then does nothing.
     *
     * @return closing it takes the kind away
     * @throws IllegalArgumentException for the built-in {@code trork}
     */
    Subscription replace(String kind, Ranks ranks, List<TreeKind> trees);

    /** Also empty while the saved camps cannot be read. */
    List<Camp> camps();

    Optional<Camp> find(UUID camp);

    /**
     * @return the ranks of a kind, lowest first; empty if the kind is not registered
     */
    Optional<Ranks> ranks(String kind);

    /**
     * Asks for a camp on land of any age, with the refusals an admin's own command gets. The land is judged by the
     * game's own trees.
     *
     * @param answer told on the world's thread how it went
     * @return false if the kind is not registered, or the world's last request is still being looked at
     */
    boolean found(String kind, String world, int x, int z, Consumer<FoundingAnswer> answer);

    /**
     * @return false if the camp was not running, or the change could not be saved
     */
    boolean stop(UUID camp);

    boolean start(UUID camp);

    /**
     * Its members and store go and what it owes the land is paid; the huts stay as blocks.
     *
     * @return false if there is no such camp to remove
     */
    boolean remove(UUID camp);

    /**
     * Setting a chief moves the old one down.
     *
     * @return false if the camp, member or rank is not there
     */
    boolean rank(UUID camp, UUID member, String rank);

    /** Told after the change is saved, on a thread of its own. */
    Subscription onChange(Consumer<CampChange> listener);

    /**
     * Adds a say over what camps do. A rule that throws does not allow the step; a founding it fails on is tried again
     * later, one it says no to is refused for good.
     */
    Subscription rule(CampRule rule);
}
