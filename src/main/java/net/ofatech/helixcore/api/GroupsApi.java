package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.HarmRule;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.group.Waiting;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Leveling;

/**
 * Groups: parties, packs, clans, covens. Get it with {@link HelixCoreApi#groups()}.
 *
 * <pre>{@code
 * groups.register(new Group.Type("pack", "Pack", 0, List.of("beta", "alpha"), true, true, 7));
 * groups.reward("kill", 5);                 // a member's kill is worth 5 group experience
 * groups.share("kill", 48);                 // and counts for members within 48 blocks too
 * groups.register(new Group.Perk("mymod:pack-bonus", "Pack Bonus", Optional.of("pack"), 1, 0, 3, 64, "alpha",
 *         List.of(), List.of(new Scaling("helixcore:strength", 0, 0.05)), 5));   // +5% per beta near the alpha
 * }</pre>
 *
 * A player can be in several groups, as many as the admins and the group's type allow. One of them is their main
 * group: the first they joined, until they choose another. Groups, their ranks, main groups, alliances and bans are
 * saved; invitations and requests are not.
 *
 * <p>Calls that take a group's id act on that group; the same calls without one act on the main group of the player
 * who acts. An owner's call by anyone else fails with {@code Group.NotOwner}, unless the group's type
 * trusts ranks with it: then members of that rank and above may make it, acting only on members below them, and lower
 * ranks get {@code Group.NoPermission}. Every failure comes back with a code starting with {@code Group.}.
 */
public interface GroupsApi {

    /**
     * What is in the saved groups and cannot be read, for admins.
     *
     * @param groups saved groups that cannot be read
     * @param factions saved factions that are damaged or wait for a damaged group
     * @param setAside a line saying groups.json could not be read and what its copy is called; empty otherwise
     * @param endedGroupsWait whether any group may be among the unread ones, so none is taken to be gone and
     *     contracts of ended groups wait
     * @param warsUnread whether some saved war cannot be told apart, so no group joins a faction or declares war
     */
    record Damaged(
            int groups, int factions, int waiting, boolean endedGroupsWait, String setAside, boolean warsUnread) {}

    Damaged damaged();

    /** How long an invitation or a request to join holds, in seconds. */
    int INVITE_SECONDS = 60;

    /**
     * Registers a type of group; registering the same id again replaces it. {@link Group.Type#PARTY} is always
     * there.
     *
     * @param type the type
     */
    default void register(Group.Type type) {
        register(HelixCoreApi.UNNAMED_MOD, 0, type);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param type what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Group.Type type);

    /**
     * Registers a perk; registering the same id again replaces it.
     *
     * @param perk the perk
     */
    default void register(Group.Perk perk) {
        register(HelixCoreApi.UNNAMED_MOD, 0, perk);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param perk what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Group.Perk perk);

    /**
     * Sets what players who are in no group have, such as a lone wolf's penalty.
     *
     * @param gives what they have while in no group
     */
    void loners(List<Contribution> gives);

    /**
     * Sets how groups level up from their experience; until this is called {@link Leveling#DEFAULT} applies. Only
     * the curve is used: a group level pays no points.
     *
     * @param leveling the curve
     */
    void configure(Leveling leveling);

    /**
     * Makes a signal fired for a member worth experience for their main group, times its amount.
     *
     * @param signal the signal's name
     * @param xp the experience for one; zero or less stops rewarding it
     */
    void reward(String signal, long xp);

    /**
     * Makes a signal fired for a member also fire once for each member near them, over all their groups: a kill that counts for the party, a
     * quest step shared in a dungeon.
     *
     * @param signal the signal's name
     * @param radius how near the other members must be, in blocks; zero or less stops sharing it
     */
    void share(String signal, double radius);

    /**
     * Founds a party.
     *
     * @return the group, or {@code Group.AlreadyInOne}, {@code Group.TooMany} or {@code Group.BadName}
     */
    Result<Group> create(PlayerId owner, String name);

    /**
     * Founds a group of a type.
     *
     * @return the group, or {@code Group.UnknownType}, {@code Group.AlreadyInOne} (they are in as many of this type
     *     as is allowed), {@code Group.TooMany} (in as many groups as is allowed) or {@code Group.BadName}
     */
    Result<Group> create(PlayerId owner, String typeId, String name);

