package net.ofatech.helixcore.application.rival;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.Rival.State;
import net.ofatech.helixcore.domain.ports.RivalStore;
import org.junit.jupiter.api.Test;

class RivalServiceTest {

    private static final Instant BEFORE = Instant.parse("2026-12-24T12:00:00Z");
    private static final Instant NOW = BEFORE.plusSeconds(3600);
    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final UUID BODY = new UUID(0, 3);

    private final Kept kept = new Kept();

    private static final class Kept implements RivalStore {
        List<Rival> saved = new ArrayList<>();
        boolean works = true;

        @Override
        public Collection<Rival> load() {
            return saved;
        }

        @Override
        public boolean save(Collection<Rival> rivals) {
            if (works) {
                saved = List.copyOf(rivals);
            }
            return works;
        }
    }

    private RivalService started(Rival... rivals) {
        kept.saved = List.of(rivals);
        return new RivalService(kept, Clock.fixed(NOW, ZoneOffset.UTC));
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
}
