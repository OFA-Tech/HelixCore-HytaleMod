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
- [How the code is laid out](docs/architecture.md)

## What it does

| Area | What it does |
|---|---|
| Abilities | Press and toggle abilities with cooldown, energy cost and mastery; six slots per player, used with keys |
| Combos | Sequences with a time limit per step and optional "perfect" windows; every press still does its own thing |
| Powers | Sources (genes, skill nodes, quests, your mod) give abilities, trait bonuses, species tags, energies and looks. What a player has is always the sum of their sources |
| Traits | Max health, mana and stamina, move speed, flight, fall immunity, water breathing, strength, second chance, mining haste, dark vision, wall climb, resistance or weakness per damage cause; your own |
| Energies | The game's Mana, plus registered ones (blood, rage...) with regeneration or drain; sources give or deny them |
| Genetics | Two alleles per gene with dominance; expression changed for good, for a while or by a trigger (night, sunlight, low health, zone); species from tags; race presets; transmission, mutation, heirs; who sired whom; radiation can change a gene (off by default, needs ScienceCore) |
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
| Named and adopted creatures | Summons that keep their name, and creatures of the world made someone's: a player's or a group's; a dead adopted one can be revived; other mods can add kinds |
| Bestiary | A chapter in ControlCore's Guide that opens creature by creature as you meet and defeat them |
| One-holder powers | Powers that only one player, or a set number, holds at a time |
| Quest tracker | One quest or contract kept on screen with what to do next |
| Personal rivals | A creature that beats a player gets a name, comes back and grows stronger; off until an admin switches it on |
| Tribes | Camps in new land that cut trees, replant and build huts, with ranks; packs and mods can add kinds |
| Progress | Skill trees bought with skill points; quests counted by signals, which can require other quests first |
| Kits | Grappling hook (pull or swing), powered flight (block breaking, hard landings), passing genes to who you look at |
| Factions, wars and contracts | Groups that can go to war join into factions, declare wars and sign contracts such as non-aggression |
| Duels and bonds | Fights nobody dies of; bonds between two players |
| Homes | A closed room with a bed is a home; packs can have townspeople move into empty ones |
| Standings and discovery | Values such as karma that open or close skill nodes; pools of abilities a character comes to know |
| Weapons, drills and travel | Weapons that grow with their wielder; training games that pay an energy; travel to places found |
| Encounters, rites and constructs | Rewards and scaling for the game's encounters; block patterns that work a rite; blocks that vanish again |
| Screens | Slot HUD with an energy bar for each energy, skill wheel (three rings), race picker for new characters, and a hub with a tab per area |

Two other mods are optional: MultiversalTale (danger ratings of places and seasons of worlds) and ScienceCore (races
answer radiation doses). HelixCore starts and works without them.

## Commands

Every command, and the screen that does the same, is listed in [docs/screens.md](docs/screens.md).

Flight breaks blocks only for players with `ofatech.helixcore.flight.break`. Constructs place blocks only for players
with `ofatech.helixcore.construct`, and the encounters admin tab needs `ofatech.helixcore.encounters`.

Keys: Alt + Ability 4 ("Character", Alt+H on the default controls) opens the hub. "Ability slot 1" to "6", "Skill wheel" and "Accessories" have no default keys.
All are ControlCore key actions; change them in ControlCore's Keymaps tab.

## Trying it in a dev server

```
./gradlew runServer
```

This starts a server with ControlCore and HelixCore. HelixCore ships little content of its own, Trork tribe camps in new land
and one sample encounter, so there is little more to see until a content mod or a data pack is loaded. Follow [docs/first-run.md](docs/first-run.md).

HelixCore needs ControlCore 0.29.0 or later. With an older one the server starts without HelixCore, and its log says that the dependency
`OFATech:ControlCore` does not satisfy `>=0.29.0`.

## Building

```
./gradlew build -Pstrict
```

The build takes ControlCore from a sibling checkout at `../ControlCore-HytaleMod` (0.29.0 or later). Without one it
downloads the released 0.29.0, which needs `GITHUB_ACTOR` and a `GITHUB_TOKEN` with `read:packages`. It also needs
ScienceCore, from `../ScienceCore-HytaleMod` or your local Maven repository.

## Layers

`domain` (JDK and ControlCore's domain only) → `api` → `application` → `infrastructure` (`persistence` for JSON,
`platforms/hytale` the only place that touches Hytale classes). `ArchitectureTest` enforces this.
