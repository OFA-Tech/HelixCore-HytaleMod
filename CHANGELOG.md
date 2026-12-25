# Changelog

## Unreleased

### Added

- An Info card tab in the hub shows the player you were looking at, or any player online you pick.
- A Spell tab in the hub composes your own spell from the parts you have learnt. Other mods can do the same with
  `api.spells()`.
- The race picker shows a swatch of the colour beside each choice that colours your eyes, hair or skin.
- An Actions tab in the hub runs every command without typing it: pick the command, pick or type its values
  and press Run. Admin commands show only to those who hold their right.
- Danger ratings for MultiversalTale: traits and data-pack `stronger` entries decide whether a player is immune,
  resistant, weak or stronger against a danger of a place, and `stronger` gives passive bonuses while exposed.
- A server with no calendar of its own takes MultiversalTale's season of each world for `season:`.

### Fixed

- `/hx-group-leave`, `/hx-group-disband`, `/hx-group-neutral` and `/hx-group-unally` ask before they act, as the
  Group tab does.
- A refused command or button answers in the player's language wherever that refusal has a translation.

- Bonds are saved in the background, so a slow disk no longer holds a world up.
- A bond that ended while the two were being measured could leave one of them with its powers.
- A shop offer, ability, scroll or rite whose only result was a summon, dismissal or capture that was refused now
  gives back what was paid and says why. Where it gave something else too, the price stays and you are told.
- A name with spaces works in commands when put in quotes; the quotes are no longer part of it.
- A press or command that fails now says so, and a late answer from the hub is no longer lost when its world closes.

- An item kept for a full inventory is no longer given twice when saving fails; the accessories page says how many are waiting, and `ItemsApi.waiting` lists them.
- A mode can no longer be changed from the session of a player who has just left.
- Evolving a weapon checks again that the skill node it needs is still owned.
- HelixCore needs ControlCore 0.27.0 (not released yet) or later, so a late second disconnect no longer drops what
  a player who rejoined has. With an older ControlCore the server starts without HelixCore, and its log says that
  the dependency `OFATech:ControlCore` does not satisfy `>=0.27.0`.
- A notice or listener that failed when a bond or duel ended could cost the other player theirs, and leave them with the
  bond's powers.
- One failing action, signal or step of an affliction, age or bar no longer costs the others in the same round theirs.
- A reaction between marks in one world no longer makes the marks of other worlds wait.
- A summon press that could not be started no longer leaves your summons busy until you leave.
- Accessories: an item kept for you is no longer lost when you leave before it could be saved, and a failed hand-over can no longer give a second one. Taking one off is refused (NotSaved) when that cannot be saved.
- The server could freeze when an ability was used while a skill node was bought.
- An ability that fails to say its cost or other facts is refused (`Ability.Failed`) and nothing is paid.
- A second try while the first is still being done is now refused: abilities (`Ability.Busy`), skill nodes
  (`Skills.Busy`), the shop (`Shop.Busy`), accessories (`Accessory.Busy`) and summons (`Summon.Busy`).
- A toggle whose state changed while it was being checked is refused (`Ability.Interrupted`).
- What cannot be saved is now said and not done: `Skills.NotSaved`, `Summon.NotSaved`, `Individual.NotSaved`,
  `Contract.NotSaved`. A shop offer that fails halfway says so (`Shop.Failed`).
