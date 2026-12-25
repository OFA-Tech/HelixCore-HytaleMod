# Installing

## What you need

- Hytale server **0.8.0 or newer 0.8.x** (built against 0.8.3).
- [ControlCore](https://github.com/OFA-Tech/ControlCore-HytaleMod) with API **2.7.0** (planned for ControlCore 0.23.0; no released
  ControlCore has it yet). If the
  server's ControlCore is older, HelixCore writes one log line and turns itself off; nothing else breaks.
- ControlCore **0.27.0** or later is better, though not required. Hytale can tell of one disconnect twice. With an
  older ControlCore, a late second one that arrives after the player has rejoined can drop the powers and other state
  of their new session, until they rejoin again.
- At least one content mod or [data pack](Data-Packs). HelixCore alone adds commands and screens but no powers.

## Getting the jar

There is no release yet. Build it from the repository:

```
./gradlew build
```

The jar is in `build/libs/`. The build expects ControlCore's repository checked out next to HelixCore's, at
`../ControlCore-HytaleMod` (0.23.0 or later).

## Installing it

1. Put the ControlCore jar and the HelixCore jar in the server's `mods/` folder.
2. Start the server. Each mod writes one line when it is enabled.
3. Bind the keys: only the character page has a default key, Alt + Ability 4 (Alt+H on the default controls). See [For players](For-Players).

## Where it keeps things

Everything is under `mods/OFATech_HelixCore/`:

| Path | Holds |
|---|---|
| `packs/` | Your [data packs](Data-Packs), read at start in name order |
| `groups.json` | Groups, their ranks, join times, main groups, alliances and bans |
| `homes.json`, `bonds.json` | Homes, and bonds between players |
| `contracts.json`, `rivals.json` | Contracts between groups, and rivals |
| `individuals/`, `forgotten-by-creatures.json` | Named summons and adopted creatures, and who creatures must forget |
| `flags.txt`, `uniques.tsv`, `constructs.tsv` | The server's flags, who holds each one-holder power, and conjured blocks still standing. They hold JSON; the names are from older versions |

What each player has (DNA, slots, skills, quests, level, class, accessories, summons) is saved with ControlCore's
player data. What an ordinary NPC has is not saved with a player; named
summons, adopted creatures and rivals are in the files above.

Every save has a version number. When a new HelixCore reads an older save, it upgrades it and first keeps a copy, for
example `groups.json.v0`. To go back to the older HelixCore, stop the server and put that copy back under its old name.
A save made by a newer HelixCore is left untouched and nothing is saved over it. ControlCore's Health page lists such
saves, damaged ones and the copies.

Back up `mods/OFATech_HelixCore/` and `mods/OFATech_ControlCore/` before updating.

## Permissions

| Node | Allows |
|---|---|
| `ofatech.helixcore.admin` | The admin [commands](Commands) |
| `ofatech.helixcore.flight.break` | Breaking blocks while flying fast with a flight ability that allows it |
| `ofatech.helixcore.construct` | Conjuring temporary blocks with a construct power |
| `ofatech.helixcore.encounters` | Starting and stopping encounters, by command or in the hub's Encounters tab |
| `ofatech.helixcore.rivals` | Listing, sending and ending rivals, by command or in the hub |

## With MultiversalTale

HelixCore works the same without it. If the server also runs MultiversalTale, a player's emergency call in space goes
to the online members of all their groups (not to allied groups), and a player who can fly is not treated as stranded.

A player can fly if they are flying, have the trait `helixcore:flight`, or have an ability that gives flight and can be
used now, after its cooldown, or once its energy has come back. An ability that is refused, used up for the day, or
missing its items does not count. An admin can switch the link off in the server settings.

## Trying it without a server of your own

In the repository, `./gradlew runServer` starts a server with ControlCore and HelixCore. Apart from one sample encounter, HelixCore ships no
content: add a [data pack](Data-Packs) or a content mod to have races, powers and quests to try.
