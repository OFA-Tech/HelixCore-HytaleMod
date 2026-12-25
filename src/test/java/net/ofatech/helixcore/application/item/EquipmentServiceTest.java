package net.ofatech.helixcore.application.item;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Locks;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.item.ItemPower;
import net.ofatech.helixcore.domain.model.item.ItemPower.Where;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EquipmentServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Set<String> worn = new HashSet<>();
    private final List<Stored> given = new ArrayList<>();
    private final Map<PlayerId, AccessorySlot.State> saved = new HashMap<>();
    private final List<List<Contribution>> set = new ArrayList<>();
    private final Map<Integer, Stored> bag = new HashMap<>();
    private Stored hand;
    private boolean canGive = true;
    private final List<String> locked = new ArrayList<>();
    private Runnable meanwhile = () -> {};
    private Runnable beforeSet = () -> {};
    private EquipmentService equipment;

    @BeforeEach
    void start() {
        PlayerItems real = new PlayerItems() {
            @Override
            public boolean takeAll(
                    PlayerId player, java.util.List<net.ofatech.helixcore.domain.model.ability.ItemCost> items) {
                return items.stream().allMatch(item -> count(player, item.itemId()) >= item.count())
                        && items.stream().allMatch(item -> take(player, item.itemId(), item.count()));
            }

            @Override
            public Set<String> worn(PlayerId player) {
                return worn;
            }

            @Override
            public Optional<String> held(PlayerId player) {
                return Optional.ofNullable(hand).map(Stored::itemId);
            }

            @Override
            public Optional<Stored> takeHeld(PlayerId player) {
                Optional<Stored> taken = Optional.ofNullable(hand);
                hand = null;
                return taken;
            }

            @Override
            public Optional<String> bag(PlayerId player, int slot) {
                return Optional.ofNullable(bag.get(slot)).map(Stored::itemId);
            }

            @Override
            public Optional<Stored> takeBag(PlayerId player, int slot) {
                return Optional.ofNullable(bag.remove(slot));
            }

            @Override
            public boolean give(PlayerId player, Stored item) {
                if (canGive) {
                    given.add(item);
                }
                return canGive;
            }
        };
        PlayerItems items = (PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PlayerItems.class}, (proxy, method, args) -> {
                    locked.addAll(Locks.held());
                    meanwhile.run();
                    return method.invoke(real, args);
                });
        PowersApi powers = (PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        locked.addAll(Locks.held());
                        @SuppressWarnings("unchecked")
                        List<Contribution> gives = (List<Contribution>) args[2];
                        Runnable once = beforeSet;
                        beforeSet = () -> {};
                        once.run();
                        set.add(gives);
                    }
                    return null;
                });
        equipment = new EquipmentService(
                TestTables.fresh(),
                items,
                new StateStore<>() {
                    @Override
                    public AccessorySlot.State load(PlayerId player) {
                        return saved.getOrDefault(player, AccessorySlot.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, AccessorySlot.State state) {
                        saved.put(player, state);
                    }
                },
                powers);
        equipment.register(new AccessorySlot("ring", "Ring", 2));
        equipment.fit("demo:power_ring", "ring");
        equipment.register(
                new ItemPower("demo:power_ring", Where.ACCESSORY, List.of(new AbilityGrant("demo:construct"))));
        equipment.register(new ItemPower("demo:suit", Where.WORN, List.of(new TraitBonus("demo:flight", 1))));
        equipment.register(new ItemPower("demo:blade", Where.HELD, List.of(new TraitBonus("demo:strength", 2))));
    }

    @Test
    void whatIsWornAndHeldGivesItsPowersAndOnlyAChangeSetsThemAgain() {
        worn.add("demo:suit");
        hand = new Stored("demo:blade", "{}");

        equipment.refresh(ANA);
        equipment.tick();

        assertThat(set).containsExactly(List.of(new TraitBonus("demo:flight", 1), new TraitBonus("demo:strength", 2)));

        worn.clear();
        equipment.tick();

        assertThat(set).hasSize(2);
        assertThat(set.get(1)).containsExactly(new TraitBonus("demo:strength", 2));
    }

    @Test
    void aLookThatEndsAfterTheyLeftGivesNothingAndForgetsThemStill() {
        worn.add("demo:suit");
        meanwhile = () -> equipment.forget(ANA); // they leave while the game is being asked

        equipment.refresh(ANA);
        meanwhile = () -> {};
        worn.clear();
        equipment.tick();

        assertThat(set).isEmpty();
    }

    @Test
    void anOlderLookNeverStaysOverANewerOne() {
        worn.add("demo:suit");
        beforeSet = () -> {
            worn.clear();
            equipment.refresh(ANA);
        };

        equipment.refresh(ANA);

        assertThat(set.getLast()).isEmpty();
    }

    @Test
    void whoLeavesWhileTheirPowersAreBeingGivenKeepsNone() {
        worn.add("demo:suit");
        beforeSet = () -> equipment.forget(ANA);

        equipment.refresh(ANA);

        assertThat(set.getLast()).isEmpty();
    }

    @Test
    void anItemThatCannotBeHandedBackWaitsAndComesWhenThereIsRoom() {
        equipment.refresh(ANA);
        hand = new Stored("demo:power_ring", "{}");
        // It becomes something else between the look and the take, with no room to hand it back.
        int[] asked = {0};
        meanwhile = () -> {
            if (++asked[0] == 2) {
                hand = new Stored("demo:blade", "{\"mine\":1}");
                canGive = false;
            }
        };
        Result<String> refused = equipment.equip(ANA, "ring", 0);
        meanwhile = () -> {};

        assertThat(refused.error().description()).contains("comes back when there is room");
        assertThat(given).isEmpty();

        equipment.equip(ANA, "ring", 1); // another move keeps what waits
        canGive = true;
        equipment.tick();
        equipment.tick();

        assertThat(given).containsExactly(new Stored("demo:blade", "{\"mine\":1}"));
    }

    @Test
    void aSuitInTheHandOrARingOnTheBodyGivesNothing() {
        worn.add("demo:power_ring");
        hand = new Stored("demo:suit", "{}");

        equipment.refresh(ANA);

        assertThat(set).containsExactly(List.of());
    }

    @Test
    void anAccessoryLeavesTheHandGivesItsPowerIsSavedAndComesBackAsItWas() {
        hand = new Stored("demo:power_ring", "{\"durability\":7}");

        assertThat(equipment.equip(ANA, "ring", 1).value()).isEqualTo("demo:power_ring");

        assertThat(hand).isNull();
        assertThat(equipment.accessories(ANA)).containsExactly(Map.entry("ring#1", "demo:power_ring"));
        assertThat(saved.get(ANA).items()).containsKey("ring#1");
        assertThat(set.get(set.size() - 1)).containsExactly(new AbilityGrant("demo:construct"));

        assertThat(equipment.unequip(ANA, "ring#1").value()).isEqualTo("demo:power_ring");

        assertThat(given).containsExactly(new Stored("demo:power_ring", "{\"durability\":7}"));
        assertThat(equipment.accessories(ANA)).isEmpty();
        assertThat(set.get(set.size() - 1)).isEmpty();
    }

    @Test
    void aRefusedItemNeverLeavesTheHand() {
        assertThat(equipment.equip(ANA, "ring", 0).error().code()).isEqualTo("Accessory.EmptyHand");
        hand = new Stored("demo:blade", "{}");

        assertThat(equipment.equip(ANA, "ring", 0).error().code()).isEqualTo("Accessory.DoesNotFit");
        assertThat(equipment.equip(ANA, "belt", 0).error().code()).isEqualTo("Accessory.NoSuchSlot");
        assertThat(equipment.equip(ANA, "ring", 2).error().code()).isEqualTo("Accessory.NoSuchSlot");
        assertThat(hand).isNotNull();

        hand = new Stored("demo:power_ring", "{}");
        equipment.equip(ANA, "ring", 0);
        hand = new Stored("demo:power_ring", "{}");

        assertThat(equipment.equip(ANA, "ring", 0).error().code()).isEqualTo("Accessory.SlotTaken");
        assertThat(hand).isNotNull();
    }

    @Test
    void anItemFromTheInventoryGoesToTheFirstFreeSlotItFits() {
        equipment.register(new AccessorySlot("belt", "Belt", 1));
        bag.put(3, new Stored("demo:power_ring", "{}"));
        bag.put(4, new Stored("demo:power_ring", "{}"));
        bag.put(5, new Stored("demo:power_ring", "{}"));
        bag.put(6, new Stored("demo:blade", "{}"));

        assertThat(equipment.equipFromBag(ANA, 3).isSuccess()).isTrue();
        assertThat(equipment.equipFromBag(ANA, 4).isSuccess()).isTrue();

        assertThat(equipment.accessories(ANA)).containsOnlyKeys("ring#0", "ring#1");
        assertThat(equipment.equipFromBag(ANA, 5).error().code()).isEqualTo("Accessory.DoesNotFit");
        assertThat(equipment.equipFromBag(ANA, 6).error().code()).isEqualTo("Accessory.DoesNotFit");
        assertThat(equipment.equipFromBag(ANA, 9).error().code()).isEqualTo("Accessory.EmptyHand");
        assertThat(bag).containsOnlyKeys(5, 6);
    }

    @Test
    void anItemThatCannotBeGivenBackStaysInItsSlot() {
        hand = new Stored("demo:power_ring", "{}");
        equipment.equip(ANA, "ring", 0);
        canGive = false;

        assertThat(equipment.unequip(ANA, "ring#0").error().code()).isEqualTo("Accessory.CannotGive");
        assertThat(equipment.unequip(ANA, "ring#5").error().code()).isEqualTo("Accessory.EmptySlot");
        assertThat(equipment.accessories(ANA)).containsKey("ring#0");
    }

    @Test
    void anUpgradeWhoseChargeIsRefusedIsNotGiven() {
        Map<PlayerId, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State> levels = new HashMap<>();
        equipment.upgrades(
                new StateStore<>() {
                    @Override
                    public net.ofatech.helixcore.domain.model.item.ItemUpgrade.State load(PlayerId player) {
                        return levels.getOrDefault(
                                player, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State state) {
                        levels.put(player, state);
                    }
                },
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return false;
                    }
                });
        equipment.register(
                "demo",
                0,
                new net.ofatech.helixcore.domain.model.item.ItemUpgrade(
                        "Sword",
                        3,
                        Optional.of(new net.ofatech.helixcore.domain.model.ability.Cost("coin", 5)),
                        List.of(),
                        List.of()));
        hand = new Stored("Sword", "{}");

        assertThat(equipment.upgrade(ANA)).startsWith("Level 1 costs");
        assertThat(equipment.level(ANA, "Sword")).isZero();
    }

    @Test
    void anUpgradeIsPaidBeforeItIsSavedAndALostRefundIsLogged() {
        Map<PlayerId, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State> levels = new HashMap<>();
        double[] coin = {100};
        boolean[] stalled = {false};
        boolean[] raced = {false};
        List<Integer> savedWhenCharged = new ArrayList<>();
        boolean[] unsavable = {false};
        boolean[] refused = {false};
        List<String> log = new ArrayList<>();
        equipment.upgrades(
                new StateStore<>() {
                    @Override
                    public net.ofatech.helixcore.domain.model.item.ItemUpgrade.State load(PlayerId player) {
                        return levels.getOrDefault(
                                player, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State state) {
                        if (unsavable[0]) {
                            throw new IllegalStateException("the disk broke");
                        }
                        levels.put(player, state);
                    }

                    @Override
                    public boolean trySave(
                            PlayerId player, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State state) {
                        if (refused[0]) {
                            return false;
                        }
                        save(player, state);
                        return true;
                    }
                },
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return coin[0];
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        if (amount < 0 && stalled[0]) {
                            return false;
                        }
                        coin[0] -= amount;
                        if (amount > 0) {
                            savedWhenCharged.add(equipment.level(player, "Sword"));
                            if (raced[0]) {
                                raced[0] = false;
                                levels.put(
                                        player,
                                        net.ofatech.helixcore.domain.model.item.ItemUpgrade.State.EMPTY.with(
                                                "Sword", 2));
                            }
                        }
                        return true;
                    }
                });
        equipment.log(log::add);
        equipment.register(
                "demo",
                0,
                new net.ofatech.helixcore.domain.model.item.ItemUpgrade(
                        "Sword",
                        3,
                        Optional.of(new net.ofatech.helixcore.domain.model.ability.Cost("coin", 5)),
                        List.of(),
                        List.of()));
        hand = new Stored("Sword", "{}");
        unsavable[0] = true;
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> equipment.upgrade(ANA))
                .hasMessage("the disk broke");
        assertThat(coin[0]).as("paid for nothing").isEqualTo(100);
        unsavable[0] = false;
        refused[0] = true;
        assertThat(equipment.upgrade(ANA)).isEqualTo("That could not be saved, so nothing was done.");
        assertThat(coin[0]).as("paid for a level that was not kept").isEqualTo(100);
        refused[0] = false;
        savedWhenCharged.clear();
        raced[0] = true;

        assertThat(equipment.upgrade(ANA)).isEqualTo("Sword is being worked on.");
        assertThat(savedWhenCharged).containsExactly(0);
        assertThat(equipment.level(ANA, "Sword"))
                .as("what changed meanwhile stays")
                .isEqualTo(2);
        assertThat(coin[0]).isEqualTo(100);
        assertThat(log).isEmpty();

        raced[0] = true;
        stalled[0] = true;
        levels.clear();
        equipment.upgrade(ANA);
        assertThat(log).singleElement().asString().contains(ANA.value().toString(), "5.0", "coin", "Sword");
    }

    @Test
    void theGameIsAskedWithNoLockHeldAndASecondMoveWaitsItsTurn() {
        hand = new Stored("demo:power_ring", "{}");
        List<Result<String>> second = new ArrayList<>();
        meanwhile = () -> {
            meanwhile = () -> {};
            second.add(equipment.unequip(ANA, "ring#0"));
        };

        equipment.equip(ANA, "ring", 0);
        equipment.refresh(ANA);
        bag.put(3, new Stored("demo:power_ring", "{}"));
        equipment.equipFromBag(ANA, 3);
        equipment.unequip(ANA, "ring#0");

        assertThat(second).extracting(result -> result.error().code()).containsExactly("Accessory.Busy");
        assertThat(locked).isEmpty();
    }

    // A service of its own over a store whose saves can fail, as after a restart.
    private EquipmentService again(boolean[] saving) {
        StateStore<AccessorySlot.State> store = new StateStore<>() {
            @Override
            public AccessorySlot.State load(PlayerId player) {
                return saved.getOrDefault(player, AccessorySlot.State.EMPTY);
            }

            @Override
            public void save(PlayerId player, AccessorySlot.State state) {
                trySave(player, state);
            }

            @Override
            public boolean trySave(PlayerId player, AccessorySlot.State state) {
                boolean works = saving[0] && !player.equals(cannotSave);
                if (works) {
                    saved.put(player, state);
                }
                return works;
            }
        };
        PlayerItems items = (PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PlayerItems.class}, (proxy, method, args) -> {
                    return switch (method.getName()) {
                        case "give" -> {
                            if (giveThrows.equals("before")) {
                                throw new IllegalStateException("broke");
                            }
                            boolean gave = canGive && given.add((Stored) args[1]);
                            if (giveThrows.equals("after")) {
                                throw new IllegalStateException("broke");
                            }
                            yield gave;
                        }
                        case "held" -> Optional.ofNullable(hand).map(Stored::itemId);
                        case "takeHeld" -> Optional.of(new Stored("demo:other", "{}"));
                        case "worn" -> Set.of();
                        default -> Optional.empty();
                    };
                });
        PowersApi powers = (PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        EquipmentService service = new EquipmentService(TestTables.fresh(), items, store, powers);
        service.log(log::add);
        service.register(new AccessorySlot("ring", "Ring", 2));
        service.fit("demo:power_ring", "ring");
        return service;
    }

    private String giveThrows = "";
    private final List<String> log = new ArrayList<>();

    private final Stored ring = new Stored("Ring_Iron", "data");

    private void oneWaiting() {
        saved.put(ANA, new AccessorySlot.State(Map.of(), List.of(ring)));
    }

    @Test
    void aWaitingItemSurvivesARestartAndComesBackOnce() {
        oneWaiting();
        EquipmentService restarted = again(new boolean[] {true});
        assertThat(restarted.waiting(ANA)).containsExactly("Ring_Iron");

        restarted.refresh(ANA);
        restarted.tick();
        restarted.tick();

        assertThat(given).containsExactly(ring);
        assertThat(saved.get(ANA).waiting()).isEmpty();
    }

    @Test
    void aPlayerWhoLeavesKeepsWhatWaitsForThem() {
        oneWaiting();
        canGive = false;
        EquipmentService service = again(new boolean[] {true});
        service.refresh(ANA);
        service.tick();
        service.forget(ANA);
        canGive = true;
        service.tick();
        assertThat(given).isEmpty();
        assertThat(saved.get(ANA).waiting()).containsExactly(ring);

        service.refresh(ANA);
        service.tick();
        assertThat(given).containsExactly(ring);
    }

    @Test
    void aWaitingItemIsNotHandedBackWhileThatCannotBeSaved() {
        oneWaiting();
        boolean[] saving = {false};
        EquipmentService service = again(saving);
        service.refresh(ANA);
        service.tick();
        assertThat(given).as("it would come back a second time after rejoining").isEmpty();

        saving[0] = true;
        service.tick();
        assertThat(given).containsExactly(ring);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"before", "after"})
    void aGiveThatThrowsCountsAsGivenAndSaysSo(String when) {
        oneWaiting();
        giveThrows = when;
        EquipmentService service = again(new boolean[] {true});
        service.refresh(ANA);

        service.tick();
        giveThrows = "";
        service.tick();

        assertThat(given).hasSize(when.equals("after") ? 1 : 0);
        assertThat(service.waiting(ANA)).isEmpty();
        assertThat(saved.get(ANA).waiting()).isEmpty();
        assertThat(log)
                .singleElement()
                .asString()
                .contains("Ring_Iron", ANA.value().toString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"before", "after"})
    void unequipWithAGiveThatThrowsEmptiesTheSlot(String when) {
        saved.put(ANA, new AccessorySlot.State(Map.of("ring#0", ring), List.of()));
        giveThrows = when;

        again(new boolean[] {true}).unequip(ANA, "ring#0");

        assertThat(saved.get(ANA).items()).isEmpty();
        assertThat(log)
                .singleElement()
                .asString()
                .contains("Ring_Iron", ANA.value().toString());
    }

    @Test
    void nothingIsUnequippedWhileThatCannotBeSaved() {
        saved.put(ANA, new AccessorySlot.State(Map.of("ring#0", ring), List.of()));

        Result<String> result = again(new boolean[] {false}).unequip(ANA, "ring#0");

        assertThat(result.error().code()).isEqualTo("Accessory.NotSaved");
        assertThat(given).isEmpty();
    }

    private void changesInTheHandWithAFullBag(EquipmentService service, PlayerId player) {
        hand = new Stored("demo:power_ring", "{}");
        canGive = false;
        service.equip(player, "ring", 0);
    }

    @Test
    void anItemKeptInMemoryOnlyOutlivesLeavingAndIsSavedLater() {
        boolean[] saving = {false};
        EquipmentService service = again(saving);
        changesInTheHandWithAFullBag(service, ANA);
        service.forget(ANA);
        assertThat(service.waiting(ANA)).containsExactly("demo:other");
        service.forget(ANA);

        saving[0] = true;
        service.tick();

        assertThat(saved.get(ANA).waiting()).extracting(Stored::itemId).containsExactly("demo:other");
    }

    // The one player whose saves keep failing while the others work.
    private PlayerId cannotSave;

    @Test
    void whoeverWasSavedMeanwhileTakesNoPlaceAmongThoseStillWaiting() {
        boolean[] saving = {false};
        EquipmentService service = again(saving);
        PlayerId unlucky = PlayerId.of(new UUID(2, 0));
        cannotSave = unlucky;
        changesInTheHandWithAFullBag(service, unlucky);
        service.forget(unlucky);
        for (int number = 1; number <= 99; number++) {
            PlayerId player = PlayerId.of(new UUID(1, number));
            changesInTheHandWithAFullBag(service, player);
            service.forget(player);
        }
        saving[0] = true;
        service.tick();
        saving[0] = false;

        PlayerId next = PlayerId.of(new UUID(3, 0));
        changesInTheHandWithAFullBag(service, next);
        service.forget(next);

        assertThat(log).noneMatch(line -> line.contains("is lost"));
        assertThat(service.waiting(unlucky)).isNotEmpty();
    }

    @Test
    void onlySoManyPlayersWhoLeftAreKeptInMemory() {
        boolean[] saving = {false};
        EquipmentService service = again(saving);
        for (int number = 1; number <= 101; number++) {
            PlayerId player = PlayerId.of(new UUID(1, number));
            changesInTheHandWithAFullBag(service, player);
            service.forget(player);
        }

        saving[0] = true;
        service.tick();

        assertThat(saved).hasSize(100);
        assertThat(log).anyMatch(line -> line.contains("is lost") && line.contains("demo:other"));
    }

    @Test
    void anUpgradeTakesItsItemsTimesTheLevelOrNoneOfThem() {
        Map<PlayerId, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State> levels = new HashMap<>();
        Map<String, Integer> carried = new HashMap<>(Map.of("ore", 7, "leather", 2));
        EquipmentService service = new EquipmentService(
                TestTables.fresh(),
                (PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {PlayerItems.class},
                        (proxy, method, args) -> switch (method.getName()) {
                            case "held" -> Optional.of("Sword");
                            case "count" -> carried.getOrDefault((String) args[1], 0);
                            case "takeAll" -> {
                                for (Object one : (List<?>) args[1]) {
                                    var cost = (net.ofatech.helixcore.domain.model.ability.ItemCost) one;
                                    carried.merge(cost.itemId(), -cost.count(), Integer::sum);
                                }
                                yield true;
                            }
                            case "worn" -> Set.of();
                            default -> method.getReturnType() == boolean.class ? false : Optional.empty();
                        }),
                new StateStore<>() {
                    @Override
                    public AccessorySlot.State load(PlayerId player) {
                        return AccessorySlot.State.EMPTY;
                    }

                    @Override
                    public void save(PlayerId player, AccessorySlot.State state) {}
                },
                (PowersApi) java.lang.reflect.Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null));
        service.upgrades(
                new StateStore<>() {
                    @Override
                    public net.ofatech.helixcore.domain.model.item.ItemUpgrade.State load(PlayerId player) {
                        return levels.getOrDefault(
                                player, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, net.ofatech.helixcore.domain.model.item.ItemUpgrade.State state) {
                        levels.put(player, state);
                    }
                },
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 0;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return false;
                    }
                });
        service.register(
                "demo",
                0,
                new net.ofatech.helixcore.domain.model.item.ItemUpgrade(
                        "Sword",
                        3,
                        Optional.empty(),
                        List.of(
                                new net.ofatech.helixcore.domain.model.ability.ItemCost("ore", 2),
                                new net.ofatech.helixcore.domain.model.ability.ItemCost("leather", 1)),
                        List.of()));

        service.upgrade(ANA);
        assertThat(service.level(ANA, "Sword")).isEqualTo(1);
        assertThat(carried).containsEntry("ore", 5).containsEntry("leather", 1);
        // Level 2 takes 4 ore and 2 leather: one leather short, so nothing is taken.
        assertThat(service.upgrade(ANA)).isEqualTo("Level 2 needs 2 leather.");
        assertThat(carried).containsEntry("ore", 5).containsEntry("leather", 1);
        carried.put("leather", 2);
        service.upgrade(ANA);
        assertThat(service.level(ANA, "Sword")).isEqualTo(2);
        assertThat(carried).containsEntry("ore", 1).containsEntry("leather", 0);
    }
}
