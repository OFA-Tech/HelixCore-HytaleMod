# Changelog

## Unreleased

- For cleanup mods, `api.individuals().keeps(body)` also says yes for the body of a player who is online. Not seen in game.
- A pack or mod can stop new land from raising more camps of a race (`"newLand": false`); it keeps its own tribe. Not seen in game.
- A race's `home` can name another universe of MultiversalTale, while its "Other universes" setting is on. Not seen in game.
- Every race but the Trork has a kind of camp of its own, pack and addon races too: an admin founds one with
  `/hx-tribe-found --kind=people:<race id>`. The server setting "Race peoples" switches them off. A race's tribe takes ground with one-block steps and needs no trees, and both it and `/hx-tribe-found` look up to 64 blocks around for ground that will do (not seen in game). Every race also
  gets one tribe of its own on loaded land near a player, in its native world, outside the camp limit, also on land
  already explored. Without a role of its own a race's members are people: in the race's body when it is made from the
  player's, else looking like players, with a face, hair and clothes that are saved with them. For mods: `peoples()` and `registerPeople`. Not seen in game.
- New land also raises camps of the peoples native to a world, at most 4 peoples per world with the Trork among
  them (server setting "Peoples per world", 0 for all). Which ones depends on the world. Not seen in game.
- A race, from a pack or a mod, can name the game's villages that are its people's. They are recorded as its camps, and no other camp of that people is founded where the game has those villages. Not seen in game.
- People of a race's camp have the health their race is sure to add on top of their body's own. A race whose model a person cannot wear is named once in the server log. Not seen in game.
- A race's camp is called by the race's name. Not seen in game.
- A race's people stand up when they wake, instead of sliding about still lying down. Not seen in game.
- A race's only tribe that dies out is founded again after 7 game days. One an admin removed stays removed.
  Not seen in game.
- Fixed: the hub's Character page names a player's race when they have no species, and the Heritage skill node has a picture.
- In Portuguese and Spanish, the key tag of an ability slot with no key now shows the slot number instead of a cut word.
- Fixed: hovering a cell of the Skill wheel no longer locks the page while nothing has to change.
- Fixed: an unusual error behind a button on a HelixCore page now closes the page, not leave it loading.
- Any error while saving now counts as a failed save, not only a disk error: the screen says it is not being saved, the server log says so once until saving works again, the old file is left as it was, and naming or adopting tells the player that nothing was done.
- Fixed: the old hub's Skill wheel, Accessories and Close buttons and the Accessories page's headings were in English
  for everyone.
- Fixed: closing the race reset page and opening it again within 30 seconds let one press replace your race and use
  the item. A page now asks twice by itself.
- Fixed: the Accessories page asked for its slot picture by the wrong capitals.
- Fixed: a data pack's `homes` that is not an object is now reported, and an `items` entry that is refused no longer
  changes which slot its item fits.
- Fixed: a mod can track a contract by its id while another of the player's groups is selected.
- The Mod Hub's Forms page has a search box once you have learned more than twelve forms.
- Fixed: on a real server no creature record could be saved or read, so camps stayed half-founded and named or
  adopted creatures were not kept. A camp left half-founded is finished at the next start.
- Repeating quests changed, **also for routines with `every` that packs already use**: a quest finished but not
  claimed when it starts over is now claimed for you (before, the reward was lost); being away for a whole period
  costs no penalty (before, one on return); what a quest `gives` now stays after it starts over (before, it was
  taken back). While your progress cannot be saved, nothing starts over.
- Quests can be daily or weekly, starting over at a server time (00:00 UTC, weeks on Monday; admins can change the
  time zone and hour), or repeatable, started again after a wait the pack names (`"reset"`, `"repeatAfter"`).
- For mods: `Routine.daily`, `Routine.weekly` and `Routine.repeatable`.
- The game's own Trork villages are recorded as camps as their land loads, and listed with the other camps. The game
  keeps owning and respawning their villagers: HelixCore adds nobody and builds, fells and plants nothing there. An
  admin setting, "Native villages are camps", switches off the recording of new ones; those already recorded stay
  listed. A recorded village cannot be stopped, started or removed.
- With ScienceCore 0.3.1 or newer, the air of a zone nobody listed takes ScienceCore's shares of the Earth's air;
  without it HelixCore uses the same shares. Normal oxygen is now 0.2095 (before, 0.21): a pack or mod whose
  `Breath` asks for 0.21 would now drown its players in normal air, so ask for 0.2 or less.
- A Trork can unlock a human-like form for one skill point in the new Heritage skill tree, and switch with
  `/hx-human`. Switching waits 30 seconds between uses. If a respec takes the unlock back, you return to your
  true form.
- For mods: `api.appearance()` switches a player between their race's body and a human-like form.
- A Trork race: you wear the game's Trork body with a pair of tusks and have 13 less health.
- HelixCore ships its own race, Human, which carries no genes. A new player is asked to pick a race; someone who was
  already on the server is asked only when a pack or mod has a race, as before. A server that gets HelixCore and
  ControlCore together counts everyone as new. A picked Human can start over like any other race.
