package net.ofatech.helixcore.application.rival;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.rival.Killer;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import net.ofatech.helixcore.domain.model.rival.RivalChoice;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import net.ofatech.helixcore.domain.ports.RivalFacts;
import net.ofatech.helixcore.domain.ports.RivalStore;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

class RivalServiceTest {

    private static final Instant BEFORE = Instant.parse("2026-12-24T12:00:00Z");
    private static final Instant NOW = BEFORE.plusSeconds(3600);
    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final UUID BODY = new UUID(0, 3);

    private final Kept kept = new Kept();
    private final Map<PlayerId, RivalChoice> choices = new HashMap<>();
    private final List<String> told = new ArrayList<>();
    private int level = 5;
    private boolean dueling;
    private boolean on = true;
    private final List<String> errors = new ArrayList<>();
    private double roll = 0.2;
    private final RandomGenerator random = new RandomGenerator() {
        @Override
        public long nextLong() {
            return 0;
        }

        @Override
        public double nextDouble() {
            return roll;
        }
    };

    private static final class Kept implements RivalStore {
        List<Rival> saved = new ArrayList<>();
        boolean works = true;

        @Override
        public Collection<Rival> load() {
            return saved;
        }

        @Override
        public boolean save(Collection<Rival> rivals, Collection<net.ofatech.helixcore.domain.model.rival.Owed> owed) {
            if (works) {
                saved = List.copyOf(rivals);
            }
            return works;
        }
    }

