package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import net.ofatech.helixcore.domain.model.tribe.TribeRank.Right;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.CampWoods;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeGround;

/**
 * Runs the founded camps of one world: the dead leave, time passes, members get bodies and removed camps are cleared up.
 * A camp being founded is left to {@link Founding}.
 */
public final class CampDriver {

    private static final Duration SAVE_EVERY = Duration.ofMinutes(1);
    private static final int MOST_A_TICK = 8;
    private static final Duration TURN = Duration.ofSeconds(1);
    // A creature that hurt a member is attacking the camp for this long after its last hit.
    private static final Duration ATTACKING = Duration.ofSeconds(30);
    private static final int MOST_ATTACKS = 1000;

    private record Attack(UUID camp, UUID creature) {}

    private final Map<Attack, Duration> attacks = new LinkedHashMap<>();

    private final CampStore camps;
    private final Settlers settlers;
    private final CampLife life;
    private final CampAdmin admin;
    private final Lumber lumber;
    private final Builder builder;
    private final CampGrowth growth;
    private final CampWoods woods;
    private final CampKinds kinds;
    private final CampLooks looks;
    // Work done on loaded land toward the next felling. Not saved: a restart costs under one felling.
    private final Map<UUID, Duration> worked = new HashMap<>();
    private final Supplier<TribeRules> rules;
    // Time each camp has not been given yet, so that it is written once a minute and not on every tick.
    private final Map<UUID, Pending> pending = new HashMap<>();

    // Camps take turns: server time per world, where each camp's last turn was, and whose turn is next.
    private final Map<String, Duration> clock = new HashMap<>();
    private final Map<UUID, Duration> turns = new HashMap<>();
    private final Map<String, Integer> next = new HashMap<>();

    // Camps whose last turn failed: reported once, until one goes well.
    private final Set<UUID> failed = new HashSet<>();
    private final BiConsumer<String, Throwable> errors;

    private record Pending(Duration time, boolean loaded, boolean runs) {}

    public CampDriver(
            CampStore camps,
            Settlers settlers,
            CampLife life,
            CampAdmin admin,
            Lumber lumber,
            Builder builder,
            CampWoods woods,
            CampKinds kinds,
            Supplier<List<Piece>> design,
            TribeGround ground,
            Supplier<TribeRules> rules,
            BiConsumer<String, Throwable> errors) {
        this(
                camps,
                settlers,
                life,
                admin,
                lumber,
                builder,
                woods,
                kinds,
                CampLooks.trork(design),
                ground,
                rules,
                errors);
    }

    public CampDriver(
            CampStore camps,
            Settlers settlers,
            CampLife life,
            CampAdmin admin,
            Lumber lumber,
            Builder builder,
            CampWoods woods,
            CampKinds kinds,
            CampLooks looks,
            TribeGround ground,
            Supplier<TribeRules> rules,
            BiConsumer<String, Throwable> errors) {
        this.errors = errors;
        this.camps = camps;
        this.settlers = settlers;
        this.life = life;
        this.admin = admin;
        this.lumber = lumber;
        this.builder = builder;
        this.growth = new CampGrowth(camps, settlers, ground, lumber, kinds, looks, rules);
        this.woods = woods;
        this.kinds = kinds;
        this.looks = looks;
        this.rules = rules;
    }

    /**
     * A hit that did damage, told on the thread of the world it happened in.
     *
     * @param hurtPlayer whether the one hurt is a player
     */
    public void struck(UUID attacker, UUID hurt, boolean hurtPlayer) {
        // Almost every hit has no camp member in it: two look-ups that take no lock.
        Settlers.Of victim = settlers.member(hurt).orElse(null);
        Settlers.Of by = settlers.member(attacker).orElse(null);
        if (victim == null && by == null
                || victim != null && by != null && victim.camp().equals(by.camp())) {
            return;
        }
        synchronized (this) {
            if (victim != null) {
                standing(victim.camp()).ifPresent(camp -> attacked(camp, attacker));
            }
            if (by != null) {
                standing(by.camp()).filter(camp -> attacking(camp, hurt)).ifPresent(camp -> {
                    Camp after = life.defended(camp, by.member(), hurt, true, hurtPlayer || settlers.answeredFor(hurt));
                    if (after != camp) {
                        camps.keep(after);
                    }
                });
            }
        }
    }

