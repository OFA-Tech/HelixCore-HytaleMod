package net.ofatech.helixcore.application.progress;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.HomesApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.model.world.Resident;
import net.ofatech.helixcore.domain.ports.HomeStore;
import net.ofatech.helixcore.domain.ports.Places;
import net.ofatech.helixcore.domain.ports.Rooms;

/** The homes there are, who may enter them, who lives in them, and keeping out those who may not come in. */
public final class HomeService implements HomesApi {

    /** Above zero: the holder cannot stay in another player's home unless invited in. */
    public static final String NEEDS_INVITATION = "helixcore:needs-invitation";

    private static final long TOLD_EVERY_MILLIS = 5000;

    // By Home.id(); every use is inside synchronized (this).
    private final Map<String, Home> homes = new LinkedHashMap<>();
    private final Entries<Resident> residents;
    private final HomeStore store;
    private final Places places;
    private final Rooms rooms;
    private final PowersApi powers;
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;
    private final Predicate<String> flags;
    private volatile HomeRules rules = HomeRules.DEFAULT;
    private final java.time.Clock clock;
    private static final Duration LOST_AFTER = Duration.ofSeconds(30);

    private record Missing(Instant since, Instant asked) {}

    // By body: who was not found at the last looks, and who is known to have died.
    private final Map<UUID, Missing> missing = new ConcurrentHashMap<>();
    private final Set<UUID> dead = ConcurrentHashMap.newKeySet();
    // The home each player was last seen in; and where each last stood outside every home.
    private final Map<PlayerId, String> inside = new ConcurrentHashMap<>();
    private final Map<PlayerId, Home.Spot> lastOutside = new ConcurrentHashMap<>();
    private final Map<PlayerId, Long> told = new ConcurrentHashMap<>();

    /**
     * @param store keeps the homes between runs
     * @param places tells where players stand, and moves them
     * @param rooms looks at the blocks of a room, and keeps a townsperson in one
     * @param powers tells who needs an invitation
     * @param signal fires the signals of homes
     * @param notices tells players what happened
     * @param flags tells whether a flag of the server is set, for the townspeople who wait for one
     */
    public HomeService(
            Tables tables,
            HomeStore store,
            Places places,
            Rooms rooms,
            PowersApi powers,
            BiConsumer<PlayerId, String> signal,
            NeedService.Warnings notices,
            Predicate<String> flags,
            java.time.Clock clock) {
        residents = new Entries<>(tables, "residents", "Residents");
        this.store = store;
        this.places = places;
        this.rooms = rooms;
        this.powers = powers;
        this.signal = signal;
        this.notices = notices;
        this.flags = flags;
        this.clock = clock;
        store.load().forEach(home -> homes.put(home.id(), home));
    }

    @Override
    public void rules(HomeRules rules) {
        this.rules = rules;
    }

    public HomeRules rules() {
        return rules;
    }

    @Override
    public Subscription register(String modId, int priority, Resident resident) {
        return residents.put(modId, priority, resident.id(), resident);
    }

