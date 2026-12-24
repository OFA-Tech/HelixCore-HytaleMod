# Creature memory and encounters

> **Hold: do not publish.** Creature memory waits for a patent lawyer's review, together with rivals. The repository is public, so a pushed branch is published too, and `.github/workflows/wiki.yml` copies `wiki/` to the GitHub wiki on every push to `main`. Do not push or merge any branch that has this file in its history until the review is done.

Date: 2026-12-24. Status: **approved by the lead on 2026-12-24**, all six decisions as recommended. Rivals and tribe ranks are not part of the approval.

Marks: **[call]** is my proposal and can be changed. **[guess]** was read in Hytale's 0.8.3 source or assets and never run; each one is in `docs/in-game-checks.md` with its fallback. Everything else describes the code as it is.

## Why

Creatures forget a player the moment they unload. Rivals and living tribes both need creatures that remember. Boss fights need phases, a boss bar and a reward for everyone who fought, and Hytale already has most of that.

## Goals

- A creature remembers players: how well it knows them and what it thinks of them. Both fade, and both survive unloading and restarts.
- A grudge changes how the creature treats that player.
- A pack author builds a boss fight from Hytale's encounters plus HelixCore's creatures.
- Everyone who fought is rewarded, once per fight.
- Everything is in the public API and the interface, with the same permission checks.

## Not in this design

- Rivals and tribe ranks. Only the places where they would connect are listed.
- Taming, feeding, fear and fleeing. A pack or another mod can move a creature's regard through the API.
- A view shared by a whole species. Hytale has reputation groups for that, and HelixCore has standings.
- Our own encounter file format, wave system or arena system.

## What would make it a failure

- A player is attacked and cannot find out why.
- Standing near a fight pays as much as fighting.
- Grudges or bosses become an easy way to get rewards.
- A boss changes level or loses its powers in the middle of a fight.

## What exists today

### HelixCore

- `Creature` describes an NPC role: a level range, what it holds, and tactics, each of which can wait for low health.
- `CreatureService` keeps the level in memory only and rolls it **each time the creature loads**. A level 15 wolf can come back as level 10.
- `HytaleActors` follows creatures in and out of the world and knows who fought in the last 6 seconds, but not against whom.
- `NpcMemory` holds an NPC's energy while it is loaded. It is not memory of players.
- Nothing starts, stops or follows an encounter.

### Hytale 0.8.3

| Piece | What it does | What it means here |
|---|---|---|
| Encounter assets (`Server/EncounterManager`) | States, timers, waves, music, weather, boss bar, resets, with reusable parts | Pack authors write fights in these |
| `EncounterMembers` | Players a sensor matched, remembered for a short time | It means "was near", not "fought" |
| `GrantReward` | Gives a reward asset to every member | The only reward type registered in the rewards module is `Entitlement`, so it cannot give items or experience |
| `ChangeTargetRole` | Unloads the NPC, changes its role, loads it again | HelixCore sees it leave and return, so today it would get a new level at every phase |
| Encounter saving | Saves the encounter's id, its marked targets and its spawn lineage, not its state | A fight that unloads starts again |
| Encounter errors | The tick catches only two exception types | Our action must catch its own errors |
| `AttitudeView` | Asks a list of providers how an NPC sees a target; the first answer wins | A grudge fits here as one more provider |
| Saved components | An entity's registered components are saved with it, and unknown ones are kept | Memory can live on the creature and stay dormant without HelixCore |

Hytale's own target and damage memory lasts for one fight and is not saved.

## Approaches

### Where memory is kept

1. **On the creature, as a saved component (recommended).** It loads, unloads and dies with the creature, so nothing is left behind.
2. **One file in HelixCore's data folder, by creature id.** Easier to list and edit, but it collects entries for creatures that despawned, and it can disagree with the world after a backup is restored.
3. **On the player.** Simple to save, but it grows with every creature met and cannot answer "whom does this creature remember" for offline players.

Option 2 is the fallback if saved components do not behave as read.

### How fights are built

1. **Hytale's encounters plus a few HelixCore pieces (recommended).** Least code, and authors can use Hytale's own examples.
2. **Our own encounter engine.** Independent of Hytale's changes, but it rebuilds a large system the framework plan says to reuse.
3. **Our own simple format, turned into Hytale encounters.** Friendlier to write, but a second format to maintain that would always trail Hytale's.

## Design: creature memory

### What is remembered

One row per player, on creatures whose kind asks for it:

- **familiarity**, 0 to 1: how well it knows the player;
- **regard**, -1 to 1: below zero is a grudge;
- **last**: when the row last changed.

Memory is off unless a creature's description turns it on **[call]**, so ordinary animals cost nothing. A creature keeps 16 players **[call]**; when full, the least familiar goes first.

### What changes it

All numbers are defaults a pack can change **[call]**.

| Event | Familiarity | Regard |
|---|---|---|
| The player hurts it | +0.1 | minus the part of its full health lost, at least 0.05 |
| The player kills one of its kind within 16 blocks | +0.1 | -0.4, a grudge for a bit over a day |
| The player stays within 12 blocks without a fight | +0.02 a minute | none |
| The API, or the new `Regard` action | as given | as given |

### Fading

- Regard halves every 3 days and familiarity every 7 days of real time **[call]**.
- Fading is worked out when a row is read, so unloaded creatures need no timer.
- A row is dropped when both values are under 0.05 and it has not changed for a day. Without the day, the small steps for staying near could never add up.

### What it does

