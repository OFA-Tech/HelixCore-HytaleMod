# First run in a server: what to check, in order

HelixCore ships no content, and the demo that used to stand in for some was removed on 2026-11-29: the races,
powers and quests will come from a separate content mod once the framework is ready. Until then only the empty
framework can be looked at in the game. To see more, drop a [data pack](../wiki/Data-Packs.md) with an ability, a
tree and an energy into `mods/OFATech_HelixCore/packs/`.

The server was started once on 2026-11-29 without a game client: it boots and no HelixCore system, command or key
fails to register. Nothing a player does has run yet. Run `./gradlew runServer`, join as an operator, and note the
first step that does not behave as written, with the server log around it. When the client disconnects, the reason
is in `%APPDATA%\Hytale\UserData\Logs\<date>_client.log`.

| # | Do | Expect | If not, look at |
|---|---|---|---|
| 1 | Start the server | One line per mod; no "HelixCore is off" line | `Main.setup`, ControlCore API version |
| 2 | Join | No page opens (there is no race to pick) and you stay connected | `HytaleSlotHud`, `Grimoire/SlotHud.ui`, `SlotCell.ui`, `Kit.ui`: the HUD is the first custom UI the client loads |
| 3 | Look at the bottom right | Six pixel-art slots, each with a key badge and "Empty" under it | the sprites and their nine-slice borders in `Kit.ui`; the scale `TEXEL` in `tools/gen_ui.py` |
| 4 | `/hx-hub` | A leather book cover with a rail of six tabs and a parchment page; "No species", level 1 | `HytaleHub`, `Grimoire/Hub.ui`, `HubCard.ui`, `HubTab.ui`, `HubBar.ui` |
| 5 | In the hub, click each tab | Each says there is nothing yet (no trees, no quests, an empty shop) | `HubTabs` |
| 6 | `/hx-wheel` | Three ring bands and a panel saying "You have no powers yet." | `HytaleWheel`, `Grimoire/Wheel.ui`, `wheel_rings@2x.png` |
| 7 | `/hx-xp 500` | A card "Level up" at the top of the screen for 5 s; the hub shows the new level | `NoticeService`, `HytaleNotice`, `Notice.ui` |
| 8 | `/hx-group-create Test`, then the hub's Group tab | Your group with you as owner; "Disband" asks for a second press | `GroupService`, `HubTabs.group` |
| 9 | `/hx-accessories` | The accessories page opens (still in the game's default look) | `HytaleAccessories`, `Accessories.ui` |

With a data pack or a content mod loaded, also check: an ability in a slot shows its icon, lights up when ready
and counts its cooldown; the wheel shows it on the outer ring and the panel fills in when you point at it; a skill
tree opens from the hub's Skills tab as a map of nodes with lines between them; a need drains its bar; bad air in
a zone drains the game's own breath bar.

## Riskiest, in order

1. **Sprite scale and nine-slice borders.** One texel is drawn as 3 UI pixels and the files are `@2x`. If frames
   look too thick or thin, change `TEXEL` in `tools/gen_ui.py` and run it again.
2. **An icon inside a button** (`WheelCell.ui`, `TreeNode.ui`): the game's own pages do it with `ItemSlotButton`,
   not with a plain `Button`.
3. **Positions set from the server** (wheel cells, tree nodes and lines, bar widths): the wheel did this before
   the restyle, so the mechanism is the old one, but the numbers are new.
4. **The breathing check on land** (`HytaleTraitSystems.Breathing`): read from the game's code, not seen.
