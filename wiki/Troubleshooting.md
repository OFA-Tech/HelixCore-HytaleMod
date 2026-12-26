# Troubleshooting

HelixCore has not been played in a running game yet, so a problem you meet may be a bug. Please
[report it](https://github.com/OFA-Tech/HelixCore-HytaleMod/issues) with the server log around it.

| What you see | Why, and what to do |
|---|---|
| HelixCore is missing, and the log says `OFATech:ControlCore` does not satisfy `>=0.28.0` | The server's ControlCore is older than 0.28.0. Update ControlCore |
| Pressing an ability key does nothing | The ability keys have no defaults. Bind "Ability slot 1" to "6" in ControlCore's key binds, and put an ability in the slot with `/hx-slot` |
| "On cooldown", or the ability is refused | The slot counts down the cooldown. An ability also needs its energy: `/hx-status` shows yours. A player has an energy only while something gives it |
| A pack's content is missing | The log names each wrong entry with its place, such as `mypack.json: abilities[2]: ...`. The rest of the file still loads. Packs are read only when the server starts |
| An action does nothing | Effect, projectile, particle, sound, model and item ids are the game's own. A wrong one is logged when the action runs |
| An item will not go in an accessory slot | The item must fit that kind of slot: `"slot"` in a pack's `items`, `items.fit(...)` in code, or `/hx-fit` to try one |
| The accessories page does not draw or drag | `/hx-equip <slot> <number>` and `/hx-unequip <slot> <number>` do the same without the page |
| A recoloured eye or skin does not change | The colour id must exist in the game's own colour sets |
| A summon does not fight | Whether it fights depends on its NPC role. HelixCore only puts it on its owner's side and points it at the owner's target |
| An NPC has no powers | Its role must match a creature's `role` exactly, and its abilities should be scripted ones |
| A banned player is told only "refused" | That is how exile works: the reason is not told |

## Checking a new server

The repository's
[`docs/first-run.md`](https://github.com/OFA-Tech/HelixCore-HytaleMod/blob/main/docs/first-run.md) lists what to
try, from the most likely to work to the least, and where to look when a step fails.
