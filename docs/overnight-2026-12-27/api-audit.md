# Calls from other mods: what they check (2026-12-28)

`HelixCoreApi` hands out the same service objects the commands and buttons use (`Main`), so a check made inside a
service holds for a call too. The audit looked for checks made only in a command, card or screen. Done by reading; no
server was run. Methods on a "same" line were matched through the shared service, not each read line by line, except these, read in full on both paths: contracts handIn, collect, withdraw; individuals release, giveGear, takeGear, collectGear; groups disband, kick, transfer; shop buy; constructs delete. None differed.

Verdicts: **same** = the player's checks apply. **trusted** = less is checked on purpose, and `docs/api.md`, "Who may
call what", says so. No server permission is checked by any call except construct placing and block-breaking flight
(documented there).

| Call | Verdict |
|---|---|
| `groups()` create, invite, accept, request, answer, open, leave, kick, transfer, promote, disband, offer, peace, war, end, unally, benefits, hide, main, select | same: group rank and the wars switch are in the service |
| `groups()` mainByAdmin, endWarByAdmin, configure, reward, share, harm | trusted: admin command or mod setup |
| `factions()` invite, accept, leave, remove, lead | same |
| `factions().end` | trusted: admin command |
| `contracts()` sign, withdraw, cancel, handIn, collect | same: rank and the items switch are in the service |
| `contracts()` cancelByAdmin, settle | trusted: admin command |
| `individuals()` name, rename, call, sendAway, order, stance, give, accept, tie, untie, setField, release, revive(actor) | same: owner, group right, cost and wait |
| `individuals()` giveGear, takeGear, collectGear | same: right and the creature gear switch are in `GearMoves` |
| `individuals()` adopt, releaseUnowned, resetName, revive(id) | trusted |
| `summons()` captureRecent, call, dismiss, order | same |
| `summons().give` | trusted: admin command |
| `tribes()` raid, buyWood | same, standing in the camp included |
| `tribes().befriend` | **trusted: does not ask where the player stands** (the Home card does); price and right apply |
| `tribes().part` | same right; no place asked |
| `tribes()` found, stop, start, remove, rank, untie | trusted: admin command |
| `abilities()` setSlot, useSlot, nextMode, read | same: cost, cooldown, groups switched off |
| `abilities()` grant, revoke, use, refresh | trusted: admin command |
| `forms()` enter, leave | **trusted: no ability cost**; the form's cooldown holds |
| `appearance().switchForm` | same: wait and unlock |
| `genetics()` assign, assignMixed, express, expressFor, reveal, mutate, transmit, heir, adopt, restore | **trusted: admin commands; no reset item is taken** |
| `genetics().offerReset` | same |
| `progress()` start, claim, buy | same: requirements and price |
| `progress()` addSkillPoints, respec, reveal, signal | trusted: admin command or mod events |
| `levels().spend` | same |
| `levels()` addXp, setMaximum, clearMaximum | trusted |
| `choices().choose`, `offers()` pick, refuse | same |
| `choices()` unlock, clear; `offers().give` | trusted: admin command |
| `shop().buy`, `travel().travel`, `spells().compose`, `training().open` | same |
| `travel().discover` | trusted: admin command |
| `weapons()` evolve, release | same |
| `weapons()` seal, grow | trusted |
| `items()` equip, unequip | same |
| `items().fit` | trusted: admin command |
| `constructs()` save, choose, delete | same |
| `duels()` challenge, accept, giveUp; `bonds()` accept, end; `homes().invite` | same |
| `bonds().age`, `aging()` add and year settings, `flags().set`, `standings().add`, `energies().add`, `afflictions()` afflict, cure, `uniques()` claim, release, `powers()` set, apply, undo, `memory().forget`, `bestiary()` mark, reset | trusted: admin command or mod events |
| `rivals()` send, make | same: the rivals switch and the player's refusal |
| `rivals()` end, forget, refuse | trusted |
| `encounters()` start, stop, setPhase | trusted: `encounters` right |

**Gaps needing a code change: none found.** No call was found to skip a group rank, a price set on the thing itself or an
admin's off switch that the player's click meets. No land claim check was found in a command or screen.

**For the lead:** `tribes().befriend(player, camp)` is in the released v0.1.0. Making it require standing in the camp
would change what mods can do, so it is only documented. Suggestion: keep it.