    /**
     * Invites a player into the owner's group for {@link #INVITE_SECONDS}.
     *
     * @return the group, or {@code Group.NotOwner}, {@code Group.Full}, {@code Group.AlreadyMember},
     *     {@code Group.AlreadyInOne}, {@code Group.TooMany} or {@code Group.Refused} (the player is banned; the
     *     reason is not told)
     */
    Result<Group> invite(PlayerId owner, PlayerId invited);

    /**
     * Joins the group the player was last invited to.
     *
     * @return the group, or {@code Group.NoInvitation} or one of the refusals of {@link #invite}
     */
    Result<Group> accept(PlayerId invited);

    /**
     * Asks to join the group of a member, if that group is open to requests. The owner answers with
     * {@link #answer}.
     *
     * @return the group, or {@code Group.NotInOne} (that player has no group), {@code Group.Closed},
     *     or one of the refusals of {@link #invite}
     */
    Result<Group> request(PlayerId player, PlayerId member);

    /**
     * Answers a request to join.
     *
     * @param approve whether the player joins
     * @return the group, or {@code Group.NotOwner}, {@code Group.NoInvitation} (no such request),
     *     or one of the refusals of {@link #invite}
     */
    Result<Group> answer(PlayerId owner, PlayerId requester, boolean approve);

    /**
     * Lets players ask to join the owner's group, or stops it.
     *
     * @return the group, or {@code Group.NotOwner}
     */
    Result<Group> open(PlayerId owner, boolean open);

    /**
     * Takes a player out of their group. When the owner leaves, the best-ranked member who has been in it longest
     * becomes the owner; the last member leaving ends the group.
     */
    void leave(PlayerId player);

    /**
     * Removes a member, and bars them from this group for a while if a ban is given (an exile).
     *
     * @param ban how long they may not come back; zero for a plain removal
     * @return the group, or {@code Group.NotOwner} or {@code Group.NotMember}
     */
    Result<Group> kick(PlayerId owner, PlayerId member, Duration ban);

    /**
     * Hands the lead to a member; the old owner gets the rank just below the owner's.
     *
     * @return the group, or {@code Group.NotOwner} or {@code Group.NotMember}
     */
    Result<Group> transfer(PlayerId owner, PlayerId member);

    /**
     * Moves a member one rank up or down. The owner's rank is only given by {@link #transfer}.
     *
     * @param up whether the member goes up
     * @return the group, or {@code Group.NotOwner}, {@code Group.NotMember} or {@code Group.NoSuchRank}
     */
    Result<Group> promote(PlayerId owner, PlayerId member, boolean up);

    /**
     * Ends the owner's group: every member is out of it and its alliances are gone.
     *
     * @return the group as it was, or {@code Group.NotOwner}
     */
    Result<Group> disband(PlayerId owner);

    /**
     * Offers an alliance to the group of another owner, or accepts the one they offered. Allied groups whose type
     * protects allies cannot hurt each other.
     *
     * @return the other group; allied once both owners have called this for each other. {@code Group.NotOwner} if
     *     either player does not own a group
     */
    Result<Group> ally(PlayerId owner, PlayerId otherOwner);

    /**
     * Ends an alliance.
     *
     * @return the other group, or {@code Group.NotOwner}
     */
    Result<Group> unally(PlayerId owner, PlayerId otherOwner);

    /**
     * @param groupId the id of a group
     * @return what it is to other groups, one relationship for each; none means neutral
     */
    List<Relation> relations(String groupId);

    /**
     * @return whose side a group is on in relationships, which is what {@link Relation} names; its own id, unless it
     *     shares a side with other groups
     */
    String sideId(String groupId);

    /**
     * Offers a partnership or an alliance to a group, or accepts the same offer from it. Once both agreed it takes
     * the place of what they were to each other.
     *
     * @param kind {@code PARTNER} or {@code ALLY}
     * @return the offer, and whether it holds now; {@code Group.NotOffered} for another kind,
     *     {@code Group.AtWar} for two sides at war, {@code Group.SameSide} for two groups of one faction,
     *     {@code Faction.NotLead} for a group that does not lead its faction, {@code Faction.Damaged} when a saved
     *     faction cannot be read,
     *     {@code Group.NotOwner} or {@code Group.NoPermission} for who may not manage relationships
     */
    Result<Relation.Offer> offer(PlayerId player, String groupId, String otherGroupId, Relation.Kind kind);

    /**
     * @return the offers to a group nobody answered yet, the oldest first; none for who may not answer them
     */
    List<Relation.Offer> offers(PlayerId player, String groupId);

