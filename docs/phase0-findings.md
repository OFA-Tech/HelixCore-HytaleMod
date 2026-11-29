# Phase 0 findings: what the Hytale server allows

Read from the decompiled Hytale server 0.7.6 (`./gradlew decompileServerJar` in ControlCore, output in
`build/vineflower/hytale-server/`) and from `gchougland/ability-api` (CC0). Signatures were read, not run: nothing
here has been tried in game yet.

| Question | Answer | Where |
|---|---|---|
| Stat modifiers | Yes, keyed by name: `EntityStatMap.putModifier(Predictable, index, key, Modifier)` / `removeModifier`. One key per source gives stacking. | `server/core/modules/entitystats/EntityStatMap.java` |
| Native Mana | Yes: `DefaultEntityStatTypes.getMana()`, next to Health, Oxygen, Stamina, SignatureEnergy, Ammo. Spend with `subtractStatValue`, read with `get(index)`. | `.../entitystats/asset/DefaultEntityStatTypes.java` |
| Per-tick systems | Yes: `EntityTickingSystem.tick(dt, index, chunk, store, commandBuffer)`, can run in parallel. | `component/system/tick/EntityTickingSystem.java` |
| Damage | Yes: extend `DamageEventSystem`, `damage.setAmount(...)`, causes from `DamageCause` assets. Deaths: `DeathComponent`, `DeathSystems`; the game's own `KillTrackerSystem` is a model for kill signals. | `server/core/modules/entity/damage/` |
| Server-driven movement | Yes: `Velocity.addInstruction(vector, config, ChangeVelocityType.Add|Set)`, `addVelocity`, `set`. Feel is untested. | `server/core/modules/physics/component/Velocity.java` |
| Movement states (combo inputs) | The client reports `jumping, sprinting, crouching, sliding, rolling, gliding, climbing, swimming, onGround, falling, mantling` and more. | `protocol/MovementStates.java` |
| Ability keys | The game has `InteractionType.Ability1..Ability4`, `Primary`, `Secondary`, `Use`, `Dodge`. | `protocol/InteractionType.java` |
| Key release | Not found. Interaction chains have states and a cancel packet, but nothing read here reports a release. Activation stays PRESS and TOGGLE. | `protocol/packets/interaction/` |
| Particles | Yes: `ParticleUtil.spawnParticleEffect(name, position, accessor)` and overloads. Colour parameter not checked. | `server/core/universe/world/ParticleUtil.java` |
| Trails | Trails are assets (`asset/type/trail/config/Trail.java`) and models carry `ModelTrail`. The game's own `AbilityProjectileTrailSystem` uses them. | `builtin/abilities/trigger/` |
| Block breaking | `performBlockDamage(...)` and `setBlock(...)` exist. World-protection hooks not checked. | `server` (grep `performBlockDamage`) |
| Appearance at runtime | Yes: `/model` rebuilds the model from `PlayerSkinComponent` and calls `setNetworkOutdated()`. `PlayerSkin` has 20 text fields (`bodyCharacteristic`, `eyes`, `ears`, `haircut`, `skinFeature`, ...). | `builtin/model/commands/ModelCommand.java`, `protocol/PlayerSkin.java` |
| Colours | The game already tints grayscale parts through `PlayerSkinGradientSet`, `PlayerSkinGradient` (a texture) and `PlayerSkinTintColor` (base colours). Whether a mod can add gradients is not checked; plan on palette entries, not free RGB. | `server/core/cosmetics/` |

## A native abilities module exists

`builtin/abilities` (35 files) is Hytale's own ability system: charges gained from melee and ranged hits, ability
projectiles with trails and splitting, a pull effect, spawned ability entities, elements with reaction damage, and
an ability bench. It is driven by item interactions, not by player progression.

HelixCore sits above it: genes, powers, energy, combos and trees decide what a player may do; where the game already
has the effect (projectile, pull, FX), an ability should trigger the native interaction instead of reimplementing it.
This needs a closer read before phase 3c (kits).

## Still open

- How grapple swinging feels with client-predicted movement (needs a running server).
- Whether mods can add skin gradients and custom stat bars on the client.
- World protection for block breaking.
