# What an addon can extend in HelixCore

Date: 2026-12-24. Status: **approved by the lead, all eight decisions as recommended, with five changes that are worked in below.**

Marks: **[guess]** was read in Hytale's 0.8.3 source and never run; it goes into `docs/in-game-checks.md` with its fallback when it is coded.

Not in this design: block breaking, item data on stacks, invisibility, downed state, combos.

## What the code says about the report

| Report | In the code |
|---|---|
| Signals reach only ready-made actions | True. A signal is also only a player, a name and a whole number: the damage, the other side and the cause are lost before it is fired |
| `Action`, `Requirement` and `Contribution` are sealed | True. `GeneTrigger.Condition` is open to code, but a pack cannot name an addon's condition |
| There is no "if" action | **Wrong.** `Action.If` exists, and packs write `{"do": "if", "when": ..., "then": [...], "else": [...]}` |
| Forms end at logout | True. The cooldown is forgotten too, so logging out and in skips it |
| An invented trait is only a number | True. `PowersApi.trait`, a pack's `needs` and code can read it, but nothing in the game changes |
| Boss fights | Start, end, fighters and rewards exist. Missing: a sure "beaten", phases for code, scaling by players |

One more fact shapes part 2: packs are loaded at the end of HelixCore's own `setup()`, **before** any addon that depends on HelixCore has registered anything.

## Rules for all parts

- Every registration takes a mod id, returns a `Subscription`, and is closed by the addon when it stops. Kinds and trait effects also take a priority, through `AddonTable`.
- HelixCore holds none of its locks while it calls an addon.
- Each call catches `RuntimeException` and `LinkageError`, logs the mod id, and goes on with the next.

## 1. Signals to code

`api.signals().listen(modId, "kill", event -> ...)`, new `SignalsApi`. The name is exact, as in `ActionsApi.on`.

`Event` is an interface, so a later field does not break addons:

| Method | Meaning |
|---|---|
| `name()`, `player()`, `amount()` | As today |
| `other()` | Optional id of the other side: the victim for `hit` and `kill`, the attacker for `hurt` and `death` |
| `what()` | Optional NPC role of the other side, or `player` |
| `damage()` | Optional final damage, after resistances |
| `cause()` | Optional id of Hytale's damage cause |
| `item()` | Optional item id, for `give` in part 6 |

- Filled for `hit`, `hurt`, `kill` and `death`. The signals of part 6 fill `other()`, `what()` and `item()`. Every other signal has only the first row.
- Listeners run on one thread of their own, `helixcore-signals`, one at a time and in order. An event is queued only if somebody listens to its name.
- **The queue holds at most 1024 events.** When it is full, the **new** event is dropped, for listeners only. The log then names the mod whose listeners have used the most time since the queue was last empty, once per mod.
- **Nothing HelixCore saves goes through this queue.** Quests, experience, meters, flags and rewards get their signal directly, before the event is queued, as today. An addon that must not miss anything should count with a quest or a flag, not with a listener; the javadoc says so.
- So a listener hears what happened and **cannot change or cancel it**. It must go to the world's thread before it touches the game. A slow listener delays the others.
- Today's `hit` and `hurt` are fired before resistances are taken off. Quests and packs keep them exactly so. Listeners get theirs from Hytale's later "inspect" stage, where encounters already count fighters, and only for damage above zero. **[guess]** that the amount there is final.
- A group's shared copy of a signal counts for quests and experience, but listeners are not told of it.
- `hurt` means "by another holder". Damage without an attacker (a fall, fire) gets a new signal, `harmed`, so existing quests do not start counting falls.

## 2. Open kinds

### In code

Each sealed interface gets one new case, `Custom(String kind, Values values)`. They stay sealed, so the compiler still shows every place in our code that must handle a kind. `Values` is a small read-only view of the pack entry: text, number, yes/no, list and nested values, without Gson in the API.

New `KindsApi`, `api.kinds()`:

