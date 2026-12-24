# In-game checks

What HelixCore assumes about Hytale 0.8.3 and nobody has seen in a running game. It is for the one big test after all four mods are built. Until a line is checked, treat it as not working.

The steps for groups are in [first-run.md](first-run.md), under "Groups: a short list for the owner".

## Built, not seen in game

| Assumed | How to check | If it is wrong |
|---|---|---|
| Alt + Ability 4 (Alt+H) opens the hub | Press it on a fresh profile | Change the default key where the hub's key action is registered |
| The Group tab, the group commands and the settings page work for real players | Follow the list in first-run.md | Depends on what fails |
| Group rank permissions apply to commands and the tab alike | As a member without the rank, try to invite and to kick | The shared permission check in `GroupService` |
| A message sent the moment a player joins the server reaches them | Be kicked from your main group during a war while offline, then join: a toast and a chat line say why you have no main group | Send it when they enter a world instead; the Group tab shows the same text either way |
| A damaged line in the constructs file is skipped, and the other blocks are still removed | Stop the server while a construct stands, damage one entry, start again | `JsonConstructStore`, which has unit tests, or how `HytaleConstructs` uses it |
| Files and player values from before save versions load unchanged, with a copy kept | Start with a copy of an old data folder and compare what players have | The upgrade steps in `SavedJson` and the stores |
| Two mods with the same id show up on ControlCore's Health page | Load a pack and a mod that define the same id | `Entries` |

## Designed, not built yet

From the [creature memory and encounters design](superpowers/specs/2026-12-24-creature-memory-and-encounters-design.md).

| Assumed | How to check | If it is wrong |
|---|---|---|
| A component HelixCore registers is saved with the creature | Hit a creature, leave until it unloads, restart, come back | Keep memory in a file by creature id, inside `HytaleCreatureMemory` |
| A creature keeps its id after unloading and after a role change | Compare the id before and after | Store our own id in the same component |
| An NPC with a grudge attacks because its attitude is hostile | Hit a neutral creature, wait for calm, go back | Also set the creature's target, as summons do |
| Our answer comes before reputation and species rules | Use a creature that is friendly by species | Change the priority number |
| A boss keeps its health when its role changes | Watch the boss bar at a phase change | Copy the health part across in `HytaleEncounters` |
| Everything an encounter spawns shares its spawn lineage | Start the sample and list who belongs to it | Mark the creatures when they spawn |
| Our reward action is known before Hytale reads encounter files | Start the server and look for an unknown action in the log | Fix the load order in the manifest, or listen for a world event signal |
| The boss bar shows and goes away | Fight, leave the area, come back, win | Hytale's own part; correct the sample file |
| A fight that unloads restarts with one boss, not two | Leave in mid-fight until it unloads, then return | Remove the encounter's creatures when it loads |
