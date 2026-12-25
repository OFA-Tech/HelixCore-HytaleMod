# First run in a server: what to check, in order

HelixCore ships no content, and the demo that used to stand in for some was removed on 2026-11-29: the races,
powers and quests will come from a separate content mod once the framework is ready. Until then only the empty
framework can be looked at in the game. To see more, drop a [data pack](../wiki/Data-Packs.md) with an ability, a
tree and an energy into `mods/OFATech_HelixCore/packs/`.

The server was last started on 2026-12-24 on Hytale 0.8.3 without a game client: it boots, HelixCore is enabled, and an old group save gets its main groups. The
test pack was last loaded on 2026-11-30, on 0.7.7, with no problems. Nothing a player does has run yet. Run `./gradlew runServer`, join as an operator, and note the
first step that does not behave as written, with the server log around it. When the client disconnects, the reason
is in `%APPDATA%\Hytale\UserData\Logs\<date>_client.log`.

| # | Do | Expect | If not, look at |
|---|---|---|---|
| 1 | Start the server | One line per mod; no "HelixCore is off" line | `Main.setup`, ControlCore API version |
| 2 | Join | No page opens (there is no race to pick) and you stay connected | `HytaleSlotHud`, `Grimoire/SlotHud.ui`, `SlotCell.ui`, `Kit.ui`: the HUD is the first custom UI the client loads |
| 3 | Look at the bottom right | Six pixel-art slots, each with a key badge and "Empty" under it | the sprites and their nine-slice borders in `Kit.ui`; the scale `TEXEL` in `tools/gen_ui.py` |
| 4 | Alt+H (Alt + Ability 4), then close it and press Alt+H again | Each press opens the hub: a leather book cover with a rail of six tabs and a parchment page; "No species", level 1 | `HytaleHub`, `Grimoire/Hub.ui`, `HubCard.ui`, `HubTab.ui`, `HubBar.ui` |
| 5 | In the hub, click each tab | Each says there is nothing yet (no trees, no quests, an empty shop) | `HubTabs` |
| 6 | The hub's "Skill wheel" button | Three ring bands and a panel saying "You have no powers yet." | `HytaleWheel`, `Grimoire/Wheel.ui`, `wheel_rings@2x.png` |
| 7 | Actions > Xp > "Xp", type 500, Run | A card "Level up" at the top of the screen for 5 s; the hub shows the new level | `NoticeService`, `HytaleNotice`, `Notice.ui` |
| 8 | Actions > Group > "Group create", type Test, Run; then the Group tab | A card for the group marked "Main group, selected", you as owner; "Disband" asks for a second press | `GroupService`, `HubTabs.group` |
| 9 | The hub's "Accessories" button | The accessories page opens (still in the game's default look) | `HytaleAccessories`, `Accessories.ui` |

With a data pack or a content mod loaded, also check: an ability in a slot shows its icon, lights up when ready
and counts its cooldown; the wheel shows it on the outer ring and the panel fills in when you point at it; a skill
tree opens from the hub's Skills tab as a map of nodes with lines between them; a need drains its bar; bad air in
a zone drains the game's own breath bar.

## Groups: a short list for the owner

Needs no data pack. From "The other player founds a group" on, a second player is needed. War needs a group type from a pack or mod that allows it; a party cannot go to war.

| Try | Expect |
|---|---|
| Alt+H | The hub opens, and you do not crouch |
| ControlCore's Keymaps tab: give the hub another key | The new key opens it, Alt+H no longer does |
| Actions > Group > "Group create", type Test, Run; then the Group tab | One card "Main group, selected" |
| Actions > Group > "Group", Run; then "Select" and "Make main" on the Group tab | Each answers with the group's name |
| "Leave" on the Group tab, twice | It names the group you left, and the tab shows "No group" |
| ControlCore's settings, HelixCore, Groups | "Groups per player" 5, "Bonus from other groups (%)" 0, "Groups per player: Party" 1; a change is still there after a restart |
| Set "Groups per player: Party" to 2 and found a second party | Two cards. "Select" on the second, then "Make main"; making the first main again is refused until the next day |
| The other player founds a group and invites you | An invitation card with "Accept" |
| Actions > Group > "Group ally", pick the player, Run; then the other player does the same | Both answers name both groups, and you cannot hurt each other |
| The same, with the other player's group typed under "Group" | The offer goes to the group named, not to their main one |
| Actions > Group > "Group partner", accepted from the other player's Group tab | Both get a toast; each tab shows a "Partner" card and two cards to share something |
| Both press "Share" on "Show ... who is online" | "Online at your partners" lists the other player |
| "End" on the partner's card | It asks for a second press, then the card is gone for both |
| Actions > Group > "Group war" in a world with PvP off, then Run again within 30 seconds | The first answer says what it costs and that PvP is off; the second declares it, and both get a toast |
| Set the warning to 0 hours before declaring, turn PvP on, and share a party | You can hurt each other, also with arrows, area damage and summons; Actions > Group > "Group why" says it is the war |
| Leave and join the server during the war | A toast names the enemy |
| As an admin, "End" on the war's card on the All groups tab | The war is listed with its number, then over for both |
| Actions > Contract > "Contract peace" (player, 1 day), then both look at the Group tab and press "Sign" twice | The other player gets a toast; the first use shows the terms and the two ways around them, the second signs; the tab shows the contract |
| Actions > Group > "Group war" once, with that contract signed | It names the contract the war would break. Do not repeat it |
| With contract items on, in a test world: Actions > Contract > "Contract delivery" (player, goods `<item>:5`, payment `<item>:1`, 1 day, deposit `<item>:1`), then hand in, sign and deliver on the Group tab | Each hand-in takes only what is owed; at the end both press "Collect" on the Group tab |
| As an admin: the hub's "All groups" tab, with "Cancel" on a contract card | The tab lists groups, wars and open contracts, and is missing for a player without the permission; ending a contract tells both groups; there are no unfinished moves |

