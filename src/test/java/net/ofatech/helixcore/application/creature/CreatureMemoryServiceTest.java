package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Row;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Rules;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.View;
import net.ofatech.helixcore.domain.ports.ActorFacts;
import org.junit.jupiter.api.Test;

class CreatureMemoryServiceTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId WOLF = PlayerId.of(new UUID(0, 0xa1));
    private static final PlayerId PACKMATE = PlayerId.of(new UUID(0, 0xa2));
    private static final PlayerId BEAR = PlayerId.of(new UUID(0, 0xb1));

    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private final Set<UUID> fighting = new HashSet<>();
    /** How far each holder is from everything else. */
    private final Map<UUID, Double> away = new HashMap<>();

    private final Map<PlayerId, CreatureMemory> saved = new HashMap<>();

    private final CreatureMemoryService memories = new CreatureMemoryService(
            new Clock() {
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
            },
            (center, others, radius) -> {
                Set<UUID> near = new HashSet<>(others);
                near.removeIf(other -> away.getOrDefault(other, 0.0) > radius);
                return near;
            },
            new ActorFacts() {
                @Override
                public boolean fighting(PlayerId actor) {
                    return fighting.contains(actor.value());
                }

                @Override
                public double healthFraction(PlayerId actor) {
                    return 1;
                }
            },
            saved::put);

    private void appear(PlayerId creature, String role) {
        memories.appeared(creature, role, Rules.DEFAULT, CreatureMemory.EMPTY);
    }

    private Row row(PlayerId creature, PlayerId player) {
        return saved.getOrDefault(creature, CreatureMemory.EMPTY).of(player.value(), now, Rules.DEFAULT);
    }

    @Test
    void aBigHitCostsThePartOfItsHealth() {
        appear(WOLF, "Wolf");

        memories.hurt(WOLF, ANA, 0.4);

        assertThat(row(WOLF, ANA).regard()).isEqualTo(-0.4, within(1e-9));
        assertThat(row(WOLF, ANA).familiarity()).isEqualTo(0.1, within(1e-9));
        assertThat(memories.view(WOLF, ANA)).isEqualTo(View.HOSTILE);
        assertThat(memories.view(WOLF, BO)).isEqualTo(View.NONE);
    }

    @Test
    void aScratchStillCostsALittle() {
        appear(WOLF, "Wolf");

        memories.hurt(WOLF, ANA, 0.001);

        assertThat(row(WOLF, ANA).regard()).isEqualTo(-0.05, within(1e-9));
        assertThat(memories.view(WOLF, ANA)).isEqualTo(View.NONE);
    }

    @Test
    void aSavedGrudgeCountsAsSoonAsItLoads() {
        memories.appeared(
                WOLF, "Wolf", Rules.DEFAULT, new CreatureMemory(Map.of(ANA.value(), new Row(0.2, -0.8, now))));

        assertThat(memories.view(WOLF, ANA)).isEqualTo(View.HOSTILE);
        now = now.plus(Duration.ofDays(6));
        assertThat(memories.view(WOLF, ANA)).as("it fades while loaded").isEqualTo(View.NONE);
    }

    @Test
    void killingOneOfItsKindNearbyIsRemembered() {
        appear(WOLF, "Wolf");
        appear(PACKMATE, "Wolf");
        appear(BEAR, "Bear");

        memories.killed(ANA, WOLF);

        assertThat(memories.view(PACKMATE, ANA)).isEqualTo(View.HOSTILE);
        assertThat(saved).as("not the dead one, nor another kind").containsOnlyKeys(PACKMATE);
    }

    @Test
    void aKillFarAwayGoesUnnoticed() {
        appear(WOLF, "Wolf");
        appear(PACKMATE, "Wolf");
        away.put(PACKMATE.value(), 17.0);

        memories.killed(ANA, WOLF);

        assertThat(saved).isEmpty();
    }

    @Test
    void stayingNearBuildsFamiliarityOnceAMinute() {
        appear(WOLF, "Wolf");
        appear(PACKMATE, "Wolf");
        appear(BEAR, "Bear");
        fighting.add(PACKMATE.value());
        away.put(BEAR.value(), 13.0);

        for (int second = 0; second <= 180; second++) {
            memories.tick(List.of(ANA));
            now = now.plusSeconds(1);
        }

        assertThat(row(WOLF, ANA).familiarity()).isEqualTo(0.06, within(0.001));
        assertThat(row(WOLF, ANA).regard()).isZero();
        assertThat(saved).as("neither the one that fights nor the one too far").containsOnlyKeys(WOLF);
    }

    @Test
    void aCreatureThatLeftOrNeverRemembersIsLeftAlone() {
        appear(WOLF, "Wolf");
        memories.left(WOLF);

        memories.hurt(WOLF, ANA, 1);
        memories.hurt(BEAR, ANA, 1);
        memories.killed(ANA, BEAR);

        assertThat(saved).isEmpty();
        assertThat(memories.view(WOLF, ANA)).isEqualTo(View.NONE);
    }
}
