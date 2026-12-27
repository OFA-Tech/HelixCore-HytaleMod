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

A world can set the starting level range for wild creatures. A level rolled from that range survives unloading,
restart, and removal of the area. Fresh summons, named creatures, and camp members use their role's range.
Adoption and camp enlistment keep a creature's existing level. Outside areas, a wild creature whose saved level
wasn't marked as coming from an area still moves to the nearest level its role allows.

- An NPC's abilities cost it no energy. They should be [scripted ones](Actions-And-Kits).
- What an NPC holds is kept in memory only, and given again each time it enters the world.
- Killing one fires `kill-level` with its level as the amount, so experience can follow the level.

**Not for NPCs yet:** genes, skill trees, quests, accessories and item powers, movement kits, and looks.

## Creatures that remember

A creature with a `memory` remembers players, also after it unloads or the server restarts. Without one it does not,
and costs nothing extra. `"memory": {}` takes these defaults:

```json
"creatures": [{"role": "Wolf_Alpha",
               "memory": {"players": 16, "friendly": false, "regardDays": 3, "familiarityDays": 7,
                          "hostileAt": -0.3, "friendlyAt": 0.5,
                          "learns": {"hurtFamiliarity": 0.1, "hurtRegard": 0.05,
                                     "killFamiliarity": 0.1, "killRegard": 0.4, "killRadius": 16,
                                     "nearFamiliarity": 0.02, "nearRadius": 12}}}]
```

- **Familiarity**, 0 to 1, is how well it knows a player. **Regard**, -1 to 1, is what it thinks of them.
- Hurting it costs regard: the part of its health the hit took, at least `hurtRegard`. Killing one of its kind within
  `killRadius` blocks costs `killRegard`; with the defaults, that one kill is a grudge for a bit over a day. Staying within `nearRadius` blocks without a fight adds `nearFamiliarity` a
  minute.
- Other players, members of your groups included, hurt your summons and adopted creatures only where PvP is on and the
  [group rules](Groups) allow the fight. The same goes for their creatures. Wild creatures hurt them as before.
- A hit by your summon or adopted creature counts as you hurting it. A kill your creature makes is not counted.
- Regard halves every `regardDays` and familiarity every `familiarityDays` of real time.
- At `hostileAt` or lower it is hostile to that player. At `friendlyAt` or higher it is friendly, only with
  `"friendly": true`. In between, the game decides as usual.
- When it remembers more than `players`, it forgets the one it knows least.
- A player it holds a grudge against is told "This Wolf Alpha remembers you.", at most once an hour for each creature.
  Creatures of one role that turn on the player within 10 seconds share one notice.

