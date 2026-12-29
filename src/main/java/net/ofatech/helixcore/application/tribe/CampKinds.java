package net.ofatech.helixcore.application.tribe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.api.TribesApi.People;
import net.ofatech.helixcore.api.TribesApi.PeopleKind;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;

/**
 * The kinds of camp there are: the built-in one, those of the mods that are loaded, and one for every other race, worked
 * out each time it is asked for.
 */
public final class CampKinds {

    public static final String TRORK = "trork";

    static final String PEOPLE = "people" + ':';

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
    // What mods say of a race's generated kind. Each call is held by identity, as the kinds are.
    private final Map<String, Say> says = new ConcurrentHashMap<>();
    private volatile Function<String, Optional<Race>> race = id -> Optional.empty();
    private volatile Supplier<List<Race>> races = List::of;
    private volatile BooleanSupplier peoplesOn = () -> true;

    private static final class Say {

        private final People people;

        private Say(People people) {
            this.people = people;
        }
    }

    /** A race that has a kind of camp, and so is owed a tribe in its native place. */
    public record Tribe(String race, String kind, List<String> home, String villages) {

        /**
         * Whether a camp of this people is founded in a world. A people the game has villages of gets none in the normal
         * worlds while those are recorded; the Trork have both.
         */
        public boolean foundsIn(NativePlaces places, String world, boolean recorded) {
            boolean covered =
                    recorded && !kind.equals(TRORK) && !villages.isEmpty() && places.isNative(List.of(), world);
            return !covered && places.isNative(home, world);
        }
    }

    /** The race whose village a spawn marker of the game belongs to; the longest start that fits wins. */
    public Optional<String> villageRace(String marker) {
        return tribes().stream()
                .filter(tribe -> !tribe.villages().isEmpty() && marker.startsWith(tribe.villages()))
                .max(Comparator.comparingInt(tribe -> tribe.villages().length()))
                .map(Tribe::race);
    }

    /** Where the races are read from, set once genetics exists. */
    public void peoples(Function<String, Optional<Race>> race, Supplier<List<Race>> races, BooleanSupplier on) {
        this.race = race;
        this.races = races;
        this.peoplesOn = on;
    }

    public Subscription registerPeople(String raceId, People people) {
        Guard.notBlank(raceId, "race");
        Say say = new Say(Guard.notNull(people, "people"));
        says.put(raceId, say);
        return () -> says.remove(raceId, say);
    }

    /** The generated kinds new camps can be founded of: a race with a kind made by hand has that one instead. */
    public List<PeopleKind> peoples() {
        return races.get().stream()
                .map(Race::id)
                .filter(id -> has(PEOPLE + id) && handMade(id).isEmpty())
                .sorted()
                .map(id -> new PeopleKind(PEOPLE + id, id))
                .toList();
    }

    /** Sorted by race. The Trork always; any other race through its own kind, else the one made from it. */
    public List<Tribe> tribes() {
        // The built-in camps are of the race "trork", not of the Trork's id.
        return Stream.concat(Stream.of(TRORK), races.get().stream().map(Race::id))
                .filter(id -> !id.equals(Race.TRORK.id()))
                .distinct()
                .sorted()
                .flatMap(id -> tribe(id).stream())
                .toList();
    }

    private Optional<Tribe> tribe(String raceId) {
        Say say = says.get(raceId.equals(TRORK) ? Race.TRORK.id() : raceId);
        List<String> home = say == null ? List.of() : say.people.home();
        if (raceId.equals(TRORK)) {
            return Optional.of(new Tribe(raceId, TRORK, home, "Trork_"));
        }
        String own = kinds.entrySet().stream()
                .filter(entry -> entry.getValue().race.equals(raceId))
                .map(Map.Entry::getKey)
                .sorted()
                .findFirst()
                .orElse(PEOPLE + raceId);
        String villages = say == null ? "" : say.people.villages();
        return has(own) ? Optional.of(new Tribe(raceId, own, home, villages)) : Optional.empty();
    }

