package net.ofatech.helixcore.domain.model.group;

import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A tie between two players that deepens with age: a friendship, a blood oath, a marriage, a master and an
 * apprentice. Both agree to it, either can break it, and as it grows older it passes stages that give both of
 * them something while they are near each other.
 *
 * @param kind the id of its {@link Kind}
 * @param first one of the two
 * @param second the other
 * @param since the second (since 1970) it was made
 * @param reached the last stage it entered, so that reaching a stage is told once; -1 for none yet
 */
public record Bond(String kind, UUID first, UUID second, long since, int reached) {

    /**
     * A kind of bond.
     *
     * @param id unique id, such as {@code mymod:friendship}
     * @param name what players see
     * @param most how many bonds of this kind one player can have
     * @param radius how near the two must be for the bond to give anything, in blocks; zero for anywhere, as
     *     long as both are in the game
     * @param stages what it gives at each age, youngest first
     */
    public record Kind(String id, String name, int most, double radius, List<Stage> stages) {

        public Kind {
            Guard.notBlank(id, "id");
            Guard.notBlank(name, "name");
            stages = List.copyOf(stages);
            if (most < 1) {
                throw new DomainException("A player can have at least one bond of the kind " + id);
            }
        }

        /**
         * @return which stage a bond of that age is in, by its place in the list; -1 while it is younger than
         *     the first
         */
        public int stageAt(long days) {
            int found = -1;
            for (int index = 0; index < stages.size(); index++) {
                if (days >= stages.get(index).after()) {
                    found = index;
                }
            }
            return found;
        }
    }

    /**
     * What a bond is from some age on.
     *
     * @param name what players see, such as {@code Sworn}
     * @param after the age in days it begins at, in days of the clock on the wall
     * @param notice what both are told on reaching it; empty for nothing
     * @param gives what each of the two carries while the other is near
     */
    public record Stage(String name, long after, String notice, List<Contribution> gives) {

        public Stage {
            Guard.notBlank(name, "name");
            Guard.notNull(notice, "notice");
            gives = List.copyOf(gives);
        }
    }

    public boolean of(UUID player) {
        return first.equals(player) || second.equals(player);
    }

    public boolean between(UUID a, UUID b) {
        return (first.equals(a) && second.equals(b)) || (first.equals(b) && second.equals(a));
    }

    public UUID other(UUID player) {
        return first.equals(player) ? second : first;
    }

    /**
     * @param now the second (since 1970) now
     * @return how many whole days old the bond is
     */
    public long ageDays(long now) {
        return Math.max(0, (now - since) / 86_400);
    }

    public Bond reaching(int stage) {
        return new Bond(kind, first, second, since, stage);
    }

    /**
     * @return this bond made earlier or later by a number of days
     */
    public Bond aged(long days) {
        return new Bond(kind, first, second, since - days * 86_400, reached);
    }
}
