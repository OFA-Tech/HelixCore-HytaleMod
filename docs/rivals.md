# Personal rivals

Not published yet: this page stays out of `wiki/`, and its branch is not pushed or merged, until a lawyer has looked at it. Nothing here has run in the game.

A creature that kills a player can become that player's rival. It gets a name, comes back later, grows stronger and carries scars. It escapes twice, and the next defeat is final. Rivals are off until an admin switches them on.

## Players

While rivals are switched on, the hub has a **Rivals** tab. It shows each rival's name, kind, level, scars, how often it beat and escaped the player, and whether it is on its way. The switch **Rivals may hunt me** is on by default. Off means no new rivals and no visits; a rival that is out leaves at once.

Beating a rival for good pays you and everyone who fought it or healed a fighter. Whoever is away gets it when next in a world; a server crash at the wrong moment can lose it. You can get a rival reward once in 20 hours, counted when it is paid; a reward due sooner than that is dropped and you are told.

## For admins

Rivals are switched on in ControlCore's settings, under HelixCore, Rivals. The tab **All rivals** and these commands need the permission `ofatech.helixcore.rivals`:

| Command | What it does |
|---|---|
| `/hx-rivals` | lists every rival with a number |
| `/hx-rival-send <number>` | sends one now: skips the wait and the roll, not the 60 second warning or the player's own switch |
| `/hx-rival-end <number>` | ends one for good and pays nobody; its body leaves at once |
| `/hx-rivals-forget <player>` | ends every rival of a player, by name if online or by player id |

The numbers are those of the list you were last shown. `/hx-creatures-forget` ends the player's rivals too.

## Data packs

Add `rival` to an entry of `creatures`:

```json
{
  "neverRivals": ["My_Dragon", "My_Horse"],
  "creatures": [
    {
      "role": "Example_Role", "minLevel": 10, "maxLevel": 15,
      "rival": {
        "chance": 0.25,
        "escapes": 2,
        "names": ["Grak", "Morn"],
        "scars": {"Fire": {"title": "the Burned", "slot": "Face", "attachment": "Burn"}},
        "actions": [{"do": "xp", "amount": 50}]
      }
    }
  ]
}
```

> **Never give `rival` to a boss or a pet.** When a creature becomes a rival, its body is taken out of the world right after it killed the player. A boss would vanish from its fight, and a pet would be gone for its owner.

HelixCore refuses bosses and tamed animals it can recognise: creatures an encounter brought in or whose role an encounter's file names, summons, and roles with "boss" or "tamed" in their name or folder. It cannot recognise the rest. If a role with `rival` looks like a boss or a tamed animal, the log says so once when the server starts.

| Field | Meaning | Without it |
|---|---|---|
| `names` | what a rival may be called; at least one | required |
| `chance` | how likely the creature becomes a rival when it kills a player, 0 to 1 | 0.25 |
| `escapes` | how many killing blows it survives | 2 |
| `scars` | by the game's id of the kind of damage: a `title` for its name, and a `slot` and `attachment` of the creature's model to show | the usual kinds of damage have a title; no art |
| `actions` | run for its player and everyone who fought or healed, when it is beaten for good; one who is away is paid when next in a world, also after a restart, and a crash at the wrong moment can lose that. A player gets rival rewards at most once in 20 hours and is told so. While what defined the rival is not there (its mod is off or not loaded yet), the reward waits; one reward per player and kind of rival waits at a time | nothing |

`neverRivals` lists roles that never become rivals, whichever pack or mod named them. Rivals such a role already has stay away.

A scar's `slot` is one of the model's random attachment sets, and `attachment` one of the entries in it. What the model does not have is left out.

## For mods

`HelixCoreApi.rivals()` finds, makes, sends, ends and forgets rivals, registers and excludes roles, and tells listeners what happens. `make` and `send` skip the roll, but not the limits, the admin's switch or the player's own choice.

## Changelog lines held back

- A rival reward is no longer lost when its player is away or leaves as the rival dies: it is kept in `rivals.json`
  and paid when they are next in a world, at most once.
- A creature that killed twice before being taken away could become two rivals.
- Rivals are saved in the background, so hitting or healing near one no longer waits for the disk. A rival that dies is paid out once its end is saved.
- A rival appears, and the creature that became one is taken away, only once the rival is saved. While it cannot be
  saved, neither happens and the player is told.
- A player who gets no reward for a rival beaten for good, because they had a rival reward less than 20 hours ago, is
  told so.
