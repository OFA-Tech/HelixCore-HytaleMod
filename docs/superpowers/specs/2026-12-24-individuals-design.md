# One saved record per creature or NPC

> **Hold: do not publish.** This design builds on creature memory, which waits for the patent lawyer together with rivals. Do not push or merge a branch that has this file in its history until that review is done.

Date: 2026-12-24. Status: **draft, waiting for the lead**. No code yet.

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

**Limits [call]:** 30 per player, 200 per group, 5000 on the server, each a setting. At a limit, making one more is refused with the reason. Nothing is ever deleted to make room. Dead entries count only against the server limit; the oldest one with no living relative is dropped first.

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

When a body with our component loads:

| Its generation against the record | Action |
|---|---|
| Equal, record says out | It is the one |
| Lower, or the record says away or dead | Remove it |
| Higher (the data folder was restored from an older backup) | Leave it, log it |
| No record, or the record is damaged | Leave it, do nothing, log it. Never remove on doubt |

Making a body: raise the generation and give the body an id **[call, as rivals do]**, **save the record, then spawn**. Saving runs off the world thread, and nothing waits for it.

A crash, case by case:

| The crash leaves | Result |
|---|---|
| Record saved, new body not yet in a saved chunk | The record says out and nothing is there; the next call makes a new one |
| Old chunk with the body from before a call | Lower generation, removed |
| Old chunk with a creature that has since died | Record says dead, removed |
| Death not yet saved | It is alive again. Acceptable: nothing is copied, because drops never come from the record |

A death whose save fails waits and is tried again, as contract kills do.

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

- `api.individuals()`: find by id, by body or by owner; adopt a body; rename; call and send away; give to another owner; release; listeners for made, changed, died and ended (on the news thread, never under our lock).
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
| Rivals' spawning with a chosen body id and look, and `belongs` | Moved to a shared helper that both use | Rivals keep their own file and rules until the lawyer has looked |
| `CreatureService` levels (`ownLevels`) | Records answer it too, beside rivals | |
| Summons | Named ones get a record | Gear, relationships |
| Creature memory | Stays on the body | Step 2 moves memory into the record, so a new body remembers |
| NPC powers, energy, a kept form | Unchanged (lost as today) | A record can hold them |
| NPC use and gifts (`NpcsApi`) | A handler can look up the record of the NPC used | Dialogue and quest givers |
| Townspeople | Unchanged | Become individuals with tribes |
| Encounters and bosses | Unchanged | A named boss could be an individual |
| Bonds (player to player) | Unchanged | Not merged |

**Not blocked:** riding looks bodies up by id, so a role change does not lose them; dialogue reads the record from the used NPC; taming is `adopt(body, owner)`.

## Order of work

1. **Named summons.** A player names a summon; it keeps name and level across calls, unloads and restarts, and never has two bodies. Records, generations, screen, command, API. No gear, no relationships, no groups. This also fixes the summon fault above for named ones; I would fix it for unnamed ones in the same step, by putting the same component with "no record" on them and removing any that loads without an owner who has it out.
2. Memory and level move into the record; adopting a world creature.
3. Group and tribe owners, relationships, addon fields.
4. Gear, after the contract item crash test.

## Decisions for the lead

1. The record is the truth and the body is disposable. Recommended: yes.
2. One file per record. ControlCore keeps one entry per opened file, so thousands of records mean thousands of entries; the other way is one file per owner, where giving one away writes two. Recommended: one per record.
3. Summons return after death, as today; other kinds die for good unless the kind says otherwise. Recommended: yes.
4. Limits 30 per player, 200 per group, 5000 per server, refusing at the limit. Recommended: yes, as settings.
5. A group's creatures: a new `CREATURES` permission, and they go to the last leader when the group disbands. Recommended: yes.
6. Gear lives only in the record at first and is not shown on the body. Recommended: yes.
7. First step is named summons, including the fault fix for unnamed ones. Recommended: yes.
8. Memory moves into the record only in step 2, and rivals keep their own file. Recommended: yes.
