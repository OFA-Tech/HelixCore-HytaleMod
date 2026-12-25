package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Change;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Row;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.Rules;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory.View;
import net.ofatech.helixcore.domain.ports.ActorFacts;
import net.ofatech.helixcore.domain.ports.ForgottenStore;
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
    private Map<UUID, Instant> forgotten = Map.of();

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
            new ForgottenStore() {
                @Override
                public Map<UUID, Instant> load() {
                    return forgotten;
                }

                @Override
                public void save(Map<UUID, Instant> next) {
                    forgotten = Map.copyOf(next);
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
        now = now.plusSeconds(1);
        assertThat(memories.view(PACKMATE, ANA)).as("a second later").isEqualTo(View.HOSTILE);
        now = now.plus(Duration.ofHours(1));
        assertThat(memories.view(PACKMATE, ANA)).as("an hour later").isEqualTo(View.HOSTILE);
        now = now.plus(Duration.ofDays(2));
        assertThat(memories.view(PACKMATE, ANA)).as("two days later").isEqualTo(View.NONE);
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
    void otherModsReadAndChangeIt() {
        appear(WOLF, "Wolf");
        List<Change> heard = new ArrayList<>();
        memories.onChange(change -> {
            throw new IllegalStateException("a broken listener");
        });
        memories.onChange(heard::add);
        List<String> errors = new ArrayList<>();
        memories.announce(Runnable::run, (message, cause) -> errors.add(message));

        memories.change(WOLF, ANA, 0.4, -0.6);
        memories.change(BEAR, ANA, 0.4, -0.6);

        assertThat(memories.of(WOLF, ANA)).isEqualTo(new Row(0.4, -0.6, now));
        assertThat(memories.of(WOLF, BO)).isEqualTo(new Row(0, 0, now));
        assertThat(memories.remembered(WOLF)).containsOnlyKeys(ANA);
        assertThat(memories.remembered(BEAR)).isEmpty();
        assertThat(heard).containsExactly(new Change(WOLF, ANA, new Row(0.4, -0.6, now), View.NONE, View.HOSTILE));
        assertThat(errors).hasSize(1);

        now = now.plus(Duration.ofDays(3));
        assertThat(memories.of(WOLF, ANA).regard()).as("already faded").isEqualTo(-0.3, within(1e-9));
        assertThat(memories.remembered(WOLF).get(ANA).regard()).isEqualTo(-0.3, within(1e-9));
    }

    @Test
    void aForgottenPlayerIsForgottenByLoadedAndUnloadedCreatures() {
        appear(WOLF, "Wolf");
        memories.change(WOLF, ANA, 0.4, -0.6);
        memories.change(WOLF, BO, 0.4, -0.6);
        CreatureMemory unloaded = saved.getOrDefault(WOLF, CreatureMemory.EMPTY);

        memories.forget(ANA);

        assertThat(saved.get(WOLF).rows()).containsOnlyKeys(BO.value());
        assertThat(forgotten).containsOnlyKeys(ANA.value());

        now = now.plusSeconds(60);
        memories.appeared(PACKMATE, "Wolf", Rules.DEFAULT, unloaded);
        assertThat(memories.view(PACKMATE, ANA)).isEqualTo(View.NONE);
        assertThat(memories.view(PACKMATE, BO)).isEqualTo(View.HOSTILE);
        assertThat(saved.get(PACKMATE).rows()).as("dropped from the save too").containsOnlyKeys(BO.value());

        memories.change(WOLF, ANA, 0, -0.5);
        memories.appeared(BEAR, "Bear", Rules.DEFAULT, saved.get(WOLF));
        assertThat(memories.view(BEAR, ANA)).as("what came after counts").isEqualTo(View.HOSTILE);
    }

    @Test
    void aPartThatCannotForgetStopsNoOtherAndIsSaid() {
        appear(WOLF, "Wolf");
        memories.change(WOLF, ANA, 0.4, -0.6);
        List<String> logged = new ArrayList<>();
        memories.announce(Runnable::run, (message, cause) -> logged.add(message));
        List<UUID> told = new ArrayList<>();
        memories.onForget((player, at) -> {
            throw new IllegalStateException("broken");
        });
        memories.onForget((player, at) -> told.add(player));

        List<Boolean> all = new ArrayList<>();
        assertThatCode(() -> all.add(memories.forget(ANA))).doesNotThrowAnyException();

        assertThat(all).containsExactly(false);
        assertThat(told).containsExactly(ANA.value());
        assertThat(saved.get(WOLF).rows()).isEmpty();
        assertThat(logged).hasSize(1);
    }

    @Test
    void aPlayerIsToldOfAGrudgeOnceAnHour() {
        appear(WOLF, "Wolf_Alpha");
        appear(BEAR, "Bear");
        List<String> told = new ArrayList<>();
        memories.onGrudge((player, role) -> told.add(role));

        memories.attacked(WOLF, ANA);
        assertThat(told).as("it only fights").isEmpty();

        memories.hurt(WOLF, ANA, 0.5);
        memories.hurt(WOLF, ANA, 0.5);
        memories.attacked(WOLF, ANA);
        assertThat(told).containsExactly("Wolf_Alpha");

        memories.hurt(BEAR, ANA, 0.5);
        assertThat(told).as("another creature").containsExactly("Wolf_Alpha", "Bear");

        now = now.plus(Duration.ofHours(1));
        memories.attacked(WOLF, ANA);
        assertThat(told).containsExactly("Wolf_Alpha", "Bear", "Wolf_Alpha");
    }

    @Test
    void aPackThatSawAKillGivesOneNotice() {
        PlayerId third = PlayerId.of(new UUID(0, 0xa3));
        appear(WOLF, "Wolf");
        appear(PACKMATE, "Wolf");
        appear(third, "Wolf");
        List<PlayerId> told = new ArrayList<>();
        memories.onGrudge((player, role) -> told.add(player));

        memories.killed(ANA, WOLF);
        assertThat(told).containsExactly(ANA);

        now = now.plusSeconds(30);
        memories.attacked(PACKMATE, ANA);
        memories.attacked(third, ANA);
        assertThat(told).as("that notice spoke for all of them").containsExactly(ANA);

        memories.hurt(PACKMATE, BO, 0.5);
        assertThat(told).as("another player").containsExactly(ANA, BO);
    }

    @Test
    void aListenerFromAModThatIsGoneDoesNotStopTheOthers() {
        appear(WOLF, "Wolf");
        List<Throwable> errors = new ArrayList<>();
        memories.announce(Runnable::run, (message, cause) -> errors.add(cause));
        List<Change> heard = new ArrayList<>();
        memories.onChange(change -> {
            throw new NoClassDefFoundError("gone");
        });
        memories.onChange(heard::add);

        memories.change(WOLF, ANA, 0.1, 0.1);

        assertThat(heard).hasSize(1);
        assertThat(errors).singleElement().isInstanceOf(NoClassDefFoundError.class);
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
