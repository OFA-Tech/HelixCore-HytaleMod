package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.action.ActionService;
import net.ofatech.helixcore.application.power.HitTraits;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.Test;

/** A dodge made only from a pack file: a short throw backwards and a moment in which no blow counts. */
class DodgePackTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };
    private final List<Action> world = new ArrayList<>();
    private final AbilityService abilities = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return PlayerAbilities.EMPTY;
                }

                @Override
                public void save(PlayerId player, PlayerAbilities value) {}
            },
            new Energy() {
                @Override
                public double available(PlayerId player, String resource) {
                    return 0;
                }

                @Override
                public boolean spend(PlayerId player, String resource, double amount) {
                    return true;
                }
            },
            clock);
    private final PowerService powers = new PowerService(TestTables.fresh(), abilities, (player, values) -> {});
    private final ActionService actions = new ActionService(
            (player, action) -> world.add(action),
            powers,
            null,
            null,
            null,
            null,
            null,
            null,
            (message, error) -> {
                throw new AssertionError(message, error);
            },
            clock);

    private final HelixCoreApi api = (HelixCoreApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {HelixCoreApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("abilities")) {
                    return abilities;
                }
                if (method.getName().equals("actions")) {
                    return actions;
                }
                throw new UnsupportedOperationException(method.getName());
            });

    @Test
    void aPackMakesADodgeOfAThrowAndAMomentOfInvulnerability() {
        powers.register(new Trait(HitTraits.INVULNERABLE, Trait.Stacking.MAX, 0));
        assertThat(new JsonPacks(api).load("dodge.json", """
                {"abilities": [{"id": "my:dodge", "name": "Dodge", "cooldown": 6, "onUse": [
                  {"do": "launch", "forward": -12, "up": 3},
                  {"do": "bonus", "trait": "helixcore:invulnerable", "value": 1, "time": 1}]}]}""")).isEmpty();
        assertThat(abilities.grant(ANA, "my:dodge").isSuccess()).isTrue();
        var hits = new HitTraits((holder, trait) -> powers.trait(ANA, trait), holder -> java.util.Set.of());
        assertThat(hits.untouched(ANA.value(), "Physical")).isFalse();

        assertThat(abilities.use(ANA, "my:dodge").isSuccess()).isTrue();

        assertThat(world).containsExactly(new Action.Launch(-12, 3));
        assertThat(hits.untouched(ANA.value(), "Physical")).isTrue();
        assertThat(abilities.use(ANA, "my:dodge").error().code()).isEqualTo("Ability.OnCooldown");
        now = now.plusSeconds(1);
        actions.tick();
        assertThat(hits.untouched(ANA.value(), "Physical")).isFalse();
    }
}
