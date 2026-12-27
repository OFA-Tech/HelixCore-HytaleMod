package net.ofatech.helixcore.application.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.application.summon.NameCommands;
import net.ofatech.helixcore.application.summon.SummonService;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.individual.CreatureKind;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.IndividualStore;
import net.ofatech.helixcore.domain.ports.ItemMover;
import net.ofatech.helixcore.domain.ports.Summoner;
import net.ofatech.helixcore.domain.ports.WildCreatures;
import net.ofatech.helixcore.infrastructure.persistence.JsonGroupStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonIndividualStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The hx-gear-* commands act on creature gear and answer through the shared GearMoves rules. */
class GearCommandsTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));

    private static final Stored GOLD = new Stored("Gold", "{}");
    private static final Stored IRON = new Stored("Iron", "{}");
    private static final Set<String> KEEPABLE = Set.of("Gold", "Iron");

    @TempDir
    java.nio.file.Path folder;

    private final TestSaves saves = new TestSaves();
    private final MemoryContractStore store = new MemoryContractStore();
    private final World world = new World();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public java.time.ZoneId getZone() {
            return java.time.ZoneOffset.UTC;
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

    private GroupService groups;
    private ContractService contracts;
    private JsonIndividualStore individuals;
    private GearMoves gear;
    private ItemTransfers transfers;
    private SummonService summons;
    private NameCommands names;
    private String ana;
    private GearCommands commands;

    @BeforeEach
    void start() {
        restartServices();
    }

    private void restartServices() {
        world.restart();
        store.refuses = false;
        groups = groups(true);
        contracts = new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> false);
        gear(true);
        individuals = individualStore();
        moving();
        gear = new GearMoves(
                contracts,
                transfers,
                world,
                individuals,
                groups,
                Runnable::run,
                (message, cause) -> {},
                item -> KEEPABLE.contains(item.itemId()),
                id -> false,
                null);
        summons = new SummonService(
                TestTables.fresh(),
                world,
                new net.ofatech.helixcore.domain.ports.StateStore<Summon.State>() {
                    @Override
                    public Summon.State load(PlayerId player) {
                        return Summon.State.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, Summon.State state) {}

                    @Override
                    public boolean trySave(PlayerId player, Summon.State state) {
                        return true;
                    }
                },
                (player, text) -> {},
                clock);
        summons.records(individuals, () -> 10, () -> 1000, Runnable::run, (message, error) -> {});
        summons.wild(world, id -> false);
        summons.groups(groups, () -> 10, (leader, by, creature) -> {});
        names = new NameCommands(summons, (player, text) -> text.fallbackText(), line -> {}, clock);
        commands = new GearCommands(names, gear, individuals, clock, (player, text) -> {});
    }

    private void gear(boolean on) {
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
                return on;
            }
        });
    }

    private GroupService groups(boolean makeClan) {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService service =
                new GroupService(TestTables.fresh(), groupStore(), powers, (center, others, radius) -> Set.of(), clock);
        Map<Group.Permission, String> permissions = new HashMap<>();
        permissions.put(Group.Permission.CREATURES, "officer");
        service.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "officer", "chief"), false, true, 0, 3, true, permissions));
        if (!makeClan) {
            return service;
        }
        List.of(ANA, BO, CY).forEach(service::load);
        ana = service.create(ANA, "clan", "Ana Clan").value().id();
        service.invite(ANA, ana, BO);
        service.accept(BO, ana);
        service.invite(ANA, ana, CY);
        service.accept(CY, ana);
        return service;
    }

    private JsonGroupStore groupStore() {
        return new JsonGroupStore(
                failable(saves.file(folder.resolve("groups.json"), JsonGroupStore.FORMAT), () -> false),
                folder.resolve("groups.json"),
                (message, error) -> {});
    }

    private JsonIndividualStore individualStore() {
        return new JsonIndividualStore(
                file -> failable(saves.file(file, JsonIndividualStore.FORMAT), () -> false),
                folder.resolve("individuals"),
                (message, error) -> {});
    }

    private Save failable(Save real, java.util.function.BooleanSupplier refuses) {
        return (Save) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Save.class}, (proxy, method, args) -> {
                    if (refuses.getAsBoolean() && method.getName().equals("write")) {
                        return Result.failure(
                                net.ofatech.controlcore.domain.result.Error.failure("Test.DiskFull", "Disk full"));
                    }
                    return method.invoke(real, args);
                });
    }

    private UUID pet(PlayerId owner, String name, Stored... gear) {
        Individual rex = Individual.adopted(
                        UUID.randomUUID(),
                        owner.value(),
                        "Wolf",
                        new Individual.Lived(1, CreatureMemory.EMPTY, false),
                        null,
                        "den")
                .named(name)
                .withGear(List.of(gear));
        assertThat(individuals.save(rex)).isTrue();
        summons.records(individuals, () -> 10, () -> 1000, Runnable::run, (message, error) -> {});
        return rex.id();
    }

    private UUID groupPet(String name, Stored... gear) {
        Individual rex = Individual.adopted(
                        UUID.randomUUID(),
                        null,
                        "Wolf",
                        new Individual.Lived(1, CreatureMemory.EMPTY, false),
                        null,
                        "den")
                .as("Wolf")
                .heldBy(ana, ANA.value())
                .named(name)
                .withGear(List.of(gear));
        assertThat(individuals.save(rex)).isTrue();
        summons.records(individuals, () -> 10, () -> 1000, Runnable::run, (message, error) -> {});
        return rex.id();
    }

    private void moving() {
        transfers = new ItemTransfers(contracts, world, Runnable::run, (message, cause) -> {});
        contracts.movesWith(transfers);
    }

    private static final class World implements ItemMover, Summoner, WildCreatures {
        private final Map<PlayerId, Integer> live = new HashMap<>();
        private CompletableFuture<Void> delayInHand = CompletableFuture.completedFuture(null);
        private boolean inHandFails = false;
        private boolean bagFull = false;
        private boolean handChanges = false;

        void restart() {
            live.clear();
            delayInHand = CompletableFuture.completedFuture(null);
            inHandFails = false;
            bagFull = false;
            handChanges = false;
        }

        void delayInHand() {
            delayInHand = new CompletableFuture<>();
        }

        void releaseInHand() {
            delayInHand.complete(null);
        }

        void carries(PlayerId player, int count) {
            live.put(player, count);
        }

        @Override
        public CompletableFuture<Result<ItemMover.Stack>> inHand(PlayerId player, int most) {
            Integer count = live.get(player);
            if (count == null || count == 0) {
                return CompletableFuture.completedFuture(Result.failure(
                        net.ofatech.controlcore.domain.result.Error.validation("Contract.NothingHeld", "Nothing")));
            }
            if (inHandFails) {
                return CompletableFuture.failedFuture(new IllegalStateException("disk full"));
            }
            return delayInHand.thenApply(ignored ->
                    Result.success(new ItemMover.Stack(new Stored("Gold", "{}"), Math.min(count, most), false)));
        }

        @Override
        public CompletableFuture<Boolean> take(PlayerId player, ItemMover.Stack exactly, long number) {
            Integer count = live.get(player);
            if (handChanges || count == null || count < exactly.count()) {
                return CompletableFuture.completedFuture(false);
            }
            live.put(player, count - exactly.count());
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
            if (bagFull) {
                return CompletableFuture.completedFuture(false);
            }
            live.put(player, live.getOrDefault(player, 0) + 1);
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Boolean> save(PlayerId player) {
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Optional<Long>> lastNumber(PlayerId player) {
            return CompletableFuture.completedFuture(Optional.of(0L));
        }

        int bagOf(PlayerId player) {
            Integer count = live.get(player);
            return count == null ? 0 : count;
        }

        @Override
        public void dismiss(PlayerId owner, UUID body) {}

        @Override
        public void dismiss(PlayerId owner) {}

        @Override
        public int active(PlayerId owner, String summonId) {
            return 0;
        }

        @Override
        public List<net.ofatech.helixcore.domain.ports.Summoner.Out> out(PlayerId owner, String summonId) {
            return List.of();
        }

        @Override
        public boolean spawn(
                PlayerId owner,
                net.ofatech.helixcore.domain.ports.Summoner.Call call,
                java.util.function.BooleanSupplier wanted) {
            return true;
        }

        @Override
        public List<UUID> near(PlayerId player, double range) {
            return List.of();
        }

        @Override
        public Optional<UUID> lookedAt(PlayerId player) {
            return Optional.empty();
        }

        @Override
        public net.ofatech.controlcore.domain.result.Result<net.ofatech.helixcore.domain.ports.WildCreatures.Wild> look(
                UUID body) {
            return net.ofatech.controlcore.domain.result.Result.failure(
                    net.ofatech.controlcore.domain.result.Error.notFound("Test.NotFound", "not found"));
        }

        @Override
        public void claim(UUID body, UUID record) {}

        @Override
        public boolean loaded(UUID body) {
            return false;
        }

        @Override
        public Optional<String> spawn(
                PlayerId owner,
                UUID body,
                UUID record,
                String role,
                String name,
                java.util.function.BooleanSupplier wanted) {
            return Optional.empty();
        }

        @Override
        public boolean stand(
                UUID body, UUID record, String role, net.ofatech.controlcore.domain.model.block.BlockSpot at) {
            return false;
        }

        @Override
        public void home(UUID body, net.ofatech.controlcore.domain.model.block.BlockSpot at) {}

        @Override
        public void aim(UUID body, UUID target) {}

        @Override
        public void rename(UUID body, String name) {}

        @Override
        public void remove(UUID body) {}

        @Override
        public void release(UUID body, Individual.Lived lived) {}
    }

    @Test
    void theOwnerCollectsFromAnEndedCreatureByName() {
        UUID rex = pet(ANA, "Rex", GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(commands.collect(ANA, "Rex")).contains("collected");
    }

    @Test
    void anotherPlayerLearnsNothingAboutAnEndedCreature() {
        UUID rex = pet(ANA, "Rex", GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(commands.collect(BO, "Rex")).isEqualTo("There is nothing waiting to be collected.");
    }

    @Test
    void emptyHandIsRefusedWhenGiving() {
        UUID rex = pet(ANA, "Rex");
        world.carries(ANA, 0);
        assertThat(commands.give(ANA, "Rex")).contains("Nothing");
    }

    @Test
    void takeByNumberRejectsBadNumbers() {
        UUID rex = pet(ANA, "Rex", GOLD);
        commands.list(ANA, "Rex");
        assertThat(commands.take(ANA, "Rex", "one")).contains("whole number");
        assertThat(commands.take(ANA, "Rex", "abc")).contains("whole number");
    }

    @Test
    void takeNeedsTheCreatureListedFirst() {
        UUID rex = pet(ANA, "Rex", GOLD);
        assertThat(commands.take(ANA, "Rex", "1")).contains("List the creature's gear first");
    }

    @Test
    void theLastLeaderOfADisbandedGroupListsAndCollectsByName() {
        UUID rex = groupPet("Rex", GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(commands.collect(ANA, "Rex")).contains("collected");
        assertThat(world.bagOf(ANA)).isEqualTo(1);
    }

    @Test
    void theLastLeaderOfADisbandedGroupCollectsByShortId() {
        UUID rex = groupPet("Rex", GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        assertThat(individuals.delete(rex)).isTrue();
        String id = rex.toString().substring(0, 8);
        assertThat(commands.collect(ANA, id)).contains("collected");
        assertThat(world.bagOf(ANA)).isEqualTo(1);
    }

    @Test
    void collectWithBlankArgumentListsWaitingCreatures() {
        UUID rex = pet(ANA, "Rex", GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        String listed = commands.collect(ANA, "");
        assertThat(listed).contains("Rex").contains(rex.toString().substring(0, 8));
    }

    @Test
    void twoWaitingCreaturesWithOneNameShowBothIdsAndCollectNothing() {
        UUID first = pet(ANA, "Rex", GOLD);
        UUID second = pet(ANA, "Rex", GOLD);
        assertThat(individuals.delete(first)).isTrue();
        assertThat(individuals.delete(second)).isTrue();
        String id1 = first.toString().substring(0, 8);
        String id2 = second.toString().substring(0, 8);
        String listed = commands.collect(ANA, "");
        assertThat(listed).contains(id1).contains(id2);
        // Collecting by name is refused because two share the name.
        assertThat(commands.collect(ANA, "Rex")).contains("More than one is called");
        // Neither creature lost its gear.
        assertThat(gearOf(first)).containsExactly(GOLD);
        assertThat(gearOf(second)).containsExactly(GOLD);
    }

    @Test
    void aCreatureWithNoNameShowsItsShortIdOnceInTheList() {
        UUID rex = pet(ANA, null, GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        String id = rex.toString().substring(0, 8);
        String listed = commands.collect(ANA, "");
        assertThat(listed).contains(id);
        // The id appears exactly once.
        assertThat(countOccurrences(listed, id)).isEqualTo(1);
    }

    @Test
    void takeRejectsZeroAndTooHighAfterListing() {
        UUID rex = pet(ANA, "Rex", GOLD);
        commands.list(ANA, "Rex");
        assertThat(commands.take(ANA, "Rex", "0")).contains("no item 0 on Rex");
        assertThat(commands.take(ANA, "Rex", "2")).contains("no item 2 on Rex");
    }

    @Test
    void aLateAnswerComesThroughLater() {
        List<String> later = new java.util.ArrayList<>();
        commands = new GearCommands(names, gear, individuals, clock, (player, text) -> later.add(text));
        UUID rex = pet(ANA, "Rex");
        world.carries(ANA, 1);
        world.delayInHand();
        String first = commands.give(ANA, "Rex");
        assertThat(first).contains("on its way");
        assertThat(later).isEmpty();
        world.releaseInHand();
        assertThat(later).hasSize(1);
        assertThat(later.get(0)).contains("keeps");
    }

    @Test
    void aFailedMoveGivesTheGearFailedText() throws Exception {
        UUID rex = pet(ANA, "Rex", GOLD);
        world.carries(ANA, 1);
        world.inHandFails = true;
        String result = commands.give(ANA, "Rex");
        assertThat(result).contains("That did not work");
        world.inHandFails = false;
    }

    @Test
    void aGiveThatWorksAndATakeThatWorks() {
        UUID rex = pet(ANA, "Rex");
        world.carries(ANA, 1);
        assertThat(commands.give(ANA, "Rex")).contains("keeps");
        assertThat(gearOf(rex)).containsExactly(GOLD);
        commands.list(ANA, "Rex");
        assertThat(commands.take(ANA, "Rex", "1")).contains("gives back");
        assertThat(gearOf(rex)).isEmpty();
    }

    @Test
    void giveByIdAndTakeByItemWorkAndAreRefusedForOthers() {
        world.carries(ANA, 1);
        world.carries(BO, 1);
        UUID rex = pet(ANA, "Rex");
        // Give by id works.
        assertThat(commands.giveById(ANA, rex)).contains("keeps");
        assertThat(gearOf(rex)).containsExactly(GOLD);
        // Take by item works.
        commands.list(ANA, "Rex");
        assertThat(commands.takeByItem(ANA, rex, GOLD)).contains("gives back");
        assertThat(gearOf(rex)).isEmpty();
        // Another player is refused and learns nothing about the creature.
        UUID rex2 = pet(BO, "Rex2", GOLD);
        assertThat(commands.giveById(BO, rex2)).contains("keeps");
        assertThat(commands.giveById(ANA, rex2)).contains("not yours");
        assertThat(commands.takeByItem(ANA, rex2, GOLD)).contains("not yours");
    }

    @Test
    void listNumbersItemsAndTakeUsesTheShownNumber() {
        UUID rex = pet(ANA, "Rex", GOLD, IRON);
        world.carries(ANA, 2);
        String listed = commands.list(ANA, "Rex");
        assertThat(listed).contains("1. Gold").contains("2. Iron");
        // Take by the shown number works.
        assertThat(commands.take(ANA, "Rex", "2")).contains("gives back");
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void takeBackThroughTheSummonsTab() {
        UUID rex = pet(ANA, "Rex", GOLD);
        world.carries(ANA, 1);
        var tab = summonsTab();
        assertThat(buttons(tab, ANA)).contains("Take Gold back", "Give held item");
        var takeCard = tab.page(ANA).cards().stream()
                .filter(card -> card.button().equals("Take Gold back"))
                .findFirst()
                .orElseThrow();
        String result = press(tab, ANA, takeCard);
        assertThat(result).contains("gives back");
        assertThat(gearOf(rex)).isEmpty();
    }

    @Test
    void takeRefusesWhenTheItemChangedAfterTheCardWasDrawn() {
        UUID rex = pet(ANA, "Rex", GOLD, IRON);
        world.carries(ANA, 1);
        var tab = summonsTab();
        assertThat(buttons(tab, ANA)).contains("Take Gold back", "Take Iron back");
        var goldCard = tab.page(ANA).cards().stream()
                .filter(card -> card.button().equals("Take Gold back"))
                .findFirst()
                .orElseThrow();
        // Between the draw and the click, Gold is taken by other means.
        assertThat(gear.take(ANA, rex, GOLD).join().value()).isTrue();
        assertThat(gearOf(rex)).containsExactly(IRON);
        // The card still names Gold, but Gold is no longer on the creature: refused.
        String result = press(tab, ANA, goldCard);
        assertThat(result).contains("The creature does not have that item.");
        assertThat(gearOf(rex)).containsExactly(IRON);
    }

    @Test
    void takeStillWorksWhenGearIsOff() {
        gear(false);
        UUID rex = pet(ANA, "Rex", GOLD);
        world.carries(ANA, 1);
        var tab = summonsTab();
        // Hide the give button when gear is off, but keep the take button.
        assertThat(buttons(tab, ANA)).contains("Take Gold back").doesNotContain("Give held item");
        var takeCard = tab.page(ANA).cards().stream()
                .filter(card -> card.button().equals("Take Gold back"))
                .findFirst()
                .orElseThrow();
        assertThat(press(tab, ANA, takeCard)).contains("gives back");
        assertThat(gearOf(rex)).isEmpty();
    }

    @Test
    void theLastLeaderSeesAndCollectsWaitingItemsByIdThroughTheTab() {
        UUID rex = groupPet("Rex", GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        assertThat(individuals.delete(rex)).isTrue();
        var tab = summonsTab();
        assertThat(buttons(tab, ANA)).contains("Collect");
        int before = world.bagOf(ANA);
        var collectCard = tab.page(ANA).cards().stream()
                .filter(card -> card.button().equals("Collect"))
                .findFirst()
                .orElseThrow();
        String result = press(tab, ANA, collectCard);
        assertThat(result).contains("collected");
        assertThat(world.bagOf(ANA)).isEqualTo(before + 1);
        assertThat(gearOf(rex)).isEmpty();
    }

    @Test
    void theWaitingCardIsGoneAfterCollectOnTheNextDraw() {
        UUID rex = groupPet("Rex", GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        assertThat(individuals.delete(rex)).isTrue();
        var tab = summonsTab();
        assertThat(buttons(tab, ANA)).contains("Collect");
        world.carries(ANA, 1);
        var collectCard = tab.page(ANA).cards().stream()
                .filter(card -> card.button().equals("Collect"))
                .findFirst()
                .orElseThrow();
        press(tab, ANA, collectCard);
        // Next draw: the creature is gone, so no Collect card.
        assertThat(buttons(tab, ANA)).doesNotContain("Collect");
    }

    @Test
    void aBadCreatureIdIsRefusedWithoutNamingTheCreature() {
        assertThat(commands.giveById(ANA, null)).contains("There is no such creature.");
        assertThat(commands.giveById(ANA, UUID.randomUUID())).contains("There is no such creature.");
    }

    @Test
    void twoDrawsWithinTenSecondsReadTheFilesOnce() throws Exception {
        UUID rex = pet(ANA, "Rex", GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        // Count file reads by counting find() calls on a counting store.
        CountingIndividualStore counting = new CountingIndividualStore(individuals);
        GearCommands countingCommands = new GearCommands(names, gear, counting, clock, (p, t) -> {});
        List<GearCommands.Waiting> first = countingCommands.collectableCards(ANA);
        assertThat(first).extracting(GearCommands.Waiting::id).containsExactly(rex);
        List<GearCommands.Waiting> second = countingCommands.collectableCards(ANA);
        assertThat(second).extracting(GearCommands.Waiting::id).containsExactly(rex);
        assertThat(counting.finds).isEqualTo(1); // second draw used the cache
    }

    @Test
    void afterTenSecondsTheCacheIsRefreshed() throws Exception {
        UUID rex = pet(ANA, "Rex", GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        CountingIndividualStore counting = new CountingIndividualStore(individuals);
        GearCommands countingCommands = new GearCommands(names, gear, counting, clock, (p, t) -> {});
        countingCommands.collectableCards(ANA);
        assertThat(counting.finds).isEqualTo(1);
        now = now.plusSeconds(11);
        countingCommands.collectableCards(ANA);
        assertThat(counting.finds).isEqualTo(2); // cache expired, read again
    }

    @Test
    void afterACollectTheCacheIsDropped() throws Exception {
        UUID rex = groupPet("Rex", GOLD);
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue();
        assertThat(groups.disband(ANA, ana).isSuccess()).isTrue();
        assertThat(individuals.delete(rex)).isTrue();
        CountingIndividualStore counting = new CountingIndividualStore(individuals);
        GearCommands countingCommands = new GearCommands(names, gear, counting, clock, (p, t) -> {});
        countingCommands.collectableCards(ANA);
        assertThat(counting.finds).isEqualTo(1);
        world.carries(ANA, 1);
        countingCommands.collect(ANA, rex.toString());
        // The next draw asks again, so the collected creature is gone from it.
        assertThat(countingCommands.collectableCards(ANA)).isEmpty();
    }

    @Test
    void anOldCardPressedByAPlayerWhoMayNoLongerCollectIsRefused() {
        UUID rex = groupPet("Rex", GOLD);
        assertThat(individuals.delete(rex)).isTrue(); // Ends the record, gear waits
        assertThat(groups.promote(ANA, BO, true).isSuccess()).isTrue(); // Bo gets CREATURES
        // Bo draws the Collect card on the Summons page while Bo has CREATURES.
        var boTab = summonsTab();
        boTab.page(BO);
        var collectCard = boTab.page(BO).cards().stream()
                .filter(card -> card.button().equals("Collect"))
                .findFirst()
                .orElseThrow();
        // Now Bo loses CREATURES permission.
        assertThat(groups.promote(ANA, BO, false).isSuccess()).isTrue();
        // Bo's old card pressed afterwards is refused.
        String result = press(boTab, BO, collectCard);
        assertThat(result).contains("There is nothing waiting to be collected.");
        // The creature still has its gear.
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void aCreatureWhoseKindCannotBeReleasedShowsNoRelease() {
        // Register a kind whose creatures cannot be released by their owner.
        summons.register("mymod", 0, new CreatureKind("mymod:dragon", Text.of("Dragon"), "Boar", true, null, false));
        // Adopt a creature of that kind with gear.
        Individual rex = new Individual(
                UUID.randomUUID(),
                ANA.value(),
                null,
                "Rex",
                null,
                new Individual.Lived(1, CreatureMemory.EMPTY, false),
                "Boar",
                null,
                null,
                null,
                null,
                null,
                null,
                0,
                null,
                "mymod:dragon",
                List.of(GOLD));
        assertThat(individuals.save(rex)).isTrue();
        summons.records(individuals, () -> 10, () -> 1000, Runnable::run, (message, error) -> {});

        var tab = summonsTab();
        // The creature keeps gear: take and give buttons show, release does not.
        assertThat(buttons(tab, ANA)).contains("Take Gold back", "Give held item");
        assertThat(buttons(tab, ANA)).doesNotContain("Release");

        var takeCard = tab.page(ANA).cards().stream()
                .filter(card -> card.button().equals("Take Gold back"))
                .findFirst()
                .orElseThrow();
        assertThat(press(tab, ANA, takeCard)).contains("gives back");
        assertThat(gearOf(rex.id())).isEmpty();
    }

    @Test
    void aMemberWithoutTheCreaturesPermissionSeesNoGearButtons() {
        // Ana is chief; Bo is a member without CREATURES.
        UUID rex = groupPet("Rex", GOLD);
        var tab = groupTab();
        // BO has no CREATURES permission yet. So no gear buttons.
        assertThat(buttons(tab, BO)).doesNotContain("Take Gold back", "Give held item");
        // A forged take action by BO is refused with the rank error
        assertThat(commands.takeByItem(BO, rex, GOLD)).contains("not high enough");
        // The item stayed on the creature
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void aMemberWithoutTheCreaturesPermissionCannotListGear() {
        groupPet("Rex", GOLD);
        assertThat(commands.list(BO, "Rex")).contains("not high enough").doesNotContain("Gold");
        assertThat(commands.list(ANA, "Rex")).contains("Gold");
    }

    @Test
    void aFullBagTakesNothingAndSaysSo() {
        UUID rex = pet(ANA, "Rex", GOLD);
        world.bagFull = true;
        commands.list(ANA, "Rex");
        assertThat(commands.take(ANA, "Rex", "1")).contains("stays").doesNotContain("gives back");
        assertThat(commands.takeByItem(ANA, rex, GOLD)).contains("stays").doesNotContain("gives back");
        assertThat(gearOf(rex)).containsExactly(GOLD);
    }

    @Test
    void aGiveThatMovesNothingDoesNotSayTheCreatureKeepsIt() {
        UUID rex = pet(ANA, "Rex");
        world.carries(ANA, 1);
        world.handChanges = true;
        assertThat(commands.give(ANA, "Rex")).contains("Nothing moved").doesNotContain("keeps");
        assertThat(commands.giveById(ANA, rex)).contains("Nothing moved").doesNotContain("keeps");
        assertThat(gear.giveHeld(ANA, rex).join().value()).isEqualTo(false);
        assertThat(gearOf(rex)).isEmpty();
        assertThat(world.bagOf(ANA)).isEqualTo(1);
    }

    @Test
    void aCollectThatLeavesItemsSaysHowManyStillWait() {
        UUID rex = pet(ANA, "Rex", GOLD, IRON);
        assertThat(individuals.delete(rex)).isTrue();
        world.bagFull = true;
        assertThat(commands.collect(ANA, "Rex")).contains("2 still waiting");
        assertThat(gearOf(rex)).containsExactly(GOLD, IRON);
        world.bagFull = false;
        assertThat(commands.collect(ANA, "Rex")).doesNotContain("still waiting");
    }

    @Test
    void theOwnerTakesGearOffADeadCreatureWithoutRevivingIt() {
        UUID rex = pet(ANA, "Rex", GOLD);
        assertThat(individuals.save(individuals.find(rex).orElseThrow().died(now)))
                .isTrue();
        summons.records(individuals, () -> 10, () -> 1000, Runnable::run, (message, error) -> {});
        commands.list(ANA, "Rex");
        assertThat(commands.take(ANA, "Rex", "1")).contains("gives back");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(individuals.find(rex).orElseThrow().diedAt()).isNotNull();
    }

    @Test
    void aSecondPlayerIsShownNothingThatWaitsForAnother() {
        UUID rex = pet(ANA, "Rex", GOLD);
        assertThat(individuals.delete(rex)).isTrue();
        assertThat(commands.collect(BO, "")).isEqualTo("There is nothing waiting to be collected.");
        assertThat(buttons(summonsTab(), BO)).doesNotContain("Collect");
        assertThat(buttons(summonsTab(), ANA)).contains("Collect");
    }

    @Test
    void givingTheHeldItemIsRefusedWhileGearIsOff() {
        gear(false);
        UUID rex = pet(ANA, "Rex");
        world.carries(ANA, 1);
        assertThat(commands.give(ANA, "Rex")).contains("switched off");
        assertThat(commands.giveById(ANA, rex)).contains("switched off");
        assertThat(gearOf(rex)).isEmpty();
        assertThat(world.bagOf(ANA)).isEqualTo(1);
    }

    @Test
    void aFourthHeldItemIsRefused() {
        UUID rex = pet(ANA, "Rex", GOLD, GOLD, IRON);
        world.carries(ANA, 1);
        assertThat(commands.give(ANA, "Rex")).contains("at most three");
        assertThat(gearOf(rex)).containsExactly(GOLD, GOLD, IRON);
        assertThat(world.bagOf(ANA)).isEqualTo(1);
    }

    @Test
    void anOldCardNeverTakesTheItemThatMovedIntoItsPlace() {
        UUID rex = pet(ANA, "Rex", GOLD, IRON);
        var tab = summonsTab();
        var goldCard = tab.page(ANA).cards().stream()
                .filter(card -> card.button().equals("Take Gold back"))
                .findFirst()
                .orElseThrow();
        assertThat(gear.take(ANA, rex, GOLD).join().value()).isTrue();
        // Redrawn: Iron is number 1 now, which is the number the old card carries.
        tab.page(ANA);
        assertThat(press(tab, ANA, goldCard)).contains("does not have that item");
        assertThat(gearOf(rex)).containsExactly(IRON);
    }

    private HubSession.Tab summonsTab() {
        return HubTabs.summons(summons, names, commands);
    }

    private HubSession.Tab groupTab() {
        groups.select(ANA, ana);
        return HubTabs.groupCreatures(bare("group"), summons, names, commands, groups);
    }

    private HubSession.Tab bare(String id) {
        return new HubSession.Tab() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String name() {
                return id;
            }

            @Override
            public HubSession.Page page(PlayerId player) {
                return new HubSession.Page(id, "", "", "", List.of(), List.of());
            }

            @Override
            public String act(PlayerId player, String action) {
                return "";
            }
        };
    }

    private List<String> buttons(HubSession.Tab tab, PlayerId player) {
        return tab.page(player).cards().stream()
                .map(card -> card.button())
                .filter(button -> !button.isEmpty())
                .toList();
    }

    private String press(HubSession.Tab tab, PlayerId player, HubSession.Card card) {
        return tab.slow(player, card.action(), card.stakes(), "")
                .orElseThrow()
                .work()
                .get();
    }

    private int countOccurrences(String text, String target) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(target, index)) != -1) {
            count++;
            index += target.length();
        }
        return count;
    }

    private List<Stored> gearOf(UUID creature) {
        return individuals.find(creature).map(Individual::gear).orElse(List.of());
    }

    /** Wraps an IndividualStore and counts find() calls, to test the collectable cache. */
    private static final class CountingIndividualStore implements IndividualStore {
        private final IndividualStore delegate;
        int finds = 0;

        CountingIndividualStore(IndividualStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public List<Individual> load() {
            return delegate.load();
        }

        @Override
        public Optional<Individual> find(UUID id) {
            finds++;
            return delegate.find(id);
        }

        @Override
        public boolean ended(UUID id) {
            return delegate.ended(id);
        }

        @Override
        public Set<UUID> endedIds() {
            return delegate.endedIds();
        }

        @Override
        public boolean moveGear(UUID id, long move, Stored item, boolean in) {
            return delegate.moveGear(id, move, item, in);
        }

        @Override
        public void forgetGearMove(UUID id, long move) {
            delegate.forgetGearMove(id, move);
        }

        @Override
        public void keepWhile(Predicate<UUID> gearOnItsWay) {
            delegate.keepWhile(gearOnItsWay);
        }

        @Override
        public boolean whole() {
            return delegate.whole();
        }

        @Override
        public Map<UUID, Owner> broken() {
            return delegate.broken();
        }

        @Override
        public boolean save(Individual individual) {
            return delegate.save(individual);
        }

        @Override
        public boolean delete(UUID id) {
            return delegate.delete(id);
        }
    }
}