    /** The race of a generated kind; empty for any other. */
    public Optional<Race> raceOf(String kind) {
        if (!kind.startsWith(PEOPLE) || !peoplesOn.getAsBoolean()) {
            return Optional.empty();
        }
        String id = kind.substring(PEOPLE.length());
        Say say = says.get(id);
        // The Trork have the built-in kind already.
        return id.equals(Race.TRORK.id()) || say != null && !say.people.counterpart()
                ? Optional.empty()
                : race.apply(id);
    }

    /** The race a kind is named after, whether or not such camps are on; empty for a kind made by hand. */
    public Optional<Race> named(String kind) {
        return kind.startsWith(PEOPLE) ? race.apply(kind.substring(PEOPLE.length())) : Optional.empty();
    }

    private Optional<Kind> handMade(String raceId) {
        return kinds.entrySet().stream()
                .filter(entry -> entry.getValue().race.equals(raceId))
                .sorted(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .findFirst();
    }

    // A generated kind follows one made by hand for its race, so that camps founded before it carry on.
    private Optional<Kind> kind(String id) {
        Kind own = kinds.get(id);
        if (own != null) {
            return Optional.of(own);
        }
        return raceOf(id)
                .map(found -> handMade(found.id())
                        .orElseGet(() -> new Kind(Ranks.standard(), TreeKind.standard(), found.id())));
    }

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
        if (id.startsWith(PEOPLE)) {
            throw new IllegalArgumentException("the id " + id + " is one made from a race");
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

    /**
     * The kinds new land of a world raises: those of {@link #onNewLand()} and those of the races native there, of at
     * most {@code most} peoples, the Trork counting as one; 0 for all. The seed, world and race choose which.
     */
    public List<String> onNewLand(Predicate<Tribe> here, int most, long seed, String world) {
        Map<String, List<String>> peoples = new TreeMap<>();
        Set<String> away = new HashSet<>();
        for (Tribe tribe : tribes()) {
            if (tribe.race().equals(TRORK)) {
                continue;
            }
            if (here.test(tribe) && raisesMore(tribe.race())) {
                peoples.put(tribe.race(), new ArrayList<>(List.of(tribe.kind())));
            } else {
                away.add(tribe.race());
            }
        }
        List<String> raised = new ArrayList<>(List.of(TRORK));
        for (String kind : onNewLand().stream().skip(1).toList()) {
            String people = race(kind);
            if (people.equals(TRORK)) {
                raised.add(kind);
            } else if (!away.contains(people) && raisesMore(people)) {
                List<String> own = peoples.computeIfAbsent(people, key -> new ArrayList<>());
                if (!own.contains(kind)) {
                    own.add(kind);
                }
            }
        }
        peoples.entrySet().stream()
                .sorted(Comparator.comparingLong(entry -> new SplittableRandom(
                                seed ^ world.hashCode() * 31L ^ entry.getKey().hashCode() * 0x9E3779B97F4A7C15L)
                        .nextLong()))
                .limit(most == 0 ? Long.MAX_VALUE : most - 1)
                .forEach(entry -> raised.addAll(entry.getValue()));
        return raised;
    }

    private boolean raisesMore(String race) {
        Say say = says.get(race);
        return say == null || say.people.newLand();
    }

    /** A camp of a kind that is not here lies dormant. */
    public boolean has(String id) {
        return kinds.containsKey(id) || raceOf(id).isPresent();
    }

    /** The built-in ranks stand in for a kind that is gone, so that its camps can still be read. */
    public Ranks ranks(String id) {
        return registered(id).orElse(Ranks.standard());
    }

    /** Empty once the kind is gone, for what must not fall back on the built-in ranks. */
    public Optional<Ranks> registered(String id) {
        return kind(id).map(kind -> kind.ranks);
    }

    /** The race of the camps a kind founds. */
    public String race(String id) {
        return kind(id).map(kind -> id.startsWith(PEOPLE) ? id.substring(PEOPLE.length()) : kind.race)
                .orElse(TRORK);
    }

    public List<TreeKind> trees(String id) {
        return kind(id).map(kind -> kind.trees).orElse(List.of());
    }
}
