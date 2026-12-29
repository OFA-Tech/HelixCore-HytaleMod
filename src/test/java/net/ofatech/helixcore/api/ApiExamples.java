package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.kit.*;
import net.ofatech.helixcore.domain.model.ability.*;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Action.Target;
import net.ofatech.helixcore.domain.model.action.Rite;
import net.ofatech.helixcore.domain.model.combo.*;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.creature.EncounterScale;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;
import net.ofatech.helixcore.domain.model.item.ItemPower;
import net.ofatech.helixcore.domain.model.item.Weapon;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.need.Need;
import net.ofatech.helixcore.domain.model.need.Weakness;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.model.power.Meter;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.model.progress.Drill;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TribeRank;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.model.world.Resident;
import net.ofatech.helixcore.domain.model.world.Waypoint;

/**
 * The examples of docs/api.md. They are written here so that the compiler reads them and {@code ApiDocTest} runs
 * them; the guide holds the lines between each pair of markers, word for word.
 */
final class ApiExamples {

    private ApiExamples() {}

    static void afflictions(HelixCoreApi api, PlayerId player) {
        // example: afflictions
        var bitten = new Affliction.Stage(
                "Bitten", Duration.ZERO, "The bite burns.", List.of(), List.of(new Action.Xp(1)), false);
        api.afflictions().register("mypack", 0, new Affliction("mypack:venom", "Venom", List.of(bitten)));
        api.afflictions().afflict(player, "mypack:venom");
        api.afflictions().cure(player, "mypack:venom");
        // end
    }

    static void aging(HelixCoreApi api, PlayerId player) {
        // example: aging
        var elder = new Aging.Stage(
                "Elder",
                300,
                "You are an elder now.",
                List.of(new Contribution.TraitBonus("mypack:guile", 1)),
                List.of());
        api.aging()
                .register(
                        "mypack",
                        0,
                        new Aging("mypack:vampire", "Vampire", Optional.empty(), true, List.of(elder), List.of()));
        api.aging().register("mypack", 0, new Aging.OfItem("mypack:young_wine", "mypack:old_wine", 7));
        api.aging().add(player, "mypack:vampire", 10);
        long days = api.aging().age(player, "mypack:vampire");
        api.aging().setYearDays("mypack:vampire", 365);
        api.aging().clearYearDays("mypack:vampire");
        api.aging().setYearGain("mypack:vampire", "mypack:strength", 1, 5);
        api.aging().clearYearGain("mypack:vampire", "mypack:strength");
        // end
    }

    static void bonds(HelixCoreApi api, PlayerId player, PlayerId other) {
        // example: bonds
        var sworn = new Bond.Stage("Sworn", 30, "Your bond holds.", List.of());
        api.bonds().register("mypack", 0, new Bond.Kind("mypack:oath", "Oath", 1, 16, List.of(sworn)));
        var offered = api.bonds().offer(player, other, "mypack:oath");
        var made = api.bonds().accept(other);
        api.bonds().end(player, other, "mypack:oath");
        // end
    }

    static void duels(HelixCoreApi api, PlayerId player, PlayerId other) {
        // example: duels
        var challenged = api.duels().challenge(player, other);
        var begun = api.duels().accept(other);
        var opponent = api.duels().opponent(player);
        api.duels().giveUp(player);
        // end
    }

    static void encounters(HelixCoreApi api) {
        // example: encounters
        api.encounters()
                .reward(
                        "mypack",
                        0,
                        new EncounterReward("mypack:den", List.of(new Action.Xp(50)), Duration.ofHours(20)));
        api.encounters()
                .scale(
                        "mypack",
                        0,
                        new EncounterScale(
                                "Den", List.of(new Leveling.Attribute.Scaling("helixcore:strength", 0, 0.1)), 4));
        api.encounters().onReward(paid -> System.out.println(paid.players().size() + " paid"));
        api.encounters().start("Den", new Home.Spot("default", 0, 64, 0));
        // end
    }

