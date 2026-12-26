# In-game checks

What HelixCore assumes about Hytale 0.8.3 and nobody has seen in a running game. It is for the one big test after all four mods are built. Until a line is checked, treat it as not working.

The steps for groups are in [first-run.md](first-run.md), under "Groups: a short list for the owner".

All of this is built and none of it has been seen in a game.

## First: what could lose items, creatures or saves (22)

| Assumed | How to check | If it is wrong |
|---|---|---|
| Changes to groups are written off the game's threads and survive a normal stop | Disband a group, stop the server at once, start it | The writer is not flushed before ControlCore closes its saves |
| Hytale's answer to a player save means the player's file has the bag as it was at the call, so an item is never lost or doubled when the server dies | Needs contracts with items, in a test world with `helixcore:contract-items` on. End the server process (do not stop it) right after a hand-in, start again and count the items in the bag and the contract. The same right after a collection | Leave `helixcore:contract-items` off, which is the default. `HytaleItemMoves` is the only class that moves these items |
| The number of the last item move is saved with the player and comes back with them | After a hand-in, look for `HelixCore_ItemMoves` in the player's file, restart, join, and hand in again: the number rises | The same: the setting stays off. Without the number, an admin cannot be told what the player's file says |
| Only the very stack that was looked at leaves the hand, and a stack comes back only if all of it fits | With `helixcore:contract-items` on: change the held stack while handing in (nothing moves); collect with a full bag (nothing arrives); hold an editor tool (nothing held) | Leave the setting off. `HytaleItemMoves.take`, `give` and `hand` |
| A damaged line in the constructs file is skipped, and the other blocks are still removed | Stop the server while a construct stands, damage one entry, start again | `JsonConstructStore`, which has unit tests, or how `HytaleConstructs` uses it |
| Files and player values from before save versions load unchanged, with a copy kept | Start with a copy of an old data folder and compare what players have | The upgrade steps in `SavedJson` and the stores |
| A kept form is there again after leaving the server and after a restart, with its body, powers and slots, once; its condition is asked in the right world | A pack form with "keepOnLogout": "night"; enter it, leave, join at night and by day; restart the server while in it | The PlayerEnteredWorld and PlayerLeft handlers for forms in `Main`. If a server stop fires no `PlayerLeft`, the form has the time of the last minute |
| A creature keeps its level after unloading, a restart and a role change | Note the `kill-level` or the health of a creature with a wide level range, leave until it unloads, restart, come back | `HytaleCreatureMemory`: keep it in a file by creature id. The text itself has unit tests |
| A component HelixCore registers is saved with the creature | Hit a creature, leave until it unloads, restart, come back | Keep memory in a file by creature id, inside `HytaleCreatureMemory` |
| Marking a creature as changed is enough for Hytale to write its memory to disk | The same check as the first of these rows, but restart without walking away | `markDirty` in `HytaleCreatureMemory` |
| Forgetting a player's creature memories also reaches a creature that was not loaded | Anger a creature, leave until it unloads, on the hub's Actions tab open Creature, choose "Creatures forget", pick the player and Run; come back: it is not hostile | `CreatureMemoryService.appeared` drops the rows; check that the save after it reaches disk |
| A creature that became a rival is taken out of the world a moment after its player's death, once the rival is saved | The same check: the creature is gone, drops nothing, and the log has no error | `HytaleRivals.takeOut` |
| A rival's body can be given its entity id before it is spawned | Let a rival arrive; it stays, and does not vanish at once | `HytaleRivals.appear`: spawn it, save its id, and remove it if the save fails |
| A killing blow can be turned away just before the damage is done, and is worked out as Hytale rounds it | Beat a rival with escapes left: it vanishes, drops nothing and gives no kill reward | `HytaleRivals.Blows`: let it die without drops and count the death as the escape |
| A rival beaten for good dies like any creature | Beat it a third time: it falls, drops its loot, and you are paid once | `HytaleRivals.Blows`: keep the mark on the body until it is gone |
| A body left from an earlier visit is taken out when it loads | Stop the server while a rival is out, start it again and go back there | `HytaleRivals.Tracker` |
| Taking the item inside the use event leaves no ghost item and no error | Give one of a stack and the last one, then check the bag and the log | `HytaleNpcs.Held.take`: take on the next tick, and count the gift only then |
| A named summon left far behind never gets a second body | Call one, walk until its chunk unloads, call it again, walk back | `Bodies` |
| Releasing a summon that is far away removes its body later | Call one, walk away, release it, walk back | the load check in `HytaleSummons` |
| A restart with a named summon out leaves no body behind | Stop the server with one out, start it, go there | the load check in `HytaleSummons` |
| A summon in a world that closes is not lost | Call a summon in an instance or a second world, close that world, then call it again elsewhere; one body comes | `Bodies` and the world-removed handler in `Main` |
| A fight that unloads restarts with one boss, not two | Leave in mid-fight until it unloads, then return | Remove the encounter's creatures when it loads |
| An adopted creature keeps one body across restart, unload and world change | Adopt, walk away, restart, come back; send it away and call it | `HytaleAdopted` and its load check |

