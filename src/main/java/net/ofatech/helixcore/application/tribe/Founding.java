package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Cells;
import net.ofatech.helixcore.domain.model.tribe.FoundingAnswer;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.CellStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeLand;

/**
 * Camps start with the land. The seed picks one spot per cell; when the column holding it is generated the cell waits
 * until what it needs can be read, and then gets one answer for good.
 */
public final class Founding {

    private static final int COLUMN = 32;
    static final int PER_CALL = 8;
    private static final Duration SAVE_AGAIN = Duration.ofMinutes(1);
    private static final Duration ASK_AGAIN = Duration.ofMinutes(1);
    private static final Duration LOOK_FOR = Duration.ofMinutes(1);
    private static final Duration OWED_FOR = Duration.ofSeconds(20);

    // How far from the spot asked for a camp may settle, and the step between the spots tried.
    static final int NEARBY = 64;
    private static final int STRIDE = 8;
    private static final List<int[]> OFFSETS = Surveyor.ring(NEARBY / STRIDE).stream()
            .map(spot -> new int[] {spot[0] * STRIDE, spot[1] * STRIDE})
            .toList();

    // At most one a world.
    private final Map<String, Request> asked = new ConcurrentHashMap<>();

    private final Map<String, Request> owed = new ConcurrentHashMap<>();

    private final CellStore store;
    private final CampStore camps;
    private final TribeLand land;
    private final Settlers settlers;
    private final Supplier<TribeRules> rules;
    // Cells noted since the server started whose plants are not written down yet: only their plots are still as the
    // world made them.
    private final Set<String> fresh = new LinkedHashSet<>();
    // What players put down, not yet matched to a cell; and the spots on plots whose plants are still unwritten.
    private final Queue<BlockSpot> placements = new ConcurrentLinkedQueue<>();
    private final Set<BlockSpot> touched = new HashSet<>();
    // The waiting cells of each world in the order of their turns.
    private final Map<String, Deque<String>> queues = new HashMap<>();
    private Cells cells;
    // Set while the cells in memory are newer than the file.
    private boolean unsaved;
    // Cells a mod's rule failed on, and when each is tried again.
    private final Map<String, Instant> later = new HashMap<>();
    // After a failed save nothing is tried before this.
    private Instant retryAt;
    private final InstantSource time;
    private final CampRules mods;
    private final CampKinds kinds;
    private final CampLooks looks;
    private final BiConsumer<String, Throwable> errors;
    // New land not yet looked at; filled by the game's chunk threads.
    private final Queue<Map.Entry<String, Cells.Waiting>> noted = new ConcurrentLinkedQueue<>();
    // Worlds whose half-founded camps have been finished.
    private final Set<String> finished = new HashSet<>();

    public Founding(
            CellStore store,
            CampStore camps,
            TribeLand land,
            Settlers settlers,
            Supplier<TribeRules> rules,
            InstantSource time,
            BiConsumer<String, Throwable> errors) {
        this(store, camps, land, settlers, rules, time, errors, new CampRules((what, error) -> {}), new CampKinds());
    }

    public Founding(
            CellStore store,
            CampStore camps,
            TribeLand land,
            Settlers settlers,
            Supplier<TribeRules> rules,
            InstantSource time,
            BiConsumer<String, Throwable> errors,
            CampRules mods,
            CampKinds kinds) {
        this(store, camps, land, settlers, rules, time, errors, mods, kinds, CampLooks.trork(List::of));
    }

    public Founding(
            CellStore store,
            CampStore camps,
            TribeLand land,
            Settlers settlers,
            Supplier<TribeRules> rules,
            InstantSource time,
            BiConsumer<String, Throwable> errors,
            CampRules mods,
            CampKinds kinds,
            CampLooks looks) {
        this.looks = looks;
        this.mods = mods;
        this.kinds = kinds;
        this.store = store;
        this.camps = camps;
        this.land = land;
        this.settlers = settlers;
        this.rules = rules;
        this.time = time;
        this.errors = errors;
        cells = store.load().orElse(null);
    }

