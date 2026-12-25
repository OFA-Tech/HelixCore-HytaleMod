package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.IndividualsApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.IndividualStore;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NamedSummonTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());
    private static final PlayerId BO = PlayerId.of(UUID.randomUUID());

    private final AtomicLong millis = new AtomicLong();
    private final Bodies<UUID> bodies = new Bodies<>(millis::get);
    private final List<Summoner.Call> spawned = new ArrayList<>();
    private final List<IndividualsApi.Change> changes = new ArrayList<>();
    private final Map<UUID, Individual> files = new LinkedHashMap<>();
    private final Map<PlayerId, Summon.State> states = new LinkedHashMap<>();
    private boolean disk = true;
    private boolean room = true;
    private int perPlayer = 30;
    private int server = 5000;
    private SummonService summons;

    private final class World implements Summoner {
        @Override
        public boolean spawn(PlayerId owner, Call call) {
            if (room) {
                spawned.add(call);
                bodies.add(owner, call, "home", call.body(), call.body());
            }
            return room;
        }

        @Override
        public int active(PlayerId owner, String summonId) {
            return bodies.active(owner, summonId);
        }

        @Override
        public List<Out> out(PlayerId owner, String summonId) {
            return bodies.out(owner, summonId);
        }

        @Override
        public void dismiss(PlayerId owner, UUID body) {
            bodies.dismiss(owner, body);
        }

        @Override
        public void dismiss(PlayerId owner) {
            bodies.dismiss(owner);
        }
    }

    private final IndividualStore store = new IndividualStore() {
        @Override
        public List<Individual> load() {
            return List.copyOf(files.values());
        }

        @Override
        public Set<UUID> broken() {
            return Set.of();
        }

        @Override
        public boolean save(Individual individual) {
            if (disk) {
                files.put(individual.id(), individual);
            }
            return disk;
        }

        @Override
        public boolean delete(UUID id) {
            if (disk) {
                files.remove(id);
            }
            return disk;
        }
    };

    @BeforeEach
    void start() {
        summons = new SummonService(
                TestTables.fresh(),
                new World(),
                new StateStore<Summon.State>() {
                    @Override
                    public Summon.State load(PlayerId player) {
                        return states.getOrDefault(player, Summon.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Summon.State state) {
                        states.put(player, state);
                    }
                },
                (player, signal) -> {},
                Clock.systemUTC());
        summons.records(store, () -> perPlayer, () -> server, Runnable::run, (message, error) -> {});
        summons.register("test", 0, new Summon("wolf", "Wolf", "Wolf_Black", java.util.Optional.empty(), 3));
        summons.listen(changes::add);
    }

    private void own(int count) {
        for (int i = 0; i < count; i++) {
            summons.give(ANA, "wolf");
        }
    }

    private Individual named(String name) {
        return summons.name(ANA, "wolf", name).value();
    }

    private void unload(Summoner.Call call) {
        bodies.left(call.body(), call.body(), true);
        millis.addAndGet(60_000);
    }

    private static String code(Result<?> result) {
        return result.error().code();
    }

    @Test
    void aNameStaysOverARestartAndOnEveryBody() {
        own(1);
        Individual rex = named("  Rex ");
        summons.call(ANA, rex.id());
        summons.forget(ANA);
        start();
        summons.call(ANA, rex.id());

        assertThat(summons.of(ANA)).extracting(Individual::name).containsExactly("Rex");
        assertThat(spawned).extracting(Summoner.Call::name).containsExactly("Rex", "Rex");
        assertThat(spawned).extracting(Summoner.Call::body).doesNotHaveDuplicates();
        assertThat(spawned).extracting(Summoner.Call::record).containsOnly(rex.id());
    }

    @Test
    void aNameIsOneShortLineWithoutMarkup() {
        own(1);

        for (String bad : new String[] {"", "   ", "a".repeat(33), "two\nlines", "<b>Rex</b>", "{Rex}", null}) {
            assertThat(code(summons.name(ANA, "wolf", bad))).isEqualTo("Individual.BadName");
        }
        assertThat(summons.name(ANA, "wolf", "Zé d'Água II.").isSuccess()).isTrue();
        assertThat(code(summons.rename(ANA, summons.of(ANA).get(0).id(), "<Rex>")))
                .isEqualTo("Individual.BadName");
    }

    @Test
    void onlyOwnedSummonsCanBeNamed() {
        assertThat(code(summons.name(ANA, "wolf", "Rex"))).isEqualTo("Individual.NoneToName");
        assertThat(code(summons.name(ANA, "cat", "Rex"))).isEqualTo("Summon.Unknown");
        own(1);
        named("Rex");
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.NoneToName");
    }

    @Test
    void twoCallsMakeOneBodyAndAnUnloadedOneIsReplacedNotDoubled() {
        own(1);
        Individual rex = named("Rex");
        summons.call(ANA, rex.id());
        assertThat(code(summons.call(ANA, rex.id()))).isEqualTo("Individual.AlreadyOut");

        unload(spawned.get(0));
        assertThat(summons.call(ANA, rex.id()).isSuccess()).isTrue();
        assertThat(bodies.out(ANA, "wolf")).hasSize(1);
        assertThat(bodies.arrived(spawned.get(0).body(), rex.id(), false, "home", new Object(), UUID.randomUUID()))
                .isEqualTo(Bodies.Verdict.REMOVE);
    }

    @Test
    void anUnloadedUnnamedOneIsReplacedAndNeverCostsAnOwnedOne() {
        own(1);
        summons.call(ANA, "wolf");
        assertThat(code(summons.call(ANA, "wolf"))).isEqualTo("Summon.NotOwned");

        unload(spawned.get(0));
        assertThat(summons.call(ANA, "wolf").isSuccess()).isTrue();

        assertThat(bodies.out(ANA, "wolf")).hasSize(1);
        assertThat(summons.owned(ANA)).containsEntry("wolf", 1);
    }

    @Test
    void namedOnesKeepTheirPlaceAndCallingTheKindFillsTheRest() {
        own(2);
        Individual rex = named("Rex");

        summons.call(ANA, "wolf");
        summons.call(ANA, "wolf");
        assertThat(code(summons.call(ANA, "wolf"))).isEqualTo("Summon.NotOwned");

        assertThat(spawned).extracting(Summoner.Call::record).containsExactly(null, rex.id());
    }

    @Test
    void namingWhileAllAreOutTakesAnUnnamedBodyBack() {
        own(1);
        summons.call(ANA, "wolf");

        Individual rex = named("Rex");

        assertThat(bodies.out(ANA, "wolf")).isEmpty();
        assertThat(summons.call(ANA, rex.id()).isSuccess()).isTrue();
    }

    @Test
    void nothingIsSpawnedWhenTheRecordCannotBeSaved() {
        own(2);
        Individual rex = named("Rex");
        disk = false;

        assertThat(code(summons.call(ANA, rex.id()))).isEqualTo("Individual.NotSaved");
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.NotSaved");
        assertThat(code(summons.release(ANA, rex.id()))).isEqualTo("Individual.NotSaved");
        assertThat(spawned).isEmpty();
        assertThat(summons.of(ANA)).containsExactly(rex);
    }

    @Test
    void afterAFailedSpawnTheRecordIsAway() {
        own(1);
        Individual rex = named("Rex");
        room = false;

        assertThat(code(summons.call(ANA, rex.id()))).isEqualTo("Summon.CannotSpawn");

        assertThat(files.get(rex.id()).body()).isNull();
        assertThat(bodies.out(ANA, "wolf")).isEmpty();
    }

    @Test
    void onlyTheOwnerChangesARecordAndReleasingKeepsTheSummon() {
        own(1);
        Individual rex = named("Rex");
        summons.call(ANA, rex.id());

        assertThat(code(summons.rename(BO, rex.id(), "Mine"))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.call(BO, rex.id()))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.sendAway(BO, rex.id()))).isEqualTo("Individual.Unknown");
        assertThat(code(summons.release(BO, rex.id()))).isEqualTo("Individual.Unknown");

        assertThat(summons.release(ANA, rex.id()).isSuccess()).isTrue();
        assertThat(files).isEmpty();
        assertThat(bodies.out(ANA, "wolf")).isEmpty();
        assertThat(summons.owned(ANA)).containsEntry("wolf", 1);
    }

    @Test
    void sendingOneAwayLeavesTheOthersOut() {
        own(2);
        Individual rex = named("Rex");
        summons.call(ANA, rex.id());
        summons.call(ANA, "wolf");

        summons.sendAway(ANA, rex.id());

        assertThat(bodies.out(ANA, "wolf")).extracting(Summoner.Out::record).containsExactly((UUID) null);
    }

    @Test
    void anAdminTakesANameAway() {
        own(1);
        Individual rex = named("Rex");

        assertThat(summons.resetName(rex.id()).value().name()).isNull();
        assertThat(files.get(rex.id()).name()).isNull();
        assertThat(summons.all()).extracting(Individual::id).containsExactly(rex.id());
    }

    @Test
    void thereIsALimitPerPlayerAndForTheServer() {
        own(3);
        named("Rex");
        perPlayer = 1;
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.Full");
        perPlayer = 30;
        server = 1;
        assertThat(code(summons.name(ANA, "wolf", "Bo"))).isEqualTo("Individual.Full");
    }

    @Test
    void modsHearWhatChanged() {
        own(1);
        Individual rex = named("Rex");
        summons.rename(ANA, rex.id(), "Max");
        summons.release(ANA, rex.id());

        assertThat(changes)
                .extracting(change -> change.kind() + " " + change.individual().name())
                .containsExactly("MADE Rex", "CHANGED Max", "ENDED Max");
        assertThat(summons.find(rex.id())).isEmpty();
    }
}