    /**
     * Declares a group a rival, which the other side need not agree to. It ends a partnership or an alliance, and
     * changes nothing about who can hurt whom.
     *
     * @return the rivalry; the one there is when they are rivals already; {@code Group.AtWar} for two sides at war;
     *     {@code Group.SameSide}, {@code Faction.NotLead} or {@code Faction.Damaged} as for {@link #offer}
     */
    Result<Relation> rival(PlayerId player, String groupId, String otherGroupId);

    /**
     * Ends a partnership or an alliance from either side, or a rivalry from the side that declared it.
     *
     * @return what they were; {@code Group.NoRelation} when they are neutral, {@code Group.NotYours} for a rivalry
     *     the other side declared, {@code Group.AtWar} for a war, which ends by {@link #peace}
     */
    Result<Relation> end(PlayerId player, String groupId, String otherGroupId);

    /**
     * Sets what a group is willing to share with a partner. Only what both sides ticked is shared.
     *
     * @return the partnership, or {@code Group.NoRelation} when they are not partners
     */
    Result<Relation> benefits(PlayerId player, String groupId, String otherGroupId, Set<Relation.Benefit> ticked);

    /**
     * @param player a member of the group
     * @return the online members of its partners, where both sides share that; none for who is not a member
     */
    Set<UUID> partnersOnline(PlayerId player, String groupId);

    /**
     * Tells a mod about every relationship made or ended, after it is saved. One that takes the place of another is
     * told after the end of the old one. Listeners are called one change at a time, in order.
     */
    void onRelation(Consumer<Relation.Change> listener);

    /**
     * Declares war on a group, in place of what they were to each other. The fighting starts once the warning is
     * over, {@link Relation#fightsFrom}; from then on no shared group protects the members of the two sides from each
     * other. It never switches on PvP where the server or the world has it off.
     *
     * @return the war; {@code Group.NoWar} when wars are off or either type cannot go to war, {@code Group.AtWar}
     *     when they already are, {@code Group.TooManyWars} when the group declared as many as it may,
     *     {@code Faction.NonAggression} over a non-aggression contract, {@code Faction.ContractsUnread} for a faction
     *     while the contracts cannot be read; {@code Group.SameSide}, {@code Faction.NotLead} and
     *     {@code Faction.Damaged} as for {@link #offer}
     */
    Result<Relation> war(PlayerId player, String groupId, String otherGroupId);

    /**
     * Offers peace, or accepts the peace the other side offered; they are neutral afterwards.
     *
     * @return the offer, and whether there is peace now; {@code Group.NoRelation} when they are not at war
     */
    Result<Relation.Offer> peace(PlayerId player, String groupId, String otherGroupId);

    /**
     * @return every war, those whose warning is still running included
     */
    List<Relation> wars();

    /**
     * Ends a war whatever its sides want.
     *
     * @param relationId the war's {@link Relation#id}; it changes when a faction's last group takes the war over, so
     *     read {@link #wars} again
     * @return the war as it was, or {@code Group.NoRelation}
     */
    Result<Relation> endWarByAdmin(String relationId);

    /**
     * A player who loses their main group while any of their groups is at war has none until those wars end. They
     * take no side and get no group bonuses meanwhile.
     *
     * @return the wars they wait for; empty for everyone else
     */
    Optional<Waiting> waiting(PlayerId player);

    /**
     * @return what decides whether one player can hurt another
     */
    HarmRule harm(PlayerId attacker, PlayerId target);

    /**
     * @return whether these two may not hurt each other: {@link #harm} is {@code SHARED_GROUP},
     *     {@code SHARED_FACTION} or {@code ALLIED}
     */
    boolean protectedFrom(PlayerId attacker, PlayerId target);

    /**
     * @param player the player
     * @return their main group; empty when they are in none
     */
    Optional<Group> of(PlayerId player);

    /**
     * @param player the player
     * @return every group they are in: the main one first, then by how long they have been in them
     */
    List<Group> all(PlayerId player);

    /** Every group there is, the oldest first. */
    List<Group> all();

    /** {@link #invite(PlayerId, PlayerId)} for a group by its id; invitations from several groups can be open. */
    Result<Group> invite(PlayerId owner, String groupId, PlayerId invited);

    /** {@link #accept(PlayerId)} for the invitation of one group. */
    Result<Group> accept(PlayerId invited, String groupId);