    // A look at the spots around the one asked for, nearest first. Changed only while founding's lock is held.
    private static final class Request {
        private final String kind;
        private final int x;
        private final int z;
        private final Instant until;
        private final boolean owed;
        private final BiConsumer<FoundingAnswer, BlockSpot> answer;
        private int next;
        private FoundingAnswer first;
        private BlockSpot settled;

        private Request(
                String kind, int x, int z, Instant until, boolean owed, BiConsumer<FoundingAnswer, BlockSpot> answer) {
            this.kind = kind;
            this.x = x;
            this.z = z;
            this.until = until;
            this.owed = owed;
            this.answer = answer;
        }

        private Cells.Waiting spot(String world) {
            return new Cells.Waiting(world, x + OFFSETS.get(next)[0], z + OFFSETS.get(next)[1], List.of());
        }

        // A race's tribe takes rougher land than a wild camp: a step of one block, and no trees.
        private boolean rough() {
            return owed || kind.startsWith(CampKinds.PEOPLE);
        }
    }

    /**
     * An admin's wish for a camp on land of any age. The next attempts look at it and answer, on the world's thread.
     *
     * @return false while the world's last request is still being looked at
     */
    public boolean foundHere(String world, int x, int z, Consumer<FoundingAnswer> answer) {
        return foundHere(CampKinds.TRORK, world, x, z, answer);
    }

    public boolean foundHere(String kind, String world, int x, int z, Consumer<FoundingAnswer> answer) {
        return foundNear(kind, world, x, z, (result, settled) -> answer.accept(result));
    }

    /** As {@link #foundHere}, also telling where the camp settled: null when none was founded. */
    public boolean foundNear(String kind, String world, int x, int z, BiConsumer<FoundingAnswer, BlockSpot> answer) {
        return asked.putIfAbsent(world, new Request(kind, x, z, time.instant().plus(LOOK_FOR), false, answer)) == null;
    }

    /**
     * A race's own tribe: looked at like an admin's wish, but outside the camp limit.
     *
     * @return false while a tribe of this kind is still being looked for, or another in this world
     */
    public synchronized boolean owe(String kind, String world, int x, int z, Consumer<FoundingAnswer> answer) {
        Instant now = time.instant();
        // A world that stopped ticking keeps its request: it must not block the others for ever.
        owed.values().removeIf(request -> !now.isBefore(request.until.plus(LOOK_FOR)));
        if (owed.containsKey(world) || owed.values().stream().anyMatch(other -> other.kind.equals(kind))) {
            return false;
        }
        owed.put(world, new Request(kind, x, z, now.plus(OWED_FOR), true, (result, settled) -> answer.accept(result)));
        return true;
    }

    private BiPredicate<CampKinds.Tribe, String> nativeHere;
    private IntSupplier peoplesMost;
    private ToLongFunction<String> seeds;

    /** Lets new land raise the peoples native to a world, at most {@code most} of them; see {@link CampKinds}. */
    public void peoples(
            BiPredicate<CampKinds.Tribe, String> nativeHere, IntSupplier most, ToLongFunction<String> seeds) {
        this.nativeHere = nativeHere;
        this.peoplesMost = most;
        this.seeds = seeds;
    }

    public static int[] spot(long seed, String world, int cellX, int cellZ, int apart) {
        SplittableRandom random = new SplittableRandom(
                seed ^ world.hashCode() ^ cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL);
        return new int[] {cellX * apart + random.nextInt(apart), cellZ * apart + random.nextInt(apart)};
    }