| Register | The addon writes |
|---|---|
| `action(modId, priority, id, kind)` | `run(player, values)` |
| `requirement(...)` | `met(player, values)`: yes or no. Players read "Requires " and the pack's `label`, as with the other needs |
| `condition(...)` | `holds(player, values)`, asked up to once a second, so it must be quick |
| `contribution(...)` | `apply(player, values)` and `undo(player, values)`, called as in part 4 |

A kind may also have `check(values)`, which returns what is wrong with a pack entry.

Action and contribution kinds run on the holder's world thread, queued. A holder can be a creature. Requirement and condition kinds must answer at once, so they run on the asking thread, and must not wait or call HelixCore back. `Requirement.Facts` gets a default method `unmet(Custom)`, which already knows the player, so that a requirement kind knows whom to judge. Some callers ask while holding a HelixCore lock; the code step moves the question for `Custom` kinds in front of the lock.

### In a pack

```json
{"do": "mymod:shockwave", "radius": 6}
{"kind": "mymod:bloodline-age", "min": 100, "label": "an elder"}
{"kind": "mymod:aura", "color": "red"}
{"when": "is:mymod:full-moon"}
```

- An addon's id always has a colon. HelixCore's own names never will, so the two cannot clash. An unknown name without a colon is refused, as today.
- `kind` is read first in `needs` and `gives`, so an addon may use a field called `level` or `trait`.
- `when` may also be a list, and then all must hold: `"when": ["moon:2", "night"]`. This closes the gap found with the werewolf pack. A condition of an addon that needs fields is written as an object: `{"is": "mymod:full-moon", "days": 2}`. "If" needs nothing else.

### When the mod is missing, or its kind throws

The entry is **kept**, not refused, because at load time every addon's kind is still unknown. The kind is looked up each time it is used, so an addon that is reloaded works again. In HelixCore's `start()`, which Hytale calls after every mod's `setup()` **[guess]**, each unknown kind is logged once with its pack, place and id, and each `check` runs.

| Missing kind | What happens |
|---|---|
| Action | Skipped; the other actions run |
| Requirement | Not met: "Needs mymod, which is not on this server". Nodes already bought stay bought |
| Condition | The **whole** `when` is false, also under `not:`. Otherwise `not:is:...` would become true for everybody. An `if` then runs its `else` |
| Contribution | Gives nothing. What granted it stays saved |

**A kind that throws counts exactly as a missing one in this table.** So does one that throws a `LinkageError`. A contribution that throws in `apply` gives nothing and is tried again only when it would be applied anyway. Each kind's failure is logged once, with its mod, until the kind is registered again; conditions are asked every second and would fill the log otherwise.

No player save holds a kind's data, so nothing can be lost.

## 3. Forms that survive logout

Opt-in, in one of two ways. The default is today's behaviour.

| Code | Pack | On joining |
|---|---|---|
| `form.keptOnLogout()` | `"keepOnLogout": true` | Always given again |
| `form.keptOnLogout(condition)` | `"keepOnLogout": "moon:2"`, or a list as in `when` | Given again only if the condition holds **then**; with no answer (night, moon or season not readable yet) it stays saved and is asked again every 5 seconds of that visit |

The condition is the same kind that `when` uses, but a pack may use only `moon:`, `night`, `day`, `season:`, `flag:` and `is:` (also with `not:`): the others look around the player, and an unloaded chunk would read as "no" and lose the form. An API condition answers empty while it cannot tell. It is asked once per join, when the player has entered the world, because before that there is no world to ask about night or moon. While the player is online it does nothing: reactions end the form then, as today.

A werewolf who logs out under the full moon and joins by day: the condition is false, so he joins as himself, and the form counts as ended when he left. Its cooldown runs from that moment, and the save is dropped. If the condition cannot be answered because its kind's mod is missing or throws, he also joins as himself, but the save is left untouched.

