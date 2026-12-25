# One saved record per creature or NPC

> **Hold: do not publish.** This design builds on creature memory, which waits for the patent lawyer together with rivals. Do not push or merge a branch that has this file in its history until that review is done.

Date: 2026-12-24. Status: **approved by the lead with changes; step 1 being built**.

Marks: **[call]** is my proposal and can be changed. **[source]** was read in Hytale's 0.8.3 source and never run. **[game]** can only be proven in a running game. Everything else describes the code as it is.

## Why

Tribes, pets and families all need one creature to stay the same creature: with its name, level, gear and relationships, when its body is unloaded, gone or replaced. Nothing saved today does that.

| Today | What is saved | Lost |
|---|---|---|
| Summons (`Summon.State`) | A number per kind | Which creature is which |
| Creature memory (`CreatureSave`) | Level and memory, on the body | All of it with the body |
| Powers and energy of an NPC (`NpcMemory`) | Nothing | All of it when it leaves |
| Townspeople (`Home.residents`) | The body's id | Everything else |
| Rivals (`Rival`) | A real record with a replaceable body | Nothing; it has the right shape |

**By the code, summons have a fault today.** `HytaleSummons.active` forgets a body whose reference is no longer valid, and an unload does that. The owner can then call it again while the old body is still in the saved chunk. A crash leaves bodies behind the same way. Not seen in a game.

## The idea

**The record is the creature. The body is a picture of it that can be thrown away.** Rivals already work like this. A record has its own id, and a counter, the **generation**, that goes up each time a new body is made. The body carries only the record's id and its generation.

We then never have to find a lost body. We make a new one, and the old one removes itself if it ever loads.

## Approaches

1. **The record is the truth, the body is disposable (recommended).** Survives anything that happens to the world. Cost: whatever the body picked up or did on its own is not kept.
2. **The body is the truth, the record is an index.** Keeps everything the game keeps, but an unloaded creature cannot be read or changed, and a lost body is a lost pet.
3. **Both, synchronised.** Two truths that a crash makes disagree; this is where copied gear comes from.

## Which creatures get a record, and when it ends

Only **individuals**: named, tamed, owned on purpose, in a tribe or in a family. Wild creatures stay as they are, and so does a summon that was never named.

| Event | What happens to the record |
|---|---|
| Its body dies | Kind says it can return (summons): **away**, call it again. Otherwise: **dead**, kept as a short entry |
| Despawned, fell out of the world, removed by a command or another mod | **Away**. Never counted as a death |
| Chunk unload, restart | Stays **out** |
| Owner releases it | Deleted. Gear goes back first. A wild one's body stays as an ordinary creature; a summon's body goes |
| Player owner stays away | Nothing. Players are never deleted |
| Group owner disbands | Goes to the group's last leader, as its contracts do |
| The mod that added its kind is gone | Kept and dormant; the owner or an admin can release it |

**Limits [call]:** 30 per player, 200 per group, 5000 on the server, each a setting. At a limit, making one more is refused with the reason. Nothing is ever deleted to make room. Dead entries count only against the server limit; only when room is needed, the oldest one with no living relative is dropped.

## Finding the body again

| Case | By the source | What we do |
|---|---|---|
| Chunk unload and reload | The entity is saved with its chunk and comes back with the same `UUIDComponent` and our component **[source]** | On load, compare the generation |
| Restart | The same **[source]** | The same |
| Change of world | A cross-world teleport removes with `UNLOAD` and adds with `LOAD`, so id and components stay **[source]** | Note the new world |
| Role change (mount, encounter phase) | The same path; the reference changes, the id does not **[source]** | Always look up by id (`getRefFromUUID`), never keep the reference |
| World deleted (an instance) | The body is gone | The record keeps saying "out" until the next call, which makes a new body |
| Death and coming back | Hytale does not bring an NPC back. A spawn marker makes a **new** one with a new id **[source]** | We make the new body, with the next generation. A tamed creature is cut loose from its marker **[game]** |
| Player dies | The player's records are untouched | Same rule as summons have now |

**Despawn.** Hytale despawns only NPCs that have a spawn configuration (world and beacon spawns). A creature that becomes an individual has it cleared (`setSpawnConfiguration(NOT_FOUND)`) **[source]**. A role with its own lifetime can still remove it, which makes the record "away".