    /** A column was just generated. Takes no lock, reads and saves nothing, so any thread may call it. */
    public void generated(String world, long seed, int chunkX, int chunkZ) {
        TribeRules now = rules.get();
        if (!now.newCamps() || !now.allows(world)) {
            return;
        }
        for (int x : new int[] {chunkX * COLUMN, chunkX * COLUMN + COLUMN - 1}) {
            for (int z : new int[] {chunkZ * COLUMN, chunkZ * COLUMN + COLUMN - 1}) {
                int cellX = Math.floorDiv(x, now.apart());
                int cellZ = Math.floorDiv(z, now.apart());
                int[] spot = spot(seed, world, cellX, cellZ, now.apart());
                String key = world + ":" + cellX + ":" + cellZ;
                if (Math.floorDiv(spot[0], COLUMN) == chunkX && Math.floorDiv(spot[1], COLUMN) == chunkZ) {
                    noted.add(Map.entry(key, new Cells.Waiting(world, spot[0], spot[1], null)));
                }
            }
        }
    }

    /** A player put a block here: nothing there is a wild plant. On the world's thread; takes no lock. */
    public void placed(BlockSpot at) {
        placements.add(at);
    }

    private void takeNotes() {
        Map<String, Cells.Waiting> waiting = new HashMap<>(cells.waiting());
        for (Map.Entry<String, Cells.Waiting> note = noted.poll(); note != null; note = noted.poll()) {
            if (!cells.decided().contains(note.getKey())
                    && waiting.putIfAbsent(note.getKey(), note.getValue()) == null) {
                fresh.add(note.getKey());
                Deque<String> queue = queues.get(note.getValue().world());
                if (queue != null) {
                    queue.add(note.getKey());
                }
            }
        }
        for (BlockSpot at = placements.poll(); at != null; at = placements.poll()) {
            takePlacement(waiting, at);
        }
        if (!waiting.equals(cells.waiting())) {
            cells = new Cells(cells.decided(), waiting);
            unsaved = true;
        }
    }

    private void takePlacement(Map<String, Cells.Waiting> waiting, BlockSpot at) {
        for (Map.Entry<String, Cells.Waiting> entry : waiting.entrySet()) {
            Cells.Waiting cell = entry.getValue();
            if (!onPlot(cell, at)) {
                continue;
            }
            if (cell.plants() == null) {
                touched.add(at);
            } else {
                entry.setValue(new Cells.Waiting(
                        cell.world(),
                        cell.x(),
                        cell.z(),
                        cell.plants().stream()
                                .filter(plant -> !plant.at().equals(at))
                                .toList()));
            }
        }
    }

    private static boolean onPlot(Cells.Waiting cell, BlockSpot at) {
        int x = at.x() - cell.x();
        int z = at.z() - cell.z();
        // The plots end well inside a column's width of the centre: most cells are ruled out without a search.
        return cell.world().equals(at.world())
                && Math.abs(x) < COLUMN
                && Math.abs(z) < COLUMN
                && Surveyor.plots().stream().anyMatch(column -> column[0] == x && column[1] == z);
    }

    private boolean write(Cells next) {
        if (store.save(next)) {
            unsaved = false;
            return true;
        }
        failed();
        return false;
    }

    private void failed() {
        retryAt = time.instant().plus(SAVE_AGAIN);
    }

    private boolean held() {
        return retryAt != null && time.instant().isBefore(retryAt);
    }

    /**
     * Looks at a few waiting cells of the world. Call on its world thread, once each tick. A cell keeps its turn while
     * its look goes on, and goes to the back once it is blocked.
     */
    public void attempt(String world) {
        Runnable answer;
        Runnable tribe;
        synchronized (this) {
            // The admin's look goes first, so that waiting cells cannot take the tick's reads from it.
            answer = answerAsked(asked, world);
            tribe = answerAsked(owed, world);
            turns(world);
        }
        answer.run();
        tribe.run();
    }

