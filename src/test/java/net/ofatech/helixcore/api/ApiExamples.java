package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Rite;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.creature.EncounterScale;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.model.item.Weapon;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.need.Need;
import net.ofatech.helixcore.domain.model.need.Weakness;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Meter;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.model.progress.Drill;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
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
        // end
    }

    static void individuals(HelixCoreApi api, UUID entity) {
        // example: individuals
        // The player or the group that answers for a creature, such as the one that killed somebody.
        var who = api.individuals().answererOf(entity);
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
}
