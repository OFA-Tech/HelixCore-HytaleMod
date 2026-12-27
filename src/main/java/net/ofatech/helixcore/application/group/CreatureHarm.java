package net.ofatech.helixcore.application.group;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.IndividualsApi.Answerer;
import net.ofatech.helixcore.domain.model.individual.Individual;

/**
 * Who answers for a hit: the player who struck, or a creature's owner or group. A creature is found as a summon by
 * its live body, or as a saved creature by that body's id.
 *
 * @param <R> what the game calls a live body
 */
public final class CreatureHarm<R> {

    private final Function<R, Optional<PlayerId>> summoner;
    private final Function<UUID, Optional<Individual>> record;
    private final GroupService groups;
    private final Function<UUID, Optional<String>> befriended;

    /** @param befriended the group that befriended the camp this live body is a member of */
    public CreatureHarm(
            Function<R, Optional<PlayerId>> summoner,
            Function<UUID, Optional<Individual>> record,
            GroupService groups,
            Function<UUID, Optional<String>> befriended) {
        this.befriended = befriended;
        this.summoner = summoner;
        this.record = record;
        this.groups = groups;
    }

    /**
     * @param player the player who struck, or {@code null} when a creature did
     * @param ref the live body that struck, or {@code null}
     * @param body its id, or {@code null}
     * @return the player who answers for the hit; empty for a group's creature and a creature of nobody
     */
    public Optional<UUID> answers(UUID player, R ref, UUID body) {
        if (player != null) {
            return Optional.of(player);
        }
        Optional<PlayerId> owner = ref == null ? Optional.empty() : summoner.apply(ref);
        return answerer(owner, () -> saved(body)).map(Answerer::player).map(PlayerId::value);
    }

    /** The one rule for who answers for a creature: its summoner, or else the owner or group of its record. */
    public static Optional<Answerer> answerer(Optional<PlayerId> summoner, Supplier<Optional<Individual>> record) {
        return summoner.map(player -> new Answerer(player, null))
                .or(() -> record.get()
                        .filter(one -> one.group() != null || one.owner() != null)
                        .map(one -> one.group() != null
                                ? new Answerer(null, one.group())
                                : new Answerer(PlayerId.of(one.owner()), null)));
    }

    /** Whether the hit does no harm to this player, as the groups say; the arguments are those of {@link #answers}. */
    public boolean spared(UUID player, R ref, UUID body, UUID target) {
        PlayerId hurt = PlayerId.of(target);
        Optional<UUID> one = answers(player, ref, body);
        if (one.isPresent()) {
            return groups.protectedFrom(PlayerId.of(one.get()), hurt);
        }
        return group(body).map(group -> groups.protectedFromGroup(group, hurt)).orElse(false);
    }

    /**
     * Whether a hit does no harm to a player's summon or adopted creature: anybody else needs PvP on in that world and
     * has to be one the groups let harm the owner. A befriended camp's member is spared by whom the groups let harm
     * that group's creatures. Other creatures of a group or of nobody are not covered, and neither is a hit by a wild
     * creature.
     *
     * @param pvp whether PvP is on where the creature is
     */
    public boolean sparedCreature(UUID player, R ref, UUID body, R victim, UUID victimBody, BooleanSupplier pvp) {
        Optional<UUID> owner = answers(null, victim, victimBody);
        Optional<UUID> one = answers(player, ref, body);
        if (owner.isEmpty()) {
            Optional<String> tied = tied(victimBody);
            if (tied.isEmpty()) {
                return false;
            }
            return one.map(hitter -> groups.protectedFromGroup(tied.get(), PlayerId.of(hitter)))
                    .orElseGet(() -> group(body)
                            .map(group -> groups.protectedBetweenGroups(group, tied.get()))
                            .orElse(false));
        }
        if (one.equals(owner)) {
            return false;
        }
        // A befriended camp stays wild to everyone its group does not protect, PvP or not.
        if (!playersOwn(player, ref, body) && tied(body).isPresent()) {
            return spared(player, ref, body, owner.get());
        }
        return playersOwn(player, ref, body) && (!pvp.getAsBoolean() || spared(player, ref, body, owner.get()));
    }

    /** Whether this is a player, their creature or a group's creature; the arguments are those of {@link #answers}. */
    public boolean playersOwn(UUID player, R ref, UUID body) {
        return answers(player, ref, body).isPresent()
                || saved(body).map(Individual::group).isPresent();
    }

    // The group a creature strikes for: its own, or the one that befriended its camp.
    private Optional<String> group(UUID body) {
        return saved(body).map(Individual::group).or(() -> tied(body));
    }

    private Optional<String> tied(UUID body) {
        return body == null ? Optional.empty() : befriended.apply(body);
    }

    private Optional<Individual> saved(UUID body) {
        return body == null ? Optional.empty() : record.apply(body);
    }
}
