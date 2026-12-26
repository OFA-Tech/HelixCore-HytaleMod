# HelixCore: a player-powers framework for Hytale

Working name `HelixCore` (mod id `HelixCore`, group `OFATech`, package `net.ofatech.helixcore`),
in a new repo at `D:\Development\OFA-TECH\HytaleMod\HelixCore-HytaleMod`.

## Status (2026-12-26)

The phases in the table below are written, with the exceptions listed under it. Much has been added since that this
plan never listed; [the README](../README.md) says what the mod does now. The rules and services are covered by tests;
**no player has used it**. [first-run.md](first-run.md) and [in-game-checks.md](in-game-checks.md) list what to check.

| Phase | Written | Tested as logic | Run in game |
|---|---|---|---|
| 0 findings; 1 ControlCore API 2.6.0 (branch `feat/api-2.6-helixcore-foundations`) | yes | yes | no |
| 2 skeleton (services wired by hand in `Main`, no copied injector) | yes | yes | no |
| 3 abilities, six slots, Mana, custom energies, energy denial | yes | yes | no |
| 3a traits: stacking, max health/mana/stamina, move speed, flight, fall immunity, water breathing, strength, resistance per damage cause, second chance, mining haste, dark vision, wall climb | yes | the rules; not the Hytale side | no |
| 3b combos | yes | yes | no |
| 3c kits: grapple (pull, swing), powered flight with block breaking and hard landings, transmission by looking; particles | yes | the movement numbers; not the Hytale side | no |
| 4 skill trees and skill points | yes | yes | no |
| 5 genetics: alleles, dominance, expression (permanent, timed, triggered), species, races, transmission, mutation, heirs | yes | yes | no |
| 5b appearance: looks recolour or replace skin parts, scale | yes | the look rules; not the Hytale side | no |
| 6 quests and signals | yes | yes | no |
| 7 / 7b slot HUD with an energy line, skill wheel, race picker with allele choice | yes | HUD, wheel and picker logic | no |
| 8 README, author guide ([api.md](api.md)), publishing setup (the demo was removed) | yes | builds | no |
| 9 forms (with whole-body model change), item powers, accessory slots, scripted abilities and actions, data packs | yes | all but the Hytale side | no |
| 10 levels, attributes, ranks, classes and titles, daily quests, shop, summons, kill signals, instance actions | yes | all but the Hytale side | no |
| 11 groups (types, ranks, requests, exile, alliances, proximity perks, shared signals), NPCs with powers and tactics, reactions, milestones | yes | all but the Hytale side | no |

Left out on purpose, with the reason:

- **Held abilities, hold-to-open wheel, scroll for modes**: the server is not told about key releases or scrolling.
- **A cooldown sweep and art for trails**: they need art HelixCore does not have; the HUD shows seconds as a number.
- **Mining fortune and item magnet** (the last two AbilityAPI perks): fortune needs drop tables per block,
  the magnet moves item entities; neither was asked for.
- **Covering other mods' keys and merging duplicate powers** (rule C of the wheel spec): no other power mod is
  integrated.
- **Group features that are a game of their own** (from SupernaturalBloodlines): leadership duels and item
  contests, votes, a group's type following what its owner is, pooled casting costs, shared feeding, codes of
  conduct, NPC members, a mirror to a claims mod. The group API gives the pieces (ranks, transfer, signals,
  perks); these rules are for the content mod.
- **Everything a player has, for NPCs**: NPCs hold abilities, traits, forms and energies and use abilities by
  tactics; genes, skill trees, quests, accessories, movement kits and looks are still players only.
- **Accessory slots inside the game's own inventory screen**: they are a page of their own (real item slots,
  drag and drop), opened with a key or command. Putting them beside the character needs the whole inventory
  screen replaced, as CORE - Custom Inventory does.
- **Dungeons as content** (gate portals, mob waves, bosses, dungeon breaks): the framework sends players into
  and out of instance worlds; the worlds and their rules are content.