    private RivalService started(Rival... saved) {
        kept.saved = List.of(saved);
        RivalService rivals = new RivalService(
                TestTables.fresh(),
                kept,
                new StateStore<>() {
                    @Override
                    public RivalChoice load(PlayerId player) {
                        return choices.getOrDefault(player, RivalChoice.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, RivalChoice choice) {
                        choices.put(player, choice);
                    }
                },
                new RivalFacts() {
                    @Override
                    public boolean online(PlayerId player) {
                        return true;
                    }

                    @Override
                    public boolean fighting(PlayerId player) {
                        return false;
                    }

                    @Override
                    public boolean member(UUID creature) {
                        return false;
                    }

                    @Override
                    public boolean nearHome(PlayerId player) {
                        return false;
                    }

                    @Override
                    public int level(PlayerId player) {
                        return level;
                    }

                    @Override
                    public boolean dueling(PlayerId player) {
                        return dueling;
                    }
                },
                (player, prize) -> true,
                () -> on,
                (player, line) -> told.add(player.value().getLeastSignificantBits() + " " + line.fallbackText()),
                (message, cause) -> errors.add(message),
                random,
                Clock.fixed(NOW, ZoneOffset.UTC));
        rivals.register(
                "mypack",
                0,
                "Example_Role",
                new RivalKind(0.25, 2, List.of("Grak", "Morn"), Map.of(), Map.of(), List.of()));
        return rivals;
    }

    @Test
    void forgettingAPlayerInCreatureMemoryEndsTheirRivalsToo() {
        RivalService rivals = started(away(1, ANA), away(2, BO));
        var memories = new net.ofatech.helixcore.application.creature.CreatureMemoryService(
                Clock.fixed(NOW, ZoneOffset.UTC),
                null,
                null,
                new net.ofatech.helixcore.domain.ports.ForgottenStore() {
                    @Override
                    public java.util.Map<UUID, java.time.Instant> load() {
                        return java.util.Map.of();
                    }

                    @Override
                    public void save(java.util.Map<UUID, java.time.Instant> forgotten) {}
                },
                (creature, memory) -> {});
        List<UUID> others = new ArrayList<>();
        memories.onForget((player, at) -> others.add(player));
        rivals.follow(memories);

        kept.works = false;
        assertThat(memories.forget(ANA)).isFalse();
        kept.works = true;
        assertThat(memories.forget(ANA)).isTrue();

        assertThat(rivals.of(ANA)).isEmpty();
        assertThat(rivals.of(BO)).hasSize(1);
        assertThat(others).containsExactly(ANA.value(), ANA.value());
    }

    private static Rival away(long id, PlayerId player) {
        return Rival.made(new UUID(1, id), player, "Example_Role", "Grak", 7, BEFORE);
    }

    private static Rival out(long id) {
        return away(id, ANA).coming(BEFORE).out(BODY, 7, BEFORE);
    }

    @Test
    void rivalsAreFoundByTheirPlayer() {
        RivalService rivals = started(away(1, ANA), away(2, BO), away(3, ANA));

        assertThat(rivals.all()).hasSize(3);
        assertThat(rivals.of(ANA)).containsExactlyInAnyOrder(away(1, ANA), away(3, ANA));
        assertThat(rivals.of(PlayerId.of(new UUID(0, 9)))).isEmpty();
    }

    @Test
    void aRestartEndsEveryVisitWithNothingWonOrLost() {
        RivalService rivals = started(away(1, ANA), away(2, ANA).coming(NOW), out(3).fought());

        assertThat(rivals.all()).extracting(Rival::state).containsOnly(new State.Away());
        assertThat(rivals.all()).extracting(Rival::escapes).containsOnly(0);
        assertThat(rivals.all())
                .extracting(Rival::lastSeen)
                .as("one that was out waits again from now")
                .containsExactlyInAnyOrder(BEFORE, BEFORE, NOW);
        assertThat(kept.saved)
                .as("or the wait would start again at every restart")
                .containsExactlyInAnyOrderElementsOf(rivals.all());
    }

    @Test
    void anEndedRivalDoesNotComeBackWithTheServer() {
        assertThat(started(out(1).end(), away(2, ANA)).all()).containsExactly(away(2, ANA));
    }

    @Test
    void aBodyFromBeforeTheRestartBelongsToNobody() {
        RivalService rivals = started(out(1));

        assertThat(rivals.belongs(new UUID(1, 1), BODY)).isFalse();
        assertThat(rivals.belongs(new UUID(1, 99), BODY))
                .as("a rival nobody knows")
                .isFalse();
    }

    private static final Killer WOLF = new Killer(BODY, "Example_Role", 7, false, false, false, false);

    @Test
    void whatKilledAPlayerCanBecomeTheirRival() {
        RivalService rivals = started();

        Rival made = rivals.killed(ANA, WOLF).join().orElseThrow();

        assertThat(made.player()).isEqualTo(ANA);
        assertThat(made.role()).isEqualTo("Example_Role");
        assertThat(made.name()).isEqualTo("Grak");
        assertThat(made.level()).isEqualTo(7);
        assertThat(made.state()).isEqualTo(new State.Away());
        assertThat(made.lastSeen()).isEqualTo(NOW);
        assertThat(rivals.of(ANA)).containsExactly(made);
        assertThat(kept.saved).containsExactly(made);
        assertThat(told).containsExactly("1 Grak killed you and will remember it.");
    }

    @Test
    void withoutASaveThereIsNoRival() {
        RivalService rivals = started();
        kept.works = false;

        assertThat(rivals.killed(ANA, WOLF).join())
                .as("so the creature stays in the world")
                .isEmpty();
        assertThat(rivals.all()).isEmpty();
        assertThat(told).containsExactly("1 A rival could not be saved, so none was made.");
    }

    @Test
    void nothingThatBelongsToAFightOrToSomeoneBecomesARival() {
        RivalService rivals = started();

        assertThat(rivals.killed(ANA, new Killer(BODY, "Example_Role", 7, true, false, false, false))
                        .join())
                .as("of an encounter, or called by a player")
                .isEmpty();
        assertThat(rivals.killed(ANA, new Killer(BODY, "Example_Role", 7, false, true, false, false))
                        .join())
                .as("a boss")
                .isEmpty();
        assertThat(rivals.killed(ANA, new Killer(BODY, "Example_Role", 7, false, false, true, false))
                        .join())
                .as("tamed")
                .isEmpty();
        assertThat(rivals.killed(ANA, new Killer(BODY, "Example_Role", 7, false, false, false, true))
                        .join())
                .as("in a dungeon")
                .isEmpty();
    }

    @Test
    void bossesAndTamedAnimalsAreKnownByTheirFiles() {
        assertThat(killer("Dragon_Fire", "packs/Server/NPC/Roles/Boss/Dragon_Fire.json")
                        .boss())
                .isTrue();
        assertThat(killer("My_Boss", "packs/Server/NPC/Roles/My_Boss.json").boss())
                .isTrue();
        assertThat(killer("Tamed_Cow", "Server\\NPC\\Roles\\Livestock\\Tamed\\Tamed_Cow.json")
                        .tamed())
                .isTrue();
        assertThat(Killer.of(BODY, "Wolf", 7, "Server/NPC/Roles/Wolf.json", true, false, false)
                        .boss())
                .as("an encounter's file names it")
                .isTrue();
        Killer wolf = killer("Wolf", "D:/boss-server/tamed/Server/NPC/Roles/Creature/Wolf.json");
        assertThat(wolf.boss()).as("only the folders of the roles count").isFalse();
        assertThat(wolf.tamed()).isFalse();
    }

    private static Killer killer(String role, String file) {
        return Killer.of(BODY, role, 7, file, false, false, false);
    }

    @Test
    void onlyAPlayerWhoMayHaveOneGetsARival() {
        RivalService rivals = started();

        on = false;
        assertThat(rivals.killed(ANA, WOLF).join()).as("switched off").isEmpty();
        on = true;
        level = 4;
        assertThat(rivals.killed(ANA, WOLF).join()).as("too new").isEmpty();
        level = 5;
        dueling = true;
        assertThat(rivals.killed(ANA, WOLF).join()).as("in a duel").isEmpty();
        dueling = false;
        choices.put(ANA, new RivalChoice(true));
        assertThat(rivals.killed(ANA, WOLF).join()).as("wants none").isEmpty();
        choices.clear();
        roll = 0.25;
        assertThat(rivals.killed(ANA, WOLF).join()).as("no luck").isEmpty();
        roll = 0.24;
        assertThat(rivals.killed(ANA, new Killer(BODY, "Other_Role", 7, false, false, false, false))
                        .join())
                .as("a kind that never does")
                .isEmpty();
        assertThat(rivals.killed(ANA, WOLF).join()).isPresent();
    }

    @Test
    void onlyTheLatestCreaturesAreRememberedAsTaken() {
        RivalService rivals = started();
        List<Killer> bodies = new java.util.ArrayList<>();
        for (int number = 0; number <= RivalService.TAKEN_REMEMBERED; number++) {
            Killer wolf = new Killer(new UUID(9, number), "Example_Role", 7, false, false, false, false);
            bodies.add(wolf);
            assertThat(rivals.killed(PlayerId.of(new UUID(8, number)), wolf).join())
                    .isPresent();
        }

        PlayerId late = PlayerId.of(new UUID(7, 1));
        assertThat(rivals.killed(late, bodies.getLast()).join()).isEmpty();
        assertThat(rivals.killed(late, bodies.getFirst()).join()).isPresent();
    }

    @Test
    void aPlayerHasAtMostThreeWithDifferentNamesWhileThereAreSome() {
        RivalService rivals = started();
        // Each time another creature: one never becomes two rivals.
        java.util.function.Supplier<Killer> wolf =
                () -> new Killer(UUID.randomUUID(), "Example_Role", 7, false, false, false, false);

        assertThat(rivals.killed(ANA, wolf.get()).join().orElseThrow().name()).isEqualTo("Grak");
        assertThat(rivals.killed(ANA, wolf.get()).join().orElseThrow().name()).isEqualTo("Morn");
        assertThat(rivals.killed(ANA, wolf.get()).join().orElseThrow().name()).isEqualTo("Grak");
        assertThat(rivals.killed(ANA, wolf.get()).join()).isEmpty();
        assertThat(rivals.killed(BO, wolf.get()).join())
                .as("someone else still may")
                .isPresent();
    }

    @Test
    void aKindThatWandersOffNeverBecomesARivalAndTheLogSaysWhy() {
        RivalService rivals = started();
        rivals.register(
                "pack", 0, "Wolf_Trork_Shaman", new RivalKind(1, 2, List.of("Grak"), Map.of(), Map.of(), List.of()));

        assertThat(rivals.killed(ANA, new Killer(BODY, "Wolf_Trork_Shaman", 7, false, false, false, false))
                        .join())
                .isEmpty();
        assertThat(errors).anySatisfy(line -> assertThat(line).contains("Wolf_Trork_Shaman", "wanders off by itself"));
    }
}
