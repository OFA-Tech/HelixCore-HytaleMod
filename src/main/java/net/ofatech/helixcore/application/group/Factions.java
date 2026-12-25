package net.ofatech.helixcore.application.group;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.FactionsApi;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.domain.model.group.Faction;
import net.ofatech.helixcore.domain.model.group.Group;

/** The factions and the offers not yet answered. Everything runs under {@link GroupService}'s lock. */
final class Factions implements FactionsApi {

    private final GroupService groups;
    private final Map<String, Faction> all = new LinkedHashMap<>();
    private final List<Faction.Invite> offers = new ArrayList<>();
    private final List<Consumer<Faction.Change>> listeners = new CopyOnWriteArrayList<>();

    Factions(GroupService groups) {
        this.groups = groups;
    }

    /**
     * Takes in the saved factions, without the member groups that are gone; called once the groups are read.
     *
     * @return a line for each group and faction left out
     */
    Loaded load(List<Faction> saved) {
        List<String> left = new ArrayList<>();
        Map<String, String> heirs = new HashMap<>();
        List<Faction> stranded = new ArrayList<>();
        for (Faction faction : saved) {
            List<String> gone = new ArrayList<>();
            for (String id : faction.joined().keySet()) {
                boolean missing = groups.find(id).isEmpty();
                if (missing || of(id).isPresent()) {
                    gone.add(id);
                    left.add("Left group " + id + " out of the saved faction " + faction.name() + ": it "
                            + (missing ? "no longer exists." : "is already in another faction."));
                }
            }
            Optional<String> heir = faction.joined().keySet().stream()
                    .filter(id -> !gone.contains(id))
                    .findFirst();
            if (heir.isEmpty()) {
                left.add("Set aside the saved faction " + faction.name()
                        + ": no group of it is left; it stays in the file.");
                stranded.add(faction);
                continue;
            }
            if (faction.joined().size() - gone.size() < 2) {
                left.add("Left out the saved faction " + faction.name() + ": it has fewer than two groups.");
                heirs.put(faction.id(), heir.get());
                continue;
            }
            for (String id : gone) {
                faction = faction.without(id);
            }
            all.put(faction.id(), faction);
        }
        return new Loaded(left, heirs, stranded);
    }

    /**
     * @param heirs the group that takes over, by the id of a faction that has only it left
     */
    record Loaded(List<String> said, Map<String, String> heirs, List<Faction> stranded) {}

    boolean named(String name) {
        return all.values().stream().anyMatch(faction -> faction.name().equalsIgnoreCase(name));
    }

    /** A group is no more. The caller saves and tells. */
    void dropped(String groupId) {
        offers.removeIf(offer -> offer.from().equals(groupId) || offer.to().equals(groupId));
        of(groupId).ifPresent(faction -> take(faction, groupId));
    }

