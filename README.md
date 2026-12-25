# HelixCore

A Hytale framework mod that lets other mods give players powers, abilities, combos, genetics (DNA and expression),
skill trees and quests. Built on [ControlCore](https://github.com/OFA-Tech/ControlCore-HytaleMod) and following its
architecture.

**Status: written, not yet played.** The rules and services are covered by tests
(`./gradlew build -Pstrict`). Everything that touches Hytale itself compiles against server 0.8.3, and
the server starts with it, but no player has used it: expect fixes, and use [docs/first-run.md](docs/first-run.md) to find them in a
sensible order.

- [Wiki](https://github.com/OFA-Tech/HelixCore-HytaleMod/wiki): guides for server owners, players and mod authors,
  kept in `wiki/` and published by `.github/workflows/wiki.yml`
- [Using HelixCore from your mod](docs/api.md)
- [Data packs: content as JSON](wiki/Data-Packs.md)
- [First run: what to check, in order](docs/first-run.md)
- [The plan and its status](docs/PLAN.md)
- [What the Hytale server allows](docs/phase0-findings.md)

## What it does

| Area | What it does |
|---|---|
| Abilities | Press and toggle abilities with cooldown, energy cost and mastery; six slots per player, used with keys |
| Combos | Sequences with a time limit per step and optional "perfect" windows; every press still does its own thing |
| Powers | Sources (genes, skill nodes, quests, your mod) give abilities, trait bonuses, species tags, energies and looks. What a player has is always the sum of their sources |
| Traits | Max health, mana and stamina, move speed, flight, fall immunity, water breathing, strength, second chance, mining haste, dark vision, wall climb, resistance or weakness per damage cause; your own |
| Energies | The game's Mana, plus registered ones (blood, rage...) with regeneration or drain; sources give or deny them |
| Genetics | Two alleles per gene with dominance; expression changed for good, for a while or by a trigger (night, sunlight, low health, zone); species from tags; race presets; transmission, mutation, heirs |
| Appearance | Looks recolour or replace parts of the player's skin and change their size |
| Forms | Shapes a player takes for a while, with an optional time limit and cooldown; a form can change the whole body to another of the game's models |
| Items and accessories | An item gives powers while held, worn as armour or in an accessory slot. Accessory slots (rings, necklace, whatever a mod registers) are extra equipment slots every player has |
| Scripted abilities | Abilities made of actions (damage, heal, effects, launch, push, projectiles, sounds, forms...) instead of code |
| Data packs | All of the above written as JSON files in the `packs` folder, as a second option to Java |
| Levels | Experience from signals (kills, quests, anything), levels, attribute points spent on attributes that raise traits, ranks that follow from the level |
| Classes and titles | Groups of options a player holds one of at a time; options can need unlocking |
| Daily quests | Quests that come to every player and start over each period, with a penalty for the unfinished |
| Shop | Offers paid with an energy used as a currency |
| Groups | Typed groups (party, pack, clan...) with ranks, invitations and requests, exile, alliances and friendly-fire rules, shared experience and signals, perks by level, rank, members online and members nearby |
| NPCs with powers | A creature template gives every NPC of a role a level, traits, abilities and tactics for using them in a fight |
| Reactions | Actions that run when a signal fires: quest rewards, death penalties, loot |
| Summons | Creatures a player captures from kills or is given, owns, and calls to their side |
| Progress | Skill trees bought with skill points; quests counted by signals |
| Kits | Grappling hook (pull or swing), powered flight (block breaking, hard landings), passing genes to who you look at |
| Screens | Slot HUD with an energy line, skill wheel (three rings), race picker for new characters, with the genes a race lets them choose |

## Commands

For everyone: `/hx-abilities`, `/hx-slot <slot> <ability>`, `/hx-wheel`, `/hx-status`, `/hx-races`,
`/hx-race-pick`, `/hx-genome`, `/hx-skills`, `/hx-buy <tree> <node>`, `/hx-quests`, `/hx-quest-start <quest>`,
`/hx-quest-claim <quest>`, `/hx-accessories`, `/hx-level`, `/hx-attr <attribute> <points>`, `/hx-choices`, `/hx-choose <option>`,
`/hx-shop`, `/hx-shop-buy <offer>`, `/hx-summons`, `/hx-summon <summon|none>`, `/hx-capture`, `/hx-group`, `/hx-group-select <group>`, `/hx-group-main <group>`, `/hx-group-create <name>`, `/hx-group-invite <player>`, `/hx-group-accept`,
`/hx-group-leave` and the owner's `/hx-group-kick`, `-exile`, `-transfer`, `-promote`, `-demote`, `-approve`,
`-ally`, `-unally <player>`, `/hx-group-open <on|off>`, `/hx-group-disband`, also `/hx-group-request <player>`, `/hx-equip <slot> <number>`, `/hx-unequip <slot> <number>`.

With `ofatech.helixcore.admin`: `/hx-grant`, `/hx-revoke`, `/hx-use <ability>`, `/hx-race <race>`,
`/hx-gene-express <gene> <active|dormant|suppressed>`, `/hx-gene-reveal <gene>`,
`/hx-gene-mutate <gene> <first> <second>`, `/hx-transmit <player> <gene>`, `/hx-heir <mother> <father>`,
`/hx-trait <trait> <value>`, `/hx-form <form|none>`, `/hx-xp <amount>`, `/hx-unlock <option>`, `/hx-summon-give <summon>`, `/hx-fit <slot>`, `/hx-points <points>`.

Flight breaks blocks only for players with `ofatech.helixcore.flight.break`.

Keys: Alt + Ability 4 ("Character", Alt+H on the default controls) opens the hub. "Ability slot 1" to "6", "Skill wheel" and "Accessories" have no default keys.
All are ControlCore key actions; change them in ControlCore's Keymaps tab.

## Trying it in a dev server

```
./gradlew runServer
```

This starts a server with ControlCore and HelixCore. HelixCore ships no content apart from one sample encounter, so there is little to see until
a content mod or a data pack is loaded. Follow [docs/first-run.md](docs/first-run.md).

HelixCore needs ControlCore 0.28.0 (not released yet) or later. With an older one the server starts without HelixCore, and its log says that the dependency
`OFATech:ControlCore` does not satisfy `>=0.28.0`.

## Building

```
./gradlew build -Pstrict
```

The build takes ControlCore from a sibling checkout at `../ControlCore-HytaleMod` (0.28.0 or later).

## Layers

`domain` (JDK and ControlCore's domain only) → `api` → `application` → `infrastructure` (`persistence` for JSON,
`platforms/hytale` the only place that touches Hytale classes). `ArchitectureTest` enforces this.
