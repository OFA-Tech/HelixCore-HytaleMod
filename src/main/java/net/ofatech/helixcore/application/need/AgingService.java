package net.ofatech.helixcore.application.need;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AgingApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;

/** The ages of players and of the items they carry. */
public final class AgingService implements AgingApi {

    private static final String SOURCE = "aging:";
    // Items are looked at this often: turning wine is not urgent, and every look walks an inventory.
    private static final int ITEMS_EVERY_SECONDS = 10;

    private final Entries<Aging> agings;
    private final Entries<Aging.OfItem> items;
    private final StateStore<Aging.State> store;
    private final PowersApi powers;
    private final PlayerFacts facts;
    private final PlayerItems inventory;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;
    // "player|aging" -> the age in days last given for, so that powers are set when a day passes and not
    // every second.
    private final Map<String, Long> given = new ConcurrentHashMap<>();
    private final Map<PlayerId, Integer> seconds = new ConcurrentHashMap<>();

    public AgingService(
            Tables tables,
            StateStore<Aging.State> store,
            PowersApi powers,
            PlayerFacts facts,
            PlayerItems inventory,
            BiConsumer<PlayerId, List<Action>> actions,
            BiConsumer<PlayerId, String> signal,
            NeedService.Warnings notices) {
        agings = new Entries<>(tables, "agings", "Ages");
        items = new Entries<>(tables, "aging-items", "Items that age");
        this.store = store;
        this.powers = powers;
        this.facts = facts;
        this.inventory = inventory;
        this.actions = actions;
        this.signal = signal;
        this.notices = notices;
    }

    @Override
    public Subscription register(String modId, int priority, Aging aging) {
        return agings.put(modId, priority, aging.id(), aging);
    }

    @Override
    public Subscription register(String modId, int priority, Aging.OfItem aging) {
        return items.put(modId, priority, aging.item().toLowerCase(java.util.Locale.ROOT), aging);
    }

    @Override
    public long age(PlayerId player, String agingId) {
        Aging aging = agings.get(agingId);
        return aging == null ? 0 : aging.age(store.load(player), facts.day(player));
    }

    @Override
    public synchronized void add(PlayerId player, String agingId, long days) {
        Aging.State state = store.load(player);
        if (agings.containsKey(agingId) && state.began(agingId)) {
            store.save(player, state.added(agingId, days));
        }
    }

    /**
     * @return what a player's ages are now, in id order: each one's name with its days and its stage
     */
    public Map<String, String> current(PlayerId player) {
        Map<String, String> found = new LinkedHashMap<>();
        Aging.State state = store.load(player);
        long today = facts.day(player);
        for (Aging aging : agings.values()) {
            if (state.began(aging.id()) && powers.trait(player, aging.id()) > 0) {
                long age = aging.age(state, today);
                int stage = aging.stageAt(age);
                found.put(
                        aging.name(),
                        age + " day(s)"
                                + (stage < 0
                                        ? ""
                                        : ", " + aging.stages().get(stage).name()));
            }
        }
        return found;
    }

    /**
     * Called every second for one online player, on their world thread: their ages go on, pass their stages
     * and give what they give, and the items they carry turn when their time has come.
     */
    public void tick(PlayerId player) {
        List<Runnable> later = new ArrayList<>();
        long today = facts.day(player);
        try (var _ = Later.hold()) {
            synchronized (this) {
                for (Aging aging : agings.values()) {
                    Later.guarded(() -> step(player, aging, today, later));
                }
            }
            // Outside the lock: an action may fire a signal that comes back here.
            later.forEach(Later::run);
            if (!items.isEmpty() && seconds.merge(player, 1, Integer::sum) % ITEMS_EVERY_SECONDS == 0) {
                Later.run(() -> inventory.age(player, items.all(), today));
            }
        }
    }

    private void step(PlayerId player, Aging aging, long today, List<Runnable> later) {
        String key = player.value() + "|" + aging.id();
        Aging.State state = store.load(player);
        if (powers.trait(player, aging.id()) <= 0) {
            if (given.remove(key) != null) {
                give(player, aging);
            }
            if (!aging.keeps() && state.began(aging.id())) {
                store.save(player, state.without(aging.id()));
            }
            return;
        }
        if (!state.began(aging.id())) {
            state = state.began(aging.id(), today);
            store.save(player, state);
        } else if (aging.playedDay().isPresent()) {
            state = state.played(aging.id(), 1);
            store.save(player, state);
        }
        long age = aging.age(state, today);
        int stage = aging.stageAt(age);
        if (stage >= 0 && stage > state.reached().getOrDefault(aging.id(), -1)) {
            store.save(player, state.reached(aging.id(), stage));
            Aging.Stage reached = aging.stages().get(stage);
            if (!reached.notice().isEmpty()) {
                Later.run(() -> notices.post(player, aging.name(), reached.notice()));
            }
            later.add(() -> signal.accept(player, "aged:" + aging.id() + ":" + reached.name()));
            if (!reached.onEnter().isEmpty()) {
                later.add(() -> actions.accept(player, reached.onEnter()));
            }
        }
        Long before = given.put(key, age);
        if (before == null || before != age) {
            give(player, aging);
        }
    }

    private void give(PlayerId player, Aging aging) {
        Later.run(() ->
                Newest.give(() -> gives(player, aging), gives -> powers.set(player, SOURCE + aging.id(), gives)));
    }

    private synchronized List<Contribution> gives(PlayerId player, Aging aging) {
        Long age = given.get(player.value() + "|" + aging.id());
        return age == null ? List.of() : aging.gives(age);
    }

    /** Drops what is kept in memory for a player who left; their ages stay saved. */
    public void forget(PlayerId player) {
        seconds.remove(player);
        given.keySet().removeIf(key -> key.startsWith(player.value() + "|"));
    }
}
