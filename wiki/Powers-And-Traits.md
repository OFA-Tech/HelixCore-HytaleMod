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

What your own source gives is not stored: set it again when the player joins. HelixCore does this itself for its
own sources (genes, skill nodes, quests, forms, items, levels, classes, groups).

## Traits

A trait is a number every holder has, summed from all sources.

| Trait | Effect |
|---|---|
| `helixcore:max-health`, `max-mana`, `max-stamina` | added to the stat's maximum |
| `helixcore:move-speed` | multiplies speed |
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

Your own:

```java
powers.register(new Trait("mymod:reach", stacking, 0));   // add, multiply or max
double reach = powers.trait(playerId, "mymod:reach");
```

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
`new Action.Renounce(id)`. In a pack: `"uniques": [{"id", "name", "gives": [...], "takenByKill": true}]` and the
actions `{"do": "claim", "unique": id}` and `{"do": "renounce", "unique": id}`. `/hx-uniques` shows who holds
what.

## Homes and thresholds

A **home** is a cube of the world that belongs to a player, with a list of who has been invited in. A player
claims one around where they stand with `/hx-home-claim <radius>`, invites with `/hx-home-invite <player>`, and
has one home at a time. Homes cannot overlap, and they are kept in `homes.json` in the mod's data folder.

Powers react to homes in three ways.

- **The trait `helixcore:needs-invitation`**: a holder cannot stay in another player's home unless invited.
  They are put back where they last stood outside, told "You have not been invited in", and the signal
  `home:refused` fires. Give it to a vampire's gene and the old rule holds. An invitation lasts until the owner
  takes it back.
- **Conditions**: `GeneTrigger.Condition.inHome("own")`, and `guest`, `uninvited`, `outside` or `any`; in a
  pack `"when": "home:own"`. Use them for a gene that wakes at home, a weakness that bites in someone else's
  house, or an `if` in an ability: a hearth blessing that only works at home.
- **Signals**: `home:enter` and `home:leave`, for quests and reactions.

```json
{"genes": [{"id": "mymod:vampirism", "alleles": [{"id": "vampire", "gives": [
    {"trait": "helixcore:needs-invitation", "value": 1}]}]}],
 "weaknesses": [{"id": "mymod:trespass", "name": "Trespass", "when": "home:uninvited",
    "warning": "This house rejects you.", "whileExposed": [{"do": "damage", "amount": 2}]}]}
```

`api.homes()` does the same from code: `claim`, `release`, `invite`, `of` and `standing`.

Known limits: a home is a cube, not the shape of a building. The check runs once a second, so a holder gets a
step or two inside before being put back, and what they can do in that moment (hit someone, grab an item) is
not prevented. A home protects nothing else: it does not stop anyone breaking its blocks. Creatures are not
kept out, only players.