    private Runnable answerAsked(Map<String, Request> requests, String world) {
        Request request = requests.get(world);
        if (request == null) {
            return () -> {};
        }
        Optional<FoundingAnswer> result;
        try {
            result = judge(world, request);
            if (result.isEmpty() && !time.instant().isBefore(request.until)) {
                forget(world, request);
                result = Optional.of(request.first != null ? request.first : FoundingAnswer.UNREADABLE);
            }
        } catch (Exception | LinkageError e) {
            // A request left standing would fail again every tick and keep the waiting cells from their turns.
            errors.accept("Could not found a camp that was asked for in " + world, e);
            forget(world, request);
            result = Optional.of(FoundingAnswer.UNREADABLE);
        }
        if (result.isEmpty()) {
            return () -> {};
        }
        requests.remove(world);
        FoundingAnswer told = result.get();
        return () -> {
            try {
                request.answer.accept(told, request.settled);
            } catch (Exception | LinkageError e) {
                errors.accept("Could not tell how founding a camp ended", e);
            }
        };
    }

    // Empty while it cannot be told yet.
    private Optional<FoundingAnswer> judge(String world, Request request) {
        if (cells == null) {
            return Optional.of(FoundingAnswer.UNREADABLE);
        }
        if (held()) {
            return Optional.of(FoundingAnswer.NOT_SAVED);
        }
        takeNotes();
        if (!camps.readable()) {
            return Optional.empty();
        }
        TribeRules now = rules.get();
        if (!now.progress()) {
            return Optional.of(FoundingAnswer.PROGRESS_STOPPED);
        }
        if (!now.allows(world)) {
            return Optional.of(FoundingAnswer.WORLD);
        }
        List<BlockSpot> spawns = land.spawns(world);
        if (spawns.isEmpty()) {
            return Optional.empty();
        }
        List<Camp> others = new ArrayList<>(camps.load());
        if (request.owed) {
            // Another may have been founded since the look began.
            String race = kinds.race(request.kind);
            if (others.stream().anyMatch(camp -> camp.race().equals(race))) {
                return Optional.of(FoundingAnswer.NEAR_CAMP);
            }
        } else if (founded(others) >= now.campLimit()) {
            return Optional.of(FoundingAnswer.LIMIT);
        }
        for (; request.next < OFFSETS.size(); request.next++) {
            Cells.Waiting here = request.spot(world);
            FoundingAnswer no = null;
            BlockSpot centre = null;
            if (spawns.stream().anyMatch(spawn -> near(spawn, here, now.spawnGap()))) {
                no = FoundingAnswer.SPAWN;
            } else if (others.stream()
                    .anyMatch(camp -> camp.centre().world().equals(world) && near(camp.centre(), here, now.apart()))) {
                no = FoundingAnswer.NEAR_CAMP;
            } else {
                Optional<TribeLand.Survey> survey =
                        land.survey(world, here.x(), here.z(), reach(request.kind), request.rough());
                if (survey.isPresent()) {
                    TribeLand.Survey ground = survey.get();
                    no = unfit(ground, now, request.rough()).orElse(null);
                    centre = new BlockSpot(world, here.x(), ground.y(), here.z());
                } else if (land.stuck(world, here.x(), here.z())) {
                    no = FoundingAnswer.UNREADABLE;
                } else {
                    return Optional.empty();
                }
            }
            if (no == null) {
                Optional<Boolean> claimed = land.claimed(centre, TribeRules.CLAIM_MARGIN);
                if (claimed.isEmpty()) {
                    return Optional.empty();
                }
                if (!claimed.get()) {
                    return raise(world, request, now, here, centre, others);
                }
                no = FoundingAnswer.CLAIM;
            }
            // What is told when no spot will do is what was wrong with the one asked for.
            request.first = request.first == null ? no : request.first;
        }
        return Optional.of(request.first);
    }

