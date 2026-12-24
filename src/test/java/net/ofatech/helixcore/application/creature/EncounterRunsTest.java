package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EncountersApi.Running;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.EncounterWorld;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Starting, stopping and following encounters. */
class EncounterRunsTest {

    private static final Home.Spot HERE = new Home.Spot("default", 1, 2, 3);
    private static final UUID RUN = new UUID(0, 0xe1);
    private static final UUID OTHER = new UUID(0, 0xe2);

    private final List<String> asked = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private EncounterService encounters;

    @BeforeEach
    void start() {
        encounters = new EncounterService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public EncounterReward.State load(PlayerId player) {
                        return EncounterReward.State.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, EncounterReward.State state) {}
                },
                player -> true,
                (player, signal) -> {},
                (player, actions) -> {},
                Clock.systemUTC(),
                (message, cause) -> errors.add(message));
        encounters.world(new EncounterWorld() {
            @Override
            public List<String> installed() {
                return List.of("Den", "Arena");
            }

            @Override
            public CompletableFuture<Optional<UUID>> start(String encounter, Home.Spot at) {
                asked.add("start " + encounter + " in " + at.world());
                return CompletableFuture.completedFuture(Optional.of(RUN));
            }

            @Override
            public CompletableFuture<Boolean> phase(UUID run, String world, String state) {
                throw new UnsupportedOperationException();
            }

            @Override
            public CompletableFuture<Boolean> stop(UUID run, String world) {
                asked.add("stop " + run.getLeastSignificantBits() + " in " + world);
                return CompletableFuture.completedFuture(true);
            }
        });
    }

    @Test
    void installedEncountersAreListedInOrder() {
        assertThat(encounters.installed()).containsExactly("Arena", "Den");
    }

    @Test
    void anInstalledEncounterStartsWhereAsked() {
        assertThat(encounters.start("Den", HERE).join()).contains(RUN);
        assertThat(asked).containsExactly("start Den in default");
    }

    @Test
    void anUnknownEncounterNeverReachesTheWorld() {
        assertThat(encounters.start("Nowhere", HERE).join()).isEmpty();
        assertThat(asked).isEmpty();
    }

    @Test
    void runningOnesAreListedUntilTheyEnd() {
        encounters.began(RUN, "Den", "a", HERE);
        encounters.began(OTHER, "Arena", "b", HERE);
        assertThat(encounters.running())
                .containsExactly(new Running(OTHER, "Arena", HERE), new Running(RUN, "Den", HERE));

        encounters.ended(OTHER);
        assertThat(encounters.running()).containsExactly(new Running(RUN, "Den", HERE));
    }

    @Test
    void stoppingAsksTheWorldTheEncounterIsIn() {
        encounters.began(RUN, "Den", "a", HERE);

        assertThat(encounters.stop(RUN).join()).isTrue();
        assertThat(asked).containsExactly("stop 225 in default");
    }

    @Test
    void whatIsNotRunningCannotBeStopped() {
        assertThat(encounters.stop(RUN).join()).isFalse();
        assertThat(asked).isEmpty();
    }

    @Test
    void listenersHearOneStartAndOneEnd() {
        List<String> news = new ArrayList<>();
        encounters.onStart(run -> news.add("start " + run.encounter()));
        encounters.onEnd(run -> news.add("end " + run.encounter()));

        encounters.began(RUN, "Den", "a", HERE);
        encounters.ended(RUN);
        encounters.ended(RUN);

        assertThat(news).containsExactly("start Den", "end Den");
    }

    @Test
    void aBrokenListenerDoesNotSilenceTheNext() {
        List<String> news = new ArrayList<>();
        encounters.onStart(run -> {
            throw new NoClassDefFoundError("gone");
        });
        encounters.onStart(run -> news.add(run.encounter()));

        encounters.began(RUN, "Den", "a", HERE);

        assertThat(news).containsExactly("Den");
        assertThat(errors).hasSize(1);
    }
}