- **A leaderboard of all players**: player data is read one player at a time, so only online players could
  be ranked.
- **Rewards other than experience and skill points on quests**: use the `quest:<id>` signal, or a shop offer.
- **Translations**: partly done. Refusals and many notices are in en-US, pt-BR and es-ES; other texts are English.

## Context

Everything from here down is the plan as written before the code. Names, numbers, commands and versions have changed
since (six ability slots, not four; ControlCore 0.29.0; `/hx-...` commands). For what the code does now, see
[architecture.md](architecture.md), [api.md](api.md) and [screens.md](screens.md).

We want a reusable Hytale framework that lets other mods give players powers, abilities, skill
trees, races with genetics, and quests. Inspirations: Palladium, Tensura/ManasCore and our own
SupernaturalBloodlines (Minecraft).

What the research found:

- **ControlCore has no earlier notes on this idea** and no dependent mod yet. HelixCore is its
  first consumer.
- **ControlCore's API (2.5.0) lacks the foundations a powers mod needs**: per-player data, a
  general permission check and a sub-second tick. It does offer keybinds, HUD toggles, settings,
  notifications, sessions and events.
- **SupernaturalBloodlines has no powers engine.** Its lessons: closed enums for species, task
  detectors and skill kinds; one flat 25-field player state; six hand-written abilities each
  with its own cooldown code. Worth keeping: ladders/tasks/skill points, the signal bus, pure
  rule functions, server-validated requests, "never take progress away".
- **Palladium's code cannot be reused** (licence). Only design ideas are taken.

Decisions made:

| Question | Decision |
|---|---|
| Content model | Code-defined, ManasCore style: Java classes registered in open registries |
| V1 scope | Powers and abilities, skill trees, races and genetics, quests |
| Missing foundations | Added to ControlCore's `api` first |
| Content shipped | Framework plus one sample encounter; the demo was removed |
| Combos | "Strings": every press fires its own ability; completing a pattern adds a finisher or upgrade |
| Race and DNA | A race is a genome preset the player picks; config decides which genes are fixed, random or selectable. Only the genome is stored; current species is derived from expressed genes |
| Gene sources | Roll at first join, transmission, mutation, player lineage |
| Energy | Mana users spend Hytale's native Mana stat; other energies get their own custom HUD bars |

## Known limits that shape the design

- **No hold or release abilities.** ControlCore only reports key presses
  (`KeymapsApi` Javadoc; no key-release signal exists in the code). Activation types are
  `PRESS` and `TOGGLE` only.
- **Few usable keys.** The server notices Q, E, R, F, O, 1-9, mouse buttons, an Alt tap, and
  Ctrl/Alt/Shift/Space held with them. Abilities go in a small number of slots.
- **Hytale's stat, damage and tick APIs are unverified.** Nothing in ControlCore uses them, so
  phase 0 checks them in the decompiled server sources before anything depends on them.
- **Combo timing is server-side.** Network delay eats into windows, so the minimum window is
  generous (start at 300 ms, configurable). ControlCore's 250 ms per-key anti-repeat blocks fast
  double-taps of one key; phase 1 makes it configurable per `KeyAction`.
- **Similar Hytale mods exist** (HeroCore API, AbilityAPI, RuneCore, MMO Skill Tree on
  CurseForge, unexamined). Phase 0 skims them for overlap and for how they use native stats.

## Phase 0: verify Hytale unknowns (no code kept)

Run `./gradlew setupHytaleDev` in ControlCore and read the decompiled server for:

1. entity stat modifiers (add/remove a named modifier on health, speed, damage);
2. a per-tick ECS system and which thread it runs on;
3. damage and kill events (needed for mastery and quest signals);
4. whether any packet reports a key release (would unlock `HELD` later);
5. the native Mana stat: reading, spending, changing max and regeneration through
   `EntityStatMap` (community docs disagree on signatures), and whether a custom stat asset
   gets a native bar on the client or needs our own HUD;
6. which game actions the server sees that could be combo inputs (attack, jump, crouch).

