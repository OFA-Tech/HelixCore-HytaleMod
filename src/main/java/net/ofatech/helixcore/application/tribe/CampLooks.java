package net.ofatech.helixcore.application.tribe;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.genetics.RaceGifts;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.tribe.Growth;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.HutDesign;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;

/**
 * What the camps of a race look like: the game role of a member's body and the prefab of a hut. Races are named by the
 * same ids as the players' races. Whatever a race does not give, or the game does not have, is the Trork's.
 */
public final class CampLooks {

    /** The name a hut of the built-in Trork tent is saved under. */
    public static final String TENT = "";

    /** How far from its middle a hut may reach: two plots and their trees stay well inside the camp's ground. */
    public static final int WIDEST = 10;

    // Compared by identity, so closing a replaced registration leaves the newer one.
    private static final class Look {

        private final String role;
        private final String prefab;
        private final String from;

        private Look(String role, String prefab, String from) {
            this.role = role;
            this.prefab = prefab;
            this.from = from;
        }
    }

    /** The trait that says how fast a race with no speed of its own learns. */
    public static final String LEARNING_TRAIT = "helixcore:training-gain";

    private static final String HEALTH_TRAIT = "helixcore:max-health";

    private record Learning(OptionalDouble speed, List<HutDesign> designs, String from) {}

    private final Map<String, Look> looks = new ConcurrentHashMap<>();
    private final Map<String, Learning> learnings = new ConcurrentHashMap<>();
    private final Set<String> noUpgrade = ConcurrentHashMap.newKeySet();
    private final Set<String> noBody = ConcurrentHashMap.newKeySet();
    private final Set<String> noHut = ConcurrentHashMap.newKeySet();
    private volatile ToDoubleFunction<String> aptitude = race -> 1;
    private volatile java.util.function.ToDoubleFunction<String> health = race -> 0;
    private volatile Predicate<String> people = race -> false;
    // Misses too: camps ask on every turn and on every block placed.
    private final Map<String, Optional<List<Piece>>> designs = new ConcurrentHashMap<>();
    private final BooleanSupplier booted;
    private final Predicate<String> hasRole;
    private final Function<String, Optional<List<Piece>>> prefabs;
    private final Supplier<List<Piece>> tent;
    private final BiConsumer<String, Throwable> errors;

    public CampLooks(
            Predicate<String> hasRole,
            Function<String, Optional<List<Piece>>> prefabs,
            Supplier<List<Piece>> tent,
            BiConsumer<String, Throwable> errors) {
        this(hasRole, prefabs, tent, errors, () -> true);
    }

    /** @param booted until then the game may not have its assets, so nothing found missing is remembered */
    public CampLooks(
            Predicate<String> hasRole,
            Function<String, Optional<List<Piece>>> prefabs,
            Supplier<List<Piece>> tent,
            BiConsumer<String, Throwable> errors,
            BooleanSupplier booted) {
        this.booted = booted;
        this.hasRole = hasRole;
        this.prefabs = prefabs;
        this.tent = tent;
        this.errors = errors;
    }

    /** The look every camp has when no race says otherwise. */
    public static CampLooks trork(Supplier<List<Piece>> tent) {
        return new CampLooks(role -> false, prefab -> Optional.empty(), tent, (message, cause) -> {});
    }

    /**
     * @param role the body's game role, or null for the Trork's
     * @param prefab the hut's prefab, or null for the Trork tent
     * @param from the pack or mod that says so, for the log
     */
    public Subscription register(String race, String role, String prefab, String from) {
        Guard.notBlank(race, "race");
        if (race.equals(CampKinds.TRORK)) {
            throw new IllegalArgumentException("the built-in race keeps its look");
        }
        Look look = new Look(role, prefab, from);
        looks.put(race, look);
        noBody.remove(race);
        noHut.remove(race);
        designs.clear();
        return () -> looks.remove(race, look);
    }

    public String role(String race) {
        Look look = looks.get(race);
        if (look == null || look.role == null) {
            return usual(race);
        }
        if (hasRole.test(look.role)) {
            return look.role;
        }
        if (booted.getAsBoolean() && noBody.add(race)) {
            errors.accept(
                    "Camps of " + race + " keep their usual body: " + look.from
                            + " names a role the game does not have, "
                            + look.role,
                    null);
        }
        return usual(race);
    }

    /** Which races' camps are made of people, not Trorks, when they have no role of their own. */
    public void people(Predicate<String> races) {
        people = races;
    }

    private String usual(String race) {
        return !race.equals(CampKinds.TRORK) && people.test(race) && hasRole.test(PersonLook.ROLE)
                ? PersonLook.ROLE
                : TribeRules.MEMBER_ROLE;
    }

    /** The prefab a hut planned now is saved and built with. */
    public String prefab(String race) {
        Look look = looks.get(race);
        if (look == null || look.prefab == null) {
            return TENT;
        }
        if (design(look.prefab).isPresent()) {
            return look.prefab;
        }
        if (booted.getAsBoolean() && noHut.add(race)) {
            errors.accept(
                    "Camps of " + race + " keep the Trork tent: " + look.from
                            + " names a hut prefab that is missing, empty or too wide, " + look.prefab,
                    null);
        }
        return TENT;
    }

