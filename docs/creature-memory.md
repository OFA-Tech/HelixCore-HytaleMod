# Creature memory

Not published yet: this page stays out of `wiki/`, and its branch is not pushed or merged, until a lawyer has looked at it. Nothing here has run in the game.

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
- Regard halves every `regardDays` and familiarity every `familiarityDays` of real time.
- At `hostileAt` or lower it is hostile to that player. At `friendlyAt` or higher it is friendly, only with
  `"friendly": true`. In between, the game decides as usual.
- When it remembers more than `players`, it forgets the one it knows least.
- A player it holds a grudge against is told "This Wolf Alpha remembers you.", at most once an hour for each creature.
  Creatures of one role that turn on the player within 10 seconds share one notice.

The `regard` action changes both values, for example to feed a creature. In code:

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

## Actions

| In a data pack | Its keys | What it does |
|---|---|---|
| `regard` | `target`, `range`, `amount`, `familiarity` | changes what the creatures that remember among the targets think of the player (-1 to 1) and how well they know them (0 to 1) |

In code the action is `Regard`: changes what creatures that remember think of the player.

## For admins

| Command | What it does |
|---|---|
| `/hx-creatures-forget <player>` | Makes every creature forget a player, also those not loaded now, and ends that player's rivals. Takes an online player's name, or a player id for someone offline |

## Changelog lines held back

- A named summon or adopted creature keeps what it remembers of players in its record, so a new body has it.
