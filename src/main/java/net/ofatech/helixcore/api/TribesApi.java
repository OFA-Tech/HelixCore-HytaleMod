package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.group.Standing;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampChange;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.FoundingAnswer;
import net.ofatech.helixcore.domain.model.tribe.HutDesign;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;

/** Camps of creatures that gather wood and build. Get it with {@link HelixCoreApi#tribes()}. */
public interface TribesApi {

    /**
     * Adds a kind of camp. Its camps lie dormant, and are kept, while the kind is not registered. New land
     * raises it only after {@link #newLand}.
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

    /** As {@link #register(String, Ranks, List)}, for a kind whose camps are of this race. */
    Subscription register(String kind, Ranks ranks, List<TreeKind> trees, String race);

    /** As {@link #replace(String, Ranks, List)}, for a kind whose camps are of this race. */
    Subscription replace(String kind, Ranks ranks, List<TreeKind> trees, String race);

    /**
     * Whether new land raises camps of a kind of your own too. It is off until asked for, and again after
     * {@code replace}. New land picks evenly among {@code trork} and the kinds that asked.
     *
     * @return false if the kind is not registered
     * @throws IllegalArgumentException for the built-in {@code trork}, which new land always raises
     */
    boolean newLand(String kind, boolean found);

    /**
     * What a mod says of the kind of camp made from a race.
     *
     * @param counterpart whether the race has one
     * @param home the worlds and places it is native to; none for the normal worlds
     * @param villages what the ids of the game's spawn markers for its villages start with, such as {@code Goblin_};
     *     empty for a people the game has no villages of
     * @param newLand whether new land raises more camps of the race, the ones of a mod's own kind too; without it the
     *     race has only the one tribe of its own. It says nothing about the Trork.
     */
    record People(boolean counterpart, List<String> home, String villages, boolean newLand) {

        public People {
            home = List.copyOf(home);
            java.util.Objects.requireNonNull(villages, "villages");
        }

        public People(boolean counterpart, List<String> home, String villages) {
            this(counterpart, home, villages, true);
        }

        public People(boolean counterpart, List<String> home) {
            this(counterpart, home, "");
        }

        public People(boolean counterpart) {
            this(counterpart, List.of());
        }
    }

    /**
     * A kind of camp made from a race.
     *
     * @param kind its id, {@code people:} and the race's id
     */
    record PeopleKind(String kind, String race) {}

    /**
     * Every race but the Trork has a kind of camp made from it, with no call needed, unless the server setting "Race
     * peoples" is off. This gives or takes a race's. A later call for the same race wins. Camps of a race with none lie
     * dormant, and are kept.
     *
     * <p>Every race with a kind of camp is also given one tribe of its own, near a player in its native place: a world
     * whose name, or whose MultiversalTale place or anything it is in, is named in {@code home}. With no {@code home},
     * or with no name in it that the server knows, these are the normal worlds. That tribe takes no place in the camp
     * limit.
     *
     * @return closing it takes back what this call said
     */
    Subscription registerPeople(String race, People people);

    /**
     * The kinds made from races that new camps can be founded of now, sorted by race. A race with a kind registered for it
     * is left out: {@link #register(String, Ranks, List, String)} is how to change a race's ranks and trees.
     */
    List<PeopleKind> peoples();

    /**
     * What the camps of a race look like.
     *
     * @param role the game role of a member's body
     * @param prefab the hut's prefab; empty for the built-in Trork tent
     */
    record Look(String role, String prefab) {}

    /**
     * Gives the camps of a race their own body and hut. The race ids are those of the players' races. A later call for
     * the same race wins. What is not given, or the game does not have, stays the Trork's, and is logged once.
     *
     * @param role a game role, or null
     * @param prefab a hut prefab no wider than 10 blocks from its middle, or null
     * @param from the name of your mod, for the log
     * @return closing it takes the look away
     * @throws IllegalArgumentException for the built-in {@code trork}
     */
    Subscription registerLook(String race, String role, String prefab, String from);