    /**
     * Looks at the house around a bed a player placed or used, and makes it their home if it is one.
     * Must be called on the thread of that world.
     *
     * @return the home, or {@code Homes.Lacking} with what the room still needs, or {@code Homes.Taken} for a
     *     house that is, or opens into, someone else's
     */
    public Result<Home> settle(PlayerId player, String world, int x, int y, int z) {
        HomeRules now = rules;
        HomeRules.Room room = rooms.look(world, x, y, z, now);
        List<String> missing = now.missing(room);
        if (!missing.isEmpty()) {
            return Result.failure(Error.conflict(
                    "Homes.Lacking",
                    Text.key("helixcore.refusal.homes_lacking", "This room still needs {missing}.")
                            .with("missing", String.join(", ", missing))));
        }
        Home made;
        boolean isNew;
        synchronized (this) {
            // A bed in a house that is already a home is one more bed of that house, not a second home.
            Home before = homes.get(Home.id(world, x, y, z));
            if (before == null) {
                before = homes.values().stream()
                        .filter(home -> home.world().equals(world)
                                && home.cells().stream().anyMatch(room.cells()::contains))
                        .findFirst()
                        .orElse(null);
            }
            if (before != null && !before.owner().equals(player.value())) {
                return Result.failure(Error.conflict(
                        "Homes.Taken",
                        Text.key("helixcore.refusal.homes_taken", "This house is someone else's home.")));
            }
            made = before != null
                    ? before.rebuilt(room)
                    : new Home(
                            player.value(),
                            world,
                            x,
                            y,
                            z,
                            room.radius(),
                            guestsOf(player.value()),
                            room.cells(),
                            room.rooms(),
                            room.beds(),
                            Map.of());
            for (Home other : homes.values()) {
                if (!other.id().equals(made.id()) && other.overlaps(made)) {
                    return Result.failure(Error.conflict(
                            "Homes.Taken",
                            Text.key(
                                    "helixcore.refusal.homes_taken_other",
                                    "A door of this house opens into someone else's home.")));
                }
            }
            homes.put(made.id(), made);
            store.save(List.copyOf(homes.values()));
            isNew = before == null;
        }
        if (isNew) {
            signal.accept(player, "home:made");
        }
        house(made);
        return Result.success(made);
    }

    // A new home of a player has the guests of their other homes: an invitation is to the person, not the room.
    private java.util.Set<UUID> guestsOf(UUID owner) {
        return homes.values().stream()
                .filter(home -> home.owner().equals(owner))
                .findFirst()
                .map(Home::guests)
                .orElse(java.util.Set.of());
    }

    /**
     * Called when a home block is broken.
     *
     * @return empty if no home stood there or its owner broke it, and it is a home no longer; else the reason
     *     it may not be broken
     */
    public Optional<String> unsettle(PlayerId breaker, String world, int x, int y, int z) {
        Home home;
        synchronized (this) {
            home = homes.get(Home.id(world, x, y, z));
            if (home == null) {
                return Optional.empty();
            }
            if (!home.owner().equals(breaker.value())) {
                return Optional.of(notYours(breaker));
            }
            homes.remove(home.id());
            store.save(List.copyOf(homes.values()));
        }
        home.residents().forEach((resident, entity) -> {
            rooms.dismiss(home.world(), UUID.fromString(entity));
            left.accept(resident);
        });
        return Optional.empty();
    }

    /**
     * Called while a home block is being broken. Others, a land claim among them, may still refuse the break, so
     * the home is only taken down by a task given to {@code after}, and only if {@code cancelled} is still false.
     *
     * @return why the breaker may not break it, or empty
     */
    public Optional<String> breaking(
            PlayerId breaker, String world, int x, int y, int z, BooleanSupplier cancelled, Executor after) {
        synchronized (this) {
            Home home = homes.get(Home.id(world, x, y, z));
            if (home == null) {
                return Optional.empty();
            }
            if (!home.owner().equals(breaker.value())) {
                return Optional.of(notYours(breaker));
            }
        }
        after.execute(() -> {
            if (!cancelled.getAsBoolean()) {
                unsettle(breaker, world, x, y, z);
            }
        });
        return Optional.empty();
    }

    private static String notYours(PlayerId breaker) {
        return Refusals.said(
                breaker, Text.key("helixcore.answer.not_your_home", "This home is not yours to take down."));
    }

    @Override
    public synchronized boolean invite(PlayerId owner, PlayerId guest, boolean invited) {
        boolean any = false;
        for (Home home : List.copyOf(homes.values())) {
            if (home.owner().equals(owner.value())) {
                homes.put(home.id(), home.withGuest(guest.value(), invited));
                any = true;
            }
        }
        if (any) {
            store.save(List.copyOf(homes.values()));
        }
        return any;
    }

