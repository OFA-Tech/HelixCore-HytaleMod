package net.ofatech.helixcore.domain.model.tribe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * One tribe's camp.
 *
 * @param store item ids and how many of each
 * @param debts trees it still owes the land for, the one being worked first
 * @param recent trees closed a short while ago, looked at again after a restart
 * @param plants wild plants of its plots, written down while the land was new; none for a camp an admin made
 * @param huts its huts, at most one of them unfinished
 * @param cleared what was taken off a plot for the unfinished hut, to go back if that hut is not built
 * @param placed where a player was seen placing something; over {@link #MOST_PLACED} no plant is cleared any more
 * @param lost huts dropped for being mostly gone and not yet replaced
 * @param rest running time left before another lost hut may be replaced
 * @param work what it has done and saved up over its running time
 * @param growth its stage, its wait for the next member and its food bushes
 * @param tie the group that befriended it; {@code null} for none
 */
public record Camp(
        UUID id,
        String kind,
        String race,
        BlockSpot centre,
        State state,
        List<Member> members,
        Map<String, Integer> store,
        List<Felling> debts,
        List<Felling> recent,
        List<Plant> plants,
        List<Hut> huts,
        List<Plant> cleared,
        List<BlockSpot> placed,
        int lost,
        Duration rest,
        Work work,
        Growth growth,
        Tie tie) {

    /**
     * @param group the group's id
     * @param by the player who paid for it
     * @param since epoch milliseconds
     */
    public record Tie(String group, UUID by, long since) {

        public Tie {
            Guard.notNull(group, "group");
            Guard.notNull(by, "by");
        }
    }

    public enum State {
        FOUNDING,
        RUNNING,
        STOPPED,
        REMOVING
    }

    /**
     * @param sinceRound running time since the last rank round
     * @param banked work time saved while its land was not loaded
     * @param trees bases of trees noted while the land was loaded
     */
    public record Work(Duration sinceRound, Duration banked, List<BlockSpot> trees) {

        public static final Work NONE = new Work(Duration.ZERO, Duration.ZERO, List.of());

        public Work {
            Guard.notNull(sinceRound, "sinceRound");
            Guard.notNull(banked, "banked");
            trees = List.copyOf(trees);
        }
    }

    /** The kind of a village of the game's own; no mod may register it, so nobody tends one. */
    public static final String VILLAGE = "helixcore:village";

    public static final int STORE_KINDS = 16;
    public static final int STORE_EACH = 1000;
    public static final int MOST_PLACED = 500;
    private static final Duration REMEMBERED = Duration.ofMinutes(5);

    public Camp {
        Guard.notNull(id, "id");
        Guard.notNull(kind, "kind");
        Guard.notNull(race, "race");
        Guard.notNull(centre, "centre");
        Guard.notNull(state, "state");
        Guard.notNull(rest, "rest");
        members = List.copyOf(members);
        store = Map.copyOf(store);
        debts = List.copyOf(debts);
        recent = List.copyOf(recent);
        plants = List.copyOf(plants);
        huts = List.copyOf(huts);
        cleared = List.copyOf(cleared);
        placed = List.copyOf(placed);
        Guard.notNull(work, "work");
        // Camps saved before camps grew have none.
        growth = growth == null ? Growth.NONE : growth;
    }

    public Camp(
            UUID id,
            String kind,
            String race,
            BlockSpot centre,
            State state,
            List<Member> members,
            Map<String, Integer> store,
            List<Felling> debts,
            List<Felling> recent,
            List<Plant> plants,
            List<Hut> huts,
            List<Plant> cleared,
            List<BlockSpot> placed,
            int lost,
            Duration rest,
            Work work) {
        this(
                id,
                kind,
                race,
                centre,
                state,
                members,
                store,
                debts,
                recent,
                plants,
                huts,
                cleared,
                placed,
                lost,
                rest,
                work,
                Growth.NONE);
    }

    public Camp(
            UUID id,
            String kind,
            String race,
            BlockSpot centre,
            State state,
            List<Member> members,
            Map<String, Integer> store,
            List<Felling> debts,
            List<Felling> recent,
            List<Plant> plants,
            List<Hut> huts,
            List<Plant> cleared,
            List<BlockSpot> placed,
            int lost,
            Duration rest,
            Work work,
            Growth growth) {
        this(
                id, kind, race, centre, state, members, store, debts, recent, plants, huts, cleared, placed, lost, rest,
                work, growth, null);
    }

    public static Camp founded(UUID id, String kind, String race, BlockSpot centre) {
        return new Camp(
                id,
                kind,
                race,
                centre,
                State.RUNNING,
                List.of(),
                Map.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                0,
                Duration.ZERO,
                Work.NONE);
    }

    public Camp in(State next) {
        return new Camp(
                id, kind, race, centre, next, members, store, debts, recent, plants, huts, cleared, placed, lost, rest,
                work, growth, tie);
    }

    public Camp stored(Map<String, Integer> next) {
        return new Camp(
                id, kind, race, centre, state, members, next, debts, recent, plants, huts, cleared, placed, lost, rest,
                work, growth, tie);
    }

    public Camp owing(List<Felling> nextDebts, List<Felling> nextRecent) {
        return new Camp(
                id,
                kind,
                race,
                centre,
                state,
                members,
                store,
                nextDebts,
                nextRecent,
                plants,
                huts,
                cleared,
                placed,
                lost,
                rest,
                work,
                growth,
                tie);
    }

    public Camp settled(List<Member> next, List<Plant> wild) {
        return new Camp(
                id, kind, race, centre, state, next, store, debts, recent, wild, huts, cleared, placed, lost, rest,
                work, growth, tie);
    }

    public Camp housed(List<Hut> next, int nextLost, Duration nextRest) {
        return new Camp(
                id, kind, race, centre, state, members, store, debts, recent, plants, next, cleared, placed, nextLost,
                nextRest, work, growth, tie);
    }

    public Camp clearing(List<Plant> next) {
        return new Camp(
                id, kind, race, centre, state, members, store, debts, recent, plants, huts, next, placed, lost, rest,
                work, growth, tie);
    }

    /** A player placed something there. */
    public Camp noted(BlockSpot at) {
        if (placed.size() >= MOST_PLACED || placed.contains(at)) {
            return this;
        }
        List<BlockSpot> next = new ArrayList<>(placed);
        next.add(at);
        return new Camp(
                id, kind, race, centre, state, members, store, debts, recent, plants, huts, cleared, next, lost, rest,
                work, growth, tie);
    }

    public Camp working(Work next) {
        return new Camp(
                id, kind, race, centre, state, members, store, debts, recent, plants, huts, cleared, placed, lost, rest,
                next, growth, tie);
    }

    public Camp grown(Growth next) {
        return new Camp(
                id, kind, race, centre, state, members, store, debts, recent, plants, huts, cleared, placed, lost, rest,
                work, next, tie);
    }

    public Camp tied(Tie next) {
        return new Camp(
                id, kind, race, centre, state, members, store, debts, recent, plants, huts, cleared, placed, lost, rest,
                work, growth, next);
    }

    public boolean village() {
        return VILLAGE.equals(kind);
    }

    public Optional<Hut> building() {
        return huts.stream().filter(hut -> !hut.finished()).findFirst();
    }

    /** Only trunks stop the felling: the camp spends nothing else, so anything else would stop it for good. */
    public boolean woodFull() {
        return store.entrySet().stream().anyMatch(e -> TreeScan.isTrunk(e.getKey()) && e.getValue() >= STORE_EACH);
    }

    /**
     * Adds to the store, or takes from it with a negative count. What does not fit is lost; a new kind of trunk pushes out
     * the smallest thing that is not wood.
     */
    public Camp with(Map<String, Integer> items) {
        Map<String, Integer> next = new HashMap<>(store);
        items.forEach((item, count) -> {
            int sum = Math.min(STORE_EACH, next.getOrDefault(item, 0) + count);
            if (sum <= 0) {
                next.remove(item);
            } else if (next.containsKey(item) || next.size() < STORE_KINDS) {
                next.put(item, sum);
            } else if (TreeScan.isTrunk(item) || Bush.isFood(item)) {
                next.entrySet().stream()
                        .filter(e -> !TreeScan.isTrunk(e.getKey()) && !Bush.isFood(e.getKey()))
                        .min(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                        .map(Map.Entry::getKey)
                        .ifPresent(out -> {
                            next.remove(out);
                            next.put(item, sum);
                        });
            }
        });
        return stored(next);
    }

    /** Whether nothing is left to do for a camp being removed. */
    public boolean gone() {
        return state == State.REMOVING && debts.isEmpty() && recent.isEmpty() && cleared.isEmpty();
    }

    /** After a restart, everything that is owed or was lately closed is checked against the world again. */
    public Camp restarted() {
        return owing(
                Stream.concat(debts.stream(), recent.stream().map(Camp::counted))
                        .map(f -> new Felling(
                                f.base(),
                                // A closed tree a hut paid for is not planted again: the cleared list owes that.
                                f.forHut() && f.counted() ? null : f.sapling(),
                                f.cells(),
                                Duration.ZERO,
                                true,
                                f.forHut(),
                                f.counted()))
                        .toList(),
                List.of());
    }

    private static Felling counted(Felling f) {
        return new Felling(f.base(), f.sapling(), f.cells(), f.age(), f.unsure(), f.forHut(), true);
    }

    public Camp aged(Duration elapsed) {
        List<Felling> kept = new ArrayList<>();
        for (Felling f : recent) {
            Duration age = f.age().plus(elapsed);
            if (age.compareTo(REMEMBERED) < 0) {
                kept.add(new Felling(f.base(), f.sapling(), f.cells(), age, f.unsure(), f.forHut(), f.counted()));
            }
        }
        Duration left = rest.minus(elapsed);
        return owing(debts, kept).housed(huts, lost, left.isNegative() ? Duration.ZERO : left);
    }
}
