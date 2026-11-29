# NPCs and summons

`api.creatures()` and `api.summons()`

## NPCs with powers

A `Creature` says what every NPC of a role is:

- a level range; each NPC gets a level in it when it enters the world;
- what all of them have, as [contributions](Powers-And-Traits);
- traits that grow with the level;
- tactics: which ability it uses every so many seconds while it fights, optionally only below a part of its
  health.

```json
"creatures": [{"role": "Wolf_Alpha", "minLevel": 10, "maxLevel": 15,
               "gives": [{"trait": "helixcore:strength", "value": 0.5}],
               "perLevel": [{"trait": "helixcore:max-health", "perPoint": 8}],
               "tactics": [{"ability": "mypack:howl", "every": 12},
                           {"ability": "mypack:frenzy", "every": 30, "healthBelow": 0.3}]}]
```

Such an NPC is a holder like a player. Pass `PlayerId.of(itsEntityId)` to the powers, abilities, forms, energies
and actions APIs, and `creatures.level(id)` reads its level.

- An NPC's abilities cost it no energy. They should be [scripted ones](Actions-And-Kits).
- What an NPC holds is kept in memory only, and given again each time it enters the world.
- Killing one fires `kill-level` with its level as the amount, so experience can follow the level.

**Not for NPCs yet:** genes, skill trees, quests, accessories and item powers, movement kits, and looks.

## Summons

A `Summon` is a creature a player owns a number of and calls to their side:

```json
"summons": [{"id": "mypack:shadow-wolf", "name": "Shadow Wolf", "role": "Wolf", "capturedFrom": "Wolf", "max": 3}]
```

- **Capturing**: after killing the `capturedFrom` role a player has 30 seconds to capture it (`captureRecent`, the
  `Capture` action, or `/hx-capture`). It fires `capture:<id>`.
- **Calling**: `call` spawns one next to the owner; `dismiss` sends them away. The `Summon` and `Dismiss` actions
  do the same from an ability.
- Summons are counted per kind. One summon has no level, name or equipment of its own, and there are no orders
  such as follow or guard.

The game has no built-in "fights for this player". A summon is put on its owner's side with what the game does
have: a shared spawn lineage, which NPCs treat as friendly, and the owner's target set as the summon's target.
Whether it then fights depends on its NPC role.

## Bosses and dungeons

A boss is a creature with a high level and tactics. A dungeon is the `EnterInstance`
[action](Actions-And-Kits) plus creatures and quests. HelixCore has no dungeon system of its own.
