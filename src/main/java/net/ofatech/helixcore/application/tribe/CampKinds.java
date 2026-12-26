package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;

/** The kinds of camp there are: the built-in one, and those of the mods that are loaded. */
public final class CampKinds {

    public static final String TRORK = "trork";

    private record Kind(Ranks ranks, List<TreeKind> trees) {}

    private final Map<String, Kind> kinds = new ConcurrentHashMap<>();

    public CampKinds() {
        kinds.put(TRORK, new Kind(Ranks.standard(), TreeKind.standard()));
    }

    public Subscription register(String id, Ranks ranks, List<TreeKind> trees) {
        Guard.notNull(id, "id");
        Guard.notNull(ranks, "ranks");
        Kind kind = new Kind(ranks, List.copyOf(trees));
        if (kinds.putIfAbsent(id, kind) != null) {
            throw new IllegalArgumentException("a kind of camp with the id " + id + " exists already");
        }
        return () -> kinds.remove(id, kind);
    }

    /** A camp of a kind that is not here lies dormant. */
    public boolean has(String id) {
        return kinds.containsKey(id);
    }

    /** The built-in ranks stand in for a kind that is gone, so that its camps can still be read. */
    public Ranks ranks(String id) {
        Kind kind = kinds.get(id);
        return kind == null ? Ranks.standard() : kind.ranks();
    }

    /** Empty once the kind is gone, for what must not fall back on the built-in ranks. */
    public Optional<Ranks> registered(String id) {
        return Optional.ofNullable(kinds.get(id)).map(Kind::ranks);
    }

    public List<TreeKind> trees(String id) {
        Kind kind = kinds.get(id);
        return kind == null ? List.of() : kind.trees();
    }
}
