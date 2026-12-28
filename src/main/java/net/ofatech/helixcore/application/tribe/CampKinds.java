package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;

/** The kinds of camp there are: the built-in one, and those of the mods that are loaded. */
public final class CampKinds {

    public static final String TRORK = "trork";

    // Compared by identity, so closing a replaced registration leaves the newer one, equal or not.
    private static final class Kind {

        private final Ranks ranks;
        private final List<TreeKind> trees;

        private final String race;
        private volatile boolean newLand;

        private Kind(Ranks ranks, List<TreeKind> trees, String race) {
            this.race = Guard.notBlank(race, "race");
            this.ranks = ranks;
            this.trees = trees;
        }
    }

    private final Map<String, Kind> kinds = new ConcurrentHashMap<>();

    public CampKinds() {
        kinds.put(TRORK, new Kind(Ranks.standard(), TreeKind.standard(), TRORK));
    }

    public Subscription register(String id, Ranks ranks, List<TreeKind> trees) {
        return register(id, ranks, trees, TRORK);
    }

    public Subscription register(String id, Ranks ranks, List<TreeKind> trees, String race) {
        Guard.notNull(id, "id");
        Guard.notNull(ranks, "ranks");
        notReserved(id);
        Kind kind = new Kind(ranks, List.copyOf(trees), race);
        if (kinds.putIfAbsent(id, kind) != null) {
            throw new IllegalArgumentException("a kind of camp with the id " + id + " exists already");
        }
        return () -> kinds.remove(id, kind);
    }

    /** As {@link #register}, but takes over a taken id in one step: a reader never finds the kind gone. */
    public Subscription replace(String id, Ranks ranks, List<TreeKind> trees) {
        return replace(id, ranks, trees, TRORK);
    }

    public Subscription replace(String id, Ranks ranks, List<TreeKind> trees, String race) {
        Guard.notNull(id, "id");
        Guard.notNull(ranks, "ranks");
        if (id.equals(TRORK)) {
            throw new IllegalArgumentException("the built-in kind of camp cannot be replaced");
        }
        notReserved(id);
        Kind kind = new Kind(ranks, List.copyOf(trees), race);
        kinds.put(id, kind);
        return () -> kinds.remove(id, kind);
    }

    private static void notReserved(String id) {
        if (id.equals(Camp.VILLAGE)) {
            throw new IllegalArgumentException("the id " + id + " is for the villages of the game");
        }
    }

    public boolean newLand(String id, boolean found) {
        if (id.equals(TRORK)) {
            throw new IllegalArgumentException("new land always raises the built-in kind of camp");
        }
        Kind kind = kinds.get(id);
        if (kind != null) {
            kind.newLand = found;
        }
        return kind != null;
    }

    /** The kinds new land raises: the built-in one, and those that asked for it. */
    public List<String> onNewLand() {
        return Stream.concat(
                        Stream.of(TRORK),
                        kinds.entrySet().stream()
                                .filter(kind -> kind.getValue().newLand)
                                .map(Map.Entry::getKey)
                                .sorted())
                .toList();
    }

    /** A camp of a kind that is not here lies dormant. */
    public boolean has(String id) {
        return kinds.containsKey(id);
    }

    /** The built-in ranks stand in for a kind that is gone, so that its camps can still be read. */
    public Ranks ranks(String id) {
        Kind kind = kinds.get(id);
        return kind == null ? Ranks.standard() : kind.ranks;
    }

    /** Empty once the kind is gone, for what must not fall back on the built-in ranks. */
    public Optional<Ranks> registered(String id) {
        return Optional.ofNullable(kinds.get(id)).map(kind -> kind.ranks);
    }

    /** The race of the camps a kind founds. */
    public String race(String id) {
        Kind kind = kinds.get(id);
        return kind == null ? TRORK : kind.race;
    }

    public List<TreeKind> trees(String id) {
        Kind kind = kinds.get(id);
        return kind == null ? List.of() : kind.trees;
    }
}