    static void flags(HelixCoreApi api) {
        // example: flags
        api.flags().set("mypack:seal_broken", true);
        boolean broken = api.flags().has("mypack:seal_broken");
        // end
    }

    static void homes(HelixCoreApi api, PlayerId player, PlayerId guest) {
        // example: homes
        api.homes().rules(HomeRules.DEFAULT);
        api.homes().register("mypack", 0, new Resident("mypack:smith", "Smith", "Smith_Role", "beaten:Den"));
        api.homes().invite(player, guest, true);
        var homes = api.homes().of(player);
        var standing = api.homes().standing(guest);
        var smith = api.homes().townsperson("mypack:smith");
        // end
    }

    static void individuals(HelixCoreApi api, PlayerId player, UUID entity) {
        // example: individuals
        // The player or the group that answers for a creature, such as the one that killed somebody.
        var who = api.individuals().answererOf(entity);
        boolean rides = api.individuals().mayRide(player, entity);
        var leaveIt = api.individuals().keeps(entity);
        // end
    }

    static void memory(HelixCoreApi api, PlayerId player, UUID entity) {
        // example: memory
        PlayerId creature = PlayerId.of(entity);
        api.memory().change(creature, player, 0.2, -0.5);
        var view = api.memory().view(creature, player);
        api.memory().onChange(change -> System.out.println(change));
        boolean forgotten = api.memory().forget(player);
        // end
    }

    static void meters(HelixCoreApi api) {
        // example: meters
        var full = new Meter.Threshold(1, "Rage!", List.of(), List.of());
        api.meters()
                .register(
                        "mypack",
                        0,
                        new Meter(
                                "mypack:rage",
                                Map.of("hit", 5.0, "hurt", 10.0),
                                2,
                                Duration.ofSeconds(8),
                                List.of(full)));
        // end
    }

    static void needs(HelixCoreApi api, PlayerId player) {
        // example: needs
        api.needs().register("mypack", 0, Need.consumed("mypack:blood", 0.01));
        api.needs()
                .register(
                        "mypack",
                        0,
                        new Weakness(
                                "mypack:sunlight",
                                "Sunlight",
                                (who, facts) -> true,
                                "The sun burns.",
                                List.of(),
                                List.of()));
        api.needs().exposed(player, "mypack:heat", 0.5);
        var rating = api.needs().rating(player, "mypack:heat");
        // end
    }

    static void weaknessText(HelixCoreApi api) {
        // example: weaknessText
        api.needs()
                .register(
                        "mypack",
                        0,
                        new Weakness(
                                "mypack:sunlight",
                                Text.key("mypack.sunlight.name", "Sunburn"),
                                (who, facts) -> true,
                                Text.key("mypack.sunlight.warning", "The sun burns."),
                                List.of(),
                                List.of()));
        // end
    }

    static void rites(HelixCoreApi api) {
        // example: rites
        api.rites()
                .register(
                        "mypack",
                        0,
                        new Rite(
                                "mypack:circle",
                                "Circle",
                                "Rock_Stone",
                                List.of(new Rite.Ring("Rock_Stone", 3, 8)),
                                List.of(),
                                List.of(),
                                Optional.empty(),
                                Duration.ofMinutes(5),
                                List.of(new Action.Xp(25))));
        // end
    }

