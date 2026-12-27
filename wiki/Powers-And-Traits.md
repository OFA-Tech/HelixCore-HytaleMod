# Powers, traits and energies

`api.powers()` and `api.energies()`

## Sources and contributions

Everything a holder has comes from a named source as a list of contributions. A source is replaced as a whole.
Removing a source removes exactly what it gave, and nothing another source gave.

```java
powers.set(playerId, "mymod:crown", List.of(new Contribution.TraitBonus("helixcore:max-health", 20)));
powers.set(playerId, "mymod:crown", List.of());   // the crown came off
```

| Contribution | Gives |
|---|---|
| `AbilityGrant(abilityId)` | the right to use an ability |
| `TraitBonus(traitId, value)` | a bonus to a trait |
| `SpeciesTag(tag)` | a tag species are matched on |
| `EnergyAccess(resource)` / `EnergyDenied(resource)` | an energy, or the loss of one (Mana included) |
| `Look(feature, value)` | a part of the appearance |
| `Trail(effectId)` | a trail effect while the source holds |

What your own source gives is not stored: set it again when the player joins. HelixCore does this itself for its
own sources (genes, skill nodes, quests, forms, items, levels, classes, groups).

## Traits

A trait is a number every holder has, summed from all sources.

| Trait | Effect |
|---|---|
| `helixcore:max-health`, `max-mana`, `max-stamina` | added to the stat's maximum |
| `helixcore:move-speed` | multiplies speed: 0.7 is 30% slower, 0 roots; a pack cannot give less than 0; applied on top of the admin's speed, 5 times at most |
| `helixcore:strength` | damage dealt times one plus it |
| `helixcore:flight`, `fall-immunity`, `water-breathing`, `dark-vision` | on above zero |
| `helixcore:wall-climb` | walk into a wall to go up, crouch to go down |
| `helixcore:mining-haste` | block damage times one plus it |
| `helixcore:second-chance` | a hit that would kill leaves a fifth of health, once every five minutes |
| `helixcore:resistance-<damage cause>` | damage taken from that cause times one minus it; negative is a weakness. The cause id is in lower case |
| `helixcore:invulnerable` | above zero: takes no damage at all |
| `helixcore:needs-invitation` | above zero: cannot stay in another player's home unless invited |
| `helixcore:silenced` | above zero: cannot use abilities |
| `helixcore:guard`, `helixcore:pierce` | a guard stops whole hits from fighters whose pierce is lower |
| `helixcore:weakness-to-<species tag>` | extra damage taken from anyone with that species tag: 0.5 is half as much again |
| `helixcore:bane-<species tag>` | extra damage dealt to anyone with that species tag |
| `helixcore:weakness-item-<item id>` | extra damage taken from anyone holding that item, such as a silver blade. The item id is in lower case |

A hit by a player's summon or adopted creature is judged with that player's guard pierce, banes and species tags; its
strength stays the creature's own. `weakness-item` reads what the creature itself holds, not what its owner holds.

Your own:

```java
powers.register(new Trait("mymod:reach", stacking, 0));   // add, multiply or max
double reach = powers.trait(playerId, "mymod:reach");
```

A trait you invent is only a number until you give it an effect:

```java
Subscription effect = powers.effect("mymod", 0, "mymod:reach", new PowersApi.TraitEffect() {
    public void apply(PlayerId holder, double value) { /* set the reach to value, never add to it */ }
    public void undo(PlayerId holder) { /* back to normal; the holder may already be gone */ }
});
effect.close();   // when your mod stops: undo follows for everyone who had it
```

`apply` runs when the total changes and again when the holder enters a world, on the thread of that world. `undo`
runs when the total is back at the trait's base, or when the holder leaves. Several effects on one trait: the
highest priority is used. On one of HelixCore's own traits, yours comes on top of the built-in effect.

## Meters: bars that fill from what you do

Rage from hits given and taken, corruption from kills, a signature gauge from landing techniques. A `Meter` sits
on an energy (register it with no regeneration and `startingEmpty()`), says which [signals](Signals) fill it,
how it drains when the player is idle, and what happens as it rises. `api.meters()`.

```java
energies.register(new Resource("mymod:rage", "Rage", 100, 0).startingEmpty());
meters.register(new Meter("mymod:rage",
        Map.of("hit", 5.0, "hurt", 8.0, "kill", 15.0),      // what fills it
        4, Duration.ofSeconds(6),                            // 4 a second, after 6 seconds without a gain
        List.of(
                new Meter.Threshold(0.5, "You are enraged.", List.of(),
                        List.of(new Contribution.TraitBonus("helixcore:strength", 0.3))),     // while half full
                new Meter.Threshold(1, "You lose control.",
                        List.of(new Action.EnterForm("mymod:hulk")), List.of()))));           // on filling up
```

HelixCore fires `hit` when a player hurts something, `hurt` when a creature or player hurts them, and `kill`.
Abilities can cost a meter like any energy, which is how a signature move spends a full gauge. A threshold's
`onReach` runs once each time the bar rises to it, so a forced transformation at full is one action.

## Looks

A `Look`'s feature is a part of the game's player skin (`eyes`, `haircut`, `bodyCharacteristic` for the skin tone,
`skinFeature`, `ears`, …), `scale`, or `model`.

- A value without a dot recolours the player's own part: `Red`. The colour id must exist in the game's colour
  sets.
- A value with a dot replaces the part: `Horns_Ram.Black`.
- `model` changes the whole body to one of the game's models: see [Forms](Forms-And-Items).

## Energies

`mana` is the game's own. Register others with a maximum and a rate per second (zero, positive to regenerate,
negative to drain):