Already answered by reading `gchougland/ability-api` (CC0, targets the same server 0.7.x; code
read, not run):

- stat modifiers exist and are keyed by name:
  `EntityStatMap.putModifier(Predictable.SELF, statIndex, key, new StaticModifier(MAX, ADDITIVE, x))`,
  `removeModifier`, `DefaultEntityStatTypes.getOxygen()` and siblings; changes on the world thread;
- damage can be changed in a `DamageEventSystem` (`damage.setAmount`, `DamageCause` assets);
- movement speed goes through `MovementManager.getSettings().baseSpeed` + `update(...)`.

- a per-tick ECS system exists (`EntityTickingSystem`), and player velocity can be driven from
  the server (`Velocity`, `ChangeVelocityType`, `IVelocityModifyingSystem`,
  `PlayerVelocityInstructionSystem`, all imported by its `WallClimbSystem`).

Added checks for the ability kits and appearance (phases 3c and 5b):

7. **movement feel**: prototype a pull and a pendulum swing with server-driven velocity and
   judge it in game. Movement is client-predicted, so this is the riskiest item; if it feels
   laggy, grapple ships as pull-only;
8. spawning particles and trails on an entity from the server, and whether they take a colour;
9. breaking blocks from server code, and how to respect world protection;
10. **appearance**: whether the server can change a player's skin tone, eye colour and
    attachments at runtime, and whether colour is a free tint or a pick from predefined
    gradients. One mod page says servers cannot send new assets mid-session, so every texture
    must ship in the asset pack and only parameters may change live.

Items 1, 2 and 3 are therefore confirmations, not open questions. Because the code is CC0, its
system implementations can be copied into `infrastructure/platforms/hytale`.

Outcome: a short list of what is possible, which adjusts phases 3-6. If stat modifiers are not
available, attribute modifiers drop out of v1.

## Phase 1: ControlCore 0.22.0 (API 2.6.0)

Four additions, the first two thin wrappers over ports that already exist:

- **`KeyAction.repeatCooldown(Duration)`**, so ability keys can lower the fixed 250 ms
  anti-repeat that would otherwise block combo double-taps.

- **`PlayerDataApi`** in `api/`, exposing `get`, `put`, `remove` per `(PlayerId, modId, key)`.
  Wraps `domain/ports/game/PlayerData.java`; keys stored as `<modId>:<key>` in `players.json`,
  flushed by the existing `PlayerDataFlushTask`.
- **`PermissionsApi.has(PlayerId, String node)`**, wrapping `domain/ports/game/Permissions.has`.
- ~~`SchedulerApi.everyTick`~~ dropped: HelixCore needs its own per-entity ECS systems for
  movement kits anyway, so a generic tick hook in ControlCore would have no user.

Required by the repo's own rules: Javadoc on everything, `@since API 2.6.0`, entries in
`docs/parity.md` (`ParityDocTest` fails otherwise), `docs/api.md`, fakes in `src/test/.../fakes`,
`ControlCoreApi.VERSION` bump, CHANGELOG. Check with `./gradlew build -Pstrict`.

Not added: a UI-page API for other mods. HelixCore has its own Hytale layer and builds its own
page.

## Phase 2: HelixCore skeleton

Copy ControlCore's setup: `build.gradle.kts` (hytale-tools 1.0.51, spotless, AutoService,
JUnit/AssertJ/ArchUnit), `gradle.properties` (Java 25, server 0.7.x), `.editorconfig`,
`.github/workflows/{build,release}.yml`, `ArchitectureTest`.

- Dependency: `compileOnly("net.ofatech:controlcore:0.22.0")` + `vineImplementation`, manifest
  `OFATech:ControlCore=>=0.22.0` (pattern in `wiki/Mod-Author-Quick-Start.md`).
- Layers: `domain` → `api` → `application/<feature>` → `infrastructure/platforms/hytale`, same
  ArchUnit rules.