    static void tribes(HelixCoreApi api, PlayerId player) {
        // example: tribes
        TribeRank digger = new TribeRank(
                "digger",
                Text.of("Digger"),
                0,
                Set.of(TribeRank.Right.CUT, TribeRank.Right.BUILD),
                0,
                Duration.ZERO,
                0);
        TribeRank boss = new TribeRank("boss", Text.of("Boss"), 1, Set.of(TribeRank.Right.LEAD), 0, Duration.ZERO, 0);
        api.tribes().register("mymod:kobold", new Ranks(List.of(digger, boss)), TreeKind.standard());
        api.tribes().found("mymod:kobold", "default", 100, 200, answer -> System.out.println(answer));
        api.tribes().peoples().forEach(people -> System.out.println(people.kind() + " for " + people.race()));
        api.tribes().registerPeople("mymod:golem", new TribesApi.People(false));
        api.tribes().camps().forEach(camp -> api.tribes().stop(camp.id()));
        api.tribes().onChange(change -> System.out.println(change.what()));
        api.tribes().camps().forEach(camp -> {
            if (api.tribes().befriend(player, camp.id())) {
                api.tribes().part(player, camp.id());
            }
            api.tribes().untie(camp.id());
        });
        api.tribes().of("my-group").forEach(ours -> {
            System.out.println(ours.tie());
            api.tribes().neighbours(player, ours.id()).forEach(near -> System.out.println(near.standing()));
        });
        api.tribes().rule(new CampRule() {
            @Override
            public boolean mayFell(Camp camp, BlockSpot base) {
                return base.y() > 40;
            }
        });
        // end
    }

    static void rivals(HelixCoreApi api, PlayerId player, UUID entity) {
        // example: rivals
        api.rivals()
                .register(
                        "mypack",
                        0,
                        "Trork_Warrior",
                        new RivalKind(0.25, 2, List.of("Grim"), Map.of(), Map.of(), List.of(new Action.Xp(100))));
        api.rivals().make(PlayerId.of(entity), player);
        api.rivals().of(player).forEach(rival -> api.rivals().send(rival.id()));
        api.rivals().onChange(change -> System.out.println(change.what()));
        api.rivals().refuse(player, true);
        // end
    }

    static void standings(HelixCoreApi api, PlayerId player) {
        // example: standings
        var saint = new Standing.Rank("Saint", 50, 100);
        api.standings().register("mypack", 0, new Standing("mypack:karma", "Karma", -100, 100, List.of(saint)));
        api.standings().reward("kill:Villager", "mypack:karma", -10);
        double karma = api.standings().add(player, "mypack:karma", 5);
        var rank = api.standings().rank(player, "mypack:karma");
        // end
    }

    static void training(HelixCoreApi api, PlayerId player) {
        // example: training
        api.training()
                .register(
                        "mypack",
                        0,
                        new Drill(
                                "mypack:strikes",
                                "Strikes",
                                Drill.Kind.TIMING,
                                5,
                                9,
                                Duration.ofSeconds(10),
                                "mypack:ki",
                                2));
        boolean opened = api.training().open(player, "mypack:strikes");
        // end
    }

    static void travel(HelixCoreApi api, PlayerId player) {
        // example: travel
        api.travel()
                .register(
                        "mypack", 0, new Waypoint("mypack:gate", "Gate", "default", 0, 64, 0, Optional.empty(), false));
        api.travel().discover(player, "mypack:gate");
        var gone = api.travel().travel(player, "mypack:gate");
        // end
    }

    static void uniques(HelixCoreApi api, PlayerId player) {
        // example: uniques
        api.uniques()
                .register(
                        "mypack",
                        0,
                        new Unique(
                                "mypack:crown",
                                "Crown",
                                List.of(new Contribution.TraitBonus("helixcore:strength", 0.2)),
                                true));
        var claimed = api.uniques().claim(player, "mypack:crown");
        var holder = api.uniques().holder("mypack:crown");
        api.uniques().release("mypack:crown");
        // end
    }

    static void weapons(HelixCoreApi api, PlayerId player) {
        // example: weapons
        var sealed = new Weapon.Stage("Sealed", 0, List.of(), List.of(), Optional.empty(), "");
        var awake = new Weapon.Stage("Awake", 100, List.of(), List.of(), Optional.empty(), "It wakes.");
        api.weapons()
                .register(
                        "mypack",
                        0,
                        new Weapon(
                                "mypack:fang",
                                "Fang",
                                "Weapon_Sword_Iron",
                                Map.of("kill", 5L),
                                List.of(sealed, awake)));
        var unlocked = api.weapons().evolve(player, "mypack:fang");
        var released = api.weapons().release(player, "mypack:fang");
        api.weapons().seal(player, "mypack:fang");
        // end
    }

