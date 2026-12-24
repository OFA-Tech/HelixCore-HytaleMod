package net.ofatech.helixcore.application.need;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.need.Air;
import net.ofatech.helixcore.domain.model.need.Breath;
import net.ofatech.helixcore.domain.model.need.Need;
import net.ofatech.helixcore.domain.model.need.Weakness;
import net.ofatech.helixcore.domain.ports.PlayerFacts;

/**
 * Drains and refills the needs of the players who are online, once a second, makes an empty one hurt, and knows
 * who stands in air they cannot breathe. It keeps nothing of its own on disk: a meter is an energy, which the
 * energies save, and breath is the game's.
 */
public final class NeedService implements NeedsApi {

    /** Tells a player something once, such as that they are starving. */
    @FunctionalInterface
    public interface Warnings {

        void post(PlayerId player, String title, String body);
    }

    private final EnergyService energies;
    private final PowersApi powers;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final Warnings warnings;
    private final Entries<Need> needs;
    private final Map<Integer, Air> zoneAir = new ConcurrentHashMap<>();
    private final Set<PlayerId> online = ConcurrentHashMap.newKeySet();
    // "player|energy" of every meter that is empty now, so the warning and the penalties are given once.
    private final Set<String> empty = ConcurrentHashMap.newKeySet();
    private final Entries<Breath> breaths;
    // Who stands in air their body cannot breathe; the game's breathing check reads it many times a second.
    private final Set<PlayerId> choking = ConcurrentHashMap.newKeySet();
    private final Entries<Weakness> weaknesses;
    // "player|weakness" of everyone exposed now, so the warning and what is carried are given once.
    private final Set<String> exposed = ConcurrentHashMap.newKeySet();
    private final PlayerFacts facts;

    /**
     * @param energies the meters
     * @param powers tells which energies a player has, and carries the penalties
     * @param facts what the game knows about where a player stands
     * @param actions runs what happens while a meter is empty
     * @param warnings tells the player when a meter runs out
     */
    public NeedService(
            Tables tables,
            EnergyService energies,
            PowersApi powers,
            PlayerFacts facts,
            BiConsumer<PlayerId, List<Action>> actions,
            Warnings warnings) {
        needs = new Entries<>(tables, "needs", "Needs");
        breaths = new Entries<>(tables, "breaths", "Breathing");
        weaknesses = new Entries<>(tables, "weaknesses", "Weaknesses");
        this.energies = energies;
        this.powers = powers;
        this.actions = actions;
        this.warnings = warnings;
        this.facts = facts;
    }

    @Override
    public Subscription register(String modId, int priority, Need need) {
        return needs.put(modId, priority, need.energy(), need);
    }

    @Override
    public Subscription register(String modId, int priority, Weakness weakness) {
        return weaknesses.put(modId, priority, weakness.id(), weakness);
    }

    @Override
    public Subscription register(String modId, int priority, Breath breath) {
        return breaths.put(modId, priority, breath.id(), breath);
    }

    /**
     * @return whether the air where the player stood at the last tick does not fit their body
     */
    public boolean choking(PlayerId player) {
        return choking.contains(player);
    }

    @Override
    public void air(int zone, Air air) {
        zoneAir.put(zone, air);
    }

    /** Starts counting a player who joined. */
    public void load(PlayerId player) {
        online.add(player);
    }

    /** Drops what is kept for a player who left; their meters stay where they were. */
    public void forget(PlayerId player) {
        online.remove(player);
        choking.remove(player);
        empty.removeIf(key -> key.startsWith(player.value() + "|"));
        exposed.removeIf(key -> key.startsWith(player.value() + "|"));
    }

    /**
     * @return the weaknesses the player has, by name, each with whether they are exposed to it now
     */
    public Map<String, Boolean> weaknessesOf(PlayerId player) {
        Map<String, Boolean> found = new java.util.TreeMap<>();
        for (Weakness weakness : weaknesses.values()) {
            if (powers.trait(player, weakness.id()) > 0) {
                found.put(weakness.name(), exposed.contains(player.value() + "|" + weakness.id()));
            }
        }
        return found;
    }

    /** Called every second. */
    public void tick() {
        tick((player, work) -> work.run());
    }

    /**
     * Called every second.
     *
     * @param runner runs one player's share of the work; the game gives it that player's world thread, where
     *     asking where they stand costs no wait
     */
    public void tick(java.util.function.BiConsumer<PlayerId, Runnable> runner) {
        for (PlayerId player : online) {
            runner.accept(player, () -> {
                if (!online.contains(player)) {
                    // Queued before they left: running it now would bring back what forget() dropped.
                    return;
                }
                Set<String> has = powers.energies(player);
                for (Need need : needs.values()) {
                    step(player, need, has.contains(need.energy()));
                }
                breathe(player);
                for (Weakness weakness : weaknesses.values()) {
                    expose(player, weakness);
                }
            });
        }
    }

    private void expose(PlayerId player, Weakness weakness) {
        String key = player.value() + "|" + weakness.id();
        String source = "weakness:" + weakness.id();
        if (powers.trait(player, weakness.id()) > 0 && weakness.when().holds(player, facts)) {
            if (exposed.add(key)) {
                powers.set(player, source, weakness.carries());
                if (!weakness.warning().isEmpty()) {
                    warnings.post(player, weakness.name(), weakness.warning());
                }
            }
            if (!weakness.whileExposed().isEmpty()) {
                actions.accept(player, weakness.whileExposed());
            }
        } else if (exposed.remove(key)) {
            powers.set(player, source, List.of());
        }
    }

    private void breathe(PlayerId player) {
        if (breaths.isEmpty()) {
            return;
        }
        Air air = zoneAir.getOrDefault(facts.zone(player), Air.EARTH);
        Breath failed = breaths.values().stream()
                .filter(breath -> powers.trait(player, breath.id()) > 0 && !breath.fits(air))
                .findFirst()
                .orElse(null);
        if (failed == null) {
            choking.remove(player);
        } else if (choking.add(player) && !failed.warning().isEmpty()) {
            warnings.post(player, "Air", failed.warning());
        }
    }

    private void step(PlayerId player, Need need, boolean has) {
        String key = player.value() + "|" + need.energy();
        String source = "need:" + need.energy();
        if (has) {
            boolean met = need.met().holds(player, facts);
            energies.add(player, need.energy(), met ? need.refillPerSecond() : -need.drainPerSecond());
        }
        if (has && energies.available(player, need.energy()) <= 0) {
            if (empty.add(key)) {
                powers.set(player, source, need.penalties());
                if (!need.warning().isEmpty()) {
                    warnings.post(player, name(need), need.warning());
                }
            }
            if (!need.whileEmpty().isEmpty()) {
                actions.accept(player, need.whileEmpty());
            }
        } else if (empty.remove(key)) {
            // Filled again, or the race changed and the body no longer has the need.
            powers.set(player, source, List.of());
        }
    }

    private String name(Need need) {
        return energies.registered().stream()
                .filter(resource -> resource.id().equals(need.energy()))
                .map(resource -> resource.name())
                .findFirst()
                .orElse(need.energy());
    }
}
