package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.item.WeaponService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.item.Weapon;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Meter;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** A bar that fills from hits, and a weapon that grows and is released. */
class MeterAndWeaponTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private Instant now = Instant.parse("2026-11-29T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };

    private final Map<String, List<Contribution>> carried = new HashMap<>();
    private final List<String> warned = new ArrayList<>();
    private final List<Action> ran = new ArrayList<>();
    private Optional<String> inHand = Optional.empty();
    private int level = 1;

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("energies")) {
                    return Set.of("rage", "spirit");
                }
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    carried.put((String) args[1], gives);
                }
                return null;
            });

    private static <T> StateStore<T> memory(T empty) {
        Map<PlayerId, T> saved = new HashMap<>();
        return new StateStore<>() {
            @Override
            public T load(PlayerId player) {
                return saved.getOrDefault(player, empty);
            }

            @Override
            public void save(PlayerId player, T state) {
                saved.put(player, state);
            }
        };
    }

    private final EnergyService energies = new EnergyService(
            TestTables.fresh(),
            new Energy() {
                @Override
                public double available(PlayerId player, String resource) {
                    return 0;
                }

                @Override
                public boolean spend(PlayerId player, String resource, double amount) {
                    return true;
                }
            },
            memory(Resource.State.EMPTY),
            (player, energy) -> true,
            (player, energy) -> false,
            clock);

    private final Requirement.Facts who = new Requirement.Facts() {
        @Override
        public int level() {
            return level;
        }

        @Override
        public double standing(String standingId) {
            return 0;
        }

        @Override
        public double trait(String traitId) {
            return 0;
        }

        @Override
        public boolean chosen(String choiceId) {
            return false;
        }

        @Override
        public double mastery(String abilityId) {
            return 0;
        }

        @Override
        public double energy(String energyId) {
            return 0;
        }

        @Override
        public boolean owns(String treeId, String nodeId) {
            return false;
        }
    };

    @Test
    void anAddonIsAskedWhatAStageNeedsWithoutTheLock() {
        List<Boolean> locked = new ArrayList<>();
        WeaponService[] weapons = new WeaponService[1];
        Requirement.Facts asking = (Requirement.Facts) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Requirement.Facts.class}, (proxy, method, args) -> {
                    locked.add(Thread.holdsLock(weapons[0]));
                    if (method.getName().equals("unmet")) {
                        return Optional.empty();
                    }
                    return method.invoke(who, args);
                });
        weapons[0] = new WeaponService(
                TestTables.fresh(),
                memory(Weapon.State.EMPTY),
                powers,
                player -> inHand,
                energies,
                player -> asking,
                (player, title, text) -> warned.add(text));
        Requirement elder =
                new Requirement.Custom("mymod:elder", net.ofatech.helixcore.domain.model.kind.Values.NONE, "an elder");
        weapons[0].register(new Weapon(
                "demo:blade",
                "Blade",
                "Demo_Blade",
                Map.of(),
                List.of(
                        new Weapon.Stage("Sealed", 0, List.of(), List.of(), Optional.empty(), ""),
                        new Weapon.Stage(
                                "Awake",
                                0,
                                List.of(new Requirement.Level(0), elder),
                                List.of(),
                                Optional.empty(),
                                ""))));

        assertThat(weapons[0].evolve(ANA, "demo:blade").isSuccess()).isTrue();
        assertThat(locked).containsExactly(false, false);
    }

    @Test
    void aSkillNodeTakenBackSinceItWasAskedEvolvesNothing() {
        List<String> asked = new ArrayList<>();
        Requirement.Facts respecced = (Requirement.Facts) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Requirement.Facts.class}, (proxy, method, args) -> {
                    if (method.getName().equals("owns")) {
                        asked.add("owns");
                        return asked.size() == 1;
                    }
                    return method.invoke(who, args);
                });
        WeaponService weapons = new WeaponService(
                TestTables.fresh(),
                memory(Weapon.State.EMPTY),
                powers,
                player -> inHand,
                energies,
                player -> respecced,
                (player, title, text) -> warned.add(text));
        weapons.register(new Weapon(
                "demo:blade",
                "Blade",
                "Demo_Blade",
                Map.of(),
                List.of(
                        new Weapon.Stage("Sealed", 0, List.of(), List.of(), Optional.empty(), ""),
                        new Weapon.Stage(
                                "Awake",
                                0,
                                List.of(new Requirement.OwnsNode("demo:tree", "elder", "the elder node")),
                                List.of(),
                                Optional.empty(),
                                ""))));

        assertThat(weapons.evolve(ANA, "demo:blade").error().code()).isEqualTo("Weapons.NotReady");
    }

    @Test
    void whatAStageGivesAndWhatItSaysLeaveTheWeaponsLock() {
        List<Boolean> locked = new ArrayList<>();
        WeaponService[] weapons = new WeaponService[1];
        net.ofatech.helixcore.api.PowersApi watched = (net.ofatech.helixcore.api.PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {net.ofatech.helixcore.api.PowersApi.class},
                (proxy, method, args) -> {
                    locked.add(Thread.holdsLock(weapons[0]));
                    return null;
                });
        List<String> said = new ArrayList<>();
        weapons[0] = new WeaponService(
                TestTables.fresh(),
                memory(Weapon.State.EMPTY.withUnlocked("demo:blade", 0)),
                watched,
                player -> inHand,
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        return false;
                    }
                },
                player -> who,
                (player, title, text) -> {
                    locked.add(Thread.holdsLock(weapons[0]));
                    said.add(text);
                });
        weapons[0].register(new Weapon(
                "demo:blade",
                "Blade",
                "Demo_Blade",
                Map.of(),
                List.of(
                        new Weapon.Stage("Sealed", 0, List.of(), List.of(), Optional.empty(), ""),
                        new Weapon.Stage(
                                "Awake", 0, List.of(), List.of(), Optional.of(new Cost("spirit", 1)), "Awake."))));
        weapons[0].load(ANA);
        inHand = Optional.of("Demo_Blade");

        assertThat(weapons[0].evolve(ANA, "demo:blade").isSuccess()).isTrue();
        assertThat(weapons[0].release(ANA, "demo:blade").isSuccess()).isTrue();
        weapons[0].tick();
        assertThat(weapons[0].released(ANA, "demo:blade"))
                .as("a refused upkeep seals it")
                .isZero();
        weapons[0].release(ANA, "demo:blade");
        weapons[0].seal(ANA, "demo:blade");

        assertThat(said).contains("Awake.", "It seals itself: you cannot keep it released.");
        assertThat(locked).isNotEmpty().containsOnly(false);
    }

    @Test
    void rageFillsFromHitsDrainsWhenIdleAndItsThresholdsComeAndGo() {
        energies.register(new Resource("rage", "Rage", 100, 0).startingEmpty());
        Action transform = new Action.EnterForm("hulk");
        MeterService meters = new MeterService(
                TestTables.fresh(),
                energies,
                powers,
                (player, actions) -> ran.addAll(actions),
                (player, title, body) -> warned.add(title + ": " + body),
                clock);
        meters.register(new Meter(
                "rage",
                Map.of("hit", 25.0),
                10,
                Duration.ofSeconds(3),
                List.of(
                        new Meter.Threshold(
                                0.5, "You are enraged.", List.of(), List.of(new TraitBonus("strength", 0.2))),
                        new Meter.Threshold(1, "", List.of(transform), List.of()))));
        meters.load(ANA);

        meters.onSignal(ANA, "hit", 1);
        assertThat(carried).as("a quarter full: nothing yet").doesNotContainKey("meter:rage:0");
        meters.onSignal(ANA, "kill", 1);
        meters.onSignal(ANA, "hit", 1);
        assertThat(energies.available(ANA, "rage")).isEqualTo(50);
        assertThat(carried.get("meter:rage:0")).containsExactly(new TraitBonus("strength", 0.2));
        assertThat(warned).containsExactly("Rage: You are enraged.");

        meters.onSignal(ANA, "hit", 2);
        meters.onSignal(ANA, "hit", 1);
        assertThat(ran).as("full once, however many more hits land").containsExactly(transform);

        meters.tick();
        assertThat(energies.available(ANA, "rage")).as("not idle yet").isEqualTo(100);
        now = now.plusSeconds(4);
        for (int second = 0; second < 6; second++) {
            meters.tick();
        }
        assertThat(energies.available(ANA, "rage")).isEqualTo(40);
        assertThat(carried.get("meter:rage:0")).as("calmed down under half").isEmpty();
    }

    @Test
    void aWeaponGrowsWhileWieldedUnlocksStagesAndIsReleasedWhileItCanBePaidFor() {
        energies.register(new Resource("spirit", "Spirit", 100, 0).startingEmpty());
        WeaponService weapons = new WeaponService(
                TestTables.fresh(),
                memory(Weapon.State.EMPTY),
                powers,
                player -> inHand,
                energies,
                player -> who,
                (player, title, body) -> warned.add(title + ": " + body));
        weapons.register(new Weapon(
                "blade",
                "Zangetsu",
                "Katana",
                Map.of("kill", 10L),
                List.of(
                        new Weapon.Stage(
                                "Sealed", 0, List.of(), List.of(new AbilityGrant("slash")), Optional.empty(), ""),
                        new Weapon.Stage(
                                "Shikai",
                                20,
                                List.of(new Requirement.Level(5)),
                                List.of(new AbilityGrant("wave")),
                                Optional.of(new Cost("spirit", 5)),
                                "Shikai is yours."),
                        new Weapon.Stage("Bankai", 100, List.of(), List.of(), Optional.empty(), ""))));
        weapons.load(ANA);

        weapons.onSignal(ANA, "kill", 2);
        assertThat(weapons.of(ANA).xp("blade")).as("it only grows in the hand").isZero();
        assertThat(weapons.release(ANA, "blade").error().code()).isEqualTo("Weapons.NotWielded");

        inHand = Optional.of("katana");
        weapons.tick();
        assertThat(carried.get("weapon:blade")).containsExactly(new AbilityGrant("slash"));
        weapons.onSignal(ANA, "kill", 2);
        assertThat(weapons.evolve(ANA, "blade").error().description()).isEqualTo("Requires level 5.");
        assertThat(weapons.release(ANA, "blade").error().code()).isEqualTo("Weapons.NotUnlocked");

        level = 5;
        assertThat(weapons.evolve(ANA, "blade").value().name()).isEqualTo("Shikai");
        assertThat(warned).containsExactly("Zangetsu: Shikai is yours.");
        assertThat(weapons.evolve(ANA, "blade").error().code())
                .as("Bankai needs more experience")
                .isEqualTo("Weapons.NotReady");

        energies.add(ANA, "spirit", 5);
        assertThat(weapons.release(ANA, "blade").value().name()).isEqualTo("Shikai");
        assertThat(carried.get("weapon:blade"))
                .as("a stage is a moveset of its own")
                .containsExactly(new AbilityGrant("wave"));
        weapons.tick();
        assertThat(energies.available(ANA, "spirit")).as("the upkeep was paid").isZero();
        weapons.tick();
        assertThat(weapons.released(ANA, "blade"))
                .as("it seals itself when it cannot be paid for")
                .isZero();
        assertThat(carried.get("weapon:blade")).containsExactly(new AbilityGrant("slash"));

        inHand = Optional.empty();
        weapons.tick();
        assertThat(carried.get("weapon:blade")).as("put away, it gives nothing").isEmpty();
    }

    @Test
    void anUpkeepThatFailsDoesNotSkipTheOthers() {
        List<String> charged = new ArrayList<>();
        WeaponService weapons = new WeaponService(
                TestTables.fresh(),
                memory(Weapon.State.EMPTY.withUnlocked("demo:first", 1).withUnlocked("demo:second", 1)),
                powers,
                player -> inHand,
                new net.ofatech.helixcore.domain.ports.Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return 100;
                    }

                    @Override
                    public boolean spend(PlayerId player, String resource, double amount) {
                        charged.add(resource);
                        if (charged.size() == 1) {
                            throw new IllegalStateException("the world broke");
                        }
                        return true;
                    }
                },
                player -> who,
                (player, title, body) -> {});
        for (String name : List.of("first", "second")) {
            weapons.register(new Weapon(
                    "demo:" + name,
                    name,
                    "Katana",
                    Map.of(),
                    List.of(
                            new Weapon.Stage("Sealed", 0, List.of(), List.of(), Optional.empty(), ""),
                            new Weapon.Stage("Awake", 0, List.of(), List.of(), Optional.of(new Cost(name, 1)), ""))));
        }
        weapons.load(ANA);
        inHand = Optional.of("Katana");
        weapons.release(ANA, "demo:first").value();
        weapons.release(ANA, "demo:second").value();
        List<String> log = new ArrayList<>();
        weapons.log(log::add);

        weapons.tick();

        assertThat(charged).containsExactlyInAnyOrder("first", "second");
        assertThat(log).singleElement().asString().contains("the world broke");
    }

    @Test
    void theWeaponsTabHidesAWeaponNeverWieldedAndMarksAFinishedOne() {
        WeaponService weapons = new WeaponService(
                TestTables.fresh(),
                memory(Weapon.State.EMPTY),
                powers,
                player -> inHand,
                energies,
                player -> who,
                (player, title, body) -> {});
        List<Weapon.Stage> one = List.of(new Weapon.Stage("Plain", 0, List.of(), List.of(), Optional.empty(), ""));
        weapons.register(new Weapon("demo:sword", "Sword", "Weapon_Sword", Map.of(), one));
        weapons.register(new Weapon("demo:fist", "Fist", "", Map.of(), one));

        var cards = net.ofatech.helixcore.application.hud.HubTabs.weapons(
                        weapons,
                        new net.ofatech.helixcore.application.progress.ProgressService(
                                TestTables.fresh(),
                                memory(net.ofatech.helixcore.domain.model.progress.SkillTree.State.EMPTY),
                                memory(net.ofatech.helixcore.domain.model.progress.Quest.State.EMPTY),
                                powers))
                .page(ANA)
                .cards();

        assertThat(cards)
                .extracting(
                        net.ofatech.helixcore.application.hud.HubSession.Card::title,
                        net.ofatech.helixcore.application.hud.HubSession.Card::note)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Fist", "Complete"));
    }
}