    /**
     * The bigger huts camps of a race learn from their own finished work, and how fast they learn. A camp rebuilds a
     * finished hut with the biggest design it knows, one at a time. A later call for the same race wins.
     *
     * @param learningSpeed knowledge for one finished felling or hut layer, 0 or more; a camp learns a tenth faster for
     *     each design it knows, at most half as fast again
     * @return closing it takes them away
     * @throws IllegalArgumentException for the built-in {@code trork}, or a speed below 0
     */
    Subscription registerHuts(String race, double learningSpeed, List<HutDesign> huts, String from);

    /**
     * As {@link #registerHuts(String, double, List, String)}, leaving the speed to the race's traits: the {@code
     * helixcore:training-gain} its genes are sure to give, from 0.5 to 2.
     */
    Subscription registerHuts(String race, List<HutDesign> huts, String from);

    /** The bigger huts of a race, in the order they are learnt. */
    List<HutDesign> huts(String race);

    /** The look camps of this race get now. */
    Look look(String race);

    /** Also empty while the saved camps cannot be read. */
    List<Camp> camps();

    Optional<Camp> find(UUID camp);

    /**
     * @return the ranks of a kind, lowest first; empty if the kind is not registered
     */
    Optional<Ranks> ranks(String kind);

    /**
     * Asks for a camp on land of any age, with the refusals an admin's own command gets. The land is judged by the
     * game's own trees. If the spot will not do, the nearest one within 64 blocks that will is taken.
     *
     * @param answer told on the world's thread how it went
     * @return false if the kind is not registered, or the world's last request is still being looked at
     */
    boolean found(String kind, String world, int x, int z, Consumer<FoundingAnswer> answer);

    /**
     * @return false if the camp was not running, is a village of the game's own, or the change could not be saved.
     *     {@link #start} and {@link #remove} refuse such a village too.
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

    /**
     * The player's chosen group befriends a camp, wherever the player is, and 20 berries leave their bag for the camp's
     * store. It can wait for the player's world, so do not call it holding the thread of another world.
     *
     * @return false, with nothing taken, if the group, the camp, the berries or a rule do not allow it, or the tie
     *     could not be saved
     */
    boolean befriend(PlayerId player, UUID camp);

    /**
     * One of the player's groups parts from the camp. The player needs the right over creatures in that group. No
     * berries come back.
     *
     * @return false if it was not their group's camp, they may not, or it could not be saved
     */
    boolean part(PlayerId player, UUID camp);

    /**
     * A member of the group that befriended a camp, with the right over creatures, buys 10 of its wood for 10 berries,
     * standing in the camp. Wood their bag has no room for goes back with its berries. It can wait for the player's world,
     * so do not call it holding the thread of another world.
     *
     * @return false, with nothing taken, if the player is not in the camp, or the tie, the camp, its wood, the
     *     berries or the save do not allow it
     */
    boolean buyWood(PlayerId player, UUID camp);

    /**
     * A player at war with the group that befriended a camp takes 10 of its wood, standing in it with none of its
     * warriors within 16 blocks. At most once a day for each camp, for all raiders together; the camp keeps 100 trunks.
     * Never a village, and only while camp warriors fight in group wars. It waits for the player's world.
     *
     * @return whether wood was taken
     */
    boolean raid(PlayerId player, UUID camp);

    /**
     * Ends a camp's tie, whichever group it is to, as an admin's command does.
     *
     * @return false if the camp had no tie, or it could not be saved
     */
    boolean untie(UUID camp);

    /** The camps a group has befriended; none once the group is gone. */
    List<Camp> of(String group);

    /**
     * @param camp a camp near another
     * @param standing how its group stands to the other camp's group; neutral for a camp with none
     */
    record Neighbour(Camp camp, Standing.Kind standing) {}

    /**
     * What a camp's card tells a member of the group that befriended it: the nearest 4 camps of its world within 400
     * blocks. Empty for anyone else, and while the groups cannot be read.
     */
    List<Neighbour> neighbours(PlayerId player, UUID camp);

    /** Told after the change is saved, on a thread of its own. */
    Subscription onChange(Consumer<CampChange> listener);

    /**
     * Adds a say over what camps do. A rule that throws does not allow the step; a founding it fails on is tried again
     * later, one it says no to is refused for good.
     */
    Subscription rule(CampRule rule);
}
