package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeGround;
import org.junit.jupiter.api.Test;

class CampDriverTest {

    private static final UUID CHIEF = new UUID(0, 1);
    private static final UUID SECOND = new UUID(0, 2);
    private static final Duration TICK = Duration.ofSeconds(10);
    private static final BlockSpot CENTRE = new BlockSpot("default", 0, 64, 0);

    private final Map<UUID, Camp> files = new LinkedHashMap<>();
    private final Set<UUID> records = new HashSet<>(List.of(CHIEF, SECOND));
    private final Set<UUID> died = new HashSet<>();
    private final List<UUID> embodied = new ArrayList<>();
    private boolean cannotSave;
    private boolean cannotDelete;
    private boolean loaded = true;
    private int writes;

    private final CampStore store = new CampStore() {
        @Override
        public List<Camp> load() {
            return List.copyOf(files.values());
        }

        @Override
        public boolean save(Camp camp) {
            if (!cannotSave) {
                files.put(camp.id(), camp);
                writes++;
            }
            return !cannotSave;
        }

        @Override
        public boolean delete(UUID id) {
            files.remove(id);
            return true;
        }
    };

    private final Settlers settlers = new Settlers() {
        @Override
        public Optional<List<UUID>> reserve(int count) {
            return Optional.empty();
        }

        @Override
        public boolean settle(List<UUID> ids, Camp camp) {
            return true;
        }

        @Override
        public void release(List<UUID> ids) {}

        @Override
        public List<UUID> dead(UUID camp) {
            return died.stream().filter(records::contains).toList();
        }

        @Override
        public boolean embody(UUID id, BlockSpot home) {
            embodied.add(id);
            return true;
        }

        @Override
        public boolean delete(List<UUID> ids) {
            if (!cannotDelete) {
                records.removeAll(ids);
            }
            return !cannotDelete;
        }
    };

    private final TribeGround ground = new TribeGround() {
        @Override
        public boolean claimsUnreadable() {
            return false;
        }

        @Override
        public Cut cut(BlockSpot at, String block) {
            return new Cut.Wait();
        }

        @Override
        public Optional<String> block(BlockSpot at) {
            return Optional.empty();
        }

        @Override
        public Put put(BlockSpot at, String block, int rotation) {
            return Put.WAIT;
        }
    };

    private TribeRules rules = TribeRules.standard();
    private final Lumber lumber = new Lumber(store, ground, () -> rules);
    private final CampDriver driver = new CampDriver(
            store,
            settlers,
            new CampLife(store, Ranks.standard(), lumber, () -> rules),
            new CampAdmin(store, settlers, lumber, new Builder(store, ground, () -> rules)),
            () -> rules);

    private final Camp camp = Camp.founded(UUID.randomUUID(), "trork", "trork", CENTRE)
            .settled(
                    List.of(
                            new Member(CHIEF, "chief", Duration.ZERO, Duration.ZERO, 0),
                            new Member(SECOND, "worker", Duration.ZERO, Duration.ZERO, 0)),
                    List.of());

    private void tick() {
        driver.tick("default", TICK, c -> loaded, 10);
    }

    private Camp saved() {
        return files.get(camp.id());
    }

    @Test
    void aDeadMemberLeavesTheCampAndTheRecordsOnceAndTheChiefHasAnHeir() {
        files.put(camp.id(), camp);
        died.add(CHIEF);
        for (int i = 0; i < 7; i++) {
            tick();
        }

        assertThat(saved().members()).extracting(Member::id).containsExactly(SECOND);
        assertThat(saved().members().getFirst().rank()).isEqualTo("chief");
        assertThat(saved().work().sinceRound()).isEqualTo(TICK.multipliedBy(7));
        assertThat(records).containsExactly(SECOND);
    }

    @Test
    void aStoppedCampLosesItsDeadAndNamesAnHeirToo() {
        files.put(camp.id(), camp.in(Camp.State.STOPPED));
        died.add(CHIEF);
        tick();

        assertThat(saved().members()).extracting(Member::rank).containsExactly("chief");
        assertThat(records).containsExactly(SECOND);
    }

    @Test
    void theRecordStaysUntilTheCampIsSaved() {
        files.put(camp.id(), camp);
        died.add(SECOND);
        cannotSave = true;
        tick();
        assertThat(records).contains(SECOND);

        cannotSave = false;
        tick();
        assertThat(saved().members()).extracting(Member::id).containsExactly(CHIEF);
        assertThat(records).containsExactly(CHIEF);
    }

    @Test
    void aRecordLeftByACrashAfterTheCampWasSavedGoesAtTheNextTick() {
        files.put(camp.id(), camp);
        died.add(SECOND);
        cannotDelete = true;
        tick();
        assertThat(saved().members()).extracting(Member::id).containsExactly(CHIEF);

        cannotDelete = false;
        tick();
        assertThat(records).containsExactly(CHIEF);
    }

    @Test
    void theCampEndsWhenItsLastMemberDiesAndNotBeforeTheRecordsAreGone() {
        files.put(camp.id(), camp);
        died.addAll(List.of(CHIEF, SECOND));
        cannotDelete = true;
        tick();
        tick();
        assertThat(saved().state()).isEqualTo(Camp.State.REMOVING);

        cannotDelete = false;
        tick();
        assertThat(files).isEmpty();
        assertThat(records).isEmpty();
        assertThat(embodied).isEmpty();
    }

    @Test
    void aLivingCampIsWrittenOnceAMinute() {
        files.put(camp.id(), camp);
        for (int i = 0; i < 12; i++) {
            tick();
        }

        assertThat(writes).isEqualTo(2);
        assertThat(saved().work().sinceRound()).isEqualTo(Duration.ofMinutes(2));
    }

    @Test
    void timeFromBeforeAStopIsNotCaughtUp() {
        files.put(camp.id(), camp);
        for (int i = 0; i < 5; i++) {
            tick();
        }
        rules = rules.withProgress(false);
        tick();
        rules = rules.withProgress(true);
        for (int i = 0; i < 5; i++) {
            tick();
        }
        assertThat(writes).isZero();
        tick();

        assertThat(saved().work().sinceRound()).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void membersAreGivenBodiesOnlyWhileTheLandIsLoaded() {
        files.put(camp.id(), camp.in(Camp.State.STOPPED));
        loaded = false;
        tick();
        assertThat(embodied).isEmpty();

        loaded = true;
        tick();
        assertThat(embodied).containsExactly(CHIEF, SECOND);
    }

    @Test
    void aCampBeingFoundedOrInAnotherWorldIsLeftAlone() {
        files.put(camp.id(), camp.in(Camp.State.FOUNDING));
        died.add(CHIEF);
        tick();
        driver.tick("other", TICK, c -> true, 10);
        files.put(camp.id(), camp);
        driver.tick("other", TICK, c -> true, 10);

        assertThat(saved()).isEqualTo(camp);
        assertThat(records).containsExactlyInAnyOrder(CHIEF, SECOND);
        assertThat(embodied).isEmpty();
    }
}