## One person, in one go (47)

| Assumed | How to check | If it is wrong |
|---|---|---|
| The Actions tab opens from the hub and no command has to be typed: topics, a command, Pick or a typed value, Run | Open the hub with Alt+H, press Actions, open Grant, pick an ability and Run; then use it from the Skill wheel | `CommandScreen` and the picks in `Main` |
| The tab list scrolls when an admin has more tabs than fit, in all three looks | As an admin, scroll the rail to Actions and press it; change the look and do it again | `#Tabs` in each `Hub.ui` |
| A command that asks twice is confirmed by pressing Run again, and a long answer shows on cards | Actions > Faction > "Faction accept" with an offer open; then Actions > Contract > "Contracts all" with several contracts | `CommandScreen` |
| An admin releases an absent player's creature | Two accounts: one names a summon and leaves; the other opens the admin names tab, finds the card with the absent player's name and presses Release twice | The owner's name is shown, not 'Offline member'; after rejoining the owner has the summon without the name |
| An admin clears a choice | Choose a class, then as admin run "Choice clear" on the Actions tab twice | The second press says it is cleared, the class is gone from the Character tab and its powers stop |
| A permanent action asks twice | On the Actions tab run "Group kick" and "Respec" once, wait, run again | The first press says what would happen and nothing changes; the second within 30 seconds does it; the hub's Bonds tab asks twice before ending a bond |
| The race picker draws colour swatches | Use a pack with a race that lets eye, hair and skin colour be chosen; open the picker in each of the three looks | A square of the right colour sits beside each choice; choices without a colour have none |
| A command that opens a page works from the Actions tab | Run "Race pick" on a character without DNA, then "Read" at a book | `HytaleHub.Page.later` |
| A player without the admin right sees no admin command | Open Actions with a second account | `CommandScreen.may` |
| Alt + Ability 4 (Alt+H) opens the hub | Press it on a fresh profile | Change the default key where the hub's key action is registered |
| The main world can be asked for its day every second, also while nobody is in it, and the calendar follows it | With a calendar in a pack, run Actions > Date in the main world and in another world: the same date. Change the time in the other world: the date stays | `HytaleFacts.mainDay` |
| A gene's `model` look changes a player's body on the night of a full moon and gives it back at sunrise | Load a pack with the two triggers shown in the wiki page Needs, under Cycles, and set the night and the moon | `HytaleAppearance`; use a form instead |
| The war text and Actions > Group > "Group why" read PvP from the world the player is in | Use both in a world with PvP on and one with it off | `HytalePlayers.pvp`; without an answer it says nothing about PvP |
| An NPC with a grudge attacks because its attitude is hostile | Hit a neutral creature, wait for calm, go back | Also set the creature's target, as summons do |
| A grudge beats spawn lineage, reputation and species, not a scripted attitude | Hurt a creature of a friendly faction until it is hostile; then one whose role scripts its attitude | `HytaleCreatureMemory.ATTITUDE_PRIORITY` |
| Our answer comes before reputation and species rules | Use a creature that is friendly by species | Change the priority number |
| Hytale knows the `HelixReward` action before it reads encounter files | Start the server with an encounter that uses it and look for an unknown action in the log | The Hytale plugins named in `manifest_dependencies`, or listen for a world event signal in `HytaleEncounters` |
| Everything an encounter spawns shares its spawn lineage, also after a role change | Fight only creatures it spawned, in each phase, and see that you are paid | Mark the creatures when they spawn, in `HytaleEncounters` |
| An arrow or a spell names the player who shot it as its source | Fight an encounter only from afar and see that you are paid | `HytaleEncounters.Fights`: read the shooter from the projectile |
| A creature's killing blow on a player names the creature as its source, also with an arrow or a spell | Switch rivals on, use a kind with chance 1, and die to it at level 5 or higher, once in melee and once from afar | `HytaleRivals.Deaths`: read the shooter from the projectile |
| Bosses are named in an installed encounter's file, or have "boss" in their role's name or folder; tamed animals have "tamed" there. Hytale has no mark for either | Compare the list of roles with the bosses and tamed animals in the game | `Killer.of`: add the missing names, or let a pack mark a role |
| A dungeon world has an instance configuration, so no rival is made there | Die in a dungeon to a kind with chance 1 | `HytaleRivals.killer`: go by the world's name |
| A rival finds a place 24 to 40 blocks away, shows its name and walks to its player | Let one arrive in open land, in a cave and in a town | `HytaleRivals.appear`: 12 to 16 blocks |
| The Rivals tab, the All rivals tab and the four rival commands work | With rivals on, open both tabs, send a rival, switch "Rivals may hunt me" off while it is out, and end it | `HubTabs.rivals`, `RivalCommands` |
| A scar shows as another entry of one of the model's random attachment sets | Give a kind a scar with a `slot` and `attachment` its model has, let the rival escape from that damage and return | `HytaleRivals.scarred`: leave the look alone, the title still tells |
| The use key shows a prompt on an NPC whose role has no interaction of its own, and sends the use | Load a pack with an `npcs` entry for such a role and look at one; also read the hint shown | `HytaleNpcs.prompt`: the addon ships a role file with an `InteractionInstruction` |
| The Summons tab's text field sends what was typed with the button beside it | Name and rename a summon from the hub, in all three looks | `HytaleHub.draw` and `HubCard.ui`: the `@Text` binding |
| The answer to a slow press lands on the page, or in chat once the page is closed or replaced, without a client error | Call a named summon and close the hub at once; do it again and open the wheel at once | `HytaleHub.Page.later` |
| A command answered from another thread reaches the player | Run each command of Actions > Named | `HxCommand.on` |
| A name with spaces typed on a screen is kept whole | Name a summon "Old Rex" in the Summons tab's field, then press Call | `HubTabs.summons` and the text binding |
| An owner who changes worlds with a summon out keeps one body at most | Call one, teleport to another world, call it again, go back | `Bodies` |
| A boss keeps its health when its role changes | Watch the boss bar at a phase change | Copy the health part across in `HytaleEncounters` |
| The boss bar shows and goes away | Fight, leave the area, come back, win | Hytale's own part; correct the sample file |
| An encounter HelixCore starts is built like one from `/encounter add` | Start `HelixCore_Sample_Skeleton` from the hub's Encounters tab and see a skeleton come | `HytaleEncounters.start`: compare its parts with Hytale's `EncounterCommand` |
| An encounter in another world can be stopped without a pause | From the hub in one world, stop an encounter that runs in another; the answer comes in chat | `HytaleEncounters.ask` |
| Stopping removes the encounter and what it spawned | Stop the sample in each phase and see the skeleton go | `HytaleEncounters.stop` and `removeSpawned` |
| The sample's file loads, changes phase at 20% health and pays once at the end | Look for errors about it in the log at start, then fight it to the end | `HelixCore_Sample_Skeleton.json`: compare it with Hytale's `Encounter_Skeleton_Elite` |
| The accessories page says how many items wait, and the line fits | Move an item out with a full inventory so that it is kept, then open the page | Shorten the line, or give it its own label |
| A late answer arrives once | Press Call in the hub, then close it, open accessories, or change world at once | Look at what `onDismiss` saw |
| Adopt finds the creature you look at, and the tab lists the ones around you | On the All groups tab press Look around next to one boar, then with several near, and press Adopt twice | `HytaleAdopted.lookedAt` and `near` |
| The role's translated name is shown | Adopt one with the game in Portuguese | Compare the key `server.npcRoles.<role>.name` with the game's files |
| An adopted creature's death is recorded | Kill one, then look at the creature cards on the All groups tab | the death system in `HytaleAdopted` |
| A revived creature drops nothing when it dies, also after a restart and after a release | Adopt one, kill it (it drops as usual), revive it, kill it again; repeat after a restart and after releasing it | the death system in `HytaleAdopted`, and `Barren` on the body mark |
| Reviving takes the Life Essence from the bag and hotbar, and the creature appears beside you | Carry 20, revive from the Summons tab, count what is left | `HytaleItems.takeAll` |
| The search card on the admin tab works and fits | Name a summon, type part of the name, press Search | Give the search its own layout |
| Ties are lines on a creature's card, and the card says when creatures are not being saved | Have a mod tie two creatures; then make the save folder read-only | `HubTabs.creatureCards` and `unsavedCreatures` |
| A creature that hurts a player, that a player uses, or that a player gets the kill on is noted in the bestiary | Let a wolf hit you, use a sheep, kill a cow. Then on the Actions tab run Bestiary reset for yourself, all, twice: it says 3 | `HytaleNpcs.hurting`, or the `use:` and kill hooks in `Main`. A use of some creatures may not be reported by the game |
| A kill by your summon or your arrow counts as yours for the bestiary | Kill one with each and reset as above | The kill credit in `HytaleSummons.Kills`, which quests use too |
| The construct node gates building, the flight break node lets a flight break blocks, and the encounters and rivals nodes show their tabs | With each node off and then on: use a construct ability, fly fast into a wall with a flight that breaks blocks, open the hub | `Main`, which names the node each of these asks for, and `HytaleMovement` for the flight |
| Each movement word in a pack condition matches what the player is doing | A pack with one reaction per word (sneaking, sprinting, swimming, flying, gliding, climbing, sliding, falling, sleeping, sitting, riding, rolling, airborne); do each | `HytaleFacts.moving`, which reads the game's movement states |
| The game's breathing check takes our answer: gills breathe under water, and air that does not fit drains the breath bar | Stand under water with water breathing, then in a zone whose air does not fit | `HytaleTraitSystems.Breathing` |
| Telekinesis lifts a creature, holds it in front and throws it | A pack or addon with a grab and a hurl ability; switch on looking at a creature, look around, switch off | `HytaleMovement.grab` and `hurl` |
| A theme another mod chooses is used from the next redraw | With an addon that calls `theme`, open the hub | `Main`, the one line behind `HelixCoreApi.theme` |
| A construct fills only air, goes when its time ends, and also goes after its chunk was unloaded or the server restarted | Build a wall against a block, walk far away past the time and come back; build another and restart the server | `HytaleConstructs`, the world calls behind the `Constructs` ledger |