    /** Who has hurt one of this camp's members lately. */
    public synchronized Set<UUID> attackers(Camp camp) {
        return attacks.keySet().stream()
                .filter(attack -> attack.camp().equals(camp.id()) && attacking(camp, attack.creature()))
                .map(Attack::creature)
                .collect(Collectors.toSet());
    }

    private Optional<Camp> standing(UUID id) {
        return camps.load().stream()
                .filter(camp -> camp.id().equals(id))
                .filter(camp -> camp.state() == Camp.State.RUNNING || camp.state() == Camp.State.STOPPED)
                .filter(camp -> kinds.has(camp.kind()))
                .findFirst();
    }

    private void attacked(Camp camp, UUID attacker) {
        Attack attack = new Attack(camp.id(), attacker);
        attacks.remove(attack);
        attacks.put(attack, now(camp));
        if (attacks.size() > MOST_ATTACKS) {
            attacks.remove(attacks.keySet().iterator().next());
        }
        camp.members().stream()
                .filter(member -> kinds.ranks(camp.kind()).may(member, Right.GUARD))
                .forEach(member -> settlers.aim(member.id(), attacker));
    }

    private boolean attacking(Camp camp, UUID creature) {
        Duration last = attacks.get(new Attack(camp.id(), creature));
        return last != null && now(camp).minus(last).compareTo(ATTACKING) <= 0;
    }

    private Duration now(Camp camp) {
        return clock.getOrDefault(camp.centre().world(), Duration.ZERO);
    }

    /**
     * Call on the world's thread, every tick. One call serves one loaded camp, or removal, and at most
     * {@value #MOST_A_TICK} camps in all; the others wait their turn and then get all the time since their last one.
     *
     * @param elapsed server time since the last call for this world
     * @param loaded whether a camp's land is loaded
     * @param blocks how many blocks a camp may change
     */
    public synchronized void tick(String world, Duration elapsed, Predicate<Camp> loaded, int blocks) {
        woods.tick(world);
        Duration now = clock.merge(world, elapsed, Duration::plus);
        List<Camp> here = camps.load().stream()
                .filter(camp -> camp.centre().world().equals(world) && camp.state() != Camp.State.FOUNDING)
                // Without its mod a camp lies dormant, but an admin can still remove it.
                .filter(camp -> kinds.has(camp.kind()) || camp.state() == Camp.State.REMOVING)
                .toList();
        int at = next.getOrDefault(world, 0);
        for (int i = 0; i < Math.min(here.size(), MOST_A_TICK); i++) {
            Camp camp = here.get(at++ % here.size());
            Duration last = turns.get(camp.id());
            // At most one turn a second: a turn reads the huts and plots and may change blocks.
            if (last != null && now.minus(last).compareTo(TURN) < 0) {
                continue;
            }
            turns.put(camp.id(), now);
            try {
                boolean near = loaded.test(camp);
                tick(camp, last == null ? elapsed : now.minus(last), near, blocks);
                failed.remove(camp.id());
                if (near || camp.state() == Camp.State.REMOVING) {
                    break;
                }
            } catch (RuntimeException | LinkageError e) {
                if (failed.add(camp.id())) {
                    errors.accept("A turn of the camp " + camp.id() + " failed; it is tried again", e);
                }
            }
        }
        next.put(world, here.isEmpty() ? 0 : at % here.size());
    }

    /**
     * @param next whether a group may take one more creature; a befriended camp takes nobody while it may not
     */
    public void groupRoom(java.util.function.Predicate<String> next) {
        growth.room(next);
    }

    /**
     * @param next whether a village that is big enough may become a town
     */
    public void towns(java.util.function.Predicate<Camp> next) {
        growth.towns(next);
    }