- Saved per player under the key `form` through `PlayerValues`, so it has ControlCore's save version from the first day: form id, time left, and when the cooldown ends.
- Time left stands still while the player is away, and upkeep is not charged. The cooldown of a kept form runs on by the clock, also while away, which closes the skip for these forms.
- Written on entering, on leaving, once a minute and at logout, **before** the existing `forms.leave(player)` in the logout code. After a crash a player can have up to a minute too much.
- When the condition holds, the form is given again from the **registered** form, so a changed form gives its new powers. Its ability slots come back too. The signal `form:<id>` is not fired again, or a quest could be farmed by logging in.
- If the form is not registered: the player joins as themselves, the save is left untouched, and one log line names the form. When the mod is back, the form resumes at the next join. Entering another form replaces it.
- If the form is registered but no longer kept, the save is dropped.

## 4. Traits with an effect

`api.powers().effect(modId, priority, traitId, effect)`, where `effect` has two methods:

- `apply(holder, value)`: the total changed, or the game reset the player (entering a world). It must **set**, not add, because it can be called twice with one value.
- `undo(holder)`: the total is back at its base (zero, or what the registered trait gives with no bonuses), the effect was closed, or the holder left. The holder may already be gone.

HelixCore remembers the last value it applied for each holder. The call is queued on the holder's world thread and reads the newest total when it runs, so two quick changes cannot end with the older one. `undo` for a holder who is gone runs on a thread of its own, so one that blocks holds up nothing else. HelixCore's own trait ids keep their built-in effect; an addon's effect on such an id is an addition, not a replacement.

## 5. Boss fights: only what is missing

**Beaten.** Neither existing event is enough: `onEnd` also fires for a stopped or unloaded fight, and `onReward` is silent when everybody is still in the 20-hour wait. New encounter file action `{"Type": "HelixBeaten"}`, once per run:

- `api.encounters().onBeaten(...)` tells run, encounter and fighters, every time.
- It sets the server flag `beaten:<encounter>`. Mods read it with `api.flags().has(...)`, packs with `flag:beaten:<encounter>`. No new flag system.

**Phases.** A file says `{"Type": "HelixPhase", "Phase": "enraged"}`, and code hears it with `onPhase(...)`. The other way, `setPhase(run, state)` puts the encounter file in one of its own states and returns a `CompletableFuture<Boolean>`, as `start` does. Read in the source: `StateSupport.setState` refuses an unknown state with a warning and changes nothing. A file with no states at all makes it throw, also before anything changes; we catch that. Both answer `false`. **[guess]** that it works on a running encounter from outside. Fallback: leave `setPhase` out, since `onPhase` does not need it.

**Scaling.** `scale(modId, priority, new EncounterScale(encounter, perPlayer, most))`, and `"encounterScales"` in a pack. `perPlayer` is the list of trait scalings that creature levels already use, with the number of extra players in place of the level.

- Players are counted once per creature, when it spawns, from Hytale's own list of encounter members **[guess]**. Later joiners change nothing: raising maximum health in a fight would lower the health percentage and could start the next phase early.
- It works only for roles registered as HelixCore creatures, because only they hold traits.

## 6. Using, giving to and talking to an NPC

### What Hytale 0.8.3 has

- **Use: yes, for every NPC, without touching its role file.** `RoleBuilderSystem` gives every NPC the `Use` interaction `UseNPCInteraction`. When a player uses one, `UseEntityInteraction` fires `UseEntityEvent.Pre`, which can be cancelled, and then `UseEntityEvent.Post`, on the player and on the world's thread. Both carry the NPC and the held item.
- **The event does not mean that the NPC answered.** It fires before `StateSupport.willInteractWith` is asked. An NPC whose role has no `InteractionInstruction` always refuses there, so nothing else happens.
- **The key prompt** comes from the `Interactable` component. Roles that talk or trade switch it on themselves. Code can add it to any other NPC, as Hytale's own `EntityMakeInteractableCommand` does. **[guess]** that the player's game sends no "use" without it.
- **With an item in hand** the key still works: `Item` takes over the empty hand's interactions. **[guess]** for items that define a `Use` of their own: those probably do that instead.
- **Give: no event.** It is a use with an item in hand, and we take the item.
- **Talk: no event.** Hytale only has shops and objectives that a role file opens.
- `PlayerInteractEvent` looks right by its name, but nothing in the server fires it.

### What we add