    static void findExample() {
        // example: find
        HelixCoreApi.find().ifPresent(api -> {
            /* register here */
        }); // empty if HelixCore turned itself off
        // end
    }

    static void abilitiesExample(HelixCoreApi api) {
        var abilities = api.abilities();
        // example: abilities
        abilities.register(new Ability("mymod:fireball", Activation.PRESS) {
            public Duration cooldown(AbilityInstance instance) {
                return Duration.ofSeconds(3);
            }

            public Optional<Cost> cost() {
                return Optional.of(new Cost("mana", 20));
            }

            public void onUse(PlayerId player, AbilityUse use) {
                /* your effect */
            }
        });
        // end
    }

    static void combosExample(HelixCoreApi api) {
        var abilities = api.abilities();
        var gap = Duration.ofSeconds(1);
        // example: combos
        abilities.register(new Combo(
                "mymod:finisher",
                List.of(
                        ComboStep.of("mymod:jab", gap),
                        ComboStep.of("mymod:jab", gap),
                        ComboStep.of("mymod:kick", gap).perfectBetween(Duration.ofMillis(250), Duration.ofMillis(450))),
                "mymod:uppercut"));
        // end
    }

    static void powersExample(HelixCoreApi api, PlayerId playerId) {
        var powers = api.powers();
        // example: powers
        powers.set(playerId, "mymod:crown", List.of(new Contribution.TraitBonus("helixcore:max-health", 20)));
        powers.set(playerId, "mymod:crown", List.of()); // the crown came off
        // end
    }

    static void energiesExample(HelixCoreApi api, PlayerId playerId) {
        var energies = api.energies();
        // example: energies
        energies.register(new Resource("blood", "Blood", 20, 0));
        energies.add(playerId, "blood", 5); // fed
        // end
    }

    static void levelsExample(HelixCoreApi api) {
        var levels = api.levels();
        // example: levels
        levels.configure(new Leveling(
                100, 100, 1.1, 3, 1)); // max level, first level's xp, growth, attribute and skill points per level
        levels.reward("kill", 20); // HelixCore fires kill and kill:<NPC role> or kill:player
        levels.register(new Leveling.Attribute(
                "mymod:strength",
                "Strength",
                99,
                List.of(new Leveling.Attribute.Scaling("helixcore:strength", 0, 0.02))));
        levels.register(new Leveling.Rank("mymod:rank-s", "S", 80, List.of()));
        // end
    }

    static void areas(HelixCoreApi api) {
        // example: areas
        var areas = api.areas();
        var range = areas.area("world");
        var saved = areas.setArea("world", 1, 20);
        var removed = areas.removeArea("world");
        var hunters = areas.hunterRoles("world");
        areas.setHunterRoles("world", List.of("Wolf"));
        var margin = areas.hunterLevelMargin().get();
        areas.hunterLevelMargin().set(10);
        var cooldown = areas.hunterCooldownMinutes().get();
        areas.hunterCooldownMinutes().set(30);
        // end
    }

    static void contractsExample(HelixCoreApi api, PlayerId player) {
        String groupId = "a";
        String otherGroupId = "b";
        // example: contracts
        var peace = new Contract.Offer(Contract.NON_AGGRESSION, Contract.Side.PAYER, List.of(), "", 0, 7);
        api.contracts().offer(player, groupId, otherGroupId, peace);
        // end
    }

    static void formsKeptExample(HelixCoreApi api) {
        var forms = api.forms();
        var werewolf = Form.of("mymod:werewolf", "Werewolf", List.of());
        // example: formsKept
        forms.register(werewolf.keptOnLogout(GeneTrigger.Condition.knownNight()));
        // end
    }

