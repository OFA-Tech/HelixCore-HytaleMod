# Named, adopted and group creatures

Not published yet: this page stays out of `wiki/`, and its branch is not pushed or merged, until a lawyer has looked at it. Nothing here has run in the game.

## Players

You can give a summon a name, on the Summons tab of the hub or with `/hx-summon-name`. A named summon has its own
cards there: call or send away, rename, and release. Releasing asks twice; it deletes the name, and you keep the
summon. An admin can take a name away. Calling the kind also calls a named one that is away once the others are out,
and /hx-summon none sends named ones away too.

- Summons are counted per kind. An owner can give one a **name**, which makes it a record of its own that keeps
  the name across calls and restarts (`api.individuals()`). If its role is a registered creature, it also keeps its level.
  It has no equipment of its own, and there are
  no orders such as follow or guard.
- A creature an admin adopts is a record too, and can be given to a player or a group (commands below). A
  group's creatures are on the Group tab; give its ranks `CREATURES` in the pack to let them act on them.

| Command | What it does |
|---|---|
| `/hx-named` | Lists your named summons, and how many of each kind have no name. Put a name with spaces in quotes: `"Old Rex"`. A name in single quotes, such as `'Rex'`, is looked for as typed first |
| `/hx-summon-name <summon> <name>` | Gives one unnamed summon of that kind a name, up to 32 characters (a rare letter counts as two) |
| `/hx-named-call <name>` | Calls a named summon to your side |
| `/hx-named-away <name>` | Sends a named summon away |
| `/hx-named-rename <name> <new-name>` | Gives it another name |
| `/hx-named-release <name>` | Deletes its name and record for good; you keep the summon, without a name. Use it twice within 30 seconds |

`<name>` is the name, or the first 8 characters of the id when two of yours share a name.

The `hx-named` commands also act on a creature an admin adopted for you. Until you name it, it is called by its kind
and the first 8 characters of its id, such as `"Boar 1a2b3c4d"`. Sending it away, or calling it from somewhere else,
asks first: it comes back as a new body, so what the old one carried is lost. Releasing it leaves it in the world as a
wild one if it is loaded.

An adopted creature can change owner; a named summon cannot.

| Command | What it does |
|---|---|
| `/hx-named-give <name> <player>` | Offers it to a player. The first use asks; use it again within 30 seconds to make the offer |
| `/hx-named-give-group <name> <group>` | Offers it to a group you are in. **It cannot be taken back**. When two of your groups share the name, use the group's id |
| `/hx-named-accept <player>` | Accepts what that player offers you, or your group |

An offer waits 60 seconds, and you have one open at a time. A creature offered to a group is accepted by its leader or a rank
with `CREATURES`. They can also rename, call, send away and release the group's creatures with the `hx-named` commands; a release by
someone other than the leader is told to the leader.

## Group permission

| Permission | Allows |
|---|---|
| `CREATURES` | renaming, calling, sending away and releasing the group's creatures, and accepting one offered to the group |

## For admins

| Command | What it does |
|---|---|
| `/hx-summon-name-reset <player> <name>` | Takes a summon's name away. Use it twice within 30 seconds. The server log says who did it |
| `/hx-adopt <owner>` | Adopts the creature you look at for a player, or `nobody`. The first use shows its kind and level; use it again within 30 seconds to adopt that one |
| `/hx-adopted` | Lists the adopted creatures that nobody owns |
| `/hx-adopted-release <name>` | Releases one that nobody owns. Use it twice within 30 seconds |
| `/hx-adopted-give <name> <to>` | Gives a creature no player owns (nobody's or a group's) to a player, a group or `nobody`, without an accept. Use it twice within 30 seconds. A name that means more than one is refused and listed with ids; `<to>` takes an id |

## Saved files

`individuals/` holds named summons and adopted creatures. `forgotten-by-creatures.json` holds who creatures must forget.

## For mods

`HelixCoreApi.individuals()`; see [api.md](api.md).

## Changelog lines held back

- A named summon whose role is a registered creature keeps its level in its
  record, so a new body has it.
  It is saved in the background; a crash can lose up to 30 seconds of it, more if the disk was refusing writes.
- Adopted creatures: an admin makes a creature in the world someone's, or nobody's, with `/hx-adopt` or on the admin
  tab, after seeing what it is. It keeps its level, can be named, and is made to stay out across a restart (not yet seen in game). Sending
  it away loses what its body carried, and says so first. A dead one is listed as dead; its record is kept.
- Adopted creatures can be given to a player or to a group, who must accept: `/hx-named-give`,
  `/hx-named-give-group` and `/hx-named-accept`, or the Summons tab. A group's creatures are on the Group tab, where
  the leader and ranks with the new `CREATURES` permission act on them; if the group ends they go to its last leader.
  Admins move a creature no player owns with `/hx-adopted-give`.
- Mods can give, group and tie creatures and keep their own fields on them through `api.individuals()`.
- Named summons: name one on the Summons tab or with `/hx-summon-name`, then call, send away, rename or release it.
  A name stays across calls and restarts. A creature's card shows its ties, and says when creatures are not being saved. Admins can take a name away. Mods use `api.individuals()`.
- A name needs at least one letter or digit. `/hx-summon-name-reset` asks twice, and a mod's `resetName` is logged.
- The admin tab shows 20 named summons and searches by player or name.
- Summon names: invisible characters are refused, a name in single quotes is no longer mistaken for the one without, and a rename that comes in while you confirm a release or a name reset is no longer lost.
