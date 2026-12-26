package net.ofatech.helixcore.application.power;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EnergiesApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.hud.BarView;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;

/**
 * Every energy abilities can cost: registered ones are kept here per player, anything else (the game's Mana) is
 * passed on to the game.
 */
public final class EnergyService implements Energy, EnergiesApi {

    private final Energy game;
    private final StateStore<Resource.State> store;
    private final BiFunction<PlayerId, String, Boolean> has;
    private final BiFunction<PlayerId, String, Boolean> denied;
    private final Clock clock;
    private final Entries<Resource> resources;
    private final Map<PlayerId, Resource.State> states = new ConcurrentHashMap<>();

    /**
     * @param game the energies the game itself keeps, such as Mana
     * @param store where players' energies are saved
     * @param has whether a player currently has a registered energy
     * @param denied whether an energy, the game's included, is taken from a player
     * @param clock tells the time for regeneration
     */
    public EnergyService(
            Tables tables,
            Energy game,
            StateStore<Resource.State> store,
            BiFunction<PlayerId, String, Boolean> has,
            BiFunction<PlayerId, String, Boolean> denied,
            Clock clock) {
        resources = new Entries<>(tables, "energies", "Energies");
        this.denied = denied;
        this.game = game;
        this.store = store;
        this.has = has;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Resource resource) {
        return resources.put(
                modId, priority, Guard.notNull(resource, "resource").id(), resource);
    }

    @Override
    public Collection<Resource> registered() {
        return List.copyOf(resources.values());
    }

    @Override
    public double available(PlayerId player, String resourceId) {
        Resource resource = resources.get(resourceId);
        if (denied.apply(player, resourceId)) {
            return 0;
        }
        if (resource == null) {
            return game.available(player, resourceId);
        }
        return has.apply(player, resourceId) ? resource.amount(state(player), clock.instant()) : 0;
    }

    /**
     * @return whether a player can pay a cost now, or will be able to once the energy has come back by itself. The
     *     game's own energies count only for what is there now: how they come back is up to the game
     */
    public boolean canPay(PlayerId player, Cost cost) {
        if (available(player, cost.resource()) >= cost.amount()) {
            return true;
        }
        Resource resource = resources.get(cost.resource());
        return resource != null
                && resource.perSecond() > 0
                && resource.max() >= cost.amount()
                && has.apply(player, cost.resource())
                && !denied.apply(player, cost.resource());
    }

    @Override
    public boolean spend(PlayerId player, String resourceId, double amount) {
        if (!resources.containsKey(resourceId)) {
            return game.spend(player, resourceId, amount);
        }
        synchronized (this) {
            if (available(player, resourceId) < amount) {
                return false;
            }
            add(player, resourceId, -amount);
            return true;
        }
    }

    @Override
    public synchronized void add(PlayerId player, String resourceId, double amount) {
        Resource resource = resources.get(resourceId);
        if (resource != null && has.apply(player, resourceId)) {
            Resource.State next = resource.changed(state(player), amount, clock.instant());
            states.put(player, next);
            store.save(player, next);
        }
    }

    /**
     * @param player the player
     * @return the registered energies the player has, as one line such as {@code Blood 12/20 | Rage 40/100};
     *     empty if they have none
     */
    public String summary(PlayerId player) {
        StringBuilder line = new StringBuilder();
        for (Resource resource : registered()) {
            if (has.apply(player, resource.id()) && !denied.apply(player, resource.id())) {
                line.append(line.isEmpty() ? "" : " | ")
                        .append(resource.name())
                        .append(' ')
                        .append((int) available(player, resource.id()))
                        .append('/')
                        .append((int) resource.max());
            }
        }
        return line.toString();
    }

    /**
     * @param player the player
     * @return one bar for each registered energy the player has, in the order they were registered
     */
    public List<BarView> bars(PlayerId player) {
        List<BarView> bars = new ArrayList<>();
        for (Resource resource : registered()) {
            if (has.apply(player, resource.id()) && !denied.apply(player, resource.id())) {
                bars.add(new BarView(resource.name(), available(player, resource.id()), resource.max()));
            }
        }
        return bars;
    }

    /** Drops what is kept in memory for a player who left. */
    public void forget(PlayerId player) {
        states.remove(player);
    }

    private Resource.State state(PlayerId player) {
        return states.computeIfAbsent(player, store::load);
    }
}
