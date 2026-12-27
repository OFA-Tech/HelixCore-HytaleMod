# Changelog

## Unreleased

- A summoned creature can be ridden only by the player who summoned it; before, anyone could. Not yet checked in game.
- Riding can also ask for trust (setting "Riding needs familiarity", off by default): the rider must be at least half familiar to the creature and not one it is hostile to, and is told which. Hytale's tamed horse, camel and ram remember nobody unless a pack gives them rules, so they are not asked. Not yet checked in game.
- Townspeople are now saved creatures, counted in the server's named-creature limit. Nobody owns them: they cannot be given, released, renamed, called, ordered or given gear. Mods find them through the individuals API.
- A townsperson who dies comes back as the same one, free and as soon as before. They remember what happened, so they may be hostile to whoever killed them.
- A townsperson whose home is broken still remembers when they move in again, and none is left behind in an unloaded area.
- A townsperson's name now shows over their head, unless it is longer than 32 characters or has signs a creature's name cannot, in which case the game's default stays. Mods read a townsperson's record with `api.homes().townsperson(residentId)`.
- A townsperson whose body is merely not loaded is no longer replaced by a second one. Missing bodies now count as gone after 30 seconds of looking; a death frees the bed as before.
- For admins: when a ride ends, the server log has one line with the creature's kind, how long it was ridden and the fastest sideways speed seen. Nothing limits or punishes speed. Rides with under 3 measured seconds write nothing.
- Only its owner, or a member of the group that owns it, can ride an adopted creature; anyone else is told why and put down at
  once. A creature nobody adopted is ridden as before. Mods can ask with `api.individuals().mayRide(...)`. Not yet
  tried in game.
- Camp files are saved in a newer format, so that a group can befriend a camp.
- A village with 4 finished huts and 16 members becomes a town (an admin switch, on by default; other mods can refuse with `CampRule.mayBecomeTown`). It stays a town, with up to 6 huts and 24 members (admin settings, never less than a village), building on four new corner plots, with twice the warrior places. The camp card says when a camp is a town. Switching towns off only stops new ones. This changes the camp file format again: an older HelixCore leaves a saved camp alone, so it is missing until you update again.
- A rank holder with the creatures right can befriend the camp they stand in with 20 berries (`/hx-tribe-befriend`) and part from it (`/hx-tribe-part`); an admin can end any tie (`/hx-tribe-untie`). One camp per group (a setting) and one per paying player. The camp's members count towards the group's creature limit. A group can end up over it (a lowered limit, a returning camp mod, an heir), and nobody is removed. The camp's card on the Home page has Befriend and Part buttons (Part asks first), names the group, and members of the group see it from anywhere. Other mods use `api.tribes()` to befriend, part, untie and list, are told of ties and their end, and can refuse one. The card also tells a visitor when their group is at war or allied with the camp's group, and tells members of that group the nearest 4 camps within 400 blocks (also `api.tribes().neighbours`). With the new setting "Camp warriors fight in group wars" (off by default, not timed on a server, not yet tried in game), a befriended camp's warriors attack war enemies who come within 16 blocks. An older HelixCore leaves such a file alone: that camp is missing until you update again.
- Admins can turn a whole group of abilities off for the server, with `/hx-ability-groups` or the "Abilities turned off" setting. The abilities stay owned and show as locked; switches that are on go off. Built-in powers are now in the groups Movement, Senses, Combat and Healing. Custom spells are not covered.
- "Choose one" offers: an admin can give a player a choice with `/hx-offer-give`, and the player takes or refuses it with `/hx-offer`. `helixcore:random-power` offers three built-in powers. The "Seconds to choose" setting counts only while the player is online. Data packs can add offers in `chooseOffers` and hand one out with the `offer` action. Mods use `api.offers()`.
- Mods: `api.forms().learned(player)` lists the forms a player's abilities can put them in. An ability written in code overrides `entersForm()` to appear.

### Changed