- A Camp trade card on the Home page sells the befriended camp's wood: 10 trunks for 10 berries, and the camp keeps
  100 trunks. Mods can do the same with `api.tribes().buyWood`, for a player standing in the camp.
- Camp raids. A player at war with the group that befriended a camp can take 10 of its wood while standing in it with none of its warriors within 16 blocks, from a "Camp raid" card on Home. Once a day for each camp, for all raiders together; the camp keeps 100 trunks. Villages cannot be raided, and there are no raids while camp warriors do not fight in group wars. Admins see each raid in History. Mods use `api.tribes().raid`.
- Camps learn two things. At 50 knowledge a new member costs 8 berries instead of 10, and at 150 a camp has one more
  warrior place. A camp that already knows enough gets both at once.
- A summon or rival kind whose creature wanders off by itself is refused, and the log says why.
- Dying drops a charging ability, free.
- In the Mod Hub, a button that would save your progress changes nothing and says so while progress cannot be saved. `/hx-hub` is unchanged.
- An All rivals page in ControlCore's Mod Hub for admins who may end rivals.
- The Character page in ControlCore's Mod Hub opens the skill wheel and the accessories.
- A Rivals page in ControlCore's Mod Hub, shown while rivals are on.
- A Constructs page in ControlCore's Mod Hub, with its buttons.
- A Weapons page in ControlCore's Mod Hub, with its buttons.
- A Spell page in ControlCore's Mod Hub, where each player picks and composes their own spell.
- A Travel page in ControlCore's Mod Hub, with its Go buttons.
- A Shop page in ControlCore's Mod Hub, with its Buy buttons.
- A Character page in ControlCore's Mod Hub, with its buttons to spend points and make choices.
- The Quests and Bonds pages in ControlCore's Mod Hub have their buttons: Start, Claim, Track and End.
- While a player's progress cannot be saved, the shop and paid journeys take nothing and say so (`Shop.NotSaved`,
  `Travel.NotSaved`), and the HelixCore pages of both hubs show a warning.
- Known limit: a server that crashes within 5 minutes of a purchase or journey can keep one half of it, such as the
  items without the price paid.
- Skills, Races and Training pages in ControlCore's Mod Hub, with their Open buttons.
- The Info card page in ControlCore's Mod Hub has its Look buttons.
- An Abilities page in ControlCore's Mod Hub: what there is, what is yours and the slot it is in.

## 0.1.0 - 2026-12-27

The first release, and an alpha.

- Hytale server 0.8.0 or newer 0.8.x (>=0.8.0 <0.9.0).
- Needs [ControlCore](https://github.com/OFA-Tech/ControlCore-HytaleMod/releases/tag/v0.29.0) 0.29.0 or later.
  ScienceCore is optional.
- **Not tried in a running game**, beyond what [the in-game checks](https://github.com/OFA-Tech/HelixCore-HytaleMod/blob/v0.1.0/docs/in-game-checks.md) tick, and none is ticked
  yet. Treat every feature as not working until you have seen it work.
- **Back up your server before you install or update it.**
- The Portuguese and Spanish texts have not been checked by a native speaker.

HelixCore is a framework: it gives other mods and JSON data packs the parts to give players powers. On its own it adds
commands, screens, Trork tribe camps in new land (on by default) and one sample encounter, but no powers for players.

### Powers and progression

- Genetics with races, alleles, mutation and heirs; powers and traits from genes, skill nodes, quests, items and
  accessories. Ready-made powers and weaknesses that nobody has until a pack or mod grants them.
- Abilities that are pressed or toggled, with cooldowns, energies, mastery, combos, forms, one-holder powers, discovery
  pools and evolving weapons. Admins can turn whole groups of abilities off.
- Skill trees, levels, attribute points, ranks, classes, titles, standings, quests, a quest tracker, training drills,
  "choose one" offers, a shop and ability kits (grapple, flight, telekinesis).

### Creatures and the world

- Named summons and adopted creatures that keep their level and memory, can be ordered, geared (off by default), given
  away, revived and, by their owner, ridden. A bestiary in ControlCore's Guide.
- Tribe camps that build, grow into villages and towns, and can be befriended by a group.
- Personal rivals (off by default), encounters, constructs, rites, reactions, travel, homes with townspeople, and level
  ranges for areas and whole worlds.

### Players together

- Groups with ranks, alliances, perks and factions, wars, duels, bonds and contracts.
- Hits by your creatures follow your group's rules, and count only where PvP is on.

### Screens and admin

- A hub and HUD in ControlCore's looks, pages in the Mod Hub, a skill wheel, and commands that ask twice before
  anything that cannot be undone.

### For mod and pack authors

- A Java API ([guide](https://github.com/OFA-Tech/HelixCore-HytaleMod/blob/v0.1.0/docs/api.md)) and data packs
  ([guide](https://github.com/OFA-Tech/HelixCore-HytaleMod/blob/v0.1.0/wiki/Data-Packs.md)). The API may change before 1.0.

[All the guides](https://github.com/OFA-Tech/HelixCore-HytaleMod/blob/v0.1.0/wiki/Home.md)
