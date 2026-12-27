package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TreeScan;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.TribeGround;

/**
 * Puts up a camp's huts, one layer at a time, into air and into the wild plants it wrote down. A layer is paid and saved
 * before its first block. What was taken off a plot goes back if the hut is not built.
 */
public final class Builder {

    private static final int TRUNKS_PER_BLOCK = 1;
    private static final String AIR = "Empty";

    private enum Plot {
        FREE,
        TAKEN,
        UNREAD
    }

    private final CampStore camps;
    private final CampRule mods;
    private final TribeGround ground;

    private final Supplier<TribeRules> rules;

    public Builder(CampStore camps, TribeGround ground, Supplier<TribeRules> rules) {
        this(camps, ground, rules, new CampRule() {});
    }

    public Builder(CampStore camps, TribeGround ground, Supplier<TribeRules> rules, CampRule mods) {
        this.mods = mods;
        this.camps = camps;
        this.ground = ground;
        this.rules = rules;
    }

    /**
     * The blocks that count as the camp's own walls: the design's blocks on its huts where no player was seen placing
     * one. None once placements are no longer all recorded.
     */
    public static Set<Plant> walls(Camp camp, List<Piece> design) {
        return walls(camp, hut -> Optional.of(design));
    }

    public static Set<Plant> walls(Camp camp, Function<Hut, Optional<List<Piece>>> designs) {
        Set<Plant> walls = new HashSet<>();
        if (camp.placed().size() >= Camp.MOST_PLACED) {
            return walls;
        }
        for (Hut hut : camp.huts()) {
            addWalls(walls, camp, hut.plot(), designs.apply(hut).orElse(List.of()));
            if (hut.was() != null) {
                Hut old = new Hut(hut.plot(), 0, 0, 0, false, hut.was());
                addWalls(walls, camp, hut.plot(), designs.apply(old).orElse(List.of()));
            }
        }
        return walls;
    }

    private static void addWalls(Set<Plant> walls, Camp camp, int plot, List<Piece> design) {
        List<BlockSpot> spots = Hut.spots(camp.centre(), plot, design);
        for (int i = 0; i < spots.size(); i++) {
            if (!camp.placed().contains(spots.get(i))) {
                walls.add(new Plant(spots.get(i), design.get(i).block()));
            }
        }
    }

    /**
     * Reserves a plot for the next hut. Its trees are felled for that hut, then {@link #work} builds it.
     *
     * @param trees every block of the trees the camp may cut
     */
    public Optional<Camp> plan(Camp camp, List<Piece> design, Set<BlockSpot> trees) {
        return plan(camp, design, trees, "");
    }

