# What an addon can extend in HelixCore

Date: 2026-12-24. Status: **waiting for the lead's approval. No code before that.**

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

- Filled for `hit`, `hurt`, `kill` and `death`. Every other signal has only the first row.
- Listeners run on the existing `helixcore-news` thread, one at a time and in order. An event is queued only if somebody listens to its name.
- So a listener hears what happened and **cannot change or cancel it**. It must go to the world's thread before it touches the game. A slow listener delays the others.
- Today's `hit` and `hurt` are fired before resistances are taken off. Quests and packs keep them exactly so. Listeners get theirs from Hytale's later "inspect" stage, where encounters already count fighters, and only for damage above zero. **[guess]** that the amount there is final.
- `hurt` means "by another holder". Damage without an attacker (a fall, fire) gets a new signal, `harmed`, so existing quests do not start counting falls.

## 2. Open kinds

### In code

Each sealed interface gets one new case, `Custom(String kind, Values values)`. They stay sealed, so the compiler still shows every place in our code that must handle a kind. `Values` is a small read-only view of the pack entry: text, number, yes/no, list and nested values, without Gson in the API.

New `KindsApi`, `api.kinds()`:

| Register | The addon writes |
|---|---|
| `action(modId, priority, id, kind)` | `run(player, values)` |
| `requirement(...)` | `met(player, values)`: yes or no. The text players see is the pack's `label` |
| `condition(...)` | `holds(player, values)`, asked up to once a second, so it must be quick |
| `contribution(...)` | `apply(player, values)` and `undo(player, values)`, called as in part 4 |

A kind may also have `check(values)`, which returns what is wrong with a pack entry.

Action and contribution kinds run on the holder's world thread, queued. A holder can be a creature. Requirement and condition kinds must answer at once, so they run on the asking thread, and must not wait or call HelixCore back. `Requirement.Facts` gets a default method `player()` so that a requirement kind knows whom to judge. Some callers ask while holding a HelixCore lock; the code step moves the question for `Custom` kinds in front of the lock.

### In a pack

```json
{"do": "mymod:shockwave", "radius": 6}
{"kind": "mymod:bloodline-age", "min": 100, "label": "Requires an elder"}
{"kind": "mymod:aura", "color": "red"}
{"when": "is:mymod:full-moon"}
```

- An addon's id always has a colon. HelixCore's own names never will, so the two cannot clash. An unknown name without a colon is refused, as today.
- `kind` is read first in `needs` and `gives`, so an addon may use a field called `level` or `trait`.
- `when` may also be a list, and then all must hold: `"when": ["moon:2", "night"]`. This closes the gap found with the werewolf pack. "If" needs nothing else.

### When the mod is missing

The entry is **kept**, not refused, because at load time every addon's kind is still unknown. The kind is looked up each time it is used, so an addon that is reloaded works again. In HelixCore's `start()`, which Hytale calls after every mod's `setup()` **[guess]**, each unknown kind is logged once with its pack, place and id, and each `check` runs.

| Missing kind | What happens |
|---|---|
| Action | Skipped; the other actions run |
| Requirement | Not met: "Needs mymod, which is not on this server". Nodes already bought stay bought |
| Condition | The **whole** `when` is false, also under `not:`. Otherwise `not:is:...` would become true for everybody. An `if` then runs its `else` |
| Contribution | Gives nothing. What granted it stays saved |

No player save holds a kind's data, so nothing can be lost.

## 3. Forms that survive logout

Opt-in: `form.keptOnLogout()` in code, `"keepOnLogout": true` in a pack. The default is today's behaviour.

- Saved per player under the key `form` through `PlayerValues`, so it has ControlCore's save version from the first day: form id, time left, and when the cooldown ends.
- Time left stands still while the player is away, and upkeep is not charged. The cooldown of a kept form runs on by the clock, also while away, which closes the skip for these forms.
- Written on entering, on leaving, once a minute and at logout, **before** the existing `forms.leave(player)` in the logout code. After a crash a player can have up to a minute too much.
- On joining, the form is given again from the **registered** form, so a changed form gives its new powers. Its ability slots come back too. The signal `form:<id>` is not fired again, or a quest could be farmed by logging in.
- If the form is not registered: the player joins as themselves, the save is left untouched, and one log line names the form. When the mod is back, the form resumes at the next join. Entering another form replaces it.
- If the form is registered but no longer kept, the save is dropped.

