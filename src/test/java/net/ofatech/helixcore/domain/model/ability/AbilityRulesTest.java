package net.ofatech.helixcore.domain.model.ability;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.Test;

class AbilityRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");

    private static final Ability FIREBALL = new Ability("demo:fireball", Activation.PRESS) {
        @Override
        public Duration cooldown(AbilityInstance instance) {
            return Duration.ofSeconds(3);
        }

        @Override
        public Optional<Cost> cost() {
            return Optional.of(new Cost("mana", 20));
        }

        @Override
        public double maxMastery() {
            return 2;
        }
    };

    private static final Ability AURA = new Ability("demo:aura", Activation.TOGGLE) {
        @Override
        public Duration cooldown(AbilityInstance instance) {
            return Duration.ofSeconds(5);
        }

        @Override
        public Optional<Cost> cost() {
            return Optional.of(new Cost("mana", 10));
        }
    };

    @Test
    void aPressSpendsItsCostStartsTheCooldownAndGrowsMastery() {
        Result<AbilityUse> use = AbilityRules.use(FIREBALL, AbilityInstance.FRESH, 20, NOW);

        assertThat(use.isSuccess()).isTrue();
        assertThat(use.value().kind()).isEqualTo(AbilityUse.Kind.PRESSED);
        assertThat(use.value().spent()).contains(new Cost("mana", 20));
        assertThat(use.value().instance()).isEqualTo(new AbilityInstance(1, NOW.plusSeconds(3), false));
    }

    @Test
    void anAbilityOnCooldownIsRefusedUntilTheCooldownEnds() {
        AbilityInstance used = AbilityRules.use(FIREBALL, AbilityInstance.FRESH, 100, NOW)
                .value()
                .instance();

        Result<AbilityUse> tooSoon = AbilityRules.use(FIREBALL, used, 100, NOW.plusMillis(2999));
        Result<AbilityUse> ready = AbilityRules.use(FIREBALL, used, 100, NOW.plusSeconds(3));

        assertThat(tooSoon.isSuccess()).isFalse();
        assertThat(tooSoon.error().code()).isEqualTo("Ability.OnCooldown");
        assertThat(ready.isSuccess()).isTrue();
    }

    @Test
    void anAbilityIsRefusedWithoutEnoughEnergyAndNothingChanges() {
        Result<AbilityUse> use = AbilityRules.use(FIREBALL, AbilityInstance.FRESH, 19.9, NOW);

        assertThat(use.isSuccess()).isFalse();
        assertThat(use.error().code()).isEqualTo("Ability.NotEnoughEnergy");
    }

    @Test
    void masteryStopsAtTheAbilitysMaximum() {
        AbilityInstance instance = AbilityInstance.FRESH;
        for (int press = 0; press < 5; press++) {
            instance = AbilityRules.use(FIREBALL, instance, 100, NOW.plusSeconds(10L * press))
                    .value()
                    .instance();
        }

        assertThat(instance.mastery()).isEqualTo(2);
    }

    @Test
    void aToggleTurnsOnForItsCostAndTurnsOffForFreeEvenWithoutEnergy() {
        Result<AbilityUse> on = AbilityRules.use(AURA, AbilityInstance.FRESH, 10, NOW);
        Result<AbilityUse> off = AbilityRules.use(AURA, on.value().instance(), 0, NOW.plusSeconds(1));

        assertThat(on.value().kind()).isEqualTo(AbilityUse.Kind.TOGGLED_ON);
        assertThat(on.value().spent()).contains(new Cost("mana", 10));
        assertThat(on.value().instance().toggled()).isTrue();
        assertThat(off.value().kind()).isEqualTo(AbilityUse.Kind.TOGGLED_OFF);
        assertThat(off.value().spent()).isEmpty();
        assertThat(off.value().instance().toggled()).isFalse();
    }

    @Test
    void aTogglesCooldownStartsWhenItTurnsOff() {
        AbilityInstance on =
                AbilityRules.use(AURA, AbilityInstance.FRESH, 10, NOW).value().instance();
        AbilityInstance off =
                AbilityRules.use(AURA, on, 10, NOW.plusSeconds(60)).value().instance();

        Result<AbilityUse> again = AbilityRules.use(AURA, off, 10, NOW.plusSeconds(62));

        assertThat(on.cooldownUntil()).isEqualTo(Instant.MIN);
        assertThat(off.cooldownUntil()).isEqualTo(NOW.plusSeconds(65));
        assertThat(again.error().code()).isEqualTo("Ability.OnCooldown");
    }
}
