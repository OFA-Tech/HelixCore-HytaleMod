package net.ofatech.helixcore.application.ability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.api.kit.FlightAbility;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.Test;

class FlightPowersTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final String FLIGHT = "helixcore:flight";
    private static final Form HAWK = Form.of("demo:hawk", "Hawk", List.of(new Contribution.TraitBonus(FLIGHT, 1)));
    private static final Form WOLF = Form.of("demo:wolf", "Wolf", List.of());

    private boolean flying;
    private double trait;
    private boolean pays = true;
    private final AbilityService abilities = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return PlayerAbilities.EMPTY;
                }

                @Override
                public void save(PlayerId player, PlayerAbilities state) {}
            },
            new Energy() {
                @Override
                public double available(PlayerId player, String resource) {
                    return 1000;
                }

                @Override
                public boolean spend(PlayerId player, String resource, double amount) {
                    return true;
                }
            },
            Clock.systemUTC());
    private final FlightPowers powers = new FlightPowers(
            player -> flying,
            player -> trait,
            abilities,
            (player, cost) -> pays,
            id -> List.of(HAWK, WOLF).stream()
                    .filter(form -> form.id().equals(id))
                    .findFirst(),
            FLIGHT);

    // Neither is ever called: the tests only ask what an ability would do.
    private static final MovementApi NO_MOVEMENT = never(MovementApi.class);
    private static final ActionsApi NO_ACTIONS = never(ActionsApi.class);

    private static <T> T never(Class<T> api) {
        return api.cast(Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[] {api}, (proxy, method, args) -> {
            throw new UnsupportedOperationException(method.getName());
        }));
    }

    private static class Wings extends FlightAbility {

        Wings() {
            super("demo:wings", NO_MOVEMENT, new MovementApi.Flight(1, false, 0, 0, ""));
        }

        @Override
        public Optional<Cost> cost() {
            return Optional.of(new Cost("chi", 5));
        }

        @Override
        public Duration cooldown(AbilityInstance instance) {
            return Duration.ofMinutes(1);
        }

        @Override
        public void onUse(PlayerId player, AbilityUse use) {}
    }

    private void give(Ability ability) {
        abilities.register(ability);
        abilities.grant(ANA, ability.id());
    }

    private void script(Action... actions) {
        give(new ScriptedAbility(
                NO_ACTIONS, new ScriptedAbility.Spec("demo:script", Activation.PRESS).onUse(List.of(actions))));
    }

    private static Action bonus(double value) {
        return new Action.Bonus(FLIGHT, value, Duration.ofSeconds(20));
    }

    @Test
    void nobodyFliesByDefault() {
        assertThat(powers.canFly(ANA)).isFalse();
        give(new Ability("demo:jab", Activation.PRESS) {});
        assertThat(powers.canFly(ANA)).isFalse();
    }

    @Test
    void whoIsFlyingOrHasTheTraitCanFly() {
        flying = true;
        assertThat(powers.canFly(ANA)).isTrue();
        flying = false;
        trait = 1;
        assertThat(powers.canFly(ANA)).isTrue();
    }

    @Test
    void aFlightAbilityCountsBeforeItIsUsed() {
        abilities.register(new Wings());
        assertThat(powers.canFly(ANA)).as("not theirs").isFalse();
        abilities.grant(ANA, "demo:wings");
        assertThat(powers.canFly(ANA)).isTrue();
        abilities.revoke(ANA, "demo:wings");
        assertThat(powers.canFly(ANA)).as("taken away").isFalse();
    }

    @Test
    void aCooldownDoesNotCountAgainstIt() {
        give(new Wings());
        abilities.use(ANA, "demo:wings");
        abilities.use(ANA, "demo:wings");
        assertThat(abilities.use(ANA, "demo:wings").error().code()).isEqualTo("Ability.OnCooldown");
        assertThat(powers.canFly(ANA)).isTrue();
    }

    @Test
    void anAbilityThatCannotBePaidOrIsRefusedDoesNotCount() {
        give(new Wings());
        pays = false;
        assertThat(powers.canFly(ANA)).isFalse();
        pays = true;
        assertThat(powers.canFly(ANA)).isTrue();
        abilities.beforeUse((player, ability) -> Optional.of("Silenced."));
        assertThat(powers.canFly(ANA)).isFalse();
    }

    @Test
    void anAbilityWhoseItemsAreMissingDoesNotCount() {
        give(new ScriptedAbility(
                NO_ACTIONS,
                new ScriptedAbility.Spec("demo:potion", Activation.PRESS)
                        .items(List.of(new ItemCost("Feather", 1)))
                        .onUse(List.of(bonus(1)))));
        assertThat(powers.canFly(ANA)).isFalse();
    }

    @Test
    void anAbilityUsedUpForTodayDoesNotCount() {
        give(new Wings() {
            @Override
            public int dailyUses() {
                return 1;
            }

            @Override
            public Optional<Cost> cost() {
                return Optional.empty();
            }
        });
        assertThat(powers.canFly(ANA)).isTrue();
        abilities.use(ANA, "demo:wings");
        assertThat(powers.canFly(ANA)).as("on, so it can be used").isTrue();
        abilities.use(ANA, "demo:wings");
        assertThat(powers.canFly(ANA)).isFalse();
    }

    @Test
    void aChargedAbilityCountsIfOneTierFlies() {
        give(new ScriptedAbility(
                NO_ACTIONS,
                new ScriptedAbility.Spec("demo:gather", Activation.CHARGE)
                        .onTiers(List.of(List.of(new Action.Launch(1, 1)), List.of(bonus(1))))));
        assertThat(powers.canFly(ANA)).isTrue();
    }

    @Test
    void aPackAbilityCountsIfItGivesFlight() {
        script(bonus(1));
        assertThat(powers.canFly(ANA)).isTrue();
    }

    @Test
    void aPackAbilityCountsIfItsFormFlies() {
        script(new Action.After(Duration.ofSeconds(1), List.of(new Action.EnterForm("demo:hawk"))));
        assertThat(powers.canFly(ANA)).isTrue();
    }

    @Test
    void aConditionCountsOnlyIfBothWaysFly() {
        script(new Action.If(null, List.of(bonus(1)), List.of()));
        assertThat(powers.canFly(ANA)).isFalse();
        script(new Action.If(null, List.of(bonus(1)), List.of(new Action.EnterForm("demo:hawk"))));
        assertThat(powers.canFly(ANA)).isTrue();
    }

    @Test
    void otherPackAbilitiesDoNotCount() {
        script(
                new Action.EnterForm("demo:wolf"),
                new Action.EnterForm("demo:gone"),
                new Action.Launch(5, 5),
                bonus(-1));
        assertThat(powers.canFly(ANA)).isFalse();
    }

    @Test
    void askingDoesNotWaitForAnAbilityThatIsBeingUsed() throws Exception {
        CountDownLatch using = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        give(new Wings());
        give(new Ability("demo:slow", Activation.PRESS) {
            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                using.countDown();
                try {
                    done.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        Thread user = Thread.ofPlatform().start(() -> abilities.use(ANA, "demo:slow"));
        using.await();
        try {
            assertThat(assertTimeoutPreemptively(Duration.ofSeconds(5), () -> powers.canFly(ANA)))
                    .isTrue();
        } finally {
            done.countDown();
            user.join();
        }
    }
}