- Runtime: services are wired by hand in `Main`; no injector was copied from ControlCore.
- `Result` for expected failures, `final` classes, fakes for tests.

## Phase 3: powers and abilities (the core)

Domain types (all in `domain/model`, registered through `HelixCoreApi`):

- **`Ability`**: abstract class, one registered singleton per ability. Declares `id`,
  `activation` (`PRESS` | `TOGGLE`), `cooldown(instance)`, optional `cost(resource, amount)`,
  `maxMastery`. Hooks: `canUse`, `onPress`, `onToggleOn`, `onToggleOff`, `onTick` (toggled only).
- **`AbilityInstance`**: per-player state: `mastery`, `cooldownUntil`, `toggled`.
- **`Resource`**: a named energy pool. The built-in `mana` resource is backed by Hytale's
  native Mana stat (no state of ours, native bar). Custom resources (blood, rage, chi) declare
  `max`, a regeneration rule (over time, or from signals such as feeding or dealing damage) and
  a HUD bar; their value is per-player state. Which resources a character has comes from
  expressed genes (phase 5); an ability whose resource the character lacks cannot be used.
- **`Power`**: a named bundle of abilities, resources and trait grants (phase 3a).
- **`PowerProvider`**: answers "which powers does this player have, and why" (race, skill node,
  quest reward, admin command). The player's power list is rebuilt when a provider marks them
  dirty, so removing the source removes the power.

Mechanics:

- Cooldowns and regeneration are timestamps compared on use, not per-tick counters. The tick
  hook is used only for toggled abilities' `onTick`.
- Input: N ability slots (start with 4), each a `KeyAction` registered with `KeymapsApi`, so
  players rebind them in ControlCore's panel. A player assigns abilities to slots.
- Activation is validated on the server: owned, off cooldown, resource available, `canUse`.
- Events through a small `HelixCoreEvents` (same shape as `ControlCoreEvents`): ability
  activating (cancellable), activated, power gained, power lost.
- State: one record per feature, each stored as JSON under its own `PlayerDataApi` key
  (`abilities`, `resources`, `slots`). No shared flat record.
- Commands (`/hx power add|remove|list`, `/hx slot set`), gated by `PermissionsApi.has`.

## Phase 3a: traits (passive effects)

The passive counterpart of abilities, and what alleles, skill nodes and races mostly grant.
Modelled on AbilityAPI's built-in set, with two fixes: contributions stack per source, and the
registry is open.

- **`Trait`**: registered in code; `BINARY` or `NUMERIC` with min/max and a stacking rule (add,
  multiply, max). A player's value is derived from all current sources (gene, node, power,
  admin), never a single stored number, so removing one source cannot wipe another's.
