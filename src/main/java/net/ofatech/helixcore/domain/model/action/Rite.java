package net.ofatech.helixcore.domain.model.action;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition;
import net.ofatech.helixcore.domain.model.world.HomeRules;

/**
 * A pattern of blocks in the world that does something when its centre is used: an alchemy circle, a witch's
 * rite, a summoning ring. The player draws it, offers what it asks, and uses the block at its centre.
 *
 * <p>Blocks are named by a word of their id, as for homes: {@code Chalk} matches {@code Deco_Chalk_White}.
 *
 * @param id unique id, such as {@code mymod:stone-pillar}
 * @param name what players see
 * @param centre a word of the id of the block at its centre, the one that is used
 * @param rings blocks that must stand around the centre at some distance
 * @param points blocks that must stand at exact places from the centre
 * @param offerings items taken from the player when it works
 * @param when what must be true of the player, such as night; empty for always
 * @param cooldown how long before the same player can work it again
 * @param actions what it does, for the player who worked it
 */
public record Rite(
        String id,
        String name,
        String centre,
        List<Ring> rings,
        List<Point> points,
        List<ItemCost> offerings,
        Optional<Condition> when,
        Duration cooldown,
        List<Action> actions) {

    /** The farthest a ring or a point can be from the centre, in blocks. */
    public static final int REACH = 6;

    /**
     * Blocks around the centre, level with it.
     *
     * @param block a word of their id
     * @param radius how far from the centre they stand, in blocks, counted to the nearest whole block
     * @param least how many of them there must be at that distance
     */
    public record Ring(String block, int radius, int least) {

        public Ring {
            Guard.notBlank(block, "block");
            if (radius < 1 || radius > REACH || least < 1) {
                throw new DomainException("A ring is 1 to " + REACH + " blocks out and needs at least one block");
            }
        }
    }

    /**
     * One block at an exact place from the centre.
     *
     * @param x blocks east of the centre
     * @param y blocks above it
     * @param z blocks south of it
     * @param block a word of its id
     */
    public record Point(int x, int y, int z, String block) {

        public Point {
            Guard.notBlank(block, "block");
            if (Math.abs(x) > REACH || Math.abs(y) > REACH || Math.abs(z) > REACH) {
                throw new DomainException("A point is at most " + REACH + " blocks from the centre");
            }
        }
    }

    /** Tells the id of the block at a place from the centre; empty for air. */
    @FunctionalInterface
    public interface Blocks {
        String at(int x, int y, int z);
    }

    public Rite {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notBlank(centre, "centre");
        rings = List.copyOf(rings);
        points = List.copyOf(points);
        offerings = List.copyOf(offerings);
        Guard.notNull(when, "when");
        Guard.notNull(cooldown, "cooldown");
        actions = List.copyOf(actions);
    }

    /**
     * @param blocks the blocks around the centre
     * @return what the pattern still lacks, each as a few words for the player; empty for one that is drawn
     */
    public List<String> missing(Blocks blocks) {
        List<String> missing = new ArrayList<>();
        for (Ring ring : rings) {
            int found = 0;
            for (int x = -ring.radius(); x <= ring.radius(); x++) {
                for (int z = -ring.radius(); z <= ring.radius(); z++) {
                    if (Math.round(Math.sqrt(x * x + z * z)) == ring.radius()
                            && HomeRules.named(blocks.at(x, 0, z), List.of(ring.block()))) {
                        found++;
                    }
                }
            }
            if (found < ring.least()) {
                missing.add((ring.least() - found) + " more " + ring.block() + " " + ring.radius() + " block(s) out");
            }
        }
        for (Point point : points) {
            if (!HomeRules.named(blocks.at(point.x(), point.y(), point.z()), List.of(point.block()))) {
                missing.add(
                        point.block() + " at " + point.x() + " " + point.y() + " " + point.z() + " from the centre");
            }
        }
        return missing;
    }
}
