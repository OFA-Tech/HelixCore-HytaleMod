package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Guard, bane and weakness of a hit, when a creature strikes for its owner. */
class HitTraitsTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID CREATURE = UUID.randomUUID();
    private static final UUID HURT = UUID.randomUUID();

    private final Map<String, Double> values = new HashMap<>();
    private final Map<UUID, Set<String>> tags = new HashMap<>();
    private final HitTraits hits = new HitTraits(
            (holder, trait) -> values.getOrDefault(holder + trait, 0.0), holder -> tags.getOrDefault(holder, Set.of()));

    private void has(UUID holder, String trait, double value) {
        values.put(holder + trait, value);
    }

    @Test
    void aGuardStopsASummonWhoseOwnerCannotPierceIt() {
        has(HURT, HitTraits.GUARD, 2);

        assertThat(hits.stopped(null, OWNER, HURT)).isTrue();
        has(OWNER, HitTraits.PIERCE, 2);
        assertThat(hits.stopped(null, OWNER, HURT)).isFalse();
    }

    @Test
    void theOwnersPierceCountsAndNotTheCreaturesOwn() {
        has(HURT, HitTraits.GUARD, 2);
        has(CREATURE, HitTraits.PIERCE, 5);

        assertThat(hits.stopped(CREATURE, OWNER, HURT)).isTrue();
    }

    @Test
    void anOwnersGuardDoesNotStopTheirOwnCreature() {
        has(OWNER, HitTraits.GUARD, 2);

        assertThat(hits.stopped(null, OWNER, OWNER)).isFalse();
    }

    @Test
    void theOwnersBaneAndKindJudgeTheHit() {
        tags.put(HURT, Set.of("Beast"));
        tags.put(OWNER, Set.of("Elf"));
        has(OWNER, HitTraits.BANE + "beast", 0.5);
        has(HURT, HitTraits.WEAKNESS_TO + "elf", 0.25);

        assertThat(hits.more(null, OWNER, HURT, null)).isEqualTo(0.75);
    }

    @Test
    void theCreatureKeepsItsOwnStrengthAndNotItsOwners() {
        has(OWNER, HitTraits.STRENGTH, 1);
        has(CREATURE, HitTraits.STRENGTH, 0.5);

        assertThat(hits.more(CREATURE, OWNER, HURT, null)).isEqualTo(0.5);
    }

    @Test
    void aWildCreatureAndAPlayerStayAsTheyWere() {
        has(HURT, HitTraits.GUARD, 2);
        has(HURT, HitTraits.WEAKNESS_ITEM + "iron_sword", 0.5);
        has(CREATURE, HitTraits.STRENGTH, 0.5);

        assertThat(hits.stopped(null, null, HURT)).isFalse();
        assertThat(hits.more(null, null, HURT, "Iron_Sword")).isZero();
        assertThat(hits.stopped(CREATURE, null, HURT)).isTrue();
        assertThat(hits.more(CREATURE, null, HURT, "Iron_Sword")).isEqualTo(1);
    }

    @Test
    void anInvulnerableHolderTakesNothingAndFallImmunityStopsOnlyFalls() {
        assertThat(hits.untouched(HURT, "Fall")).isFalse();

        has(HURT, HitTraits.FALL_IMMUNITY, 1);
        assertThat(hits.untouched(HURT, "Fall")).isTrue();
        assertThat(hits.untouched(HURT, "Fire")).isFalse();

        has(HURT, HitTraits.INVULNERABLE, 1);
        assertThat(hits.untouched(HURT, "Fire")).isTrue();
    }

    @Test
    void resistanceTakesItsPartOfItsCauseAndAWeaknessAddsOne() {
        has(HURT, HitTraits.RESISTANCE + "fire", 0.25);
        has(HURT, HitTraits.RESISTANCE + "ice", -0.5);
        has(HURT, HitTraits.RESISTANCE + "poison", 3);

        assertThat(hits.resisted(HURT, "Fire", 8)).isEqualTo(6);
        assertThat(hits.resisted(HURT, "Ice", 8)).isEqualTo(12);
        assertThat(hits.resisted(HURT, "Poison", 8)).isZero();
        assertThat(hits.resisted(HURT, "Fall", 8)).isEqualTo(8);
    }

    @Test
    void damageWithAPartTakenAwayNeverGoesUnderZero() {
        assertThat(HitTraits.scaled(10, 0.5)).isEqualTo(15);
        assertThat(HitTraits.scaled(10, -2)).isZero();
    }

    @Test
    void reflectSendsBackItsShareButNeverMoreThanNineTenthsNorUnderHalfAPoint() {
        assertThat(HitTraits.reflected(0.25, 8)).isEqualTo(2);
        assertThat(HitTraits.reflected(3, 10)).isEqualTo(9);
        assertThat(HitTraits.reflected(0.25, 2)).isEqualTo(0.5f);
        assertThat(HitTraits.reflected(0.25, 1)).isZero();
        assertThat(HitTraits.reflected(0, 100)).isZero();
        assertThat(HitTraits.reflected(-1, 100)).isZero();
    }

    @org.junit.jupiter.api.Test
    void miningHasteAddsItsPartToTheBlockDamage() {
        org.assertj.core.api.Assertions.assertThat(HitTraits.mined(10, 0)).isEqualTo(10);
        org.assertj.core.api.Assertions.assertThat(HitTraits.mined(10, 0.5)).isEqualTo(15);
    }
    // A hit of ten on HURT, with everything the pipeline does to it written down.
    private java.util.List<String> taken(String cause, boolean fromAnother) {
        java.util.List<String> done = new java.util.ArrayList<>();
        hits.taken(HURT, cause, new HitTraits.Hit() {
            private float amount = 10;

            @Override
            public float amount() {
                return amount;
            }

            @Override
            public void amount(float left) {
                amount = left;
                done.add("now " + left);
            }

            @Override
            public boolean fromAnother() {
                return fromAnother;
            }

            @Override
            public void turnBack(float back) {
                done.add("back " + back);
            }

            @Override
            public void duel() {
                done.add("duel " + amount);
            }

            @Override
            public void secondChance() {
                done.add("second chance " + amount);
            }

            @Override
            public void hurt() {
                done.add("hurt");
            }
        });
        return done;
    }

    @Test
    void aHitIsResistedThenReflectedThenJudgedByTheDuelThenByTheSecondChance() {
        has(HURT, HitTraits.RESISTANCE + "fire", 0.2);
        has(HURT, HitTraits.REFLECT, 0.25);

        assertThat(taken("Fire", true))
                .containsExactly("now 8.0", "now 6.0", "back 2.0", "duel 6.0", "second chance 6.0", "hurt");
        assertThat(taken("Fire", false))
                .as("nobody to turn it back on")
                .containsExactly("now 8.0", "duel 8.0", "second chance 8.0", "hurt");
    }

    @Test
    void aHitThatTouchesNothingAsksNeitherTheDuelNorTheSecondChance() {
        has(HURT, HitTraits.INVULNERABLE, 1);
        has(HURT, HitTraits.REFLECT, 0.5);

        assertThat(taken("Fire", true)).containsExactly("now 0.0");
    }

    @Test
    void aHitWithNothingLeftHurtsNobody() {
        has(HURT, HitTraits.RESISTANCE + "fire", 1);

        assertThat(taken("Fire", true)).containsExactly("now 0.0", "duel 0.0", "second chance 0.0");
    }
}
