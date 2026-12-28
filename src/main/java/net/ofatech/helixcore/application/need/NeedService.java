package net.ofatech.helixcore.application.need;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.need.Air;
import net.ofatech.helixcore.domain.model.need.Breath;
import net.ofatech.helixcore.domain.model.need.Need;
import net.ofatech.helixcore.domain.model.need.Rating;
import net.ofatech.helixcore.domain.model.need.Stronger;
import net.ofatech.helixcore.domain.model.need.Weakness;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Trait;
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
    private volatile Air earth = Air.EARTH;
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
    // Ticks an exposure outlasts its last call: about two seconds, and one late call does not end it.
    private static final int LASTS = 3;
    // Strength is rounded up to this many steps, so powers are only set again when the step changes.
    private static final int STEPS = 4;
    private static final String DANGER = "helixcore:danger-";

    private record Exposure(int step, int ticks) {}

    private final Entries<Stronger> stronger;
    private final Map<PlayerId, Map<String, Exposure>> exposures = new ConcurrentHashMap<>();
    // What each player carries from dangers now.
    private final Map<PlayerId, List<Contribution>> thriving = new ConcurrentHashMap<>();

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
        stronger = new Entries<>(tables, "stronger", "Stronger in dangers");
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

    /**
     * What the game's breathing check is answered: water breathing works in a fluid only, and air that does not fit
     * a body takes away a breath the game had allowed, never gives one.
     */
    public static boolean breathes(boolean allowed, boolean inFluid, boolean waterBreathing, boolean choking) {
        return inFluid && waterBreathing || allowed && !choking;
    }

    @Override
    public Subscription register(String modId, int priority, Breath breath) {
        return breaths.put(modId, priority, breath.id(), breath);
    }

    @Override
    public Subscription register(String modId, int priority, Stronger entry) {
        return stronger.put(modId, priority, entry.trait() + " " + entry.danger(), entry);
    }

    @Override
    public Optional<Rating> rating(PlayerId player, String danger) {
        Map<String, Double> traits = powers.traits(player);
        if (stronger.values().stream()
                .anyMatch(entry -> entry.danger().equals(danger) && traits.getOrDefault(entry.trait(), 0.0) > 0)) {
            return Optional.of(Rating.STRONGER);
        }
        if (traits.getOrDefault(DANGER + "immune-" + danger, 0.0) > 0) {
            return Optional.of(Rating.IMMUNE);
        }
        boolean resists = traits.getOrDefault(DANGER + "resistant-" + danger, 0.0) > 0;
        boolean weak = traits.getOrDefault(DANGER + "weak-" + danger, 0.0) > 0;
        if (resists && weak) {
            return Optional.of(Rating.NORMAL);
        }
        return resists ? Optional.of(Rating.RESISTANT) : weak ? Optional.of(Rating.WEAK) : Optional.empty();
    }

    @Override
    public void exposed(PlayerId player, String danger, double strength) {
        if (online.contains(player)) {
            int step = (int) Math.ceil(Math.max(0, Math.min(1, strength)) * STEPS);
            exposures.computeIfAbsent(player, id -> new ConcurrentHashMap<>()).put(danger, new Exposure(step, LASTS));
        }
    }

    /** Ends what dangers give, as on death or a change of world; the next tick takes the bonuses away. */
    public void endExposure(PlayerId player) {
        exposures.remove(player);
    }

    // Sets what the dangers that reach a player give them: each trait once, by its largest bonus.
    private void thrive(PlayerId player) {
        Map<String, Exposure> here = exposures.computeIfAbsent(player, id -> new ConcurrentHashMap<>());
        here.replaceAll((danger, exposure) -> new Exposure(exposure.step(), exposure.ticks() - 1));
        if (!here.isEmpty()) {
            here.values().removeIf(exposure -> exposure.ticks() <= 0);
        }
        Map<String, TraitBonus> best = new TreeMap<>();
        if (!here.isEmpty()) {
            // A bonus that makes someone stronger or rates a danger is left out: it would keep itself alive.
            Set<String> feeding =
                    stronger.values().stream().map(Stronger::trait).collect(Collectors.toSet());
            Map<String, Double> traits = powers.traits(player);
            for (Stronger entry : stronger.values()) {
                Exposure exposure = here.get(entry.danger());
                if (exposure == null || exposure.step() == 0 || traits.getOrDefault(entry.trait(), 0.0) <= 0) {
                    continue;
                }
                for (TraitBonus bonus : entry.gives()) {
                    if (feeding.contains(bonus.traitId()) || bonus.traitId().startsWith(DANGER)) {
                        continue;
                    }
                    Trait trait = powers.find(bonus.traitId())
                            .orElseGet(() -> new Trait(bonus.traitId(), Trait.Stacking.ADD, 0));
                    double value = trait.share(bonus.value(), (double) exposure.step() / STEPS)
                            .orElse(bonus.value());
                    double neutral = trait.stacking() == Trait.Stacking.MULTIPLY ? 1 : 0;
                    TraitBonus other = best.get(bonus.traitId());
                    if (other == null || Math.abs(value - neutral) > Math.abs(other.value() - neutral)) {
                        best.put(bonus.traitId(), new TraitBonus(bonus.traitId(), value));
                    }
                }
            }
        }
        List<Contribution> gives = List.copyOf(best.values());
        if (!gives.equals(thriving.getOrDefault(player, List.of()))) {
            thriving.put(player, gives);
            powers.set(player, "stronger", gives);
        }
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

    /** @param air the air of every zone nobody listed */
    public void earth(Air air) {
        earth = air;
    }

    /** Starts counting a player who joined. */
    public void load(PlayerId player) {
        online.add(player);
    }

    /** Drops what is kept for a player who left; their meters stay where they were. */
    public void forget(PlayerId player) {
        online.remove(player);
        choking.remove(player);
        exposures.remove(player);
        thriving.remove(player);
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
                found.put(
                        Refusals.said(player, weakness.nameText()),
                        exposed.contains(player.value() + "|" + weakness.id()));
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
        try (var _ = Later.hold()) {
            for (PlayerId player : online) {
                Later.guarded(() -> runner.accept(player, () -> share(player)));
            }
        }
    }

    // One failing need, weakness or condition of an addon costs the others nothing.
    private void share(PlayerId player) {
        if (!online.contains(player)) {
            // Queued before they left: running it now would bring back what forget() dropped.
            return;
        }
        try (var _ = Later.hold()) {
            Set<String> has = powers.energies(player);
            for (Need need : needs.values()) {
                Later.guarded(() -> step(player, need, has.contains(need.energy())));
            }
            Later.guarded(() -> breathe(player));
            for (Weakness weakness : weaknesses.values()) {
                Later.guarded(() -> expose(player, weakness));
            }
            Later.guarded(() -> thrive(player));
        }
    }

    private void expose(PlayerId player, Weakness weakness) {
        String key = player.value() + "|" + weakness.id();
        String source = "weakness:" + weakness.id();
        if (powers.trait(player, weakness.id()) > 0 && weakness.when().holds(player, facts)) {
            if (exposed.add(key)) {
                powers.set(player, source, weakness.carries());
                if (!weakness.warning().isEmpty()) {
                    warnings.post(
                            player,
                            Refusals.said(player, weakness.nameText()),
                            Refusals.said(player, weakness.warningText()));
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
        Air air = zoneAir.getOrDefault(facts.zone(player), earth);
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