**Only a game can prove:** that the component and id survive a real unload and restart; that a cleared spawn configuration stops despawning; that a tamed creature leaves its flock and marker cleanly; how late Hytale writes a chunk after an entity changes.

## Never two bodies

Every new body gets a random id, its **generation**. A counter would repeat after an older data folder is restored or a world is copied. The body carries that id, its record's id if it has one, and whether it is a summon or an adopted creature. HelixCore keeps in memory which body is live for each, and in which world.

When a body with our component loads:

| Case | Action |
|---|---|
| It is the live one passing through: a teleport to another world or a role change hands over the very same component | Keep it, note its new world |
| It was unloaded and loads again in the world it left | Keep it |
| Any other body of the same record, or a second copy with the same id, in either order of loading | Remove it |
| Not out any more (sent away, released, replaced, owner gone, server restarted) | A summon is removed; an adopted creature stays and loses our component |
| The record file is there but unreadable, or from a newer version | Leave it, log it |

A record with no file is the fourth row: released. Removing an extra body is not a death: no drops, no kill credit, no experience, no signal to addons.

Between leaving one world and arriving in another, a body still counts as out.

**Unnamed summons** follow the same table: a body stays only if its owner is online, still has that very body out, and has called no replacement. Removing one never lowers the number of summons owned. A summon that leaves with its owner does not stay out over a restart.

**Making a body:** save the record with the new id, then spawn. If the save fails, nothing is spawned and the player is told why. If the spawn fails, the record goes back to away. Two quick calls make one body.

**Calling while one is unloaded:** if every owned one is out and one of them is unloaded, the call replaces it.

## Names

One line, at most 32 UTF-16 units: letters, digits, spaces, apostrophe, hyphen and full stop, so no markup. One check serves screen, command and API. An admin can reset a name to none.

## Gear

**The record holds the gear. It is not put into the body's inventory.** Its effects are applied as powers while the body is out.

So death, unload, despawn and a chunk rollback cannot copy or lose it: the body never has it, and drops only what the game gave it. Giving and taking an item moves between the player's bag and the record with the same two-step machinery as contract items (`MoveSteps`, `ItemTransfers`), and is turned on only after that has passed its crash test in Hytale. When a record ends, its gear goes to the owner's waiting items.

Showing the gear on the body is a later step, with its own design: it means real items on an entity that drops its inventory on death and that stays behind if HelixCore is removed.

## Who may see and change one

| Owner | See | Change (name, call, send away, release, gear) |
|---|---|---|
| A player | The owner; others see the name over its head | The owner |
| A group, tribe or faction member group | Its members | The leader and ranks with a new permission, `CREATURES` **[call]** |
| Nobody | Anybody near it | Admins and mods |

Admins see and change all. A creature of a group that hides its members never tells an outsider who is in it: the same `shows` rule as everywhere else decides, on screens, commands and error texts. Mods are trusted code and can do through the API what screens can.

## Addons, API, screens

- `api.individuals()`: find by id, by body or by owner; adopt a body; rename; call and send away; give to another owner; release; listeners for made, changed, died (adopted creatures; a summon that dies is only away) and ended (on the news thread, never under our lock).
- **Kinds:** a mod registers a kind (`mymod:dragon`): role, level range, whether it can return after death and after how long, whether its owner may release it. A summon is a kind without registering anything new.
- **Own fields:** text values under the mod's id, at most 16 keys of 256 characters per mod. Fields of a mod that is gone are written back unchanged.
- **Own relationship kinds:** a relationship is `(kind, other id)`, where the other side is a record or a player. `parent`, `child` and `partner` come with HelixCore; mods add theirs.
- Screen: a hub tab listing yours, with rename, call, send away and release (asks twice). Commands do the same. Texts in en-US, pt-BR and es-ES.

## Saving, damage, old saves

- **One file per record**, `individuals/<id>.json`, through ControlCore's `saves()`. A change rewrites one small file, giving a creature to another owner is one write, and one damaged file cannot stop the others.
- A file that cannot be read, or comes from a newer version, is never written or deleted. It is logged, counted on the admin page, and it still counts against the server limit.
- Old saves load unchanged. Summon counts stay as they are. A named summon is **one of** that count, not an extra, so naming writes only the record and releasing only deletes it: no step touches two files.
- Creature components without a record id read as before.