    private Optional<FoundingAnswer> raise(
            String world, Request request, TribeRules now, Cells.Waiting here, BlockSpot centre, List<Camp> others) {
        Optional<Boolean> allowed = mods.founding(request.kind, centre);
        if (!allowed.orElse(false)) {
            return Optional.of(allowed.isPresent() ? FoundingAnswer.REFUSED : FoundingAnswer.CHECK_FAILED);
        }
        Optional<Ranks> ranks = kinds.registered(request.kind);
        if (ranks.isEmpty()) {
            return Optional.of(FoundingAnswer.KIND_GONE);
        }
        Optional<List<UUID>> room = settlers.reserve(Math.min(now.members(), now.memberLimit()));
        if (room.isEmpty()) {
            return Optional.of(FoundingAnswer.CREATURES);
        }
        // Waiting land this near could only be refused now; settled, it stays without a camp if this one is removed.
        List<String> around = cells.waiting().entrySet().stream()
                .filter(entry -> entry.getValue().world().equals(world) && near(centre, entry.getValue(), now.apart()))
                .map(Map.Entry::getKey)
                .toList();
        Cells before = cells;
        try {
            // Old land has no list of wild plants: the camp builds into air only.
            if (!found(request.kind, ranks.get(), around, centre, room.get(), List.of(), others)) {
                return Optional.of(FoundingAnswer.NOT_SAVED);
            }
            request.settled = centre;
            return Optional.of(FoundingAnswer.FOUNDED);
        } catch (Exception | LinkageError e) {
            cells = before;
            unsaved = true;
            takeDown(room.get(), e);
            throw e;
        }
    }

    private void forget(String world, Request request) {
        if (request.next < OFFSETS.size()) {
            Cells.Waiting here = request.spot(world);
            land.forget(world, here.x(), here.z());
        }
    }

    // Whatever was made before the error goes, and its room with it. What cannot go now is finished at the next start.
    private void takeDown(List<UUID> ids, Throwable cause) {
        try {
            Optional<Camp> made = camps.load().stream()
                    .filter(camp -> camp.members().stream().anyMatch(member -> ids.contains(member.id())))
                    .findFirst();
            if (made.isEmpty()
                    || settlers.delete(ids) && camps.delete(made.get().id())) {
                settlers.release(ids);
            }
        } catch (Exception | LinkageError e) {
            cause.addSuppressed(e);
        }
    }

    private static Optional<FoundingAnswer> unfit(TribeLand.Survey ground, TribeRules now, boolean rough) {
        if (ground.water()) {
            return Optional.of(FoundingAnswer.WATER);
        }
        if (!ground.soil()) {
            return Optional.of(FoundingAnswer.SOIL);
        }
        if (!ground.flat()) {
            return Optional.of(FoundingAnswer.FLAT);
        }
        return !rough && ground.trees() < now.trees() ? Optional.of(FoundingAnswer.TREES) : Optional.empty();
    }

    private void turns(String world) {
        if (cells == null) {
            noted.clear();
            placements.clear();
            return;
        }
        if (held()) {
            return;
        }
        takeNotes();
        writePlants(world);
        // An unlisted folder is not an empty one: nothing is decided or finished until the camps can be read.
        if (unsaved && !write(cells) || !camps.readable()) {
            return;
        }
        if (finished.add(world)) {
            camps.load().stream()
                    .filter(camp -> camp.state() == Camp.State.FOUNDING
                            && camp.centre().world().equals(world))
                    .forEach(this::finish);
        }
        TribeRules now = rules.get();
        if (!now.progress() || !now.newCamps() || !now.allows(world)) {
            return;
        }
        Deque<String> queue = queues.computeIfAbsent(world, this::waitingIn);
        List<BlockSpot> spawns = queue.isEmpty() ? List.of() : land.spawns(world);
        if (spawns.isEmpty()) {
            return;
        }
        List<Camp> others = new ArrayList<>(camps.load());
        List<String> refused = new ArrayList<>();
        for (int turns = Math.min(PER_CALL, queue.size()); turns > 0 && !held(); turns--) {
            String key = queue.peek();
            Cells.Waiting waiting = cells.waiting().get(key);
            if (waiting != null && !attempt(key, waiting, now, spawns, others, refused)) {
                break;
            }
            queue.poll();
            if (cells.waiting().containsKey(key) && !refused.contains(key)) {
                queue.add(key);
            }
        }
        // Refusals are saved together: each save writes every cell. A crash before it only asks again.
        if (!refused.isEmpty() && !decide(refused)) {
            queue.addAll(refused);
        }
    }

