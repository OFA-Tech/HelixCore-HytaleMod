package net.ofatech.helixcore.application.power;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.UniquesApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService.Warnings;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.ports.UniqueStore;

/** Who holds each one-holder power, and what holding it gives. */
public final class UniqueService implements UniquesApi {

    private final Entries<Unique> uniques;
    private final Map<String, UUID> holders = new HashMap<>();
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
        holders.putAll(store.load());
    }

    @Override
    public Subscription register(String modId, int priority, Unique unique) {
        return uniques.put(modId, priority, unique.id(), unique);
    }

    public synchronized List<Unique> registered() {
        return List.copyOf(uniques.values());
    }

    @Override
    public synchronized Result<Unique> claim(PlayerId player, String uniqueId) {
        Unique unique = uniques.get(uniqueId);
        if (unique == null) {
            return Result.failure(Error.notFound("Uniques.Unknown", "There is no power " + uniqueId + "."));
        }
        UUID holder = holders.get(uniqueId);
        if (holder != null && !holder.equals(player.value())) {
            return Result.failure(Error.conflict("Uniques.Held", unique.name() + " already has a holder."));
        }
        if (holder == null) {
            give(player, unique);
        }
        return Result.success(unique);
    }

    @Override
    public synchronized boolean release(String uniqueId) {
        UUID holder = holders.remove(uniqueId);
        if (holder == null) {
            return false;
        }
        store.save(Map.copyOf(holders));
        PlayerId player = PlayerId.of(holder);
        powers.set(player, source(uniqueId), List.of());
        Unique unique = uniques.get(uniqueId);
        warnings.post(player, unique == null ? uniqueId : unique.name(), "It is yours no longer.");
        return true;
    }

    @Override
    public synchronized Optional<PlayerId> holder(String uniqueId) {
        return Optional.ofNullable(holders.get(uniqueId)).map(PlayerId::of);
    }

    /** Called when one player kills another: the powers that are taken by a kill change hands. */
    public synchronized void onKill(PlayerId killer, PlayerId victim) {
        List<Unique> taken = new ArrayList<>();
        for (Unique unique : uniques.values()) {
            if (unique.takenByKill() && victim.value().equals(holders.get(unique.id()))) {
                taken.add(unique);
            }
        }
        for (Unique unique : taken) {
            release(unique.id());
            give(killer, unique);
        }
    }

    /** Gives a player who joined what the powers they hold give. */
    public synchronized void load(PlayerId player) {
        for (Unique unique : uniques.values()) {
            if (player.value().equals(holders.get(unique.id()))) {
                powers.set(player, source(unique.id()), unique.gives());
            }
        }
    }

    private void give(PlayerId player, Unique unique) {
        holders.put(unique.id(), player.value());
        store.save(Map.copyOf(holders));
        powers.set(player, source(unique.id()), unique.gives());
        warnings.post(player, unique.name(), "It is yours, and yours alone.");
    }

    private static String source(String uniqueId) {
        return "unique:" + uniqueId;
    }
}
