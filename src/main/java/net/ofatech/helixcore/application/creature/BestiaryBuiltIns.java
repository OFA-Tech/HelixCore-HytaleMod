package net.ofatech.helixcore.application.creature;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.BestiaryApi;
import net.ofatech.helixcore.api.BestiaryApi.Entry;
import net.ofatech.helixcore.api.BestiaryApi.Part;
import net.ofatech.helixcore.application.Entries;

/** The vanilla creatures HelixCore lists itself, in its own words; any mod can replace one by its id. */
public final class BestiaryBuiltIns {

    private static final Text LIVESTOCK = Text.key("helixcore.bestiary.group.livestock", "Livestock");
    private static final Text WILD = Text.key("helixcore.bestiary.group.wild", "Wild beasts");
    private static final Text SMALL = Text.key("helixcore.bestiary.group.small", "Small creatures");
    private static final Text FOES = Text.key("helixcore.bestiary.group.foes", "Foes");

    private static final Text NEAR_PEOPLE =
            Text.key("helixcore.bestiary.hint.livestock", "Often found where there is grass to graze.");
    private static final Text OUT_THERE =
            Text.key("helixcore.bestiary.hint.wild", "Somewhere in the wilds, away from home.");
    private static final Text LOOK_DOWN =
            Text.key("helixcore.bestiary.hint.small", "Easy to miss. Look low and in dark corners.");
    private static final Text TROUBLE =
            Text.key("helixcore.bestiary.hint.foes", "Look for trouble and it will find you.");

    private BestiaryBuiltIns() {}

    public static void register(BestiaryApi bestiary) {
        for (Entry entry : all()) {
            bestiary.register("helixcore", Entries.BUILT_IN, entry);
        }
    }

