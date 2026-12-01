# Plan: magic, alchemy, witchcraft and a living world

Written 2026-11-30. What HelixCore still lacks to carry mods like Iron's Spells 'n Spellbooks, the two Fullmetal
Alchemist mods, Enchanted: Witchcraft and Mushoku Tensei: The World of the Six Faces. Ideas only are taken from
them; none of their code or art.

Each phase ends in a releasable state: unit tests, an entry in `packs/helix-test.json`, a wiki section, and a
pass of `bash tools/boot_check.sh`. Phases 1 to 3 are the foundation the rest stands on.

## What is out of scope

World generation, cities, dungeons, structures, models, animations and cut scenes are content, not framework.
A content mod builds them; HelixCore gives it the systems below.

## Phase 1: items as costs and ingredients (done; nodes can cost items since 2026-12-01, journeys cannot)

*Needed by: all five. Size: small. Depends on: nothing.*

Today an ability costs an energy and nothing else. `PlayerItems` can already take and give items.

- **Item costs**: an ability, a tree node, a weapon stage or a journey can cost items as well as energy
  (`"items": [{"item": id, "count": 2}]`). Refused cleanly when they are missing.
- **`Action.TakeItem`** and a condition `has-item:<id>,<count>`.
- **Scrolls**: an item that uses an ability once and is consumed (`"scrolls": [{"item", "ability"}]`), with no
  need to own the ability.
- **Consumed gifts**: an equipped item whose gift is used up when it triggers, for a poppet that saves a life
  once.

Check: pure rules for "can pay / pay" with a fake inventory.

## Phase 2: rites (done; an ability can work a rite since 2026-12-01)

*Needed by: both alchemy mods, Enchanted, Mushoku Tensei's magic circles. Size: medium. Depends on: phase 1.*

A **rite** is a pattern of blocks in the world, optionally with items offered, that runs actions when it is
activated. It reuses the block reading built for homes.

- **Pattern**: blocks named by a word of their id, placed relative to a centre: a ring of radius 1 to 5, a
  square, or a list of offsets. `{"centre": "Chalk", "ring": {"radius": 2, "block": "Chalk"}}`.
- **Activation**: using the centre block, or an ability with `Action.Rite` while standing on it (the alchemist's
  clap). Using it with a wrong pattern says what is missing, as homes do.
- **Offerings**: items taken from the caster (phase 1), and optionally a requirement or condition (at night, a
  full moon, a flag of the server).
- **Result**: any actions, run for the caster, with the centre as the place.
- Signals `rite:<id>` for quests; a cooldown and a permission for the ones that change the world.

Check: pattern matching is pure and unit-tested on a fake grid; activation needs a look in the game.

## Phase 3: changing the world

*Needed by: both alchemy mods, Enchanted. Size: small to medium. Depends on: nothing; best after phase 2.*

- **`Action.Transmute`**: turns blocks named by a word into another block within a shape around the caster or a
  rite's centre, optionally for a time, after which they turn back. Same permission and crash-safe file as
  constructs.
- **Wards**: an area around a block or a whole home that acts on what enters it: keeps creatures out, hurts,
  gives a status. Placed by a rite, lasts a time or until its centre is broken.

Check: which blocks change is a pure function of a fake grid; the rest needs the game.

## Phase 4: reaching someone who is not in front of you (done 2026-12-01: link, curse, warded)

*Needed by: Enchanted (curses, voodoo dolls), Mushoku Tensei. Size: small. Depends on: phase 1 for the doll.*

- **Targets by link**: `Action.Target.LINKED`. A link is made by an action against whoever was last hit, or by
  naming an online player, and lasts a time. Statuses, damage and afflictions can then reach them.
- **Afflictions on others**: `Action.Afflict` takes a target, so a curse is an affliction someone else gave
  you, with its cure.
- A protection trait, `helixcore:warded`, that refuses links and curses, so there is a counter.

Check: pure, with fakes.

## Phase 5: elements that react (done 2026-12-01; every mark can react, so there is no "public" switch)

*Needed by: Mushoku Tensei, Iron's Spells. Size: small. Depends on: nothing.*

- **Shared marks**: a mark can be public, so that one player's "wet" feeds another's "cold".
- **Reactions**: two marks meeting on one target run actions and are spent: wet and cold freeze, oil and fire
  burst. `{"reactions": [{"marks": ["wet", "cold"], "do": [...]}]}`.

Check: pure, in the `Marks` class that already has tests.

## Phase 6: casting (done 2026-12-01 but for held casts; equipment upgrades are in; silent casting needed nothing)

*Needed by: Iron's Spells, Mushoku Tensei. Size: medium. Depends on: an in-game check for the last item.*

- **Cast time**: an ability with a wind-up that being hit can break, and a trait for casting faster.
- **Spell power and cooldown traits by school**, read by damage and cooldown rules, so gear and trees can raise
  one school.
- **Equipment upgrades**: an item in a slot has a level, raised for a cost (phase 1), each level adding to what
  it gives. Covers armor upgrades and weapon imbuement.
- **Silent casting**: an incantation that a mastery or a node makes unnecessary.
- **Held casts**: only if the game reports a mouse button being let go; `docs/first-run.md` says how to look.

## Phase 7: a world that moves

*Needed by: Mushoku Tensei. Size: large. Depends on: nothing; the parts are independent.*