New `NpcsApi`, `api.npcs()`:

`usable(modId, priority, role, hint, use -> true)` puts the prompt on NPCs of that role and calls the addon when a player uses one.

- The handler gets the player, the NPC's id and role, the held item id and count, and `take(count)`.
- It returns whether it dealt with the use. The highest priority is asked first, and the first "yes" ends it: Hytale's own answer, such as a shop, is then cancelled. If all say "no", Hytale goes on as today.
- If another mod already cancelled `UseEntityEvent.Pre`, no handler is called, nothing is taken and no signal is fired.
- It runs **on the world's thread, at once**, unlike the listeners of part 1, because the answer decides what Hytale does next. It must be quick.
- `take(count)` removes the items from the hand in that same moment, all or nothing. Only then is it a gift. It takes whatever is in the hand, also an item with its own saved data, so the handler decides whether that is right; the javadoc says so.
- For a role that already handles its own interaction, we leave the prompt alone.
- `Interactable` is saved with the NPC. We take it off when the registration closes. After a crash a prompt that does nothing can be left over; it is harmless. An NPC with the prompt is also skipped by Hytale's `DespawnSystem`, so the wiki must say not to put it on common wild animals.

In a pack, for simple gifts: `"npcs": [{"role": "Kweebec_Merchant", "hint": "...", "takes": ["Food_Bread"]}]`. It takes one of a listed item and fires `give`; what follows is an ordinary reaction. It takes only a **plain** item, never one with its own saved data, such as a named or empowered one: the player only pressed a key. Then nothing is taken and Hytale goes on as today.

Signals, for quests, packs and listeners, each with and without the id, as `kill` has today:

| Signal | When |
|---|---|
| `use`, `use:<role>` | A player used an NPC and nobody cancelled it, or an addon dealt with it. It does not promise that the NPC reacted |
| `give`, `give:<item>` | Items were taken. The amount is how many |
| `talk`, `talk:<role>` | Fired by `api.npcs().talked(player, npc)`. Our dialogue will call it, and an addon with its own dialogue can too |

A hit is already the `hit` signal, and part 1 adds who was hit. Trades are not covered: Hytale's shops would need their own check.

### If it does not work in the game

- No prompt or no event on an NPC without interaction in its role: the addon ships a role file with an `InteractionInstruction`. The event then comes the same way.
- An item with its own `Use` blocks giving: the player uses the NPC with an empty hand, and the addon opens a page where they pick the item.

## Two questions, answered without a design

### Can one saved record serve tribes, owned summons and families?

**Yes, but not by joining what exists, because none of it is such a record:**

| Today | What is saved |
|---|---|
| Owned summons (`Summon.State`) | Only a **number** per kind. No single creature has a name or a level |
| Creature memory (`CreatureSave`) | Level and memory, **on the body**. It is gone when the body is |
| Powers and energy of NPCs (`NpcMemory`) | **Nothing.** It is kept in memory until the NPC leaves |
| Townspeople (`Home.residents`) | The id of the body |
| Rivals (`Rival`) | A real record: own id, role, name, level, and a body that comes and goes |

The rival shape is the right one: **the record is the individual, and the body can be replaced.** The record would hold its own id, role, name, level, gear, whom it belongs to (a player, a group, a tribe or nobody), its body if it is out, its memory, and its relationships to other ids.

- Only individuals get one: named, owned, tamed, in a tribe or in a family. Wild creatures stay as they are.
- When a creature becomes an individual, its level and memory **move** into the record and its body keeps only the record's id. So each fact is in one place.
- A summon that is only counted, such as a shadow soldier, stays a number until it gets a name, level or gear.
- Dead individuals stay as a short entry, or family trees would lose people.
- Rivals should keep their own file until the lawyer has looked, so they can still be held back alone. They can move later.

To settle in its own design: one file per owner or tribe, so a small change does not rewrite everything; gear must be moved as safely as contract items; and old summon numbers must load unchanged.

### Can code add or steer behaviour? Can a player ride and steer a creature?

Read in the source, not run.

**Behaviour: yes, in three ways.**