- HelixCore's HUD, notices and pages follow each player's ControlCore look (Grimoire, Blood Moon, Azure; anything
  else gets Grimoire or a content mod's look). An open page keeps its look until reopened.
- `/hx-theme` is deprecated and now saves ControlCore's default look. `HelixCoreApi.theme(...)` only sets the look of
  players with none of those three.

### Added

- Packs can list `hunters` in an area. A player at least 10 levels above the area's maximum may draw one
  registered hunter at their level. It targets that player and fights back if attacked. Visits stay out of
  protected land; players below the threshold get no HelixCore kill XP or standard NPC death drops.
  The margin and 30-minute cooldown are editable server settings, also exposed through `api.areas()`.

- Actions have a `CREATURES_AROUND` target (`creatures-around` in a pack): the creatures in range, never a player.
  A mod's `switch` over `Action.Target` needs it or a `default`.
- A ready-made power is on your Abilities tab, in `/hx-abilities` and in the ability pickers only once you own it
  (grant and revoke pickers keep them all). `api.abilities().listed(player)` answers the same for other mods.
- HelixCore ships six ready-made weaknesses (`sunburn`, `night-frail`, `water-sick`, `frost-weak`, `fire-weak`, `moon-mad`) and five powers (`second-wind`, `leap`, `shove`, `night-eyes`, `sense-life`) under `helixcore:` ids. Nobody has any of them unless a content pack or an addon grants one, so they change no one's play; a pack with the same id replaces a built-in.
- Quests and shop offers can need what a skill node needs, and any condition a power can use, such as night. Unmet
  ones are listed locked with the reason; a started quest and a bought item are never taken back. In code this is
  the new `Requirement.When`, so a mod's `switch` over `Requirement` needs a `default`.
- A data pack can name a race reset item: used with `/hx-read`, it opens the race page, and confirming a new race
  twice replaces race and genes and takes the item. Level, skills, creatures, groups and items stay.
- Admins set what an attribute gives with every point in it, with `/hx-attribute-max` or the API, without editing
  the pack.
- Another mod can carry data packs (races and everything else a pack holds) in its own `HelixCore/packs/` folder; they load at start.
- The centre of the skill wheel repeats the last power you used.
- `/hx-lineage` and a card on the Character tab show who sired you and whom you sired. Admins see anyone's with
  `/hx-lineage-of`. The API has `sire` and `sired`.
- A one-holder power can now allow several holders at once: `holders` in a data pack or in the API. One is still the
  default. Lowering the number takes it from nobody. After going back to an older HelixCore, only one holder is kept.
- An item an ability or shop gives to a player with a full bag now drops at their feet instead of vanishing.
- A bestiary chapter in ControlCore's Guide. A creature's page opens when it hurts you, you use it or you defeat it,
  and more shows once you defeat it. `/hx-bestiary` opens it. About 30 vanilla creatures are listed, data packs and
  mods add more, and admins unlock or lock entries with `/hx-bestiary-grant` and `/hx-bestiary-reset`.

- An admin can let radiation change a gene (off by default), for genes whose author allows it (`radiation` in a
  data pack), with `/hx-gene-restore` as the cure. It needs ScienceCore: its radiation sickness sets it off, medicine or an
  admin's clear prevents it, and ScienceCore's dose screen shows the warning.
- Other mods can add kinds of adopted creature: a name, an NPC role, whether and after how long a dead one returns, and whether its owner may release it. While such a mod is missing its creatures are kept and cannot be called, revived or given.
- With ScienceCore installed, races change the radiation a body takes (immune, resistant, weak or stronger, for
  each kind of radiation), and groups count where an admin lets sources hurt only where PvP is on. ScienceCore is
  optional.
- Creature gear can be used: `/hx-gear-list`, `/hx-gear-give`, `/hx-gear-take` and `/hx-gear-collect [--creature=name]`, buttons
  on the creature cards of the Summons and Group tabs, and `api.individuals()` calls. Items left on a released
  creature are collected by whoever may still collect them. Giving stays off by default until it has been tested
  in Hytale. A dead creature cannot be given an item, and a creature gets only an item's base power.
- An admin lists and settles the item moves a crash left for a creature's gear with `/hx-item-moves` and
  `/hx-item-settle`: `moved` writes the creature's record and closes the move, `not-moved` closes it without
  changing the gear. Creature gear is off by default (`helixcore:creature-gear`); what a creature already carries
  can still be taken or collected, and open moves still recover and settle.
- Cleanup mods can ask HelixCore which creatures it keeps (`api.individuals().keeps`), so they never remove pets,
  summons, townspeople, rivals or camp members.
- Constructs and breaking flight now ask ControlCore before changing a block, so claims and other mods that guard
  land are respected. Before, constructs could be built inside someone else's claim.
- Tribes: camps with a chief and members appear in new land, cut real trees, plant saplings again and build huts.
  On by default. Admins list, found, stop, start and remove them (`/hx-tribe-list` and the hub), and other mods use
  `api.tribes()`.
- Tribe camps grow: they pick ripe berry bushes, gain a member for 10 berries at most every 30 minutes (a wild
  creature of their own kind nearby joins first), and with 2 huts and 8 members become villages of up to 4 huts and
  16 members. A camp away from loaded land saves up its wait for one member, and no wood or food.
- Tribe camps learn from their own felling and building, and rebuild their huts bigger when a pack or mod gives their
  race bigger designs, with `campRaces` or `api.tribes().registerHuts`. A race with no `learningSpeed` learns as fast as
  its sure genes' `helixcore:training-gain` says, from 0.5 to 2. The camp card on Home shows what a camp knows.
  A rebuild takes down the old hut's blocks it does not use, and leaves what players placed, changed or claimed.
- Tribe camps of a pack or mod can have their own members and huts: a race names an NPC role and a hut prefab,
  with `campRaces` in a data pack or `api.tribes().registerLook`.
- Tribe camps pick berries as today: a Forager right on a rank decides who picks, the built-in Trork camp
  gives it to workers, it adds no food and costs the camp's work time. A camp without a Forager right, or
  without one alive, still picks, and the Home card names the forager with one line.
  A mod's `switch` over `TribeRank.Right` needs `FORAGE` or a `default`.
- `/hx-tribe-found --kind=id` founds a camp of any loaded kind. A kind can ask to be raised on new land too, with
  `newLand` in its data pack or `api.tribes().newLand`.
- Quest tracker: **Track** on a quest under way, or on a running contract on the Group tab, keeps it in a box on your
  screen with what to do next. One goal at a time, shared with other mods; the Home tab stops it. Also `/hx-track`.
- Personal rivals: a creature that beats a player can get a name, come back and grow stronger. Off until an admin
  switches them on.
- A hit on a player by a summon or an adopted creature follows the group rules of its owner, or of its group, as the
  owner's own hit would. Summons are not pointed at a player their owner cannot harm. Duels and non-aggression
  contracts count a creature's hit and kill as its owner's. A creature remembers the owner of what hurt it, a rival and an encounter count the
  owner as a fighter, and guard, bane and weakness judge the hit with the owner's values.
- Other players and their creatures hurt your summons and adopted creatures only where PvP is on and the group rules
  allow the fight.
- Mods can ask who answers for a creature, a player or a group, with `api.individuals().answererOf(entity)`.
- Mods can give weapon experience, read the held scroll, end cooldowns, select a group, track a goal, work with
  saved constructs (`api.constructs()`, `api.tracking()`) and list everything registered.
- Admins can list and release the named and adopted creatures of players who are not online.
- Every command that cannot be undone (kick, exile, hand-over, skill reset, revoke, ending a war, contract or rival
  and the like) now says what it would do and acts on the second use. So do changing race, taking a child's or
  another player's genes, stopping an encounter, showing a hidden membership, handing goods in to a contract and
  saving over a construct. Ending a bond in the hub asks twice too.
- Admins can clear a player's saved choice (class, title and the like), with a second press.
- An Info card tab in the hub shows the player you were looking at, or any player online you pick.
- A Spell tab in the hub composes your own spell from the parts you have learnt. Other mods can do the same with
  `api.spells()`.
- The race picker shows a swatch of the colour beside each choice that colours your eyes, hair or skin.
- The Summons tab and `/hx-summons` say each creature's health and place while it is out, and say when it is
  away, dead or in an unloaded area. `individuals().whereabouts(creature)` gives the same.
- One creature can be told to follow, stay, wander or protect, on its card, with `/hx-named-order` or with
  `individuals().order`. A new setting, off by default, makes calling a creature again wait.
- The race picker says what a race gives before you pick it: its stats, resistances and abilities, with what
  its species adds. Hidden genes are never listed. Also `api.genetics().gifts(race, choices)`.
- An Actions tab in the hub runs every command without typing it: pick the command, pick or type its values
  and press Run. Admin commands show only to those who hold their right.
- Danger ratings for MultiversalTale: traits and data-pack `stronger` entries decide whether a player is immune,
  resistant, weak or stronger against a danger of a place, and `stronger` gives passive bonuses while exposed.
- A server with no calendar of its own takes MultiversalTale's season of each world for `season:`.
- A named summon whose role is a registered creature keeps its level and what it remembers of players in its
  record, so a new body has them.
  They are saved in the background; a crash can lose up to 30 seconds of them, more if the disk was refusing writes.
- An age that grows per year (`yearDays` and `perYear` in `grows`) gives `min(most, perDay * days + perYear *
  whole years)`, whole years only, and `perDay` stays as it is. Admins set the year's length and a trait's yearly
  gain and cap with `/hx-age-year <age> <days|default>` and `/hx-age-gain <age> <trait> <gain> <cap|default>`:
  only ages that already grow per year can be changed, a trait cannot be added, and the pack is never written.
  HelixCore ships no such age.
- Adopted creatures: an admin makes a creature in the world someone's, or nobody's, with `/hx-adopt` or on the admin
  tab, after seeing what it is. It keeps its level and memory, can be named, and is made to stay out across a restart (not yet seen in game). Sending
  it away loses what its body carried, and says so first. A dead one is listed as dead; its record is kept.
- A dead adopted creature can be revived after a wait and for a price, both set by admins (10 minutes and 20 Life
  Essence). A revived creature drops nothing when it dies again. Admins revive for free.
- Adopted creatures can be given to a player or to a group, who must accept: `/hx-named-give`,
  `/hx-named-give-group` and `/hx-named-accept`, or the Summons tab. A group's creatures are on the Group tab, where
  the leader and ranks with the new `CREATURES` permission act on them; if the group ends they go to its last leader.
  Admins move a creature no player owns with `/hx-adopted-give`.
- Mods can give, group and tie creatures and keep their own fields on them through `api.individuals()`.
- Named summons: name one on the Summons tab or with `/hx-summon-name`, then call, send away, rename or release it.
  A name stays across calls and restarts. A creature's card shows its ties, and says when creatures are not being saved. Admins can take a name away. Mods use `api.individuals()`.
- Factions: groups that can go to war join into one side for wars and relationships.
- Wars: a group whose type allows it declares war, fighting starts after a warning, and it ends when both sides
  offer peace.
- Duels: two players agree to a fight nobody dies of.
- Homes: a closed room with a bed is your home, a house can ask for an invitation, and packs can have
  townspeople move into empty homes.
- Abilities and packs can add their own energies, shown as bars above six ability slots, each with its icon, key
  and cooldown.
- A skill wheel to read about your powers and use them.
- Combos: abilities used in the right order, in time, add a finisher.
- Discovery: a server can offer pools of abilities that a character comes to know.
- Forms: another shape you take for a while, with its own powers and ability slots.
- Evolving weapons: a weapon gains experience and unlocks stronger states you release for a while.
- Ability kits: a grapple to pull or swing with, powered flight with hard landings, and lifting and throwing what
  you look at.
- One-holder powers: only one player holds each at a time.
- Skill trees: a map of nodes bought with skill points.
- Standings such as karma, which deeds move up and down and which can open or close skill nodes.
- Quests and daily quests, with rewards, and a penalty for a daily one left unfinished. A quest can require other
  quests to be claimed before it starts (`requires`).
- Training drills: small games on a page that pay an energy.
- Travel to places you have found.
- Encounters: admins start and stop the game's encounters, and packs can reward those who fight and make their
  creatures grow with the number of players.
- Rites: draw a pattern of blocks and use its centre to work it.
- Constructs: powers build blocks that vanish again, and players can save shapes of their own.
- Abilities that are pressed or toggled, with cooldowns, energy costs and mastery, used with keys from the slots.
- Powers, given by genes, skill nodes, quests and other mods, and traits such as health, speed, flight, wall climbing
  and resistance or weakness per damage cause.
- Genetics: two alleles per gene with dominance, races picked by a new character, expression that can change, passing
  genes on, mutation and heirs. Looks recolour or change parts of the body.
- Items and accessories give powers while held, worn or put in the extra accessory slots.
- Levels, attribute points, ranks, classes and titles, and a shop.
- Groups (party, clan and more) with ranks, invitations, alliances and perks, and contracts between players and groups.
- Bonds between two players.
- Summons you capture or are given, and creatures of the game that fight with powers of their own.
- Reactions: things that happen on a signal, such as a quest reward or a death penalty.
- Data packs: abilities, races and the rest written as JSON files, without Java.

- A whole world can have a level range: a content pack sets it in `HelixCore/packs/*.json` under `areas`, and an admin
  sets or removes it with `/hx-area <world> <lowest> <highest>` and `/hx-area-remove <world>`. Only new wild creatures
  use the area's range. They keep that level even if the range is removed; new summons and camp members use their
  role's range. An admin's area wins over a pack's; removing it brings the pack's back. `/hx-area` saves even for an
  unloaded world and gives a warning. A bad entry in `areas.json` no longer hides the other areas or gets silently
  overwritten. The areas API refuses null or blank world names with `Areas.BadWorld`.

- Forms is a new page in ControlCore's Mod Hub: the forms your abilities can put you in, what each gives and whether it is ready.
- Traits, Quests, Bonds and Info card are also pages in ControlCore's Mod Hub. They only show for now; their buttons
  are still on `/hx-hub`.

### Fixed

- Speed traits and an admin's speed or jump setting no longer overwrite each other: ControlCore writes both, and
  HelixCore gives it one factor. All speed traits together reach five times at most. Needs ControlCore API 2.19.0.
- A speed is never below zero. A data pack that gives a negative value to a multiplied trait, such as
  `helixcore:move-speed`, is refused when it loads; the wiki examples now use 0.7 for 30% slower.
- A frozen player is no longer moved by HelixCore: their own pull, rope, thrust, travel and instance moves do
  nothing (a travel fee or instance price is kept), and other players' pushes and telekinesis leave them alone.
  Traits and flight no longer undo a freeze. A refused move now says `You are frozen and can't move.`
- A frozen player is refused a move ability before anything is spent. Mods and packs say that an ability moves its
  user with `movesUser`; one that does not say so is used as before.
- A frozen player cannot grab with telekinesis. A freeze lets go of their rope and of what they hold, without
  throwing it.
- A rival no longer arrives at or attacks a player at a protected spawn (a server claim) or in another player's
  claim; one already there leaves. In a player's own claim rivals come as before.
- Your summons no longer turn on a summon that hit you when your group's rules forbid you to harm its owner.
- Adopting a creature frees its place at its spawn point, so the point can spawn again. Kinds that leave on
  their own, such as Trork companion wolves, cave spiderlings and risen knights, can no longer be adopted.
- An item that ages into another keeps what other mods had saved on it.
- A paid move to an instance, or back, that does not happen now gives the price back.
- A data pack that names a cinematic shot other than `orbit`, `front` or `above` is now refused when it loads,
  instead of failing when the ability is used.
- A bed break or bed placement that a land claim or another mod refuses no longer ends or changes a home.
- `/hx-group-leave`, `/hx-group-disband`, `/hx-group-neutral` and `/hx-group-unally` ask before they act, as the
  Group tab does.
- A refused command or button answers in the player's language wherever that refusal has a translation.

- A rival reward is no longer lost when its player is away or leaves as the rival dies: it is kept in `rivals.json`
  and paid when they are next in a world, at most once.
- Bonds are saved in the background, so a slow disk no longer holds a world up.
- A bond that ended while the two were being measured could leave one of them with its powers.
- A creature that killed twice before being taken away could become two rivals.
- A shop offer, ability, scroll or rite whose only result was a summon, dismissal or capture that was refused now
  gives back what was paid and says why. Where it gave something else too, the price stays and you are told.
- A name with spaces works in commands when put in quotes; the quotes are no longer part of it.
- A press or command that fails now says so, and a late answer from the hub is no longer lost when its world closes.
- A name needs at least one letter or digit. `/hx-summon-name-reset` asks twice, and a mod's `resetName` is logged.
- The admin tab shows 20 named summons and searches by player or name.

- An item kept for a full inventory is no longer given twice when saving fails; the accessories page says how many are waiting, and `ItemsApi.waiting` lists them.
- Rivals are saved in the background, so hitting or healing near one no longer waits for the disk. A rival that dies is paid out once its end is saved.
- A mode can no longer be changed from the session of a player who has just left.
- Evolving a weapon checks again that the skill node it needs is still owned.
- HelixCore needs ControlCore 0.29.0 (not released yet) or later, so a late second disconnect no longer drops what
  a player who rejoined has. With an older ControlCore the server starts without HelixCore, and its log says that
  the dependency `OFATech:ControlCore` does not satisfy `>=0.29.0`.
- A rival appears, and the creature that became one is taken away, only once the rival is saved. While it cannot be
  saved, neither happens and the player is told.
- A player who gets no reward for a rival beaten for good, because they had a rival reward less than 20 hours ago, is
  told so.
- A notice or listener that failed when a bond or duel ended could cost the other player theirs, and leave them with the
  bond's powers.
- One failing action, signal or step of an affliction, age or bar no longer costs the others in the same round theirs.
- A reaction between marks in one world no longer makes the marks of other worlds wait.
- A summon press that could not be started no longer leaves your summons busy until you leave.
- Accessories: an item kept for you is no longer lost when you leave before it could be saved, and a failed hand-over can no longer give a second one. Taking one off is refused (NotSaved) when that cannot be saved.
- Summon names: invisible characters are refused, a name in single quotes is no longer mistaken for the one without, and a rename that comes in while you confirm a release or a name reset is no longer lost.
- The server could freeze when an ability was used while a skill node was bought.
- An ability that fails to say its cost or other facts is refused (`Ability.Failed`) and nothing is paid.
- A second try while the first is still being done is now refused: abilities (`Ability.Busy`), skill nodes
  (`Skills.Busy`), the shop (`Shop.Busy`), accessories (`Accessory.Busy`) and summons (`Summon.Busy`).
- A toggle whose state changed while it was being checked is refused (`Ability.Interrupted`).
- What cannot be saved is now said and not done: `Skills.NotSaved`, `Summon.NotSaved`, `Individual.NotSaved`,
  `Contract.NotSaved`. A shop offer that fails halfway says so (`Shop.Failed`).

### Changed

- `groups.json` now uses save format 4 to remember who last led each disbanded group. Only that leader
  can collect a released creature's gear once the group's end is saved. Older HelixCore versions cannot
  read the new groups file.

- Creature records are saved in a newer format. After going back to an older HelixCore, it leaves the records this
  one saved alone, so those creatures are not there until you update again.
- Contracts are saved in a newer format too. An older HelixCore leaves that file alone, so contracts and the items
  waiting in them are not there until you update again.

