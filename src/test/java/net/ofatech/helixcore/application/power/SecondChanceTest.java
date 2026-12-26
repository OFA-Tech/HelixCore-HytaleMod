package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class SecondChanceTest {

    private static final UUID ANA = UUID.randomUUID();

    private long now = 1_000;
    private double trait = 1;
    private final SecondChance chance =
            new SecondChance((holder, name) -> name.equals(SecondChance.TRAIT) ? trait : 0, () -> now);

    @Test
    void aKillingHitLeavesAFifthOfTheHealth() {
        assertThat(chance.save(ANA, 80, 50, 100)).contains(new SecondChance.Saved(30, 0));
    }

    @Test
    void underAFifthTheHitDoesNothingAndHealthIsGivenUpToAFifth() {
        assertThat(chance.save(ANA, 5, 5, 100)).contains(new SecondChance.Saved(0, 15));
    }

    @Test
    void itWorksOnceInFiveMinutes() {
        chance.save(ANA, 100, 100, 100);

        now += 299_999;
        assertThat(chance.save(ANA, 100, 100, 100)).isEmpty();
        now += 1;
        assertThat(chance.save(ANA, 100, 100, 100)).isPresent();
    }

    @Test
    void aHitThatDoesNotKillOrAHolderWithoutTheTraitIsLeftAlone() {
        assertThat(chance.save(ANA, 49, 50, 100)).isEmpty();
        assertThat(chance.save(ANA, 50, 50, 0)).isEmpty();
        trait = 0;
        assertThat(chance.save(ANA, 80, 50, 100)).isEmpty();
        trait = 1;
        assertThat(chance.save(ANA, 80, 50, 100))
                .as("a refused hit starts no cooldown")
                .isPresent();
    }
}
