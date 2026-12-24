# Personal rivals

> **Hold: do not publish.** Rivals wait for a patent lawyer's review, together with creature memory. The repository is public, so a pushed branch is published too. Do not push or merge any branch that has this file in its history until the review is done.

Date: 2026-12-24. Status: **approved by the lead**, with all seven decisions as recommended and four added rules (marked **[lead]**). This is not the lawyer's approval: the hold above stays.

Marks: **[call]** is my proposal and can be changed. **[guess]** was read in Hytale's 0.8.3 source or assets and never run; each one goes into `docs/in-game-checks.md` with its fallback when it is coded.

## Why

The owner's core feature: an enemy that is named, scarred, remembers you and returns (FRAMEWORK-PLAN.md, section 3 and step 6).

## Goals

- A creature that beats a player can become that player's rival, with a name of its own.
- It comes back later, stronger, and shows what happened in earlier fights.
- The story ends: a rival can be beaten for good, and that pays.
- The player can always see who hunts them and why, and can opt out.
- Everything is off until an admin switches it on, and lives in its own package.

## Not in this design

- Ranks, bosses over other rivals, promotions, or rivals fighting each other. Tribes get their own design.
- Rivals that learn to resist what beat them, recruiting or sparing a rival, and spoken lines.
- Rivals between two players.

## What would make it a failure

- A player is ambushed without warning, or again and again.
- Being killed on purpose, or letting a rival escape, becomes a way to earn.
- A new player nearby is killed by someone else's rival.
- Two copies of one rival exist, or a restart loses one.

## What exists today

| Piece | Use here |
|---|---|
| Creature memory (HelixCore) | The grudge, and the attitude provider that makes a creature hostile to one player |
| `Creature` levels, traits and tactics | What a rival is and how it grows |
| Encounter fighters and rewards | The rule that only those who fought or healed are paid |
| `helixcore:second-chance` | Shows how a killing blow is turned into a survivable one |
| `Kills` listener | Hears players killing creatures. It does **not** report which creature killed a player, so that is new |
| ControlCore `saves()` | The file of rivals |
| Hytale `PersistentDisplayName` and `Nameplate` | The name, saved with the creature **[guess]** |
| Hytale `shouldNPCDespawn` | Answers no for an NPC without a spawn configuration, so one we spawn should stay **[guess]** |
| Hytale `NPCPlugin.spawnNPCWithColumnProbe` | Finds ground in a column near a given height, checks that the creature fits, and spawns it **[guess]** |

Two limits found in the 0.8.3 assets:

- **No NPC scar art.** Of 505 models, 53 have attachments that can vary, and I found no scar among the NPC files by name. The scar and bandage files are player cosmetics.
- **Hytale's damage memory lasts one fight**, so HelixCore must note what hurt the rival.

## Approaches

### Where a rival lives

1. **One record per rival in a saved file, and a fresh body for each visit (recommended).** It can return while its old area is unloaded, admins can list it, and one record means one rival.
2. **The original creature, kept alive in the world.** No file, but it cannot return from an unloaded area, and it is lost if the creature is removed.
3. **On the player's data.** Simple, but nothing can be listed or ended while the player is offline.

### How a visit is run

1. **A small service of our own (recommended).** One creature, one target, a few timers.
2. **A Hytale encounter per visit.** Gives a boss bar and music, but its state is not saved and every creature kind would need an encounter file. A pack can still start one from the arrival signal.

## Design

### Becoming a rival

A creature becomes a rival when all of these hold:

- its kind allows it. Off by default, turned on per creature in a pack;
- it dealt the blow that killed the player, in a normal world and not in a duel;
- the player is level 5 or higher **[call]**, has rivals switched on, and has fewer than 3 **[call]**;
- a 25% roll succeeds **[call]**.

These never become rivals **[lead]**: a member of a running encounter, a boss, and a tamed, bonded or owned creature. The original body is removed, so this would break a fight or delete someone's pet.

It gets a name from its pack's list, and the player is told: "Grak killed you and will remember it."

The original creature is removed once its record is saved, so there is never a second copy. If the record cannot be saved, no rival is made and the original creature stays **[lead]**.

### The record

Id, creature role, name, level, its player, scars, wins, escapes, when it was last seen, when it may return, its state, and the entity id of its body while it is out.

States: `AWAY`, `COMING` (the player is warned), `OUT`, `ENDED`.

A body whose entity id does not match its record is removed when it loads. If the body is missing after a restart, the rival goes back to `AWAY`.

### Returning

Checked once a minute for players who are online. A rival comes when:

- at least 20 hours of real time passed since it was last seen **[call]**;
- its player is not fighting, dead, in a duel or within 32 blocks of one of their homes **[call]**;
- that player has no other rival out, and the server has fewer than 10 out **[call]**;
- a 10% roll succeeds **[call]**.

Then:

1. The player gets a warning 60 seconds ahead **[call]**: "Grak has found your trail."
2. When the time is up, every condition is checked again. If one fails, it stays away and the player is told it lost the trail.
3. It appears on solid ground 24 to 40 blocks away. If no place fits after 16 tries, it stays away.
4. The new body's id is saved before the visit starts. If that save fails, the visit does not happen **[lead]**. This needs an id chosen before the body is spawned **[guess]**. Fallback: spawn it, save its id, and remove it at once if the save fails.

It leaves after 4 minutes without hitting or being hit by its player **[call]**, or when that player logs out or changes world.

### Whom it attacks

It is hostile to its own player whatever its memory says, because the grudge in creature memory fades and a rivalry does not. Towards everyone else the attitude provider answers `IGNORE` until they hurt it; whether its role then leaves them alone is a **[guess]**. This follows the owner's rule that enemies sent for a strong player mostly leave new players alone.