## Needs a restart or a wait (6)

| Assumed | How to check | If it is wrong |
|---|---|---|
| A creature keeps its id after unloading and after a role change | Compare the id before and after | Store our own id in the same component |
| HelixCore loads after Hytale's NPC plugin, so its attitude rules can be added | Start the server and look for an error naming `Attitudes` | The Hytale plugins named in `manifest_dependencies` in `gradle.properties` |
| A creature's hit on a player names the creature as its source, so the grudge notice shows | Hurt a creature that remembers until it is hostile, wait an hour, let it hit you: "This ... remembers you." again | `HytaleActors.Hits`: read the shooter from a projectile's source too |
| Encounter files are readable once Hytale says all NPCs are loaded, so the roles they name count as bosses | Die to a role an encounter names, with chance 1: no rival, and no "Could not read which creatures" in the log | `HytaleEncounters.readCast`: read them when the first world starts |
| Roles that look like bosses or tamed animals are known once Hytale says all NPCs are loaded | Name a role with "boss" in its folder as a rival kind: one warning in the log at start | `HytaleRivals.risky`: go by the role's name only |
| Hytale calls our `start()` after every mod's `setup()`, so the kinds of addons are known then | Start with a pack that uses a kind of an installed mod and one of a missing mod: the log names only the missing one | `Main.start`: check when the first world starts |