## What is reused, and what moves

| Piece | Now | Later |
|---|---|---|
| Rivals' spawning with a chosen body id and look, and `belongs` | Moved to a shared helper that both use | Rivals keep their own file and rules until the lawyer has looked. **Not built:** each still spawns on its own |
| `CreatureService` levels (`ownLevels`) | Records answer it too, beside rivals. **Not built** | |
| Summons | Named ones get a record | Gear, relationships |
| Creature memory | Stays on the body | Step 2 moves memory into the record, so a new body remembers |
| NPC powers, energy, a kept form | Unchanged (lost as today) | A record can hold them |
| NPC use and gifts (`NpcsApi`) | A handler can look up the record of the NPC used | Dialogue and quest givers |
| Townspeople | Unchanged | Become individuals with tribes |
| Encounters and bosses | Unchanged | A named boss could be an individual |
| Bonds (player to player) | Unchanged | Not merged |

**Not blocked:** riding looks bodies up by id, so a role change does not lose them; dialogue reads the record from the used NPC; taming is `adopt(body, owner)`.

## Order of work

1. **Named summons, and the fix for unnamed ones.** A player names a summon; the name stays across calls, unloads and restarts, and it never has two bodies. A summon has no level of its own yet. Screen, command and API, in en-US, pt-BR and es-ES. Nothing from creature memory or rivals except the shared spawn helper (not built), and rivals behave exactly as before. No gear, relationships or groups.
2. Memory and level move into the record; adopting a world creature.
3. Group and tribe owners, relationships, addon fields.
4. Gear, after the contract item crash test.

The cost of 5000 record files at start and in memory is measured by a test; if it is slow, records are read only when needed.

## Step 2 plan: memory and level in the record, adopting

**Plan only, waiting for the lead. No code.**

### What is stored

One record per file, as now. New or changed fields:

