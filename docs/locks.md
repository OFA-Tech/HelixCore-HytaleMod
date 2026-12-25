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