- **Calendar** (done 2026-12-01; a character's age in years is left to the pack): years and seasons on top of the cycles that exist, a character's age, and events on a date that
  set a flag of the server.
- **Relationships with a townsperson**: a standing kept for each resident or NPC id, not one for the whole
  server, with what it unlocks.
- **Dialogue**: a page of lines and choices for an NPC, where a choice can roll a die against one of the
  player's attributes and lead to different actions.
- **Quests with endings**: stages, each with more than one way out, and a deadline after which the story moves
  on.
- **Rank duels against an NPC master**, and bounties as a quest against a named player.

## Phase 8: spells of one's own (done 2026-12-01, by command; no page yet)

*Needed by: Mushoku Tensei. Size: medium. Depends on: phases 2 and 5.*

A player composes a spell from parts they have learnt: an element, a shape (bolt, burst, wall), a strength. It
is saved as a personal ability, the way construct designs are saved, and costs what its parts cost.

## Phase 9: what the shonen mods need

*Needed by: DragonMine Z, Naruto Shippuden, Mine Piece (added 2026-11-30 after reading their pages). The parts
are independent of each other and of phases 1 to 8, except where said.*

- **Forms that cost to hold** (done 2026-11-30, without the mastery): a form with an upkeep per second, as released weapons have, that ends
  when it cannot be paid; and a mastery for each form that lowers the cost. Transformations in Dragon Ball
  drain ki.
- **Encounters** (medium): waves of creatures at a place, with a timer, stages, and rewards for those who took
  part; started by a timer of the server, an action or a rite. Covers Mine Piece's raids every twenty minutes,
  a timed boss room, and a saga fight. Sets a flag of the server when cleared.
- **Arena matches** (medium): a match several players join, with its own rules (no healing, no hunger), a
  winner, a ranking, and progress made inside it thrown away afterwards. Builds on duels.
- **Finding things** (small): a compass on the HUD toward a waypoint, a player or the nearest of an item, for a
  dragon radar or a sea compass.
- **Character creator** (medium): the race page grows the choices of hair, eyes, skin and aura colour that
  genes leave open, drawn as swatches. Only the choices the game lets a server change at run time.
- **Wishes** (small, after phases 1 and 2): a rite whose result is a page of choices, one of which the player
  takes. Seven items gathered, a dragon called, one wish granted.
- **Info card** (done 2026-12-01 as the command `/hx-info`; no page): a page about another player, opened by looking at them: race, rank, group, standing.
- **Quest tracker on the HUD** (small): the quest being followed and its next task.
- **Recruiting** (small): a creature becomes a summon by an action used on it while it lives, not only by
  killing it, for a crew that is scouted.
- **Held keys** (blocked): Naruto's wheel is held and let go, and its Susanoo grows while a key is held. Mouse
  buttons may be possible; keyboard keys are not reported being let go.

## Phase 10: what the Black Clover mods need

*Needed by: Clover Craft, Block Clover (both), Black Clover Republic (added 2026-11-30 after reading their
pages). Independent parts, small unless said.*

- **Spells that are discovered** (done 2026-11-30): a pool of abilities a character can come to know, with a chance to learn one
  on each use of another, raised by low health and by owning few. Today an ability is granted or it is not.
- **Rerolls** (done 2026-12-01, `Action.Reroll`) **and rarity** (not built): an action that rolls one gene again (a new grimoire, a new magic), and a rarity on an
  allele that the race page and the hub can show.
- **Countering magic** (done 2026-12-01: dispel, the reflect trait; pierce was there): actions that end what others made: `dispel` (statuses, marks and constructs in reach),
  a trait that turns a part of a hit back on the attacker, and a trait that makes the holder's hits ignore
  statuses given by abilities. Anti-magic, mirrors and seals are these three.
- **Copying** (done 2026-12-01, `Action.Copy`): an action that grants, for a time, the ability last used on the player or by their target.
- **A loadout for each form** (done 2026-12-01): the ability slots a player set while in a form come back when they enter it
  again, so each form has its own five skills.
- **Traps and portals** (after phase 3): a ward that waits for someone to step on it, and a pair of places that
  send whoever enters one to the other for a time.
- **Mounts** (medium): a summon the owner rides, steering it; needs a look at what the game allows.
- **More drills**: a third minigame kind for crafting-style play (cooking, forging), where the right items are
  picked in order.

- **Mixes that are weaker or stronger** (done 2026-12-01, `scales` on a species; the author decides): an option on a mixed species to scale what its bloodlines give (half
  of each, say), for servers that want a hybrid to trade depth for breadth.
- **Camera shake on a hit or a cast** (done 2026-11-30, `Action.Shake`), and **a cinematic cut** for an
  ultimate, from the game's camera sequences.

Already covered and needing nothing: magic attributes rolled at the start, hybrids with two magics, squads with
missions that refresh, several currencies, reputation and merit, titles, transformations opened by a meter,
spirit and devil bonds, charged spells, guilds and a quest board.

## What the game already has

`docs/hytale-capabilities.md` lists what was found in the server on 2026-11-30. It changes how several phases
should be built: wards, traps and thresholds on the game's trigger volumes and deployables; encounters and
raids on its encounter manager and instances; mounts on its mount components; finding things on its map
markers; the quest tracker perhaps on its own objectives. Hit-stop and screen effects other than camera shake
were not found.

## Order

1, 2 and 3 first: they unlock the alchemy and witchcraft mods together. Then 4 and 5, which are small. Then 6.
Phase 7 is the largest and stands apart; its parts can be taken one at a time. Phase 8 last. The parts of
phase 9 fit in anywhere: forms that cost to hold and encounters are the two worth doing early.

## What only a run in the game can settle

Rites, transmutation and wards all hang on block events and block writes that have never run with a player.
The first in-game run should come before phase 3 at the latest.
