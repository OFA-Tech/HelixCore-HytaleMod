package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Plant;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.TribeGround;

/**
 * Cuts a camp's trees and puts back what is owed. The debt is saved before the first block; a camp saved later or
 * earlier than the world never gets wood twice.
 */
public final class Lumber {

    private final CampRule mods;

    private final CampStore camps;
    private final TribeGround ground;

    private final Supplier<TribeRules> rules;

    public Lumber(CampStore camps, TribeGround ground, Supplier<TribeRules> rules) {
        this(camps, ground, rules, new CampRule() {});
    }

    public Lumber(CampStore camps, TribeGround ground, Supplier<TribeRules> rules, CampRule mods) {
        this.mods = mods;
        this.camps = camps;
        this.ground = ground;
        this.rules = rules;
    }

    /** Starts on a tree the tree rules passed. Empty if the camp may not, or the debt could not be saved. */
    public Optional<Camp> fell(Camp camp, BlockSpot base, String sapling, List<Felling.Cell> cells, boolean forHut) {
        if (!rules.get().runs(camp)
                || ground.claimsUnreadable()
                || !camp.debts().isEmpty()
                || camp.woodFull() && !forHut
                || !mods.mayFell(camp, base)) {
            return Optional.empty();
        }
        Camp next = camp.owing(List.of(new Felling(base, sapling, cells, Duration.ZERO, false, forHut)), camp.recent());
        return camps.save(next) ? Optional.of(next) : Optional.empty();
    }

    /** Starts on a ripe bush, paid back like a tree: what it gives goes to the store and the bush goes back unripe. */
    public Optional<Camp> pick(Camp camp, BlockSpot at, Bush bush) {
        if (!rules.get().runs(camp)
                || ground.claimsUnreadable()
                || !camp.debts().isEmpty()
                || !mods.mayFell(camp, at)) {
            return Optional.empty();
        }
        Felling felling =
                new Felling(at, bush.block(), List.of(Felling.Cell.of(at, bush.ripe())), Duration.ZERO, false, false);
        Camp next = camp.owing(List.of(felling), camp.recent());
        return camps.save(next) ? Optional.of(next) : Optional.empty();
    }

    /**
     * Goes on with the first debt, whatever the camp's state: a tree started is finished.
     *
     * @param blocks how many blocks it may cut
     */
    public Camp work(Camp camp, int blocks) {
        if (camp.debts().isEmpty() || ground.claimsUnreadable()) {
            return camp;
        }
        Felling felling = camp.debts().getFirst();
        List<Felling.Cell> cells = new ArrayList<>(felling.cells());
        if (felling.unsure()) {
            // Cells the camp took that are standing again go back on the list, and their wood out of the store.
            for (int i = 0; i < cells.size(); i++) {
                Felling.Cell cell = cells.get(i);
                if (!cell.done()) {
                    continue;
                }
                Optional<String> seen = ground.block(cell.at());
                if (seen.isEmpty()) {
                    return camp;
                }
                if (seen.get().equals(cell.block())) {
                    camp = camp.with(cell.got().entrySet().stream()
                            .collect(Collectors.toMap(Map.Entry::getKey, e -> -e.getValue())));
                    cells.set(i, Felling.Cell.of(cell.at(), cell.block()));
                }
            }
        }
        for (int i = 0; i < cells.size(); i++) {
            Felling.Cell cell = cells.get(i);
            if (cell.done()) {
                continue;
            }
            if (blocks <= 0) {
                return open(camp, felling, cells);
            }
            Map<String, Integer> got = Map.of();
            switch (ground.cut(cell.at(), cell.block())) {
                case TribeGround.Cut.Taken taken -> {
                    got = taken.items();
                    camp = camp.with(got);
                    blocks--;
                }
                case TribeGround.Cut.Gone gone -> {}
                case TribeGround.Cut.Wait wait -> {
                    return open(camp, felling, cells);
                }
                case TribeGround.Cut.Forbidden forbidden -> {
                    // The tree stays as it is, and nothing goes back.
                    cells.removeIf(left -> !left.done());
                    return closed(
                            camp,
                            new Felling(
                                    felling.base(),
                                    null,
                                    cells,
                                    Duration.ZERO,
                                    false,
                                    felling.forHut(),
                                    felling.counted()));
                }
            }
            cells.set(i, new Felling.Cell(cell.at(), cell.block(), got, true));
        }
        if (felling.sapling() != null) {
            if (felling.forHut() && rules.get().runs(camp) && camp.building().isPresent()) {
                // The hut pays for this tree; the sapling goes back only if the hut is not built.
                List<Plant> cleared = new ArrayList<>(camp.cleared());
                Plant owed = new Plant(felling.base(), felling.sapling());
                if (!cleared.contains(owed)) {
                    cleared.add(owed);
                }
                camp = camp.clearing(cleared);
            } else if (ground.put(felling.base(), felling.sapling(), 0) == TribeGround.Put.WAIT) {
                return open(camp, felling, cells);
            }
            if (felling.forHut()) {
                // The camp's own sapling stands on its plot, so it may be cleared and owed again like a wild plant.
                camp = camp.settled(camp.members(), withPlant(camp.plants(), felling.base(), felling.sapling()));
            }
        }
        return closed(
                camp,
                new Felling(
                        felling.base(),
                        felling.sapling(),
                        cells,
                        Duration.ZERO,
                        false,
                        felling.forHut(),
                        felling.counted()));
    }

    private static List<Plant> withPlant(List<Plant> plants, BlockSpot at, String block) {
        Plant plant = new Plant(at, block);
        if (plants.contains(plant)) {
            return plants;
        }
        List<Plant> next = new ArrayList<>(plants);
        next.add(plant);
        return next;
    }

    private static Camp open(Camp camp, Felling felling, List<Felling.Cell> cells) {
        List<Felling> debts = new ArrayList<>(camp.debts());
        debts.set(
                0,
                new Felling(
                        felling.base(),
                        felling.sapling(),
                        cells,
                        Duration.ZERO,
                        false,
                        felling.forHut(),
                        felling.counted()));
        return camp.owing(debts, camp.recent());
    }

    private static Camp closed(Camp camp, Felling felling) {
        List<Felling> recent = new ArrayList<>(camp.recent());
        recent.add(felling);
        return camp.owing(camp.debts().subList(1, camp.debts().size()), recent);
    }
}