    /**
     * An admin's change to one camp, never between a turn's read and its save.
     *
     * @return what the change returned; empty if there is no such camp, or it is not founded yet
     */
    public synchronized <T> Optional<T> change(UUID id, Function<Camp, T> change) {
        return camps.load().stream()
                .filter(camp -> camp.id().equals(id) && camp.state() != Camp.State.FOUNDING)
                .findFirst()
                .map(change);
    }

    /**
     * A player placed a block. On a hut plot, and for a sapling anywhere a camp cuts, it is written down, so that the
     * camp never takes it for wild.
     */
    public synchronized void placed(BlockSpot at, String block) {
        for (Camp camp : camps.load()) {
            if (camp.state() == Camp.State.REMOVING || camp.village() || !reaches(camp, at, block)) {
                continue;
            }
            Camp noted = camp.noted(at);
            if (!noted.equals(camp)) {
                camps.save(noted);
            }
        }
    }

    private boolean reaches(Camp camp, BlockSpot at, String block) {
        BlockSpot centre = camp.centre();
        if (!centre.world().equals(at.world())) {
            return false;
        }
        int x = at.x() - centre.x();
        int z = at.z() - centre.z();
        int radius = rules.get().radius();
        return block.startsWith("Plant_Sapling_") && x * x + z * z <= radius * radius
                || Stream.concat(camp.huts().stream().map(Hut::prefab), looks.prefabs(camp.race()))
                        .distinct()
                        .flatMap(prefab -> looks.design(prefab).stream())
                        .flatMap(design ->
                                Surveyor.plots(Hut.reach(design), camp.growth().town() ? Hut.TOWN_PLOTS : Hut.PLOTS)
                                        .stream())
                        .anyMatch(column -> column[0] == x && column[1] == z);
    }

    int remembered() {
        return turns.size() + pending.size() + worked.size() + failed.size();
    }

    private void tick(Camp camp, Duration elapsed, boolean loaded, int blocks) {
        List<UUID> dead = settlers.dead(camp.id());
        boolean lost = false;
        if (!dead.isEmpty()) {
            List<Member> alive = camp.members().stream()
                    .filter(member -> !dead.contains(member.id()))
                    .toList();
            if (alive.isEmpty() && !camp.members().isEmpty()) {
                // The members stay listed, so that clearing up deletes their records before the camp.
                if (camp.state() != Camp.State.REMOVING) {
                    camp = admin.remove(camp).orElse(null);
                    if (camp == null) {
                        return;
                    }
                    camps.died(camp, dead);
                }
            } else {
                // The camp is saved without them before their records go.
                if (alive.size() < camp.members().size()) {
                    camp = camp.settled(alive, camp.plants());
                    if (!camps.save(camp)) {
                        return;
                    }
                    lost = true;
                }
                if (!settlers.delete(dead) && camp.state() == Camp.State.REMOVING) {
                    return;
                }
            }
        }
        Camp lived = lived(camp, elapsed, loaded, lost);
        if (lived.state() == Camp.State.REMOVING) {
            UUID coming = lived.growth().arriving();
            if (coming != null && !settlers.delete(List.of(coming))) {
                return;
            }
            if (admin.clearUp(lived, blocks).isEmpty()) {
                pending.remove(lived.id());
                worked.remove(lived.id());
                turns.remove(lived.id());
                woods.forget(lived.id());
                growth.forget(lived.id());
            }
        } else if (loaded) {
            Camp grown = growth.grow(lived);
            String role = looks.role(lived.race());
            grown.members().forEach(member -> settlers.embody(member.id(), grown.centre(), role));
            Camp worked = work(grown, elapsed, blocks);
            if (!worked.equals(grown)) {
                camps.keep(worked);
            }
        } else {
            worked.remove(lived.id());
        }
    }