The `regard` [action](Data-Packs#actions) changes both values, for example to feed a creature. In code:

```java
MemoryApi memory = HelixCoreApi.get().memory();
memory.change(creatureId, playerId, 0.1, 0.2);  // familiarity, regard
memory.of(creatureId, playerId).regard();       // already faded
memory.view(creatureId, playerId);              // HOSTILE, FRIENDLY or NONE
memory.onChange(change -> { });                 // on a background thread
memory.forget(playerId);                        // every creature, also those not loaded now
```

Only creatures in the world can be read or changed; for others there is nothing to read and a change does nothing.
`/hx-creatures-forget <player>` does the same as `forget`.

## Hunters

In areas whose pack lists hunters, players at least 10 levels above the area's highest level may draw one
extra creature at their own level. It comes for that player, but can fight back against others who hit it.
It won't come for a frozen player or attack at a protected spawn or in someone else's claim. Visits last up
to four minutes, with at least 30 minutes between attempts by default. A killer below the area's hunter
threshold gets no HelixCore kill XP or standard NPC death drops for it.

## Rivals

A creature of a pack with a `rival` entry can become the rival of the player it beats and come back for them.

| Key of `rival` | What it is | Without it |
|---|---|---|
| `chance` | the chance it becomes a rival, 0 to 1 | 0.25 |
| `escapes` | how many killing blows it survives | 2 |
| `names` | the names one is picked from | required, at least one |
| `scars` | by the game's kind of damage (`Fire`): a `title` it adds to the name, and a `slot` with an `attachment` to show on the body | the usual titles, no change to the body |
| `actions` | [actions](Data-Packs#actions) run for everyone paid when it is beaten for good | none |

The top-level list `neverRivals` names roles that never become rivals.

## Encounter rewards

Hytale runs its own encounters, from files in `Server/EncounterManager`. HelixCore adds one action to them, which pays
the players who fought:

```json
{"Type": "HelixReward", "Reward": "mypack:den"}
```

A pack says what that name gives:

```json
"encounterRewards": [{"id": "mypack:den", "waitHours": 20,
                      "actions": [{"do": "giveItem", "item": "Example_Item"}, {"do": "xp", "amount": 50}]}]
```

- **Who is paid**: players who hurt, or were hurt by, a creature the encounter spawned, and players who healed one of
  them with a HelixCore `heal` action. Standing near does not count, and whoever left the server is not paid.
  A player whose summon or adopted creature hurts one counts too, if they are around the fight themselves.
- Each of them gets the signal `encounter:mypack:den` and the actions, once in a run of the encounter.
- The same player is not paid for the same name again for `waitHours`: 20 unless the pack says otherwise, 0 for no
  wait. A name no pack registered only fires its signal, with the 20 hours.
- If the encounter unloads, its list of fighters starts again.

### Beaten, phases and more players

An encounter file can tell HelixCore two more things:

```json
{"Type": "HelixBeaten"}
{"Type": "HelixPhase", "Phase": "enraged"}
```

`HelixBeaten` counts once each time the encounter is loaded (one that loads again starts its fight over), also when
nobody is paid. It sets the server flag `beaten:<encounter>`, which a
pack asks for as `flag:beaten:<encounter>`, and code hears it with `onBeaten`. `HelixPhase` reaches `onPhase`.

A pack can make the creatures of an encounter grow with the players in it:

```json
"encounterScales": [{"encounter": "Example_Encounter", "most": 4,
                     "perPlayer": [{"trait": "helixcore:max-health", "base": 0, "perPoint": 100}]}]
```

The bonus is `base + perPoint * extra`, where `extra` is the players beyond the first, at most `most`. They are counted
once for each creature, when it appears; who joins later changes nothing. Only roles that a pack registers in
`creatures` hold traits, so only they grow.
### After a restart

An encounter that loads again starts over at its `StartState`. Creatures it spawned may still be there, so a file
that spawns a boss must look for the old one first, or a second one comes. Lock the boss in a target slot with
`Rebind`, and have the first state ask for it before it spawns. If the boss changes shape between phases, ask for the
later shape first and go straight to that phase.

`HelixCore_Sample_Skeleton` does this in its `Start` state: the changed skeleton goes to `Phase_2`, any other
skeleton it kept goes to `Phase_1`, and only with neither does it spawn one.

### Starting and stopping

Whoever has the permission `ofatech.helixcore.encounters` gets an Encounters tab in the hub: every installed encounter
with "Start here", and every running one with "Stop". `/hx-encounters`, `/hx-encounter-start` and
`/hx-encounter-stop` do the same. Stopping removes the creatures the encounter spawned that are loaded, and pays nobody.
A finished encounter stays in the list until it is stopped, unless its file removes it.

`HelixCore_Sample_Skeleton` is a small sample with two phases, made of Hytale's own elite skeleton. It never starts by
itself. Its reward, `helixcore:sample-skeleton`, gives nothing until a pack says what it gives. Start it away from
other elite skeletons, because it follows the nearest one.

In code, `api.encounters()` does all of this: `installed`, `start`, `stop` and `running`, `reward`, `scale`, `fighters` and
`setPhase` (puts a run in one of the states of its file), and the listeners `onStart`, `onEnd`, `onReward`,
`onBeaten` and `onPhase`. An encounter that loads again starts its fight over, so it is
announced as a start too. `start` and `stop` never wait for a world: they return a future, and the hub and the
commands send the answer to chat when it is not there at once.

## Summons

A `Summon` is a creature a player owns a number of and calls to their side:

```json
"summons": [{"id": "mypack:shadow-wolf", "name": "Shadow Wolf", "role": "Wolf", "capturedFrom": "Wolf", "max": 3}]
```

- **Capturing**: after killing the `capturedFrom` role a player has 30 seconds to capture it (`captureRecent`, the
  `Capture` action, or `/hx-capture`). It fires `capture:<id>`.
- **Calling**: `call` spawns one next to the owner; `dismiss` sends them away. The `Summon` and `Dismiss` actions
  do the same from an ability.
- Summons are counted per kind. An owner can give one a **name**, which makes it a record of its own that keeps
  the name across calls and restarts (`api.individuals()`). If its role is a registered creature, it also keeps its level and what it
  remembers of players. It has no equipment of its own, and there are
  no orders such as follow or guard.
- A creature an admin adopts is a record too, and can be given to a player or a group ([Commands](Commands)). A
  group's creatures are on the Group tab; give its ranks `CREATURES` in the pack to let them act on them.

The game has no built-in "fights for this player". A summon is put on its owner's side with what the game does
have: a shared spawn lineage, which NPCs treat as friendly, and the owner's target set as the summon's target.
Whether it then fights depends on its NPC role.

## Riding

A summoned creature can be ridden only by the player who summoned it. A creature Hytale lets you mount, such as a tamed horse, can be ridden after adoption only by its owner, or by
members of the group that owns it. Anyone else is put down at once. A creature nobody adopted is ridden as before.

With the setting "Riding needs familiarity" on (off by default), the creature must also know the rider at least halfway
and not be hostile to them. A refused rider is told which. Only kinds with memory rules ask this: Hytale's tamed horse,
camel and ram remember nobody unless a pack gives them rules, so they are ridden as before.

The server log gets one line when a ride ends, with the kind, its length and the fastest sideways speed seen
(up and down does not count). Nothing limits or punishes speed.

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
