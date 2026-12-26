package net.ofatech.helixcore.application.summon;

import static net.ofatech.helixcore.application.summon.Bodies.Verdict.KEEP;
import static net.ofatech.helixcore.application.summon.Bodies.Verdict.LEAVE;
import static net.ofatech.helixcore.application.summon.Bodies.Verdict.REMOVE;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.Summoner;
import org.junit.jupiter.api.Test;

class BodiesTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());
    private static final UUID BODY = UUID.randomUUID();
    private static final UUID RECORD = UUID.randomUUID();

    private final AtomicLong millis = new AtomicLong();
    private final Set<String> invalid = new HashSet<>();
    private final Bodies<String> bodies = new Bodies<>(millis::get, ref -> !invalid.contains(ref));

    @Test
    void aBodyWhoseReferenceDiedWithoutAWordCountsAsNotLoaded() {
        call(BODY, RECORD);
        invalid.add("first");

        assertThat(bodies.active(ANA, "wolf")).isZero();
        assertThat(bodies.out(ANA, "wolf")).extracting(Summoner.Out::present).containsExactly(false);
        assertThat(bodies.loaded(ANA)).isEmpty();
        assertThat(arrive("home", "again")).isEqualTo(KEEP);
    }

    @Test
    void aBodyAnswersForItsOwnerAlsoWhileItIsNotLoaded() {
        call(BODY, RECORD);
        assertThat(bodies.owner(BODY)).contains(ANA);

        unload();
        assertThat(bodies.owner(BODY)).contains(ANA);

        bodies.closed("home");
        assertThat(bodies.owner(BODY)).isEmpty();
    }

    @Test
    void whatARemovedWorldHeldIsForgotten() {
        call(BODY, RECORD);
        UUID elsewhere = UUID.randomUUID();
        bodies.add(ANA, new Summoner.Call("wolf", "Wolf", elsewhere, null, null), "far", "other", "other");

        bodies.closed("home");

        assertThat(bodies.out(ANA, "wolf")).extracting(Summoner.Out::body).containsExactly(elsewhere);
    }

    private void call(UUID body, UUID record) {
        bodies.add(ANA, new Summoner.Call("wolf", "Wolf", body, record, null), "home", "first", "first");
    }

    private void unload() {
        bodies.left(BODY, "first", true);
        millis.addAndGet(60_000);
    }

    private Bodies.Verdict arrive(String world, String ref) {
        return bodies.arrived(BODY, RECORD, world, ref, ref);
    }

    @Test
    void aBodyThatWasUnloadedIsKeptInTheWorldItLeft() {
        call(BODY, RECORD);
        unload();

        assertThat(arrive("home", "again")).isEqualTo(KEEP);
        assertThat(bodies.active(ANA, "wolf")).isEqualTo(1);
    }

    @Test
    void aSecondCopyIsRemovedWhicheverLoadsFirst() {
        call(BODY, RECORD);
        assertThat(arrive("copy", "second")).isEqualTo(REMOVE);
        assertThat(arrive("home", "second")).isEqualTo(REMOVE);

        unload();
        assertThat(arrive("copy", "second")).isEqualTo(REMOVE);
        assertThat(arrive("home", "again")).isEqualTo(KEEP);
    }

    @Test
    void removingTheExtraOneLeavesTheLiveOneCounted() {
        call(BODY, RECORD);
        bodies.left(BODY, "second", false);

        assertThat(bodies.active(ANA, "wolf")).isEqualTo(1);
    }

    @Test
    void theSameBodyArrivingInAnotherWorldIsKeptThereAndNeverCountsAsGone() {
        call(BODY, RECORD);
        bodies.left(BODY, "first", true);

        assertThat(bodies.active(ANA, "wolf")).isEqualTo(1);
        assertThat(arrive("far", "copy")).isEqualTo(REMOVE);
        assertThat(bodies.arrived(BODY, RECORD, "far", "first", "moved")).isEqualTo(KEEP);
        assertThat(bodies.of("moved")).isPresent();
        bodies.left(BODY, "first", false);
        assertThat(bodies.out(ANA, "wolf")).isEmpty();
    }

    @Test
    void aSecondCopyInTheSameWorldIsRemovedToo() {
        call(BODY, RECORD);
        unload();

        assertThat(arrive("home", "one")).isEqualTo(KEEP);
        assertThat(arrive("home", "two")).isEqualTo(REMOVE);
    }

    @Test
    void anUnloadedBodyStopsCountingAsInTheWorldButStaysOut() {
        call(BODY, RECORD);
        unload();

        assertThat(bodies.active(ANA, "wolf")).isZero();
        assertThat(bodies.out(ANA, "wolf")).containsExactly(new Summoner.Out(BODY, RECORD, false));
    }

    @Test
    void aBodyThatIsNotOutIsRemoved() {
        assertThat(arrive("home", "old")).isEqualTo(REMOVE);

        call(BODY, null);
        unload();
        assertThat(bodies.dismiss(ANA)).isEmpty();
        assertThat(arrive("home", "again")).isEqualTo(REMOVE);
    }

    @Test
    void aBodyWhoseRecordCannotBeReadIsLeft() {
        bodies.broken(RECORD::equals);

        assertThat(arrive("home", "old")).isEqualTo(LEAVE);
        assertThat(bodies.unread(BODY)).isTrue();
    }

    @Test
    void dyingOrBeingRemovedEndsIt() {
        call(BODY, RECORD);
        bodies.left(BODY, "first", false);

        assertThat(bodies.out(ANA, "wolf")).isEmpty();
        assertThat(bodies.of("first")).isEmpty();
    }

    @Test
    void sendingOneAwayGivesBackItsBodyIfItIsThere() {
        call(BODY, RECORD);

        assertThat(bodies.of("first")).isPresent();
        assertThat(bodies.dismiss(ANA, BODY)).contains("first");
        assertThat(bodies.out(ANA, "wolf")).isEmpty();
    }

    @Test
    void aNewNameReachesAnUnloadedBodyWhenItLoads() {
        call(BODY, RECORD);
        unload();

        assertThat(bodies.rename(ANA, RECORD, "Max")).isEmpty();
        arrive("home", "again");

        assertThat(bodies.name(BODY)).isEqualTo("Max");
    }
}