    private Deque<String> waitingIn(String world) {
        return cells.waiting().entrySet().stream()
                .filter(entry -> entry.getValue().world().equals(world))
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(ArrayDeque::new));
    }

    // Ahead of the turns: a plot is only as the world made it for a short while.
    private void writePlants(String world) {
        List<String> unwritten = fresh.stream()
                .filter(key -> cells.waiting().get(key).world().equals(world))
                .limit(PER_CALL)
                .toList();
        Map<String, Cells.Waiting> written = new HashMap<>();
        for (String key : unwritten) {
            Cells.Waiting waiting = cells.waiting().get(key);
            Optional<List<Plant>> seen = land.plants(world, waiting.x(), waiting.z());
            if (seen.isPresent()) {
                List<Plant> wild = seen.get().stream()
                        .filter(plant -> !touched.contains(plant.at()))
                        .toList();
                written.put(key, new Cells.Waiting(world, waiting.x(), waiting.z(), wild));
                fresh.remove(key);
            } else if (land.stuck(world, waiting.x(), waiting.z())) {
                fresh.remove(key);
                fresh.add(key);
            } else {
                break;
            }
        }
        if (fresh.isEmpty()) {
            touched.clear();
        }
        if (!written.isEmpty()) {
            Map<String, Cells.Waiting> next = new HashMap<>(cells.waiting());
            next.putAll(written);
            cells = new Cells(cells.decided(), next);
            unsaved = true;
        }
    }

    // False while the look goes on and the cell keeps its turn.
    private boolean attempt(
            String key,
            Cells.Waiting waiting,
            TribeRules now,
            List<BlockSpot> spawns,
            List<Camp> others,
            List<String> refused) {
        String world = waiting.world();
        if (waiting.plants() == null && fresh.contains(key)) {
            return true;
        }
        Instant notBefore = later.get(key);
        if (notBefore != null) {
            if (time.instant().isBefore(notBefore)) {
                return true;
            }
            later.remove(key);
        }
        if (spawns.stream().anyMatch(spawn -> near(spawn, waiting, now.spawnGap()))
                || founded(others) >= now.campLimit()
                || others.stream()
                        .anyMatch(camp ->
                                camp.centre().world().equals(world) && near(camp.centre(), waiting, now.apart()))) {
            refused.add(key);
            return true;
        }
        String kind = raisedOn(waiting);
        Optional<TribeLand.Survey> survey = land.survey(world, waiting.x(), waiting.z(), reach(kind));
        if (survey.isEmpty()) {
            return land.stuck(world, waiting.x(), waiting.z());
        }
        TribeLand.Survey ground = survey.get();
        if (unfit(ground, now, false).isPresent()) {
            refused.add(key);
            return true;
        }
        BlockSpot centre = new BlockSpot(world, waiting.x(), ground.y(), waiting.z());
        Optional<Boolean> claimed = land.claimed(centre, TribeRules.CLAIM_MARGIN);
        if (claimed.isEmpty()) {
            return true;
        }
        Optional<Boolean> allowed = claimed.get() ? Optional.of(false) : mods.founding(kind, centre);
        if (allowed.isEmpty()) {
            // A mod that fails is not a no: the land waits, and is not asked about every tick.
            later.put(key, time.instant().plus(ASK_AGAIN));
            return true;
        }
        Optional<List<UUID>> room =
                !allowed.get() ? Optional.empty() : settlers.reserve(Math.min(now.members(), now.memberLimit()));
        if (room.isEmpty()) {
            refused.add(key);
            return true;
        }
        // Plants never written down, because the server stopped first, are none.
        found(
                kind,
                kinds.ranks(kind),
                List.of(key),
                centre,
                room.get(),
                waiting.plants() == null ? List.of() : waiting.plants(),
                others);
        return true;
    }

    // The seed already chose the spot, so the spot picks the kind, the same at every look.
    private String raisedOn(Cells.Waiting waiting) {
        String world = waiting.world();
        List<String> asking = nativeHere == null
                ? kinds.onNewLand()
                : kinds.onNewLand(
                        tribe -> nativeHere.test(tribe, world),
                        peoplesMost.getAsInt(),
                        seeds.applyAsLong(world),
                        world);
        long mix = waiting.world().hashCode() ^ waiting.x() * 0x9E3779B97F4A7C15L ^ waiting.z() * 0xC2B2AE3D27D4EB4FL;
        return asking.get(new SplittableRandom(mix).nextInt(asking.size()));
    }

    // How far the huts of a kind's camps reach from their plots' middles.
    private int reach(String kind) {
        return Hut.reach(looks.design(looks.prefab(kinds.race(kind))).orElse(List.of()));
    }

    private boolean found(
            String kind,
            Ranks ranks,
            List<String> keys,
            BlockSpot centre,
            List<UUID> ids,
            List<Plant> plants,
            List<Camp> others) {
        // The cell is decided before the camp is made, so that the same land never gets a second one.
        Cells before = cells;
        if (!keys.isEmpty() && !decide(keys)) {
            settlers.release(ids);
            return false;
        }
        String chief = ranks.ranks().getLast().id();
        String newcomer = ranks.ranks().getFirst().id();
        List<Member> members = ids.stream()
                .map(id ->
                        new Member(id, id.equals(ids.getFirst()) ? chief : newcomer, Duration.ZERO, Duration.ZERO, 0))
                .toList();
        Camp camp = Camp.founded(UUID.randomUUID(), kind, kinds.race(kind), centre)
                .settled(members, plants)
                .in(Camp.State.FOUNDING);
        // The camp is saved before its members, so that a crash in between is seen and finished.
        if (!camps.save(camp)) {
            settlers.release(ids);
            // No camp was made, so the land waits again.
            cells = before;
            unsaved = true;
            failed();
            return false;
        }
        others.add(camp);
        return finish(camp);
    }

    // False when the camp had to be taken down again.
    private boolean finish(Camp camp) {
        List<UUID> ids = camp.members().stream().map(Member::id).toList();
        if (settlers.settle(ids, camp)) {
            if (!camps.save(camp.in(Camp.State.RUNNING))) {
                finished.remove(camp.centre().world());
                failed();
            }
            return true;
        }
        if (settlers.delete(ids) && camps.delete(camp.id())) {
            settlers.release(ids);
        } else {
            finished.remove(camp.centre().world());
            failed();
        }
        return false;
    }

    private boolean decide(List<String> keys) {
        Set<String> decided = new HashSet<>(cells.decided());
        Map<String, Cells.Waiting> waiting = new HashMap<>(cells.waiting());
        List<Cells.Waiting> gone = new ArrayList<>();
        for (String key : keys) {
            decided.add(key);
            gone.add(waiting.remove(key));
        }
        Cells next = new Cells(decided, waiting);
        if (!write(next)) {
            return false;
        }
        cells = next;
        keys.forEach(fresh::remove);
        gone.forEach(cell -> land.forget(cell.world(), cell.x(), cell.z()));
        return true;
    }

    private static boolean near(BlockSpot at, Cells.Waiting waiting, int blocks) {
        long x = at.x() - waiting.x();
        long z = at.z() - waiting.z();
        return x * x + z * z < (long) blocks * blocks;
    }
    // The game's villages are not camps HelixCore raised, and each race's one tribe is owed to it: a camp of a race
    // with
    // no village stands for that tribe. Both leave the limit alone.
    private static long founded(List<Camp> camps) {
        Set<String> settled =
                camps.stream().filter(Camp::village).map(Camp::race).collect(Collectors.toSet());
        List<Camp> raised = camps.stream().filter(camp -> !camp.village()).toList();
        return raised.size()
                - raised.stream()
                        .map(Camp::race)
                        .distinct()
                        .filter(race -> !settled.contains(race))
                        .count();
    }
}
