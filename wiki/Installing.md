# Installing

## What you need

- Hytale server **0.8.0 or newer 0.8.x** (built against 0.8.3).
- [ControlCore](https://github.com/OFA-Tech/ControlCore-HytaleMod) with API **2.6.0** (ControlCore 0.22.0). If the
  server's ControlCore is older, HelixCore writes one log line and turns itself off; nothing else breaks.
- At least one content mod or [data pack](Data-Packs). HelixCore alone adds commands and screens but no powers.

## Getting the jar

There is no release yet. Build it from the repository:

```
./gradlew build
```

The jar is in `build/libs/`. The build expects ControlCore's repository checked out next to HelixCore's, at
`../ControlCore-HytaleMod` (tag `v0.22.0` or later).

## Installing it

1. Put the ControlCore jar and the HelixCore jar in the server's `mods/` folder.
2. Start the server. Each mod writes one line when it is enabled.
3. Bind the keys: only the character page has a default key, Alt + Ability 4 (Alt+H on the default controls). See [For players](For-Players).

## Where it keeps things

Everything is under `mods/OFATech_HelixCore/`:

| Path | Holds |
|---|---|
| `packs/` | Your [data packs](Data-Packs), read at start in name order |
| `groups.json` | Groups, their ranks, join times, main groups, alliances and bans. `groups.json.before-main-groups` is the copy made when a save from before main groups is first read |

What each player has (DNA, slots, skills, quests, level, class, accessories, summons) is saved with ControlCore's
player data. What NPCs have is never saved.

Back up `mods/OFATech_HelixCore/` and `mods/OFATech_ControlCore/` before updating.

## Permissions

| Node | Allows |
|---|---|
| `ofatech.helixcore.admin` | The admin [commands](Commands) |
| `ofatech.helixcore.flight.break` | Breaking blocks while flying fast with a flight ability that allows it |
| `ofatech.helixcore.construct` | Conjuring temporary blocks with a construct power |

## Trying it without a server of your own

In the repository, `./gradlew runServer` starts a server with ControlCore and HelixCore. HelixCore ships no
content: add a [data pack](Data-Packs) or a content mod to have races, powers and quests to try.
