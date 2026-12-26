package net.ofatech.helixcore.application.summon;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.Summoner;

/** Which body is the live one of each summon that is out. */
public final class Bodies<R> {

    /** What to do with a body that loads. */
    public enum Verdict {
        KEEP,
        REMOVE,
        LEAVE
    }

    public record Live<R>(PlayerId owner, String summonId, R ref) {}

    // A body that is being teleported or changing its role is gone for a few ticks, and has not been unloaded.
    private static final long PASSING = 5_000;

    // The token is the body's own component: the game hands the very same one over when it moves a body to another
    // world or changes its role, and reads a new one from disk for anything else.
    private static final class Entry<R> {
        private final PlayerId owner;
        private final Summoner.Call call;
        private String name;
        private String world;
        private Object token;
        private R ref;
        private long gone;

        private Entry(PlayerId owner, Summoner.Call call) {
            this.owner = owner;
            this.call = call;
        }
    }

    private final LongSupplier millis;
    private final Predicate<R> valid;
    private final Map<UUID, Entry<R>> out = new LinkedHashMap<>();
    private Predicate<UUID> records = record -> false;

    /**
     * @param valid whether a body's reference still points at it
     */
    public Bodies(LongSupplier millis, Predicate<R> valid) {
        this.millis = millis;
        this.valid = valid;
    }

    /** A world was removed, and whatever was in it went with it. */
    public synchronized void closed(String world) {
        out.values().removeIf(entry -> entry.world.equals(world));
    }

    // A world that shuts down invalidates its references without a word about each entity.
    private void expire() {
        for (Entry<R> entry : out.values()) {
            if (entry.ref != null && !valid.test(entry.ref)) {
                entry.ref = null;
                // Not passing through: a removal tells us before the reference dies.
                entry.gone = millis.getAsLong() - PASSING;
            }
        }
    }

    /**
     * @param broken whether a record is there but cannot be read
     */
    public synchronized void broken(Predicate<UUID> broken) {
        records = broken;
    }

    public synchronized void add(PlayerId owner, Summoner.Call call, String world, Object token, R ref) {
        Entry<R> entry = new Entry<>(owner, call);
        entry.name = call.name();
        entry.world = world;
        entry.token = token;
        entry.ref = ref;
        out.put(call.body(), entry);
    }

    private final java.util.Set<UUID> unread = new java.util.HashSet<>();

    public synchronized Verdict arrived(UUID body, UUID record, String world, Object token, R ref) {
        if (record != null && records.test(record)) {
            unread.add(body);
            return Verdict.LEAVE;
        }
        expire();
        Entry<R> entry = out.get(body);
        if (entry == null) {
            return Verdict.REMOVE;
        }
        if (entry.token != token && (entry.ref != null || !entry.world.equals(world))) {
            return Verdict.REMOVE;
        }
        entry.world = world;
        entry.token = token;
        entry.ref = ref;
        return Verdict.KEEP;
    }

    /**
     * @param unloaded whether the body is still somewhere, as opposed to dead or removed
     */
    public synchronized void left(UUID body, Object token, boolean unloaded) {
        Entry<R> entry = out.get(body);
        if (entry == null || entry.token != token) {
            return;
        }
        if (unloaded) {
            entry.ref = null;
            entry.gone = millis.getAsLong();
        } else {
            out.remove(body);
        }
    }

    /**
     * Keeps the new name for a body of this record, loaded or not.
     *
     * @return the body to show it on now, if one is loaded
     */
    public synchronized Optional<R> rename(PlayerId owner, UUID record, String name) {
        Optional<R> loaded = Optional.empty();
        for (Entry<R> entry : out.values()) {
            if (entry.owner.equals(owner) && record.equals(entry.call.record())) {
                entry.name = name;
                loaded = Optional.ofNullable(entry.ref);
            }
        }
        return loaded;
    }

    /** Whose summon this body is, loaded or not. */
    public synchronized boolean unread(UUID body) {
        return unread.contains(body);
    }

    public synchronized Optional<PlayerId> owner(UUID body) {
        return Optional.ofNullable(out.get(body)).map(entry -> entry.owner);
    }

    /** The name the body should show; null for none. */
    public synchronized String name(UUID body) {
        Entry<R> entry = out.get(body);
        return entry == null ? null : entry.name;
    }

    public synchronized boolean isEmpty() {
        return out.isEmpty();
    }

    public synchronized int active(PlayerId owner, String summonId) {
        return (int) out(owner, summonId).stream().filter(Summoner.Out::present).count();
    }

    public synchronized List<Summoner.Out> out(PlayerId owner, String summonId) {
        expire();
        long now = millis.getAsLong();
        List<Summoner.Out> mine = new ArrayList<>();
        out.forEach((body, entry) -> {
            if (entry.owner.equals(owner) && entry.call.summonId().equals(summonId)) {
                mine.add(new Summoner.Out(body, entry.call.record(), entry.ref != null || now - entry.gone < PASSING));
            }
        });
        return mine;
    }

    /**
     * @return what to take out of the world; empty when it is not loaded, and is removed when it loads
     */
    public synchronized Optional<R> dismiss(PlayerId owner, UUID body) {
        Entry<R> entry = out.get(body);
        if (entry == null || !entry.owner.equals(owner)) {
            return Optional.empty();
        }
        out.remove(body);
        return Optional.ofNullable(entry.ref);
    }

    public synchronized List<R> dismiss(PlayerId owner) {
        List<R> loaded = loaded(owner).stream().map(Live::ref).toList();
        out.values().removeIf(entry -> entry.owner.equals(owner));
        return loaded;
    }

    public synchronized List<Live<R>> loaded(PlayerId owner) {
        expire();
        return out.values().stream()
                .filter(entry -> entry.owner.equals(owner) && entry.ref != null)
                .map(entry -> new Live<>(entry.owner, entry.call.summonId(), entry.ref))
                .toList();
    }

    public synchronized Optional<Live<R>> of(R ref) {
        return out.values().stream()
                .filter(entry -> ref.equals(entry.ref))
                .findFirst()
                .map(entry -> new Live<>(entry.owner, entry.call.summonId(), entry.ref));
    }

    public synchronized List<PlayerId> owners() {
        return out.values().stream().map(entry -> entry.owner).distinct().toList();
    }
}
