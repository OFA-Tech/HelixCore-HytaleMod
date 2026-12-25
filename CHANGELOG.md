# Changelog

## Unreleased

### Added

- Named summons: name one on the Summons tab or with `/hx-summon-name`, then call, send away, rename or release it.
  A name stays across calls and restarts. Admins can take a name away. Mods use `api.individuals()`.

### Fixed

- The server could freeze when an ability was used while a skill node was bought.
- An ability that fails to say its cost or other facts is refused (`Ability.Failed`) and nothing is paid.