    /**
     * @param player the player
     * @return the groups with an open invitation for them, the newest last
     */
    List<Group> invitations(PlayerId player);

    /**
     * {@link #request(PlayerId, PlayerId)} for a group by its id.
     *
     * @return as there, with {@code Group.NotFound} when there is no such group
     */
    Result<Group> request(PlayerId player, String groupId);

    /**
     * @return who asked to join the owner's group and has no answer yet; empty when they do not own it
     */
    List<PlayerId> requests(PlayerId owner, String groupId);

    /** {@link #answer(PlayerId, PlayerId, boolean)} for a group by its id. */
    Result<Group> answer(PlayerId owner, String groupId, PlayerId requester, boolean approve);

    /** {@link #open(PlayerId, boolean)} for a group by its id. */
    Result<Group> open(PlayerId owner, String groupId, boolean open);

    /**
     * {@link #leave(PlayerId)} for a group by its id.
     *
     * @return the group without them, or {@code Group.NotMember}
     */
    Result<Group> leave(PlayerId player, String groupId);

    /** {@link #kick(PlayerId, PlayerId, Duration)} for a group by its id. */
    Result<Group> kick(PlayerId owner, String groupId, PlayerId member, Duration ban);

    /** {@link #transfer(PlayerId, PlayerId)} for a group by its id. */
    Result<Group> transfer(PlayerId owner, String groupId, PlayerId member);

    /** {@link #promote(PlayerId, PlayerId, boolean)} for a group by its id. */
    Result<Group> promote(PlayerId owner, String groupId, PlayerId member, boolean up);

    /** {@link #disband(PlayerId)} for a group by its id. */
    Result<Group> disband(PlayerId owner, String groupId);

    /**
     * Offers an alliance from one group to another, or accepts the one the other offered.
     *
     * @return the other group, or {@code Group.NotOwner} or {@code Group.NotFound}
     */
    Result<Group> ally(PlayerId owner, String groupId, String otherGroupId);

    /**
     * Ends the alliance of two groups, or takes back an offer.
     *
     * @return the other group, or {@code Group.NotOwner} or {@code Group.NotFound}
     */
    Result<Group> unally(PlayerId owner, String groupId, String otherGroupId);

    /**
     * Tells a listener whenever a player joins or leaves a group or their main group changes. It runs after the
     * change, in order, off the game's threads; it may call this API, and what it throws is logged.
     *
     * @param listener receives each change
     */
    void onChange(Consumer<Group.Change> listener);

    /**
     * Keeps a membership from players outside the group, or shows it again. Only types that are
     * {@link Group.Type#secret} allow it, and never for the owner or for the player's main group. A hidden membership
     * gives no bonuses and counts for nobody else's.
     * <p>
     * Every other call here still gives mods hidden members: {@link #all(PlayerId)}, {@link Group#members} and
     * {@link #onChange} included. Before you show a player who is where, ask {@link Group#shows} or {@link #visible}.
     *
     * @return the group, or {@code Group.NotMember}, {@code Group.NotSecret}, {@code Group.OwnerShows} or
     *     {@code Group.MainShows}
     */
    Result<Group> hide(PlayerId player, String groupId, boolean hidden);

    /** The groups of a player that another player may know about. */
    List<Group> visible(PlayerId viewer, PlayerId subject);

    /**
     * @param groupId a group's id
     * @return the group, if there is one
     */
    Optional<Group> find(String groupId);

    /**
     * Makes one of a player's groups their main one, as if they chose it themselves: once every 24 hours.
     *
     * @return the group, or {@code Group.NotMember} or {@code Group.MainTooSoon}
     */
    Result<Group> main(PlayerId player, String groupId);

    /**
     * Makes one of a player's groups their main one at any time, for admins and for mods acting on their own. It
     * does not count as the player's own choice.
     *
     * @return the group, {@code Group.NotMember}, or {@code Group.Hidden}: a hidden membership becomes the main one
     *     only if the player chooses it
     */
    Result<Group> mainByAdmin(PlayerId player, String groupId);

    /**
     * @return whether a player is the group's owner or has a rank its type trusts with this
     */
    boolean may(PlayerId player, String groupId, Group.Permission permission);

    /**
     * @param group a group
     * @return its level, from 1
     */
    int level(Group group);

    /**
     * Chooses which of the player's groups their group commands act on, as {@code /hx-group-select} does.
     *
     * @return the group, or {@code Group.NotMember}
     */
    Result<Group> select(PlayerId player, String groupId);
}
