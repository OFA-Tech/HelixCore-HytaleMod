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

A creature keeps its level when it unloads, after a restart and when its role changes. If the new role has another
level range, the level moves to the nearest one in it.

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

## Partners: familiars, stands, subordinates

A summon can be **bonded** to its owner, which makes it a partner rather than a creature that only fights
beside them. A bond has four parts, each optional:

```java
api.summons().register(new Summon("mymod:cat", "Black Cat", "Cat", Optional.empty(), 1)
        .withBond(new Summon.Bond(
                List.of(new Contribution.TraitBonus("mymod:spell-power", 0.2)),   // gives: the owner carries it while one is out
                Optional.of(new Cost("mana", 1)),                                   // upkeep: each one out, every second
                24,                                                                  // leash: brought back past 24 blocks
                0)));                                                                // sharedDamage: none
```

- **gives**: what the owner carries while at least one is out. A witch's cat that sharpens her magic, a banner
  bearer that strengthens the party leader.
- **upkeep**: what each one out costs its owner a second. When it cannot be paid, they all leave.
- **leash**: how far it may stray before it is brought back to its owner's side.
- **sharedDamage**: the part of every hit it takes that its owner takes in its place. With 1 it is a **stand**:
  hurting it hurts its user, and it never dies by itself. Give it a short leash as well.

Give a partner powers of its own by registering a [creature](#creatures) for its role: abilities with tactics,
traits and levels, the same as a player has.

Partners fight what their owner hits and whoever hits their owner. An owner changes that with **orders**:
`assist` (the way they start), `passive` (attack nothing by the owner's doing) and `recall` (come to the owner's
side now). Players use `/hx-partners <order>`; an ability or a reaction uses
`new Action.OrderPartners(Summon.Order.RECALL)`.

In a pack a summon takes `"gives": [...]`, `"upkeep": {"energy": id, "amount": 1}`, `"leash": 24` and
`"sharesDamage": 1`, and the action is `{"do": "order", "order": "recall"}`.

An army, as a necromancer raises one, is a summon with a high `max` captured from kills (`capturedFrom`) and
called one at a time; nothing limits how many kinds or how many of each are out but what the owner owns and can
pay for.

Known limits: a partner follows its owner only as far as the game's own behaviour for its role does, so the
leash and `recall` are what keep it close. Orders go to all of a player's partners at once. A partner has no
level of its own that grows; its creature's level is rolled when it is called.
