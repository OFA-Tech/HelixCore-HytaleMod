package net.ofatech.helixcore.api;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.group.Faction;

/**
 * Factions: groups made of groups. A group decides itself whether it joins or leaves; everything a faction does is
 * decided by its leading group. In both, the player needs the group's permission for relationships.
 */
public interface FactionsApi {

    /**
     * Offers another group to join this group's faction, or, when this group has none, to found one with it.
     *
     * @param name the new faction's name; not read when the group already has a faction
     */
    Result<Faction.Invite> invite(PlayerId player, String groupId, String otherGroupId, String name);

    /**
     * Takes the offer {@code fromGroupId} made to {@code groupId}.
     *
     * @return the faction founded or joined
     */
    Result<Faction> accept(PlayerId player, String groupId, String fromGroupId);

    /**
     * @return the open offers to this group; empty when the player may not answer them
     */
    List<Faction.Invite> invites(PlayerId player, String groupId);

    /**
     * @return the faction as it is afterwards; with one group left it has ended
     */
    Result<Faction> leave(PlayerId player, String groupId);

    /**
     * @param groupId the leading group, which the player acts for
     * @param otherGroupId the member group to remove
     */
    Result<Faction> remove(PlayerId player, String groupId, String otherGroupId);

    /**
     * Hands the lead to another member group.
     *
     * @param groupId the leading group, which the player acts for
     */
    Result<Faction> lead(PlayerId player, String groupId, String otherGroupId);

    /**
     * @return the faction that group is in
     */
    Optional<Faction> of(String groupId);

    /**
     * @return every faction
     */
    List<Faction> all();

    /**
     * Ends a faction, whatever its groups say; for admins.
     *
     * @return the faction as it was
     */
    Result<Faction> end(String factionId);

    /**
     * @param listener told what happened to a faction, after it is saved
     */
    void onChange(Consumer<Faction.Change> listener);
}
