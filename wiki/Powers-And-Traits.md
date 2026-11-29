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

Your own:

```java
powers.register(new Trait("mymod:reach", stacking, 0));   // add, multiply or max
double reach = powers.trait(playerId, "mymod:reach");
```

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
