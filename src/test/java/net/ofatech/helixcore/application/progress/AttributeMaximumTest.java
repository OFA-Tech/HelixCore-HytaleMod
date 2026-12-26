package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Maximum;
import net.ofatech.helixcore.domain.ports.MaximumStore;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** An admin sets what an attribute gives at its maximum. */
class AttributeMaximumTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<PlayerId, List<Contribution>> given = new HashMap<>();
    private final Map<PlayerId, Leveling.State> saved = new HashMap<>();
    private final List<Maximum> file = new ArrayList<>();
    private boolean full;

    private final MaximumStore store = new MaximumStore() {
        @Override
        public Collection<Maximum> load() {
            return List.copyOf(file);
        }

        @Override
        public boolean save(Collection<Maximum> maximums) {
            if (full) {
                return false;
            }
            file.clear();
            file.addAll(maximums);
            return true;
        }
    };

    private static <T> T unused(Class<T> type) {
        return type.cast(
                Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> null));
    }

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("set") && args[1].equals("attributes")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    given.put((PlayerId) args[0], gives);
                }
                return null;
            });

    private static Attribute agility(int max) {
        return new Attribute("demo:agility", "Agility", max, List.of(new Scaling("demo:speed", 1, 0.25)));
    }

    private LevelService server() {
        LevelService levels = new LevelService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Leveling.State load(PlayerId player) {
                        return saved.getOrDefault(player, Leveling.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Leveling.State state) {
                        saved.put(player, state);
                    }
                },
                powers,
                unused(ProgressApi.class));
        levels.maximums(store);
        return levels;
    }

    private LevelService with(int points) {
        saved.put(ANA, new Leveling.State(10, 0, 0, Map.of("demo:agility", points)));
        LevelService levels = server();
        levels.register(agility(4));
        levels.load(ANA);
        return levels;
    }

    private void gives(double speed) {
        assertThat(given.get(ANA)).containsExactly(new TraitBonus("demo:speed", speed));
    }

    @Test
    void theSetValueIsWhatEveryPointGivesAndReachesPlayersAtOnce() {
        LevelService levels = with(2);
        gives(1.5);

        assertThat(levels.setMaximum("demo:agility", "demo:speed", 3).isSuccess())
                .isTrue();

        gives(2);
        assertThat(levels.maximums("demo:agility").value())
                .containsExactly(new Maximum("demo:agility", "demo:speed", 3));
    }

    @Test
    void aLoweredValueComesDownForAPlayerWithEveryPointAndKeepsThePoints() {
        LevelService levels = with(4);
        gives(2);

        levels.setMaximum("demo:agility", "demo:speed", 1.5);

        gives(1.5);
        assertThat(saved.get(ANA).attributes()).containsEntry("demo:agility", 4);
    }

    @Test
    void morePointsThanALoweredPackMaximumGiveNoMoreThanTheSetValue() {
        saved.put(ANA, new Leveling.State(10, 0, 0, Map.of("demo:agility", 4)));
        LevelService levels = server();
        levels.register(agility(2));
        levels.load(ANA);
        gives(2);

        levels.setMaximum("demo:agility", "demo:speed", 3);

        gives(3);
        assertThat(saved.get(ANA).attributes()).containsEntry("demo:agility", 4);
    }

    @Test
    void theValueSurvivesARestartAndWinsOverAnyRegistration() {
        with(4).setMaximum("demo:agility", "demo:speed", 3);

        LevelService after = server();
        after.register("other", 100, agility(4));
        after.load(ANA);

        gives(3);
    }

    @Test
    void clearingGoesBackToThePackAlsoWhenTheAttributeIsGone() {
        LevelService levels = with(4);
        levels.setMaximum("demo:agility", "demo:speed", 3);

        assertThat(levels.clearMaximum("demo:agility", "demo:speed").isSuccess())
                .isTrue();
        gives(2);
        assertThat(file).isEmpty();

        file.add(new Maximum("gone:might", "demo:speed", 9));
        assertThat(server().clearMaximum("gone:might", "demo:speed").isSuccess())
                .isTrue();
        assertThat(file).isEmpty();
    }

    @Test
    void whatCannotBeSetIsRefusedAndChangesNothing() {
        LevelService levels = with(4);

        assertThat(levels.setMaximum("demo:nope", "demo:speed", 3).error().code())
                .isEqualTo("Levels.UnknownAttribute");
        assertThat(levels.setMaximum("demo:agility", "demo:nope", 3).error().code())
                .isEqualTo("Levels.UnknownTrait");
        assertThat(levels.setMaximum("demo:agility", "demo:speed", Double.NaN)
                        .error()
                        .code())
                .isEqualTo("Levels.BadBonus");
        assertThat(levels.clearMaximum("demo:nope", "demo:speed").error().code())
                .isEqualTo("Levels.UnknownAttribute");
        full = true;
        assertThat(levels.setMaximum("demo:agility", "demo:speed", 3).error().code())
                .isEqualTo("Levels.NotSaved");

        assertThat(file).isEmpty();
        gives(2);
    }

    @Test
    void aPlayerWhoLeftIsNotGivenAnything() {
        LevelService levels = with(4);
        levels.forget(ANA);
        given.clear();

        levels.setMaximum("demo:agility", "demo:speed", 3);

        assertThat(file).hasSize(1);
        assertThat(given).isEmpty();
    }

    @Test
    void theCommandListsSetsAndClears() {
        LevelService levels = with(4);

        assertThat(levels.maximumCommand("demo:agility", "", "").value())
                .extracting(Object::toString)
                .singleElement()
                .asString()
                .contains("demo:speed");
        assertThat(levels.maximumCommand("demo:agility", "demo:speed", "")
                        .error()
                        .code())
                .isEqualTo("Levels.BothOrNeither");
        assertThat(levels.maximumCommand("demo:agility", "demo:speed", "much")
                        .error()
                        .code())
                .isEqualTo("Levels.BadBonus");
        assertThat(levels.maximumCommand("demo:agility", "demo:speed", "3").isSuccess())
                .isTrue();
        gives(3);
        assertThat(levels.maximumCommand("demo:agility", "demo:speed", "default")
                        .isSuccess())
                .isTrue();
        gives(2);
    }

    @Test
    void theCommandTakesOutAValueKeptForAPackThatIsNotLoaded() {
        file.add(new Maximum("gone:might", "demo:speed", 9));
        LevelService levels = server();

        assertThat(levels.maximumCommand("gone:might", "demo:speed", "default").isSuccess())
                .isTrue();
        assertThat(file).isEmpty();
        assertThat(levels.maximumCommand("gone:might", "demo:speed", "default")
                        .error()
                        .code())
                .isEqualTo("Levels.UnknownAttribute");
    }
}
