# Bestiary

Status: design only, waiting for the lead. No code.

Sources: the owner's Note 89 (approved: the bestiary lives in HelixCore with its own storage and is read in ControlCore's
Guide) and ControlCore's `docs/superpowers/specs/2026-12-25-guide-design.md`, sections 2, 4 to 9 and 12.

## 1. What it is

A list of creatures that fills in as a player meets and defeats them. HelixCore decides what is unlocked and saves it.
It registers **one chapter**, `helixcore:bestiary`, in ControlCore's Guide and sends unlock keys. ControlCore draws the
list, search, bookmarks, "???", paging and pages; HelixCore draws no page of its own.

**Not built yet in ControlCore:** there is no `guide()`. The guide design says ControlCore 0.29.0 with API 2.13.0, but
2.13.0 is now Track on HUD, so the number will be higher.

Not in this version: 3D models or pictures, kill counts, automatic entries for every creature in the game.

## 2. An entry

| Field | Meaning |
|---|---|
| id | `mod:key`, at most 48 characters, so its unlock keys fit the Guide's 64 |
| roles | one or more NPC roles. Variants of one creature share an entry. A role belongs to one entry |
| name, group | the title and the heading it sits under |
| hint | shown while locked |
| seen | headings, paragraphs and facts shown once seen |
| defeated | more of the same, shown once defeated |

Entries are listed by hand, not made from every role: the game has about 530 role files that are not templates, many of
them variants, and the Guide holds 500 entries per mod.

The Guide entry's unlock key is `seen`. Each part in `defeated` carries the `defeated` key.

## 3. How a player unlocks it

Each entry is unknown, seen or defeated, per player.

- **Seen:** the creature hurts you, you use it (the use key on it), or you defeat it.
- **Defeated:** you get the kill, by the same credit quests use. It also marks it seen.

A state never goes back except by an admin reset. Looking at a creature does nothing. Players are not entries. Summoned,
named and adopted creatures count like wild ones, since each entry unlocks only once.

Each step fires the signal `bestiary-seen:<id>` or `bestiary-defeated:<id>`, so quests, experience and other mods can
reward it with what already exists.

One change under the hood: today HelixCore follows hits only for roles that a creature pack knows. It will also follow
the roles the bestiary lists.

## 4. What other mods can add

- **Data packs:** a `"bestiary"` array with the fields above.
- **API, `api.bestiary()`:** register and unregister entries, list them, read a player's state, mark seen or defeated,
  reset, and listen for changes. Reachable through `HelixCoreApi`.
- Two packs with the same id follow HelixCore's usual rule (priority, then mod id). A role already taken by another
  entry is left out of the second one, and the pack author is told.
- A mod that wants its own chapter registers it with ControlCore directly. That needs nothing from HelixCore.

## 5. Screens and commands

| Command | Who | What | Screen |
|---|---|---|---|
| `/hx-bestiary [entry]` | player | opens the Guide at the entry, or says where the chapter is | the Guide in the hub menu |
| `/hx-bestiary-grant <player> <entry or all> <seen or defeated>` | admin | unlocks | Actions tab |
| `/hx-bestiary-reset <player> <entry or all>` | admin | locks again. Asks twice | Actions tab |

Search and bookmarks are the Guide's (`/cc-guide-search`, `/cc-guide-bookmarks`). Every command gets its row in
`docs/screens.md`. Texts in en-US, pt-BR and es-ES.

## 6. Saving

- One saved value per player, `bestiary`: entry id to seen or defeated. Written only when something changes.
- HelixCore's copy is the true one. At each join it sends the player's keys to the Guide again, which also repairs a
  lost or refused unlock.
- A failed write stays in memory, is tried again, and is logged once per outage.
- Entries of a removed pack stay saved and come back with it.
- A value that cannot be read is kept aside, as for other saved values.
- An admin can grant to or reset an offline player; the Guide hears of it when they join.
- If an admin switches HelixCore's chapters off in ControlCore, discoveries are still recorded.

## 7. Limits

| What | Limit | Why |
|---|---|---|
| Entries, all packs and mods together | 500 | the Guide's entries per mod; two keys each also fills its 1,000 keys per mod exactly |
| Entry id | 48 characters | keys of at most 64 |
| Parts per entry, `seen` and `defeated` together | 40 | the Guide |
| Titles, paragraphs | 100 and 2,000 characters | the Guide cuts longer ones |

Past a limit the entry is refused and named in the log.

## 8. Order of work and tests

1. Entries, limits, pack reading, API.
2. Unlocking and saving, the signals, the admin commands.
3. The Guide adapter and `/hx-bestiary`, when ControlCore ships `guide()`. It sits behind one port, as the quest tracker
   did. Changelog and wiki promise the bestiary only with this step.

Tests first, then deliberate breaks: each way of unlocking, no going back, one role in two entries, each limit, a removed
pack and its return, a failed write, and the keys sent at join. In game: whether using any creature is reported, and
whether a kill by a summon or an arrow counts as yours.

## 9. To decide

| Choice | Recommendation |
|---|---|
| What HelixCore ships | About 30 common vanilla creatures with short texts of our own. An empty bestiary looks broken |
| Who gets "defeated" in a shared fight | Only who gets the kill, in this version. The other option is everyone who hit it |
| Build steps 1 and 2 before the Guide exists | Yes, so meetings count from then on. Players see nothing until step 3 |
| "Seen" from being hurt, using or defeating | Yes (the rule from the Alex's Mobs idea). Seeing it at a distance would need a new check every tick |

## 10. To ask ControlCore

- May entries from other mods sit in HelixCore's chapter with their own `mod:key` ids?
- Can a mod open a chapter, not only an entry?
- Which API version and ControlCore version will carry `guide()`?
