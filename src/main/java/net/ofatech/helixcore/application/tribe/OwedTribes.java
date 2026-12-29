package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.FoundingAnswer;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;

/**
 * Every race has a tribe in its native place. Which races lack one is worked out from the camps on file; one is looked
 * for at a time, near a player.
 */
public final class OwedTribes {

    static final Duration EVERY = Duration.ofSeconds(5);
    static final int NEAREST = 64;
    static final int FURTHEST = 160;

    /** {@link Founding#owe}. */
    public interface Founder {

        boolean owe(String kind, String world, int x, int z, Consumer<FoundingAnswer> answer);
    }

    private final CampKinds kinds;
    private final CampStore camps;
    private final Supplier<TribeRules> rules;
    private final BooleanSupplier villages;
    private final NativePlaces places;
    private final Function<String, List<BlockSpot>> players;
    private final Founder founder;
    private final RandomGenerator random;
    private final Consumer<String> log;
    private final LostTribes lost;
    private final Map<String, Duration> waited = new HashMap<>();
    // Which race of a world was looked for last, so that one with no fitting land does not hold the others up.
    private final Map<String, String> last = new HashMap<>();
    private final Set<String> told = new HashSet<>();

    public OwedTribes(
            CampKinds kinds,
            CampStore camps,
            Supplier<TribeRules> rules,
            BooleanSupplier villages,
            NativePlaces places,
            Function<String, List<BlockSpot>> players,
            Founder founder,
            RandomGenerator random,
            Consumer<String> log,
            LostTribes lost) {
        this.kinds = kinds;
        this.camps = camps;
        this.rules = rules;
        this.villages = villages;
        this.places = places;
        this.players = players;
        this.founder = founder;
        this.random = random;
        this.log = log;
        this.lost = lost;
    }

    /** Call on the world's thread, once each tick. */
    public synchronized void tick(String world, Duration elapsed) {
        Duration since = waited.merge(world, elapsed, Duration::plus);
        if (since.compareTo(EVERY) < 0) {
            return;
        }
        waited.put(world, Duration.ZERO);
        TribeRules now = rules.get();
        if (!now.progress() || !now.newCamps() || !camps.readable()) {
            return;
        }
        List<BlockSpot> near = players.apply(world);
        if (near.isEmpty()) {
            return;
        }
        List<Camp> filed = camps.load();
        List<CampKinds.Tribe> owed = kinds.tribes().stream()
                .filter(tribe -> !settled(filed, tribe) && !lost.waits(tribe.race()))
                // A people of the game has its village for a tribe; none is founded for it in the normal worlds.
                .filter(tribe -> !(villages.getAsBoolean()
                        && tribe.kind().equals(CampKinds.TRORK)
                        && tribe.home().isEmpty()))
                .filter(tribe -> isNative(tribe, world) && tribe.foundsIn(places, world, villages.getAsBoolean()))
                .toList();
        if (owed.isEmpty()) {
            return;
        }
        if (!now.allows(world)) {
            for (CampKinds.Tribe tribe : owed) {
                if (told.add(tribe.race() + ' ' + world)) {
                    log.accept(tribe.race() + " is native to the world " + world
                            + ", which is not in the worlds with tribes: its tribe waits.");
                }
            }
            return;
        }
        String before = last.getOrDefault(world, "");
        CampKinds.Tribe next = owed.stream()
                .filter(tribe -> tribe.race().compareTo(before) > 0)
                .findFirst()
                .orElse(owed.getFirst());
        BlockSpot player = near.get(random.nextInt(near.size()));
        double angle = random.nextDouble() * 2 * Math.PI;
        int away = random.nextInt(NEAREST, FURTHEST + 1);
        if (founder.owe(
                next.kind(),
                world,
                player.x() + (int) Math.round(Math.cos(angle) * away),
                player.z() + (int) Math.round(Math.sin(angle) * away),
                answer -> {})) {
            last.put(world, next.race());
        }
    }

    // A village the game put outside a people's native place does not settle it there.
    private boolean settled(List<Camp> filed, CampKinds.Tribe tribe) {
        return filed.stream()
                .anyMatch(camp -> camp.race().equals(tribe.race())
                        && (!camp.village()
                                || places.isNative(tribe.home(), camp.centre().world())));
    }

    private boolean isNative(CampKinds.Tribe tribe, String world) {
        if (!tribe.home().isEmpty() && tribe.home().stream().noneMatch(places::knows) && told.add(tribe.race())) {
            log.accept("This server has no " + String.join(", ", tribe.home()) + ": the tribe of " + tribe.race()
                    + " goes to the normal worlds.");
        }
        return places.isNative(tribe.home(), world);
    }
}
