package net.ofatech.helixcore.application.summon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.IndividualsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Locks;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.contract.ContractRules;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.contract.GearCommands;
import net.ofatech.helixcore.application.contract.GearMoves;
import net.ofatech.helixcore.application.contract.ItemTransfers;
import net.ofatech.helixcore.application.contract.MemoryContractStore;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.individual.CreatureKind;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.ports.CreatureSight;
import net.ofatech.helixcore.domain.ports.CreatureSight.Sight;
import net.ofatech.helixcore.domain.ports.IndividualStore;
import net.ofatech.helixcore.domain.ports.ItemMover;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;
import net.ofatech.helixcore.domain.ports.WildCreatures;
import net.ofatech.helixcore.infrastructure.persistence.JsonIndividualStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdoptedCreatureTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());
    private static final PlayerId BO = PlayerId.of(UUID.randomUUID());

    private final Map<UUID, Individual> files = new LinkedHashMap<>();
    private final Map<PlayerId, Summon.State> states = new HashMap<>();
    private final Map<UUID, WildCreatures.Wild> standing = new HashMap<>();
    private final Set<UUID> loaded = new HashSet<>();
    private final List<String> homes = new ArrayList<>();
    private final List<String> aims = new ArrayList<>();
    private final Map<UUID, UUID> marks = new HashMap<>();
    private final Map<UUID, Individual.Lived> givenBack = new HashMap<>();
    private final List<UUID> removed = new ArrayList<>();
    private final List<IndividualsApi.Change> changes = new ArrayList<>();
    private final List<String> calledUnderLock = new ArrayList<>();
    private final Set<UUID> taken = new HashSet<>();
    private final Set<UUID> unreadSummons = new HashSet<>();
    private final Map<UUID, IndividualStore.Owner> damaged = new HashMap<>();
    private boolean disk = true;
    private final Set<UUID> unsavable = new HashSet<>();
    private Runnable duringSave = () -> {};
    private Runnable duringRemove = () -> {};
    private boolean claims = true;
    private boolean listed = true;
    private boolean room = true;
    private int perPlayer = 30;
    private int server = 5000;
    private SummonService summons;
    private GearCommands gearCommands;

    private Instant now = Instant.parse("2026-12-25T00:00:00Z");
    private UUID lookedAt;

    private final Clock clock = new Clock() {
        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };

    private final List<String> logged = new ArrayList<>();
    private final java.util.Map<UUID, PlayerId> summoned = new java.util.HashMap<>();

    private NameCommands names() {
        return new NameCommands(summons, (player, text) -> text.format(text.fallbackText()), logged::add, clock);
    }

    private boolean unanswered;

    private final WildCreatures world = new WildCreatures() {
        @Override
        public Result<Wild> look(UUID body) {
            asked("look");
            Wild found = standing.get(body);
            return found == null || !loaded.contains(body)
                    ? Result.failure(net.ofatech.controlcore.domain.result.Error.notFound(
                            "Individual.NotThere",
                            net.ofatech.controlcore.domain.model.text.Text.key(
                                    "helixcore.refusal.creature_not_there", "")))
                    : Result.success(found.marked(marks.get(body)));
        }

        @Override
        public Optional<UUID> lookedAt(PlayerId player) {
            asked("lookedAt");
            return Optional.ofNullable(lookedAt);
        }

        @Override
        public Optional<List<UUID>> around(PlayerId player, double range) {
            return unanswered ? Optional.empty() : Optional.of(near(player, range));
        }

        @Override
        public List<UUID> near(PlayerId player, double range) {
            asked("near");
            return List.copyOf(loaded);
        }

        @Override
        public void claim(UUID body, UUID record) {
            asked("claim");
            if (claims) {
                marks.put(body, record);
            }
        }

        @Override
        public List<UUID> wanderers(BlockSpot centre, String role, int radius) {
            asked("wanderers");
            return loaded.stream()
                    .filter(body -> standing.containsKey(body)
                            && standing.get(body).role().equals(role))
                    .filter(body -> !marks.containsKey(body))
                    .toList();
        }

        @Override
        public void home(UUID body, BlockSpot at) {
            asked("home");
            homes.add(body + " " + at.x());
        }

        @Override
        public void aim(UUID body, UUID target) {
            asked("aim");
            aims.add(body + ">" + target);
        }

        @Override
        public boolean loaded(UUID body) {
            asked("loaded");
            return body != null && loaded.contains(body);
        }

        @Override
        public Optional<String> spawn(
                PlayerId owner, UUID body, UUID record, String role, String name, BooleanSupplier wanted) {
            asked("spawn");
            if (!room || !wanted.getAsBoolean()) {
                return Optional.empty();
            }
            loaded.add(body);
            marks.put(body, record);
            return Optional.of("orbis");
        }

        @Override
        public boolean stand(UUID body, UUID record, String role, BlockSpot at) {
            asked("stand");
            assertThat(files.get(record).body()).isEqualTo(body);
            if (!room) {
                return false;
            }
            loaded.add(body);
            marks.put(body, record);
            return true;
        }

        @Override
        public void rename(UUID body, String name) {
            asked("rename");
        }

        @Override
        public void remove(UUID body) {
            asked("remove");
            duringRemove.run();
            loaded.remove(body);
            removed.add(body);
        }

        @Override
        public void release(UUID body, Individual.Lived lived) {
            asked("release");
            marks.remove(body);
            givenBack.put(body, lived);
        }
    };

    private void asked(String what) {
        if (!Locks.held().isEmpty()) {
            calledUnderLock.add(what);
        }
    }

    private final IndividualStore store = new IndividualStore() {
        @Override
        public List<Individual> load() {
            return List.copyOf(files.values());
        }

        @Override
        public boolean whole() {
            return listed;
        }

        @Override
        public Map<UUID, IndividualStore.Owner> broken() {
            return Map.copyOf(damaged);
        }

        @Override
        public boolean save(Individual individual) {
            Runnable meanwhile = duringSave;
            duringSave = () -> {};
            meanwhile.run();
            if (unsavable.contains(individual.id())) {
                BROKEN_RECORD.run();
            }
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
        summons = bare();
        summons.records(
                store,
                () -> {
                    Runnable meanwhile = duringLimit;
                    duringLimit = () -> {};
                    meanwhile.run();
                    return perPlayer;
                },
                () -> server,
                Runnable::run,
                (message, error) -> logged.add(message));
        summons.wild(world, taken::contains);
        summons.register("test", 0, new Summon("wolf", "Wolf", "Wolf_Black", Optional.empty(), 3));
        summons.listen(changes::add);
        gearCommands = gearCommands();
    }

    private GearCommands gearCommands() {
        GroupService groups = new GroupService(
                TestTables.fresh(),
                new net.ofatech.helixcore.application.group.MemoryGroupStore(),
                (PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null));
        ContractService contracts = new ContractService(
                TestTables.fresh(), new MemoryContractStore(), groups, clock, (one, other) -> false);
        contracts.rules(new ContractRules() {
            @Override
            public int offerDays() {
                return 7;
            }

            @Override
            public int openAtOnce() {
                return 10;
            }

            @Override
            public boolean items() {
                return true;
            }

            @Override
            public boolean gear() {
                return false;
            }
        });
        ItemMover itemMover = new ItemMover() {
            @Override
            public CompletableFuture<Result<ItemMover.Stack>> inHand(PlayerId player, int most) {
                return CompletableFuture.completedFuture(Result.failure(
                        net.ofatech.controlcore.domain.result.Error.validation("Contract.NothingHeld", "")));
            }

            @Override
            public CompletableFuture<Boolean> take(PlayerId player, ItemMover.Stack exactly, long number) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> save(PlayerId player) {
                return CompletableFuture.completedFuture(true);
            }

            @Override
            public CompletableFuture<Optional<Long>> lastNumber(PlayerId player) {
                return CompletableFuture.completedFuture(Optional.of(0L));
            }
        };
        ItemTransfers transfers = new ItemTransfers(contracts, itemMover, Runnable::run, (message, cause) -> {});
        contracts.movesWith(transfers);
        GearMoves gear = new GearMoves(
                contracts,
                transfers,
                itemMover,
                store,
                groups,
                Runnable::run,
                (message, cause) -> {},
                item -> true,
                id -> false,
                null);
        return new GearCommands(names(), gear, store, clock, (player, text) -> {});
    }

    private SummonService bare() {
        return new SummonService(
                TestTables.fresh(),
                new Summoner() {
                    @Override
                    public java.util.Optional<PlayerId> owner(UUID body) {
                        return java.util.Optional.ofNullable(summoned.get(body));
                    }

                    @Override
                    public boolean unread(UUID body) {
                        return unreadSummons.contains(body);
                    }

                    @Override
                    public boolean spawn(PlayerId owner, Call call, BooleanSupplier wanted) {
                        return true;
                    }

                    @Override
                    public int active(PlayerId owner, String summonId) {
                        return 0;
                    }

                    @Override
                    public List<Out> out(PlayerId owner, String summonId) {
                        return List.of();
                    }

                    @Override
                    public void bind(String summonId, double leash, double sharedDamage) {}

                    @Override
                    public void passive(PlayerId owner, boolean quiet) {}

                    @Override
                    public void recall(PlayerId owner) {}

                    @Override
                    public void dismiss(PlayerId owner, UUID body) {}

                    @Override
                    public void dismiss(PlayerId owner) {}
                },
                new StateStore<Summon.State>() {
                    @Override
                    public Summon.State load(PlayerId player) {
                        return states.getOrDefault(player, Summon.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Summon.State state) {
                        states.put(player, state);
                    }

                    @Override
                    public boolean trySave(PlayerId player, Summon.State state) {
                        states.put(player, state);
                        return true;
                    }
                },
                (player, signal) -> {},
                clock);
    }

    @Test
    void aWildCreatureThatJoinsACampKeepsItsBody() {
        UUID body = boar();
        assertThat(summons.wanderer(HOME, "Boar", 16)).contains(body);
        UUID id = UUID.randomUUID();

        assertThat(summons.settle(id, CAMP, body)).isTrue();

        assertThat(summons.embody(id, HOME, "Boar")).isTrue();
        assertThat(bodyOf(id)).isEqualTo(body);
        assertThat(loaded).containsExactly(body);
        assertThat(marks).containsEntry(body, id);
        assertThat(summons.wanderer(HOME, "Boar", 16)).isEmpty();
        assertThat(summons.settle(UUID.randomUUID(), CAMP, body)).isFalse();
    }

    private final UUID friend = UUID.randomUUID();

    @Test
    void aWildCreatureThatJoinsACampKeepsItsAreaLevel() {
        UUID body = boar();
        var lived = new Individual.Lived(35, standing.get(body).lived().memory(), true);
        standing.put(body, new WildCreatures.Wild(body, "Boar", "orbis", lived));
        UUID id = UUID.randomUUID();

        assertThat(summons.settle(id, CAMP, body)).isTrue();
        assertThat(files.get(id).lived()).isEqualTo(lived);
    }

    @Test
    void aCreatureRecordKeepsItsAreaLevelWhenItsMemoryChanges() {
        UUID body = boar();
        var lived = new Individual.Lived(35, standing.get(body).lived().memory(), true);
        standing.put(body, new WildCreatures.Wild(body, "Boar", "orbis", lived));
        assertThat(summons.adopt(body, ANA).isSuccess()).isTrue();

        summons.remembers(body, CreatureMemory.EMPTY);
        assertThat(summons.lived(body)).isEqualTo(new Individual.Lived(35, CreatureMemory.EMPTY, true));

        summons.remembers(body, lived.memory());
        summons.forgotten(friend, clock.instant().plusSeconds(1));
        assertThat(summons.lived(body)).isEqualTo(new Individual.Lived(35, CreatureMemory.EMPTY, true));
    }

    @Test
    void onlyALivingMemberCloseByCountsAndAWorldThatDoesNotAnswerCountsToo() {
        Individual member = adopted(ANA);
        List<UUID> members = List.of(member.id());

        assertThat(summons.near(members, ANA, 16)).isTrue();
        assertThat(summons.near(List.of(UUID.randomUUID()), ANA, 16)).isFalse();
        loaded.remove(member.body());
        assertThat(summons.near(members, ANA, 16)).isFalse();
        loaded.add(member.body());
        summons.died(member.body());
        assertThat(summons.near(members, ANA, 16)).isFalse();
        unanswered = true;
        assertThat(summons.near(members, ANA, 16)).isTrue();
    }

    private UUID boar() {
        UUID body = UUID.randomUUID();
        var memory = new CreatureMemory(Map.of(friend, new CreatureMemory.Row(0.5, 0.2, clock.instant())));
        standing.put(body, new WildCreatures.Wild(body, "Boar", "orbis", new Individual.Lived(3, memory)));
        loaded.add(body);
        return body;
    }

    private Individual adopted(PlayerId owner) {
        return summons.adopt(boar(), owner).value();
    }

    private void failsThenThrows(java.util.function.Supplier<net.ofatech.controlcore.domain.result.Result<?>> change) {
        disk = false;
        assertThat(change.get().error().code()).isEqualTo("Individual.NotSaved");
        disk = true;
        duringSave = () -> {
            throw new IllegalStateException("thrown");
        };
        assertThatThrownBy(change::get).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aCreatureTheGameTurnedIntoAnotherOneComesBackAsThatOne() {
        Individual one = adopted(ANA);

        summons.adoptedRole(one.body(), "Tamed_Boar");

        summons.sendAway(ANA, one.id());
        assertThat(summons.call(ANA, one.id()).isSuccess()).isTrue();
        assertThat(files.get(one.id()).role()).isEqualTo("Tamed_Boar");
    }

    @Test
    void onlyWhoeverSummonedACreatureRidesIt() {
        trusted();
        feels(1, true);
        UUID horse = UUID.randomUUID();
        summoned.put(horse, ANA);

        assertThat(summons.ride(ANA, horse)).as("no trust is asked of a summon").isEqualTo(SummonService.Ride.YES);
        assertThat(summons.ride(BO, horse)).isEqualTo(SummonService.Ride.STRANGER);

        UUID unreadable = UUID.randomUUID();
        unreadSummons.add(unreadable);
        assertThat(summons.ride(ANA, unreadable)).isEqualTo(SummonService.Ride.UNREADABLE);
    }

    @Test
    void onlyTheOwnerRidesTheirOwnCreature() {
        Individual pet = adopted(ANA);

        assertThat(summons.mayRide(ANA, pet.body())).isTrue();
        assertThat(summons.mayRide(BO, pet.body())).isFalse();
    }

    @Test
    void anyMemberOfTheOwningGroupRidesAndNobodyElse() {
        Individual held = held();

        for (PlayerId member : List.of(ANA, BO, CY)) {
            assertThat(summons.mayRide(member, held.body())).as("%s", member).isTrue();
        }
        assertThat(summons.mayRide(DI, held.body())).isFalse();
        groups.leave(CY, clan);
        assertThat(summons.mayRide(CY, held.body())).isFalse();
    }

    private boolean trustOn = true;
    private boolean remembering = true;
    private Optional<SummonService.Feeling> feeling = Optional.of(new SummonService.Feeling(0.5, false));

    private void trusted() {
        summons.log(logged::add);
        summons.trust(() -> trustOn, role -> remembering, (body, rider) -> feeling);
    }

    private void feels(double familiarity, boolean hostile) {
        feeling = Optional.of(new SummonService.Feeling(familiarity, hostile));
    }

    @Test
    void theTrustedStageLetsOnAFamiliarRiderAndNotAStrangerOrAnEnemy() {
        trusted();
        UUID body = adopted(ANA).body();

        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.YES);
        feels(0.49, false);
        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.UNFAMILIAR);
        assertThat(summons.mayRide(ANA, body)).isFalse();
        feels(1, true);
        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.HOSTILE);
        assertThat(summons.ride(BO, body)).isEqualTo(SummonService.Ride.STRANGER);
        trustOn = false;
        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.YES);
    }

    @Test
    void aGroupsCreatureAsksHowWellItKnowsTheRiderThemself() {
        trusted();
        Individual held = held();
        summons.trust(
                () -> true,
                role -> true,
                (body, rider) -> Optional.of(new SummonService.Feeling(rider.equals(BO) ? 0.5 : 0, false)));

        assertThat(summons.ride(BO, held.body())).isEqualTo(SummonService.Ride.YES);
        assertThat(summons.ride(ANA, held.body())).isEqualTo(SummonService.Ride.UNFAMILIAR);
    }

    @Test
    void aKindThatRemembersNobodyIsRiddenAsBeforeAndSaidOnce() {
        trusted();
        remembering = false;
        feels(0, true);
        UUID body = adopted(ANA).body();

        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.YES);
        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.YES);
        assertThat(logged).filteredOn(line -> line.contains("Boar")).hasSize(1);
    }

    @Test
    void anUnreadableFamiliarityRefusesAndIsSaidOnce() {
        trusted();
        feeling = Optional.empty();
        UUID body = adopted(ANA).body();

        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.UNREADABLE);
        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.UNREADABLE);
        assertThat(logged).filteredOn(line -> line.contains("familiarity")).hasSize(1);
        trustOn = false;
        assertThat(summons.ride(ANA, body)).isEqualTo(SummonService.Ride.YES);
    }

    @Test
    void aRefusedRiderIsToldWhyButNotAgainStraightAway() {
        assertThat(summons.dismissal(ANA, SummonService.Ride.HOSTILE))
                .hasValueSatisfying(text -> assertThat(text.fallbackText()).contains("hostile"));
        assertThat(summons.dismissal(ANA, SummonService.Ride.HOSTILE)).isEmpty();
        assertThat(summons.dismissal(BO, SummonService.Ride.UNFAMILIAR))
                .hasValueSatisfying(text -> assertThat(text.fallbackText()).contains("well enough"));
        assertThat(summons.dismissal(CY, SummonService.Ride.UNREADABLE)).isPresent();
        assertThat(summons.dismissal(DI, SummonService.Ride.STRANGER))
                .hasValueSatisfying(text -> assertThat(text.fallbackText()).contains("someone else"));
        assertThat(summons.dismissal(DI, SummonService.Ride.STRANGER)).isEmpty();
        assertThat(summons.dismissal(DI, SummonService.Ride.YES)).isEmpty();
        now = now.plusSeconds(10);
        assertThat(summons.dismissal(ANA, SummonService.Ride.UNFAMILIAR)).isPresent();
    }

    @Test
    void aCreatureNobodyAdoptedIsAnyonesToRide() {
        UUID member = embodied();

        assertThat(summons.mayRide(BO, UUID.randomUUID())).isTrue();
        assertThat(summons.mayRide(BO, bodyOf(member))).as("a camp's member").isTrue();
    }

    @Test
    void nobodyRidesACreatureWhoseRecordCannotBeReadAndItIsLoggedOnce() {
        summons.log(logged::add);
        UUID body = UUID.randomUUID();
        UUID record = UUID.randomUUID();
        damaged.put(record, new IndividualStore.Owner(ANA.value(), null));
        start();
        summons.log(logged::add);
        summons.adoptedArrived(body, record, HOME.world());

        assertThat(summons.mayRide(ANA, body)).isFalse();
        assertThat(summons.mayRide(BO, body)).isFalse();
        assertThat(logged).filteredOn(line -> line.contains("ride")).hasSize(1);
    }

    @Test
    void nobodyRidesAGroupsCreatureWhileTheGroupCannotBeReadAndItIsLoggedOnce() {
        Individual held = held();
        // The next start cannot read the group.
        groupStore.saved = net.ofatech.helixcore.domain.model.group.SavedGroups.EMPTY;
        groupStore.unread.add(clan);
        var damagedGroups = new net.ofatech.helixcore.application.group.GroupService(
                TestTables.fresh(), groupStore, (net.ofatech.helixcore.api.PowersApi)
                        java.lang.reflect.Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {net.ofatech.helixcore.api.PowersApi.class},
                                (proxy, method, args) -> null));
        summons.groups(damagedGroups, () -> perGroup, (leader, by, creature) -> {});
        summons.log(logged::add);

        assertThat(summons.mayRide(ANA, held.body())).isFalse();
        assertThat(summons.mayRide(BO, held.body())).isFalse();
        assertThat(logged).filteredOn(line -> line.contains("ride")).hasSize(1);
    }

    @Test
    void ridingAnUnloadWhileRiddenAndTheRiderLeavingChangeNothingInTheRecord() {
        Individual pet = adopted(ANA);
        Individual before = files.get(pet.id());

        // Mounting and dismounting each take the body out and add it back; a rider who leaves dismounts.
        for (String mounted : new String[] {"Empty_Role", "Boar"}) {
            summons.bodyLeft(pet.body());
            assertThat(summons.adoptedChangedWorld(pet.body(), pet.id(), before.world()))
                    .isEqualTo(SummonService.Fate.KEEP);
            summons.adoptedRole(pet.body(), Adoptable.role(mounted, "Boar"));
        }
        // Saved while ridden, and read from disk later.
        summons.bodyLeft(pet.body());
        assertThat(summons.adoptedArrived(pet.body(), pet.id(), before.world())).isEqualTo(SummonService.Fate.KEEP);
        summons.adoptedRole(pet.body(), Adoptable.role("Empty_Role", "Boar"));
        summons.keep();

        assertThat(files.get(pet.id())).isEqualTo(before);
        assertThat(summons.find(pet.id())).contains(before);
    }

    @Test
    void theRoleOfARiddenCreatureIsNeverSaved() {
        Individual one = adopted(ANA);

        summons.adoptedRole(one.body(), "Empty_Role");

        summons.sendAway(ANA, one.id());
        assertThat(files.get(one.id()).role()).isEqualTo("Boar");
    }

    @Test
    void aCampsMemberKeepsTheRoleItsCampGaveIt() {
        UUID id = embodied();

        summons.adoptedRole(bodyOf(id), "Tamed_Boar");

        assertThat(summons.find(id).orElseThrow().role()).isEqualTo("Trork_Unarmed");
    }

    @Test
    void anAdoptedCreatureTakesOrdersButWillNotGuard() {
        Individual pet = adopted(ANA);

        assertThat(summons.order(ANA, pet.id(), net.ofatech.helixcore.domain.model.summon.Summon.Stance.PROTECT))
                .extracting(got -> got.isSuccess() ? null : got.error().code())
                .isEqualTo("Individual.CannotProtect");
        assertThat(summons.order(ANA, pet.id(), net.ofatech.helixcore.domain.model.summon.Summon.Stance.FOLLOW)
                        .isSuccess())
                .isTrue();
        assertThat(summons.stance(pet.id())).isEqualTo(net.ofatech.helixcore.domain.model.summon.Summon.Stance.FOLLOW);
    }

    private void follows(PlayerId owner, Individual one) {
        assertThat(summons.order(owner, one.id(), Summon.Stance.FOLLOW).isSuccess())
                .isTrue();
        assertThat(summons.stances().ordered()).hasSize(1);
    }

    @Test
    void releasingOneEndsItsOrder() {
        Individual pet = adopted(ANA);
        follows(ANA, pet);

        summons.release(ANA, pet.id());

        assertThat(summons.stances().ordered()).isEmpty();
    }

    @Test
    void givingOneAwayEndsTheOldOwnersOrder() {
        Individual pet = adopted(ANA);
        follows(ANA, pet);

        assertThat(summons.give(pet.id(), IndividualsApi.Recipient.player(BO)).isSuccess())
                .isTrue();

        assertThat(summons.stances().ordered()).isEmpty();
    }

    @Test
    void anAcceptedOfferEndsTheGiversOrder() {
        offers();
        Individual pet = adopted(ANA);
        follows(ANA, pet);
        summons.offer(ANA, pet.id(), IndividualsApi.Recipient.player(BO));

        assertThat(summons.accept(BO, ANA).isSuccess()).isTrue();

        assertThat(summons.stances().ordered()).isEmpty();
    }

    @Test
    void aGroupThatEndsTakesTheOrderWithIt() {
        Individual held = held();
        follows(ANA, held);

        groups.disband(ANA, clan);
        summons.keep();

        assertThat(summons.of(ANA)).extracting(Individual::id).contains(held.id());
        assertThat(summons.stances().ordered())
                .as("also for the one who inherits it")
                .isEmpty();
    }

    @Test
    void aMemberWhoLeavesNoLongerOrdersTheGroupsCreature() {
        Individual held = held();
        follows(BO, held);

        groups.leave(BO, clan);
        summons.keep();

        assertThat(summons.stances().ordered()).isEmpty();
    }

    @Test
    void aMemberWhoLosesTheRankNoLongerOrdersTheGroupsCreature() {
        Individual held = held();
        follows(BO, held);
        summons.keep();
        assertThat(summons.stances().ordered()).as("while they hold the rank").hasSize(1);

        assertThat(groups.promote(ANA, clan, BO, false).isSuccess()).isTrue();
        summons.keep();

        assertThat(groups.find(clan).orElseThrow().members()).contains(BO.value());
        assertThat(summons.stances().ordered()).isEmpty();
    }

    @Test
    void anAdoptionThatFailsOrThrowsGivesItsHeldPlaceBack() {
        perPlayer = 1;
        server = 1;
        UUID boar = boar();

        failsThenThrows(() -> summons.adopt(boar, ANA));

        assertThat(summons.adopt(boar, ANA).isSuccess()).isTrue();
    }

    @Test
    void aGiftThatFailsOrThrowsGivesTheReceiversPlaceBack() {
        Individual pet = adopted(ANA);
        perPlayer = 1;
        IndividualsApi.Recipient bo = IndividualsApi.Recipient.player(BO);

        failsThenThrows(() -> summons.give(pet.id(), bo));

        assertThat(summons.give(pet.id(), bo).isSuccess()).isTrue();
    }

    @Test
    void aRevivalThatFailsOrThrowsGivesItsHeldPlaceBack() {
        Individual pet = adopted(ANA);
        summons.died(pet.body());
        perPlayer = 1;

        failsThenThrows(() -> summons.revive(pet.id()));

        assertThat(summons.revive(pet.id()).isSuccess()).isTrue();
    }

    private static final Camp CAMP =
            Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot("orbis", 1, 70, 2));

    private List<UUID> settled(int count) {
        List<UUID> ids = summons.reserve(count).orElseThrow();
        assertThat(summons.settle(ids, CAMP)).isTrue();
        return ids;
    }

    private static final BlockSpot HOME = CAMP.centre();

    private UUID bodyOf(UUID member) {
        return files.get(member).body();
    }

    private UUID embodied() {
        UUID id = settled(1).getFirst();
        assertThat(summons.embody(id, HOME)).isTrue();
        return id;
    }

    @Test
    void aMembersBodyIsMadeAgainWhenItsCampNowHasAnotherRole() {
        UUID id = embodied();
        UUID old = bodyOf(id);

        assertThat(summons.embody(id, HOME, "Kobold")).isTrue();

        assertThat(bodyOf(id)).isNotEqualTo(old);
        assertThat(loaded).containsExactly(bodyOf(id));
        assertThat(files.get(id).role()).isEqualTo("Kobold");
        assertThat(summons.embody(id, HOME, "Kobold")).isTrue();
        assertThat(loaded).containsExactly(bodyOf(id));
    }

    @Test
    void theBodyAMemberChangedOutOfIsNoDeathHoweverTheGameReportsIt() {
        UUID id = embodied();
        UUID old = bodyOf(id);
        summons.embody(id, HOME, "Kobold");
        assertThat(summons.member(old)).as("the body changed out of").isEmpty();

        summons.bodyLeft(old);
        summons.died(old);
        assertThat(files.get(id).diedAt()).isNull();
        assertThat(summons.adoptedArrived(old, id, HOME.world(), true)).isEqualTo(SummonService.Fate.REMOVE);

        summons.died(bodyOf(id));
        assertThat(files.get(id).diedAt()).isNotNull();
    }

    /** Asks every ten seconds, as the camp's timer does, and says when it first has a body. */
    private int secondsUntilABody(UUID member) {
        for (int waited = 0; waited <= 120; waited += 10) {
            if (summons.embody(member, HOME)) {
                return waited;
            }
            now = now.plusSeconds(10);
        }
        return -1;
    }

    @Test
    void aMembersLoadedBodyIsSentHomeAndPointedAtItsAttacker() {
        UUID id = embodied();
        UUID body = bodyOf(id);
        homes.clear();
        summons.embody(id, HOME);
        UUID wolf = UUID.randomUUID();
        summons.aim(id, wolf);

        assertThat(homes).containsExactly(body + " " + HOME.x());
        assertThat(aims).containsExactly(body + ">" + wolf);
        assertThat(summons.member(body).map(Settlers.Of::member)).contains(id);
        assertThat(summons.member(wolf)).isEmpty();
        assertThat(summons.answeredFor(body))
                .as("nobody answers for a camp member")
                .isFalse();
        assertThat(calledUnderLock).isEmpty();
    }

    @Test
    void onlyACampMembersBodyIsAMemberAndOnlyWhileItHasARecord() {
        Individual pet = adopted(ANA);
        assertThat(summons.member(pet.body())).as("an adopted creature").isEmpty();

        UUID id = embodied();
        UUID body = bodyOf(id);
        assertThat(summons.delete(List.of(id))).isTrue();
        assertThat(summons.member(body)).as("deleted").isEmpty();
    }

    @Test
    void releasedAndDeletedGearRecordsAreOnlyWaitingItemsAfterRestart(@TempDir Path folder) throws Exception {
        Stored item = new Stored("removed:amulet", "{\"durability\":3}");
        UUID camp = UUID.randomUUID();
        Individual owned = equipped(ANA.value(), null, item);
        Individual unowned = equipped(null, null, item);
        Individual member = equipped(null, camp, item);
        var store = diskRecords(folder);
        for (Individual one : List.of(owned, unowned, member)) {
            assertThat(store.save(one)).isTrue();
        }
        var before = withRecords(store);
        assertThat(before.of(ANA)).containsExactly(owned);
        assertThat(before.answererOf(owned.body())).isPresent();
        assertThat(before.release(ANA, owned.id()).isSuccess()).isTrue();
        assertThat(before.releaseUnowned(unowned.id()).isSuccess()).isTrue();
        assertThat(before.delete(List.of(member.id()))).isTrue();
        assertThat(before.all()).isEmpty();

        var after = withRecords(diskRecords(folder));
        assertThat(after.all()).isEmpty();
        assertThat(after.of(ANA)).isEmpty();
        assertThat(after.reserve(3)).isPresent();
        assertThat(after.call(ANA, owned.id()).isSuccess()).isFalse();
        assertThat(after.rename(ANA, owned.id(), "Fox").isSuccess()).isFalse();
        assertThat(after.embody(member.id(), HOME)).isFalse();
        assertThat(after.adoptedArrived(member.body(), member.id(), HOME.world(), true))
                .isEqualTo(SummonService.Fate.REMOVE);
        for (Individual one : List.of(owned, unowned, member)) {
            assertThat(after.findByBody(one.body())).isEmpty();
            assertThat(after.answererOf(one.body())).isEmpty();
            var payload = com.google.gson.JsonParser.parseString(
                            java.nio.file.Files.readString(folder.resolve(one.id() + ".json")))
                    .getAsJsonObject()
                    .getAsJsonObject("data");
            assertThat(payload.get("ended").getAsBoolean()).isTrue();
            assertThat(payload.getAsJsonArray("gear")
                            .get(0)
                            .getAsJsonObject()
                            .get("data")
                            .getAsString())
                    .isEqualTo(item.data());
        }
    }

    private static Individual equipped(UUID owner, UUID camp, Stored item) {
        return new Individual(
                UUID.randomUUID(),
                owner,
                null,
                "Rex",
                UUID.randomUUID(),
                null,
                "Wolf_Black",
                HOME.world(),
                null,
                null,
                null,
                List.of(),
                Map.of(),
                0,
                camp,
                null,
                List.of(item));
    }

    @Test
    void anAdoptionTheFileRefusesByThrowingSaysSoAndLeavesNothing(@org.junit.jupiter.api.io.TempDir Path folder) {
        var saves = new TestSaves();
        var store = new JsonIndividualStore(
                file -> throwingOnWrite(saves.file(file, JsonIndividualStore.FORMAT)), folder, (text, e) -> {});
        var service = withRecords(store);

        assertThat(code(service.adopt(boar(), ANA))).isEqualTo("Individual.NotSaved");
        assertThat(service.saved()).isFalse();
        assertThat(service.all()).isEmpty();
    }

    private static Save throwingOnWrite(Save real) {
        return (Save) java.lang.reflect.Proxy.newProxyInstance(
                Save.class.getClassLoader(), new Class<?>[] {Save.class}, (proxy, method, args) -> {
                    if (method.getName().equals("write")) {
                        throw new IllegalStateException("cannot write");
                    }
                    return method.invoke(real, args);
                });
    }

    private static JsonIndividualStore diskRecords(Path folder) {
        var saves = new TestSaves();
        return new JsonIndividualStore(file -> saves.file(file, JsonIndividualStore.FORMAT), folder, (text, e) -> {});
    }

    private SummonService withRecords(IndividualStore store) {
        var service = bare();
        service.records(store, () -> 1, () -> 3, Runnable::run, (message, error) -> logged.add(message));
        service.wild(world, taken::contains);
        return service;
    }

    // Asked for every hit on the server, from every world's thread.
    @Test
    void askingWhetherABodyIsAMemberTakesNoLock() {
        UUID id = embodied();
        UUID body = bodyOf(id);
        synchronized (summons) {
            assertThat(CompletableFuture.supplyAsync(() -> summons.member(body)))
                    .succeedsWithin(Duration.ofSeconds(5));
        }
    }

    @Test
    void aMembersRecordNamesItsBodyBeforeTheBodyIsMade() {
        UUID id = embodied();

        UUID body = bodyOf(id);
        assertThat(loaded).contains(body);
        assertThat(files.get(id).world()).isEqualTo(HOME.world());
        assertThat(summons.isMember(body)).isTrue();
        assertThat(summons.embody(id, HOME)).isTrue();
        assertThat(loaded).containsExactly(body);
        assertThat(calledUnderLock).isEmpty();
    }

    @Test
    void nothingIsMadeWhileTheRecordCannotBeSaved() {
        UUID id = settled(1).getFirst();
        disk = false;

        assertThat(summons.embody(id, HOME)).isFalse();
        assertThat(loaded).isEmpty();
    }

    @Test
    void aBodyThatCouldNotBeMadeIsTriedAgainLater() {
        UUID id = settled(1).getFirst();
        room = false;
        assertThat(summons.embody(id, HOME)).isFalse();
        room = true;

        assertThat(secondsUntilABody(id)).isEqualTo(30);
        assertThat(loaded).containsExactly(bodyOf(id));
    }

    @Test
    void aLostBodyIsMadeAgainAfterAWhileAndTheOldOneGoesIfItTurnsUp() {
        UUID id = embodied();
        UUID old = bodyOf(id);
        loaded.remove(old);

        assertThat(secondsUntilABody(id)).isEqualTo(30);
        assertThat(bodyOf(id)).isNotEqualTo(old);
        assertThat(summons.adoptedArrived(old, id, HOME.world(), true)).isEqualTo(SummonService.Fate.REMOVE);
        assertThat(summons.adoptedArrived(bodyOf(id), id, HOME.world(), true)).isEqualTo(SummonService.Fate.KEEP);
    }

    @Test
    void theWaitStartsAgainAfterTheCampStoppedBeingAskedOrTheBodyWasSeen() {
        UUID id = embodied();
        UUID old = bodyOf(id);
        loaded.remove(old);
        assertThat(summons.embody(id, HOME)).isFalse();
        now = now.plusSeconds(600);
        assertThat(secondsUntilABody(id)).isEqualTo(30);

        UUID next = bodyOf(id);
        loaded.remove(next);
        summons.embody(id, HOME);
        now = now.plusSeconds(20);
        loaded.add(next);
        summons.embody(id, HOME);
        loaded.remove(next);
        now = now.plusSeconds(10);
        assertThat(secondsUntilABody(id)).isEqualTo(30);
    }

    @Test
    void aDeadMemberAndAnyOtherCreatureGetNoBody() {
        UUID id = embodied();
        summons.died(bodyOf(id));
        loaded.clear();
        Individual pet = adopted(ANA);
        loaded.clear();

        assertThat(secondsUntilABody(id)).isEqualTo(-1);
        assertThat(secondsUntilABody(pet.id())).isEqualTo(-1);
        assertThat(secondsUntilABody(UUID.randomUUID())).isEqualTo(-1);
        assertThat(loaded).isEmpty();
    }

    @Test
    void aDeletedMembersBodyIsRemovedWhenItsLandLoads() {
        UUID id = embodied();
        UUID body = bodyOf(id);
        loaded.clear();
        assertThat(summons.delete(List.of(id))).isTrue();

        assertThat(summons.adoptedArrived(body, id, HOME.world(), true)).isEqualTo(SummonService.Fate.REMOVE);
        assertThat(summons.adoptedChangedWorld(body, id, "other", true)).isEqualTo(SummonService.Fate.REMOVE);
        // An adopted creature whose record is gone stays, as before.
        assertThat(summons.adoptedArrived(boar(), UUID.randomUUID(), HOME.world(), false))
                .isEqualTo(SummonService.Fate.FREE);
    }

    @Test
    void aMembersBodyIsLeftAloneWhileItsRecordCannotBeRead() {
        UUID id = UUID.randomUUID();
        damaged.put(id, new IndividualStore.Owner(null, null));
        start();
        assertThat(summons.adoptedArrived(UUID.randomUUID(), id, HOME.world(), true))
                .isEqualTo(SummonService.Fate.NONE);

        listed = false;
        assertThat(summons.adoptedArrived(UUID.randomUUID(), UUID.randomUUID(), HOME.world(), true))
                .isEqualTo(SummonService.Fate.NONE);

        SummonService unread = bare();
        assertThat(unread.adoptedArrived(UUID.randomUUID(), UUID.randomUUID(), HOME.world(), true))
                .isEqualTo(SummonService.Fate.NONE);
    }

    @Test
    void aMembersDeathIsOnItsRecordUntilDeletedAlsoAfterARestart() {
        List<UUID> ids = settled(2);
        assertThat(summons.embody(ids.getFirst(), HOME)).isTrue();
        UUID body = bodyOf(ids.getFirst());
        summons.died(body);
        start();

        assertThat(summons.dead(CAMP.id())).containsExactly(ids.getFirst());
        assertThat(summons.dead(UUID.randomUUID())).isEmpty();
        removed.clear();
        assertThat(summons.delete(summons.dead(CAMP.id()))).isTrue();
        assertThat(summons.dead(CAMP.id())).isEmpty();
        assertThat(files).containsOnlyKeys(ids.get(1));
        // The corpse is the game's to clear.
        assertThat(removed).isEmpty();
    }

    @Test
    void aCampsMembersAreSavedRecordsThatNoPlayerAndNoGroupOwns() {
        List<UUID> ids = settled(2);

        assertThat(ids).allSatisfy(id -> {
            Individual member = files.get(id);
            assertThat(member.camp()).isEqualTo(CAMP.id());
            assertThat(member.role()).isEqualTo("Trork_Unarmed");
            assertThat(member.world()).isEqualTo("orbis");
            assertThat(member.owner()).isNull();
            assertThat(member.group()).isNull();
            assertThat(member.unowned()).isFalse();
            assertThatThrownBy(() -> member.ownedBy(ANA.value())).hasMessageContaining("that alone");
            assertThatThrownBy(() -> member.heldBy("g1", ANA.value())).hasMessageContaining("that alone");
        });
        assertThat(changes)
                .extracting(IndividualsApi.Change::kind)
                .containsExactly(IndividualsApi.Change.Kind.MADE, IndividualsApi.Change.Kind.MADE);
    }

    @Test
    void aCrashBetweenTheCampAndItsMembersIsFinishedWithoutMakingAnyTwice() {
        List<UUID> ids = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        assertThat(summons.settle(ids.subList(0, 1), CAMP)).isTrue();
        Individual first = files.get(ids.getFirst()).named("Grum");
        files.put(first.id(), first);
        start();
        changes.clear();

        assertThat(summons.settle(ids, CAMP)).isTrue();
        assertThat(files).containsOnlyKeys(ids.toArray(UUID[]::new));
        assertThat(files.get(first.id())).isEqualTo(first);
        assertThat(changes).hasSize(2);
    }

    @Test
    void reservedRoomCountsUnderTheServerLimitUntilItIsGivenBack() {
        server = 3;
        List<UUID> ids = summons.reserve(3).orElseThrow();
        assertThat(summons.reserve(1)).isEmpty();
        assertThat(summons.adopt(boar(), null).isSuccess()).isFalse();

        assertThat(summons.delete(ids.subList(0, 1))).isTrue();
        assertThat(summons.reserve(1)).isPresent();
        assertThat(summons.reserve(1)).isEmpty();
        summons.release(ids);
        start();
        server = 3;
        ids = summons.reserve(3).orElseThrow();
        summons.release(ids);
        assertThat(summons.adopt(boar(), null).isSuccess()).isTrue();
        assertThat(summons.reserve(3)).isEmpty();
        assertThat(summons.reserve(2)).isPresent();
    }

    @Test
    void aReservationBecomesItsRecordsAndIsNotCountedTwice() {
        server = 4;
        settled(2);

        assertThat(summons.reserve(2)).isPresent();
    }

    @Test
    void afterARestartTooLittleRoomMakesNoMember() {
        server = 1;

        assertThat(summons.settle(List.of(UUID.randomUUID(), UUID.randomUUID()), CAMP))
                .isFalse();
        assertThat(files).isEmpty();
        assertThat(summons.reserve(1)).isPresent();
    }

    @Test
    void aMemberThatCannotBeSavedIsSaidAndMadeByTheNextTry() {
        List<UUID> ids = summons.reserve(2).orElseThrow();
        disk = false;
        assertThat(summons.settle(ids, CAMP)).isFalse();
        disk = true;

        assertThat(summons.settle(ids, CAMP)).isTrue();
        assertThat(files).hasSize(2);
    }

    @Test
    void deletedMembersLoseTheirRecordAndBodyAndAskingAgainIsFine() {
        List<UUID> ids = settled(2);
        UUID body = UUID.randomUUID();
        files.put(ids.getFirst(), files.get(ids.getFirst()).at(body, "orbis"));
        start();
        loaded.add(body);
        changes.clear();

        disk = false;
        assertThat(summons.delete(ids)).isFalse();
        assertThat(removed).isEmpty();
        disk = true;
        assertThat(summons.delete(ids)).isTrue();
        assertThat(files).isEmpty();
        assertThat(removed).containsExactly(body);
        assertThat(changes).extracting(IndividualsApi.Change::kind).containsOnly(IndividualsApi.Change.Kind.ENDED);
        assertThat(summons.delete(ids)).isTrue();
        assertThat(calledUnderLock).isEmpty();
    }

    @Test
    void deletingACampsMembersTouchesNoOtherCreature() {
        Individual pet = adopted(ANA);

        assertThat(summons.delete(List.of(pet.id()))).isTrue();
        assertThat(files).containsKey(pet.id());
    }

    @Test
    void aMemberCannotBeAdoptedGivenReleasedOrRevived() {
        UUID id = settled(1).getFirst();
        UUID body = boar();
        files.put(id, files.get(id).at(body, "orbis"));
        start();

        assertThat(summons.isMember(body)).isTrue();
        assertThat(summons.adopt(body, ANA).isSuccess()).isFalse();
        assertThat(summons.give(id, IndividualsApi.Recipient.player(ANA))
                        .error()
                        .code())
                .isEqualTo("Individual.CampMember");
        assertThat(summons.releaseUnowned(id).isSuccess()).isFalse();
        summons.died(body);
        assertThat(summons.revive(id).error().code()).isEqualTo("Individual.CampMember");
        assertThat(files.get(id).diedAt()).isNotNull();
        assertThat(names().dead()).isEmpty();
        String said = names().handOver(ANA, id.toString(), IndividualsApi.Recipient.player(BO), "Bo");
        assertThat(said).doesNotContain("again");
        names().handOver(ANA, id.toString(), IndividualsApi.Recipient.player(BO), "Bo");
        assertThat(files.get(id).owner()).isNull();
    }

    @Test
    void adoptingKeepsWhatTheCreatureWasAndThenMarksIt() {
        UUID body = boar();

        Individual one = summons.adopt(body, ANA).value();

        assertThat(one.role()).isEqualTo("Boar");
        assertThat(one.owner()).isEqualTo(ANA.value());
        assertThat(one.world()).isEqualTo("orbis");
        assertThat(one.lived()).isEqualTo(standing.get(body).lived());
        assertThat(files.get(one.id())).isEqualTo(one);
        assertThat(marks.get(body)).isEqualTo(one.id());
        assertThat(changes).extracting(IndividualsApi.Change::kind).containsExactly(IndividualsApi.Change.Kind.MADE);
        assertThat(calledUnderLock).isEmpty();
    }

    @Test
    void anAdminReleasesAnAbsentPlayersCreatureOnTheSecondUse() {
        Individual one = adopted(ANA);
        Set<PlayerId> online = new HashSet<>(Set.of(ANA));
        NameCommands names = names();
        names.present(online::contains);
        names.players(id -> id.equals(ANA.value()) ? "Ana" : "Bo");
        String which = one.id().toString();

        assertThat(names.absentList(BO)).doesNotContain("Ana");
        assertThat(names.releaseAbsent(BO, "ana", which)).contains("is here");
        online.clear();
        assertThat(names.absentList(BO)).contains("Ana", ANA.value().toString());
        assertThat(names.releaseAbsent(BO, "nobody-by-that-name", which)).contains("no creature");
        assertThat(names.releaseAbsent(BO, "ana", which)).contains("Ana", "Use the command again");
        assertThat(summons.find(one.id())).isPresent();

        assertThat(names.releaseAbsent(BO, "ana", which)).contains("is released");
        assertThat(summons.find(one.id())).isEmpty();
        assertThat(logged)
                .anySatisfy(line -> assertThat(line)
                        .contains(one.id().toString(), BO.value().toString()));
    }

    @Test
    void anOwnerWhoCameBackKeepsTheCreature() {
        Individual one = adopted(ANA);
        NameCommands names = names();
        Set<PlayerId> online = new HashSet<>();
        names.present(online::contains);
        String shown = names.absentWarning(BO, one);
        online.add(ANA);

        assertThat(names.releaseAbsentShown(BO, one.id(), shown)).contains("is here");
        assertThat(summons.find(one.id())).isPresent();
    }

    @Test
    void aDeadCreatureCountsOnlyAgainstTheServerLimit() {
        Individual gone = adopted(ANA);
        summons.died(gone.body());
        perPlayer = 1;

        assertThat(summons.adopt(boar(), ANA).isSuccess()).isTrue();
        assertThat(code(summons.adopt(boar(), ANA))).isEqualTo("Individual.Full");
        server = 2;
        assertThat(code(summons.adopt(boar(), BO))).isEqualTo("Individual.Full");
    }

    @Test
    void adoptingIsRefusedForOneNotThereOneTakenOneWithARecordAtTheLimitsAndWithoutTheDisk() {
        assertThat(code(summons.adopt(UUID.randomUUID(), ANA))).isEqualTo("Individual.NotThere");
        UUID body = boar();
        taken.add(body);
        assertThat(code(summons.adopt(body, ANA))).isEqualTo("Individual.Taken");
        taken.clear();
        disk = false;
        assertThat(code(summons.adopt(body, ANA))).isEqualTo("Individual.NotSaved");
        assertThat(marks).isEmpty();
        disk = true;
        summons.adopt(body, ANA);
        assertThat(code(summons.adopt(body, BO))).isEqualTo("Individual.AlreadyOne");
        perPlayer = 1;
        assertThat(code(summons.adopt(boar(), ANA))).isEqualTo("Individual.Full");
        server = 1;
        assertThat(code(summons.adopt(boar(), null))).isEqualTo("Individual.Full");
        assertThat(files).hasSize(1);
    }

    @Test
    void aRestartKeepsAnAdoptedCreatureLoadedOrNot() {
        Individual loadedOne = adopted(ANA);
        Individual awayOne = adopted(ANA);
        loaded.clear();
        start();

        for (Individual one : List.of(loadedOne, awayOne)) {
            assertThat(summons.adoptedArrived(one.body(), one.id(), "orbis")).isEqualTo(SummonService.Fate.KEEP);
        }
        assertThat(summons.of(ANA)).hasSize(2);
    }

    @Test
    void aCrashBeforeTheBodyWasMarkedMarksItWhenItLoads() {
        claims = false;
        Individual one = adopted(ANA);
        start();

        assertThat(summons.adoptedArrived(one.body(), null, "orbis")).isEqualTo(SummonService.Fate.KEEP);
        assertThat(summons.adoptedArrived(one.body(), null, "another")).isEqualTo(SummonService.Fate.NONE);
        assertThat(summons.adoptedArrived(UUID.randomUUID(), null, "orbis")).isEqualTo(SummonService.Fate.NONE);
    }

    @Test
    void aDeathIsWrittenBeforeTheChunkAndTheOldBodyGoes() {
        Individual one = adopted(ANA);

        summons.died(one.body());
        start();

        assertThat(files.get(one.id()).diedAt()).isEqualTo(clock.instant());
        assertThat(files.get(one.id()).lived()).isEqualTo(one.lived());
        assertThat(summons.adoptedArrived(one.body(), one.id(), "orbis")).isEqualTo(SummonService.Fate.REMOVE);
    }

    @Test
    void aDeadOneIsNotCalledAndNothingOfItIsDeleted() {
        Individual one = adopted(ANA);
        loaded.clear();
        summons.died(one.body());

        Result<Individual> refused = summons.call(ANA, one.id());

        assertThat(code(refused)).isEqualTo("Individual.Dead");
        assertThat(refused.error().toString()).contains("its record is kept");
        assertThat(summons.sendAway(ANA, one.id()).isSuccess()).isTrue();
        assertThat(files).containsKey(one.id());
        assertThat(summons.rename(ANA, one.id(), "Tusk").value().diedAt()).isNotNull();
    }

    @Test
    void sendingItAwayAndCallingItMakesANewBodyAndOldOnesGoWhenTheyLoad() {
        Individual one = adopted(ANA);
        UUID first = one.body();
        assertThat(code(summons.call(ANA, one.id()))).isEqualTo("Individual.AlreadyOut");

        summons.sendAway(ANA, one.id());
        assertThat(removed).containsExactly(first);
        assertThat(files.get(one.id()).body()).isNull();
        Individual back = summons.call(ANA, one.id()).value();

        assertThat(back.body()).isNotNull().isNotEqualTo(first);
        assertThat(back.world()).isEqualTo("orbis");
        assertThat(summons.lived(back.body())).isEqualTo(one.lived());
        assertThat(summons.adoptedArrived(first, one.id(), "orbis")).isEqualTo(SummonService.Fate.REMOVE);
        loaded.remove(back.body());
        Individual again = summons.call(ANA, one.id()).value();
        assertThat(summons.adoptedArrived(back.body(), one.id(), "orbis")).isEqualTo(SummonService.Fate.REMOVE);
        assertThat(summons.adoptedArrived(again.body(), one.id(), "orbis")).isEqualTo(SummonService.Fate.KEEP);
        assertThat(calledUnderLock).isEmpty();
    }

    @Test
    void anOwnerWhoLeavesAndReturnsFindsTheOneCreatureAsItWas() {
        Individual one = adopted(ANA);

        summons.forget(ANA);
        summons.joined(ANA);

        assertThat(removed).isEmpty();
        assertThat(summons.adoptedArrived(one.body(), one.id(), "orbis")).isEqualTo(SummonService.Fate.KEEP);
        assertThat(code(summons.call(ANA, one.id()))).isEqualTo("Individual.AlreadyOut");
        assertThat(files).containsOnlyKeys(one.id());
    }

    @Test
    void aStopBetweenSavingItAwayAndRemovingTheBodyNeverMakesTwo() {
        Individual one = adopted(ANA);
        UUID old = one.body();
        List<UUID> savedBody = new ArrayList<>();
        duringRemove = () -> savedBody.add(files.get(one.id()).body());

        summons.sendAway(ANA, one.id());
        assertThat(savedBody).as("away is saved before the body goes").containsExactly((UUID) null);

        // The server stopped there: the chunk still holds the body.
        duringRemove = () -> {};
        loaded.add(old);
        start();
        summons.joined(ANA);

        assertThat(summons.adoptedArrived(old, one.id(), "orbis")).isEqualTo(SummonService.Fate.REMOVE);
        Individual back = summons.call(ANA, one.id()).value();
        assertThat(back.body()).isNotEqualTo(old);
        assertThat(summons.adoptedArrived(old, one.id(), "orbis")).isEqualTo(SummonService.Fate.REMOVE);
        assertThat(summons.adoptedArrived(back.body(), one.id(), "orbis")).isEqualTo(SummonService.Fate.KEEP);
        assertThat(files).containsOnlyKeys(one.id());
    }

    @Test
    void aCallThatCannotAppearLeavesItAway() {
        Individual one = adopted(ANA);
        summons.sendAway(ANA, one.id());
        room = false;

        assertThat(code(summons.call(ANA, one.id()))).isEqualTo("Summon.CannotSpawn");
        assertThat(files.get(one.id()).body()).isNull();
    }

    @Test
    void anOldBodyThatArrivesWhileTheCallIsWrittenGoesBeforeTheNewOneAppears() {
        Individual one = adopted(ANA);
        UUID old = one.body();
        loaded.remove(old);
        duringSave = () -> loaded.add(old);

        Individual out = summons.call(ANA, one.id()).value();

        assertThat(loaded).containsExactly(out.body());
    }

    @Test
    void anOldBodyThatArrivesAndACallThatThenCannotAppearLeaveItAwayNotLost() {
        Individual one = adopted(ANA);
        UUID old = one.body();
        loaded.remove(old);
        duringSave = () -> loaded.add(old);
        room = false;

        assertThat(code(summons.call(ANA, one.id()))).isEqualTo("Summon.CannotSpawn");

        assertThat(loaded).isEmpty();
        assertThat(files.get(one.id()).body()).isNull();
        assertThat(files.get(one.id()).lived()).isEqualTo(one.lived());
    }

    @Test
    void releasingGivesTheBodyBackAndAStrayOneIsFreedWhenItLoads() {
        Individual one = adopted(ANA);

        assertThat(summons.release(ANA, one.id()).isSuccess()).isTrue();

        assertThat(givenBack.get(one.body())).isEqualTo(one.lived());
        assertThat(removed).isEmpty();
        assertThat(files).isEmpty();
        assertThat(summons.adoptedArrived(one.body(), one.id(), "orbis")).isEqualTo(SummonService.Fate.FREE);
    }

    @Test
    void oneWithoutAnOwnerIsOnlyListedAndReleased() {
        Individual wild = adopted(null);
        Individual owned = adopted(ANA);

        assertThat(summons.all()).contains(wild);
        assertThat(summons.of(ANA)).containsExactly(owned);
        assertThat(summons.resetName(wild.id()).isSuccess()).isTrue();
        assertThat(code(summons.releaseUnowned(owned.id()))).isEqualTo("Individual.Unknown");
        assertThat(summons.releaseUnowned(wild.id()).isSuccess()).isTrue();
        assertThat(files).containsOnlyKeys(owned.id());
        assertThat(givenBack).containsKey(wild.body());
        assertThat(calledUnderLock).isEmpty();
    }

    @Test
    void anAdoptedCreatureTakesNoneOfTheOwnedSummonsAndIsSaidToBeOutWhenItsBodyIsLoaded() {
        summons.give(ANA, "wolf");
        Individual one = adopted(ANA);

        assertThat(summons.isOut(one)).isTrue();
        assertThat(summons.name(ANA, "wolf", "Rex").isSuccess()).isTrue();
    }

    @Test
    void aModFindsARecordByItsBody() {
        Individual one = adopted(ANA);
        IndividualsApi api = summons;

        assertThat(api.findByBody(one.body())).contains(one);
        assertThat(api.findByBody(UUID.randomUUID())).isEmpty();
        summons.release(ANA, one.id());
        assertThat(api.findByBody(one.body())).isEmpty();
    }

    @Test
    void aModAsksWhoAnswersForACreature() {
        IndividualsApi api = summons;
        UUID wolf = UUID.randomUUID();
        summoned.put(wolf, BO);
        Individual mine = adopted(ANA);
        Individual stray = summons.adopt(boar(), null).value();

        assertThat(api.answererOf(wolf)).contains(new IndividualsApi.Answerer(BO, null));
        assertThat(api.answererOf(mine.body())).contains(new IndividualsApi.Answerer(ANA, null));
        assertThat(api.answererOf(stray.body())).isEmpty();
        assertThat(api.answererOf(UUID.randomUUID())).isEmpty();

        summons.bodyLeft(mine.body());

        assertThat(api.answererOf(mine.body())).as("not loaded").contains(new IndividualsApi.Answerer(ANA, null));
    }

    @Test
    void aCleanupIsToldWhichBodiesAreKept() {
        IndividualsApi api = summons;
        UUID wolf = UUID.randomUUID();
        summoned.put(wolf, BO);
        Individual mine = adopted(ANA);
        Individual stray = summons.adopt(boar(), null).value();
        UUID townsperson = boar();
        taken.add(townsperson);
        summons.bodyLeft(mine.body());

        assertThat(api.keeps(wolf)).as("a summon").isTrue();
        assertThat(api.keeps(mine.body())).as("a pet that is not loaded").isTrue();
        assertThat(api.keeps(stray.body()))
                .as("a creature of nobody with a record")
                .isTrue();
        assertThat(api.keeps(townsperson)).as("a townsperson or rival").isTrue();
        assertThat(api.keeps(boar())).as("a wild one").isFalse();

        UUID player = boar();
        summons.players(player::equals);
        assertThat(api.keeps(player)).as("a player's body").isTrue();
        assertThat(api.keeps(boar())).as("still a wild one").isFalse();
    }

    @Test
    void aBodyWhoseRecordCannotBeReadIsKeptFromCleanups() {
        UUID record = UUID.randomUUID();
        damaged.put(record, new IndividualStore.Owner(null, null));
        start();
        UUID pet = boar();
        UUID summon = boar();
        UUID member = boar();
        unreadSummons.add(summon);
        assertThat(summons.keeps(pet)).isFalse();

        summons.adoptedArrived(pet, record, "orbis");
        listed = false;
        summons.adoptedArrived(member, UUID.randomUUID(), "orbis", true);

        assertThat(summons.keeps(pet)).as("its file is damaged").isTrue();
        assertThat(summons.keeps(summon)).as("a summon with a damaged file").isTrue();
        assertThat(summons.keeps(member))
                .as("a member whose record may be unseen")
                .isTrue();
    }

    @Test
    void aCampMembersBodyIsKept() {
        UUID body = bodyOf(embodied());

        assertThat(summons.keeps(body)).isTrue();
    }

    @Test
    void aGroupAnswersForItsCreature() {
        Individual held = held();

        assertThat(summons.answererOf(held.body())).contains(new IndividualsApi.Answerer(null, clan));
    }

    @Test
    void tiesAreLinesOnTheOwnersAndTheAdminsScreen() {
        NameCommands names = names();
        names.players(id -> "Bo");
        Individual one = adopted(ANA);
        Individual other = adopted(ANA);
        summons.rename(ANA, one.id(), "Rex");
        summons.rename(ANA, other.id(), "Old");
        summons.tie(one.id(), new Individual.Tie("parent", other.id(), null));
        summons.tie(one.id(), new Individual.Tie("partner", null, BO.value()));

        var tab = net.ofatech.helixcore.application.hud.HubTabs.summons(summons, names, gearCommands);
        assertThat(tab.page(ANA).cards().toString()).contains("Parent: Old", "Partner: Bo", "Child: Rex");
        var admin = net.ofatech.helixcore.application.hud.HubTabs.namedAdmin(
                bare("admin"), names, summons, id -> "Ana", name -> null, player -> true);
        assertThat(admin.page(BO).cards().toString()).contains("Parent: Old");
    }

    @Test
    void eachCreatureCardSaysHowItIsAndWhere() {
        NameCommands names = names();
        Set<UUID> watched = new HashSet<>();
        Map<UUID, Sight> seen = new HashMap<>();
        summons.sight(new CreatureSight() {
            @Override
            public void watch(Set<UUID> bodies) {
                watched.clear();
                watched.addAll(bodies);
            }

            @Override
            public Optional<Sight> of(UUID body) {
                return Optional.ofNullable(seen.get(body));
            }
        });
        Individual one = adopted(ANA);
        UUID body = bodyOf(one.id());
        var tab = net.ofatech.helixcore.application.hud.HubTabs.summons(summons, names, gearCommands);

        summons.watch(List.of(ANA));
        assertThat(watched).containsExactly(body);
        assertThat(summons.whereabouts(files.get(one.id())).state()).isEqualTo(IndividualsApi.Whereabouts.State.HERE);
        assertThat(tab.page(ANA).cards().toString()).doesNotContain("Health", "Away.", "unloaded");

        seen.put(body, new Sight("orbis", 10, 64, -3, 40, 60));
        assertThat(tab.page(ANA).cards().toString()).contains("Health 40/60. At 10, 64, -3 in orbis.");
        assertThat(names.list(ANA)).contains("out. Health 40/60. At 10, 64, -3 in orbis.");

        loaded.remove(body);
        assertThat(tab.page(ANA).cards().toString())
                .contains("In an unloaded area.")
                .doesNotContain("Health");
        assertThat(names.list(ANA)).contains("in an unloaded area.");
        summons.watch(List.of(ANA));
        assertThat(watched).isEmpty();

        loaded.add(body);
        summons.sendAway(ANA, one.id());
        assertThat(tab.page(ANA).cards().toString()).contains("Away.");
        assertThat(names.list(ANA)).contains("), away.");
        summons.watch(List.of(ANA));
        assertThat(watched).isEmpty();

        summons.call(ANA, one.id());
        summons.died(bodyOf(one.id()));
        assertThat(tab.page(ANA).cards().toString()).contains("Dead.");
    }

    @Test
    void theScreensSayWhenCreaturesAreNotBeingSaved() {
        NameCommands names = names();
        Individual one = adopted(ANA);
        var tab = net.ofatech.helixcore.application.hud.HubTabs.summons(summons, names, gearCommands);
        disk = false;
        summons.lives(one.body(), new Individual.Lived(7, CreatureMemory.EMPTY));
        summons.keep();

        assertThat(tab.page(ANA).cards().toString()).contains("Creatures are not being saved");
        assertThat(summons.level(one.body())).hasValue(7);
        assertThat(summons.level(UUID.randomUUID())).isEmpty();
        disk = true;
        now = now.plusSeconds(31);
        summons.keep();
        assertThat(tab.page(ANA).cards().toString()).doesNotContain("not being saved");
    }

    @Test
    void aDeathWhileAnotherChangeIsBeingSavedIsNotUndone() {
        Individual one = adopted(ANA);
        List<Runnable> writer = new ArrayList<>();
        summons.keepOn(writer::add);
        duringSave = () -> summons.died(one.body());

        summons.rename(ANA, one.id(), "Tusk");
        writer.forEach(Runnable::run);

        assertThat(summons.find(one.id()).orElseThrow().diedAt()).isNotNull();
        assertThat(files.get(one.id()).diedAt()).isNotNull();
        assertThat(files.get(one.id()).name()).isEqualTo("Tusk");
    }

    @Test
    void theFirstUseShowsTheCreatureAndTheSecondAdoptsThatOne() {
        NameCommands names = names();
        UUID shown = boar();
        lookedAt = shown;

        String first = names.adopt(BO, "Ana", ANA);
        assertThat(first).contains("Boar", "level 3", "remembers 1", "Ana", "within 30 seconds");
        assertThat(files).isEmpty();
        lookedAt = null;
        String second = names.adopt(BO, "Ana", ANA);

        assertThat(second).contains("is adopted");
        assertThat(summons.of(ANA)).extracting(Individual::body).containsExactly(shown);
        assertThat(logged).anyMatch(line -> line.contains("adopted"));
    }

    @Test
    void aCreatureAdoptedForNobodyHasNoOwner() {
        NameCommands names = names();
        UUID body = boar();
        lookedAt = body;

        names.adopt(BO, "nobody", null);
        names.adopt(BO, "nobody", null);

        assertThat(files.values()).singleElement().satisfies(one -> {
            assertThat(one.body()).isEqualTo(body);
            assertThat(one.owner()).isNull();
        });
    }

    @Test
    void aShownCreatureThatChangedIsShownAgainBeforeItIsAdopted() {
        NameCommands names = names();
        UUID body = boar();
        lookedAt = body;
        names.adopt(BO, "Ana", ANA);
        standing.put(
                body, new WildCreatures.Wild(body, "Boar", "orbis", new Individual.Lived(4, CreatureMemory.EMPTY)));

        assertThat(names.adopt(BO, "Ana", ANA)).contains("level 4", "within 30 seconds");
        assertThat(files).isEmpty();
        assertThat(names.adopt(BO, "Ana", ANA)).contains("is adopted");
    }

    @Test
    void aShownCreatureThatIsGoneIsRefusedAndNoOtherIsTaken() {
        NameCommands names = names();
        UUID shown = boar();
        lookedAt = shown;
        names.adopt(BO, "Ana", ANA);
        loaded.remove(shown);
        lookedAt = boar();

        String second = names.adopt(BO, "Ana", ANA);

        assertThat(second).doesNotContain("is adopted", "within 30 seconds");
        assertThat(files).isEmpty();
    }

    @Test
    void theSecondUseCountsOnlyWithin30SecondsAndForTheSameOwner() {
        NameCommands names = names();
        lookedAt = boar();
        names.adopt(BO, "Ana", ANA);
        now = now.plusSeconds(31);
        assertThat(names.adopt(BO, "Ana", ANA)).contains("within 30 seconds");
        assertThat(names.adopt(BO, "nobody", null)).contains("Nobody will own it", "within 30 seconds");
        assertThat(files).isEmpty();
    }

    @Test
    void lookingAtAnotherWhileTheFirstStandsShowsThatOneInstead() {
        NameCommands names = names();
        lookedAt = boar();
        names.adopt(BO, "Ana", ANA);
        UUID other = boar();
        lookedAt = other;

        assertThat(names.adopt(BO, "Ana", ANA)).contains("within 30 seconds");
        assertThat(files).isEmpty();
        names.adopt(BO, "Ana", ANA);
        assertThat(summons.of(ANA)).extracting(Individual::body).containsExactly(other);
    }

    @Test
    void oneWithoutANameIsCalledByItsRoleAndIdAndTheOwnerNamesIt() {
        NameCommands names = names();
        Individual one = adopted(ANA);
        String label = "Boar " + one.id().toString().substring(0, 8);

        assertThat(names.list(ANA)).contains(label);
        assertThat(names.rename(ANA, label, "Tusk")).contains("Tusk");
        summons.died(one.body());
        assertThat(names.list(ANA)).contains("Tusk", "dead");
    }

    @Test
    void sendingAwayAndReleasingAskTwiceAndSayWhatIsLost() {
        NameCommands names = names();
        Individual one = adopted(ANA);
        String label = names.shown(ANA, one);

        assertThat(names.away(ANA, label)).contains("carries is lost", "within 30 seconds");
        assertThat(removed).isEmpty();
        names.away(ANA, label);
        assertThat(removed).containsExactly(one.body());

        assertThat(names.release(ANA, label)).contains("not given back", "within 30 seconds");
        assertThat(files).isNotEmpty();
        names.release(ANA, label);
        assertThat(files).isEmpty();
    }

    @Test
    void anAdminListsAndReleasesTheOwnerlessAskingTwice() {
        NameCommands names = names();
        Individual one = adopted(null);
        Individual owned = adopted(ANA);
        String id = one.id().toString().substring(0, 8);

        assertThat(names.adoptedList(BO))
                .contains("Boar " + id)
                .doesNotContain(owned.id().toString().substring(0, 8));
        assertThat(names.releaseUnowned(BO, id)).contains("wild", "within 30 seconds");
        assertThat(files).isNotEmpty();
        names.releaseUnowned(BO, id);
        assertThat(files).containsOnlyKeys(owned.id());
        assertThat(logged).anyMatch(line -> line.contains(one.id().toString()));
    }

    @Test
    void theScreenAdoptsOnlyWhatItShowed() {
        NameCommands names = names();
        UUID body = boar();
        String shown = names.preview(BO, body, "Ana", ANA);
        standing.put(
                body, new WildCreatures.Wild(body, "Boar", "orbis", new Individual.Lived(4, CreatureMemory.EMPTY)));

        assertThat(names.adoptShown(BO, body, "Ana", ANA, shown)).contains("level 4");
        assertThat(files).isEmpty();
        names.adoptShown(BO, body, "Ana", ANA, names.preview(BO, body, "Ana", ANA));
        assertThat(files).hasSize(1);
    }

    @Test
    void theScreenWarnsOnItsOwnCardBeforeCallingOneFromElsewhere() {
        NameCommands names = names();
        Individual one = adopted(ANA);
        loaded.remove(one.body());

        var card = net.ofatech.helixcore.application.hud.HubTabs.summons(summons, names, gearCommands)
                .page(ANA)
                .cards()
                .stream()
                .filter(found -> found.action().equals("named-call-lost|" + one.id()))
                .findFirst()
                .orElseThrow();

        assertThat(card.body()).contains("carries is lost").doesNotContain("command");
        assertThat(names.callShown(ANA, one.id().toString(), card.stakes())).contains("at your side");
    }

    private static final String DRAGON = "mymod:dragon";

    private net.ofatech.controlcore.domain.event.Subscription dragons(
            boolean returns, java.time.Duration after, boolean release) {
        return summons.register(
                "mymod",
                0,
                new CreatureKind(
                        DRAGON,
                        net.ofatech.controlcore.domain.model.text.Text.of("Dragon"),
                        "Boar",
                        returns,
                        after,
                        release));
    }

    private Individual dragon() {
        return summons.adopt(boar(), ANA, DRAGON).value();
    }

    private String admin() {
        return net.ofatech.helixcore.application.hud.HubTabs.namedAdmin(
                        bare("admin"), names(), summons, id -> "Ana", name -> null, player -> true)
                .page(BO)
                .cards()
                .toString();
    }

    private String mineScreen() {
        return net.ofatech.helixcore.application.hud.HubTabs.summons(summons, names(), gearCommands)
                .page(ANA)
                .cards()
                .toString();
    }

    @Test
    void anAdoptionAsAKindNeedsTheKindAndItsRole() {
        UUID body = boar();

        assertThat(code(summons.adopt(body, ANA, DRAGON))).isEqualTo("Individual.UnknownKind");
        assertThat(files).isEmpty();

        summons.register(
                "mymod",
                0,
                new CreatureKind(
                        DRAGON,
                        net.ofatech.controlcore.domain.model.text.Text.of("Dragon"),
                        "Wolf_Black",
                        true,
                        null,
                        true));
        assertThat(code(summons.adopt(body, ANA, DRAGON))).isEqualTo("Individual.WrongRole");
        assertThat(files).isEmpty();
    }

    @Test
    void aCreatureOfAKindIsSavedAndShownAsIt() {
        dragons(true, null, true);

        Individual one = dragon();

        assertThat(files.get(one.id()).kind()).isEqualTo(DRAGON);
        assertThat(names().kind(ANA, one)).isEqualTo("Dragon");
        assertThat(mineScreen()).contains("Dragon");
    }

    @Test
    void aKindThatDoesNotReturnStaysDeadForItsOwnerButNotForAdmins() {
        dragons(false, null, false);
        Individual one = dragon();
        summons.died(one.body());

        assertThat(code(summons.revive(ANA, one.id()))).isEqualTo("Individual.NoReturn");
        assertThat(mineScreen()).contains("does not come back").doesNotContain("named-revive|");
        assertThat(names().revive(ANA, one.id().toString())).contains("does not come back");
        assertThat(summons.revive(one.id()).isSuccess()).isTrue();
    }

    @Test
    void theKindsWaitReplacesTheServersAndARuleStillRunsAfter() {
        dragons(true, java.time.Duration.ofHours(7), true);
        Individual one = dragon();
        summons.died(one.body());

        assertThat(summons.terms(one.id()).value().delay()).isEqualTo(java.time.Duration.ofHours(7));
        now = now.plus(java.time.Duration.ofHours(6));
        assertThat(code(summons.revive(ANA, one.id()))).isEqualTo("Individual.TooSoon");

        summons.reviving((dead, terms) -> net.ofatech.controlcore.domain.result.Result.success(
                new IndividualsApi.Terms(terms.delay().minusHours(2), null)));
        assertThat(summons.revive(ANA, one.id()).isSuccess()).isTrue();
    }

    @Test
    void anOwnerCannotReleaseAKindThatKeepsItsCreatures() {
        dragons(true, null, false);
        Individual one = dragon();

        assertThat(code(summons.release(ANA, one.id()))).isEqualTo("Individual.NoRelease");
        assertThat(names().release(ANA, one.id().toString()))
                .contains("cannot be released")
                .doesNotContain("again");
        assertThat(mineScreen()).contains("cannot be released").doesNotContain("named-release|");
        summons.died(one.body());
        assertThat(code(summons.release(ANA, one.id()))).isEqualTo("Individual.NoRelease");
        assertThat(files).containsKey(one.id());
    }

    @Test
    void aDeadOneThatDoesNotReturnCanAlwaysBeReleased() {
        dragons(false, null, false);
        Individual one = dragon();
        assertThat(code(summons.release(ANA, one.id()))).isEqualTo("Individual.NoRelease");
        summons.died(one.body());

        assertThat(mineScreen()).contains("named-release|" + one.id());
        assertThat(summons.release(ANA, one.id()).isSuccess()).isTrue();
    }

    @Test
    void anAdminReleasesForAnAbsentOwnerWhateverTheKindSays() {
        dragons(true, null, false);
        Individual one = dragon();
        NameCommands names = names();
        names.present(player -> false);

        names.releaseAbsent(BO, ANA.value().toString(), one.id().toString());
        names.releaseAbsent(BO, ANA.value().toString(), one.id().toString());

        assertThat(files).isEmpty();
    }

    @Test
    void aCreatureWhoseKindIsGoneIsKeptUntilItIsBack() {
        var registered = dragons(true, null, false);
        Individual one = dragon();
        summons.rename(ANA, one.id(), "Puff");
        Individual dead = dragon();
        summons.died(dead.body());
        registered.close();

        assertThat(code(summons.call(ANA, one.id()))).isEqualTo("Individual.UnknownKind");
        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.UnknownKind");
        assertThat(code(summons.revive(dead.id()))).isEqualTo("Individual.UnknownKind");
        assertThat(code(summons.give(one.id(), IndividualsApi.Recipient.player(BO))))
                .isEqualTo("Individual.UnknownKind");
        assertThat(code(summons.offer(ANA, one.id(), IndividualsApi.Recipient.player(BO))))
                .isEqualTo("Individual.UnknownKind");
        assertThat(mineScreen()).contains("not installed").doesNotContain("named-revive|");
        assertThat(admin()).contains("not installed").doesNotContain("admin-revive|");
        assertThat(summons.rename(ANA, one.id(), "Puffy").isSuccess()).isTrue();
        assertThat(summons.sendAway(ANA, one.id()).isSuccess()).isTrue();
        assertThat(summons.of(ANA)).hasSize(2);

        var back = dragons(true, java.time.Duration.ZERO, false);
        assertThat(summons.revive(ANA, dead.id()).isSuccess()).isTrue();
        back.close();
        assertThat(summons.release(ANA, one.id()).isSuccess()).isTrue();
    }

    @Test
    void anOfferCannotBeAcceptedOnceTheKindIsGone() {
        var registered = dragons(true, null, true);
        Individual one = dragon();
        assertThat(summons.offer(ANA, one.id(), IndividualsApi.Recipient.player(BO))
                        .isSuccess())
                .isTrue();
        registered.close();

        assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.UnknownKind");
        assertThat(files.get(one.id()).owner()).isEqualTo(ANA.value());
    }

    @Test
    void aPressOnAButtonShownBeforeTheKindChangedIsCheckedAgain() {
        var registered = dragons(true, java.time.Duration.ZERO, true);
        Individual one = dragon();
        Individual dead = dragon();
        summons.died(dead.body());
        NameCommands names = names();
        var cards = net.ofatech.helixcore.application.hud.HubTabs.summons(summons, names, gearCommands)
                .page(ANA)
                .cards();
        String release = stakes(cards, "named-release|" + one.id());
        String revive = stakes(cards, "named-revive|" + dead.id());

        registered.close();
        assertThat(names.reviveShown(ANA, dead.id().toString(), revive)).contains("not installed");
        assertThat(files.get(dead.id()).diedAt()).isNotNull();

        dragons(true, null, false);
        assertThat(names.releaseShown(ANA, one.id().toString(), release)).contains("cannot be released");
        assertThat(files).containsKey(one.id());
    }

    private static String stakes(List<net.ofatech.helixcore.application.hud.HubSession.Card> cards, String action) {
        return cards.stream()
                .filter(card -> card.action().equals(action))
                .findFirst()
                .orElseThrow()
                .stakes();
    }

    @Test
    void aSavedCreatureKeepsItsRoleWhenItsKindChangesRole() {
        var registered = dragons(true, null, true);
        Individual one = dragon();
        registered.close();
        summons.register(
                "mymod",
                0,
                new CreatureKind(
                        DRAGON,
                        net.ofatech.controlcore.domain.model.text.Text.of("Dragon"),
                        "Wolf_Black",
                        true,
                        null,
                        true));

        summons.sendAway(ANA, one.id());
        assertThat(summons.call(ANA, one.id()).isSuccess()).isTrue();
        assertThat(files.get(one.id()).role()).isEqualTo("Boar");
    }

    @Test
    void aKindWithAMissingRoleIsReportedWithItsMod() {
        dragons(true, null, true);

        assertThat(summons.kindProblems(role -> true)).isEmpty();
        assertThat(summons.kindProblems(role -> false))
                .singleElement()
                .asString()
                .contains(DRAGON, "mymod", "Boar");
    }

    @Test
    void aBodyWhoseRecordIsDamagedOrNotOursIsNotAdoptedAgain() {
        Individual one = adopted(ANA);
        damaged.put(one.id(), new IndividualStore.Owner(ANA.value(), null));
        files.clear();
        start();

        assertThat(code(summons.adopt(one.body(), ANA))).isEqualTo("Individual.AlreadyOne");
        damaged.clear();
        assertThat(code(summons.adopt(one.body(), ANA))).isEqualTo("Individual.AlreadyOne");
        assertThat(files).isEmpty();
    }

    @Test
    void anOldBodyThatArrivesInAnotherWorldGoesAndTheRecordsOwnStays() {
        Individual one = adopted(ANA);
        loaded.remove(one.body());
        Individual again = summons.call(ANA, one.id()).value();

        assertThat(summons.adoptedChangedWorld(one.body(), one.id(), "caves")).isEqualTo(SummonService.Fate.REMOVE);
        assertThat(summons.adoptedChangedWorld(again.body(), one.id(), "caves")).isEqualTo(SummonService.Fate.KEEP);
        assertThat(summons.find(one.id()).orElseThrow().world()).isEqualTo("caves");
    }

    @Test
    void oneThatDiesWhileItIsAdoptedIsRecordedAsDead() {
        UUID body = boar();
        duringSave = () -> summons.died(body);

        Individual one = summons.adopt(body, ANA).value();

        assertThat(one.diedAt()).isNotNull();
        assertThat(files.get(one.id()).diedAt()).isNotNull();
    }

    @Test
    void oneThatDiesWhileItIsCalledDoesNotAppearAgain() {
        Individual one = adopted(ANA);
        loaded.remove(one.body());
        List<Runnable> writer = new ArrayList<>();
        summons.keepOn(writer::add);
        duringSave = () -> summons.died(one.body());

        assertThat(code(summons.call(ANA, one.id()))).isEqualTo("Individual.Dead");
        writer.forEach(Runnable::run);
        assertThat(loaded).isEmpty();
        assertThat(files.get(one.id()).diedAt()).isNotNull();
    }

    @Test
    void twoAdoptionsOrTwoCallsAtTheSameMomentMakeOneRecordAndOneBody() {
        UUID body = boar();
        List<String> second = new ArrayList<>();
        duringSave = () -> second.add(code(summons.adopt(body, BO)));
        Individual one = summons.adopt(body, ANA).value();
        assertThat(second).containsExactly("Individual.AlreadyOne");
        assertThat(files).hasSize(1);

        summons.sendAway(ANA, one.id());
        second.clear();
        duringSave = () -> second.add(code(summons.call(ANA, one.id())));
        assertThat(summons.call(ANA, one.id()).isSuccess()).isTrue();
        assertThat(second).hasSize(1);
        assertThat(loaded).hasSize(1);
    }

    @Test
    void aBodyThatMovesToAnotherWorldIsStillItAfterARestart() {
        Individual one = adopted(ANA);

        summons.adoptedMoved(one.body(), "caves");
        summons.flush(java.time.Duration.ofSeconds(5));
        start();

        assertThat(summons.adoptedArrived(one.body(), one.id(), "caves")).isEqualTo(SummonService.Fate.KEEP);
    }

    private static final PlayerId CY = PlayerId.of(UUID.randomUUID());
    private static final PlayerId DI = PlayerId.of(UUID.randomUUID());

    private final List<String> told = new ArrayList<>();
    private net.ofatech.helixcore.application.group.GroupService groups;
    private String clan;

    // Ana leads, Bo holds CREATURES, Cy is a plain member, Di is outside. The boar is the clan's.
    // As an older jar could have left one: with an owner, and dead for the revivals.
    private Individual townsperson(UUID owner, Instant diedAt) {
        Individual made = new Individual(
                UUID.randomUUID(),
                owner,
                null,
                null,
                UUID.randomUUID(),
                null,
                "Merchant_Role",
                "orbis",
                diedAt,
                null,
                null,
                null,
                Map.of(Individual.TOWNSPERSON, "merchant"),
                0,
                null,
                null,
                null);
        files.put(made.id(), made);
        return made;
    }

    @Test
    void aTownspersonIsNobodysToChange() {
        UUID living = townsperson(null, null).id();
        UUID dead = townsperson(null, now).id();
        UUID given = townsperson(ANA.value(), null).id();
        Map<UUID, Individual> before = Map.copyOf(files);
        SummonService service = withRecords(store);

        String refused = "Individual.Townsperson";
        assertThat(code(service.give(living, IndividualsApi.Recipient.player(ANA))))
                .isEqualTo(refused);
        assertThat(code(service.releaseUnowned(living))).isEqualTo(refused);
        assertThat(code(service.resetName(living))).isEqualTo(refused);
        assertThat(code(service.revive(dead))).isEqualTo(refused);
        assertThat(code(service.revive(dead, ANA))).isEqualTo(refused);
        assertThat(code(service.setField(living, Individual.TOWNSPERSON, null))).isEqualTo(refused);
        assertThat(code(service.setField(living, "mymod:mood", "glad"))).isEqualTo("");
        assertThat(code(service.rename(ANA, given, "Bob"))).isEqualTo(refused);
        assertThat(code(service.call(ANA, given))).isEqualTo(refused);
        assertThat(code(service.sendAway(ANA, given))).isEqualTo(refused);
        assertThat(code(service.order(ANA, given, Summon.Stance.NONE))).isEqualTo(refused);
        assertThat(code(service.release(ANA, given))).isEqualTo(refused);
        assertThat(code(service.offer(ANA, given, IndividualsApi.Recipient.player(BO))))
                .isEqualTo(refused);
        assertThat(files.keySet()).containsExactlyInAnyOrderElementsOf(before.keySet());
        assertThat(service.mayRide(BO, before.get(living).body())).isTrue();
    }

    private static UUID townspersonId(String resident) {
        return UUID.nameUUIDFromBytes(("resident/" + resident).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void aTownspersonGetsOneRecordHoweverOftenItIsAskedFor() {
        UUID body = UUID.randomUUID();
        loaded.add(body);
        summons.townsperson("merchant", "Merchant_Role", "orbis", body);
        summons.townsperson("merchant", "Merchant_Role", "orbis", body);

        Individual made = summons.find(townspersonId("merchant")).orElseThrow();
        assertThat(files).containsOnlyKeys(made.id());
        assertThat(made.body()).isEqualTo(body);
        assertThat(made.role()).isEqualTo("Merchant_Role");
        assertThat(made.world()).isEqualTo("orbis");
        assertThat(made.unowned()).isTrue();
        assertThat(made.name()).isNull();
        assertThat(made.fields()).containsEntry(Individual.TOWNSPERSON, "merchant");
        assertThat(marks).containsEntry(body, made.id());
        assertThat(changes).extracting(IndividualsApi.Change::kind).containsExactly(IndividualsApi.Change.Kind.MADE);
    }

    @Test
    void aTownspersonWhoseBodyIsNotLoadedIsMarkedWhenItArrives() {
        UUID body = UUID.randomUUID();
        claims = false;
        summons.townsperson("merchant", "Merchant_Role", "orbis", body);

        assertThat(summons.adoptedArrived(body, null, "orbis")).isEqualTo(SummonService.Fate.KEEP);
        assertThat(summons.recordOf(body)).map(Individual::id).contains(townspersonId("merchant"));
    }

    @Test
    void aDamagedTownspersonRecordIsNeverWrittenOver() {
        damaged.put(townspersonId("merchant"), new IndividualStore.Owner(null, null, null));
        summons = bare();
        summons.records(store, () -> perPlayer, () -> server, Runnable::run, (message, error) -> logged.add(message));
        summons.wild(world, taken::contains);

        summons.townsperson("merchant", "Merchant_Role", "orbis", UUID.randomUUID());

        assertThat(files).isEmpty();
        assertThat(marks).isEmpty();
    }

    @Test
    void aFullServerLeavesTheTownspersonWithoutARecordUntilThereIsRoom() {
        UUID body = UUID.randomUUID();
        server = 0;
        summons.townsperson("merchant", "Merchant_Role", "orbis", body);
        assertThat(files).isEmpty();

        server = 1;
        summons.townsperson("merchant", "Merchant_Role", "orbis", body);
        assertThat(files).containsOnlyKeys(townspersonId("merchant"));
    }

    @Test
    void aTownspersonWhoDiedAndWasReplacedIsNotRemovedAsOutdated() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID id = townspersonId("merchant");
        summons.townsperson("merchant", "Merchant_Role", "orbis", first);
        summons.lives(first, new Individual.Lived(3, CreatureMemory.EMPTY));
        summons.setField(id, "mymod:mood", "glad");
        summons.died(first);
        changes.clear();

        assertThat(summons.adoptedArrived(second, null, "orbis"))
                .as("before the record hears of the new body")
                .isEqualTo(SummonService.Fate.NONE);
        server = 1;
        summons.townsperson("merchant", "Merchant_Role", "orbis", second);

        Individual now = summons.find(id).orElseThrow();
        assertThat(now.body()).isEqualTo(second);
        assertThat(now.diedAt()).isNull();
        assertThat(now.lived()).as("who comes back remembers").isEqualTo(new Individual.Lived(3, CreatureMemory.EMPTY));
        assertThat(summons.lived(second)).isEqualTo(now.lived());
        assertThat(now.fields()).containsEntry("mymod:mood", "glad");
        assertThat(now.revivals())
                .as("they still drop what any townsperson does")
                .isZero();
        assertThat(files.get(id)).isEqualTo(now);
        assertThat(marks).containsEntry(second, id);
        assertThat(changes).extracting(IndividualsApi.Change::kind).containsExactly(IndividualsApi.Change.Kind.REVIVED);
        assertThat(summons.adoptedArrived(second, id, "orbis")).isEqualTo(SummonService.Fate.KEEP);
        assertThat(summons.adoptedArrived(first, id, "orbis")).isEqualTo(SummonService.Fate.REMOVE);
    }

    @Test
    void theHomesBodyWinsOverALivingRecordsBody() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID id = townspersonId("merchant");
        summons.townsperson("merchant", "Merchant_Role", "orbis", first);
        summons.lives(first, new Individual.Lived(3, CreatureMemory.EMPTY));
        changes.clear();
        server = 0;

        summons.townsperson("merchant", "Merchant_Role", "zeta", second);

        Individual now = summons.find(id).orElseThrow();
        assertThat(now.body()).isEqualTo(second);
        assertThat(now.world()).isEqualTo("zeta");
        assertThat(summons.lived(second)).isEqualTo(new Individual.Lived(3, CreatureMemory.EMPTY));
        assertThat(summons.recordOf(first)).isEmpty();
        assertThat(changes).extracting(IndividualsApi.Change::kind).containsExactly(IndividualsApi.Change.Kind.CHANGED);
    }

    @Test
    void aReturnThatCannotBeSavedLeavesTheRecordAsItWas() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID id = townspersonId("merchant");
        summons.townsperson("merchant", "Merchant_Role", "orbis", first);
        summons.died(first);
        Individual dead = summons.find(id).orElseThrow();
        changes.clear();
        disk = false;

        summons.townsperson("merchant", "Merchant_Role", "orbis", second);

        assertThat(summons.find(id)).contains(dead);
        assertThat(files.get(id)).isEqualTo(dead);
        assertThat(marks).doesNotContainKey(second);
        assertThat(changes).isEmpty();
    }

    @Test
    void theResidentsNameShowsUnlessItIsTooLongForOne() {
        UUID body = UUID.randomUUID();
        UUID id = townspersonId("merchant");
        summons.townsperson("merchant", "Merchant_Role", "orbis", body, "Ambrose the Extraordinarily Long Winded!");
        assertThat(summons.find(id).orElseThrow().name()).isNull();

        summons.townsperson("merchant", "Merchant_Role", "orbis", body, "Ambrose");
        assertThat(summons.find(id).orElseThrow().name()).isEqualTo("Ambrose");
        assertThat(files.get(id).name()).isEqualTo("Ambrose");

        summons.died(body);
        summons.townsperson("merchant", "Merchant_Role", "orbis", body, "Brose");
        assertThat(summons.find(id).orElseThrow().diedAt())
                .as("a new name does not wake the dead")
                .isNotNull();

        summons.townsperson("merchant", "Merchant_Role", "orbis", UUID.randomUUID(), "Amber");
        assertThat(summons.find(id).orElseThrow().name()).isEqualTo("Amber");
        assertThat(summons.find(id).orElseThrow().diedAt()).isNull();
        assertThat(summons.townspersonRecord("merchant")).isEqualTo(summons.find(id));
        assertThat(summons.townspersonRecord("wizard")).isEmpty();
    }

    @Test
    void aBrokenHomeLeavesTheRecordWaitingForTheNextOne() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID id = townspersonId("merchant");
        summons.townsperson("merchant", "Merchant_Role", "orbis", first);
        summons.lives(first, new Individual.Lived(3, CreatureMemory.EMPTY));

        summons.unhoused("merchant");

        Individual waiting = summons.find(id).orElseThrow();
        assertThat(waiting.body()).isNull();
        assertThat(waiting.diedAt()).isNull();
        assertThat(files.get(id)).isEqualTo(waiting);
        SummonService restarted = withRecords(store);
        for (SummonService each : List.of(summons, restarted)) {
            assertThat(each.adoptedArrived(first, id, "orbis")).isEqualTo(SummonService.Fate.REMOVE);
            assertThat(each.adoptedArrived(first, null, "orbis"))
                    .as("a body that was not loaded and never got its mark")
                    .isEqualTo(SummonService.Fate.REMOVE);
        }

        summons.townsperson("merchant", "Merchant_Role", "orbis", second);

        assertThat(summons.lived(second)).isEqualTo(new Individual.Lived(3, CreatureMemory.EMPTY));
        assertThat(summons.adoptedArrived(second, id, "orbis")).isEqualTo(SummonService.Fate.KEEP);
        assertThat(summons.adoptedArrived(first, null, "orbis"))
                .as("the old one loads only after they moved in again")
                .isEqualTo(SummonService.Fate.REMOVE);
        assertThat(code(summons.setField(id, Individual.LEFT, null))).isEqualTo("Individual.Townsperson");
    }

    @Test
    void noModCanMakeAPlayersCreatureATownsperson() {
        UUID mine = adopted(ANA).id();

        assertThat(code(summons.setField(mine, Individual.TOWNSPERSON, "merchant")))
                .isEqualTo("Individual.Townsperson");
        assertThat(summons.find(mine).orElseThrow().isTownsperson()).isFalse();
        assertThat(code(summons.rename(ANA, mine, "Bob"))).isEqualTo("");
    }

    private Individual held() {
        var powers = (net.ofatech.helixcore.api.PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.api.PowersApi.class},
                (proxy, method, args) -> null);
        groups = new net.ofatech.helixcore.application.group.GroupService(
                TestTables.fresh(), failingFor("lost"), powers);
        groups.register(new Group.Type(
                "clan",
                "Clan",
                0,
                List.of("member", "officer", "chief"),
                false,
                true,
                0,
                1,
                false,
                Map.of(Group.Permission.CREATURES, "officer", Group.Permission.INVITE, "chief")));
        clan = groups.create(ANA, "clan", "Red Clan").value().id();
        for (PlayerId member : List.of(BO, CY)) {
            groups.invite(ANA, clan, member);
            groups.accept(member, clan);
        }
        groups.promote(ANA, clan, BO, true);
        Individual held = summons.adopt(boar(), null).value().heldBy(clan, ANA.value());
        files.put(held.id(), held);
        start();
        summons.groups(
                groups,
                () -> {
                    Runnable meanwhile = duringLimit;
                    duringLimit = () -> {};
                    meanwhile.run();
                    return perGroup;
                },
                (leader, by, creature) -> told.add(
                        (leader.equals(ANA) ? "Ana" : "?") + " " + (by.equals(BO) ? "Bo" : "?") + " " + creature.id()));
        return held;
    }

    @Test
    void aHolderActsOnTheGroupsCreatureAndAMemberOrOutsiderDoesNot() {
        Individual held = held();

        for (PlayerId holder : List.of(ANA, BO)) {
            assertThat(summons.sendAway(holder, held.id()).isSuccess()).isTrue();
            assertThat(summons.call(holder, held.id()).isSuccess()).isTrue();
            assertThat(summons.rename(holder, held.id(), "Tusk").isSuccess()).isTrue();
        }
        for (var call : List.<java.util.function.Function<PlayerId, Result<Individual>>>of(
                player -> summons.sendAway(player, held.id()),
                player -> summons.call(player, held.id()),
                player -> summons.rename(player, held.id(), "Mine"),
                player -> summons.release(player, held.id()))) {
            assertThat(code(call.apply(CY))).isEqualTo("Group.NoPermission");
            assertThat(code(call.apply(DI))).isEqualTo("Individual.Unknown");
        }
        assertThat(summons.ofGroup(clan)).extracting(Individual::name).containsExactly("Tusk");
        assertThat(summons.of(ANA)).isEmpty();
    }

    @Test
    void aHoldersReleaseTellsTheLeader() {
        Individual held = held();

        assertThat(summons.release(BO, held.id()).isSuccess()).isTrue();

        assertThat(told).containsExactly("Ana Bo " + held.id());
        assertThat(files).isEmpty();
    }

    @Test
    void theLeadersOwnReleaseTellsNobody() {
        Individual held = held();

        assertThat(summons.release(ANA, held.id()).isSuccess()).isTrue();

        assertThat(told).isEmpty();
    }

    @Test
    void aGroupsCreatureIsNotOneThatBelongsToNobody() {
        Individual held = held();

        assertThat(summons.releaseUnowned(held.id()).isSuccess()).isFalse();
        assertThat(files).containsKey(held.id());
        assertThat(names().adoptedList(ANA)).doesNotContain("Boar");
    }

    @Test
    void anAdminTakesAGroupCreaturesNameAway() {
        Individual held = held();
        summons.rename(BO, held.id(), "Tusk");

        assertThat(summons.resetName(held.id()).isSuccess()).isTrue();

        assertThat(files.get(held.id()).name()).isNull();
    }

    @Test
    void twoHoldersDoNotChangeOneCreatureAtOnce() {
        Individual held = held();
        List<String> meanwhile = new ArrayList<>();
        duringSave = () -> meanwhile.add(summons.call(ANA, held.id()).error().code());

        assertThat(summons.rename(BO, held.id(), "Tusk").isSuccess()).isTrue();

        assertThat(meanwhile).containsExactly("Summon.Busy");
    }

    private final Set<PlayerId> ignoring = new HashSet<>();
    private final List<PlayerId> offered = new ArrayList<>();
    private int perGroup = 200;
    private final net.ofatech.helixcore.application.group.MemoryGroupStore groupStore =
            new net.ofatech.helixcore.application.group.MemoryGroupStore();

    private Runnable duringLimit = () -> {};

    // The group store, which cannot answer about one group.
    private net.ofatech.helixcore.domain.ports.GroupStore failingFor(String id) {
        Class<?> type = net.ofatech.helixcore.domain.ports.GroupStore.class;
        return (net.ofatech.helixcore.domain.ports.GroupStore) java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
                    if (method.getName().equals("unread") && id.equals(args[0])) {
                        BROKEN_RECORD.run();
                    }
                    return method.invoke(groupStore, args);
                });
    }

    private void offers() {
        summons.offers((player, giver) -> ignoring.contains(player), (to, giver, creature) -> offered.add(to));
    }

    // Ana's own boar, with offers wired.
    private Individual mine() {
        offers();
        return summons.adopt(boar(), ANA).value();
    }

    private static IndividualsApi.Recipient to(PlayerId player) {
        return IndividualsApi.Recipient.player(player);
    }

    private static String code(Result<?> result) {
        return result.isSuccess() ? "" : result.error().code();
    }

    @Test
    void anAcceptedOfferMovesTheCreatureOnce() {
        Individual mine = mine();

        assertThat(code(summons.offer(ANA, mine.id(), to(BO)))).isEmpty();
        assertThat(files.get(mine.id()).owner()).isEqualTo(ANA.value());
        assertThat(offered).containsExactly(BO);
        assertThat(code(summons.accept(CY, ANA))).isEqualTo("Individual.NoOffer");
        assertThat(code(summons.accept(BO, ANA))).isEmpty();

        assertThat(files.get(mine.id()).owner()).isEqualTo(BO.value());
        assertThat(files.get(mine.id()).body()).isEqualTo(mine.body());
        assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.NoOffer");
    }

    @Test
    void anOfferRunsOutAfterAMinuteAndOnlyOneIsOpen() {
        Individual mine = mine();
        Individual other = summons.adopt(boar(), ANA).value();
        summons.offer(ANA, mine.id(), to(BO));

        assertThat(code(summons.offer(ANA, other.id(), to(CY)))).isEqualTo("Individual.OfferOpen");
        now = now.plusSeconds(61);
        assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.NoOffer");
        assertThat(code(summons.offer(ANA, other.id(), to(CY)))).isEmpty();
        summons.release(ANA, other.id());
        assertThat(code(summons.offer(ANA, mine.id(), to(BO)))).isEmpty();
    }

    @Test
    void anIgnoredGiverSeesAnUnansweredOffer() {
        Individual mine = mine();
        ignoring.add(BO);

        assertThat(code(summons.offer(ANA, mine.id(), to(BO)))).isEmpty();
        assertThat(offered).isEmpty();
        assertThat(code(summons.offer(ANA, mine.id(), to(CY)))).isEqualTo("Individual.OfferOpen");
        assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.NoOffer");
    }

    @Test
    void leavingEndsAnOffer() {
        Individual mine = mine();
        for (PlayerId leaver : List.of(ANA, BO)) {
            summons.offer(ANA, mine.id(), to(BO));
            summons.forget(leaver);

            assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.NoOffer");
        }
    }

    @Test
    void limitsAndDeathAreCheckedAgainAtTheAccept() {
        Individual mine = mine();
        summons.offer(ANA, mine.id(), to(BO));
        perPlayer = 0;
        assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.Full");
        assertThat(code(summons.give(mine.id(), to(BO)))).isEqualTo("Individual.Full");
        perPlayer = 30;
        summons.died(mine.body());

        assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.NoOffer");
        assertThat(code(summons.give(mine.id(), to(BO)))).isEqualTo("Individual.Dead");
        assertThat(files.get(mine.id()).owner()).isEqualTo(ANA.value());
    }

    @Test
    void aNamedSummonStaysItsOwners() {
        offers();
        summons.give(ANA, "wolf");
        Individual wolf = summons.name(ANA, "wolf", "Rex").value();

        assertThat(code(summons.offer(ANA, wolf.id(), to(BO)))).isEqualTo("Individual.Summon");
        assertThat(code(summons.give(wolf.id(), to(BO)))).isEqualTo("Individual.Summon");
    }

    @Test
    void theMembersOfABefriendedCampCountTowardsTheGroupsLimit() {
        held();
        offers();
        Individual cys = summons.adopt(boar(), CY).value();
        var group = IndividualsApi.Recipient.group(clan);
        summons.offer(CY, cys.id(), group);
        perGroup = 4;
        summons.campMembers(id -> id.equals(clan) ? 3 : 0);

        assertThat(summons.room(clan, 1)).isFalse();
        assertThat(code(summons.accept(BO, CY))).isEqualTo("Individual.GroupFull");
        summons.campMembers(id -> 2);
        assertThat(summons.room(clan, 2)).isFalse();
        assertThat(code(summons.accept(BO, CY))).isEmpty();
    }

    @Test
    void aMemberGivesToTheGroupAndOnlyAHolderAccepts() {
        Individual held = held();
        offers();
        Individual cys = summons.adopt(boar(), CY).value();
        Individual dis = summons.adopt(boar(), DI).value();
        var group = IndividualsApi.Recipient.group(clan);

        assertThat(code(summons.offer(DI, dis.id(), group))).isEqualTo("Individual.NotMember");
        assertThat(code(summons.offer(BO, held.id(), to(CY)))).isEqualTo("Individual.GroupOwned");
        assertThat(code(summons.offer(CY, cys.id(), group))).isEmpty();
        assertThat(offered).containsExactlyInAnyOrder(ANA, BO);
        assertThat(code(summons.accept(CY, CY))).isEqualTo("Group.NoPermission");
        assertThat(code(summons.accept(DI, CY))).isEqualTo("Individual.NoOffer");
        perGroup = 1;
        assertThat(code(summons.accept(BO, CY))).isEqualTo("Individual.GroupFull");
        perGroup = 2;
        assertThat(code(summons.accept(BO, CY))).isEmpty();

        assertThat(files.get(cys.id()).group()).isEqualTo(clan);
        assertThat(files.get(cys.id()).heir()).isEqualTo(ANA.value());
        assertThat(files.get(cys.id()).owner()).isNull();
    }

    @Test
    void aModMovesAGroupsCreatureToAPlayerOrToNobody() {
        Individual held = held();
        offers();

        assertThat(code(summons.give(held.id(), to(DI)))).isEmpty();
        assertThat(files.get(held.id()).owner()).isEqualTo(DI.value());
        assertThat(files.get(held.id()).group()).isNull();
        assertThat(code(summons.give(held.id(), IndividualsApi.Recipient.nobody())))
                .isEmpty();
        assertThat(files.get(held.id()).unowned()).isTrue();
    }

    @Test
    void aCreatureIsNotGivenWhileItIsCalledAndKeepsAWorldItEntersMeanwhile() {
        Individual mine = mine();
        summons.sendAway(ANA, mine.id());
        List<String> meanwhile = new ArrayList<>();
        duringSave = () -> meanwhile.add(code(summons.give(mine.id(), to(BO))));
        Individual out = summons.call(ANA, mine.id()).value();
        assertThat(meanwhile).containsExactly("Summon.Busy");

        duringSave = () -> summons.adoptedMoved(out.body(), "nether");
        assertThat(code(summons.give(mine.id(), to(BO)))).isEmpty();

        assertThat(summons.find(mine.id()).orElseThrow().world()).isEqualTo("nether");
        assertThat(summons.find(mine.id()).orElseThrow().body()).isEqualTo(out.body());
        assertThat(removed).doesNotContain(out.body());
    }

    @Test
    void anOfferEndsWhenTheCreatureIsGivenAnotherWay() {
        Individual mine = mine();
        summons.offer(ANA, mine.id(), to(BO));
        summons.give(mine.id(), to(CY));
        summons.give(mine.id(), to(ANA));

        assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.NoOffer");
    }

    @Test
    void twoAcceptsAtOnceGiveOneOwner() {
        held();
        offers();
        Individual cys = summons.adopt(boar(), CY).value();
        summons.offer(CY, cys.id(), IndividualsApi.Recipient.group(clan));
        List<String> meanwhile = new ArrayList<>();
        duringSave = () -> meanwhile.add(code(summons.accept(ANA, CY)));

        assertThat(code(summons.accept(BO, CY))).isEmpty();

        assertThat(meanwhile).containsExactly("Summon.Busy");
    }

    @Test
    void aGiverWhoLeftTheGroupNoLongerGivesToIt() {
        held();
        offers();
        Individual cys = summons.adopt(boar(), CY).value();
        summons.offer(CY, cys.id(), IndividualsApi.Recipient.group(clan));
        groups.leave(CY, clan);

        assertThat(code(summons.accept(BO, CY))).isEqualTo("Individual.NoOffer");
    }

    @Test
    void aGroupThatEndsJustBeforeTheSaveRefusesTheGift() {
        Individual mine = mineAndTheClan();
        duringLimit = () -> groups.disband(ANA, clan);

        List<String> answer = new ArrayList<>();
        assertThatCode(() -> answer.add(code(summons.give(mine.id(), IndividualsApi.Recipient.group(clan)))))
                .doesNotThrowAnyException();
        assertThat(answer).containsExactly("Individual.GroupGone");
        assertThat(files.get(mine.id()).owner()).isEqualTo(CY.value());
    }

    @Test
    void anAdminReleaseDoesNotCrossAGive() {
        Individual mine = mineAndTheClan();
        summons.give(mine.id(), IndividualsApi.Recipient.nobody());
        List<String> meanwhile = new ArrayList<>();
        duringLimit = () -> meanwhile.add(code(summons.releaseUnowned(mine.id())));

        assertThat(code(summons.give(mine.id(), to(DI)))).isEmpty();

        assertThat(meanwhile).containsExactly("Summon.Busy");
        assertThat(files.get(mine.id()).owner()).isEqualTo(DI.value());
    }

    @Test
    void aGroupThatEndsLeavesItsCreaturesToItsLastLeader() {
        Individual held = held();
        summons.keep();
        assertThat(files.get(held.id()).group()).isEqualTo(clan);
        groups.disband(ANA, clan);
        perPlayer = 0;

        summons.keep();

        assertThat(files.get(held.id()).owner()).isEqualTo(ANA.value());
        assertThat(files.get(held.id()).group()).isNull();
        assertThat(files.get(held.id()).heir()).isNull();
    }

    @Test
    void aGroupDisbandAndAdminNameResetKeepGearAfterRestart(@TempDir Path folder) {
        held();
        Stored item = new Stored("removed:amulet", "{\"durability\":3}");
        Individual creature = equipped(null, null, item).heldBy(clan, ANA.value());
        var store = diskRecords(folder);
        assertThat(store.save(creature)).isTrue();
        var service = withRecords(store);
        service.groups(groups, () -> 3, (leader, by, released) -> {});

        assertThat(groups.disband(ANA, clan).isSuccess()).isTrue();
        service.keep();
        assertThat(service.resetName(creature.id()).isSuccess()).isTrue();

        var restarted = withRecords(diskRecords(folder));
        assertThat(restarted.of(ANA)).singleElement().satisfies(found -> {
            assertThat(found.id()).isEqualTo(creature.id());
            assertThat(found.group()).isNull();
            assertThat(found.name()).isNull();
            assertThat(found.gear()).containsExactly(item);
        });
    }

    @Test
    void aGroupThatEndsWhileAKindIsMissingStillHandsItsCreaturesOn() {
        mineAndTheClan(); // makes the clan, and a new service: kinds are registered after
        var registered = dragons(true, null, false);
        Individual alive = dragon();
        Individual dead = dragon();
        summons.give(alive.id(), IndividualsApi.Recipient.group(clan));
        summons.give(dead.id(), IndividualsApi.Recipient.group(clan));
        summons.died(files.get(dead.id()).body());
        summons.keep();
        assertThat(files.get(dead.id()).group()).isEqualTo(clan);
        registered.close();

        groups.transfer(ANA, clan, BO);
        summons.keep();
        assertThat(files.get(alive.id()).heir()).isEqualTo(BO.value());
        groups.disband(BO, clan);
        summons.keep();

        for (UUID id : List.of(alive.id(), dead.id())) {
            assertThat(files.get(id).group()).isNull();
            assertThat(files.get(id).owner()).isEqualTo(BO.value());
            assertThat(files.get(id).kind()).isEqualTo(DRAGON);
        }
    }

    @Test
    void theHeirFollowsTheLeaderAlsoAfterACrash() {
        Individual held = held();
        groups.transfer(ANA, clan, BO);
        start();
        summons.groups(groups, () -> perGroup, (leader, by, creature) -> {});

        summons.keep();

        assertThat(files.get(held.id()).heir()).isEqualTo(BO.value());
        assertThat(files.get(held.id()).group()).isEqualTo(clan);
    }

    @Test
    void aLeaderWhoChangedAndEndedTheGroupAtOnceGetsTheCreature() {
        Individual held = held();
        groups.transfer(ANA, clan, BO);
        groups.disband(BO, clan);

        summons.keep();

        assertThat(files.get(held.id()).owner()).isEqualTo(BO.value());
    }

    @Test
    void aCreatureSavedIntoAGroupThatJustEndedGoesToTheHeir() {
        Individual mine = mineAndTheClan();
        duringSave = () -> groups.disband(ANA, clan);
        summons.give(mine.id(), IndividualsApi.Recipient.group(clan));

        summons.keep();

        assertThat(files.get(mine.id()).owner()).isEqualTo(ANA.value());
        assertThat(files.get(mine.id()).group()).isNull();
    }

    @Test
    void aFailedSaveOfTheHandOverIsTriedAgain() {
        Individual held = held();
        groups.disband(ANA, clan);
        disk = false;
        summons.keep();
        disk = true;
        summons.keep();
        assertThat(files.get(held.id()).group()).isEqualTo(clan);
        now = now.plusSeconds(31);

        summons.keep();

        assertThat(files.get(held.id()).owner()).isEqualTo(ANA.value());
    }

    @Test
    void aGroupThatCannotBeReadKeepsItsCreatures() {
        Individual held = held();
        groupStore.unread.add("damaged");
        files.put(held.id(), held.heldBy("damaged", ANA.value()));
        start();
        summons.groups(groups, () -> perGroup, (leader, by, creature) -> {});

        summons.keep();

        assertThat(files.get(held.id()).group()).isEqualTo("damaged");
    }

    // Cy's own boar, beside the clan.
    private Individual mineAndTheClan() {
        held();
        offers();
        return summons.adopt(boar(), CY).value();
    }

    private static Individual.Tie to(String kind, Individual other) {
        return new Individual.Tie(kind, other.id(), null);
    }

    private static IndividualsApi.Tied seen(String kind, Individual other, boolean theirs) {
        return new IndividualsApi.Tied(to(kind, other), theirs, false);
    }

    @Test
    void aTieIsStoredOnOneRecordAndSeenFromBoth() {
        Individual calf = adopted(ANA);
        Individual cow = adopted(ANA);

        assertThat(code(summons.tie(calf.id(), to("parent", cow)))).isEmpty();
        assertThat(code(summons.tie(cow.id(), to("child", calf)))).isEmpty();

        assertThat(files.get(calf.id()).ties()).containsExactly(to("parent", cow));
        assertThat(files.get(cow.id()).ties()).isEmpty();
        assertThat(summons.ties(calf.id())).containsExactly(seen("parent", cow, false));
        assertThat(summons.ties(cow.id())).containsExactly(seen("child", calf, true));
    }

    @Test
    void aModsKindKeepsItsDirection() {
        Individual horse = adopted(ANA);
        Individual cart = adopted(ANA);
        summons.tie(horse.id(), to("farm:pulls", cart));

        assertThat(summons.ties(cart.id())).containsExactly(seen("farm:pulls", horse, true));
        summons.tie(cart.id(), to("farm:pulls", horse));

        assertThat(summons.ties(cart.id()))
                .containsExactlyInAnyOrder(seen("farm:pulls", horse, false), seen("farm:pulls", horse, true));
    }

    @Test
    void aBuiltInTieIsUndoneFromEitherSide() {
        Individual calf = adopted(ANA);
        Individual cow = adopted(ANA);
        summons.tie(calf.id(), to("parent", cow));

        assertThat(code(summons.untie(cow.id(), to("child", calf)))).isEmpty();

        assertThat(summons.ties(calf.id())).isEmpty();
        assertThat(files.get(calf.id()).ties()).isEmpty();
    }

    @Test
    void wrongTiesAreRefused() {
        Individual boar = adopted(ANA);
        Individual other = adopted(ANA);

        assertThat(code(summons.tie(boar.id(), to("friend", other)))).isEqualTo("Individual.Tie");
        assertThat(code(summons.tie(boar.id(), to("partner", boar)))).isEqualTo("Individual.Tie");
        assertThat(code(summons.tie(boar.id(), new Individual.Tie("partner", UUID.randomUUID(), null))))
                .isEqualTo("Individual.Unknown");
        assertThat(code(summons.tie(boar.id(), new Individual.Tie("partner", null, DI.value()))))
                .isEmpty();
    }

    @Test
    void aTieToAReleasedCreatureIsGoneAndOneToADamagedRecordIsKeptAsUnknown() {
        Individual calf = adopted(ANA);
        Individual cow = adopted(ANA);
        Individual bull = adopted(ANA);
        summons.tie(calf.id(), to("parent", cow));
        summons.tie(calf.id(), to("parent", bull));
        files.remove(bull.id());
        damaged.put(bull.id(), new IndividualStore.Owner(null, null));
        start();

        summons.release(ANA, cow.id());

        assertThat(summons.ties(calf.id())).containsExactly(new IndividualsApi.Tied(to("parent", bull), false, true));
        summons.rename(ANA, calf.id(), "Calf");
        assertThat(files.get(calf.id()).ties()).containsExactly(to("parent", bull));
    }

    @Test
    void aModsFieldsAreBoundedPerMod() {
        Individual boar = adopted(ANA);

        assertThat(code(summons.setField(boar.id(), "colour", "red"))).isEqualTo("Individual.Field");
        assertThat(code(summons.setField(boar.id(), "farm:colour", "x".repeat(257))))
                .isEqualTo("Individual.Field");
        for (int i = 0; i < 16; i++) {
            assertThat(code(summons.setField(boar.id(), "farm:" + i, "x".repeat(256))))
                    .isEmpty();
        }
        assertThat(code(summons.setField(boar.id(), "farm:more", "1"))).isEqualTo("Individual.Field");
        assertThat(code(summons.setField(boar.id(), "farm:3", "changed"))).isEmpty();
        assertThat(code(summons.setField(boar.id(), "other:more", "1"))).isEmpty();
        assertThat(summons.field(boar.id(), "farm:3")).contains("changed");
        summons.setField(boar.id(), "farm:3", null);

        assertThat(summons.field(boar.id(), "farm:3")).isEmpty();
        assertThat(files.get(boar.id()).fields()).hasSize(16);
    }

    private static final Runnable BROKEN_RECORD = () -> {
        throw new IllegalStateException("this record cannot be written");
    };

    @Test
    void oneFailingRecordDoesNotStopTheHandOverOfTheOthers() {
        Individual held = held();
        Individual other = summons.adopt(boar(), null).value();
        summons.give(other.id(), IndividualsApi.Recipient.group(clan));
        groups.disband(ANA, clan);
        duringSave = BROKEN_RECORD;

        assertThatCode(summons::keep).doesNotThrowAnyException();

        assertThat(List.of(held.id(), other.id()))
                .filteredOn(id -> ANA.value().equals(files.get(id).owner()))
                .hasSize(1);
        now = now.plusSeconds(31);
        summons.keep();
        assertThat(files.get(held.id()).owner()).isEqualTo(ANA.value());
        assertThat(files.get(other.id()).owner()).isEqualTo(ANA.value());
    }

    @Test
    void oneFailingRecordDoesNotStopTheWritingOfTheOthers() {
        List<Runnable> writer = new ArrayList<>();
        Individual one = adopted(ANA);
        Individual two = adopted(ANA);
        summons.keepOn(writer::add);
        summons.died(one.body());
        summons.died(two.body());
        duringSave = BROKEN_RECORD;

        summons.keep();
        writer.get(writer.size() - 1).run();

        assertThat(List.of(one.id(), two.id()))
                .filteredOn(id -> files.get(id).diedAt() != null)
                .hasSize(1);
        Individual three = adopted(ANA);
        duringSave = BROKEN_RECORD;
        summons.died(three.body());
        now = now.plusSeconds(31);
        assertThat(summons.flush(java.time.Duration.ofSeconds(5))).isFalse();
    }

    @Test
    void aRecordThatAlwaysFailsHoldsUpNoOtherAndIsLoggedOnce() {
        Individual held = held();
        Individual lost = summons.adopt(boar(), null).value().heldBy("lost", ANA.value());
        Individual stuck = summons.adopt(boar(), null).value().heldBy(clan, ANA.value());
        List<Individual> good = new ArrayList<>(List.of(held));
        for (int i = 0; i < 3; i++) {
            good.add(summons.adopt(boar(), null).value().heldBy(clan, ANA.value()));
        }
        Individual unwritten = adopted(ANA);
        Individual unwritable = adopted(ANA);
        files.put(lost.id(), lost);
        files.put(stuck.id(), stuck);
        good.forEach(one -> files.put(one.id(), one));
        start();
        summons.groups(groups, () -> perGroup, (leader, by, creature) -> {});
        unsavable.addAll(List.of(stuck.id(), unwritable.id()));
        groups.disband(ANA, clan);
        logged.clear();
        summons.died(unwritten.body());
        summons.died(unwritable.body());

        for (int i = 0; i < 4; i++) {
            summons.keep();
            now = now.plusSeconds(31);
        }

        assertThat(good)
                .allSatisfy(one -> assertThat(files.get(one.id()).owner()).isEqualTo(ANA.value()));
        assertThat(files.get(unwritten.id()).diedAt()).isNotNull();
        assertThat(logged)
                .filteredOn(line -> line.startsWith("Could not save the creature"))
                .hasSize(1);
    }

    @Test
    void aFailedHandOverOfACreatureThatLeftItsGroupKeepsNoOutageOpen() {
        Individual held = held();
        unsavable.add(held.id());
        groups.disband(ANA, clan);
        logged.clear();
        summons.keep();
        assertThat(logged).hasSize(1);

        unsavable.clear();
        assertThat(summons.give(held.id(), IndividualsApi.Recipient.nobody()).isSuccess())
                .isTrue();
        now = now.plusSeconds(31);
        summons.keep();
        Individual other = adopted(ANA);
        logged.clear();
        unsavable.add(other.id());
        summons.died(other.body());

        assertThat(logged).hasSize(1);
    }

    @Test
    void aNewOutageIsLoggedAgain() {
        Individual one = adopted(ANA);
        Individual two = adopted(ANA);
        logged.clear();
        unsavable.addAll(List.of(one.id(), two.id()));
        assertThatCode(() -> {
                    summons.died(one.body());
                    summons.died(two.body());
                })
                .doesNotThrowAnyException();
        assertThat(logged).hasSize(1);

        unsavable.clear();
        now = now.plusSeconds(31);
        summons.keep();
        Individual three = adopted(ANA);
        logged.clear();
        unsavable.add(three.id());
        summons.died(three.body());

        assertThat(logged).hasSize(1);
    }

    private List<String> buttons(net.ofatech.helixcore.application.hud.HubSession.Tab tab, PlayerId player) {
        return tab.page(player).cards().stream()
                .map(card -> card.button())
                .filter(button -> !button.isEmpty())
                .toList();
    }

    private String press(net.ofatech.helixcore.application.hud.HubSession.Tab tab, PlayerId player, String button) {
        var card = tab.page(player).cards().stream()
                .filter(one -> one.button().equals(button))
                .findFirst()
                .orElseThrow();
        return tab.slow(player, card.action(), card.stakes(), "")
                .orElseThrow()
                .work()
                .get();
    }

    private net.ofatech.helixcore.application.hud.HubSession.Tab bare(String id) {
        return new net.ofatech.helixcore.application.hud.HubSession.Tab() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String name() {
                return id;
            }

            @Override
            public net.ofatech.helixcore.application.hud.HubSession.Page page(PlayerId player) {
                return new net.ofatech.helixcore.application.hud.HubSession.Page("", "", "", "", List.of(), List.of());
            }

            @Override
            public String act(PlayerId player, String action) {
                return "";
            }
        };
    }

    @Test
    void aGiftToAPlayerIsAskedTwiceAndThenAccepted() {
        Individual one = adopted(ANA);
        NameCommands names = names();
        String id = one.id().toString();

        assertThat(names.give(ANA, id, to(BO), "Bo")).contains("to the player Bo", "within 30 seconds");
        assertThat(code(summons.accept(BO, ANA))).isEqualTo("Individual.NoOffer");
        assertThat(names.give(ANA, id, to(BO), "Bo")).contains("60 seconds");
        assertThat(names.accept(BO, ANA)).contains("yours now");

        assertThat(files.get(one.id()).owner()).isEqualTo(BO.value());
    }

    @Test
    void aGiftToAGroupSaysFirstThatItCannotBeTakenBack() {
        held();
        Individual mine = adopted(ANA);
        NameCommands names = names();

        String first = names.give(ANA, mine.id().toString(), IndividualsApi.Recipient.group(clan), "Red Clan");

        assertThat(first).contains("Red Clan", "cannot be taken back", "within 30 seconds");
    }

    @Test
    void aHolderReachesTheGroupsCreatureByCommand() {
        Individual held = held();
        NameCommands names = names();

        assertThat(names.list(BO)).contains(held.id().toString().substring(0, 8));
        assertThat(names.rename(BO, held.id().toString(), "Max")).contains("Max");
        assertThat(names.rename(DI, held.id().toString(), "Rex")).contains("no such creature");
    }

    @Test
    void onlyOffersThatCanBeAcceptedAreShown() {
        held();
        Individual mine = adopted(ANA);
        summons.offers((player, giver) -> ignoring.contains(player), (to, giver, creature) -> offered.add(to));
        summons.offer(ANA, mine.id(), to(DI));
        assertThat(summons.offersTo(DI)).hasSize(1);
        assertThat(summons.offersTo(CY)).isEmpty();
        ignoring.add(DI);
        assertThat(summons.offersTo(DI)).isEmpty();

        now = now.plusSeconds(61);
        summons.offer(ANA, mine.id(), IndividualsApi.Recipient.group(clan));

        assertThat(summons.offersTo(BO)).hasSize(1);
        assertThat(summons.offersTo(CY)).isEmpty();
        assertThat(summons.offersTo(ANA)).isEmpty();
    }

    @Test
    void aGiftThatCanNeverBeMadeIsRefusedAtOnce() {
        Individual held = held();

        assertThat(names().give(BO, held.id().toString(), to(CY), "Cy")).contains("only an admin can move it");
    }

    @Test
    void anAdminHandsOverOnlyWhatNoPlayerOwns() {
        Individual held = held();
        Individual mine = adopted(ANA);
        NameCommands names = names();

        assertThat(names.handOver(DI, mine.id().toString(), to(BO), "Bo")).contains("no such creature");
        assertThat(names.handOver(DI, held.id().toString(), to(CY), "Cy"))
                .contains("to the player Cy", "within 30 seconds");
        assertThat(files.get(held.id()).owner()).isNull();
        names.handOver(DI, held.id().toString(), to(CY), "Cy");

        assertThat(files.get(held.id()).owner()).isEqualTo(CY.value());
        assertThat(logged).anyMatch(line -> line.contains(held.id().toString()));
    }

    // A second group with the same name as the first, led by Bo, with Ana in it.
    private String twin() {
        groups.register(
                new Group.Type("guild", "Guild", 0, List.of("member", "chief"), false, true, 0, 1, false, Map.of()));
        String other = groups.create(BO, "guild", "Red Clan").value().id();
        groups.invite(BO, other, ANA);
        groups.accept(ANA, other);
        return other;
    }

    @Test
    void aNameThatMeansSeveralIsRefusedAndListedForTheAdmin() {
        Individual held = held();
        summons.give(held.id(), IndividualsApi.Recipient.nobody());
        String other = twin();
        NameCommands names = names();
        String id = held.id().toString();
        List<Group> all = groups.all();

        for (int press = 0; press < 2; press++) {
            assertThat(names.handOver(DI, id, "Red Clan", null, "", all))
                    .contains("More than one", "the group Red Clan, id " + clan, "the group Red Clan, id " + other);
        }
        assertThat(names.handOver(DI, id, "red clan", CY, "Red Clan", all))
                .contains("the player Red Clan, id " + CY.value(), "id " + clan, "id " + other);
        assertThat(files.get(held.id()).group()).isNull();
        assertThat(files.get(held.id()).owner()).isNull();

        // A group's id is a UUID too, so it reads as a player until the groups are looked at.
        PlayerId read = PlayerId.of(UUID.fromString(other));
        assertThat(names.handOver(DI, id, other, read, other, all)).contains("to the group Red Clan?");
        names.handOver(DI, id, other, read, other, all);
        assertThat(files.get(held.id()).group()).isEqualTo(other);
    }

    @Test
    void theAdminQuestionSaysPlayerOrGroupAndAnUnknownNameIsRefused() {
        Individual held = held();
        summons.give(held.id(), IndividualsApi.Recipient.nobody());
        NameCommands names = names();
        String id = held.id().toString();

        assertThat(names.handOver(DI, id, "Cy", CY, "Cy", groups.all())).contains("to the player Cy?");
        assertThat(names.handOver(DI, id, "Red Clan", null, "", groups.all())).contains("to the group Red Clan?");
        assertThat(names.handOver(DI, id, "nobody", null, "", groups.all())).contains("nobody's");
        assertThat(names.handOver(DI, id, "Zed", null, "", groups.all())).contains("no player or group called Zed");
    }

    @Test
    void givingToAGroupNameThatMeansTwoOfMineIsRefused() {
        held();
        String other = twin();
        Individual mine = adopted(ANA);

        assertThat(names().giveGroup(ANA, mine.id().toString(), "Red Clan", groups.all(ANA)))
                .contains("More than one", clan, other);
        assertThat(names().giveGroup(ANA, mine.id().toString(), other, groups.all(ANA)))
                .contains("to the group Red Clan?");
        assertThat(names().giveGroup(ANA, mine.id().toString(), "Zed", groups.all(ANA)))
                .contains("not in that group");
    }

    @Test
    void theHubGivesToTheGroupShownEvenWhenTheSelectionChangesBetweenPresses() {
        held();
        String other = twin();
        Individual mine = adopted(ANA);
        var tab = net.ofatech.helixcore.application.hud.HubTabs.giving(
                bare("summons"), summons, names(), groups, id -> "Ana", name -> null);
        groups.select(ANA, clan);
        var card = tab.page(ANA).cards().stream()
                .filter(one -> one.button().equals("Give to group"))
                .findFirst()
                .orElseThrow();

        groups.select(ANA, other);
        tab.slow(ANA, card.action(), card.stakes(), "").orElseThrow().work().get();
        summons.accept(BO, ANA);

        assertThat(files.get(mine.id()).group()).isEqualTo(clan);
    }

    @Test
    void theGroupTabLetsAHolderActAndAMemberOnlyLook() {
        Individual held = held();
        var tab = net.ofatech.helixcore.application.hud.HubTabs.groupCreatures(
                bare("group"), summons, names(), gearCommands, groups);

        assertThat(buttons(tab, BO)).contains("Send away", "Rename", "Release");
        assertThat(tab.page(CY).cards()).hasSize(1);
        assertThat(buttons(tab, CY)).isEmpty();
        press(tab, BO, "Release");

        assertThat(files).doesNotContainKey(held.id());
    }

    @Test
    void theSummonsTabGivesToATypedPlayerAndShowsThemTheOffer() {
        held();
        Individual mine = adopted(ANA);
        var tab = net.ofatech.helixcore.application.hud.HubTabs.giving(
                bare("summons"),
                summons,
                names(),
                groups,
                id -> id.equals(BO.value()) ? "Bo" : "Ana",
                name -> name.equals("Bo") ? BO : null);
        assertThat(buttons(tab, ANA)).containsExactly("Choose", "Give to group");

        tab.slow(ANA, "give-to", "", "Bo").orElseThrow().work().get();
        assertThat(buttons(tab, ANA)).contains("Give");
        assertThat(press(tab, ANA, "Give")).contains("60 seconds");
        press(tab, BO, "Accept");

        assertThat(files.get(mine.id()).owner()).isEqualTo(BO.value());
    }

    private final Map<PlayerId, Integer> essence = new HashMap<>();
    private Runnable beforeTake = () -> {};
    private Runnable afterTake = () -> {};

    private void revival() {
        summons.revival(
                (player, item) -> essence.getOrDefault(player, 0),
                (player, cost) -> {
                    Runnable meanwhile = beforeTake;
                    beforeTake = () -> {};
                    meanwhile.run();
                    if (essence.getOrDefault(player, 0) < cost.count()) {
                        return false;
                    }
                    essence.merge(player, -cost.count(), Integer::sum);
                    Runnable then = afterTake;
                    afterTake = () -> {};
                    then.run();
                    return true;
                },
                () -> java.time.Duration.ofMinutes(10),
                () -> Optional.of(new ItemCost("Essence", 20)));
    }

    // Ana's boar, dead long enough, and Ana with fifty essence.
    private Individual dead() {
        Individual one = adopted(ANA);
        summons.died(one.body());
        loaded.remove(one.body());
        now = now.plusSeconds(600);
        essence.put(ANA, 50);
        revival();
        return summons.find(one.id()).orElseThrow();
    }

    @Test
    void revivingTakesThePriceOnceAndBringsTheSameRecordBackWithANewBody() {
        Individual dead = dead();

        Individual back = summons.revive(ANA, dead.id()).value();

        assertThat(back.id()).isEqualTo(dead.id());
        assertThat(back.lived()).isEqualTo(dead.lived());
        assertThat(back.diedAt()).isNull();
        assertThat(back.body()).isNotEqualTo(dead.body());
        assertThat(loaded).containsExactly(back.body());
        summons.keep();
        assertThat(files.get(dead.id())).isEqualTo(back);
        assertThat(essence.get(ANA)).isEqualTo(30);
        assertThat(changes)
                .extracting(IndividualsApi.Change::kind)
                .last()
                .isEqualTo(IndividualsApi.Change.Kind.REVIVED);
        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.NotDead");
        assertThat(essence.get(ANA)).isEqualTo(30);
        assertThat(calledUnderLock).isEmpty();
    }

    @Test
    void itIsRefusedBeforeTheWaitIsOverAlsoAfterARestart() {
        Individual dead = dead();
        now = dead.diedAt().plusSeconds(599);
        start();
        revival();

        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.TooSoon");
        assertThat(essence.get(ANA)).isEqualTo(50);
        now = now.plusSeconds(1);
        assertThat(code(summons.revive(ANA, dead.id()))).isEmpty();
    }

    @Test
    void withoutThePriceItStaysDead() {
        Individual dead = dead();
        essence.put(ANA, 19);

        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.CannotPay");
        assertThat(files.get(dead.id())).isEqualTo(dead);
        assertThat(essence.get(ANA)).isEqualTo(19);
        assertThat(loaded).isEmpty();
    }

    @Test
    void whenItCannotBeSavedNothingIsTaken() {
        Individual dead = dead();
        disk = false;

        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.NotSaved");
        assertThat(essence.get(ANA)).isEqualTo(50);
        assertThat(loaded).isEmpty();
    }

    @Test
    void aCrashBeforeTheFirstSaveLeavesItDeadWithNothingTaken() {
        Individual dead = dead();
        duringSave = BROKEN_RECORD;

        assertThatThrownBy(() -> summons.revive(ANA, dead.id())).hasMessage("this record cannot be written");
        start();

        assertThat(summons.find(dead.id()).orElseThrow()).isEqualTo(dead);
        assertThat(essence.get(ANA)).isEqualTo(50);
        assertThat(loaded).isEmpty();
    }

    @Test
    void aCrashAfterSavingAndBeforePayingLeavesItAliveAndNothingTaken() {
        Individual dead = dead();
        beforeTake = BROKEN_RECORD;

        assertThatThrownBy(() -> summons.revive(ANA, dead.id())).hasMessage("this record cannot be written");
        start();

        assertThat(summons.find(dead.id()).orElseThrow().diedAt()).isNull();
        assertThat(essence.get(ANA)).isEqualTo(50);
        assertThat(code(summons.call(ANA, dead.id()))).isEmpty();
    }

    @Test
    void aCrashAfterPayingAndBeforeTheCallLeavesItAliveToBeCalled() {
        Individual dead = dead();
        afterTake = BROKEN_RECORD;

        assertThatThrownBy(() -> summons.revive(ANA, dead.id())).hasMessage("this record cannot be written");
        start();

        assertThat(summons.find(dead.id()).orElseThrow().diedAt()).isNull();
        assertThat(essence.get(ANA)).isEqualTo(30);
        assertThat(loaded).isEmpty();
        assertThat(code(summons.call(ANA, dead.id()))).isEmpty();
        assertThat(loaded).hasSize(1);
    }

    @Test
    void aRevivalWithNoWorldForItLeavesItAliveAndAway() {
        Individual dead = dead();
        room = false;

        assertThat(code(summons.revive(ANA, dead.id()))).isEmpty();

        assertThat(files.get(dead.id()).diedAt()).isNull();
        assertThat(files.get(dead.id()).body()).isNull();
        assertThat(loaded).isEmpty();
        assertThat(essence.get(ANA)).isEqualTo(30);
        room = true;
        assertThat(code(summons.call(ANA, dead.id()))).isEmpty();
    }

    @Test
    void aPlayerWhoLeavesBeforePayingFindsItStillDead() {
        Individual dead = dead();
        beforeTake = () -> essence.remove(ANA);

        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.CannotPay");
        assertThat(files.get(dead.id())).isEqualTo(dead);
        assertThat(summons.find(dead.id()).orElseThrow()).isEqualTo(dead);
        assertThat(loaded).isEmpty();
    }

    @Test
    void whenItCannotBeSavedAsDeadAgainItLivesForFreeWithNoSecondBody() {
        Individual dead = dead();
        beforeTake = () -> {
            essence.put(ANA, 0);
            disk = false;
        };

        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.CannotPay");
        disk = true;

        assertThat(essence.get(ANA)).isZero();
        assertThat(files.get(dead.id()).diedAt()).isNull();
        assertThat(loaded).isEmpty();
        assertThat(code(summons.call(ANA, dead.id()))).isEmpty();
        assertThat(loaded).hasSize(1);
    }

    @Test
    void onlyARevivedCreatureDropsNothingAlsoAfterARestartAndAGift() {
        Individual one = adopted(ANA);
        assertThat(summons.dropsNothing(one.body())).isFalse();
        summons.died(one.body());
        loaded.remove(one.body());
        now = now.plusSeconds(600);
        essence.put(ANA, 20);
        revival();
        Individual back = summons.revive(ANA, one.id()).value();
        start();

        assertThat(summons.dropsNothing(back.body())).isTrue();
        summons.died(back.body());
        assertThat(files.get(one.id()).diedAt()).isEqualTo(now);
        assertThat(files.get(one.id()).revivals()).isEqualTo(1);
        revival();
        loaded.remove(back.body());
        Individual again = summons.revive(one.id()).value();
        assertThat(code(summons.give(one.id(), to(BO)))).isEmpty();
        assertThat(code(summons.call(BO, one.id()))).isEmpty();
        assertThat(summons.dropsNothing(files.get(again.id()).body())).isTrue();
    }

    @Test
    void releasingARevivedCreatureAndAdoptingItAgainDoesNotBringItsLootBack() {
        UUID body = boar();
        standing.put(
                body,
                new WildCreatures.Wild(body, "Boar", "orbis", standing.get(body).lived(), null, true));

        Individual again = summons.adopt(body, ANA).value();

        assertThat(summons.dropsNothing(body)).isTrue();
        assertThat(files.get(again.id()).revivals()).isEqualTo(1);
        assertThat(files.get(again.id()).body()).isEqualTo(body);
        assertThat(files.get(again.id()).world()).isEqualTo("orbis");
    }

    @Test
    void atTheLimitItIsRefusedBeforeAnythingIsPaid() {
        Individual dead = dead();
        perPlayer = 1;
        adopted(ANA);

        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.Full");
        assertThat(code(summons.revive(dead.id()))).isEqualTo("Individual.Full");
        assertThat(essence.get(ANA)).isEqualTo(50);
    }

    // Two of Ana's boars, both dead, and room for one more living creature.
    private List<UUID> twoDeadAndRoomForOne() {
        Individual first = adopted(ANA);
        Individual second = adopted(ANA);
        summons.died(first.body());
        summons.died(second.body());
        loaded.clear();
        revival();
        perPlayer = 1;
        return List.of(first.id(), second.id());
    }

    @Test
    void aPlaceBeingFilledIsTakenForEveryOtherWayOfFillingIt() {
        List<UUID> dead = twoDeadAndRoomForOne();
        summons.give(ANA, "wolf");
        Individual cys = adopted(CY);
        List<String> meanwhile = new ArrayList<>();
        Runnable others = () -> {
            meanwhile.add(code(summons.revive(dead.get(1))));
            meanwhile.add(code(summons.adopt(boar(), ANA)));
            meanwhile.add(code(summons.name(ANA, "wolf", "Rex")));
            meanwhile.add(code(summons.give(cys.id(), to(ANA))));
        };

        duringSave = others;
        assertThat(code(summons.revive(dead.get(0)))).isEmpty();

        assertThat(meanwhile).containsOnly("Individual.Full").hasSize(4);
    }

    @Test
    void anAdoptionANameAndAGiftUnderWayHoldThePlaceAgainstARevival() {
        List<UUID> dead = twoDeadAndRoomForOne();
        summons.give(ANA, "wolf");
        Individual cys = adopted(CY);
        List<String> meanwhile = new ArrayList<>();
        Runnable revive = () -> meanwhile.add(code(summons.revive(dead.get(0))));

        duringSave = revive;
        Individual adopted = summons.adopt(boar(), ANA).value();
        assertThat(code(summons.release(ANA, adopted.id()))).isEmpty();
        duringSave = revive;
        Individual named = summons.name(ANA, "wolf", "Rex").value();
        assertThat(code(summons.release(ANA, named.id()))).isEmpty();
        duringSave = revive;
        assertThat(code(summons.give(cys.id(), to(ANA)))).isEmpty();

        assertThat(meanwhile).containsExactly("Individual.Full", "Individual.Full", "Individual.Full");
    }

    @Test
    void aPlaceJustFilledIsCountedOnce() {
        revival();
        List<UUID> dead = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Individual one = adopted(ANA);
            summons.died(one.body());
            loaded.remove(one.body());
            dead.add(one.id());
        }
        summons.give(ANA, "wolf");
        Individual bos = adopted(BO);
        perPlayer = 2;
        List<String> meanwhile = new ArrayList<>();
        // An admin's revival takes no turn, so it can happen inside the player's own change.
        List<UUID> revived = new ArrayList<>();
        Runnable second = () -> {
            revived.add(dead.removeFirst());
            meanwhile.add(code(summons.revive(revived.getLast())));
        };
        Consumer<UUID> freeBoth = own -> {
            assertThat(code(summons.release(ANA, own))).isEmpty();
            assertThat(code(summons.release(ANA, revived.getLast()))).isEmpty();
        };

        summons.onceKept = second;
        freeBoth.accept(summons.adopt(boar(), ANA).value().id());
        summons.onceKept = second;
        freeBoth.accept(summons.name(ANA, "wolf", "Rex").value().id());
        summons.onceKept = second;
        assertThat(code(summons.give(bos.id(), to(ANA)))).isEmpty();

        assertThat(meanwhile).containsExactly("", "", "");
    }

    @Test
    void aPlaceJustFilledByARevivalIsCountedOnce() {
        Individual dead = adopted(ANA);
        summons.died(dead.body());
        loaded.remove(dead.body());
        revival();
        Individual cys = adopted(CY);
        perPlayer = 2;
        List<String> meanwhile = new ArrayList<>();
        summons.onceKept = () -> meanwhile.add(code(summons.give(cys.id(), to(ANA))));

        assertThat(code(summons.revive(dead.id()))).isEmpty();

        assertThat(meanwhile).containsExactly("");
    }

    @Test
    void aPlaceJustFilledIsCountedOnceAgainstTheServerLimit() {
        server = 2;
        List<String> meanwhile = new ArrayList<>();
        Runnable another = () -> meanwhile.add(code(summons.adopt(boar(), CY)));

        summons.onceKept = another;
        assertThat(code(summons.adopt(boar(), ANA))).as("adopted").isEmpty();
        assertThat(meanwhile).as("after an adoption").containsExactly("");

        server = 4;
        List<UUID> ids = summons.reserve(1).orElseThrow();
        summons.onceKept = another;
        assertThat(summons.settle(ids, CAMP)).isTrue();
        assertThat(meanwhile).as("after a camp member").containsExactly("", "");
    }

    @Test
    void aGiftToWhoAlreadyHasTheCreatureIsRefused() {
        held();
        Individual mine = adopted(ANA);

        assertThat(code(summons.give(mine.id(), to(ANA)))).isEqualTo("Individual.AlreadyTheirs");
        assertThat(code(summons.offer(ANA, mine.id(), to(ANA)))).isEqualTo("Individual.AlreadyTheirs");
        var group = IndividualsApi.Recipient.group(clan);
        assertThat(code(summons.give(mine.id(), group))).isEmpty();
        assertThat(code(summons.give(mine.id(), group))).isEqualTo("Individual.AlreadyTheirs");
    }

    @Test
    void aGroupsPlaceBeingFilledIsTakenToo() {
        Individual held = held();
        summons.died(held.body());
        loaded.remove(held.body());
        revival();
        Individual mine = adopted(ANA);
        var group = IndividualsApi.Recipient.group(clan);
        perGroup = 1;
        List<String> meanwhile = new ArrayList<>();

        duringSave = () -> meanwhile.add(code(summons.revive(held.id())));
        assertThat(code(summons.give(mine.id(), group))).isEmpty();
        assertThat(code(summons.give(mine.id(), to(ANA)))).isEmpty();
        duringSave = () -> meanwhile.add(code(summons.give(mine.id(), group)));
        assertThat(code(summons.revive(held.id()))).isEmpty();

        assertThat(meanwhile).containsExactly("Individual.Full", "Individual.GroupFull");
    }

    @Test
    void aRevivalUnderWayHoldsTheRecord() {
        Individual dead = dead();
        List<String> meanwhile = new ArrayList<>();
        beforeTake = () -> {
            meanwhile.add(code(summons.release(ANA, dead.id())));
            meanwhile.add(code(summons.give(dead.id(), to(BO))));
        };

        assertThat(code(summons.revive(ANA, dead.id()))).isEmpty();
        assertThat(meanwhile).containsExactly("Summon.Busy", "Summon.Busy");
    }

    @Test
    void aGroupsDeadCreatureIsPaidByTheMemberWhoMayAndGoesToTheHeirWhenTheGroupEnds() {
        Individual held = held();
        summons.died(held.body());
        loaded.remove(held.body());
        now = now.plusSeconds(600);
        essence.put(BO, 20);
        essence.put(CY, 20);
        essence.put(ANA, 20);
        revival();

        assertThat(code(summons.revive(CY, held.id()))).isNotEmpty();
        assertThat(essence.get(CY)).isEqualTo(20);
        List<String> meanwhile = new ArrayList<>();
        beforeTake = () -> meanwhile.add(code(summons.revive(ANA, held.id())));
        assertThat(code(summons.revive(BO, held.id()))).isEmpty();
        assertThat(meanwhile).containsExactly("Summon.Busy");
        assertThat(essence.get(ANA)).isEqualTo(20);
        assertThat(essence.get(BO)).isZero();

        summons.died(files.get(held.id()).body());
        summons.keep();
        groups.disband(ANA, clan);
        summons.keep();
        now = now.plusSeconds(600);
        assertThat(files.get(held.id()).owner()).isEqualTo(ANA.value());
        assertThat(code(summons.revive(ANA, held.id()))).isEmpty();
    }

    @Test
    void anHeirAtTheLimitStillGetsAnEndedGroupsCreaturesAndGainsNoMoreUntilAPlaceIsFree() {
        Individual held = held();
        Individual own = mine();
        Individual dead = adopted(ANA);
        summons.died(dead.body());
        loaded.remove(dead.body());
        now = now.plusSeconds(600);
        Individual gift = adopted(BO);
        assertThat(code(summons.offer(BO, gift.id(), to(ANA)))).isEmpty();
        summons.give(ANA, "wolf");
        perPlayer = 1;
        essence.put(ANA, 50);
        revival();

        groups.disband(ANA, clan);
        summons.keep();

        assertThat(files.get(held.id()).owner()).isEqualTo(ANA.value());
        assertThat(code(summons.name(ANA, "wolf", "Rex"))).isEqualTo("Individual.Full");
        assertThat(code(summons.adopt(boar(), ANA))).isEqualTo("Individual.Full");
        assertThat(code(summons.accept(ANA, BO))).isEqualTo("Individual.Full");
        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.Full");
        assertThat(essence.get(ANA)).isEqualTo(50);
        // Summoning does not ask about the limit.
        assertThat(code(summons.call(ANA, "wolf"))).isEmpty();

        assertThat(code(summons.release(ANA, own.id()))).isEmpty();
        assertThat(code(summons.adopt(boar(), ANA))).isEqualTo("Individual.Full");
        assertThat(code(summons.release(ANA, held.id()))).isEmpty();
        assertThat(code(summons.adopt(boar(), ANA))).isEmpty();
    }

    @Test
    void anAdminOrAModRevivesAtOnceAndForNothing() {
        Individual one = adopted(ANA);
        summons.died(one.body());
        revival();

        Individual back = summons.revive(one.id()).value();

        assertThat(back.diedAt()).isNull();
        assertThat(back.revivals()).isEqualTo(1);
        assertThat(essence).isEmpty();
    }

    @Test
    void theAdminCommandRevivesOnlyTheDeadAlsoOneOfNobody() {
        Individual one = adopted(null);
        NameCommands names = names();
        revival();
        String which = one.id().toString();

        assertThat(names.adminRevive(BO, which)).contains("no such creature");
        assertThat(logged).noneMatch(line -> line.contains("revived"));

        summons.died(one.body());
        assertThat(names.adminRevive(BO, which)).contains("is alive again");
        assertThat(summons.find(one.id()).orElseThrow().diedAt()).isNull();
        assertThat(summons.find(one.id()).orElseThrow().unowned()).isTrue();
        assertThat(logged).anyMatch(line -> line.contains("revived creature " + one.id()));
    }

    @Test
    void theAdminCommandTakesANameInAnyLetterCase() {
        Individual one = adopted(ANA);
        summons.rename(ANA, one.id(), "Tusk");
        summons.died(one.body());
        revival();

        assertThat(names().adminRevive(BO, "tUSK")).contains("is alive again");
        assertThat(summons.find(one.id()).orElseThrow().diedAt()).isNull();
    }

    @Test
    void theCommandSaysThePriceAndPaysOnlyOnTheSecondUse() {
        Individual dead = dead();
        NameCommands names = names();
        String which = dead.id().toString();

        assertThat(names.revive(ANA, which)).contains("20 Essence", "Use the command again");
        assertThat(essence.get(ANA)).isEqualTo(50);
        assertThat(names.revive(ANA, which)).contains("is alive again");
        assertThat(essence.get(ANA)).isEqualTo(30);
        assertThat(names.revive(ANA, which)).contains("not dead");
        assertThat(essence.get(ANA)).isEqualTo(30);
    }

    @Test
    void thePressShownAnOldPriceTakesNothing() {
        Individual dead = dead();
        NameCommands names = names();
        String which = dead.id().toString();
        String shown = names.reviveLine(ANA, dead);
        summons.reviving(
                (one, terms) -> Result.success(new IndividualsApi.Terms(terms.delay(), new ItemCost("Essence", 40))));

        assertThat(names.reviveShown(ANA, which, shown)).contains("40 Essence");
        assertThat(essence.get(ANA)).isEqualTo(50);
        assertThat(files.get(dead.id())).isEqualTo(dead);
    }

    @Test
    void aModCanReadChangeOrRefuseTheTerms() {
        Individual dead = dead();
        var cheaper = summons.reviving(
                (one, terms) -> Result.success(new IndividualsApi.Terms(terms.delay(), new ItemCost("Essence", 5))));
        assertThat(summons.terms(dead.id()).value().cost().count()).isEqualTo(5);
        var broken = summons.reviving((one, terms) -> {
            throw new IllegalStateException("broken");
        });
        assertThat(code(summons.revive(ANA, dead.id()))).isEqualTo("Individual.ReviveRefused");
        broken.close();
        assertThat(code(summons.revive(ANA, dead.id()))).isEmpty();
        assertThat(essence.get(ANA)).isEqualTo(45);
        cheaper.close();
    }

    // v0.1.0 could not write a record under the server's Gson, so a camp in its folder can list members with none.
    @Test
    void campMembersWithoutARecordAreNotTakenForDeadAndGetOneWhenTheCampIsFinished(@TempDir Path folder) {
        SummonService service = withRecords(diskRecords(folder));
        Camp camp = Camp.founded(UUID.randomUUID(), "trork", "trork", new BlockSpot("default", 0, 70, 0));
        UUID member = UUID.randomUUID();

        assertThat(service.dead(camp.id())).isEmpty();
        assertThat(service.embody(member, camp.centre())).isFalse();
        assertThat(service.settle(List.of(member), camp)).isTrue();
        assertThat(diskRecords(folder).load()).extracting(Individual::id).containsExactly(member);
    }
}