    /** As {@link #plan(Camp, List, Set)}, for a design that is not the tent. */
    public Optional<Camp> plan(Camp camp, List<Piece> design, Set<BlockSpot> trees, String prefab) {
        boolean replacing = camp.lost() > 0;
        if (!rules.get().runs(camp)
                || ground.claimsUnreadable()
                || camp.huts().size() >= rules.get().hutsFor(camp)
                || design.isEmpty()
                || camp.building().isPresent()
                || (replacing && camp.rest().isPositive())) {
            return Optional.empty();
        }
        for (int plot = 0; plot < plots(camp); plot++) {
            int at = plot;
            if (camp.huts().stream().anyMatch(hut -> hut.plot() == at)) {
                continue;
            }
            switch (look(camp, plot, design, trees)) {
                case UNREAD -> {
                    return Optional.empty();
                }
                case TAKEN -> {}
                case FREE -> {
                    List<Hut> huts = new ArrayList<>(camp.huts());
                    huts.add(new Hut(plot, layers(design).size(), 0, 0, false, prefab));
                    Camp next = replacing
                            ? camp.housed(
                                    huts,
                                    camp.lost() - 1,
                                    Duration.ofHours(rules.get().replaceHours()))
                            : camp.housed(huts, 0, camp.rest());
                    return camps.save(next) ? Optional.of(next) : Optional.empty();
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Plans the rebuilding of one finished hut with a bigger design, on the same side of the camp.
     *
     * @param older whether a standing hut is of an older design than this one
     * @param designs the blocks of each standing hut
     */
    public Optional<Camp> upgrade(
            Camp camp,
            String prefab,
            List<Piece> design,
            Predicate<Hut> older,
            Function<Hut, Optional<List<Piece>>> designs) {
        if (!rules.get().runs(camp)
                || ground.claimsUnreadable()
                || camp.building().isPresent()
                || camp.huts().size() < rules.get().hutsFor(camp)
                || camp.rest().isPositive()) {
            return Optional.empty();
        }
        for (Hut hut : camp.huts()) {
            Optional<List<Piece>> old = older.test(hut) ? designs.apply(hut) : Optional.empty();
            if (old.isEmpty() || !fits(camp, hut, design, old.get()) || !apart(camp, hut.plot(), design, designs)) {
                continue;
            }
            Hut next = new Hut(hut.plot(), layers(design).size(), 0, 0, false, prefab, hut.prefab());
            Camp planned = camp.housed(
                    replaced(camp.huts(), hut, next),
                    camp.lost(),
                    Duration.ofHours(rules.get().replaceHours()));
            return camps.save(planned) ? Optional.of(planned) : Optional.empty();
        }
        return Optional.empty();
    }

    // Every new block's spot is free, a wild plant, or the old hut's own block.
    private boolean fits(Camp camp, Hut hut, List<Piece> design, List<Piece> old) {
        Set<Plant> standing = walls(camp, each -> each.equals(hut) ? Optional.of(old) : Optional.empty());
        List<BlockSpot> spots = Hut.spots(camp.centre(), hut.plot(), design);
        for (int i = 0; i < spots.size(); i++) {
            BlockSpot at = spots.get(i);
            Optional<String> there = ground.block(at);
            if (there.isEmpty() || ground.offLimits(at)) {
                return false;
            }
            if (design.get(i).y() == 0
                    && ground.block(new BlockSpot(at.world(), at.x(), at.y() - 1, at.z()))
                            .filter(soil -> !soil.contains("Tilled"))
                            .isEmpty()) {
                return false;
            }
            if (!there.get().equals(AIR)
                    && !standing.contains(new Plant(at, there.get()))
                    && !wild(camp, at, there.get())) {
                return false;
            }
        }
        return true;
    }

    private static boolean apart(
            Camp camp, int plot, List<Piece> design, Function<Hut, Optional<List<Piece>>> designs) {
        int reach = Hut.reach(design);
        BlockSpot middle = Hut.middle(camp.centre(), plot, reach);
        return camp.huts().stream().filter(hut -> hut.plot() != plot).allMatch(hut -> {
            int theirs = Hut.reach(designs.apply(hut).orElse(List.of()));
            BlockSpot other = Hut.middle(camp.centre(), hut.plot(), theirs);
            return Math.abs(middle.x() - other.x()) > reach + theirs
                    || Math.abs(middle.z() - other.z()) > reach + theirs;
        });
    }

    /** As {@link #work(Camp, List, Set, int)}, for a hut rebuilt over the blocks of {@code old}. */
    public Camp work(
            Camp camp,
            List<Piece> design,
            List<Piece> old,
            Function<Hut, Optional<List<Piece>>> designs,
            Set<BlockSpot> trees,
            int blocks) {
        return build(camp, design, old, designs, trees, blocks);
    }

    /**
     * Places up to one layer of the unfinished hut. A camp that is not building gives back what it cleared.
     *
     * @param trees blocks of trees still to be felled, waited for
     * @param blocks how many blocks it may change
     */
    public Camp work(Camp camp, List<Piece> design, Set<BlockSpot> trees, int blocks) {
        return build(camp, design, List.of(), hut -> Optional.empty(), trees, blocks);
    }

    private Camp build(
            Camp camp,
            List<Piece> design,
            List<Piece> old,
            Function<Hut, Optional<List<Piece>>> designs,
            Set<BlockSpot> trees,
            int blocks) {
        if (ground.claimsUnreadable()) {
            return camp;
        }
        Optional<Hut> building = camp.building();
        if (!rules.get().runs(camp) || building.isEmpty()) {
            return giveBack(camp);
        }
        if (!camp.debts().isEmpty()) {
            return camp;
        }
        Hut hut = building.get();
        List<Integer> layers = layers(design);
        boolean changed = layers.size() != hut.layers();
        if (changed && (hut.was() == null || !hut.begun())) {
            return dropped(camp, hut, design, old);
        }
        if (hut.was() != null) {
            // What the old hut has and the new one does not use comes down first, and its wood comes back.
            int reach = Hut.reach(design);
            BlockSpot middle = Hut.middle(camp.centre(), hut.plot(), reach);
            Set<Plant> kept = new HashSet<>();
            addWalls(kept, camp, hut.plot(), design);
            for (Hut other : camp.huts()) {
                if (other.plot() != hut.plot()) {
                    addWalls(kept, camp, other.plot(), designs.apply(other).orElse(List.of()));
                }
            }
            List<BlockSpot> before = Hut.spots(camp.centre(), hut.plot(), old);
            Predicate<BlockSpot> inPlot =
                    at -> Math.abs(at.x() - middle.x()) <= reach && Math.abs(at.z() - middle.z()) <= reach;
            // Inside the new plot first, so a claim there refuses the rebuild before anything is broken.
            List<Integer> order = IntStream.range(0, before.size())
                    .boxed()
                    .sorted(Comparator.comparing(i -> !inPlot.test(before.get(i))))
                    .toList();
            // Past this many, a block a player placed can no longer be told from the camp's own.
            boolean unsure = camp.placed().size() >= Camp.MOST_PLACED;
            int broken = 0;
            boolean waits = false;
            boolean forbidden = false;
            for (int n = 0; n < order.size() && !unsure && !waits && !forbidden; n++) {
                BlockSpot at = before.get(order.get(n));
                String block = old.get(order.get(n)).block();
                if (kept.contains(new Plant(at, block)) || camp.placed().contains(at)) {
                    continue;
                }
                Optional<String> there = ground.block(at);
                if (there.isPresent() && !there.get().equals(block)) {
                    continue;
                }
                if (there.isEmpty() || broken >= blocks) {
                    waits = true;
                    continue;
                }
                switch (ground.cut(at, block)) {
                    case TribeGround.Cut.Taken taken -> broken++;
                    case TribeGround.Cut.Gone gone -> {}
                    case TribeGround.Cut.Wait wait -> waits = true;
                    // Once begun, or outside the new plot, a claimed block just stays.
                    case TribeGround.Cut.Forbidden no -> forbidden = !hut.begun() && broken == 0 && inPlot.test(at);
                }
            }
            if (broken > 0) {
                blocks -= broken;
                Hut begun = new Hut(hut.plot(), hut.layers(), hut.paid(), hut.done(), true, hut.prefab(), hut.was());
                camp = camp.with(Map.of(wood(camp), broken * TRUNKS_PER_BLOCK))
                        .housed(replaced(camp.huts(), hut, begun), camp.lost(), camp.rest());
                hut = begun;
                if (!camps.save(camp)) {
                    return camp;
                }
            }
            if (forbidden) {
                return dropped(camp, hut, design, old);
            }
            if (waits) {
                return camp;
            }
        }
        if (changed) {
            return dropped(camp, hut, design, old);
        }
        int y = layers.get(hut.done());
        List<Piece> layer = design.stream().filter(piece -> piece.y() == y).toList();
        List<BlockSpot> spots = Hut.spots(camp.centre(), hut.plot(), layer, Hut.reach(design));
        if (spots.stream().anyMatch(trees::contains)) {
            return camp;
        }
        if (hut.paid() == hut.done()) {
            if (hut.done() == 0 && hut.was() == null) {
                Plot plot = look(camp, hut.plot(), design, trees);
                if (plot != Plot.FREE) {
                    return plot == Plot.UNREAD ? camp : dropped(camp, hut, design, old);
                }
            }
            if (!mods.mayBuild(camp, hut.done() + 1)) {
                return camp;
            }
            Optional<Camp> paid = pay(camp, hut, layer.size() * TRUNKS_PER_BLOCK);
            if (paid.isEmpty()) {
                return camp;
            }
            camp = paid.get();
            hut = camp.building().orElseThrow();
        }
        for (int i = 0; i < layer.size(); i++) {
            Piece piece = layer.get(i);
            BlockSpot at = spots.get(i);
            Optional<String> there = ground.block(at);
            if (there.isEmpty()) {
                return camp;
            }
            if (there.get().equals(piece.block())) {
                continue;
            }
            if (blocks <= 0) {
                return camp;
            }
            blocks--;
            if (!there.get().equals(AIR)) {
                if (!wild(camp, at, there.get())) {
                    return dropped(camp, hut, design, old);
                }
                List<Plant> cleared = new ArrayList<>(camp.cleared());
                Plant plant = new Plant(at, there.get());
                if (!cleared.contains(plant)) {
                    cleared.add(plant);
                    Camp next = camp.clearing(cleared);
                    if (!camps.save(next)) {
                        return camp;
                    }
                    camp = next;
                }
                switch (ground.cut(at, there.get())) {
                    case TribeGround.Cut.Taken taken -> camp = camp.with(taken.items());
                    case TribeGround.Cut.Gone gone -> {}
                    case TribeGround.Cut.Wait wait -> {
                        return camp;
                    }
                    case TribeGround.Cut.Forbidden forbidden -> {
                        return dropped(camp, hut, design, old);
                    }
                }
                if (blocks <= 0) {
                    return camp;
                }
                blocks--;
            }
            switch (ground.put(at, piece.block(), piece.rotation())) {
                case DONE -> {
                    if (!hut.begun()) {
                        Hut begun = new Hut(
                                hut.plot(), hut.layers(), hut.paid(), hut.done(), true, hut.prefab(), hut.was());
                        camp = camp.housed(replaced(camp.huts(), hut, begun), camp.lost(), camp.rest());
                        hut = begun;
                    }
                }
                case WAIT -> {
                    return camp;
                }
                case OCCUPIED, FORBIDDEN -> {
                    return dropped(camp, hut, design, old);
                }
            }
        }
        String was = hut.done() + 1 < hut.layers() ? hut.was() : null;
        Hut next = new Hut(hut.plot(), hut.layers(), hut.paid(), hut.done() + 1, true, hut.prefab(), was);
        camp = camp.housed(replaced(camp.huts(), hut, next), camp.lost(), camp.rest());
        if (!next.finished()) {
            return camp;
        }
        // What was taken from under the hut finds its spot taken, so only the rest goes back.
        return giveBack(camp);
    }

    /** Drops huts that are mostly gone. A hut not wholly loaded is left alone. */
    public Camp check(Camp camp, List<Piece> design) {
        return check(camp, hut -> Optional.of(design));
    }

    /** A hut whose design cannot be had is left alone. */
    public Camp check(Camp camp, Function<Hut, Optional<List<Piece>>> designs) {
        if (!rules.get().runs(camp) || ground.claimsUnreadable()) {
            return camp;
        }
        List<Hut> kept = new ArrayList<>(camp.huts());
        for (Hut hut : camp.huts()) {
            List<Piece> design = designs.apply(hut).orElse(null);
            if (!hut.finished() || design == null) {
                continue;
            }
            List<BlockSpot> spots = Hut.spots(camp.centre(), hut.plot(), design);
            int standing = 0;
            boolean seen = true;
            for (int i = 0; i < spots.size(); i++) {
                Optional<String> there = ground.block(spots.get(i));
                seen &= there.isPresent();
                if (there.filter(design.get(i).block()::equals).isPresent()) {
                    standing++;
                }
            }
            if (seen && standing * 2 < spots.size()) {
                kept.remove(hut);
            }
        }
        int gone = camp.huts().size() - kept.size();
        return gone == 0 ? camp : camp.housed(kept, camp.lost() + gone, camp.rest());
    }

    Camp giveBack(Camp camp) {
        if (ground.claimsUnreadable()) {
            return camp;
        }
        List<Plant> owed = new ArrayList<>(camp.cleared());
        owed.removeIf(plant -> ground.put(plant.at(), plant.block(), 0) != TribeGround.Put.WAIT);
        return owed.size() == camp.cleared().size() ? camp : camp.clearing(owed);
    }

    /**
     * Gives the plot up: what was cleared comes back, and the wood of a paid layer for the blocks not standing. A spot that
     * cannot be read counts as standing. A hut with a block placed is lost, so its replacement waits like any other.
     */
    private Camp dropped(Camp camp, Hut hut, List<Piece> design, List<Piece> old) {
        List<Integer> layers = layers(design);
        int missing = 0;
        boolean placed = hut.begun();
        if (hut.paid() > hut.done() && hut.done() < layers.size()) {
            int y = layers.get(hut.done());
            List<Piece> layer = design.stream().filter(piece -> piece.y() == y).toList();
            List<BlockSpot> spots = Hut.spots(camp.centre(), hut.plot(), layer, Hut.reach(design));
            for (int i = 0; i < layer.size(); i++) {
                Optional<String> there = ground.block(spots.get(i));
                if (there.isEmpty()) {
                    continue;
                }
                if (there.get().equals(layer.get(i).block())) {
                    placed = true;
                } else {
                    missing++;
                }
            }
        }
        List<Hut> huts = new ArrayList<>(camp.huts());
        if (hut.was() != null && !hut.begun()) {
            // Nothing of the old hut was touched, so it simply stays.
            int stood = layers(old).size();
            huts = replaced(huts, hut, new Hut(hut.plot(), stood, stood, stood, true, hut.was()));
            placed = false;
        } else {
            huts.remove(hut);
        }
        Camp next = camp.housed(huts, camp.lost() + (placed ? 1 : 0), camp.rest());
        return giveBack(missing == 0 ? next : next.with(Map.of(wood(camp), missing * TRUNKS_PER_BLOCK)));
    }

    private static String wood(Camp camp) {
        return camp.store().keySet().stream()
                .filter(TreeScan::isTrunk)
                .sorted()
                .findFirst()
                .orElse("Wood_Oak_Trunk");
    }

    private Optional<Camp> pay(Camp camp, Hut hut, int wood) {
        Map<String, Integer> taken = new java.util.HashMap<>();
        int left = wood;
        for (String item : camp.store().keySet().stream()
                .filter(TreeScan::isTrunk)
                .sorted()
                .toList()) {
            int some = Math.min(left, camp.store().get(item));
            if (some > 0) {
                taken.put(item, -some);
                left -= some;
            }
        }
        if (left > 0) {
            return Optional.empty();
        }
        Hut paid = new Hut(hut.plot(), hut.layers(), hut.paid() + 1, hut.done(), hut.begun(), hut.prefab(), hut.was());
        Camp next = camp.with(taken).housed(replaced(camp.huts(), hut, paid), camp.lost(), camp.rest());
        return camps.save(next) ? Optional.of(next) : Optional.empty();
    }

    private static int plots(Camp camp) {
        if (camp.growth().town()) {
            return Hut.TOWN_PLOTS;
        }
        return camp.growth().village() ? Hut.PLOTS : Hut.CAMP_PLOTS;
    }

    private Plot look(Camp camp, int plot, List<Piece> design, Set<BlockSpot> trees) {
        List<BlockSpot> spots = Hut.spots(camp.centre(), plot, design);
        for (int i = 0; i < spots.size(); i++) {
            BlockSpot at = spots.get(i);
            Optional<String> there = ground.block(at);
            if (there.isEmpty()) {
                return Plot.UNREAD;
            }
            // Left for the next plot, or the lowest free one would be picked and refused for ever.
            if (ground.offLimits(at)) {
                return Plot.TAKEN;
            }
            if (design.get(i).y() == 0) {
                Optional<String> soil = ground.block(new BlockSpot(at.world(), at.x(), at.y() - 1, at.z()));
                if (soil.isEmpty()) {
                    return Plot.UNREAD;
                }
                if (soil.get().contains("Tilled")) {
                    return Plot.TAKEN;
                }
            }
            if (!there.get().equals(AIR) && !trees.contains(at) && !wild(camp, at, there.get())) {
                return Plot.TAKEN;
            }
        }
        return Plot.FREE;
    }

    private static boolean wild(Camp camp, BlockSpot at, String block) {
        return camp.plants().contains(new Plant(at, block))
                && !camp.placed().contains(at)
                && camp.placed().size() < Camp.MOST_PLACED;
    }

    private static List<Integer> layers(List<Piece> design) {
        return design.stream().map(Piece::y).distinct().sorted().toList();
    }

    private static List<Hut> replaced(List<Hut> huts, Hut old, Hut next) {
        List<Hut> changed = new ArrayList<>(huts);
        changed.set(changed.indexOf(old), next);
        return changed;
    }
}
