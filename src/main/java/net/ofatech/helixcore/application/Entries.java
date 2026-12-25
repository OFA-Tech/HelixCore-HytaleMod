package net.ofatech.helixcore.application;

import java.util.Collection;
import java.util.Map;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * What mods registered of one kind, with one entry in use for each id. Upper and lower case are the same in an id.
 *
 * @param <T> the kind
 */
public final class Entries<T> {

    /** The priority of what HelixCore itself registers, so any mod can replace it. */
    public static final int BUILT_IN = Integer.MIN_VALUE;

    private final AddonTable<T> table;

    /**
     * @param key the table's name in ids
     * @param name its name for admins
     */
    public Entries(Tables tables, String key, String name) {
        this(tables, key, Text.of(name));
    }

    public Entries(Tables tables, String key, Text name) {
        table = tables.table("helixcore:" + key, name);
    }

    public Subscription put(String modId, int priority, String id, T entry) {
        return table.put(modId, id, priority, entry);
    }

    /** The entry in use, or null if there is none. */
    public T get(String id) {
        return table.find(id).orElse(null);
    }

    public T getOrDefault(String id, T other) {
        return table.find(id).orElse(other);
    }

    public boolean containsKey(String id) {
        return table.find(id).isPresent();
    }

    /** A copy of the entries in use by lower case id, sorted. */
    public Map<String, T> all() {
        return table.all();
    }

    /** The entries in use, sorted by id. */
    public Collection<T> values() {
        return table.all().values();
    }

    public boolean isEmpty() {
        return table.all().isEmpty();
    }
}