    /** Whether anyone's home is within so many blocks of a block. */
    public synchronized boolean near(String world, int x, int y, int z, int blocks) {
        Home.Spot spot = new Home.Spot(world, x, y, z);
        return homes.values().stream().anyMatch(home -> home.near(spot, blocks));
    }

    /** Told of every townsperson of a home near a player, at each look. */
    public interface Townsfolk {
        void lives(String resident, String role, String world, UUID body, String name);
    }

    public void townsfolk(Townsfolk next) {
        townsfolk = next;
    }

    private volatile Townsfolk townsfolk = (resident, role, world, body, name) -> {};

    public void townsfolkRecords(Function<String, Optional<Individual>> next) {
        records = next;
    }

    private volatile Function<String, Optional<Individual>> records = resident -> Optional.empty();

    @Override
    public Optional<Individual> townsperson(String residentId) {
        return records.apply(residentId);
    }

    public void townspeopleLeft(Consumer<String> next) {
        left = next;
    }

    private volatile Consumer<String> left = resident -> {};

    private void known(Home home, String resident, UUID body) {
        Resident registered = residents.get(resident);
        if (registered != null && !dead.contains(body)) {
            townsfolk.lives(resident, registered.role(), home.world(), body, registered.name());
        }
    }

    /** A body died, a townsperson's or not: a townsperson's bed is free as soon as the body is gone. */
    public void died(UUID entity) {
        if (isResident(entity)) {
            dead.add(entity);
        }
    }

    // A body that is not found may only be late to load: it is gone once missed for this long without a break.
    private boolean lost(UUID entity) {
        if (dead.remove(entity)) {
            missing.remove(entity);
            return true;
        }
        Instant now = clock.instant();
        Missing last = missing.get(entity);
        Instant since =
                last == null || Duration.between(last.asked(), now).compareTo(LOST_AFTER) > 0 ? now : last.since();
        if (Duration.between(since, now).compareTo(LOST_AFTER) < 0) {
            missing.put(entity, new Missing(since, now));
            return false;
        }
        missing.remove(entity);
        return true;
    }

    /** Whether this entity is a townsperson who moved into a home. */
    public synchronized boolean isResident(UUID entity) {
        return homes.values().stream().anyMatch(home -> home.residents().containsValue(entity.toString()));
    }

    @Override
    public synchronized List<Home> of(PlayerId player) {
        return homes.values().stream()
                .filter(home -> home.owner().equals(player.value()))
                .toList();
    }

    @Override
    public Home.Standing standing(PlayerId player) {
        return places.where(player)
                .flatMap(this::at)
                .map(home -> home.standing(player.value()))
                .orElse(Home.Standing.OUTSIDE);
    }

    private synchronized Optional<Home> at(Home.Spot spot) {
        return homes.values().stream().filter(home -> home.holds(spot)).findFirst();
    }

    // Moves the next townsperson without a home into this one, while it has a bed to spare. On the world's
    // thread.
    private void house(Home home) {
        for (int bed = 0; bed < 8 && houseOne(home); bed++) {
            // one townsperson at a time, until the beds or the townspeople run out
        }
    }

