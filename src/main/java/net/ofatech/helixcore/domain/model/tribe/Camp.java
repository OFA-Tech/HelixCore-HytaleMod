package net.ofatech.helixcore.domain.model.tribe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        List<Plant> plants) {

    public enum State {
        RUNNING,
        STOPPED,
        REMOVING
    }

    public static final int STORE_KINDS = 16;
    public static final int STORE_EACH = 1000;
    private static final Duration REMEMBERED = Duration.ofMinutes(5);

    public Camp {
        Guard.notNull(id, "id");
        Guard.notNull(kind, "kind");
        Guard.notNull(race, "race");
        Guard.notNull(centre, "centre");
        Guard.notNull(state, "state");
        members = List.copyOf(members);
        store = Map.copyOf(store);
        debts = List.copyOf(debts);
        recent = List.copyOf(recent);
        plants = List.copyOf(plants);
    }

    public static Camp founded(UUID id, String kind, String race, BlockSpot centre) {
        return new Camp(id, kind, race, centre, State.RUNNING, List.of(), Map.of(), List.of(), List.of(), List.of());
    }

    public Camp in(State next) {
        return new Camp(id, kind, race, centre, next, members, store, debts, recent, plants);
    }

    public Camp stored(Map<String, Integer> next) {
        return new Camp(id, kind, race, centre, state, members, next, debts, recent, plants);
    }

    public Camp owing(List<Felling> nextDebts, List<Felling> nextRecent) {
        return new Camp(id, kind, race, centre, state, members, store, nextDebts, nextRecent, plants);
    }

    public Camp settled(List<Member> next, List<Plant> wild) {
        return new Camp(id, kind, race, centre, state, next, store, debts, recent, wild);
    }

    public boolean storeFull() {
        return store.size() >= STORE_KINDS || store.values().stream().anyMatch(count -> count >= STORE_EACH);
    }

    /** Adds to the store, or takes from it with a negative count. What does not fit is lost. */
    public Camp with(Map<String, Integer> items) {
        Map<String, Integer> next = new HashMap<>(store);
        items.forEach((item, count) -> {
            int sum = Math.min(STORE_EACH, next.getOrDefault(item, 0) + count);
            if (sum <= 0) {
                next.remove(item);
            } else if (next.containsKey(item) || next.size() < STORE_KINDS) {
                next.put(item, sum);
            }
        });
        return stored(next);
    }

    /** Whether nothing is left to do for a camp being removed. */
    public boolean gone() {
        return state == State.REMOVING && debts.isEmpty();
    }

    /** After a restart, everything that is owed or was lately closed is checked against the world again. */
    public Camp restarted() {
        return owing(
                Stream.concat(debts.stream(), recent.stream())
                        .map(f -> new Felling(f.base(), f.sapling(), f.cells(), Duration.ZERO, true))
                        .toList(),
                List.of());
    }

    public Camp aged(Duration elapsed) {
        List<Felling> kept = new ArrayList<>();
        for (Felling f : recent) {
            Duration age = f.age().plus(elapsed);
            if (age.compareTo(REMEMBERED) < 0) {
                kept.add(new Felling(f.base(), f.sapling(), f.cells(), age, f.unsure()));
            }
        }
        return owing(debts, kept);
    }
}
