package net.ofatech.helixcore.application.creature;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.BestiaryApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.ports.StateStore;

public final class BestiaryService implements BestiaryApi {

    /** The saved value: entry id to the name of a {@link Discovery}. */
    public record State(Map<String, String> entries) {
        public static final State EMPTY = new State(Map.of());
    }

    private static final int ENTRIES = 500;
    private static final int ID_LENGTH = 48;
    private static final int PARTS = 40;
    // What the Guide takes; no dot in the mod part, so its keys tell two entries apart.
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]*:[A-Za-z0-9_.-]+");

    private final Entries<Entry> table;
    private final StateStore<State> store;
    private final BiConsumer<PlayerId, String> signal;
    private final BiConsumer<String, Throwable> errors;
    private final Map<PlayerId, Map<String, String>> known = new HashMap<>();
    private final Set<PlayerId> unsaved = ConcurrentHashMap.newKeySet();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    public BestiaryService(
            Tables tables,
            StateStore<State> store,
            BiConsumer<PlayerId, String> signal,
            BiConsumer<String, Throwable> errors) {
        this.table = new Entries<>(tables, "bestiary", Text.key("helixcore.table.bestiary", "Bestiary entries"));
        this.store = store;
        this.signal = signal;
        this.errors = errors;
    }

    @Override
    public Subscription register(String modId, int priority, Entry entry) {
        if (!ID.matcher(entry.id()).matches() || entry.id().length() > ID_LENGTH) {
            throw new IllegalArgumentException(
                    "the id " + entry.id() + " must be mod:key and at most " + ID_LENGTH + " characters");
        }
        if (entry.seen().size() + entry.defeated().size() > PARTS) {
            throw new IllegalArgumentException(entry.id() + " has more than " + PARTS + " parts");
        }
        synchronized (table) {
            if (!table.containsKey(entry.id()) && table.all().size() >= ENTRIES) {
                throw new IllegalArgumentException("there are already " + ENTRIES + " bestiary entries");
            }
            for (String role : entry.roles()) {
                String other = holder(role);
                if (other != null && !other.equals(entry.id())) {
                    errors.accept(
                            "The role " + role + " is in the bestiary entries " + other + " and " + entry.id()
                                    + "; it counts for one of them only.",
                            null);
                }
            }
            return table.put(modId, priority, entry.id(), entry);
        }
    }

    @Override
    public Map<String, Entry> entries() {
        return new TreeMap<>(table.all());
    }

    /** A player met or used a creature of this role. */
    public void met(PlayerId player, String role) {
        String id = holder(role);
        if (id != null) {
            mark(player, id, Discovery.SEEN);
        }
    }

    /** A player got the kill on a creature of this role. */
    public void defeated(PlayerId player, String role) {
        String id = holder(role);
        if (id != null) {
            mark(player, id, Discovery.DEFEATED);
        }
    }

    // Another mod's entry takes a role over the one HelixCore ships.
    private String holder(String role) {
        String builtIn = null;
        for (Entry entry : entries().values()) {
            if (entry.roles().contains(role)) {
                if (!entry.id().startsWith("helixcore:")) {
                    return entry.id();
                }
                builtIn = entry.id();
            }
        }
        return builtIn;
    }

    @Override
    public synchronized Map<String, Discovery> of(PlayerId player) {
        Map<String, Discovery> all = new TreeMap<>();
        saved(player).forEach((id, name) -> {
            for (Discovery discovery : Discovery.values()) {
                if (discovery.name().equals(name)) {
                    all.put(id, discovery);
                }
            }
        });
        return all;
    }

    /** The answer of hx-bestiary-grant. */
    public String granted(PlayerId admin, PlayerId whose, String name, String entry, String state) {
        var discovery = java.util.Arrays.stream(Discovery.values())
                .filter(one -> one.name().equalsIgnoreCase(state))
                .findFirst();
        if (discovery.isEmpty()) {
            return Refusals.said(admin, Text.key("helixcore.command.bestiary_state", "Say seen or defeated."));
        }
        var ids = entry.equals("all") ? entries().keySet() : java.util.Set.of(entry.toLowerCase(Locale.ROOT));
        if (!entries().keySet().containsAll(ids)) {
            return Refusals.said(
                    admin,
                    Text.key("helixcore.command.bestiary_entry", "There is no bestiary entry {entry}.")
                            .with("entry", entry));
        }
        long changed =
                ids.stream().filter(id -> mark(whose, id, discovery.get())).count();
        return Refusals.said(
                admin,
                Text.key("helixcore.command.bestiary_granted", "Entries unlocked for {name}: {count}.")
                        .with("name", name, "count", String.valueOf(changed)));
    }

    /** The answer of hx-bestiary-reset. "all" is what the player knows, also of mods that are not loaded. */
    public String forgotten(PlayerId admin, PlayerId whose, String name, String entry) {
        var ids = entry.equals("all") ? of(whose).keySet() : java.util.Set.of(entry);
        long changed = ids.stream().filter(id -> reset(whose, id)).count();
        return Refusals.said(
                admin,
                Text.key("helixcore.command.bestiary_reset", "Entries locked again for {name}: {count}.")
                        .with("name", name, "count", String.valueOf(changed)));
    }

    @Override
    public boolean mark(PlayerId player, String entryId, Discovery discovery) {
        // Ids ignore case, so one spelling is saved; play, commands and mods would otherwise keep their own.
        entryId = entryId.toLowerCase(Locale.ROOT);
        Discovery before;
        synchronized (this) {
            before = of(player).get(entryId);
            if (!table.containsKey(entryId) || before != null && before.compareTo(discovery) >= 0) {
                return false;
            }
            saved(player).put(entryId, discovery.name());
            write(player);
        }
        if (before == null) {
            signal.accept(player, "bestiary-seen:" + entryId);
        }
        if (discovery == Discovery.DEFEATED) {
            signal.accept(player, "bestiary-defeated:" + entryId);
        }
        tell(player, entryId, Optional.of(discovery));
        return true;
    }

    @Override
    public boolean reset(PlayerId player, String entryId) {
        entryId = entryId.toLowerCase(Locale.ROOT);
        synchronized (this) {
            if (saved(player).remove(entryId) == null) {
                return false;
            }
            write(player);
        }
        tell(player, entryId, Optional.empty());
        return true;
    }

    @Override
    public Subscription onChange(Listener listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    /** Tries again what could not be written. */
    public synchronized void keep() {
        List.copyOf(unsaved).forEach(this::write);
    }

    /** Writes what is still unwritten, for a server that is stopping. */
    public synchronized boolean flush() {
        keep();
        return unsaved.isEmpty();
    }

    private Map<String, String> saved(PlayerId player) {
        return known.computeIfAbsent(player, p -> {
            State state = store.load(p);
            return state.entries() == null ? new HashMap<>() : new HashMap<>(state.entries());
        });
    }

    private void write(PlayerId player) {
        if (store.trySave(player, new State(Map.copyOf(saved(player))))) {
            unsaved.remove(player);
        } else {
            if (unsaved.isEmpty()) {
                errors.accept("The bestiary of " + player.value() + " could not be saved; it is tried again.", null);
            }
            unsaved.add(player);
        }
    }

    private void tell(PlayerId player, String entryId, Optional<Discovery> now) {
        for (Listener listener : listeners) {
            try {
                listener.changed(player, entryId, now);
            } catch (RuntimeException e) {
                errors.accept("A bestiary listener failed", e);
            }
        }
    }
}
