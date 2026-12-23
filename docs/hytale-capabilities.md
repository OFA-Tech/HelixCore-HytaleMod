# What the Hytale server can do

Read from the server jar 0.7.7 on 2026-11-30, by its class names and public methods. **Nothing here has been
exercised**, except where a section says HelixCore already uses it. It says what exists to build on, not that
it works the way its name suggests. Check a class in the decompiled sources before depending on it.

## Already used by HelixCore

Stats and their modifiers, damage events, velocity, particles, sounds and animations, custom pages and HUDs,
block reads and writes, the breathing check, NPC spawning, teleports, inventories and item metadata, block
place, use and break events, chat events, and the player's skin parts, model and scale (`HytaleAppearance`).

## Found, and worth building on

| What | Where in the jar | What it opens |
|---|---|---|
| **Camera shake** | `CameraEffect` assets (`Server/Camera/CameraEffect/...`), `createCameraShakePacket(intensity)` | Weight on a hit or a cast. Used by `Action.Shake` since 2026-11-30 |
| **Camera sequences** | `modules.camera.CameraSequenceBuilder`: keyframes with position, rotation, time and easing, `keyframeLookingAt`, `onComplete` | A cinematic cut for an ultimate or a transformation |
| **Server camera** | packet `SetServerCamera(view, locked, settings)` | Locking or moving the view: a domain, a stare-down |
| **Mounts** | `builtin.mounts`: `NPCMountComponent`, `MountedComponent(entity, offset, controller)`, `MountedByComponent` | A partner the owner rides |
| **Instances** | `builtin.instances.InstancesPlugin.spawnInstance(...)`, `teleportPlayerToLoadingInstance`, exit and removal conditions | Dungeons, trial rooms, a time chamber. HelixCore has `EnterInstance` actions; how far they go is not checked |
| **Portals** | `builtin.portals`, `asset.type.portalworld` (portal types, keys, return portals) | Gates between worlds |
| **Encounters** | `builtin.encountermanager`: an `EncounterManager` component, NPC actions for a boss bar, music, weather and rewards | Boss fights and raids with a bar, instead of building one |
| **Trigger volumes** | `builtin.triggervolumes` (147 classes): volumes, groups, events on entering, cooldowns | Wards, traps, zones and thresholds without asking where each player stands every second |
| **Deployables** | `builtin.deployables`: traps, turrets and area effects with an owner | Traps and turrets a player sets |
| **Entity effects** | `EffectControllerComponent.addEffect(ref, EntityEffect, accessor)`, `setInvulnerable` | The game's own status effects, with their visuals, next to our trait statuses |
| **Nameplates** | `entity.nameplate.Nameplate.setText` | A title or a bounty over a head |
| **Map markers** | `worldmap` marker classes and commands; `builtin.locate` search helpers | Waypoints on the map; a compass |
| **Objectives and dialog** | `builtin.adventure.objectives` (tasks, `DialogPage`), `builtin.adventure.npcobjectives` | The game's own quest tracker and an NPC dialog page |
| **Event titles** | interaction `ShowEventTitleInteraction` | Big text across the screen for a stage reached |
| **Combat text** | `modules.entityui` combat text components | Damage numbers |
| **Hit shapes** | interaction selectors: circle, cylinder, donut, stab, raycast, horizontal | Cones and rings for abilities, beyond "around" and "looked at" |
| **Prefabs** | interaction `SpawnPrefabInteraction`, prefab classes | Placing a whole structure: a conjured tower |
| **Game flags** | `builtin.gameflags` (a resource of the universe) | Overlaps our server flags; could back them |
| **Warps** | `builtin.teleport`: `Warp`, `WarpListPage` | Overlaps our waypoints |
| **The game's own abilities** | `builtin.abilities`: an ability bench, charges, ability projectiles and effects | Not read yet. May overlap or feed HelixCore's abilities |

## What it would do for features we already have

A second pass on 2026-11-30, matching the game's events and built-in modules against what HelixCore has built.
Same warning: read from names and signatures, not run.

