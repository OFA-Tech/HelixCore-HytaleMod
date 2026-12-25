package net.ofatech.helixcore.domain.model.group;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;

/**
 * Players who belong together: a party, a pack, a clan, a coven. A group has a type that sets its rules, a rank
 * for every member, experience gathered from what its members do, and perks its members share.
 *
 * @param id unique id; it stays the same when the owner changes
 * @param name the name players see
 * @param type the id of its {@link Type}
 * @param owner the member who leads it
 * @param ranks every member with their rank, the owner included
 * @param xp all the experience the group gathered
 * @param banned players who may not join, with the second (since 1970) their ban ends
 * @param open whether players may ask to join it
 * @param ownerSeen the second (since 1970) the owner was last online, for handing the lead on when they stay away
 * @param founded the second (since 1970) the group was made; zero for one made before groups had an age
 * @param joined the second (since 1970) each member joined; one who joined before this was kept is not in it
 * @param mains the members whose main group this is, with the second (since 1970) they last chose a main group;
 *     zero for one who never chose
 * @param hidden the members who keep this membership from players outside the group; never the owner, and never
 *     someone whose main group this is
 */
public record Group(
        String id,
        String name,
        String type,
        UUID owner,
        Map<UUID, String> ranks,
        long xp,
        Map<UUID, Long> banned,
        boolean open,
        long ownerSeen,
        long founded,
        Map<UUID, Long> joined,
        Map<UUID, Long> mains,
        Set<UUID> hidden) {

    /**
     * The rules of a kind of group.
     *
     * @param id unique id, for example {@code pack}
     * @param name the name players see
     * @param maxMembers the most members one group can have; 0 for no limit
     * @param ranks the ranks from lowest to highest; new members get the first, the owner the last
     * @param friendlyFire whether members can hurt each other
     * @param alliesProtected whether members of allied groups cannot be hurt
     * @param absentDays after how many days offline the owner loses the lead to the best-ranked member who has
     *     been in the group longest; 0 for never
     * @param perPlayer how many groups of this type a player can be in unless the server's admins say otherwise; 0
     *     for no limit
     * @param war whether groups of this type can go to war
     * @param permissions the lowest rank that has each permission; one that is not in it is the owner's alone
     * @param secret whether a member may hide being in a group of this type
     */
    public record Type(
            String id,
            String name,
            int maxMembers,
            List<String> ranks,
            boolean friendlyFire,
            boolean alliesProtected,
            int absentDays,
            int perPlayer,
            boolean war,
            Map<Permission, String> permissions,
            boolean secret) {

        /** A type whose members cannot hide. */
        public Type(
                String id,
                String name,
                int maxMembers,
                List<String> ranks,
                boolean friendlyFire,
                boolean alliesProtected,
                int absentDays,
                int perPlayer,
                boolean war,
                Map<Permission, String> permissions) {
            this(
                    id,
                    name,
                    maxMembers,
                    ranks,
                    friendlyFire,
                    alliesProtected,
                    absentDays,
                    perPlayer,
                    war,
                    permissions,
                    false);
        }

        /** A plain party: eight members, no hurting each other, three ranks. */
        public static final Type PARTY =
                new Type("party", "Party", 8, List.of("member", "officer", "leader"), false, true, 0);

        /** A type of which a player can be in one group. */
        public Type(
                String id,
                String name,
                int maxMembers,
                List<String> ranks,
                boolean friendlyFire,
                boolean alliesProtected,
                int absentDays) {
            this(id, name, maxMembers, ranks, friendlyFire, alliesProtected, absentDays, 1);
        }

        /** A type that cannot go to war and leaves every permission to the owner. */
        public Type(
                String id,
                String name,
                int maxMembers,
                List<String> ranks,
                boolean friendlyFire,
                boolean alliesProtected,
                int absentDays,
                int perPlayer) {
            this(id, name, maxMembers, ranks, friendlyFire, alliesProtected, absentDays, perPlayer, false, Map.of());
        }

        public Type {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            ranks = List.copyOf(Guard.notNull(ranks, "ranks"));
            if (ranks.isEmpty() || maxMembers < 0 || absentDays < 0 || perPlayer < 0) {
                throw new DomainException("Group type " + id + " needs at least one rank and no negative numbers");
            }
            permissions = Map.copyOf(Guard.notNull(permissions, "permissions"));
            for (String rank : permissions.values()) {
                // Checked here because height() takes an unknown rank for the lowest, which every member has.
                if (!ranks.contains(rank)) {
                    throw new DomainException("Group type " + id + " gives a permission to the unknown rank " + rank);
                }
            }
        }

        public String lowestRank() {
            return ranks.get(0);
        }

        public String ownerRank() {
            return ranks.get(ranks.size() - 1);
        }

        /**
         * @param rank a rank's name
         * @return how high it is, from 0; a rank this type does not have counts as the lowest
         */
        public int height(String rank) {
            return Math.max(0, ranks.indexOf(rank));
        }
    }

    /** Parts of running a group that a type can trust a rank with. Handing over and disbanding are never among them. */
    public enum Permission {
        INVITE,
        /** Seeing and answering who asks to join. */
        ANSWER,
        KICK,
        /** Moving members up and down, below one's own rank. */
        RANKS,
        /** Alliances and other relationships with groups. */
        RELATIONS,
        /** Signing contracts, once there are any. */
        CONTRACTS,
        /** Opening the group to requests, or closing it. */
        EDIT,
        /** Renaming, calling, sending away and releasing the group's creatures. */
        CREATURES
    }

    /**
     * Something members of a group have while the group and the member qualify.
     *
     * @param id unique id, for example {@code mymod:pack-tactics}
     * @param name the name players see
     * @param type the type of group it belongs to; empty for every type
     * @param minLevel the group level it opens at
     * @param minOnline how many members must be online
     * @param minNearby how many other members must be within {@code radius} of the member
     * @param radius how near "nearby" is, in blocks
     * @param minRank the lowest rank that gets it; empty for every member
     * @param gives what a qualifying member has
     * @param perNearby traits that grow with the other members nearby: the bonus is
     *     {@code base + perPoint * nearby}, with nearby counted up to {@code nearbyCap}
     * @param nearbyCap the most nearby members that count for {@code perNearby}
     * @param minDays how many days old the group must be, in days of the clock on the wall
     */
    public record Perk(
            String id,
            String name,
            Optional<String> type,
            int minLevel,
            int minOnline,
            int minNearby,
            double radius,
            String minRank,
            List<Contribution> gives,
            List<Scaling> perNearby,
            int nearbyCap,
            int minDays) {

        /** A perk for every type that only looks at the group's level and how many members are online. */
        public Perk(String id, String name, int minLevel, int minOnline, List<Contribution> gives) {
            this(id, name, Optional.empty(), minLevel, minOnline, 0, 0, "", gives, List.of(), 0, 0);
        }

        /** A perk for a group of any age. */
        public Perk(
                String id,
                String name,
                Optional<String> type,
                int minLevel,
                int minOnline,
                int minNearby,
                double radius,
                String minRank,
                List<Contribution> gives,
                List<Scaling> perNearby,
                int nearbyCap) {
            this(id, name, type, minLevel, minOnline, minNearby, radius, minRank, gives, perNearby, nearbyCap, 0);
        }

        public Perk {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            Guard.notNull(type, "type");
            Guard.notNull(minRank, "minRank");
            gives = List.copyOf(Guard.notNull(gives, "gives"));
            perNearby = List.copyOf(Guard.notNull(perNearby, "perNearby"));
        }

        /** Whether who is near a member matters for this perk, so it has to be looked at again as they move. */
        public boolean proximity() {
            return minNearby > 0 || !perNearby.isEmpty();
        }
    }

    /**
     * Something that changed about a player and a group.
     *
     * @param kind what changed
     * @param player whose membership it is
     * @param groupId the group joined or left, or the one that is their main group now
     */
    public record Change(Kind kind, UUID player, String groupId) {

        /** Founding a group is joining it; its end is leaving it, for every member. */
        public enum Kind {
            JOINED,
            LEFT,
            MAIN
        }
    }

    /** A group nobody hides in. */
    public Group(
            String id,
            String name,
            String type,
            UUID owner,
            Map<UUID, String> ranks,
            long xp,
            Map<UUID, Long> banned,
            boolean open,
            long ownerSeen,
            long founded,
            Map<UUID, Long> joined,
            Map<UUID, Long> mains) {
        this(id, name, type, owner, ranks, xp, banned, open, ownerSeen, founded, joined, mains, Set.of());
    }

    /** A new group with only its owner. */
    public Group(String id, String name, Type type, UUID owner, long now) {
        this(
                id,
                name,
                type.id(),
                owner,
                Map.of(owner, type.ownerRank()),
                0,
                Map.of(),
                false,
                now,
                now,
                Map.of(owner, now),
                Map.of(owner, 0L));
    }

    public Group {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notNull(owner, "owner");
        // Gson leaves missing fields null.
        type = type == null || type.isBlank() ? Type.PARTY.id() : type;
        ranks = ranks == null ? Map.of() : Map.copyOf(ranks);
        banned = banned == null ? Map.of() : Map.copyOf(banned);
        joined = joined == null ? Map.of() : Map.copyOf(joined);
        // A save from before main groups: each member had only this one.
        Map<UUID, Long> main = new HashMap<>();
        for (UUID member : ranks.keySet()) {
            Long chosen = mains == null ? Long.valueOf(0) : mains.get(member);
            if (chosen != null) {
                main.put(member, chosen);
            }
        }
        mains = Map.copyOf(main);
        // Choosing it as the main group, receiving the lead or leaving ends the hiding.
        Map<UUID, String> members = ranks;
        UUID leads = owner;
        Set<UUID> chosen = Set.copyOf(main.keySet());
        hidden = hidden == null
                ? Set.of()
                : hidden.stream()
                        .filter(member ->
                                members.containsKey(member) && !member.equals(leads) && !chosen.contains(member))
                        .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @param now the second (since 1970) now
     * @return how many whole days old the group is; zero for one whose founding is not known
     */
    public long ageDays(long now) {
        return founded <= 0 ? 0 : Math.max(0, (now - founded) / 86_400);
    }

    /**
     * @return this group founded then, for one that had no founding day
     */
    public Group foundedAt(long second) {
        return new Group(id, name, type, owner, ranks, xp, banned, open, ownerSeen, second, joined, mains, hidden);
    }

    /** Whether a player who typed this means this group: its name, in any case, or its id. */
    public boolean isCalled(String text) {
        return id.equals(text) || name.equalsIgnoreCase(text);
    }

    /** Whether a member may do something under the rules of this group's type; the owner may do everything. */
    public boolean may(UUID member, Permission permission, Type rules) {
        String lowest = rules.permissions().get(permission);
        return owner.equals(member)
                || lowest != null
                        && ranks.containsKey(member)
                        && rules.height(ranks.get(member)) >= rules.height(lowest);
    }

    public Set<UUID> members() {
        return ranks.keySet();
    }

    /** Takes in a new member. */
    public Group withMember(UUID member, String rank, long now) {
        Map<UUID, String> nextRanks = new HashMap<>(ranks);
        nextRanks.put(member, rank);
        Map<UUID, Long> nextJoined = new HashMap<>(joined);
        nextJoined.put(member, now);
        return new Group(
                id, name, type, owner, nextRanks, xp, banned, open, ownerSeen, founded, nextJoined, mains, hidden);
    }

    public Group withRank(UUID member, String rank) {
        Map<UUID, String> next = new HashMap<>(ranks);
        next.put(member, rank);
        return new Group(id, name, type, owner, next, xp, banned, open, ownerSeen, founded, joined, mains, hidden);
    }

    public Group withoutMember(UUID member) {
        Map<UUID, String> next = new HashMap<>(ranks);
        next.remove(member);
        Map<UUID, Long> nextJoined = new HashMap<>(joined);
        nextJoined.remove(member);
        return new Group(id, name, type, owner, next, xp, banned, open, ownerSeen, founded, nextJoined, mains, hidden);
    }

    /** Hands the lead to a member: they get the owner's rank and the old owner the one just below it. */
    public Group withOwner(UUID next, Type rules, long now) {
        Map<UUID, String> changed = new HashMap<>(ranks);
        if (changed.containsKey(owner)) {
            changed.put(owner, rules.ranks().get(Math.max(0, rules.ranks().size() - 2)));
        }
        changed.put(next, rules.ownerRank());
        return new Group(id, name, type, next, changed, xp, banned, open, now, founded, joined, mains, hidden);
    }

    /**
     * Makes this a member's main group.
     *
     * @param chosenAt the second (since 1970) they last chose a main group; zero if they never did
     */
    public Group withMain(UUID member, long chosenAt) {
        Map<UUID, Long> next = new HashMap<>(mains);
        next.put(member, chosenAt);
        return withMains(next);
    }

    public Group withoutMain(UUID member) {
        Map<UUID, Long> next = new HashMap<>(mains);
        next.remove(member);
        return withMains(next);
    }

    private Group withMains(Map<UUID, Long> next) {
        return new Group(id, name, type, owner, ranks, xp, banned, open, ownerSeen, founded, joined, next, hidden);
    }

    public Group withHidden(UUID member, boolean hide) {
        Set<UUID> next = new HashSet<>(hidden);
        if (hide) {
            next.add(member);
        } else {
            next.remove(member);
        }
        return new Group(id, name, type, owner, ranks, xp, banned, open, ownerSeen, founded, joined, mains, next);
    }

    /** Whether a viewer may learn that a member is in this group: members see each other. */
    public boolean shows(UUID member, UUID viewer) {
        return !hidden.contains(member) || ranks.containsKey(viewer);
    }

    public Group withXp(long more) {
        return new Group(
                id,
                name,
                type,
                owner,
                ranks,
                xp + Math.max(0, more),
                banned,
                open,
                ownerSeen,
                founded,
                joined,
                mains,
                hidden);
    }

    public Group withBan(UUID player, long until) {
        Map<UUID, Long> next = new HashMap<>(banned);
        next.put(player, until);
        return new Group(id, name, type, owner, ranks, xp, next, open, ownerSeen, founded, joined, mains, hidden);
    }

    public Group withOpen(boolean next) {
        return new Group(id, name, type, owner, ranks, xp, banned, next, ownerSeen, founded, joined, mains, hidden);
    }

    public Group withOwnerSeen(long now) {
        return new Group(id, name, type, owner, ranks, xp, banned, open, now, founded, joined, mains, hidden);
    }
}