    static void formsExample(HelixCoreApi api, PlayerId playerId) {
        var forms = api.forms();
        // example: forms
        forms.register(Form.of(
                        "mymod:wolf",
                        "Wolf",
                        List.of(
                                new Contribution.Look("model", "Wolf"), // the whole body becomes that model
                                new Contribution.TraitBonus("helixcore:move-speed", 1.4)))
                .lasting(Duration.ofSeconds(60)) // ends by itself; leave it out for "until left"
                .withCooldown(Duration.ofSeconds(30)));
        forms.enter(playerId, "mymod:wolf"); // Form.Unknown or Form.OnCooldown; fires the signal form:mymod:wolf
        forms.leave(playerId);
        // end
    }

    static void itemsExample(HelixCoreApi api) {
        var items = api.items();
        // example: items
        items.register(new AccessorySlot("ring", "Ring", 2));
        items.fit("Some_Game_Item_Id", "ring");
        items.register(new ItemPower(
                "Some_Game_Item_Id",
                ItemPower.Where.ACCESSORY,
                List.of(new Contribution.EnergyAccess("willpower"), new Contribution.AbilityGrant("mymod:construct"))));
        items.register(new ItemPower(
                "Some_Armor_Id", ItemPower.Where.WORN, List.of(new Contribution.TraitBonus("helixcore:flight", 1))));
        // end
    }

    static void actionsExample(HelixCoreApi api) {
        var abilities = api.abilities();
        // example: actions
        abilities.register(new ScriptedAbility(
                api.actions(),
                new ScriptedAbility.Spec("mymod:shockwave", Activation.PRESS)
                        .cooldown(Duration.ofSeconds(8))
                        .cost(new Cost("mana", 30))
                        .onUse(List.of(
                                new Action.Damage(Target.AROUND, 5, 8), new Action.Push(Target.AROUND, 5, 12)))));
        // end
    }

    static void signalsExample(HelixCoreApi api) {
        // example: signals
        Subscription kills = api.signals()
                .listen(
                        "mymod",
                        "kill",
                        event -> event.what()
                                .ifPresent(role -> remember(
                                        event.player(), role, event.damage().orElse(0))));
        // end
    }

    static void bestiaryExample(HelixCoreApi api) {
        // example: bestiary
        api.bestiary()
                .register(
                        "mymod",
                        0,
                        new BestiaryApi.Entry(
                                "mymod:wyrm",
                                Text.of("Wyrm"),
                                Text.of("Dragons"),
                                Text.of("Look up."),
                                List.of("My_Dragon"),
                                List.of(new BestiaryApi.Part(
                                        BestiaryApi.Part.Kind.PARAGRAPH, Text.of("Sleeps a lot."), null)),
                                List.of()));
        // end
    }

    static void kindsExample(HelixCoreApi api) {
        // example: kinds
        KindsApi kinds = api.kinds();
        kinds.action("mymod", 0, "mymod:shockwave", (player, values) -> shake(player, values.number("radius", 5)));
        kinds.requirement("mymod", 0, "mymod:bloodline-age", (player, values) -> age(player) >= values.number("min"));
        kinds.condition("mymod", 0, "mymod:full-moon", (player, values) -> moon.full());
        // end
    }

    static void movementExample(HelixCoreApi api, PlayerId player) {
        // example: movement
        var movement = api.movement();
        boolean hooked = movement.pull(player, 30, 28);
        boolean tied = movement.swing(player, 40);
        movement.release(player);
        movement.fly(player, Optional.of(new MovementApi.Flight(2.5, true, 4, 12, "")));
        movement.fly(player, Optional.empty());
        if (movement.grab(player, 20, 4)) {
            movement.hurl(player, 25);
        }
        movement.particles(player, "Explosion_Small");
        var target = movement.lookedAt(player, 16);
        // end
    }