Whether it walks 40 blocks to reach its player depends on the NPC's role **[guess]**. Fallback: it appears closer, at 12 to 16 blocks.

### How a fight ends

| What happens | Result |
|---|---|
| It kills its player | One more win and one more level. It leaves |
| It takes a killing blow, its player fought it during this visit, and it has escapes left | It survives, gains a scar and leaves. Nothing drops |
| It takes a killing blow, its player fought it during this visit, and it has no escapes left | It dies for good. The reward is paid |
| It takes a killing blow and its player did not fight it during this visit: a stranger, lava, a fall, another creature | It survives and leaves, with no scar, no escape used and no reward **[lead]** |
| Its player opts out, the admin switch goes off, or an admin uses End | The body leaves at once **[lead]** |
| It is removed any other way, for example by a command | It goes back to `AWAY`, with no win and no scar |

A rival escapes twice **[call]**, so its third defeat is final. Turning the killing blow away uses the same step in the damage order as `second-chance` **[guess]**. Fallback: let the body die without drops and treat the death as the escape.

### Growing

- It starts at the level it had. Each win and each escape adds 1.
- On return it is raised to its player's level if it is lower **[call]**.
- It never goes more than 5 levels above its player **[call]**, so losing often does not make it unbeatable.

### Scars

HelixCore notes which kind of damage took the most health in the fight. On an escape, that becomes a scar:

- **In the name, always:** "Grak the Burned". The newest scar gives the title, and the record keeps them all.
- **On the body, if the pack has art for it:** the pack names a model attachment for each damage kind. A body is made fresh for every visit, so nothing extra has to be saved on it.

We ship titles for the usual damage kinds and no art **[call]**.

### Rewards

- Only the final defeat pays. An escape pays nothing, not even the normal kill reward.
- Paid: its player and those who fought or healed. Its player always fought, or the defeat would not count.
- It fires the signal `rival:defeated` and runs the pack's actions, with the encounters' 20-hour wait per player.

### What the player sees and controls

- A **Rivals** tab: each rival's name, kind, level, scars, wins, defeats, why it hunts them, and whether it is on its way.
- A switch, **Rivals may hunt me**, on by default **[call]**. Off means no new rivals and no visits. Existing ones wait.
- A rival not met for 30 days gives up, and the player is told **[call]**.

### What admins control

- The main switch, **off by default**. While off, nothing is created and nobody returns. Records are kept, and a body that loads is removed and its rival set to `AWAY`.
- A page listing all rivals, with Send now, End, and Forget this player. Commands do the same. It has its own permission.
- Send now skips the wait and the roll, but not the warning or the player's own switch.
- Creature memory's "forget this player" also deletes that player's rivals.

## API and packs

```java
api.rivals().of(player);                  // their rivals
api.rivals().make(creature, player);      // skips the roll, not the limits or the player's switch
api.rivals().send(rival);
api.rivals().end(rival);
api.rivals().onChange(listener);          // made, coming, arrived, escaped, won, ended
```

```json
"creatures": [{"role": "Example_Role", "minLevel": 10, "maxLevel": 15,
               "rival": {"chance": 0.25, "escapes": 2, "names": ["Grak", "Morn"],
                         "scars": {"Fire": {"title": "the Burned", "slot": "Face", "attachment": "Burn"}},
                         "actions": [{"do": "item", "item": "Example_Item", "quantity": 1}]}}]
```

The names above are placeholders. The names we ship will be our own.

A pack can also list roles in `neverRivals` **[lead]**. The API adds `register`, `exclude`, `forget` and `refuse`, so a mod can do what a pack, an admin and a player can.

## Code layout

| Part | Where | Depends on Hytale |
|---|---|---|
| Record, states, growth, scars, return rules | `domain/model/rival` | no |
| `RivalService` | `application/rival` | no |
| The file, through `saves()` | `infrastructure/persistence` | no |
| Body, name, attachment, place, killing blow | one adapter, `HytaleRivals` | yes |

Nothing outside these packages may depend on them, except the wiring in `Main`, the API and the pack reader. With the switch off, the adapter creates nothing.

Until the review is done, the text for players stays in `docs/`, not in `wiki/`.

Unit tests use a fake world, a fixed clock and a fixed roll. They cover each state change, a restart in every state, the limits, and that an escape never pays.

## For the lawyer

I am not a lawyer and do not judge what is covered. These are the behaviours to show them, each of which can be removed or changed separately:

1. a creature that killed a player gets a name and is kept for that player;
2. it returns to the same player later;
3. its level goes up after a win or an escape;
4. its name and look change according to the earlier fight;
5. it survives a killing blow a limited number of times;
6. creature memory: grudges per player.

There is no ranking of rivals, and what happens to one never changes another.

## Order of work

1. The record, its states, growth and scars, in plain Java.
2. The saved file, and what happens after a restart.
3. Becoming a rival, including who killed a player.
4. Returning, the warning, the fight's end and the rewards.
5. API and packs.
6. The Rivals tab, the admin page, the commands and the switches.

## Decisions for the lead

All seven were answered yes on 2026-12-24.

1. One saved record per rival, with a fresh body each visit. Recommended: yes.
2. Off until an admin switches it on, even after the lawyer's review. Recommended: yes.
3. A rival is made only by killing the player, not by surviving a fight. Recommended: yes, it is the clearest reason to give the player.
4. Two escapes, then death for good. Recommended: yes, packs can change it.
5. Players can opt out themselves. Recommended: yes.
6. Scars as titles, with art only from packs. Recommended: yes, since Hytale has no NPC scar art that I could find.
7. May I code steps 1 to 6 now, unpublished and behind the switch, before the lawyer has looked? Recommended: yes, as your order from today says.
