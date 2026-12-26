package net.ofatech.helixcore.application.ability;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.domain.model.ability.Discovery;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** A grimoire that writes itself in as it is used. */
class DiscoveryServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private double mage = 1;
    private double health = 1;
    private final Set<String> known = new HashSet<>(Set.of("ember"));
    private final Map<PlayerId, Discovery.State> saved = new HashMap<>();
    private final List<String> happened = new ArrayList<>();

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("trait")) {
                    note("trait");
                    return mage;
                }
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    gives.forEach(give -> known.add(((Contribution.AbilityGrant) give).abilityId()));
                }
                return null;
            });

    private List<String> held;
    private Runnable asked = () -> {};
    private Runnable saving = () -> {};

    private void note(String what) {
        if (held != null) {
            net.ofatech.helixcore.application.Locks.note(held, what);
        }
    }

    private final PlayerFacts facts = new PlayerFacts() {
        @Override
        public boolean inSunlight(PlayerId player) {
            return false;
        }

        @Override
        public double healthFraction(PlayerId player) {
            return health;
        }

        @Override
        public boolean night(PlayerId player) {
            return false;
        }
    };

    private DiscoveryService service(double roll) {
        DiscoveryService discoveries = new DiscoveryService(
                new StateStore<>() {
                    @Override
                    public Discovery.State load(PlayerId player) {
                        return saved.getOrDefault(player, Discovery.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Discovery.State state) {
                        saved.put(player, state);
                        saving.run();
                    }
                },
                powers,
                (player, ability) -> {
                    note("knows");
                    boolean has = known.contains(ability);
                    asked.run();
                    return has;
                },
                facts,
                (player, ability) -> ability.toUpperCase(),
                (player, signal) -> happened.add(signal),
                (player, title, body) -> happened.add(body),
                // Dice that always roll the same: the chance is what decides.
                new java.util.Random() {
                    @Override
                    public double nextDouble() {
                        return roll;
                    }

                    @Override
                    public int nextInt(int bound) {
                        return 0;
                    }
                });
        discoveries.register(new Discovery("grimoire", "Grimoire", List.of("ember", "ball", "wall"), 0.1, 3, 2, 2));
        return discoveries;
    }

    @Test
    void whatThePlayerHasIsAskedWithNoLockHeld() {
        held = new java.util.ArrayList<>();

        assertThat(service(0).onSignal(ANA, "ability:ember")).contains("ball");

        net.ofatech.helixcore.application.Locks.assertNone(held);
    }

    @Test
    void whoLeavesAsTheyLearnIsNotGivenPowersAfter() {
        DiscoveryService discoveries = service(0);
        saving = () -> discoveries.forget(ANA);

        assertThat(discoveries.onSignal(ANA, "ability:ember")).contains("ball");

        assertThat(known).as("nothing given; they have it when they are back").containsExactly("ember");
    }

    @Test
    void whatWasLearntWhileAskingIsNotTaughtAgain() {
        DiscoveryService discoveries = service(0);
        // Another use of the pool teaches the same player while this one is still asking what they have.
        Runnable[] meanwhile = new Runnable[1];
        meanwhile[0] = () -> {
            meanwhile[0] = null;
            saved.put(ANA, Discovery.State.EMPTY.with("ball"));
        };
        asked = () -> {
            if (meanwhile[0] != null) {
                meanwhile[0].run();
            }
        };

        assertThat(discoveries.onSignal(ANA, "ability:ember")).contains("wall");
    }

    @Test
    void usingASpellOfThePoolCanTeachAnotherAndTheOddsRiseWhenDesperateOrNew() {
        Discovery grimoire = new Discovery("g", "G", List.of("a", "b", "c"), 0.1, 3, 2, 2);
        assertThat(grimoire.chanceAt(2, 1)).isEqualTo(0.1);
        assertThat(grimoire.chanceAt(1, 1)).as("a novice").isEqualTo(0.2);
        assertThat(grimoire.chanceAt(1, 0.2))
                .as("a desperate novice")
                .isEqualTo(0.6, org.assertj.core.data.Offset.offset(1e-9));

        // A roll of 0.25: not enough for a novice at full health (0.2), enough for a desperate one (0.6).
        DiscoveryService discoveries = service(0.25);
        assertThat(discoveries.onSignal(ANA, "kill"))
                .as("not the use of an ability")
                .isEmpty();
        assertThat(discoveries.onSignal(ANA, "ability:other"))
                .as("not of the pool")
                .isEmpty();
        assertThat(discoveries.onSignal(ANA, "ability:ember"))
                .as("the dice were against it")
                .isEmpty();

        health = 0.2;
        assertThat(discoveries.onSignal(ANA, "ability:ember")).contains("ball");
        assertThat(known).contains("ball");
        assertThat(happened).containsExactly("You discovered BALL.", "discovered:ball");

        mage = 0;
        assertThat(discoveries.onSignal(ANA, "ability:ember"))
                .as("not theirs to discover")
                .isEmpty();
        mage = 1;
        assertThat(discoveries.onSignal(ANA, "ability:ember")).contains("wall");
        assertThat(discoveries.onSignal(ANA, "ability:ember"))
                .as("nothing left to find")
                .isEmpty();

        known.clear();
        service(0.25).load(ANA);
        assertThat(known).as("kept for good").containsExactlyInAnyOrder("ball", "wall");
    }
}
