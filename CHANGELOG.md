# Changelog

## Unreleased

### Added

- Named summons: name one on the Summons tab or with `/hx-summon-name`, then call, send away, rename or release it.
  A name stays across calls and restarts. Admins can take a name away. Mods use `api.individuals()`.

### Fixed

- An item kept for a full inventory is no longer given twice when saving fails; the accessories page says how many are waiting, and `ItemsApi.waiting` lists them.
- Rivals are saved in the background, so hitting or healing near one no longer waits for the disk. A rival that dies is paid out once its end is saved.
- The server could freeze when an ability was used while a skill node was bought.
- An ability that fails to say its cost or other facts is refused (`Ability.Failed`) and nothing is paid.
- A second try while the first is still being done is now refused: abilities (`Ability.Busy`), skill nodes
  (`Skills.Busy`), the shop (`Shop.Busy`), accessories (`Accessory.Busy`) and summons (`Summon.Busy`).
- A toggle whose state changed while it was being checked is refused (`Ability.Interrupted`).
- What cannot be saved is now said and not done: `Skills.NotSaved`, `Summon.NotSaved`, `Individual.NotSaved`,
  `Contract.NotSaved`. A shop offer that fails halfway says so (`Shop.Failed`).