    static List<Entry> all() {
        List<Entry> all = new ArrayList<>();
        all.add(livestock(
                "cow",
                game("Cow"),
                Text.key("helixcore.bestiary.seen.cow", "Slow, heavy and hard to move once it has settled."),
                Text.key("helixcore.bestiary.defeated.cow", "It gives more when it is left alive and fed."),
                "Cow",
                "Cow_Calf"));
        all.add(livestock(
                "pig",
                game("Pig"),
                Text.key("helixcore.bestiary.seen.pig", "Noses through the ground for anything it can eat."),
                Text.key("helixcore.bestiary.defeated.pig", "A pen holds it only as long as the fence does."),
                "Pig",
                "Pig_Piglet"));
        all.add(livestock(
                "chicken",
                game("Chicken"),
                Text.key("helixcore.bestiary.seen.chicken", "Pecks, wanders and complains about both."),
                Text.key("helixcore.bestiary.defeated.chicken", "Fast over a short stretch, then it forgets why."),
                "Chicken",
                "Chicken_Chick",
                "Chicken_Desert",
                "Chicken_Desert_Chick"));
        all.add(livestock(
                "sheep",
                game("Sheep"),
                Text.key("helixcore.bestiary.seen.sheep", "Where one goes, the others soon follow."),
                Text.key("helixcore.bestiary.defeated.sheep", "Its coat keeps out the cold better than it looks."),
                "Sheep",
                "Sheep_Lamb"));
        all.add(livestock(
                "goat",
                game("Goat"),
                Text.key("helixcore.bestiary.seen.goat", "Climbs what has no reason to be climbed."),
                Text.key("helixcore.bestiary.defeated.goat", "Sure on its feet where you would not be."),
                "Goat",
                "Goat_Kid"));
        all.add(livestock(
                "horse",
                game("Horse"),
                Text.key("helixcore.bestiary.seen.horse", "Watches from a distance before it decides about you."),
                Text.key("helixcore.bestiary.defeated.horse", "Given open ground, little on foot keeps up with it."),
                "Horse",
                "Horse_Foal"));
        all.add(livestock(
                "rabbit",
                game("Rabbit"),
                Text.key("helixcore.bestiary.seen.rabbit", "Sits very still and hopes that is enough."),
                Text.key("helixcore.bestiary.defeated.rabbit", "When it runs, it never runs in a straight line."),
                "Rabbit",
                "Bunny"));
        all.add(livestock(
                "turkey",
                game("Turkey"),
                Text.key("helixcore.bestiary.seen.turkey", "Struts about as if the field were its own."),
                Text.key("helixcore.bestiary.defeated.turkey", "Loud enough to give away anything sneaking by."),
                "Turkey",
                "Turkey_Chick"));
        all.add(livestock(
                "boar",
                game("Boar"),
                Text.key("helixcore.bestiary.seen.boar", "Short temper, hard head, little warning."),
                Text.key("helixcore.bestiary.defeated.boar", "Step aside late: it cannot turn quickly."),
                "Boar",
                "Boar_Piglet",
                "Pig_Wild",
                "Pig_Wild_Piglet",
                "Warthog",
                "Warthog_Piglet"));
        all.add(livestock(
                "camel",
                game("Camel"),
                Text.key("helixcore.bestiary.seen.camel", "Walks the dry places without any hurry."),
                Text.key("helixcore.bestiary.defeated.camel", "It can go a long way between one drink and the next."),
                "Camel",
                "Camel_Calf"));

        all.add(wild(
                "deer",
                Text.key("helixcore.bestiary.name.deer", "Deer"),
                Text.key("helixcore.bestiary.seen.deer", "Gone at the first sound of a careless step."),
                Text.key("helixcore.bestiary.defeated.deer", "Come from downwind and it hears you later."),
                "Deer_Doe",
                "Deer_Stag"));
        all.add(wild(
                "fox",
                game("Fox"),
                Text.key("helixcore.bestiary.seen.fox", "Curious, quick and never quite where you looked."),
                Text.key("helixcore.bestiary.defeated.fox", "It hunts what is smaller and avoids what is not."),
                "Fox"));
        all.add(wild(
                "wolf",
                Text.key("helixcore.bestiary.name.wolf", "Wolf"),
                Text.key("helixcore.bestiary.seen.wolf", "If you have seen one, others have likely seen you."),
                Text.key("helixcore.bestiary.defeated.wolf", "Keep a wall at your back so none gets behind you."),
                "Wolf_Black",
                "Wolf_White"));
        all.add(wild(
                "bear",
                game("Bear_Grizzly"),
                Text.key("helixcore.bestiary.seen.bear", "Large, calm and not to be crowded."),
                Text.key("helixcore.bestiary.defeated.bear", "One blow of its paw costs more than three of yours."),
                "Bear_Grizzly"));
        all.add(wild(
                "polar_bear",
                game("Bear_Polar"),
                Text.key("helixcore.bestiary.seen.polar_bear", "White on white: the snow hides it well."),
                Text.key(
                        "helixcore.bestiary.defeated.polar_bear",
                        "The cold slows you far more than it slows the bear."),
                "Bear_Polar"));
        all.add(wild(
                "moose",
                Text.key("helixcore.bestiary.name.moose", "Moose"),
                Text.key("helixcore.bestiary.seen.moose", "Taller than it seems until it is next to you."),
                Text.key("helixcore.bestiary.defeated.moose", "Put a tree between you: the antlers cannot pass."),
                "Moose_Bull",
                "Moose_Cow"));
        all.add(wild(
                "antelope",
                game("Antelope"),
                Text.key("helixcore.bestiary.seen.antelope", "Keeps one eye on the horizon while it feeds."),
                Text.key("helixcore.bestiary.defeated.antelope", "Chasing it is a poor plan; waiting is a better one."),
                "Antelope"));
        all.add(wild(
                "crocodile",
                game("Crocodile"),
                Text.key("helixcore.bestiary.seen.crocodile", "Lies like a log by the water until it does not."),
                Text.key("helixcore.bestiary.defeated.crocodile", "Fight it on dry land, well away from the bank."),
                "Crocodile"));
        all.add(wild(
                "tortoise",
                game("Tortoise"),
                Text.key("helixcore.bestiary.seen.tortoise", "Has all the time in the world and uses it."),
                Text.key("helixcore.bestiary.defeated.tortoise", "The shell takes most of what you throw at it."),
                "Tortoise"));

        all.add(small(
                "frog",
                Text.key("helixcore.bestiary.name.frog", "Frog"),
                Text.key("helixcore.bestiary.seen.frog", "A splash, a croak and it is somewhere else."),
                Text.key("helixcore.bestiary.defeated.frog", "Where frogs sing there is water close by."),
                "Frog_Blue",
                "Frog_Green",
                "Frog_Orange"));
        all.add(small(
                "squirrel",
                game("Squirrel"),
                Text.key("helixcore.bestiary.seen.squirrel", "Busy with something it will not remember later."),
                Text.key("helixcore.bestiary.defeated.squirrel", "It takes to the trees the moment it can."),
                "Squirrel"));
        all.add(small(
                "rat",
                game("Rat"),
                Text.key("helixcore.bestiary.seen.rat", "Where there is one, look for the hole."),
                Text.key("helixcore.bestiary.defeated.rat", "Weak alone; the trouble is that it rarely is."),
                "Rat"));
        all.add(small(
                "bat",
                game("Bat"),
                Text.key("helixcore.bestiary.seen.bat", "A flutter in the dark, close to your ear."),
                Text.key("helixcore.bestiary.defeated.bat", "It turns too sharply to follow; let it come to you."),
                "Bat",
                "Bat_Ice"));
        all.add(small(
                "spider",
                game("Spider"),
                Text.key("helixcore.bestiary.seen.spider", "Quiet on stone. Look up as well as ahead."),
                Text.key("helixcore.bestiary.defeated.spider", "Strike as it lands, before it gathers itself."),
                "Spider",
                "Spider_Cave",
                "Spider_Cave_Ambush",
                "Spider_Cave_Spiderling"));
        all.add(small(
                "snake",
                Text.key("helixcore.bestiary.name.snake", "Snake"),
                Text.key("helixcore.bestiary.seen.snake", "Watch where you step in the long grass."),
                Text.key("helixcore.bestiary.defeated.snake", "Its reach is short: stay just outside it."),
                "Snake_Cobra",
                "Snake_Marsh",
                "Snake_Rattle"));
        all.add(small(
                "scorpion",
                game("Scorpion"),
                Text.key("helixcore.bestiary.seen.scorpion", "Small, armoured and always ready to sting."),
                Text.key("helixcore.bestiary.defeated.scorpion", "The tail strikes forward, so work from the side."),
                "Scorpion"));

        all.add(foe(
                "skeleton",
                game("Skeleton"),
                Text.key("helixcore.bestiary.seen.skeleton", "Old bones that did not get the news."),
                Text.key("helixcore.bestiary.defeated.skeleton", "Some carry bows: close in or break their sight."),
                "Skeleton",
                "Skeleton_Fighter",
                "Skeleton_Fighter_Wander",
                "Skeleton_Archer",
                "Skeleton_Archer_Wander",
                "Skeleton_Soldier",
                "Skeleton_Soldier_Wander"));
        all.add(foe(
                "zombie",
                game("Zombie"),
                Text.key("helixcore.bestiary.seen.zombie", "Slow to notice you and slower to give up."),
                Text.key("helixcore.bestiary.defeated.zombie", "Keep walking backwards and keep swinging."),
                "Zombie",
                "Zombie_Burnt",
                "Zombie_Frost",
                "Zombie_Sand"));
        all.add(foe(
                "trork",
                Text.key("helixcore.bestiary.name.trork", "Trork"),
                Text.key("helixcore.bestiary.seen.trork", "Camps, weapons and no wish to talk."),
                Text.key("helixcore.bestiary.defeated.trork", "Draw them out one at a time before the camp wakes."),
                "Trork_Warrior",
                "Trork_Brawler",
                "Trork_Guard",
                "Trork_Hunter",
                "Trork_Mauler",
                "Trork_Sentry",
                "Trork_Shaman",
                "Trork_Unarmed",
                "Trork_Chieftain",
                "Trork_Doctor_Witch"));
        all.add(foe(
                "goblin",
                Text.key("helixcore.bestiary.name.goblin", "Goblin"),
                Text.key("helixcore.bestiary.seen.goblin", "Chattering in the dark, usually over something stolen."),
                Text.key("helixcore.bestiary.defeated.goblin", "Deal with the ones that throw things first."),
                "Goblin_Scrapper",
                "Goblin_Miner",
                "Goblin_Lobber",
                "Goblin_Thief",
                "Goblin_Burner",
                "Goblin_Guardian",
                "Goblin_Glutton"));
        return all;
    }

    // The creature's name as the game itself translates it.
    private static Text game(String role) {
        return Text.key("server.npcRoles." + role + ".name", role.replace('_', ' '));
    }

    private static Entry livestock(String key, Text name, Text seen, Text defeated, String... roles) {
        return entry(key, name, LIVESTOCK, NEAR_PEOPLE, seen, defeated, roles);
    }

    private static Entry wild(String key, Text name, Text seen, Text defeated, String... roles) {
        return entry(key, name, WILD, OUT_THERE, seen, defeated, roles);
    }

    private static Entry small(String key, Text name, Text seen, Text defeated, String... roles) {
        return entry(key, name, SMALL, LOOK_DOWN, seen, defeated, roles);
    }

    private static Entry foe(String key, Text name, Text seen, Text defeated, String... roles) {
        return entry(key, name, FOES, TROUBLE, seen, defeated, roles);
    }

    private static Entry entry(
            String key, Text name, Text group, Text hint, Text seen, Text defeated, String... roles) {
        return new Entry(
                "helixcore:" + key,
                name,
                group,
                hint,
                List.of(roles),
                List.of(new Part(Part.Kind.PARAGRAPH, seen, null)),
                List.of(new Part(Part.Kind.PARAGRAPH, defeated, null)));
    }
}