- **Built-in traits** (some adapted from AbilityAPI's CC0 systems): max health, mana and stamina, move speed,
  flight, fall-damage immunity, water breathing, strength, second chance, mining haste, dark vision, wall climb,
  `resistance_<damage cause>` generated from Hytale's `DamageCause` assets (negative = weakness), and the traits
  other features read (invulnerable, silenced, guard, pierce, training gain, needs an invitation).
  Extra oxygen, swim speed, punch damage, item magnet and regeneration traits are not built.
- **`Condition`**: open registry of predicates; a trait grant can carry conditions. Built-ins:
  in sunlight, in zone, health below/above, target health below/above, time of day. The same
  conditions drive gene expression triggers in phase 5 (a vampire's sun weakness is
  `resistance_fire` negative `when in_sunlight`).
- Stat-backed traits use Hytale's keyed stat modifiers, one key per source.
- Commands: `/hx trait add|remove|list`. Admin editor page is a later extra.
- Not a dependency on AbilityAPI: it keeps one value per player per ability in static state and
  its own file, which cannot express stacked sources. Servers running both mods would have two
  systems writing movement speed; document that as unsupported.

## Phase 3b: combos

- **Input buffer**: each player keeps the last ~8 inputs with timestamps. Inputs are ability
  uses (by ability id, so rebinding slots does not break combos) plus any game actions phase 0
  confirmed.
- **`Combo`**: registered in code like abilities. A list of steps, each
  `(input, maxGap, optional perfectWindow)`, and a result. Three shapes, one matcher:
  - *sequence*: A, B, C each within `maxGap` of the previous;
  - *timed*: a step with a `perfectWindow`; landing inside it passes a bonus flag to the result;
  - *follow-up*: a two-step combo whose result modifies the second ability.
- **Strings rule**: every press runs its own ability immediately. When a press completes a
  pattern the result runs too: either an extra finisher ability, or `onCombo(context)` on the
  last ability so it can upgrade itself. The longest completed pattern wins.
- A failed step (too late, on cooldown, no energy) just breaks the chain; nothing is refunded.
- Combos are available only if the player owns every ability in them. They can be gated by
  skill node or gene like abilities.
- Matching is a pure function `(buffer, combos, now) -> match`, unit-tested with fake clocks.
- Events: combo completed (with perfect flag), for quests and mastery.
- HUD: a small recent-inputs strip and a flash on completion (phase 7).

## Phase 3c: ability kits and effects

Ready-made, tuned ability base classes in `api/kits`, so a creator configures instead of writing
movement code, and so the expensive logic lives in one optimised place.

- **Shape**: each kit is an abstract `Ability` with a builder-style config; a creator subclasses
  or instantiates it with numbers and effects. Kits are ordinary abilities: slots, cooldowns,
  energy, combos, mastery and gene gating all apply.
- **`GrappleAbility`**: `range`, `pullSpeed`, what it attaches to (blocks, entities), and a
  `mode`: `PULL` (zip to the point) or `SWING` (rope-length pendulum, for web swinging).
  Press to fire, press again to release (no key-release signal). Rope visual is an effect.
- **`FlightAbility`**: `speed`, `boostSpeed`, energy drain per second, optional
  `breaksBlocks(maxHardness)` while boosting, optional `landingImpact(minSpeed, radius, damage)`
  that triggers a shockwave, animation and effects when hitting the ground fast (concept from
  InvincibleConquest's Flight / FlightBoost / DestructiveFlight; none of its code is used).
- **Next kits, same pattern, added as content needs them**: dash/leap, projectile/beam, aura
  (toggle area effect), transform.
- **`Effects`**: a declarative list any ability can attach to its stages (start, tick, end,
  hit, combo finish): particles, trail, sound, animation. Colours can come from the character
  (energy colour, eye colour) so one ability looks different per bloodline.
- **Performance rules**: one shared ECS system per kit that only visits players with that kit
  active (marker component), never a per-ability tick callback; block breaking and raycasts
  capped per tick; no allocation in tick paths. A load test with fake players per kit.
- **Griefing**: block breaking is off unless the server enables it, respects world protection
  found in phase 0, and has its own permission node.

## Phase 4: skill trees and progression

- **`SkillTree`**: nodes with `id`, `cost` in skill points, `requires` (other node ids), and a
  grant (a power, an ability, or a stat modifier). Registered in code.
- Skill points: one pool per player, earned from quests, races or the API.
- Mastery: grows on ability use, capped by `Ability.maxMastery`; abilities read it to scale.
- Buying a node is a pure rule function returning a `Result` (owned? prerequisites? enough
  points?), as in SupernaturalBloodlines' `SkillRules`.
- Unlocked nodes feed a `PowerProvider`. Progress is never taken away.

## Phase 5: races and genetics

The genome is the only stored truth; species, traits, powers and energy types are derived.

**DNA (permanent)**

- **`Gene`**: a locus with an `id` and a set of **alleles**. Each allele has a dominance rank
  and what it contributes when expressed (powers, stat modifiers, an energy resource, a
  weakness, a species tag). Open registry.
- **`Genome`**: per player, two alleles per gene (one per "parent"). Stored as one record.
- **Expression rule** per gene: which of the two alleles shows (dominant wins, or both for
  co-dominant genes). Pure function.

**RNA (current expression)**

- Each gene is `ACTIVE`, `DORMANT` or `SUPPRESSED` for a player. Dormant genes are in the DNA
  but contribute nothing and are hidden from the player until revealed.
- **Expression triggers** flip that state without touching DNA: registered conditions (time of
  day, moon, low health, an item, a rite) or direct API calls. Temporary triggers carry an
  expiry, which gives transformations (wolf form on a full moon) for free.
- State: `expression` map and `revealed` set.

**Phenotype (derived, never stored)**

- Recomputed when DNA or RNA changes: expressed alleles -> powers (through a `PowerProvider`),
  stat modifiers, available energy resources, weaknesses, and **species** (a `Species` is a
  named rule over expressed species tags, so vampire + werewolf tags = hybrid).
- Evolution is a `Species` rule too: `evolutionProgress(player, target) -> 0..1` and a mutation
  applied on completion.

**Race as a preset**

- **`Race`**: a genome template the player picks at first join. Per gene the template says
  `fixed(alleles)`, `random(weighted pool)` or `selectable(options)`; server config can
  override the mode per gene (for example force random, or allow rerolls).
- Picking a race only writes the genome. Later changes (a bite, a serum) can move the character
  to another species without a second source of truth.

**How genes arrive and change** (each a small rule function over genomes)

1. *Roll at first join*: from the chosen race template, including rare dormant alleles.
2. *Transmission*: a giver passes chosen alleles to a receiver (bite, blood rite, sire). The
   giver is recorded as sire so content mods can build lines on it.
3. *Mutation*: an API call replaces or adds alleles permanently (serum, altar, blessing).
4. *Player lineage*: two players perform a rite producing an **heir genome**: per gene, one
   random allele from each parent. It is stored as an item or record that a new or reset
   character can take instead of rolling. Built last; it only needs 1-3 plus the rite.

Commands: `/hx race set`, `/hx gene list|reveal|express|mutate`, `/hx genome show`.
Tests: expression, dominance, phenotype derivation, each of the four sources, with seeded
randomness.

## Phase 5b: appearance

Appearance is part of the phenotype: derived from expressed genes, never stored on its own.

- **`AppearanceFeature`**: registered in code. Two kinds:
  - *colour*: skin tone, eye colour, hair colour, marking colour;
  - *part*: an attachment such as horns, ears, tail, wings, fangs, with its own colour.
- **Grayscale rule**: every texture HelixCore or a content mod ships for these is grayscale, and
  the colour is applied by code. If phase 0 finds only predefined gradients are possible, a
  colour is a palette entry instead of free RGB; the API takes a `Tint` type either way.
- **Genes drive it**: an allele can contribute a colour or a part, so eye colour follows
  dominance (brown over blue) and is inherited through lineage like any other gene.
- **Expression changes it live**: a trigger can swap appearance while active (red eyes while
  feeding, fur and claws in wolf form) and it reverts when the trigger ends.
- **Player's own avatar**: server setting per feature: `genes decide`, `player picks within what
  genes allow`, or `leave the player's avatar alone`. Default leaves skin and hair to the
  player and lets genes control eyes and supernatural parts.
- Race picker shows the result; `/hx appearance show|set` for admins.
- If phase 0 finds runtime changes impossible for a feature, that feature is applied at join
  only and the plan says so in the docs.

## Phase 6: quests and tasks

- **Signal bus**: `HelixCoreApi.signals().fire(player, signalId, amount)`. Any mod can fire;
  HelixCore fires built-ins for what phase 0 confirmed (kills, ability used, race evolved,
  node bought).
- **`Quest`**: tasks of `(signalId, target)`, plus rewards (skill points, a power, a callback).
  Open registry; no fixed detector enum.
- State: per-quest counters and a claimed set. Claiming is server-validated.
- Commands: `/hx quest start|progress|claim`.

## Phase 7: UI and HUD

- One `InteractiveCustomUIPage` with tabs: Powers and slots, Skill tree, Race, Quests. Follow
  the custom-UI gotchas in ControlCore's `docs/development.md:53-90`.
- A HUD element registered with `HudApi` (so players can hide it) showing slots, cooldowns,
  custom energy bars (Mana keeps its native bar) and the combo input strip.
- A race picker page at first join, and a Genome tab showing revealed genes and their state.
- Translations in `Server/Languages/{en-US,pt-BR,es-ES}/helixcore.lang`.

## Phase 7b: slot HUD and skill wheel, as in SupernaturalBloodlines

Source: `SupernaturalBloodlines-MinecraftMod/docs/superpowers/specs/2026-11-22-skill-wheel-design.md` and
`2026-11-14-supernatural-hud-design.md`. Hytale has no client mods, so both are server-driven custom UI.

**Slot HUD** (built; not yet run in game; see `HytaleSlotHud`)

- Six slots, as there. Each shows its keys, the ability's name, cooldown seconds, ON for a toggle, mastery.
- Registered as a ControlCore HUD element, so players hide it with their other HUDs.
- A slot shows the ability's icon where it has one, and the theme's layout.
- Still to do: a cooldown sweep instead of a number, position tuning in game, and slot modes (their Caps Lock sets) if six slots prove too few.

**Skill wheel** (built; not yet run in game)

What carries over unchanged:

- The wheel is the full list of a player's powers; slots are quick access. Left click uses, right click opens a
  row of the six slots to assign.
- Onion rings: inner = categories (the mod or power source), middle = groups, shown only when a category has more
  than one, outer = powers, paged past about 12.
- Three kinds of entry: instant (fires, wheel closes), toggle (flips, wheel stays, glows while on), locked (greyed
  with the reason). Cooldown and mastery shown as on the HUD.
- Server trust: the wheel only asks; every use goes through `AbilitiesApi.use`.
- The entry list is built when the wheel opens and when the player's powers change, never per frame.

What changes on Hytale, and why:

| There | Here | Why |
|---|---|---|
| Hold G to open, release over a power to use | A key press opens it; click to use; the key or Esc closes | The server is not told when a key is released |
| Quick tap repeats the last power | A "repeat last" entry in the wheel's centre | No press-duration timing |
| Alt + scroll changes a power's mode | Click a mode button on the entry | No scroll events in custom UI |
| Aimed / held powers with a release | Not available | Abilities are press or toggle only |
| Hover drawn every frame on the client | Hover is a server round trip (`MouseEntered`) | UI logic runs on the server; expect a short delay |
| Other mods' skill keys covered, duplicates merged (rule C) | Left out | No other Hytale power mod is integrated yet |
| Three themes | One look first | Art comes after the mechanics work in game |

Needs first: `category()` and `group()` on `Ability`, a pure `WheelCatalogue` (entries with kind, state, lock
reason) with tests, then the page. Build it only after the slot HUD has been seen working in a server, since both
use the same UI pipeline and a layout mistake can stop a player from joining.

## Phase 8: docs

- The `demo/` mod this phase first planned was removed on 2026-11-29 ([first-run.md](first-run.md)).
- `docs/api.md`, a wiki in `wiki/`.

## Verification

- Every phase: `./gradlew build -Pstrict` (tests, ArchUnit, spotless) in the repo touched.
- Unit tests against fakes for each rule function: activation checks, cooldown and regeneration
  maths, node purchase, gene roll, quest progress, provider rebuild.
- End to end: `./gradlew runServer` with ControlCore, HelixCore and a data pack; join,
  pick a race, bind a slot, use both abilities, watch cooldown and mana, buy a node,
  finish the quest, restart the server and confirm state survived.

## Order and size

Phases 0-3a are the minimum useful framework. Phases 3b, 3c, 4, 5 and 6 are independent of each
other and can ship in any order after 3; 5b needs 5 (5 is now the largest; lineage is its last step); phase 7 grows a tab as each lands. Each phase ends in a releasable
state.
