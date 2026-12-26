package net.ofatech.helixcore.application.power;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.UniquesApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService.Warnings;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.ports.UniqueStore;

/** Who holds each limited power, and what holding it gives. */
public final class UniqueService implements UniquesApi {

    private final Entries<Unique> uniques;
    private final Map<String, List<UUID>> holders = new HashMap<>();
    private final UniqueStore store;
    private final PowersApi powers;
    private final Warnings warnings;

    /**
     * @param store remembers the holders between runs
     * @param powers carries what a held power gives
     * @param warnings tells a player what they gained or lost
     */
    public UniqueService(Tables tables, UniqueStore store, PowersApi powers, Warnings warnings) {
        uniques = new Entries<>(tables, "uniques", "One-holder powers");
        this.store = store;
        this.powers = powers;
        this.warnings = warnings;
        store.load().forEach((id, held) -> holders.put(id, new ArrayList<>(held)));
    }

    @Override
    public Subscription register(String modId, int priority, Unique unique) {
        return uniques.put(modId, priority, unique.id(), unique);
    }

    @Override
    public synchronized List<Unique> registered() {
        return List.copyOf(uniques.values());
    }

    @Override
    public Result<Unique> claim(PlayerId player, String uniqueId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Unique unique = uniques.get(uniqueId);
                if (unique == null) {
                    return Result.failure(Error.notFound(
                            "Uniques.Unknown",
                            Text.key("helixcore.refusal.uniques_unknown", "There is no power {name}.")
                                    .with("name", uniqueId)));
                }
                if (!holds(player, uniqueId)) {
                    if (held(uniqueId).size() >= unique.holders()) {
                        Text full = unique.holders() == 1
                                ? Text.key("helixcore.refusal.uniques_held", "{name} already has a holder.")
                                : Text.key("helixcore.refusal.uniques_full", "{name} has all the holders it can.");
                        return Result.failure(Error.conflict("Uniques.Held", full.with("name", unique.name())));
                    }
                    give(player, unique);
                }
                return Result.success(unique);
            }
        }
    }

    @Override
    public boolean release(String uniqueId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                List<UUID> all = List.copyOf(held(uniqueId));
                all.forEach(holder -> release(PlayerId.of(holder), uniqueId));
                return !all.isEmpty();
            }
        }
    }

    @Override
    public boolean release(PlayerId player, String uniqueId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!holds(player, uniqueId)) {
                    return false;
                }
                held(uniqueId).remove(player.value());
                holders.values().removeIf(List::isEmpty);
                save();
                carry(player, uniqueId);
                Unique unique = uniques.get(uniqueId);
                Later.run(() -> warnings.post(
                        player,
                        unique == null ? uniqueId : unique.name(),
                        Refusals.said(player, Text.key("helixcore.answer.unique_lost", "It is yours no longer."))));
                return true;
            }
        }
    }

    @Override
    public synchronized Optional<PlayerId> holder(String uniqueId) {
        return held(uniqueId).stream().findFirst().map(PlayerId::of);
    }

    @Override
    public synchronized List<PlayerId> holders(String uniqueId) {
        return held(uniqueId).stream().map(PlayerId::of).toList();
    }

    /** Called when one player kills another: the powers that are taken by a kill change hands. */
    public void onKill(PlayerId killer, PlayerId victim) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                List<Unique> taken = new ArrayList<>();
                for (Unique unique : uniques.values()) {
                    // A killer who already holds it takes nothing, and the victim keeps theirs.
                    if (unique.takenByKill()
                            && holds(victim, unique.id())
                            && (killer.equals(victim) || !holds(killer, unique.id()))) {
                        taken.add(unique);
                    }
                }
                for (Unique unique : taken) {
                    release(victim, unique.id());
                    give(killer, unique);
                }
            }
        }
    }

    /** Gives a player who joined what the powers they hold give. */
    public void load(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                for (Unique unique : uniques.values()) {
                    if (holds(player, unique.id())) {
                        carry(player, unique.id());
                    }
                }
            }
        }
    }

    private void give(PlayerId player, Unique unique) {
        holders.computeIfAbsent(unique.id(), id -> new ArrayList<>()).add(player.value());
        save();
        carry(player, unique.id());
        Later.run(() -> warnings.post(
                player,
                unique.name(),
                Refusals.said(
                        player,
                        unique.holders() == 1
                                ? Text.key("helixcore.answer.unique_yours", "It is yours, and yours alone.")
                                : Text.key("helixcore.answer.unique_yours_shared", "It is yours."))));
    }

    private List<UUID> held(String uniqueId) {
        return holders.getOrDefault(uniqueId, List.of());
    }

    private boolean holds(PlayerId player, String uniqueId) {
        return held(uniqueId).contains(player.value());
    }

    private void save() {
        Map<String, List<UUID>> copy = new HashMap<>();
        holders.forEach((id, held) -> copy.put(id, List.copyOf(held)));
        store.save(copy);
    }

    private static String source(String uniqueId) {
        return "unique:" + uniqueId;
    }

    private void carry(PlayerId player, String uniqueId) {
        Later.run(
                () -> Newest.give(() -> gives(player, uniqueId), gives -> powers.set(player, source(uniqueId), gives)));
    }

    private synchronized List<Contribution> gives(PlayerId player, String uniqueId) {
        Unique unique = uniques.get(uniqueId);
        return unique != null && holds(player, uniqueId) ? unique.gives() : List.of();
    }
}