| Our feature | What the game has | What changes |
|---|---|---|
| **Quests and journeys** | Events `CraftRecipeEvent` (recipe, quantity), `DiscoverZoneEvent`, `InteractivelyPickupItemEvent`, `DropItemEvent`, `RespawnEvent` | New signals `craft:<item>`, `zone:<name>`, `pickup:<item>`, `respawn`. Today we fire only kills, deaths, levels, abilities and combos; "craft ten potions" cannot be a quest task |
| **Equipment** (worn and held items give powers) | `InventoryChangeEvent` (inventory, container, transaction) | The once-a-second look at every player's inventory becomes a reaction to a change |
| **Homes: the threshold** | Trigger volumes: `TriggerVolumeManager.register(id, volume)`, `TriggerVolumeEvent` with the entity and the kind of crossing | The once-a-second look at where every player stands goes away, and an uninvited vampire is stopped on the step, not up to a second later |
| **Homes: beds** | `builtin.beds`: `BedInteraction`, respawn point pages, sleep components | A bed the player sleeps in is known to the game as their respawn point. Could settle the two-block bed counting, and "sleeping at home" becomes a condition |
| **Server flags** | `GameFlagsResource.get().getLevel(name)`, `set`, `raise`; an NPC sensor and an interaction condition read them | Backing our flags with these lets the game's own NPCs and blocks react to a flag we set, and ours react to theirs |
| **Standings** | `ReputationPlugin.changeReputation(player, group, amount)`, `getReputationValue`, rank assets | A standing can mirror a game reputation group, so the game's NPCs turn friendly or hostile with our standing |
| **Shop** | `adventure.shop`: barter shops with trade slots that refresh, shop pages | Not a replacement (ours sells powers and nodes), but item-for-item trade could open the game's page instead of ours |
| **Waypoints and travel** | `builtin.teleport.Warp`, events `ModifyWarpEvent`, `RemoveWarpEvent`; `adventure.teleporter` blocks that make a warp when placed | A teleporter block a player places could become one of our waypoints, and ours could show in the game's warp list |
| **Conditions for genes and triggers** | `WeatherResource.getWeatherIndexForEnvironment`, `MoonPhaseChangeEvent` (moon already used) | A `rain` or `storm` condition: weak in rain, stronger in a storm |
| **Statuses and marks** | `EffectControllerComponent.addEffect` (already used by one class) | A status could carry one of the game's effects so it is seen: burning, frozen, poisoned |
| **Links between players** (phase 4), partners' leash, grapple | `builtin.beam`: `BeamComponent.spawn(store, position, ...)`, `AttachedBeam` | A visible line between two entities, instead of particles |
| **Held abilities, parry** | `PlayerMouseButtonEvent` (button, state, target block and entity, cancellable) | A plain server event for mouse press and release. ControlCore reads packets instead; this may be the simpler path for holding a mouse button |
| **Abilities starting** | `InteractionChainStartEvent` (chain, type, root interaction id) | A signal when a player starts one of the game's own attacks, so a combo can include a normal sword swing by name |
| **World events** (phase 7 calendar) | `adventure.worldevents` (96 classes): events with stages, forks, conditions on time, place and signals, spawners | The calendar and invasions of phase 7 may be content for this, not code of ours |
| **Recipes learnt** | `crafting.LearnRecipeInteraction`, `BenchRecipeRegistry` | Check that our recipe unlocking goes through the same door |
| **Partners and creatures** | `builtin.path` patrol paths; `npccombatactionevaluator` | A resident or partner could patrol. Not looked at closely |

Worth doing first, because they are small and remove polling or open quests: the craft, zone and pickup signals;
equipment from `InventoryChangeEvent`; a weather condition. The threshold on trigger volumes is the larger one
and should wait for the first run in the game.

### Built from that list on 2026-11-30

Built, none of it seen in a running game: the craft, zone, pickup, drop, respawn and swing signals
(`HytaleSignals`); equipment refreshed when the inventory changes (the once-a-second look is kept until the event
is seen to fire); the `weather:<word>` condition and the `sleeping`, `sitting`, `riding`, `rolling` states; flags
shared with the game's flags both ways; standings moving the game's reputation. ControlCore's event for mouse
buttons pressed and let go was taken out before its release, until it is seen working in a game. Statuses with a visible effect needed nothing: `Action.Effect`
already applies one of the game's effects.

Not built, and why:

- **Thresholds on trigger volumes**: a home is a set of rooms of any shape, and a volume is a simple shape, so
  the event would only say "near the house". The exact check would still be ours.
- **Beams**: the game ships the system but no beam asset, so there is nothing to show until a pack brings one,
  and spawning one from inside an action could not be checked.
- **Warps as waypoints**: a teleporter block makes a warp for whoever places it, so it needs a decision on who
  may travel to it before every warp becomes a place.
- **World events**: content for the game's own system, not code of ours.

Also seen: the game's interaction types include `Ability1` to `Ability4`, `Dodge` and `Held`. They may be a
second way to hear ability keys, and `Held` a way to hear a key being held. Not looked at closely.

## Looked for and not found

- **Slowing time or hit-stop**: no class for time scale or dilation.
- **Screen effects** beyond camera shake: no vignette, flash or post-processing class. Camera effects are the
  closest thing.
- **A keyboard key being let go**: interaction chains carry a state (`NotFinished`, `Finished`), and mouse
  packets carry `Pressed` and `Released`. Whether either arrives in normal play needs a look in the game with
  ControlCore's input probe.

## What this changes in the plan

- **Wards, traps and home thresholds** (phase 3, phase 10) should be built on trigger volumes or deployables,
  not on a once-a-second look at every player.
- **Encounters and raids** (phase 9) should start from the encounter manager and instances.
- **Mounts** (phase 10) look possible.
- **Cinematic ultimates** are partly possible: camera cuts and shake, yes; hit-stop and impact frames, no.
- **The character creator** (phase 9) has its foundation: skin parts are already set from genes.
- **Finding things** (phase 9) can use map markers.
- **The quest tracker** (phase 9) may be the game's own objectives rather than a HUD of ours.