    /**
     * The bigger huts a race's camps learn, and how fast they learn. A later call for the same race wins.
     *
     * @param speed knowledge for one finished felling or hut layer, before anything is learnt
     * @return closing it takes them away
     */
    public Subscription learning(String race, double speed, List<HutDesign> designs, String from) {
        if (!(speed >= 0) || Double.isInfinite(speed)) {
            throw new IllegalArgumentException("a learning speed is 0 or more");
        }
        return learning(race, OptionalDouble.of(speed), designs, from);
    }

    /** Huts for a race that learns as fast as its traits say. */
    public Subscription learning(String race, List<HutDesign> designs, String from) {
        return learning(race, OptionalDouble.empty(), designs, from);
    }

    private Subscription learning(String race, OptionalDouble speed, List<HutDesign> designs, String from) {
        Guard.notBlank(race, "race");
        if (race.equals(CampKinds.TRORK)) {
            throw new IllegalArgumentException("the built-in race keeps its look");
        }
        Learning learning = new Learning(
                speed,
                designs.stream()
                        .sorted(Comparator.comparingDouble(HutDesign::knowledge))
                        .toList(),
                from);
        learnings.put(race, learning);
        this.designs.clear();
        noUpgrade.clear();
        return () -> learnings.remove(race, learning);
    }

    /** In the order they are learnt. */
    public List<HutDesign> designs(String race) {
        Learning learning = learnings.get(race);
        return learning == null ? List.of() : learning.designs;
    }

    /** The prefab a camp that knows this much plans a hut with. */
    public String prefab(String race, double knowledge) {
        String best = null;
        for (HutDesign design : designs(race)) {
            if (design.knowledge() > knowledge) {
                break;
            }
            if (design(design.prefab()).isPresent()) {
                best = design.prefab();
            } else if (booted.getAsBoolean() && noUpgrade.add(design.prefab())) {
                errors.accept(
                        "Camps of " + race + " skip a bigger hut: " + learnings.get(race).from
                                + " names a prefab that is missing, empty or too wide, " + design.prefab(),
                        null);
            }
        }
        return best == null ? prefab(race) : best;
    }

    /** What one finished felling or hut layer teaches. */
    public double speed(String race, double knowledge) {
        Learning learning = learnings.get(race);
        if (learning == null) {
            return aptitude(race);
        }
        long learnt = learning.designs.stream()
                .filter(design -> design.knowledge() <= knowledge)
                .count();
        // A tenth faster for each design learnt, at most half as fast again.
        return learning.speed.orElseGet(() -> aptitude(race)) * (10 + Math.min(5, learnt)) / 10;
    }

    /**
     * Where a race's traits are read from, set once genetics exists; until then every race learns at 1.
     *
     * @param gifts what a race is sure to have
     * @param combined the total of each trait these give
     */
    public void aptitudes(
            Function<String, RaceGifts> gifts, Function<List<Contribution>, Map<String, Double>> combined) {
        aptitude = race -> sure(gifts, combined, race, LEARNING_TRAIT, 1);
        health = race -> sure(gifts, combined, race, HEALTH_TRAIT, 0);
    }

    private static double sure(
            Function<String, RaceGifts> gifts,
            Function<List<Contribution>, Map<String, Double>> combined,
            String race,
            String trait,
            double none) {
        RaceGifts sure = gifts.apply(race);
        return combined.apply(sure.gives()).getOrDefault(trait, none)
                * sure.scales().getOrDefault(trait, sure.scales().getOrDefault("*", 1.0));
    }

    /** What a person of this race has on top of the health of the body's own role. A Trork keeps its role's. */
    public double health(String race) {
        return race.equals(CampKinds.TRORK) ? 0 : health.applyAsDouble(race);
    }

    private double aptitude(String race) {
        double total = race.equals(CampKinds.TRORK) ? 1 : aptitude.applyAsDouble(race);
        // Between half and twice as fast, so a gene can neither stop a camp learning nor run away with it.
        return Double.isNaN(total) ? 1 : Math.max(0.5, Math.min(2, total));
    }

    /** How many members a standing hut of this design houses. */
    public int beds(String race, String prefab) {
        return designs(race).stream()
                .filter(design -> design.prefab().equals(prefab))
                .mapToInt(HutDesign::beds)
                .findFirst()
                .orElse(Growth.MEMBERS_PER_HUT);
    }

    /** Every prefab a camp of this race may come to build, for what keeps clear of its plots. */
    Stream<String> prefabs(String race) {
        return Stream.concat(Stream.of(prefab(race)), designs(race).stream().map(HutDesign::prefab));
    }

    /** The blocks of a saved hut's prefab; empty while the game cannot give them. */
    public Optional<List<Piece>> design(String prefab) {
        if (prefab.equals(TENT)) {
            return Optional.of(tent.get());
        }
        Optional<List<Piece>> known = designs.get(prefab);
        if (known != null) {
            return known;
        }
        Optional<List<Piece>> found =
                prefabs.apply(prefab).filter(pieces -> !pieces.isEmpty() && Hut.reach(pieces) <= WIDEST);
        if (found.isPresent() || booted.getAsBoolean()) {
            designs.put(prefab, found);
        }
        return found;
    }
}