## Needs a second player (28)

| Assumed | How to check | If it is wrong |
|---|---|---|
| Another player hurts your summon or adopted creature only with PvP on and the group rules allowing it | With a second player and PvP off: hit, shoot and use an area attack on the creature, then let their summon attack it: no health is lost, and nothing else reacts to the amount. Turn PvP on: a stranger hurts it, a groupmate without friendly fire does not. Your own hits are as before in both | `HytaleActors.Protection`: the victim is a creature there; check that its reference and id are found |
| A summon does no harm to a groupmate or an ally, and is not pointed at them | In a group without friendly fire, with a second player: call a summon, hit the groupmate, and let them hit you. The same with an ally. The summon does not turn on them; make it hit them anyway: no health is lost, shared pain and thorns give nothing | `CreatureHarm`, `HytaleActors.Protection` and `HytaleSummons.Assist` |
| The role reads the target a summon is pointed at from its `LockedTarget` slot | Hit a creature: your summon goes for it; with passive on it does not | `HytaleSummons.TARGET_SLOT`, or the slot name the role uses |
| A summon hurts an enemy at war as before | Declare war, wait for the warning to end, hit the enemy: the summon attacks and does damage | The same classes |
| An adopted creature does no harm to a groupmate or an ally, and does to an enemy at war | Adopt a hostile creature for one player and let it attack each of the three; then give it to the group and repeat | `SummonService.findByBody` may not know the body, or the attacker on the damage is not the creature |
| The hit is taken away before anything uses its amount | With a groupmate who has thorns, let your summon hit them: your summon loses nothing, and no duel or second chance is used up | The dependencies of `Protection`: after the gather group, before the filter group |
| A summon cannot finish off a duellist | Duel a second player and let only your summon hit them until they are nearly down: they keep one health and you win | `HytaleTraitSystems.duel` must ask for the creature's owner |
| A summon's kill breaks non-aggression for its owner | Sign non-aggression between two groups, let your summon kill the other player; in another contract let their summon hit you first, then kill them: it holds | `HytaleSummons.Kills.byCreature` and the hit's owner in `HytaleTraitSystems` |
| A creature's arrow counts as its owner's | With a summon or adopted creature that shoots, let it shoot a groupmate, then an enemy at war: no harm to the groupmate, harm to the enemy, and a death by it names the creature | The source of the damage is the projectile or not the creature: read the shooter from it in `HytaleActors.Protection` and `HytaleSummons.Kills` |
| A creature's area damage counts as its owner's | The same with a creature whose attack hits an area | The source of area damage is not the creature: read it in the same places |
| A creature remembers the owner of a summon or adopted creature that hurt it | With a creature that has memory, hurt it only with your summon, then look at what it remembers and how it treats you. Repeat with an adopted creature | `HytaleActors.Hits`, or the owner is not found for the body |
| A rival counts and pays the owner of a summon once | A second player fights your rival only through a summon until it is beaten for good; then another run where they hit it themselves too. They are paid once each time, and not for a group creature | `HytaleRivals.Blows` |
| An encounter counts an owner who fights only through a summon | Start the sample encounter, let only your summon hit the boss while you stand within 40 blocks: you are paid once. Again from beyond 40 blocks: you are not | `HytaleEncounters.Fights` and `around`; the sensor may not hold the owner yet at the first hit |
| Guard, bane and weakness judge a summon's hit with its owner's values | Hit a player who holds a guard with your summon, with and without pierce on you; then with a bane on you against their kind. A wild creature behaves as before | `HytaleTraitSystems.Dealt` and `HitTraits` |
| The Group tab, the group commands and the settings page work for real players | Follow the list in first-run.md | Depends on what fails |
| Creatures of a scaled encounter grow with its players, keep that after a reload or a copy of the creature (a role change), and have full health when they appear | An `encounterScales` entry with max health; start the encounter with two players; leave the area and return | `HytaleEncounters.grow`. The count comes from Hytale's encounter members, which only some encounter files keep: if it stays 0, count the run's fighters or the players nearby. If health is not full, fill it after adding the trait |
| Group rank permissions apply to commands and the tab alike | As a member without the rank, try to invite and to kick | The shared permission check in `GroupService` |
| A message sent the moment a player joins the server reaches them | Be kicked from your main group during a war while offline, then join: a toast and a chat line say why you have no main group | Send it when they enter a world instead; the Group tab shows the same text either way |
| Relationship and war commands, cards and toasts work for two real players | Follow the list in first-run.md | `DiplomacyCommands`, `HubTabs` and `RelationNews`, which have unit tests, or their wiring in `Main` |
| A player floating in space who can fly is not treated as stranded, and a group member gets their emergency call | Float with a flight power, then without one; send a call while a group member is online | `FlightPowers` and `GroupService.companions`, which have unit tests, or the wiring in `Main` |
| War allows harm inside a shared party, also from arrows, area damage and summoned creatures, and only where PvP is on | Fight during a war while sharing a party | `CreatureHarm` and `HytaleActors.Protection` |
| Hits and kills between players name the player who did them, also with arrows, and a hit is known before the kill it causes | Sign non-aggression between two groups. Let one shoot the other dead: it is broken. In another contract, let the victim strike first: it holds | `ContractService` and `Fights`, which have unit tests, or `CreatureDeeds`, which has tests, and its wiring in `Main`. For arrows, read the shooter from the projectile |
| Contract commands, cards and toasts work for two real players, and three `--` options can be used in one command | Follow the list in first-run.md | `ContractCommands`, `HubTabs` and `ContractNews`, which have unit tests, or their wiring in `Main` and `HxCommand` |
| Healing a fighter with a HelixCore ability gets the healer paid | Heal someone who fought, without hitting anything | The heal action in `HytaleActions` |
| Everything an encounter spawns, and every summon, has a spawn lineage, so it never becomes a rival | Die to an encounter's creature and to another player's summon, with chance 1 | `HytaleRivals.killer`: ask `HytaleEncounters` and `HytaleSummons` instead |
| A rival leaves other players alone until they hurt it | Stand near another player's rival, then hit it | `HytaleRivals.Attitudes`: answer neutral instead of ignore |
| Giving works between two players, and the offer is told | On the Summons tab type the other player, press Choose, then Give twice; the other presses Accept there | `HubTabs.giving` and the offer notice in `Main` |
| The Group tab's creature cards fit and act | A leader and a member without `CREATURES` open the tab with several creatures | `HubTabs.groupCreatures` |
| A given creature that is out follows its new owner | Give one during a call and during a change of world | `HytaleAdopted` |
| A breaking flight breaks nothing inside another player's claim or at a protected spawn | No shipped power breaks blocks: use a small mod whose flight breaks blocks, and give the flier ofatech.helixcore.flight.break without admin rights. Fly fast into a wall in another player's claim, then into one at the protected spawn, then into one in open land: only the last breaks | HytaleMovement: ask ControlCore's block-change and claims services before performBlockBreak |
| A tribe camp reads blocks only where the land is already loaded, and can still read a whole tree | Stand by a camp, then walk far away. Look at which trees it cuts near you and far off, and at tall trees whose crown reaches empty air high up: they are cut too, and nothing new loads because of the camp | By source, Hytale 0.8.3 keeps an unloaded section of a loaded column in ChunkColumn and HytaleBlocks reads it there; a section it cannot find stays wait. If tall trees are never readable, find where those sections are |
| A trunk or leaf a player placed by hand keeps its tree standing | Place one trunk block on a grown tree, and one leaf on another, near a camp: the camp cuts neither tree | Record where players place blocks and pass it to the tree check |
| The tree check takes under 1 ms per step on real land (tribe camps) | Time TreeScan steps of 512 reads on a real world with trees near 2000 blocks, claims on: report the slowest step and the total | Lower the reads per step |
| Only newly generated land starts tribe camps, in the worlds the setting allows | Explore new land in the main world, then walk land explored before the update, and an instance world: camps appear only in the first | Check ChunkPreLoadProcessEvent.isNewlyGenerated and the world name in HytaleLand.generated |
| The founding survey sees real land right (tribe camps) | Look at where camps were founded: flat soil, no water on the hut plots, trees in reach, none within 64 blocks of spawn. Plots by a lake or under tall grass are judged right | HytaleLand.top starts from HeightmapColumn and HytaleBlocks reads water from FluidSection; check which block the heightmap gives over water and plants |
| The founding survey takes under 1 ms per step on real land (tribe camps) | Time Surveyor.survey with claims and homes on, over woods: report the slowest step and the total. A claim or home question counts as one read, though it looks up 9 chunks and every home | Give a question more weight than a read, or lower the reads per step |
| A camp member never becomes a rival, also while its record cannot be read | Let a member kill a player; then damage its record file, restart and let it kill again | A rival is made of a member: check the body's Member mark in HytaleRivals.killer |
| Warriors answer attackers | Hit a worker with a creature, then yourself; watch the warrior | The warrior ignores the marked target (role `Trork_Unarmed` may not read `LockedTarget`, or has nothing to hit with) |
| Members stay near the centre | Lead a member 40 and 200 blocks away and let go | It does not walk back (the game's leash, 30 soft and 160 hard, moved to the camp centre) |
| Defending gives merit once | Let a creature attack the camp; watch merit on the Home card or All groups tab | No merit, or more than 1 per member per creature (damage inspect group) |
| A camp member has one body and keeps it | Restart, unload and reload the camp's land, delete the camp while its land is unloaded, then go there: one body per member, stable after restart; the deleted camp's bodies vanish with no death and no drops | The Member mark is put in spawnEntity's holder in HytaleAdopted.stand; check it is saved with the chunk, and that the body stands on the ground and does not despawn |
| The camps' pass runs once a tick on each world | Play with a camp on loaded land: it cuts, builds and keeps its members; an admin stop halts it; the log shows no tribe error | HytaleCamps.pass is a TickingSystem that queues the pass with world.execute; check it ticks, also in a world with no player |
| A player's placements near a camp are written down | Place a plank on a hut plot and a sapling near a camp: the camp never clears or fells them. Cancel a placement with a claim: nothing breaks | HytaleCamps.placed reads PlaceBlockEvent's item block key and target block; check both name the block that appears |
| A camp builds the Trork tent's own blocks on the ground | Watch a hut being built: it stands on the ground, neither sunk nor floating, turned blocks face right, beds, benches and crates are whole, no earth or rock is added | HytaleCamps.hut reads Trork_Tent_001 by PrefabStore: the anchor layer is the ground, filler cells are left out. 144 blocks in the 0.8.3 file |
| Camp screens: the Home card and the rank field | Stand in a camp and open Home: the card names the camp, its members, store and huts; 20 blocks away it is gone. On All groups, type a rank on a member card and press Set rank | Camp state shows at once; the Home card is asked on a thread that can read the player's position |

## Needs another mod or pack (13)

| Assumed | How to check | If it is wrong |
|---|---|---|
| An addon's trait effect runs when the trait changes, and again after the player changes worlds, dies or rejoins | A small test mod whose effect sends a chat line; set a trait with Actions > Trait, change worlds, die, leave and join | `HytaleActors.inWorld`, and the call to `powers.reapply` in `Main`. We apply again on entering a world; if coming back after death does not count as that, also call `powers.reapply` on `RespawnEvent` |
| Encounter files know `HelixBeaten` and `HelixPhase`, and `setPhase` changes the state of a running encounter | A file with both actions; from a small mod call `setPhase` with a state the file has and one it lacks | `HytaleEncounters`. If setting a state from outside does nothing, remove `setPhase`; `onPhase` does not need it |
| Two mods can call each other's classes on a server although neither lists the other in its manifest | Start with HelixCore and MultiversalTale: ControlCore's list of links shows `helixcore:multiversaltale` as running, and nothing in the log says `NoClassDefFoundError` | `MultiversalTaleLink` is the only class that names their types. Naming MultiversalTale as an optional dependency in the manifest would be the next thing to try |
| Two mods with the same id show up on ControlCore's Health page | Load a pack and a mod that define the same id | `Entries` |
| In Hytale's "inspect" stage the damage is final, and a hit on somebody already dead is cancelled | Listen to `hit`, hit an armoured creature and compare the damage with the health it lost | `HytaleSignals.Blows` |
| Falling, burning and drowning have no attacker, so they are `harmed` and not `hurt` | Listen to both, fall from a height and stand in fire | `HytaleSignals.Blows`: tell them apart by the cause |
| A death still knows its damage and who did it when our death system hears it | Listen to `death` and `kill`, die to a creature and kill one | `HytaleSummons.Kills`: leave the details empty |
| With an item in hand the key still uses the NPC, and the held item is the one in the event | Give a listed item with the key, and try an item that has a use of its own | `HytaleNpcs.Held`: give through a page with an empty hand |
| Only the use key counts as meeting a townsperson, and a gift comes out of the held slot | Hit a listed NPC: nothing. Give with two stacks of the item, one in hand: only the held one shrinks | `HytaleNpcs.using` and `Held.take` |
| A home sees the blocks of the world, and its villager is kept within reach of the bed | Build two rooms joined by a door with a bed; open a wall and it is no home; lead the villager away and it comes back | `HytaleHomes.look` and `keep` |
| Cancelling the use also stops a shop, and a use nobody deals with still opens it | Register a handler on a trading NPC that answers yes, then no | `HytaleNpcs.Asked` |
| The prompt goes when the pack or mod is removed while the NPC is loaded | Close the registration and look again. Known limit: an NPC that was not loaded then, or whose mod was uninstalled, keeps a prompt that does nothing, and the game's timer never despawns it | `HytaleNpcs.prompt` |
| A stronger race gains its bonuses in a danger and loses them on leaving it | Stand in the danger with and without the trait | `NeedService.exposed` and the link |
| `season:` follows MultiversalTale with no calendar pack | A gene on `season:<id>`, then change the season | `MultiversalTaleSeasonLink` |
| An older MultiversalTale starts with one warning each | Start with a build without dangers and sky | the two link classes |

## Before release

- A native speaker checks the Portuguese and Spanish texts in `Server/Languages/*/helixcore.lang`; the builder wrote
  them and nobody who speaks them has read them.
- Tribes, camp pass: with the largest camps (2 huts, 32 members) on loaded land, one tick's camp pass stays under
  1 ms with real block reads and body spawns.
- Tribes: `/hx-tribe-found` on open, flat land with trees answers with a notice a moment later and the camp stands at your feet; pressed twice quickly it makes one camp.
- Tribes, camp races: a pack with `campRaces` naming its own role and a prefab from its own asset pack gives its camp that body and that hut. Remove the pack and restart: the members stand as Trorks, none counted dead, no drops, no kill credit; its huts are left alone and nothing is cut or built until the pack is back. Restart with the pack: bodies and huts are its own from the first look, with no Trork in between.
- Block changes by powers: in another player's claim a construct places nothing and says why, and breaking flight breaks nothing; in open land a large construct appears whole within a second and vanishes on time; flight through solid rock does not get the flier stuck, and the drops fall as before.