    private boolean houseOne(Home home) {
        Resident next;
        synchronized (this) {
            Home current = homes.get(home.id());
            if (current == null || current.residents().size() >= current.places()) {
                return false;
            }
            List<String> housed = homes.values().stream()
                    .flatMap(each -> each.residents().keySet().stream())
                    .toList();
            next = residents.values().stream()
                    .filter(resident -> !housed.contains(resident.id()))
                    .filter(resident -> resident.flag().isEmpty() || flags.test(resident.flag()))
                    .findFirst()
                    .orElse(null);
            if (next == null) {
                return false;
            }
        }
        Optional<UUID> entity = rooms.settle(home.world(), home.x(), home.y(), home.z(), next.role());
        if (entity.isEmpty()) {
            return false;
        }
        boolean gone;
        synchronized (this) {
            Home current = homes.get(home.id());
            gone = current == null;
            if (!gone) {
                homes.put(
                        home.id(), current.withResident(next.id(), entity.get().toString()));
                store.save(List.copyOf(homes.values()));
            }
        }
        if (gone) {
            rooms.dismiss(home.world(), entity.get());
            return false;
        }
        PlayerId owner = PlayerId.of(home.owner());
        notices.post(
                owner,
                next.name(),
                Refusals.said(owner, Text.key("helixcore.answer.moved_in", "has moved into your home.")));
        signal.accept(owner, "resident:" + next.id());
        return true;
    }

    /**
     * Called every second for each online player, on their world thread: notices them crossing a threshold,
     * puts back outside those who need an invitation and have none, and sees to the townspeople of the homes
     * they stand near.
     */
    public void watch(PlayerId player) {
        Optional<Home.Spot> spot = places.where(player);
        if (spot.isEmpty()) {
            return;
        }
        tend(spot.get());
        Optional<Home> home = at(spot.get());
        if (home.isEmpty()) {
            lastOutside.put(player, spot.get());
            if (inside.remove(player) != null) {
                signal.accept(player, "home:leave");
            }
            return;
        }
        if (home.get().standing(player.value()) == Home.Standing.UNINVITED
                && powers.trait(player, NEEDS_INVITATION) > 0) {
            // Back to where they last stood outside, if that is still outside; else beyond the nearest wall.
            Home.Spot back = lastOutside.get(player);
            places.move(
                    player,
                    back != null && at(back).isEmpty() ? back : home.get().outside(spot.get()));
            long now = System.currentTimeMillis();
            Long last = told.get(player);
            if (last == null || now - last > TOLD_EVERY_MILLIS) {
                told.put(player, now);
                notices.post(
                        player,
                        Refusals.said(player, Text.key("helixcore.answer.threshold", "Threshold")),
                        Refusals.said(
                                player, Text.key("helixcore.answer.not_invited", "You have not been invited in.")));
                signal.accept(player, "home:refused");
            }
            return;
        }
        if (!home.get().id().equals(inside.put(player, home.get().id()))) {
            signal.accept(player, "home:enter");
        }
    }

    // The homes near a player are loaded, so only there can a townsperson be looked for and trusted to be gone.
    private void tend(Home.Spot near) {
        List<Home> close;
        synchronized (this) {
            close = new ArrayList<>();
            for (Home home : homes.values()) {
                if (home.world().equals(near.world())
                        && Math.abs(home.x() - near.x()) <= 24
                        && Math.abs(home.y() - near.y()) <= 24
                        && Math.abs(home.z() - near.z()) <= 24) {
                    close.add(home);
                }
            }
        }
        for (Home home : close) {
            boolean lost = false;
            for (Map.Entry<String, String> resident : home.residents().entrySet()) {
                UUID body = UUID.fromString(resident.getValue());
                if (rooms.keep(home.world(), home.x(), home.y(), home.z(), body, home.radius() + 6)) {
                    missing.remove(body);
                    known(home, resident.getKey(), body);
                } else if (lost(body)) {
                    // They died or were lost: their bed is free, and someone moves in again next time.
                    lost = true;
                    synchronized (this) {
                        Home current = homes.get(home.id());
                        if (current != null) {
                            homes.put(home.id(), current.withResident(resident.getKey(), ""));
                            store.save(List.copyOf(homes.values()));
                        }
                    }
                } else {
                    known(home, resident.getKey(), body);
                }
            }
            if (!lost) {
                house(home);
            }
        }
    }

    /** Drops what is kept in memory for a player who left; their homes stay. */
    public void forget(PlayerId player) {
        inside.remove(player);
        lastOutside.remove(player);
        told.remove(player);
    }
}