    static void kitsExample(HelixCoreApi api) {
        var abilities = api.abilities();
        // example: kits
        abilities.register(GrappleAbility.pull("mymod:hook", api.movement(), 30, 28));
        abilities.register(GrappleAbility.swing("mymod:web", api.movement(), 40));
        abilities.register(new FlightAbility(
                "mymod:flight",
                api.movement(),
                new MovementApi.Flight(2.5, true, 4, 12, ""))); // speed, breaks blocks, landing radius and damage
        abilities.register(
                new TransmitAbility("mymod:turn", api.movement(), api.genetics(), Set.of("mymod:vampirism"), 4));
        // end
    }

    static void scriptedKitExample(HelixCoreApi api) {
        var abilities = api.abilities();
        // example: scriptedKit
        abilities.register(new ScriptedAbility(
                api.actions(),
                new ScriptedAbility.Spec("mymod:roar", Activation.PRESS)
                        .cooldown(Duration.ofSeconds(20))
                        .onUse(List.of(new Action.Push(Target.AROUND, 8, 6)))));
        // end
    }

    static void telekinesisExample(HelixCoreApi api) {
        var abilities = api.abilities();
        // example: telekinesis
        abilities.register(
                new TelekinesisAbility("mymod:telekinesis", api.movement(), 20, 4, 25).switchingOffWith(abilities));
        // end
    }

    // What the examples call that a mod would have of its own.
    private static void shake(PlayerId player, double radius) {}

    private static int age(PlayerId player) {
        return 0;
    }

    private static void remember(PlayerId player, String role, double damage) {}

    private static final class moon {
        static boolean full() {
            return false;
        }
    }

    static void constructs(HelixCoreApi api, PlayerId player) {
        // example: constructs
        var saved = api.constructs().save(player, "Hammer", 3);
        api.constructs().choose(player, "Hammer");
        var kept = api.constructs().of(player);
        api.constructs().delete(player, "Hammer");
        // end
    }

    static void tracking(HelixCoreApi api, PlayerId player) {
        // example: tracking
        var tracked = api.tracking().track(player, "demo:hunt");
        // end
    }

    static void byHand(HelixCoreApi api, PlayerId player) {
        // example: byHand
        api.weapons().grow(player, "demo:blade", 100);
        var read = api.abilities().read(player);
        api.abilities().refresh(player);
        var selected = api.groups().select(player, "g1");
        // end
    }

    static void offers(HelixCoreApi api, PlayerId player) {
        // example: offers
        var gift = api.offers()
                .register(
                        "mymod",
                        0,
                        new net.ofatech.helixcore.domain.model.offer.Offer(
                                "mymod:gift",
                                Text.of("A gift"),
                                1,
                                60,
                                List.of(new net.ofatech.helixcore.domain.model.offer.Offer.Option(
                                        "coins", Text.of("Coins"), null, List.of(new Action.Xp(100))))));
        api.signals().listen("mymod", "offer:mymod:gift", event -> event.player());
        api.signals().listen("mymod", "offer-refused:mymod:gift", event -> event.player());
        api.signals().listen("mymod", "offer-timeout:mymod:gift", event -> event.player());
        api.offers().give(player, "mymod:gift");
        var open = api.offers().current(player);
        // gift.close() takes the offer out again
        // end
    }

    static void registries(HelixCoreApi api) {
        // example: registries
        var abilities = api.abilities().registered();
        var quests = api.progress().registeredQuests();
        var trees = api.progress().trees();
        var races = api.genetics().races();
        var options = api.choices().registered();
        var powers = api.uniques().registered();
        var places = api.travel().registered();
        var forms = api.forms().registered();
        var energies = api.energies().registered();
        var weapons = api.weapons().registered();
        var standings = api.standings().registered();
        var drills = api.training().drills();
        // end
    }
}
