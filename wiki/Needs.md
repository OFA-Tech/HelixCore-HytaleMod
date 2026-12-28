# Survival needs

A race can need things to stay alive: food, water, air. A human hungers and breathes; a vampire does neither.
`api.needs()`.

## How a need works

A need is a meter. The meter is an ordinary [energy](Powers-And-Traits), so it shows as a bar on the HUD and on
the character page with no extra work. Every second:

- while the need is **met**, the meter fills by `refillPerSecond`;
- while it is not, it drains by `drainPerSecond`;
- while it is **empty**, the player carries the need's penalties and its `whileEmpty` actions run. The warning is
  shown once, when it runs out.

**Who has a need is who has its energy.** Give the energy with a gene's allele, and the need follows the race. A
character whose genes change (a bite, a serum) gains or loses the need with them.

Register the energy with no regeneration of its own (`perSecond` 0): the need moves it.

## Food and water

Nothing in the world "meets" hunger; it only drains. Fill it with the `energy` action, from wherever your mod
sees eating: an [item with powers](Forms-And-Items), an ability, or a reaction to a [signal](Signals).

```java
api.energies().register(new Resource("mymod:food", "Food", 100, 0));
api.needs().register(Need.consumed("mymod:food", 100.0 / 1200)        // empty after 20 minutes
        .withWarning("You are starving. Eat something.")
        .withPenalties(List.of(new Contribution.TraitBonus("helixcore:max-health", -6))));

// the gene that makes a body a living one
new Gene.Allele("living", 0, List.of(new Contribution.EnergyAccess("mymod:food")));

// eating: any signal can fill it
api.actions().on("ability:mymod:eat", List.of(new Action.AddEnergy("mymod:food", 40)));
```

Prefer penalties to damage for food and water. A meter stays empty through a death, so damage would kill the
player again as soon as they come back.

## Air

Breathing is not a meter of HelixCore's: it is the game's own breath, the bar a player sees under water. HelixCore
only answers the game's question "can this player breathe here?". Where the answer is no, the game drains that
bar and then drowns the player, exactly as it does under water; where it is yes again, the bar refills.

Air is a mix of gases, each a share from 0 to 1. `Air.EARTH` is nitrogen 0.7808, oxygen 0.2095, argon 0.00934 and
carbon-dioxide 0.00042, and it is the air everywhere unless you say otherwise. With ScienceCore 0.3.1 or newer these
numbers come from ScienceCore.
A `Breath` meant for normal air asks for 0.2 oxygen or less: asking for 0.21 or more cannot be met there.

A `Breath` says what a body must find in the air. A player has it while the trait with the same id is above zero,
so a race gives it through a gene:

```java
api.needs().register(new Breath("mymod:needs-oxygen", "oxygen", 0.16, 0.5, "You cannot breathe here."));

// the gene that makes a body a breathing one
new Gene.Allele("living", 0, List.of(new Contribution.TraitBonus("mymod:needs-oxygen", 1)));
```

That body needs air that is between 16% and 50% oxygen. A second `Breath` can make too much of a gas deadly:
`new Breath("mymod:no-co2", "carbon-dioxide", 0, 0.05, "The air is foul.")`.

Give a zone of the world its own air, for a planet, a cave of bad air or a sealed base:

```java
api.needs().air(12, new Air(Map.of("carbon-dioxide", 0.95, "nitrogen", 0.03, "argon", 0.02)));
```

Gas names are yours to choose; a species that breathes methane only needs a zone that has `methane`.

A race that does not breathe at all takes the trait `helixcore:water-breathing` and no `Breath`: it never loses
breath, under water or anywhere.

## Weaknesses

A weakness comes from a race like everything else: a gene's allele gives a trait. There are two kinds.

**To what hits you.** These are plain traits, with no registration:

```java
new Gene.Allele("vampire", 1, List.of(
        new Contribution.TraitBonus("helixcore:resistance-fire", -0.5),        // half as much again from fire
        new Contribution.TraitBonus("helixcore:weakness-to-hunter", 0.5),      // from anyone tagged "hunter"
        new Contribution.TraitBonus("helixcore:weakness-item-mymod_silver_sword", 1.0)));  // double from that blade
new Gene.Allele("hunter", 1, List.of(
        new Contribution.SpeciesTag("hunter"),
        new Contribution.TraitBonus("helixcore:bane-vampire", 0.25)));         // a quarter more against vampires
```

