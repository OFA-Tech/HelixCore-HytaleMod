package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.creature.Area;
import net.ofatech.helixcore.domain.model.creature.Creature;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.individual.Individual.Lived;
import net.ofatech.helixcore.domain.ports.ActorFacts;
import net.ofatech.helixcore.infrastructure.persistence.CreatureSave;
import org.junit.jupiter.api.Test;

/** A creature keeps its level when it unloads and when its role changes. */
class CreatureLevelTest {

    private static final PlayerId WOLF = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-0000000000aa"));

    private final CreatureService creatures = new CreatureService(
            TestTables.fresh(),
            nothing(PowersApi.class),
            nothing(AbilitiesApi.class),
            nothing(ActorFacts.class),
            new Random(1),
            Clock.systemUTC(),
            gone -> {});

    private static <T> T nothing(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(
                CreatureLevelTest.class.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> null));
    }

    private int appear(String role, int saved) {
        int level = creatures.appeared(WOLF, role, saved, "default");
        assertThat(creatures.level(WOLF)).hasValue(level);
        creatures.left(WOLF);
        return level;
    }

    @Test
    void aSavedLevelIsUsedAgain() {
        creatures.register(new Creature("Wolf", 1, 1000, List.of(), List.of(), List.of()));

        int first = appear("Wolf", 0);

        assertThat(first).isBetween(1, 1000);
        assertThat(appear("Wolf", first)).isEqualTo(first);
    }

    @Test
    void aSavedLevelMovesToTheNearestOneTheRoleAllows() {
        creatures.register(new Creature("Boss_Calm", 10, 500, List.of(), List.of(), List.of()));
        creatures.register(new Creature("Boss_Angry", 600, 900, List.of(), List.of(), List.of()));

        assertThat(appear("Boss_Angry", 12)).isEqualTo(600);
        assertThat(appear("Boss_Calm", 600)).isEqualTo(500);
    }

    @Test
    void aLevelOfItsOwnMayBeOutsideWhatTheRoleAllows() {
        creatures.register(new Creature("Wolf", 1, 10, List.of(), List.of(), List.of()));
        creatures.ownLevels(actor -> actor.equals(WOLF) ? OptionalInt.of(40) : OptionalInt.empty());

        assertThat(appear("Wolf", 7)).isEqualTo(40);
    }

    @Test
    void aRoleThatIsNoCreatureKeepsWhatWasSaved() {
        assertThat(creatures.appeared(WOLF, "Sheep", 12, "default")).isEqualTo(12);
        assertThat(creatures.level(WOLF)).isEmpty();
    }

    @Test
    void aCreatureSpawnsInsideAnAreaLevelRange() {
        creatures.register(new Creature("Wolf", 1, 10, List.of(), List.of(), List.of()));
        creatures.areas(world -> world.equals("den") ? Optional.of(new Area("den", 50, 60)) : Optional.empty());

        assertThat(creatures.appeared(WOLF, "Wolf", 0, "den")).isBetween(50, 60);
    }

    @Test
    void aWorldWithoutAnAreaKeepsTheRoleRange() {
        creatures.register(new Creature("Wolf", 1, 10, List.of(), List.of(), List.of()));
        creatures.areas(world -> Optional.empty());

        assertThat(creatures.appeared(WOLF, "Wolf", 0, "den")).isBetween(1, 10);
    }

    @Test
    void aCreatureThatAlreadyHasALevelKeepsItInAnArea() {
        creatures.register(new Creature("Wolf", 1, 10, List.of(), List.of(), List.of()));
        creatures.areas(world -> world.equals("den") ? Optional.of(new Area("den", 50, 60)) : Optional.empty());

        assertThat(creatures.appeared(WOLF, "Wolf", 7, "den")).isEqualTo(7);
    }

    @Test
    void anAreaLevelSurvivesSavingMemoryAndReturningAfterRemoval() {
        creatures.register(new Creature("Wolf", 1, 10, List.of(), List.of(), List.of()));
        creatures.areas(world -> Optional.of(new Area("den", 50, 50)));
        var rolled = creatures.appeared(WOLF, "Wolf", new Lived(0, CreatureMemory.EMPTY), "den", true);
        assertThat(rolled.level()).isEqualTo(50);
        var saved = read("").with(rolled);
        saved = read(saved.text()).with(50, CreatureMemory.EMPTY);
        creatures.left(WOLF);
        creatures.areas(world -> Optional.empty());

        assertThat(creatures
                        .appeared(WOLF, "Wolf", read(saved.text()).lived(), "den", true)
                        .level())
                .isEqualTo(50);
    }

    @Test
    void aNonWildCreatureRollsFromItsRoleEvenInAnArea() {
        creatures.register(new Creature("Wolf", 8, 8, List.of(), List.of(), List.of()));
        creatures.areas(world -> Optional.of(new Area("den", 50, 50)));

        assertThat(creatures
                        .appeared(WOLF, "Wolf", new Lived(0, CreatureMemory.EMPTY), "den", false)
                        .level())
                .isEqualTo(8);
    }

    @Test
    void aNonWildCreaturesLevelNotFromAnAreaStillStaysInItsRole() {
        creatures.register(new Creature("Wolf", 8, 8, List.of(), List.of(), List.of()));
        creatures.areas(world -> Optional.empty());

        assertThat(creatures
                        .appeared(WOLF, "Wolf", new Lived(15, CreatureMemory.EMPTY), "den", false)
                        .level())
                .isEqualTo(8);
    }

    private static CreatureSave read(String text) {
        return CreatureSave.read(text, (message, cause) -> {
            throw new AssertionError(message, cause);
        });
    }
}