    // One thing a tick: go on with the tree being felled, or else build, remember a tree and start on one.
    private Camp work(Camp camp, Duration elapsed, int blocks) {
        boolean runs = rules.get().runs(camp);
        if (runs) {
            Duration done = worked.getOrDefault(camp.id(), Duration.ZERO)
                    .plusMillis(Math.round(
                            elapsed.toMillis() * kinds.ranks(camp.kind()).pace(camp.members())));
            worked.put(camp.id(), done.compareTo(CampLife.FELLING) > 0 ? CampLife.FELLING : done);
        } else {
            worked.remove(camp.id());
        }
        if (!camp.debts().isEmpty()) {
            Camp next = lumber.work(camp, blocks);
            boolean felled = !camp.debts().getFirst().counted()
                    && next.debts().size() < camp.debts().size()
                    && next.recent().getLast().sapling() != null
                    && !Bush.BERRY.block().equals(next.recent().getLast().sapling());
            return felled ? finished(next, Right.CUT) : next;
        }
        // Without the design of a hut it has, the camp cannot tell its walls from a tree: it neither cuts nor builds.
        if (camp.huts().stream()
                .flatMap(hut -> Stream.of(hut.prefab(), hut.was()))
                .anyMatch(prefab -> prefab != null && looks.design(prefab).isEmpty())) {
            return camp;
        }
        Optional<Hut> building = camp.building();
        String prefab = building.map(Hut::prefab)
                .orElseGet(() -> looks.prefab(camp.race(), camp.growth().knowledge()));
        List<Piece> design = looks.design(prefab).orElseThrow();
        List<Piece> old = building.map(Hut::was).flatMap(looks::design).orElse(List.of());
        Optional<List<CampWoods.Tree>> plots = woods.onPlots(camp);
        // With the trees unknown they would count as something in the way of the hut.
        if (runs && plots.isEmpty() && camp.building().isPresent()) {
            return camp;
        }
        Set<BlockSpot> trees = plots.orElse(List.of()).stream()
                .flatMap(tree -> tree.cells().stream())
                .map(Felling.Cell::at)
                .collect(Collectors.toSet());
        Camp next = old.isEmpty()
                ? builder.work(camp, design, trees, blocks)
                : builder.work(camp, design, old, hut -> looks.design(hut.prefab()), trees, blocks);
        if (built(camp, next)) {
            next = finished(next, Right.BUILD);
        }
        if (!runs) {
            return next;
        }
        next = builder.check(next, hut -> looks.design(hut.prefab()));
        if (plots.isPresent() && next.building().isEmpty()) {
            next = plan(next, trees);
        }
        Optional<BlockSpot> found = woods.find(next);
        next = growth.note(next, woods.bushes(next));
        if (found.isPresent()) {
            next = life.note(next, found.get());
        }
        boolean ready =
                saved(next) || worked.getOrDefault(next.id(), Duration.ZERO).equals(CampLife.FELLING);
        boolean cuts = member(next, Right.CUT).isPresent();
        if (!ready || !cuts && member(next, Right.FORAGE).isEmpty()) {
            return next;
        }
        Optional<CampWoods.Tree> inTheWay = cuts ? inTheWay(next, plots.orElse(List.of())) : Optional.empty();
        if (inTheWay.isPresent()) {
            return fell(next, inTheWay.get(), true);
        }
        Optional<Camp> picked = growth.pick(next);
        if (picked.isPresent()) {
            return paid(picked.get());
        }
        if (!cuts) {
            return next;
        }
        for (BlockSpot base : next.work().trees()) {
            Optional<Optional<CampWoods.Tree>> seen = woods.look(next, base);
            if (seen.isEmpty()) {
                continue;
            }
            if (seen.get().isPresent()) {
                return fell(next, seen.get().get(), false);
            }
            next = life.noTree(next, base);
        }
        return next;
    }

    // A tree on the plot of the hut being built.
    private Optional<CampWoods.Tree> inTheWay(Camp camp, List<CampWoods.Tree> plots) {
        return camp.building().flatMap(hut -> {
            Set<BlockSpot> spots = Set.copyOf(Hut.spots(
                    camp.centre(), hut.plot(), looks.design(hut.prefab()).orElseThrow()));
            return plots.stream()
                    .filter(tree -> tree.cells().stream().anyMatch(cell -> spots.contains(cell.at())))
                    .findFirst();
        });
    }

