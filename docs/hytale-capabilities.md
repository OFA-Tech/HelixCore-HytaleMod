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