- Regard of -0.3 or lower: the creature is **hostile** to that player.
- Regard of 0.5 or higher: **friendly**, only if the kind allows it. Off by default **[call]**, so players cannot pacify monsters by standing around.
- Anything between: HelixCore gives no answer and the game decides as usual.

The provider sits after scripted overrides and before Hytale's reputation and species rules. It gives no answer for creatures that share the player's spawn lineage, so summons stay loyal. NPC systems can run in parallel, so it only reads prepared values.

Whether hostility leads to an attack depends on the NPC's role **[guess]**.

### Telling the player

When a creature turns hostile because of a grudge, the player gets one notice: "This Wolf Alpha remembers you." It repeats at most once per creature per hour **[call]**. Creatures of one role that turn on a player within 10 seconds share one notice.

### Level

The rolled level is saved on every registered creature, with or without memory, and reused on load. If a new role has another level range, the saved level is moved to the nearest one allowed. This fixes the re-roll described above.

### Forgetting a player

Unloaded creatures cannot be edited. An admin's "forget this player" therefore stores a time for that player, and every older row is ignored and dropped when read. The same call serves a player who asks for their data to be removed.

## Design: encounters

### Phases

Each phase is a role, as in Hytale's own example boss. The author registers a HelixCore creature for each role, and the powers and tactics change with it. With the level saved, this needs no phase system of our own.

### Who fought

HelixCore keeps a list per running encounter. A player is on it after hurting, or being hurt by, a creature that belongs to that encounter through its spawn lineage. Healing a listed player with a HelixCore ability also counts **[call]**, so healers are paid. Being near does not count.

The list is in memory. If the encounter unloads, the fight restarts and so does the list.

### Rewards

One new encounter action, `HelixReward`, takes a name. For each player on the list who is still online it:

1. fires the signal `encounter:<name>`, which experience, quests, standings and groups can already use;
2. runs the actions a pack attached to that name, such as `GiveItem` or `Xp`.

It pays each player once per run of the encounter. An error for one player is reported by name, and the others are still paid. Hytale's `GrantReward` still works beside it.

The framework plan says players must not be overpowered, so a pack can set a wait before the same player is paid again for the same name. Default: 20 hours **[call]**.

### Starting and stopping

- The API starts an encounter at a place, stops it, lists those running, and tells listeners about start, reward and end.
- The hub's admin page lists the installed encounters and the running ones, with Start here and Stop. It needs its own permission, and only admins have it by default.
- A command does the same.

### What ships

One small sample encounter with two phases, using Hytale's own creatures. It never starts by itself **[call]**.

## API and packs

```java
api.memory().of(creature, player);              // familiarity and regard, already faded
api.memory().change(creature, player, 0.1, -0.2);
api.memory().remembered(creature);
api.memory().forget(player);
api.memory().onChange(listener);

api.encounters().start("mypack:den", world, position);
api.encounters().stop(run);
api.encounters().running();
api.encounters().reward("mypack:den", actions, wait);
api.encounters().onStart(listener);             // and onReward, onEnd
```

```json
"creatures": [{"role": "Wolf_Alpha", "minLevel": 10, "maxLevel": 15,
               "memory": {"players": 16, "friendly": false, "regardDays": 3, "familiarityDays": 7}}],
"encounterRewards": [{"id": "mypack:den", "waitHours": 20,
                      "actions": [{"do": "item", "item": "Example_Item", "quantity": 1}]}]
```

The key names inside `actions` follow the pack format that exists when this is built. One broken entry is skipped and reported by name, as everywhere else.

## Code layout

| Part | Where | Depends on Hytale |
|---|---|---|
| Memory rows, fading, limits | domain | no |
| `CreatureMemoryService`, `EncounterService` | application | no |
| Saved component and attitude provider | one adapter, `HytaleCreatureMemory` | yes |
| Start, stop, lineage and the reward action | one adapter, `HytaleEncounters` | yes |

Everything in the first two rows gets unit tests with a fake world. A wrong guess changes one adapter.

HelixCore's manifest has to name the Hytale plugins it now uses, so they load first. The exact names are read from their manifests when this is built.

## Save versions

ControlCore's `saves()` is described as covering files, and this data is inside the world. New fields are optional, so older rows still load. **Decided by the lead:** `saves()` stays for files. The saved component carries its own version number and follows the same rules: no version means 0, and data from a newer version or that cannot be read is kept untouched, does nothing and is logged.

## Where rivals and tribes would connect

Only the places, not what happens there:

- a creature's saved id and its memory, readable through the API;
- the memory change listener;
- a listener for a creature's death, with who killed it and what it remembered;
- a listener for a player defeated by a creature;
- starting an encounter with a creature that already exists.

The first two are part of this design. The last three are added with the feature that needs them.

I am not a lawyer. Creatures holding personal grudges may itself be close enough to the patents to be worth the lawyer's look, so I recommend showing them this part too before it is published.

## Order of work

1. Save the creature's level.
2. Memory rules in plain Java.
3. The saved component and the attitude provider.
4. API, packs, the `Regard` action, the notice and "forget this player".
5. Who fought, and the rewards.
6. Start, stop, the admin page, the command and the sample encounter.

## Decisions for the lead

1. Keep memory on the creature, not in a file. Recommended: yes.
2. Memory is off unless a creature kind turns it on. Recommended: yes.
3. Friendliness is off unless a kind allows it. Recommended: yes.
4. Only fighters and their healers are rewarded, not everyone nearby. Recommended: yes.
5. A 20-hour wait per player and reward name. Recommended: yes, and packs can change it.
6. Show creature memory to the lawyer together with rivals. Recommended: yes.
