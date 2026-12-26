package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.tribe.Hut;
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

    private final Map<String, Look> looks = new ConcurrentHashMap<>();
    private final Set<String> noBody = ConcurrentHashMap.newKeySet();
    private final Set<String> noHut = ConcurrentHashMap.newKeySet();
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
            return TribeRules.MEMBER_ROLE;
        }
        if (hasRole.test(look.role)) {
            return look.role;
        }
        if (booted.getAsBoolean() && noBody.add(race)) {
            errors.accept(
                    "Camps of " + race + " keep the Trork body: " + look.from + " names a role the game does not have, "
                            + look.role,
                    null);
        }
        return TribeRules.MEMBER_ROLE;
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