    // A picking takes the work time of a felling, saved time first.
    private Camp paid(Camp camp) {
        if (saved(camp)) {
            return camp.working(new Camp.Work(
                    camp.work().sinceRound(),
                    camp.work().banked().minus(CampLife.FELLING),
                    camp.work().trees()));
        }
        worked.remove(camp.id());
        return camp;
    }

    private static boolean saved(Camp camp) {
        return camp.work().banked().compareTo(CampLife.FELLING) >= 0;
    }

    // Time saved up while unloaded is spent first.
    private Camp fell(Camp camp, CampWoods.Tree tree, boolean forHut) {
        Camp noted = life.note(camp, tree.base());
        if (saved(camp) && noted.work().trees().contains(tree.base())) {
            return life.fellSaved(noted, tree.base(), tree.sapling(), tree.cells(), forHut)
                    .orElse(camp);
        }
        if (!worked.getOrDefault(camp.id(), Duration.ZERO).equals(CampLife.FELLING)) {
            return camp;
        }
        Optional<Camp> started =
                lumber.fell(life.noTree(camp, tree.base()), tree.base(), tree.sapling(), tree.cells(), forHut);
        started.ifPresent(next -> worked.remove(next.id()));
        return started.orElse(camp);
    }

    // The one with the least merit does it, so that all of them get their turn.
    private Optional<Member> member(Camp camp, Right right) {
        return camp.members().stream()
                .filter(member -> kinds.ranks(camp.kind()).may(member, right))
                .min(Comparator.comparingDouble(Member::merit).thenComparing(Member::id));
    }

    /** Who forages for this camp. Picking goes on without one, as long as somebody cuts. */
    public Optional<Member> forager(UUID camp) {
        return camps.load().stream()
                .filter(c -> c.id().equals(camp))
                .findFirst()
                .flatMap(c -> member(c, Right.FORAGE));
    }

    private Camp finished(Camp camp, Right right) {
        double speed = looks.speed(camp.race(), camp.growth().knowledge());
        return member(camp, right)
                .map(member -> life.finished(camp, member.id()))
                .map(next -> next.grown(next.growth().learned(speed)))
                .orElse(camp);
    }

    // A layer of the hut being built now stands. An old hut put back after a refused upgrade is none.
    private static boolean built(Camp before, Camp after) {
        return before.building()
                .filter(hut -> after.huts().stream()
                        .anyMatch(next -> next.plot() == hut.plot()
                                && next.prefab().equals(hut.prefab())
                                && next.done() > hut.done()))
                .isPresent();
    }

    // A new hut where the camp is short of one, or else an older one rebuilt with the biggest it has learnt.
    private Camp plan(Camp camp, Set<BlockSpot> trees) {
        String prefab = looks.prefab(camp.race(), camp.growth().knowledge());
        List<Piece> design = looks.design(prefab).orElseThrow();
        Optional<Camp> planned = builder.plan(camp, design, trees, prefab);
        if (planned.isPresent()) {
            return planned.get();
        }
        if (looks.designs(camp.race()).stream()
                .noneMatch(learnt -> learnt.prefab().equals(prefab))) {
            return camp;
        }
        return builder.upgrade(
                        camp, prefab, design, hut -> !hut.prefab().equals(prefab), hut -> looks.design(hut.prefab()))
                .orElse(camp);
    }

    CampLooks looks() {
        return looks;
    }

    private Camp lived(Camp camp, Duration elapsed, boolean loaded, boolean now) {
        boolean runs = rules.get().runs(camp);
        Pending held = pending.get(camp.id());
        // Time waiting from before a stop, a start or a load is dropped: under a minute, and never caught up.
        Duration time = held != null && held.loaded() == loaded && held.runs() == runs
                ? held.time().plus(elapsed)
                : elapsed;
        if (now || time.compareTo(SAVE_EVERY) >= 0) {
            Camp next = life.lived(camp, time, loaded);
            if (camps.save(next)) {
                pending.remove(camp.id());
                return next;
            }
        }
        pending.put(camp.id(), new Pending(time, loaded, runs));
        return camp;
    }
}
