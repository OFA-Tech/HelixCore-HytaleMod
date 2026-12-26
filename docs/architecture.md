# Architecture

For work on HelixCore itself. Mod authors want [api.md](api.md).

## Layers

Packages under `net.ofatech.helixcore`. `ArchitectureTest` enforces the rules for `domain`, `api`, Hytale and ScienceCore.

| Package | Holds | May use |
|---|---|---|
| `domain.model`, `domain.ports` | Values, rules without state, and the interfaces to storage and the game | The JDK and ControlCore's domain |
| `api` | What other mods call; `api.kit` has ready-made abilities | `domain` and ControlCore |
| `application` | One package per feature: the services that implement the API, and the hub's tabs (`hud`) | No Hytale classes |
| `infrastructure.persistence` | JSON files, player values, data packs | |
| `infrastructure.platforms.hytale` | Systems, events, pages: the only place that touches Hytale classes | |
| `infrastructure.platforms.multiversaltale`, `.sciencecore` | The links to the two optional mods, each the only place that names its mod | |

`Main` wires the services by hand; there is no injector. It also registers the commands and the built-in content.

## Saved data

- Per player: one JSON value per feature, through ControlCore's player data (`PlayerValues`).
- Shared: one JSON file per feature in the mod's folder, written through ControlCore's `Save` (a temporary file,
  then a move). Older formats must keep loading (`OldSavesTest`).
- Frequent writes go through `BackgroundWriter`, so a world thread does not wait for the disk.

## Extending

Content is registered in tables shared with ControlCore (`Entries`), so two mods adding the same id are settled by
one rule and admins see both names. Data packs register the same types as Java code does.

## Threads

Service locks have a fixed order: [locks.md](locks.md). Listeners, notices and other mods' code run with no lock
held, with the exceptions written there.

## Tests

The test source set has no Hytale game classes. A decision that could go wrong lives in plain code and is tested;
the game calls that remain are rows in [in-game-checks.md](in-game-checks.md).
