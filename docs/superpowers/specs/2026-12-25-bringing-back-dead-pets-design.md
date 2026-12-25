# Bringing back dead pets

Built. Approved by the owner (2026-12-25): a dead pet can come back, for a cost and after a wait, both set by admins. The open choices were settled by the lead the same day.

## Which creatures

Only adopted creatures can be dead: a death writes `diedAt` on an adopted record and nowhere else.

| Creature | Can it be revived |
|---|---|
| Adopted, owned by a player | Yes |
| Adopted, owned by a group | Yes |
| Adopted, with no owner | By an admin only |
| Named summon | No need: a summon that dies is only away, and calling it brings it back |

## Who, and what it costs

| | Who may | Who pays |
|---|---|---|
| Player's creature | Its owner | The owner |
| Group's creature | A member with `CREATURES` | The member who revives it |
| Any, by an admin | An admin, at once | Nobody, and no wait |

- **Wait:** 10 minutes from `diedAt`, on the clock, so time with the server off counts. Creatures that are already dead count from their recorded death.
- **Cost:** 20 Life Essence (`Ingredient_Life_Essence`, in the 0.8.3 assets). Admins set the item and the amount; an empty item or 0 is free.
- Reviving takes two presses, and the first says the price.
- A refusal says what is missing: the time left, or the items.

## What comes back

The same record: id, name, level, memory, ties, fields, owner or group. `diedAt` is cleared and it gets a new body id. The record (format 4) also counts its revivals. No copy is ever made, and what the body carried or dropped is not given back.

## Limits while one is dead

A dead creature counts against the server limit only, as today. Reviving it takes a place again, so at the owner's 30 or the group's 200 it is refused, before anything is paid. Places for creatures being saved or given at that moment count too.

## The group ends, or changes hands

Nothing new. A dead creature follows the same path as a living one: a new leader takes over the records, and when the group is gone it goes to the last leader, even over their limit. There it can be revived once they are under it. A member who leaves loses the right with `CREATURES`; what they already paid for has happened.

## Paying and returning

Order, holding the record's claim so that no give, release, call or second revival runs between:

1. Check right, wait, limits and that the items are there.
2. Save the record as alive, with the new body id and no body out.
3. Take the items. If they are gone by now, save it as dead again with the old `diedAt`.
4. Remove the old body if it is still loaded, then call it as any creature is called.

| Crash or failure | Result |
|---|---|
| Before step 2 is saved | Dead, nothing taken |
| Step 2 cannot be saved | Refused, nothing taken |
| Between 2 and 3 | Alive, nothing taken: free, once |
| After 3, before Hytale saved the player | Alive, the items are back: free, once |
| Step 4 finds no world | Alive and away; calling it is free |

Every gap favours the player: nothing is ever paid with nothing back, and there is never a second body, because the record names one body and any other one removes itself when it loads. This needs no journal like the contracts' item moves, which must protect both sides. Unlike my first proposal there is no refund, as a paid creature that cannot appear is simply away.

## How long dead records are kept

Until the owner releases them, with no time limit and no automatic dropping. At the server limit adopting is refused, and the refusal says so.

## Drops

A first death drops as normal. A revived creature drops nothing when it dies again, so revive-and-kill cannot farm it. The revival count on the record carries this across a restart, a gift, a group ending, and a release followed by adopting again. **[game]** Not yet seen working in game.

## Screens, command, API

- A Revive button on a dead creature's card (Summons tab, Group tab, and the admin's list), showing the price or the time left.
- `/hx-named-revive <name or start of id>` and `/hx-adopted-revive <name or start of id>` (admin), with their rows in `docs/screens.md` and on the Actions tab.
- `api.individuals().revive(id)`: skips wait and cost, never the limits, like `give` skips the accept. A new change kind, `REVIVED`.
- Other mods can read and change the wait and the cost per creature, or refuse, with their own reason.
- en-US, pt-BR, es-ES.

## Tests

Each crash row above; two members reviving at once take one payment; a give or release during a revival is refused; the limits, the wait across a restart, a group that ends with a dead creature.
