# Personal rivals

Not published yet: this page stays out of `wiki/`, and its branch is not pushed or merged, until a lawyer has looked at it. Nothing here has run in the game.

A creature that kills a player can become that player's rival. It gets a name, comes back later, grows stronger and carries scars. It escapes twice, and the next defeat is final. Rivals are off until an admin switches them on.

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
| `actions` | run for its player and everyone who fought or healed, when it is beaten for good | nothing |

`neverRivals` lists roles that never become rivals, whichever pack or mod named them. Rivals such a role already has stay away.

A scar's `slot` is one of the model's random attachment sets, and `attachment` one of the entries in it. What the model does not have is left out.

## For mods

`HelixCoreApi.rivals()` finds, makes, sends, ends and forgets rivals, registers and excludes roles, and tells listeners what happens. `make` and `send` skip the roll, but not the limits, the admin's switch or the player's own choice.