## 4. Traits with an effect

`api.powers().effect(modId, priority, traitId, effect)`, where `effect` has two methods:

- `apply(holder, value)`: the total changed, or the game reset the player (entering a world). It must **set**, not add, because it can be called twice with one value.
- `undo(holder)`: the total is back at its base (zero, or what the registered trait gives with no bonuses), the effect was closed, or the holder left. The holder may already be gone.

HelixCore remembers the last value it applied for each holder. The call is queued on the holder's world thread and reads the newest total when it runs, so two quick changes cannot end with the older one. `undo` for a holder who is gone runs on the news thread. HelixCore's own trait ids keep their built-in effect; an addon's effect on such an id is an addition, not a replacement.

## 5. Boss fights: only what is missing

**Beaten.** Neither existing event is enough: `onEnd` also fires for a stopped or unloaded fight, and `onReward` is silent when everybody is still in the 20-hour wait. New encounter file action `{"Type": "HelixBeaten"}`, once per run:

- `api.encounters().onBeaten(...)` tells run, encounter and fighters, every time.
- It sets the server flag `beaten:<encounter>`. Mods read it with `api.flags().has(...)`, packs with `flag:beaten:<encounter>`. No new flag system.

**Phases.** A file says `{"Type": "HelixPhase", "Phase": "enraged"}`, and code hears it with `onPhase(...)`. The other way, `setPhase(run, state)` puts the encounter file in one of its own states and returns a `CompletableFuture<Boolean>`, as `start` does. **[guess]** that Hytale's `StateSupport.setState` works on an encounter from outside; what it does with an unknown state must be read first. Fallback: leave `setPhase` out, since `onPhase` does not need it.

**Scaling.** `scale(modId, priority, new EncounterScale(encounter, perPlayer, most))`, and `"encounterScales"` in a pack. `perPlayer` is the list of trait scalings that creature levels already use, with the number of extra players in place of the level.

- Players are counted once per creature, when it spawns, from Hytale's own list of encounter members **[guess]**. Later joiners change nothing: raising maximum health in a fight would lower the health percentage and could start the next phase early.
- It works only for roles registered as HelixCore creatures, because only they hold traits.

## What would break existing addons

HelixCore is at 0.1.0 with no release tag, so this is the cheapest moment.

| Change | Breaks |
|---|---|
| A `Custom` case in `Action`, `Requirement`, `Contribution` | Addon code with a `switch` over all cases and no `default`: it no longer compiles, and an old jar throws when it meets a `Custom`. This is the last time, since new kinds no longer need new cases |
| A new field in `Form` | Only code that takes a `Form` apart with a record pattern. Both old constructors stay |
| New methods on API interfaces | Only a mod that implements our interfaces itself, such as a test fake |
| Pack format | Nothing: every pack of today loads unchanged. A pack that uses the new parts has those entries refused by an older HelixCore |

From the first release on, these are promises: the pack words `kind`, `is:` and `keepOnLogout`, the colon rule, the flag name `beaten:<encounter>`, and the meaning of each `Event` method.

## Tests and order

Tests first, one commit per part: 4, 2, 1, 3, 5. Part 2's contribution kinds use part 4's apply and undo. Beyond the normal cases, each part tests a throwing addon, a `LinkageError`, a closed registration, and a call back into HelixCore from another thread, which must not hang. Part 2 also loads a pack before its mod registers, and tests a missing kind under `not:`.

## Decisions for the lead

1. Listeners only hear, and cannot change damage. **Recommended: yes.** Changing damage needs one agreed order between mods and belongs with the downed-state check.
2. A new signal `harmed` for damage without an attacker. **Recommended: yes.**
3. A form's time left stands still while away. **Recommended: yes.** The other choice is that it runs on.
4. The beaten flag is for the whole server, not per player. **Recommended: yes.** An addon can keep its own list from `onBeaten`.
5. Boss scaling is counted at spawn only. **Recommended: yes.**
