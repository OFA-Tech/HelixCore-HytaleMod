package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.progress.Drill;
import org.junit.jupiter.api.Test;

/** The two training games, played with a clock the test moves. */
class DrillSessionTest {

    private long now;
    private final List<Integer> paid = new ArrayList<>();

    private DrillSession play(Drill drill) {
        return new DrillSession(PlayerId.of(java.util.UUID.randomUUID()), drill, () -> now, new Random(7), points -> {
            paid.add(points);
            return "Earned " + points * 10 + ".";
        });
    }

    private static int find(DrillSession.View view, DrillSession.Mark mark) {
        for (int cell = 0; cell < view.track().size(); cell++) {
            if (view.track().get(cell).mark() == mark) {
                return cell;
            }
        }
        throw new AssertionError("no " + mark);
    }

    private static int marker(DrillSession.View view) {
        for (int cell = 0; cell < view.track().size(); cell++) {
            if (view.track().get(cell).marker()) {
                return cell;
            }
        }
        return -1;
    }

    @Test
    void aStrikeOnTheTargetIsPerfectNextToItGoodAndElsewhereOrNeverAMiss() {
        // 14 steps in 2.8 s: the marker moves a cell every 200 ms.
        DrillSession drill = play(new Drill("d", "Bag", Drill.Kind.TIMING, 4, 0, Duration.ofMillis(2800), "tp", 10));

        DrillSession.View view = drill.view();
        assertThat(view.track()).hasSize(DrillSession.TRACK);
        assertThat(marker(view)).as("it starts at the left end").isZero();
        int target = find(view, DrillSession.Mark.PERFECT);
        assertThat(target).as("never where the marker starts").isGreaterThanOrEqualTo(4);

        now += target * 200L;
        assertThat(marker(drill.view())).isEqualTo(target);
        view = drill.act(DrillSession.STRIKE);
        assertThat(view.result()).isEqualTo("Perfect!");
        assertThat(view.status()).isEqualTo("Round 2 of 4   Score 2 of 8");

        now += (find(view, DrillSession.Mark.PERFECT) - 1) * 200L;
        assertThat(drill.act(DrillSession.STRIKE).result()).isEqualTo("Good.");

        assertThat(drill.act(DrillSession.STRIKE).result())
                .as("a second click as the round turns over is not a strike at the new one")
                .isEqualTo("Good.");
        now += 300;
        assertThat(drill.act(DrillSession.STRIKE).result())
                .as("early: the marker has barely left the start")
                .isEqualTo("Missed.");

        now += 2800 * 4 + 1;
        drill.tick();
        view = drill.view();
        assertThat(view.over())
                .as("nobody struck: the last round ended by itself")
                .isTrue();
        assertThat(view.result()).isEqualTo("Missed. 3 of 8 points. Earned 30.");
        assertThat(marker(view)).isEqualTo(-1);
        assertThat(paid).containsExactly(3);

        view = drill.act(DrillSession.AGAIN);
        assertThat(view.over()).isFalse();
        assertThat(view.status()).isEqualTo("Round 1 of 4   Score 0 of 8");
    }

    @Test
    void theMarkerTurnsRoundAtTheEndOfTheTrack() {
        DrillSession drill = play(new Drill("d", "Bag", Drill.Kind.TIMING, 1, 0, Duration.ofMillis(2800), "", 0));

        now += 14 * 200L;
        assertThat(marker(drill.view())).isEqualTo(14);
        now += 200;
        assertThat(marker(drill.view())).isEqualTo(13);
        now += 13 * 200L;
        assertThat(marker(drill.view())).isZero();
    }

    @Test
    void aSequenceIsPressedInOrderGrowsEachRoundAndAWrongKeyOrTheClockEndsARound() {
        DrillSession drill = play(new Drill("d", "Kata", Drill.Kind.SEQUENCE, 3, 2, Duration.ofSeconds(4), "tp", 10));

        DrillSession.View view = drill.view();
        assertThat(view.sequence()).isTrue();
        assertThat(view.timeLeft()).as("the whole round is left").isEqualTo(4);
        assertThat(view.timeTotal()).isEqualTo(4);
        List<String> keys = view.track().stream()
                .map(DrillSession.Cell::glyph)
                .filter(glyph -> !glyph.isEmpty())
                .toList();
        assertThat(keys).as("two keys in the first round").hasSize(2);
        assertThat(view.track().get(marker(view)).glyph())
                .as("the marker is on the first")
                .isEqualTo(keys.get(0));

        view = drill.act(DrillSession.KEY + (Integer.parseInt(keys.get(0)) - 1));
        assertThat(view.track().stream().filter(cell -> cell.mark() == DrillSession.Mark.PERFECT))
                .as("the pressed key is lit")
                .hasSize(1);
        view = drill.act(DrillSession.KEY + (Integer.parseInt(keys.get(1)) - 1));
        assertThat(view.result()).as("in half the time").isEqualTo("Perfect!");

        keys = view.track().stream()
                .map(DrillSession.Cell::glyph)
                .filter(glyph -> !glyph.isEmpty())
                .toList();
        assertThat(keys).as("a key longer").hasSize(3);
        int wrong = Integer.parseInt(keys.get(0)) % DrillSession.KEYS;
        now += 300;
        assertThat(drill.act(DrillSession.KEY + wrong).result()).isEqualTo("Wrong key.");

        now += 4001;
        drill.tick();
        view = drill.view();
        assertThat(view.over()).isTrue();
        assertThat(view.result()).isEqualTo("Too slow. 2 of 6 points. Earned 20.");
        assertThat(paid).containsExactly(2);
    }
}