    @Override
    public Result<Faction.Invite> invite(PlayerId player, String groupId, String otherGroupId, String name) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                Result<Group> mine = groups.allowed(player, groupId, Group.Permission.RELATIONS);
                if (!mine.isSuccess()) {
                    return Result.failure(mine.error());
                }
                Optional<Group> other =
                        groups.find(otherGroupId).filter(group -> !group.id().equals(groupId));
                if (other.isEmpty()) {
                    return Result.failure(Error.notFound(
                            "Faction.NoSuchGroup",
                            Text.key("helixcore.refusal.faction_no_such_group", "There is no such other group.")));
                }
                Optional<Error> barred = barred(mine.value(), other.get());
                if (barred.isPresent()) {
                    return Result.failure(barred.get());
                }
                if (of(otherGroupId).isPresent()) {
                    return Result.failure(alreadyIn());
                }
                Faction.Invite offer;
                Optional<Faction> own = of(groupId);
                if (own.isPresent()) {
                    if (!own.get().lead().equals(groupId)) {
                        return Result.failure(notLead());
                    }
                    offer = new Faction.Invite(
                            groupId, otherGroupId, own.get().id(), own.get().name());
                } else {
                    String trimmed = name == null ? "" : name.trim();
                    if (trimmed.length() < 2 || trimmed.length() > 24) {
                        return Result.failure(Error.validation(
                                "Faction.BadName",
                                Text.key(
                                        "helixcore.refusal.faction_bad_name",
                                        "A faction's name has 2 to 24 characters.")));
                    }
                    if (groups.nameTaken(trimmed)) {
                        return Result.failure(nameTaken());
                    }
                    offer = new Faction.Invite(groupId, otherGroupId, "", trimmed);
                }
                offers.removeIf(old -> old.from().equals(groupId) && old.to().equals(otherGroupId));
                offers.add(offer);
                return Result.success(offer);
            }
        }
    }

    @Override
    public Result<Faction> accept(PlayerId player, String groupId, String fromGroupId) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                Result<Group> mine = groups.allowed(player, groupId, Group.Permission.RELATIONS);
                if (!mine.isSuccess()) {
                    return Result.failure(mine.error());
                }
                Optional<Faction.Invite> open = offers.stream()
                        .filter(offer ->
                                offer.from().equals(fromGroupId) && offer.to().equals(groupId))
                        .findFirst();
                Optional<Group> from = groups.find(fromGroupId);
                if (open.isEmpty() || from.isEmpty()) {
                    return Result.failure(noInvite());
                }
                Faction.Invite offer = open.get();
                Optional<Faction> theirs = of(fromGroupId);
                if (!theirs.map(Faction::id).orElse("").equals(offer.factionId())
                        || theirs.isPresent() && !theirs.get().lead().equals(fromGroupId)) {
                    return Result.failure(noInvite());
                }
                Optional<Error> barred = barred(mine.value(), from.get());
                if (barred.isPresent()) {
                    return Result.failure(barred.get());
                }
                if (of(groupId).isPresent()) {
                    return Result.failure(alreadyIn());
                }
                if (groups.atWar(groupId) || groups.atWar(fromGroupId)) {
                    return Result.failure(atWar());
                }
                Set<String> there =
                        theirs.map(faction -> faction.joined().keySet()).orElse(Set.of(fromGroupId));
                Optional<Error> together = groups.joinBarred(there, Set.of(groupId));
                if (together.isPresent()) {
                    return Result.failure(together.get());
                }
                if (theirs.isEmpty() && groups.nameTaken(offer.name())) {
                    return Result.failure(nameTaken());
                }
                long now = groups.now();
                Faction next = theirs.map(faction -> faction.with(groupId, now))
                        .orElseGet(() -> new Faction(
                                "faction:" + UUID.randomUUID(),
                                offer.name(),
                                fromGroupId,
                                Map.of(fromGroupId, now, groupId, now)));
                groups.endOwnRelations(groupId);
                if (theirs.isEmpty()) {
                    groups.endOwnRelations(fromGroupId);
                }
                all.put(next.id(), next);
                // What either offered or was offered before no longer fits.
                offers.removeIf(old -> old.from().equals(groupId)
                        || old.to().equals(groupId)
                        || theirs.isEmpty()
                                && (old.from().equals(fromGroupId) || old.to().equals(fromGroupId)));
                changed(theirs.isEmpty() ? Faction.Change.Step.FOUNDED : Faction.Change.Step.JOINED, next, groupId);
                groups.changedFactions();
                return Result.success(next);
            }
        }
    }

    @Override
    public List<Faction.Invite> invites(PlayerId player, String groupId) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                if (!groups.allowed(player, groupId, Group.Permission.RELATIONS).isSuccess()) {
                    return List.of();
                }
                return offers.stream()
                        .filter(offer -> offer.to().equals(groupId))
                        .toList();
            }
        }
    }

    @Override
    public Result<Faction> leave(PlayerId player, String groupId) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                Result<Faction> mine = member(player, groupId);
                if (mine.isSuccess() && groups.atWar(groupId)) {
                    return Result.failure(atWar());
                }
                return mine.isSuccess() ? without(mine.value(), groupId) : mine;
            }
        }
    }

    @Override
    public Result<Faction> remove(PlayerId player, String groupId, String otherGroupId) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                Result<Faction> mine = leading(player, groupId, otherGroupId);
                return mine.isSuccess() ? without(mine.value(), otherGroupId) : mine;
            }
        }
    }

    @Override
    public Result<Faction> lead(PlayerId player, String groupId, String otherGroupId) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                Result<Faction> mine = leading(player, groupId, otherGroupId);
                if (!mine.isSuccess()) {
                    return mine;
                }
                Faction next = mine.value().ledBy(otherGroupId);
                all.put(next.id(), next);
                changed(Faction.Change.Step.LEAD, next, otherGroupId);
                groups.changedFactions();
                return Result.success(next);
            }
        }
    }

    @Override
    public Optional<Faction> of(String groupId) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                return all.values().stream()
                        .filter(faction -> faction.joined().containsKey(groupId))
                        .findFirst();
            }
        }
    }

    @Override
    public List<Faction> all() {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                return List.copyOf(all.values());
            }
        }
    }

    @Override
    public Result<Faction> end(String factionId) {
        try (var _ = Later.hold()) {
            synchronized (groups) {
                Faction faction = all.get(factionId);
                if (faction == null) {
                    return Result.failure(noSuchFaction());
                }
                ended(faction, "", "");
                groups.settleWaiting();
                groups.changedFactions();
                return Result.success(faction);
            }
        }
    }

    @Override
    public void onChange(Consumer<Faction.Change> listener) {
        listeners.add(listener);
    }

    private Result<Faction> without(Faction faction, String groupId) {
        take(faction, groupId);
        groups.changedFactions();
        return Result.success(faction.without(groupId));
    }

    // A faction with one group left is none.
    private void take(Faction faction, String groupId) {
        if (faction.joined().size() <= 2) {
            changed(Faction.Change.Step.LEFT, faction, groupId);
            String heir = faction.joined().keySet().stream()
                    .filter(id -> !id.equals(groupId))
                    .findFirst()
                    .orElse("");
            ended(faction, groupId, heir);
            return;
        }
        Faction next = faction.without(groupId);
        all.put(next.id(), next);
        changed(Faction.Change.Step.LEFT, next, groupId);
    }

    private void ended(Faction faction, String groupId, String heir) {
        all.remove(faction.id());
        groups.factionEnded(faction.id(), heir);
        offers.removeIf(offer -> offer.factionId().equals(faction.id()));
        changed(Faction.Change.Step.ENDED, faction, groupId);
    }

    private void changed(Faction.Change.Step step, Faction faction, String groupId) {
        Faction.Change change = new Faction.Change(step, faction, groupId);
        groups.later(() -> groups.hear(listeners, change));
    }

    private Result<Faction> member(PlayerId player, String groupId) {
        Result<Group> mine = groups.allowed(player, groupId, Group.Permission.RELATIONS);
        if (!mine.isSuccess()) {
            return Result.failure(mine.error());
        }
        return of(groupId)
                .map(Result::success)
                .orElseGet(() -> Result.failure(Error.notFound(
                        "Faction.NotIn", Text.key("helixcore.refusal.faction_not_in", "The group is in no faction."))));
    }

    // The faction the group leads, for something done to another of its members.
    private Result<Faction> leading(PlayerId player, String groupId, String otherGroupId) {
        Result<Faction> mine = member(player, groupId);
        if (!mine.isSuccess()) {
            return mine;
        }
        if (!mine.value().lead().equals(groupId)) {
            return Result.failure(notLead());
        }
        if (groupId.equals(otherGroupId) || !mine.value().joined().containsKey(otherGroupId)) {
            return Result.failure(Error.notFound(
                    "Faction.NotMember",
                    Text.key("helixcore.refusal.faction_not_member", "That group is not another of the faction's.")));
        }
        if (groups.atWar(groupId)) {
            return Result.failure(atWar());
        }
        return mine;
    }

    // Why these two cannot be in a faction together, whatever their factions are now.
    private Optional<Error> barred(Group one, Group other) {
        Optional<Error> unread = groups.warsUnread();
        if (unread.isPresent()) {
            return unread;
        }
        if (!groups.type(one).war() || !groups.type(other).war()) {
            return Optional.of(Error.validation(
                    "Faction.TypeCannotJoin",
                    Text.key(
                            "helixcore.refusal.faction_type_cannot_join",
                            "Only groups that can go to war can be in a faction.")));
        }
        return groups.damaged(one.id(), other.id());
    }

    private static Error alreadyIn() {
        return Error.conflict(
                "Faction.AlreadyIn",
                Text.key("helixcore.refusal.faction_already_in", "That group is already in a faction."));
    }

    static Error notLead() {
        return Error.conflict(
                "Faction.NotLead",
                Text.key("helixcore.refusal.faction_not_lead", "Only the faction's leading group can do this."));
    }

    private static Error atWar() {
        return Error.conflict(
                "Faction.AtWar", Text.key("helixcore.refusal.faction_at_war", "This cannot be done during a war."));
    }

    static Error noSuchFaction() {
        return Error.notFound(
                "Faction.NotFound", Text.key("helixcore.refusal.faction_not_found", "There is no such faction."));
    }

    static Error noInvite() {
        return Error.notFound(
                "Faction.NoInvite",
                Text.key("helixcore.refusal.faction_no_invite", "That group has not offered this."));
    }

    private static Error nameTaken() {
        return Error.conflict(
                "Faction.NameTaken",
                Text.key("helixcore.refusal.faction_name_taken", "That name is already a group's or a faction's."));
    }
}
