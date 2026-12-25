# Lock order

For work on HelixCore itself. A thread may take a second service lock only in this order:

| Holds | May then take | Never the other way round, checked by |
|---|---|---|
| `ContractService` | `GroupService` | `ContractLocksTest.askingForTheContractLockUnderTheGroupLockFails` |
| `HomeService` | `FlagService` | `LockOrderTest.theFlagsLockIsTheInnermostSoItTellsAndAsksWithNoLock` |

As far as reading the code shows, every other service lock is held alone. The small locks of stores, writers and `Fights` are innermost and call nobody.

- Powers, signals, notices, listeners, other mods' code and anything that waits for a world thread run after the
  lock is released. Two exceptions only queue work: `NoticeService` and `RivalService` removing a body.
- `ProgressService` and `AbilityService` never hold one another's lock.
- Under a lock a service may still ask `EnergyService` whether a player has or is denied an energy, `PowerService`
  for a trait, and whether a player is present: these read concurrent maps and take no lock.

A new pair goes into this table with its test in `LockOrderTest`.

## Which services write to disk under their lock

A player's own values are only put into ControlCore's memory, which it writes on a timer, so saving them under a
lock is cheap. These write a server file while they hold their lock:

| Service | File | When |
|---|---|---|
| `FlagService` | `flags.txt` | a flag changes (actions, a beaten encounter, a command) |
| `HomeService` | `homes.json` | a home is made or removed, guests or residents change |
| `BondService` | `bonds.json` | a bond is made, ends or reaches a stage |
| `UniqueService` | `uniques.tsv` | a one-holder power changes hands |
| `CreatureMemoryService` | `forgotten-by-creatures.json` | a player is forgotten by creatures |
| `ContractService` | `contracts.json` | a contract changes; hits and kills never take this lock |

Groups and rivals are written in the background. Creature records are written outside the summons' lock.

## The rivals' lock

`healed` waits for this lock on a world thread, so nothing slow may be called under it. What is called today:

| Where in `RivalService` | What is called | Why it does not wait |
|---|---|---|
| `killed`, `made` | save, clock, random, rival kind | save only queues; the kind is a plain record, so no mod code runs |
| `tick` (also paying owed rewards) | settings switch, `facts.online` | config read; server player lookup |
| `look`, `send` | the player's rival choice, `online` | read from memory |
| `arrive` | save, `world.remove` | removal only queues work |
| `hurt`, `removed`, `left`, `end` | save, `world.remove` | the same |