The amounts of one hit add up, with strength. NPCs that hold powers have weaknesses and banes too.

**To where you are.** A `Weakness` harms a body for as long as a condition holds: it warns once, runs actions
every second and makes the body carry something, and all of it stops when the condition no longer holds.

```java
api.needs().register(new Weakness("mymod:sunburn", "Sunlight",
        GeneTrigger.Condition.inSunlight(),
        "The sun burns you.",
        List.of(new Action.Damage(Action.Target.SELF, 0, 2)),                  // every second
        List.of(new Contribution.TraitBonus("helixcore:strength", -0.5))));    // while exposed

// who has it: the trait with the weakness's id
new Contribution.TraitBonus("mymod:sunburn", 1);
// what protects from it: anything that brings that trait back to zero, such as a ring
new Contribution.TraitBonus("mymod:sunburn", -1);
```

The conditions are the ones gene triggers use, and in Java any of them combined with `and`, `or` and `not`:

| Condition | In a pack | Holds while |
|---|---|---|
| `inSunlight()` | `sunlight` | it is day and the sky above is open |
| `atNight()` | `night`, `day` | it is night (or not) |
| `inZone(ids)` | `zone:3,4` | the player stands in one of those zones |
| `healthBelow(0.3)` | `health-below:0.3` | health is under that part of its maximum |
| `moonPhase(4)` | `moon:4` | the game's moon is in one of those phases |
| `cycle.during("Full")` | `phase:mypack:moon,Full` | a calendar of yours is in that phase |
| `nearBlock(id, radius)` | `near-block:Ore_Kryptonite,5` | a block of that kind is within that many blocks, 8 at most |
| `is(id, values)` | `is:mymod:full-moon` | a condition of [another mod](Data-Packs#kinds-from-other-mods) says so |
| `nearItem(id, radius)` | `near-item:Kryptonite_Shard,6` | the player, or another player that near, carries the item in their hotbar or bag |

Two classic ones:

```java
// A vampire in the sun: burns every second and is weaker, until in the shade.
new Weakness("mymod:sunburn", "Sunlight", Condition.inSunlight(), "The sun burns you.",
        List.of(new Action.Damage(Action.Target.SELF, 0, 2)),
        List.of(new Contribution.TraitBonus("helixcore:strength", -0.5)));

// A Kryptonian near kryptonite: in the ground, or in anybody's bag, their own included.
new Weakness("mymod:kryptonite", "Kryptonite",
        Condition.nearBlock("Ore_Kryptonite", 5).or(Condition.nearItem("Kryptonite_Shard", 6)),
        "Kryptonite is near.",
        List.of(new Action.Damage(Action.Target.SELF, 0, 1)),
        List.of(new Contribution.TraitBonus("helixcore:strength", -1),      // no strength at all
                new Contribution.TraitBonus("helixcore:flight", -1)));      // and grounded
```

A weakness can also take powers away while it lasts, as the second does: a negative bonus on the trait a power
needs. For one that should grow worse the longer it lasts, have it give an [affliction](#afflictions) with the
`afflict` action. A pack can ask for several conditions at once with a list, but not for one or the other, so the
kryptonite above is two entries there. In a pack:

```json
"weaknesses": [{"id": "mypack:sunburn", "name": "Sunlight", "when": "sunlight", "warning": "The sun burns you.",
                "whileExposed": [{"do": "damage", "target": "self", "amount": 2}],
                "gives": [{"trait": "helixcore:strength", "value": -0.5}]}]
```

## Radiation (with ScienceCore)

ScienceCore keeps a player's radiation dose and asks HelixCore how much of it their body takes. Each kind of
radiation has an id, such as `sciencecore:gamma` or `sciencecore:cosmic`, and is answered by the same traits as the
dangers below: immune takes nothing, resistant half, weak double. A `stronger` race takes nothing. Beside a strong source it
gets its whole bonus, whatever the source's strength. In a radiating place the mod that owns the place gives the bonus
(MultiversalTale does, by the place's strength), so a
`stronger` entry for `multiversaltale:radiation` gives nothing extra from here in a place. An entry that names
`sciencecore:cosmic` itself gives its whole bonus. A trait or `stronger` entry that names
`multiversaltale:radiation` counts for every kind the race says nothing else about, so one kind can harm a race
while another feeds it. With "Sources hurt" set to "Where PvP is on", sources owned by someone in your group, faction
or a protected ally give you no dose, unless you are at war.

## Dangers of places (with MultiversalTale)

MultiversalTale has dangers, such as cold or radiation, and asks HelixCore how each player stands up to one. A
trait with a value above zero answers, where `<danger>` is the danger's id, such as `multiversaltale:cold`:

| Trait | The player is |
|---|---|
| `helixcore:danger-immune-<danger>` | immune |
| `helixcore:danger-resistant-<danger>` | resistant |
| `helixcore:danger-weak-<danger>` | weak |

A `stronger` entry goes further: whoever has its trait is stronger there, and gets its bonuses while the danger
reaches them. "Stronger" wins over the rest, then immune; resistant and weak together make normal. With none of them
HelixCore says nothing. A race that a yellow sun makes stronger:

```json
"genes": [{"id": "mypack:kryptonian", "alleles": [{"id": "born",
    "gives": [{"trait": "mypack:sun-blood", "value": 1}]}]}],
"stronger": [{"trait": "mypack:sun-blood", "danger": "mypack:yellow_sun",
    "gives": [{"trait": "helixcore:strength", "value": 1.0}, {"trait": "helixcore:max-health", "value": 20}]}]
```

- `gives` takes trait bonuses only, with no abilities and no actions. They go through the same limits as every other
  bonus.
- The values are those at full strength. A weaker danger gives part of them, in four steps.
- Two dangers that give the same trait do not add up: the larger one counts.
- The bonuses end about two seconds after the danger stops reaching the player, when the player loses the trait, on
  death, on leaving, on a change of world and when packs are loaded again. They are never saved.
- A danger id that nobody has registered is a warning in the log, since another mod may add it later.

## Afflictions

An `Affliction` gets worse with time until it is cured: a venom, a curse, an infection. `api.afflictions()`.

```java
afflictions.register(new Affliction("mymod:venom", "Venom", List.of(
        new Affliction.Stage("Bitten", Duration.ZERO, "You were bitten.", List.of(), List.of(), false),
        new Affliction.Stage("Sick", Duration.ofMinutes(5), "The venom spreads.",
                List.of(new Contribution.TraitBonus("helixcore:move-speed", 0.7)), List.of(), false),
        new Affliction.Stage("Dying", Duration.ofMinutes(10), "",
                List.of(), List.of(new Action.Damage(Action.Target.SELF, 0, 999)), true))));

afflictions.afflict(player, "mymod:venom");     // or the action {"do": "afflict", "id": "mymod:venom"}
afflictions.cure(player, "mymod:venom");        // or {"do": "cure", "id": "mymod:venom"}
```

Each stage begins a time after the player caught it, tells them once, makes them carry something while it lasts
and can run actions as it begins. A stage that `ends` finishes the affliction. It goes on worsening while the
player is offline.

## Cycles: moons, weeks, seasons

For the game's own moon, the condition `GeneTrigger.Condition.moonPhase(4)` holds during the phases you name, as
the game numbers them.

For a calendar of your own, a `Cycle` is a number of days with names for ranges of them, and each name is a
condition:

```java
Cycle moon = new Cycle("mymod:moon", "Moon", 16, List.of(new Cycle.Phase("Full", 8, 8)));
genetics.register(new GeneTrigger("mymod:lycanthropy", Expression.ACTIVE,
        moon.during("Full").and(GeneTrigger.Condition.atNight())));
```

In a pack, a list of conditions holds while all of them do:

```json
"triggers": [{"gene": "mypack:lycanthropy", "state": "active", "when": ["moon:2", "night"]}]
```

A cycle counts the days of the world the player is in, so everybody in a world shares its phase. Conditions work
wherever a condition is taken: gene triggers and needs.

## In a data pack

```json
"energies": [{"id": "mypack:food", "name": "Food", "max": 100, "perSecond": 0}],
"needs": [
  {"energy": "mypack:food", "drain": 0.083, "warning": "You are starving.",
   "gives": [{"trait": "helixcore:max-health", "value": -6}]}
],
"breathing": [
  {"id": "mypack:needs-oxygen", "gas": "oxygen", "least": 0.16, "most": 0.5,
   "warning": "You cannot breathe here."}
],
"air": [
  {"zone": 12, "gases": {"carbon-dioxide": 0.95, "nitrogen": 0.03, "argon": 0.02}}
]
```

```json
"cycles": [{"id": "mypack:moon", "name": "Moon", "days": 16, "phases": [{"name": "Full", "from": 8, "to": 8}]}],
"afflictions": [{"id": "mypack:venom", "name": "Venom", "stages": [
  {"name": "Bitten", "after": 0, "warning": "You were bitten."},
  {"name": "Sick", "after": 300, "warning": "The venom spreads.",
   "gives": [{"trait": "helixcore:move-speed", "value": 0.7}]},
  {"name": "Dying", "after": 600, "ends": true, "onEnter": [{"do": "damage", "target": "self", "amount": 999}]}]}]
```

A `when` can also be `moon:<phases>` (the game's moon) or, in triggers, needs, weaknesses and rites,
`phase:<cycle>,<name>` (a cycle of a pack loaded before). The `if` action and `keepOnLogout` do not take `phase:`.

A need with a `when` (the same conditions as a gene trigger) fills by `refill` while it holds; without one, only
consuming fills it. `gives` is what the player carries while the meter is empty, and `whileEmpty` a list of
actions run every second.

## Limits

- Where a player may breathe is looked at once a second, so walking into bad air takes up to a second to count.
- This has not been tried in the game yet: that the game asks its breathing question on land as well as in
  water is read from its code, not seen.
- HelixCore does not see the game's own eating and drinking. Your mod decides what fills a meter.
- Only players have needs; NPCs do not.

## Ageing

An **age** is something about a player that grows older: how long they have been a vampire, how long a
symbiote has been bonded to them, how long they have held a throne. It runs while the player has the trait
named by its id above zero, so whatever gives that trait is what ages:

- a gene's allele gives it: the age of being that species;
- a partner's bond gives it (see [partners](Creatures-And-Summons)): the age of the bond, counted while the
  partner is out;
- a one-holder power or a weapon stage gives it: how long it has been held or wielded.

```json
{"aging": [{"id": "mymod:vampire-age", "name": "Vampire", "keeps": true,
   "stages": [{"name": "Fledgling", "after": 0},
              {"name": "Elder", "after": 100, "notice": "A hundred nights have made you an elder.",
               "gives": [{"ability": "mymod:mesmerise"}], "onEnter": [{"do": "xp", "amount": 500}]},
              {"name": "Ancient", "after": 1000, "gives": [{"trait": "helixcore:strength", "value": 0.5}]}],
   "grows": [{"trait": "helixcore:strength", "perDay": 0.002, "most": 0.5},
             {"trait": "helixcore:resistance-fire", "perDay": -0.001, "most": -0.5}]}],
 "genes": [{"id": "mymod:vampirism", "alleles": [{"id": "vampire", "gives": [
   {"trait": "mymod:vampire-age", "value": 1}]}]}]}
```

- **Days** are days of the world since the age began, which go on while the player is away. With
  `"playedDay": 1200` a day is instead that many seconds spent in the game with it, for a bond that only grows
  with time together.
- **Stages** give what they give while the age is in them, and a stage's notice and `onEnter` happen once, the
  first time it is reached.
- **Grows** adds to a trait with every day up to `most`; a negative `perDay` with a negative `most` is a
  weakness that deepens with age.
- **keeps** (true unless said) keeps the age while the trait is gone and goes on when it returns; with
  `false` it starts over, for a bond that is broken.

Ask for an age with the requirement `{"aged": id, "days": 100, "label": "a hundred nights a vampire"}` on a
skill node or weapon stage, or the condition `"when": "aged:<id>,<days>"`. Change one with the action
`{"do": "age", "id": id, "days": 50}`: an elder's blood, or with a negative number a draught of youth. In code:
`api.aging().register(...)`, `age(player, id)` and `add(player, id, days)`. The signal
`aged:<id>:<stage name>` fires on reaching a stage. `/hx-age` lists a player's ages, and they show on the
character page.

### Items that age

An item can turn into another after enough days: wine that matures, cheese that ripens, meat that spoils. The new item keeps what other mods saved on the old one, and has its own durability and quality.

```json
{"itemAging": [{"item": "Food_Wine_Young", "becomes": "Food_Wine_Aged", "days": 30},
               {"item": "Food_Meat_Raw", "becomes": "Food_Meat_Rotten", "days": 3}]}
```

The days are counted from when a player first carried the item, and the mark is on the item itself, so it
goes on ageing in a chest: cellar it, come back a month later, and it turns when you pick it up. Chain them
for more than one step.

Known limits: an item is marked and turned only while a player carries it, so one that never passes through
a player's hands does not age, and one in a chest turns when it is next picked up, not in the chest. Marked
items do not stack with unmarked ones or with ones marked on another day. Items are looked at every ten
seconds.

### Bonds between two players

A **bond** is a tie between two players that deepens with age: a friendship, a blood oath, a marriage, a
master and an apprentice. One offers it, the other accepts, and either can break it. As it grows older it
passes stages, and each stage gives both of them something while they are near each other.

```json
{"bonds": [{"id": "mymod:friendship", "name": "Friendship", "most": 5, "radius": 32, "stages": [
    {"name": "Acquainted", "after": 0},
    {"name": "Friends", "after": 7, "notice": "A week of friendship.",
     "gives": [{"trait": "helixcore:strength", "value": 0.05}]},
    {"name": "Sworn", "after": 60, "notice": "Sworn friends.",
     "gives": [{"trait": "helixcore:strength", "value": 0.15}, {"ability": "mymod:rally"}]}]}]}
```

`most` is how many bonds of the kind one player can have; `radius` is how near the two must be for the bond to
give anything, with 0 meaning anywhere as long as both are in the game. Players use `/hx-bond <player> <kind>`,
`/hx-bond-accept`, `/hx-bond-break <player> <kind>` and `/hx-bonds`. The signals are `bond:<kind>`, `bond-stage:<kind>:<stage>`
and `bond-broken:<kind>`. A bond's days are days of the clock on the wall, since the two may be in different
worlds; it grows whether or not they are in the game.

For a symbiote or a familiar, which is a creature and not a player, use an [age](#ageing) given by the
partner's bond instead.

### Groups that grow old

A group has an age from the day it was made, and a group perk can ask for it: `"minDays": 30` on a perk opens
it once the group is thirty days old, in days of the clock on the wall. For how long one member has belonged,
give every member a trait from a perk and register an [age](#ageing) on that trait with `"keeps": false`: it
counts while they are in the group and starts over when they leave.

## Weather and more ways of moving

Conditions can ask about the weather where the player stands: `weather:rain` holds while the id of the game's
weather there has "rain" in it, in any case. And four more ways of moving join `airborne`, `sneaking` and the
rest: `sleeping`, `sitting`, `riding`, `rolling`. A gene can make someone weak in rain, or heal while asleep.

## Calendar: years, seasons and dates

A pack can give the server a calendar on top of the game's days:

```json
{"calendar": {
   "seasons": [{"name": "spring", "days": 30}, {"name": "summer", "days": 30},
               {"name": "autumn", "days": 30}, {"name": "winter", "days": 30}],
   "events": [{"flag": "harvest-festival", "from": 61, "to": 67},
              {"flag": "long-night", "from": 118, "to": 3}]}}
```

- A year is its seasons one after the other; day 0 of the world is the first day of year 1.
- The condition `season:winter` holds in that season: a gene, a trigger or a rite can ask for it.
- An **event** is a date of every year, counted from day 1. While it lasts its flag is set for the whole
  server, and cleared after; quests, conditions and the game's own creatures can read the flag. A date whose
  last day is before its first runs over the new year.
- `/hx-date` tells a player the year, the day and the season.
- With no calendar of its own, the server takes MultiversalTale's season of the world, where that mod is installed and
  has seasons. `season:` then asks for the season's id, such as `season:summer`. `/hx-date` and the calendar API still say
  there is no calendar.

Every world has the date of the main world, however long its own days are. Other mods read it with
`HelixCoreApi.get().calendar()`: whether there is a calendar, its seasons with their days, and the date in a world.

A character's age in years is its age in days
divided by the days of a year.
