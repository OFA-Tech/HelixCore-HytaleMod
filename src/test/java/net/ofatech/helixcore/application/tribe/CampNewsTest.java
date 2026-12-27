package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampChange;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.ports.CampStore;
import org.junit.jupiter.api.Test;

class CampNewsTest {

    private static final BlockSpot SPOT = new BlockSpot("default", 1, 2, 3);
    private static final UUID CHIEF = new UUID(0, 1);
    private static final UUID WORKER = new UUID(0, 2);

    private final Map<UUID, Camp> saved = new LinkedHashMap<>();
    private boolean disk = true;
    private final List<Runnable> queue = new ArrayList<>();
    private final List<String> heard = new ArrayList<>();
    private final List<String> logged = new ArrayList<>();
    private final CampNews news = new CampNews(store(), queue::add, (what, error) -> logged.add(what));

    private final Camp camp = Camp.founded(new UUID(1, 1), "trork", "trork", SPOT)
            .settled(List.of(member(CHIEF, "chief"), member(WORKER, "worker")), List.of());

    private CampStore store() {
        return new CampStore() {
            @Override
            public List<Camp> load() {
                return List.copyOf(saved.values());
            }

            @Override
            public boolean save(Camp camp) {
                if (disk) {
                    saved.put(camp.id(), camp);
                }
                return disk;
            }

            @Override
            public boolean delete(UUID id) {
                if (disk) {
                    saved.remove(id);
                }
                return disk;
            }
        };
    }

    private static Member member(UUID id, String rank) {
        return new Member(id, rank, Duration.ZERO, Duration.ZERO, 0);
    }

    private void listen() {
        news.onChange(change -> heard.add(line(change)));
    }

    private static String line(CampChange change) {
        return change.what()
                + (change.member() == null ? "" : " " + change.member().getLeastSignificantBits())
                + (change.at() == null ? "" : " " + change.at().y());
    }

    private List<String> told() {
        queue.forEach(Runnable::run);
        queue.clear();
        List<String> told = List.copyOf(heard);
        heard.clear();
        return told;
    }

    private void founded() {
        news.save(camp);
        listen();
    }

    @Test
    void aTieAndItsEndAreToldWithTheGroupTheyConcern() {
        founded();
        List<String> groups = new ArrayList<>();
        news.onChange(change -> groups.add(change.camp().tie().group()));
        Camp red = camp.tied(new Camp.Tie("red", new UUID(9, 9), 1));

        news.save(red);
        assertThat(told()).containsExactly("TIED");
        news.save(camp.tied(new Camp.Tie("blue", new UUID(8, 8), 2)));
        assertThat(told()).containsExactly("UNTIED", "TIED");
        news.save(camp);
        assertThat(told()).containsExactly("UNTIED");

        assertThat(groups).containsExactly("red", "red", "blue", "blue");
    }

    @Test
    void aCampIsFoundedOnceItRunsAndItsMembersJoinThen() {
        listen();
        news.save(camp.in(Camp.State.FOUNDING));
        assertThat(told()).isEmpty();

        news.save(camp);

        assertThat(told()).containsExactly("FOUNDED", "MEMBER_JOINED 1", "MEMBER_JOINED 2");
    }

    @Test
    void listenersAreToldLaterAndNotWhileTheStoreIsWritten() {
        listen();
        news.save(camp);

        assertThat(heard).isEmpty();
        assertThat(told()).isNotEmpty();
    }

    @Test
    void aSaveThatFailedIsNotTold() {
        founded();
        disk = false;
        news.save(camp.settled(List.of(member(CHIEF, "chief")), List.of()));
        news.delete(camp.id());

        assertThat(told()).isEmpty();
    }

    @Test
    void aMemberThatIsGoneDiedAndANewRankIsTold() {
        founded();
        news.save(camp.settled(List.of(member(CHIEF, "elder")), List.of()));

        assertThat(told()).containsExactly("RANK_CHANGED 1", "MEMBER_DIED 2");
    }

    @Test
    void aRemovedCampsMembersDidNotDieAndItEnds() {
        founded();
        news.save(camp.in(Camp.State.REMOVING));
        news.save(camp.in(Camp.State.REMOVING).settled(List.of(), List.of()));
        assertThat(told()).isEmpty();

        news.delete(camp.id());

        assertThat(told()).containsExactly("ENDED");
    }

    @Test
    void theLastDeathsAreToldByWhoFoundThem() {
        founded();
        news.died(camp, List.of(WORKER));

        assertThat(told()).containsExactly("MEMBER_DIED 2");
    }

    @Test
    void aTreeIsFelledWhenItsDebtClosesWithSomethingTaken() {
        BlockSpot base = new BlockSpot("default", 5, 6, 7);
        Felling open =
                new Felling(base, "sapling", List.of(Felling.Cell.of(base, "trunk")), Duration.ZERO, false, false);
        Felling taken = new Felling(
                base,
                "sapling",
                List.of(new Felling.Cell(base, "trunk", Map.of("trunk", 1), true)),
                Duration.ZERO,
                false,
                false);
        news.save(camp.owing(List.of(open), List.of()));
        listen();

        news.keep(camp.owing(List.of(), List.of(taken)));
        assertThat(told()).containsExactly("TREE_FELLED 6");

        news.save(camp.owing(List.of(open), List.of()));
        news.save(camp.owing(List.of(), List.of(open)));
        assertThat(told()).isEmpty();
    }

    @Test
    void aHutIsToldWhenItIsFinished() {
        news.save(camp.housed(List.of(new Hut(0, 2, 1, 1)), 0, Duration.ZERO));
        listen();

        news.save(camp.housed(List.of(new Hut(0, 2, 2, 2)), 0, Duration.ZERO));
        news.save(camp.housed(List.of(new Hut(0, 2, 2, 2)), 0, Duration.ZERO));

        assertThat(told()).containsExactly("HUT_FINISHED");
    }

    @Test
    void aListenerThatThrowsStopsNeitherTheSaveNorTheNextListener() {
        news.onChange(change -> {
            throw new IllegalStateException("mod");
        });
        listen();

        assertThat(news.save(camp)).isTrue();
        assertThatCode(this::told).doesNotThrowAnyException();
        assertThat(logged).isNotEmpty();
    }

    @Test
    void aListenerThatLeftHearsNothing() {
        news.onChange(change -> heard.add(line(change))).close();
        news.save(camp);

        assertThat(told()).isEmpty();
    }

    @Test
    void aTreeLookedAtAgainAfterARestartIsNotFelledTwice() {
        Felling.Cell taken = new Felling.Cell(SPOT, "Wood_Oak_Trunk", Map.of("wood", 1), true);
        Felling closed = new Felling(SPOT, null, List.of(taken), Duration.ZERO, false, false);
        Camp again = camp.owing(List.of(), List.of(closed)).restarted();
        news.save(again);
        listen();

        news.save(again.owing(List.of(), List.of(closed)));

        assertThat(told()).isEmpty();
    }
}