```java
energies.register(new Resource("blood", "Blood", 20, 0));
energies.add(playerId, "blood", 5);   // fed
```

- A holder has a registered energy only while a source gives `EnergyAccess`. An ability whose energy the holder
  lacks cannot be used.
- A new holder starts full, unless the energy was made `startingEmpty()`. That is how a currency such as gold is
  made: see the shop in [Progression](Progression).
- Mana keeps the game's own bar. The others are shown on HelixCore's slot display.

## In a pack

`energies` and `traits` in a [data pack](Data-Packs), and the `gives` lists everywhere.

## One-holder powers

A **unique** is a power only one player on the server can hold at a time: a stone, a throne, a title. Its
holder carries what it gives; nobody else can claim it until it is let go or taken.

```java
api.uniques().register(new Unique("mymod:mind-stone", "Mind Stone",
        List.of(new Contribution.AbilityGrant("mymod:read-minds")), true));
api.uniques().claim(player, "mymod:mind-stone");      // Uniques.Held if someone else has it
```

The last argument is `takenByKill`: a player who kills the holder becomes the holder. Holders are kept in
`uniques.tsv` in the mod's data folder, so a restart changes nothing, and a holder who is offline keeps the
power. Give one from an ability, a quest or an altar with the action `new Action.Claim(id)`, and let it go with
`new Action.Renounce(id)`. A power can allow several holders: add the number as the last argument of `Unique`, or
`"holders": 3` in a pack. Lowering it takes the power from nobody; only new claims are refused.
In a pack: `"uniques": [{"id", "name", "gives": [...], "takenByKill": true}]` and the
actions `{"do": "claim", "unique": id}` and `{"do": "renounce", "unique": id}`. `/hx-uniques` shows who holds
what.

## Homes and thresholds

A **home** is a house with a bed in it. Nobody claims an area: the house is whatever its walls enclose, the way
Terraria judges one.

- **Any bed makes a home.** A player places a bed in a closed room, and HelixCore follows the air out from it
  until walls, floor and roof stop it. If the room is closed and has what a home needs, it is theirs.
- **Doors join rooms into one house.** From each door of a room the look goes on into what lies beyond. If that
  is another closed room, it is part of the house, and so on through its doors, up to eight rooms. If it is the
  open world, the door is the way out. Build a room on and it becomes part of the house the next time a bed in
  it is used.
- **Using a bed** looks again and says what changed: "This house is your home: 3 room(s), 2 bed(s)", or "This
  room still needs a door, a light."
- **Breaking the bed that made the home** ends it, and only the owner can. Other beds can come and go.

By default a house needs to be closed, to have at least 12 blocks of space, a door and a light, and no room
may have more than 1500 blocks of space. Change it in a pack:

```json
{"homes": {"beds": ["Bed"], "doors": ["Door"], "smallest": 20, "largest": 1500, "rooms": 8, "needs": [
    {"name": "a door", "blocks": ["Door"], "count": 1},
    {"name": "a light", "blocks": ["Torch", "Lantern", "Candle"], "count": 1},
    {"name": "a table", "blocks": ["Table"], "count": 1}]}}
```

Blocks are named by a **word of their id**: `Bed` matches `Furniture_Crude_Bed` and not `Rock_Bedrock`, and
`Door` matches `Furniture_Ancient_Door` and not a trapdoor. Anything standing in the rooms or set in their
walls counts toward a need. `"beds": []` turns homes off. A player can have several houses; an invitation is to
the person, so it holds for all of them.

### Who lives there

A **resident** is a townsperson who moves into a house that has a bed to spare: a merchant, a healer, a
trainer. The first bed of a house is its owner's; every bed after it is a place for one townsperson. There is
one of each on the server, and they come in the order they were registered. One can
wait for a [flag](Progression) of the server, such as a boss beaten.

```java
api.homes().register(new Resident("mymod:merchant", "Merchant", "Merchant_Role", ""));
api.homes().register(new Resident("mymod:wizard", "Wizard", "Wizard_Role", "floor-1-cleared"));
```

In a pack: `"residents": [{"id", "name", "role", "flag": ""}]`. The owner is told who moved in and gets the
signal `resident:<id>`. A resident who dies leaves their bed free and someone moves in again; one who strays is
brought back. Their name shows over their head, and they are the same one when they return: they remember, after death too, so they may be hostile to whoever killed them, and also after moving to a new home. Nobody owns them, so they cannot be renamed, equipped or given orders. What a resident does (sells, heals, teaches) is the NPC role's own behaviour.

### What powers do with homes

- **The trait `helixcore:needs-invitation`**: a holder cannot stay in another player's home unless invited.
  They are put back where they last stood outside, told "You have not been invited in", and the signal
  `home:refused` fires. Give it to a vampire's gene and the old rule holds. `/hx-home-invite <player>` invites;
  the invitation lasts until the owner takes it back.
- **Conditions**: `GeneTrigger.Condition.inHome("own")`, and `guest`, `uninvited`, `outside` or `any`; in a
  pack `"when": "home:own"`. For a gene that wakes at home, a weakness that bites in someone else's house, or
  an `if` in an ability.
- **Signals**: `home:made`, `home:enter` and `home:leave`, for quests and reactions.

Known limits: a house is looked at when a bed in it is placed or used, not when a wall is knocked out or a room
is added later, so it stays as it was until a bed is used again. A bed that takes up two blocks may count as
two beds. The threshold is checked once a second, so a
holder gets a step or two inside before being put back. Anything that is not air stops the air, so a carpet
on the floor is fine but tall grass in a doorway closes it. A home protects nothing else: anyone can still
break its walls. Creatures are not kept out, only players.