## Riskiest, in order

1. **Sprite scale and nine-slice borders.** One texel is drawn as 3 UI pixels and the files are `@2x`. If frames
   look too thick or thin, change `TEXEL` in `tools/gen_ui.py` and run it again.
2. **An icon inside a button** (`WheelCell.ui`, `TreeNode.ui`): the game's own pages do it with `ItemSlotButton`,
   not with a plain `Button`.
3. **Positions set from the server** (wheel cells, tree nodes and lines, bar widths): the wheel did this before
   the restyle, so the mechanism is the old one, but the numbers are new.
4. **The breathing check on land** (`HytaleTraitSystems.Breathing`): read from the game's code, not seen.

## A pack that exercises everything

`packs/helix-test.json` in this repository is one race, **Tester**, that carries every system: press, toggle,
charged and moded abilities, a combo, marks and a parry, telekinesis and constructs, a suit form, two skill trees
(karma forks, ranks, a gate, a priced node, a hidden node, a node off the edge of the window), a quest, a need,
breathing, a sunlight weakness, a venom, a rage meter, an evolving blade and two training drills. Copy it to
`mods/OFATech_HelixCore/packs/` before starting the server (with `./gradlew runServer` that folder is
`src/main/resources/packs/`, which git ignores and the jar leaves out), then pick Tester with Actions > Race > "Race pick".

The admin actions on the hub's Actions tab reach the states play would take a while to earn:
Standing (test:karma, 60), Energy (test:coin, 500), Reveal (test:path, secret), Weapon xp (test:blade, 200),
Afflict (test:venom), Refresh and Theme (bloodmoon).

## Before you join: the boot check

`bash tools/boot_check.sh` starts the dev server for 90 seconds without a game client, with the test pack loaded,
and says whether the server booted, HelixCore was enabled and the pack loaded with no problems. Unit tests never
run `Main.setup`, so run this after any change to how things are wired there. The full log is
`build/boot-check.log`.

## One thing to look for: does the game report a button being let go?

Held abilities (hold to charge, let go to fire) need the server to hear a key or button being released. The
protocol has it for the mouse (`MouseInteraction` carries `Pressed` and `Released`), and ControlCore's input
probe prints every such packet. With the probe on, click and hold the left and right mouse buttons in normal
play and let go: if lines `Mouse Left Released` and `Mouse Right Released` appear, held abilities can be built
for mouse-bound slots. Nothing reports a keyboard key being let go.

The probe also prints a line when an interaction changes state, such as `Interaction Ability1 chain 12:
NotFinished -> Finished`. Press and hold an ability key (Q, E, R, F) on an item that has an ability, let go, and
note whether that line appears on letting go: if it does, held abilities are possible for those keys too.

## Homes, with the test pack

Any bed makes a home. Build a small closed room with a door and a torch, place a bed in it, and expect "This
house is your home: 1 room(s), 1 bed(s)". Use a bed in a room with a hole in it and expect to be told it is
open somewhere. Then:

- build a second closed room behind a door of the first, use the bed, and expect 2 rooms;
- put a second bed anywhere in the house, use it, and expect 2 beds and an Elder moving in;
- note whether one bed is counted as one: a bed that takes two blocks may count as two.

The Tester race needs an invitation: have a second player make a home, walk in, and expect to be put back
outside until they invite you with Actions > Home > "Home invite".

## A rite, with the test pack

Place a torch, stand three more torches two blocks from it, carry a fibre, and use the middle torch. Expect
"You work Torch Ring" and 100 coin. With a torch missing, expect to be told how many more it needs.

## What was added after the first version of this page

All with the test pack, as the Tester race. Each line is one thing to try and what should happen. None of it
has been seen in the game, so "nothing happens" is a useful answer too: say which line.

| Try | Expect |
|---|---|
| Actions > Date, Run | "Year 1, day N, bright" or "dim"; the season changes every two game days |
| Use **Strike** many times | Sooner or later "You discovered Ember" or "Frost", and it is in the wheel |
| Use **Ember** | The camera shakes |
| Use **Meteor**, stand still two seconds | An orbit shot of the camera, then damage around you |
| Use **Meteor**, get hit within two seconds | "Cast broken" and no damage |
| **Brand** a creature, then **Chill** it | It takes 8 damage at once and you gain 5 coin |
| Use **Hex** on a creature, walk away, use **Hex** again while looking at nothing | The first creature still takes 2 damage |
| Use **Cleanse**, then let a creature hit you | It takes half of its own hit |
| Look at another player who used an ability, use **Mimic** | "Copied": their ability is in your wheel for 30 s |
| Hold a crude sword, use **Hone** three times with coin | "now level 1", 2, 3, then "as good as it gets"; you hit harder each level |
| Actions > Spell > "Spell parts", Run | Lists Ember, Bolt and Burst |
| Actions > Spell > "Spell" (test:ember-element, test:burst-shape, 3), then use **My Spell** | 12 focus spent, 9 damage around you |
| Actions > Info, pick a player, Run | Their species, level and group |
| Craft anything, pick an item up | No error in the server log (these fire signals quests can count) |
| Enter the **Suit** form, change a slot, leave it, enter it again | Your own slots come back on leaving, the form's on entering |
| Log out while silenced by another player's move, log in | Still silenced until its time is up |