| Field | Meaning |
|---|---|
| `owner` | A player, or nobody (today it must be a player) |
| `summonId` or `role` | Exactly one: a summon kind, or the NPC role of an adopted creature (today `summonId` is required, and the code that counts a player's named summons expects it) |
| `level` | 0 for none yet |
| `memory` | Per player: familiarity, regard, last change. The same numbers as on a body |
| `body`, `world` | The last body and the world it is in. `world` is new |
| `diedAt` | Empty while alive |

The file format goes from 1 to 2. An older HelixCore would drop the new fields when it saved; a newer version is left untouched instead. A damaged record of an adopted creature must not count against every summon kind: the damaged-file reader also reads `role`.

### Memory already on bodies

- **A creature that is not an individual:** nothing changes. Level and memory stay on the body. There is no bulk migration.
- **Adopting:** the body must be loaded. The record takes its level and memory, is saved, and only then is the data on the body cleared, so there is never a second, older truth that could come back.
- **A named summon from step 1:** while its record has no level, it takes the level and memory of its live body. A body that is not the live one never teaches the record.
- From then on the record is the truth: a new body gets the record's level and memory. Forgetting a player (`forget`) also applies to records, including those with no body.
- **Release of an adopted creature:** level and memory are written back to the body if it is loaded. If it is not, it loads as a creature that never had any.

### Writing

A hit changes memory, on a world thread, many times a second. The record in memory changes at once; the file is written off the world threads, the newest state only, **at most once every 30 seconds per record [call]**, and at unload and shutdown. A failed write is retried. A record whose file cannot be written keeps the "not being saved" warning up.

### A crash between body and record

| Crash | What is on disk | On the next load |
|---|---|---|
| After adopting saved the record, before the body was marked or cleared | Record; body unmarked, with its old data | The body whose id and world the record names is marked and cleared. The record wins |
| After a memory or level change, before the write | Older record | Up to 30 seconds of memory is lost. Hytale's own chunk save loses as much or more today |
| After the body died, before `diedAt` was saved | Record says out, no body | Nothing happens by itself. A later call makes a new body, as if the crash had come before the death |
| After `diedAt` was saved, before the chunk was | Record says dead, body still there | The body is removed: not a death, no drops |
| After release deleted the record, before the body was unmarked | Marked body, no file | It stays as a wild creature and loses our component (already the rule) |

### Old saves

Version 1 files load as they are: level 0, no memory, no world. A missing world is filled in by the first live body. Creature components without a record id read as before.

### Restart, and a contradiction in the approved table

"Chunk unload, restart: stays out" and the row "not out any more (... server restarted): an adopted creature stays and loses our component" cannot both hold for adopted creatures: the second would undo every adoption at each restart. Proposal: a restart ends "out" for **summons only**. An adopted body stays the creature if the record names its id and world.

### Adopting (API and admins only)

`api.individuals().adopt(body, owner or nobody)`, an admin command and an admin screen action, texts in three languages. No player taming. Refused for: players, rivals, summons, townspeople, a creature that already has a record, a dead one, and at the limits. An adopted creature has its spawn configuration cleared so that it is not despawned **[game]**.

For its owner it then behaves like a named summon: name, send away, call, release. A call makes a new body of the same role with the record's level and memory; what the old body carried is not kept.

### Death: both answers stay possible

A death only writes `diedAt`. The record keeps level, memory and name. Step 2 offers no call for a dead adopted creature, deletes no dead record (at a limit, adopting is refused), and stores no rule about returning. The owner's answer later is either "allow a call after a while" or "drop the entry", with nothing to migrate. Summons still return, as today.

### Cost of 5000 records, measured

`IndividualCostTest`, one run on the development PC, files in the system's cache (a cold disk will be slower):

| 5000 records | Load at start | Held in memory | On disk |
|---|---|---|---|
| As step 1 saves them | 681 ms | about 4.5 MB | 1.0 MB |
| With level and 16 rows of memory | 776 ms | about 13.6 MB | 9.5 MB |

The second row was not measured as the store reads it (`lived`), so only its size on disk holds.

So all records are read at start; nothing is loaded on demand. 16 rows is the default; a mod that lets a creature remember more costs in proportion.

### Only a game can prove

A marked wild creature keeps its id and component over unload and restart; it leaves its flock and spawn marker cleanly; level and memory put on a new body take effect.

### Questions for the lead

1. The restart rule above: agreed?
2. 30 seconds as the longest memory can be unsaved: enough?
3. How does an admin point at the creature? Proposal: the command takes the one the admin is looking at, and the screen lists the creatures nearby.
4. May the owner of an adopted creature send it away and call it in step 2, as written, or only admins?

## Step 3 plan: group owners, relationships, addon fields

**Approved by the lead session on 2026-12-25, with the changes written in below. No code yet.**

### What can change owner

Only **adopted** creatures. A named summon is one of its owner's summon count, so giving it away would have to move that count between two files; it stays personal. **[call]**

| From | To | Who does it |
|---|---|---|
| Nobody | A player or a group | An admin |
| A player | A player | The owner offers, the other accepts |
| A player | A group they are in | The owner; the group's leader or a `CREATURES` holder accepts |
| A group | A player or nobody | An admin only: the way back from a mistake |

The accept is there so that nobody's limit is filled unasked. An offer is held in memory only, lasts 60 seconds and ends on leave or restart. Both sides' rights and limits are checked again at the accept. Giving takes a second press within 30 seconds, on command and screen alike. For a gift to a group the first press says that it cannot be taken back: the group keeps the creature, also if the giver leaves.

- **One open offer per giver.** A creature that dies, is released, adopted or given in another way ends the offer. The accept checks the record again under the lock, so two accepts at once give one owner.
- **A player who ignores the giver gets no offer** (ControlCore's `messages().ignored`, API 2.11.0, so HelixCore's minimum API goes up to it). The giver sees exactly what an unanswered offer shows, and it counts as their open offer until it runs out, so nobody learns that they are ignored.
- **`give` by a mod** skips the accept, never the limits, and is refused for a dead creature.
- **A body that is out** while the owner changes stays out, still one body, and follows the new owner's rights from then on. Tested with a give during a call and during a change of world.

"Tribe" has no code of its own: it is a group of whatever type a pack makes. A faction does not own creatures; its groups do. **[call]**

### A group as owner

- New permission `CREATURES`. The leader always has it; a rank only where its pack lists it, so no existing pack gives it to anyone else by surprise.
- Members see the group's creatures. `CREATURES` holders rename, call, send away and release them. A call brings the creature to the caller; it still has one body. A release by a `CREATURES` holder takes two presses, and the group's leader gets a notice saying which creature was released and by whom.
- Outsiders get "You have no such creature" and never learn a member from it (the `shows` rule).
- Limit: 200 per group, a setting. Refused at the limit.
- **Group ends:** the creature goes to its last leader. If that puts the leader over 30, it is kept, and nothing more can be adopted or accepted until they are under it. Nothing is deleted.
- **A crash at that moment:** the group's end and each record are separate files, and the last leader is only remembered in memory. So the record also keeps `heir`. When a group's leader changes, the records of its creatures follow, written off the world threads, and at load every record of a living group takes the current leader again. A record of a group that is certainly gone (`GroupService.gone`) goes to the heir. A group that is only damaged or unread changes nothing. Tested: the leader changes, a crash, the group is gone.
- **The window that is left:** the new leader and the group's end both reach disk, and the server stops before the records' `heir` does. Then the creature goes to the leader before.
- A member who leaves loses access; the creature stays with the group.

### Relationships

A tie is `(kind, other)`, where other is a record or a player. `parent`, `child` and `partner` are built in; mods add `mymod:kind`. Each tie is **stored on one record only**, and the other direction is found in memory, where all records already are. So a tie is always one write and cannot half exist. A tie to a record that was certainly released is not shown and is dropped at the next save. When the other record is damaged, unread or from a newer version, the tie is kept and shown as unknown, never dropped. A tie to a player is never dropped because that player is offline.

In this step ties are set and removed through the API only. Players and admins see them as lines on the screen. No breeding, no effects.

### Addon fields

Text values under a mod's prefix, at most 16 keys of 256 characters per mod, set and read through the API. Fields of a mod that is not loaded are written back unchanged. They are not shown to players.

### Saving

Format 2 becomes 3: `group` and `heir` (instead of `owner`, never both), `ties`, `fields`. Version 2 files load unchanged. An older HelixCore leaves a version 3 file untouched. A damaged record of a group creature counts toward the server limit and nobody's own.

### API, commands, screen

- `api.individuals()`: `ofGroup(groupId)`, `give(id, newOwner)` for mods (trusted, no accept), `ties(id)`, `tie`, `untie`, `field`, `setField`. `of(player)` stays the player's own. `Change` gets no new kind: a new owner is `CHANGED`.
- Commands: give, accept, and the admin hand-over; the existing name, call, send away and release also reach the group's creatures.
- Screen: the group's creatures on the Group tab, the give and accept cards, texts in en-US, pt-BR and es-ES from the start.

### Order, each with its failing test first

1. Record format 3 and old files. 2. Group owner, rights and limits. 3. Giving and accepting. 4. Group end, with the crash case. 5. Ties and fields. 6. Commands, screen, API docs.

### Left open on purpose

- Whether a dead pet is gone for good. A death still only writes `diedAt`; no dead record is deleted, and the "drop the oldest dead entry at the server limit" rule above is **not** built. A dead creature cannot be given or accepted.
- Whether admins may release an absent player's named summon. No such command.
- Addon-registered creature kinds (`mymod:dragon`) are not part of this step.

### Answered

Named summons stay personal; giving needs the other side's accept; a group does not give a creature back to a player (admins can move it); ties through the API only in this step.

## Open questions for the owner, for the pets design

- Is a dead pet gone for good? Players feel this rule. Step 1 has only summons, which return.

## Decisions for the lead

All eight approved as recommended, 2026-12-24.

1. The record is the truth and the body is disposable. Recommended: yes.
2. One file per record. ControlCore keeps one entry per opened file, so thousands of records mean thousands of entries; the other way is one file per owner, where giving one away writes two. Recommended: one per record.
3. Summons return after death, as today; other kinds die for good unless the kind says otherwise. Recommended: yes.
4. Limits 30 per player, 200 per group, 5000 per server, refusing at the limit. Recommended: yes, as settings.
5. A group's creatures: a new `CREATURES` permission, and they go to the last leader when the group disbands. Recommended: yes.
6. Gear lives only in the record at first and is not shown on the body. Recommended: yes.
7. First step is named summons, including the fault fix for unnamed ones. Recommended: yes.
8. Memory moves into the record only in step 2, and rivals keep their own file. Recommended: yes.