| Way | Hytale class | Limit |
|---|---|---|
| Add new senses, actions and movements in Java | `NPCPlugin.registerCoreComponentType` | Only role files that name them use them. Hytale's mounts, shops and encounters are built this way |
| Steer an existing creature | `MarkedEntitySupport.setMarkedEntity` (target), `AttitudeView.registerProvider` and `WorldSupport.overrideAttitude` (friend or enemy), `StateSupport.setState`, `NPCComponent.setLeashPoint` | Only what its role already knows: it must read that target slot or have that state. We already use the target and the provider |
| Give it another role | `RoleChangeSystem.requestRoleChange` | The body is taken out and put back. Its components, and so our memory, are kept; its timers are lost |

I found no way to add a behaviour to a loaded role without a role file. So an addon with new AI ships Java parts plus a role file that uses them.

**Riding: yes, and Hytale ships it.**

| Way | Hytale class | Notes |
|---|---|---|
| Creature mount | `ActionMount`, `NPCMountComponent`, `NPCMountSystems` | In the shipped file `Template_Livestock`. One rider. Speed comes from a `MovementConfig` |
| Seats | `MountedComponent.forEntity`, `MountInteraction` | Driver and passengers. Shipped only for the boat and the minecart. On a creature, its own AI would probably move it too **[guess]** |

- The rider's game does the steering and tells the server where the mount is (`MountMovement`). `GamePacketHandler.handleMountMovement` has no speed check of its own, so a cheating player could move a mount anywhere.
- While ridden, the creature has an empty role: it does not fight or act by itself.
- Mounting changes its role, so **its reference in the world changes**. `HytaleSummons` keeps that reference and would lose a ridden summon. The mount design must find creatures by their id instead.
- Not checked: flying and swimming mounts.

## What would break existing addons
HelixCore is at 0.1.0 with no release tag, so this is the cheapest moment.

| Change | Breaks |
|---|---|
| A `Custom` case in `Action`, `Requirement`, `Contribution` | Addon code with a `switch` over all cases and no `default`: it no longer compiles, and an old jar throws when it meets a `Custom`. This is the last time, since new kinds no longer need new cases |
| A new field in `Form` | Only code that takes a `Form` apart with a record pattern. Both old constructors stay |
| New methods on API interfaces | Only a mod that implements our interfaces itself, such as a test fake |
| Pack format | Nothing: every pack of today loads unchanged. A pack that uses the new parts has those entries refused by an older HelixCore |

From the first release on, these are promises: the pack words `kind`, `is:` and `keepOnLogout`, the colon rule, the flag name `beaten:<encounter>`, the signal names `use`, `give` and `talk`, and the meaning of each `Event` method.

## Tests and order

Tests first, one commit per part: 4, 2, 1, 6, 3, 5. Part 2's contribution kinds use part 4's apply and undo. Beyond the normal cases, each part tests a throwing addon, a `LinkageError`, a closed registration, and a call back into HelixCore from another thread, which must not hang. Every test has a time limit. Part 2 also loads a pack before its mod registers, and tests a missing kind under `not:`. Part 6 also tests that a failed `take` gives nothing, and that a throwing handler counts as "no".

## Decisions for the lead

1. Listeners only hear, and cannot change damage. **Recommended: yes.** Changing damage needs one agreed order between mods and belongs with the downed-state check.
2. A new signal `harmed` for damage without an attacker. **Recommended: yes.**
3. A form's time left stands still while away. **Recommended: yes.** The other choice is that it runs on.
4. The beaten flag is for the whole server, not per player. **Recommended: yes.** An addon can keep its own list from `onBeaten`.
5. Boss scaling is counted at spawn only. **Recommended: yes.**
6. An addon's use handler may stop Hytale's own answer, such as a shop. **Recommended: yes.** Otherwise a dialogue and a shop could open together.
7. `talk` is fired by dialogues, not by every use. **Recommended: yes.** Otherwise a "talk to" quest would count every shop visit.
8. Later, one record per individual with a replaceable body, and rivals apart until the lawyer has looked. **Recommended: yes.**
