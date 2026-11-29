# First run in a server: what to check, in order

Step 1 was run on 2026-11-29 without a game client: the server boots, all three mods are enabled, and no
HelixCore system, command or key fails to register. Nothing a player does has run yet. This list goes from the code most likely to work to the least, so a
failure early on does not hide behind a later one. Run `./gradlew :demo:runServer`, join as an operator, and note
the first step that does not behave as written, with the server log around it.

| # | Do | Expect | If not, look at |
|---|---|---|---|
| 1 | Start the server | One line per mod; no "HelixCore is off" line | `Main.setup`, ControlCore API version |
| 2 | Join | A page "Choose your race" with Human and Vampire | `HytaleRacePicker`, `RacePicker.ui`, `RaceRow.ui` |
| 3 | Pick Vampire | Chat: "You are now of the race Vampire." | `GeneticsService.pick` |
| 4 | `/hx-status` | Species Vampire, max-health 20, Blood 20/20, looks eyes=Red | commands, `PowerService` |
| 5 | Look at your health bar and eyes | 20 more maximum health; red eyes | `HytaleTraitEffects`, `HytaleAppearance` (the colour id `Red` may not exist) |
| 6 | Look at the bottom right | "Blood 20/20" and six cells reading "Slot 1" to "Slot 6", "Empty" | `HytaleSlotHud`, `SlotHud.ui`, `SlotCell.ui` |
| 7 | `/hx-slot 1 helixdemo:bite`, bind "Ability slot 1", press it | Chat line from Bite; the cell counts down 1 s; Blood stays 20/20 (it is full) | key wiring, `AbilityService.use` |
| 8 | `/hx-grant helixdemo:spark`, slot it, press it | Mana drops by 5 on the game's bar | `HytaleEnergy` |
| 9 | `/hx-wheel` | A page with a ring of categories and a ring of powers | `HytaleWheel`, `Wheel.ui`, `WheelCell.ui` (button positions are the riskiest part) |
| 10 | In the wheel: click Bite; right-click a power, click a slot | Bite is used and the wheel closes; the power lands in the slot | wheel events |
| 11 | Wait for night, or `/hx-gene-express helixdemo:lycanthropy active` | `/hx-status` says Hybrid; you run faster; Howl appears | `HytaleFacts.night`, move speed |
| 12 | Stand in sunlight and take fire damage | More damage than at night | `HytaleFacts.inSunlight`, `HytaleTraitSystems.Taken`, the cause id `fire` |
| 13 | `/hx-grant helixdemo:hook`, slot it, look at a block within 30, press | You are thrown toward it | `HytaleMovement.pull` |
| 14 | Same with `helixdemo:web` (toggle on, move, toggle off) | You swing under the block until you let go | `HytaleMovement` rope; feel is unknown |
| 15 | Same with `helixdemo:flight` | You can fly, faster than creative; no fall damage; a fast landing damages what is near | flight settings, landing |
| 16 | Give yourself `ofatech.helixcore.flight.break`, fly fast into blocks | Blocks break in your way | `breakAhead` (called with no tool and settings 0: unverified) |
| 17 | With a second player: look at them, use `helixdemo:turn` | They become a Vampire; their `/hx-genome` shows it | `lookedAt`, `transmit` |
| 18 | `/hx-trait helixcore:wall-climb 1`, walk into a wall; then `helixcore:dark-vision 1` in a cave, `helixcore:mining-haste 2` on a block, `helixcore:second-chance 1` and a lethal fall | You climb (crouch to go down, stand still to stick); the cave is lit for you only; the block breaks three times faster; you survive at a fifth of your health | `HytaleWallClimb`, `HytaleTraitSystems` |
| 19 | `/hx-grant helixdemo:shockwave`, slot it, press it near a creature | It is hurt and thrown back; you hop; Mana drops by 20 | `HytaleActions` |
| 20 | `/hx-form helixdemo:wolf`, then `/hx-form none`; also `/hx-grant helixdemo:shift` and toggle it | Your body becomes a wolf (if the game has a model `Wolf`), you run faster; `none` or a minute later you are yourself | `HytaleAppearance` (model), `FormService` |
| 21 | Hold any item, `/hx-fit ring`, `/hx-accessories`; drag the item onto the first slot, then drag it back; then double-click it both ways | Two rows of real item slots: accessories above, your items below. The item moves each time and comes back unchanged. If the slots do not draw or drag, `/hx-equip ring 1` and `/hx-unequip ring 1` still work | `HytaleAccessories`, `Accessories.ui` (item grid style and events are unverified), `HytaleItems` |
| 22 | Put a file from `wiki/Data-Packs.md` in the mod's `packs` folder and restart | One log line "Loaded data pack ..."; its content is in `/hx-abilities` and the wheel | `JsonPacks`, `Main.loadPacks` |
| 23 | Kill a creature; `/hx-level`; `/hx-xp 500`; `/hx-attr helixdemo:vitality 3` | 20 experience per kill; levels, a rank letter and attribute points; three points of Vitality give 6 maximum health | `HytaleSummons.Kills`, `LevelService` |
| 24 | `/hx-choose helixdemo:fighter`; `/hx-shop`; `/hx-shop-buy helixdemo:job-change` | You are a Fighter; the shop lists the job change for 100 gold and refuses you (you have none) | `ChoiceService`, `ShopService` |
| 25 | `/hx-quests` right after joining, then after five kills `/hx-quest-claim helixdemo:daily` | "Daily Training" was started for you; claiming it gives 150 experience | routines in `ProgressService` |
| 26 | `/hx-summon-give helixdemo:shadow-wolf`, `/hx-summon helixdemo:shadow-wolf`, hit something, `/hx-summon none` | A creature appears next to you (if the game has an NPC role `Wolf`), does not attack you, and goes for what you hit; then it is gone | `HytaleSummons` (friendliness and targeting are unverified) |
| 27 | With a second player: `/hx-group-create Night`, `/hx-group-invite <them>`, they `/hx-group-accept`; hit each other; `/hx-group` | You are in one party; your hits on each other do nothing; the group gains experience from kills | `GroupService`, `HytaleActors` protection |
| 28 | Put a pack file with a `creatures` entry for an NPC role near you and a scripted ability in its tactics, restart, fight one | It is tougher by its level and uses the ability every so often while fighting; killing it gives `kill-level` experience if rewarded | `HytaleActors` tracker, `CreatureService` |
| 29 | Leave and join again | Species, slots, skills, quests, accessories, level, class and summons are as you left them; no race page | stores, `PlayerJoined` wiring |

Known guesses, cheapest to fix once seen: the HUD position, the wheel's size on small screens, the particle,
colour and damage-cause ids (`Physical`, `fire`), and whether skin fields accept a recolour.
