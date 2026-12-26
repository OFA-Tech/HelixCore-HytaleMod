package net.ofatech.helixcore.application.ability;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Departures;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.domain.model.ability.Discovery;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.StateStore;

/** The abilities players come to know by fighting. */
public final class DiscoveryService {

    private static final String SOURCE = "discovered";
    private static final String USED = "ability:";

    private final Map<String, Discovery> discoveries = new ConcurrentHashMap<>();
    private final StateStore<Discovery.State> store;
    private final PowersApi powers;
    private final Departures departures = new Departures();
    private final BiPredicate<PlayerId, String> knows;
    private final PlayerFacts facts;
    private final java.util.function.BiFunction<PlayerId, String, String> names;
    private final BiConsumer<PlayerId, String> signal;
    private final NeedService.Warnings notices;
    private final RandomGenerator random;

    /**
     * @param store keeps what each player has discovered
     * @param powers gives them what they discovered, and tells whose a discovery is
     * @param knows whether a player has an ability now, from any source
     * @param facts the player's health
     * @param names the name of an ability, to tell the player
     * @param signal fires {@code discovered:<ability id>}
     * @param notices tells the player
     * @param random the dice
     */
    public DiscoveryService(
            StateStore<Discovery.State> store,
            PowersApi powers,
            BiPredicate<PlayerId, String> knows,
            PlayerFacts facts,
            java.util.function.BiFunction<PlayerId, String, String> names,
            BiConsumer<PlayerId, String> signal,
            NeedService.Warnings notices,
            RandomGenerator random) {
        this.store = store;
        this.powers = powers;
        this.knows = knows;
        this.facts = facts;
        this.names = names;
        this.signal = signal;
        this.notices = notices;
        this.random = random;
    }

    public void register(Discovery discovery) {
        discoveries.put(discovery.id(), discovery);
    }

    /** Gives a player who joined what they discovered before. */
    public void load(PlayerId player) {
        give(player);
    }

    /**
     * Called for every signal fired: the use of an ability of a pool may teach the player another of it.
     *
     * @return the ability they learnt, if this use taught them one
     */
    public Optional<String> onSignal(PlayerId player, String name) {
        if (!name.startsWith(USED)
                || discoveries.values().stream()
                        .noneMatch(discovery -> discovery.pool().contains(name.substring(USED.length())))) {
            return Optional.empty();
        }
        var here = departures.stillHere(player);
        // Asked before the lock: the player's world answers, and what they have takes other locks.
        double health = facts.healthFraction(player);
        String used = name.substring(USED.length());
        List<Discovery> theirs = new ArrayList<>();
        Set<String> has = new HashSet<>();
        for (Discovery discovery : new TreeMap<>(discoveries).values()) {
            if (discovery.pool().contains(used) && powers.trait(player, discovery.id()) > 0) {
                theirs.add(discovery);
                discovery.pool().stream()
                        .filter(abilityId -> knows.test(player, abilityId))
                        .forEach(has::add);
            }
        }
        List<Runnable> after = new ArrayList<>();
        Optional<String> learnt;
        synchronized (this) {
            // Read again: another use may have taught them something meanwhile.
            has.addAll(store.load(player).learnt());
            learnt = learn(player, theirs, has, health, after, here);
        }
        after.forEach(Runnable::run);
        return learnt;
    }

    private Optional<String> learn(
            PlayerId player,
            List<Discovery> theirs,
            Set<String> has,
            double health,
            List<Runnable> after,
            java.util.function.BooleanSupplier here) {
        for (Discovery discovery : theirs) {
            List<String> unknown = new ArrayList<>();
            for (String abilityId : discovery.pool()) {
                if (!has.contains(abilityId)) {
                    unknown.add(abilityId);
                }
            }
            if (unknown.isEmpty()) {
                continue;
            }
            int known = discovery.pool().size() - unknown.size();
            if (random.nextDouble() >= discovery.chanceAt(known, health)) {
                continue;
            }
            String learnt = unknown.get(random.nextInt(unknown.size()));
            Discovery.State next = store.load(player).with(learnt);
            store.save(player, next);
            after.add(() -> {
                give(player, here);
                notices.post(
                        player,
                        discovery.name(),
                        Refusals.said(
                                player,
                                Text.key("helixcore.answer.discovered", "You discovered {name}.")
                                        .with("name", names.apply(player, learnt))));
                signal.accept(player, "discovered:" + learnt);
            });
            return Optional.of(learnt);
        }
        return Optional.empty();
    }

    /** Stops what is still being given to a player who left. */
    public void forget(PlayerId player) {
        departures.left(player);
    }

    private void give(PlayerId player) {
        give(player, departures.stillHere(player));
    }

    private void give(PlayerId player, java.util.function.BooleanSupplier here) {
        Newest.give(
                () -> here.getAsBoolean() ? store.load(player) : null,
                state -> {
                    List<Contribution> grants = new ArrayList<>();
                    for (String abilityId : new java.util.TreeSet<>(state.learnt())) {
                        grants.add(new Contribution.AbilityGrant(abilityId));
                    }
                    powers.set(player, SOURCE, grants);
                },
                Discovery.State.EMPTY);
    }
}
