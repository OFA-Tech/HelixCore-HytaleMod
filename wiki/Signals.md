# Signals

A signal is a name, a holder and an amount: "this happened to them, this many times". Quests count signals,
levels and groups turn them into experience, and reactions run actions on them. Nothing else connects those
systems, so anything that fires a signal works with all of them.

## What HelixCore fires

| Signal | When | Amount |
|---|---|---|
| `kill` | the holder killed something | 1 |
| `kill:<NPC role>` | it was an NPC of that role | 1 |
| `kill:player` | it was a player | 1 |
| `kill-level` | it was a [creature](Creatures-And-Summons) with a level | that level |
| `species:<id>` | the player's species settled on that race | 1 |
| `death` | the player died | 1 |
| `hit` | the player hit something | 1 |
| `hurt` | somebody hurt the player | 1 |
| `harmed` | something else did, such as a fall or fire | 1 |
| `ability:<id>` | an ability was used | 1 |
| `combo:<id>` | a combo was completed | 1 |
| `form:<id>` | a form was entered | 1 |
| `use`, `use:<NPC role>` | the player used an NPC and nothing stopped it, or a mod dealt with it | 1 |
| `give`, `give:<item>` | an NPC took items from the player | how many |
| `talk`, `talk:<NPC role>` | a dialogue with an NPC said so | 1 |
| `level-up` | a level was gained | 1 |
| `level:<n>` | level n was reached | 1 |
| `quest:<id>` | a quest was claimed | 1 |
| `quest-failed:<id>` | a daily quest ran out unfinished | 1 |
| `choice:<id>` | a class, title or other option was chosen | 1 |
| `unlock:<id>` | an option was unlocked | 1 |
| `buy:<id>` | a shop offer was bought | 1 |
| `capture:<id>` | a summon was captured | 1 |

## Firing your own

From code, `progress.signal(...)`; from an ability or a reaction, the `Signal` [action](Actions-And-Kits). Name
them `yourmod:what`.

## Using them

| To | Use |
|---|---|
| count toward a quest | a quest task: a signal and a target count |
| pay experience | `levels.reward(signal, xp)` |
| pay group experience | `groups.reward(signal, xp)` |
| count for group members nearby too | `groups.share(signal, radius)` |
| run actions | `api.actions().on(signal, actions)` |
| run your own code | `api.signals().listen(modId, signal, listener)`: it hears who, how much and why, but cannot change it |

All of these but the last can be written in a [data pack](Data-Packs): `quests`, `leveling.xp`, `groups` and `reactions`.
