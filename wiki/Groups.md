# Groups

`api.groups()`

Parties, packs, clans, covens. A player can be in several groups, one of them their main group. A group has a type (its rules), a rank per
member, experience from what its members do, and perks its members share.

```java
groups.register(new Group.Type("pack", "Pack", 0, List.of("beta", "alpha"), true, true, 7));
groups.reward("kill", 5);                 // a member's kill is worth 5 group experience
groups.share("kill", 48);                 // and counts for members within 48 blocks too
groups.register(new Group.Perk("mymod:pack-bonus", "Pack Bonus", Optional.of("pack"), 1, 0, 3, 64, "alpha",
        List.of(), List.of(new Scaling("helixcore:strength", 0, 0.05)), 5));   // +5% per beta near the alpha
```

## Types

A `Group.Type` sets, in order:

| Field | Meaning |
|---|---|
| id, name | `pack`, "Pack" |
| size limit | zero for none |
| ranks | from the lowest to the owner's. New members get the lowest |
| friendly fire | whether members can hurt each other |
| allies protected | whether members of allied groups are spared too |
| absent days | after how many days offline an owner loses the lead; zero for never |
| per player | how many groups of this type one player can be in; zero for no limit. Left out, it is one |
| war | whether groups of this type can go to war. A party cannot |
| permissions | the lowest rank that has each permission. Left out, everything is the owner's |

`Group.Type.PARTY` is always there, and is what `create(owner, name)` founds.

### What ranks may do

A type can trust ranks with parts of running the group. The rank named and every rank above it may do it; what the
type does not name stays with the owner.

| Permission | Allows |
|---|---|
| `INVITE` | inviting players |
| `ANSWER` | seeing and answering requests to join |
| `KICK` | kicking and exiling members below one's own rank |
| `RANKS` | promoting and demoting members below one's own rank, never up to it |
| `RELATIONS` | making and ending relationships, war and peace included |
| `CONTRACTS` | offering, signing, withdrawing and cancelling [contracts](#contracts) |
| `EDIT` | opening the group to requests, or closing it |
| `CREATURES` | renaming, calling, sending away and releasing the group's creatures, and accepting one offered to the group |

Handing over the group and disbanding it are always the owner's. `may(player, groupId, permission)` tells whether a
player may do something. A member whose rank is too low gets `Group.NoPermission`.

## Joining and leaving

- **Invitation**: `invite`, then `accept` within a minute.
- **Request**: a group made `open` takes requests (`request`), and the owner answers (`answer`).
- **Leaving**: when the owner leaves, the best-ranked member takes over; among equals, the one who joined first. The last member leaving ends the group.
- **Kick and exile**: `kick` with a ban bars the player from that group for a while. They are refused with
  `Group.Refused` and are not told why.
- `promote` moves a member one rank up or down. The owner's rank is only given by `transfer`.
- `disband` ends the group and its relationships, wars included.

## Several groups and the main one

A player can be in one group of each type, unless the type says otherwise, and in five groups in all. Joining past
those limits is refused with `Group.AlreadyInOne` (the type's limit) or `Group.TooMany` (the limit in all).

The first group a player joins is their main one. `main(player, groupId)` changes it, once every 24 hours;
`mainByAdmin` changes it at any time. Losing the main group makes the one they have been in longest the main one, except [during a war](#the-main-group-during-a-war).
Leaving every group and joining again does not get around the 24 hours.
`of(player)` gives the main group, `all(player)` every group with the main one first, and `find(groupId)` any group.

Every call that acts for a player also exists with a group's id after the player: `invite(owner, groupId, invited)`,
`leave(player, groupId)` and so on. Without the id it acts on their main group. A player can have invitations from
several groups open at once: `invitations(player)` lists them, and `accept(player)` takes the newest.
`requests(owner, groupId)` lists who asked to join.

`onChange(listener)` tells your mod when a player joins or leaves a group and when their main group changes. The
listener runs after the change, on a thread of its own.

Admins set the limits and the share in ControlCore's settings, under HelixCore, Groups: `helixcore:groups-per-player`,
`helixcore:other-group-bonus` and one `helixcore:group-limit-<type>` for each type.

## Secret membership

Some kinds of group let members stay secret. None of the built-in ones does; a pack or another mod adds such a kind
with `"secret": true`. A secret member:

- is not named or counted to players outside the group, while members of the group see them;
- gets no bonus from that group and counts for no bonus of the others;
- cannot be the group's owner, whose name is public, and cannot hide their main group;
- is shown again by choosing the group as the main one or by receiving the lead, also when the game hands the lead on
  because the owner left or stayed away.

The game never makes a hidden group someone's main group by itself. An invitation to someone who is already in too many
groups looks like any other; only the invited player learns why joining failed.

Hide with `/hx-group-hide <group>` or on the Group tab, and show again with `/hx-group-show <group>`. Making a hidden group your
main one asks first.

Not everything can be hidden: somebody may notice that a hit between two players does nothing. Admins and other mods on
the server see every member.

## Alliances

Two owners who both call `ally` for each other ally their main groups; with group ids, the groups named. The chat
commands go from the group you selected to the other player's main group, or to the one named with `--group=<name>`,
and their answer names both. When one of the other player's groups has offered yours an alliance, the command accepts
that offer instead, whichever group it came from; with several offers it lists them. `protectedFrom(attacker, target)` answers
whether one may not hurt the other; HelixCore takes that damage away itself. Sharing any group without friendly fire
protects; an alliance counts between main groups only.

A summon or an adopted creature hits as its owner would, and a group's creature as a member of that group would.
Summons are not pointed at a player their owner cannot harm.

Another player, or their creature, hurts a player's summon or adopted creature only where PvP is on in that world and
the groups let them harm the owner; otherwise the damage is taken away. The owner's own hits, wild creatures, and
creatures of a group or of nobody are as before.

## Partners and rivals

Two groups are one thing to each other at a time: partners, allies, rivals, or neutral. A new relationship takes the
place of the old one. `relations(groupId)` lists them.

- `offer(player, groupId, otherGroupId, kind)` offers a partnership or an alliance, or accepts the same offer from the
  other side. An offer of one kind does not accept another. `offers(player, groupId)` lists the open ones.
- `benefits(player, groupId, otherGroupId, ticked)` sets what a group shares with a partner. Only what both ticked
  counts. `ONLINE` lets members see who is online on the other side, through `partnersOnline(player, groupId)`.
  `SIGNALS` passes shared signals on to members near them whose main group is the partner; the copy earns no group
  experience.
- `rival(player, groupId, otherGroupId)` needs only one side, and only that side can end it. It changes nothing about
  who can hurt whom.
- `end(player, groupId, otherGroupId)` ends a relationship. `unally` ends only an alliance.
- `onRelation(listener)` tells your mod what was made and what ended, after it is saved.

Players do all of this with [commands](Commands#groups) or in the hub's Group tab, which has a card for each
relationship, open offer and thing shared. Buttons show only for who has the `RELATIONS` permission. Members of both
sides who are online get a toast when a relationship is made or ends and when a war's fighting starts, and whoever
joins the server during a war of their main group is told who the enemy is.

The commands reach only groups with a member online, because they name a player. Offers, peace included, are lost when
the server restarts.

## Factions

Groups that can go to war can join into a faction. It acts as one side in wars and relationships, and only the members
of its leading group decide those. Members of its groups cannot hurt each other, unless a type has friendly fire. A
group cannot join or leave during a war. When only one group is left, the faction ends and that group takes over its
wars and relationships. The Group tab of the hub shows your faction and the offers to your group, with buttons to join and to leave. Both are
pressed twice, and the card says what ends. `/hx-faction-invite <player> <name>` offers a faction (the name is not used
when your group is in one already), and `/hx-faction-accept`, `/hx-faction-leave`, `/hx-faction-remove` and
`/hx-faction-lead` do the rest. Admins end a faction on the All groups tab or with `/hx-faction-end`; they are told first
which wars that ends. Faction refusals are said in English, Portuguese or Spanish, following the player's game language.

When the leading group leaves, is disbanded or is gone after a restart, the group that has been in the faction longest
takes the lead. Of groups that joined at the same moment, the one with the lowest id takes it.

## War
`war(player, groupId, otherGroupId)` declares war, in place of what the groups were to each other. Both types must
allow war. The fighting starts after a warning, 24 hours unless an admin changed it, and `onRelation` tells of
`FIGHTING` then. Two groups at war can become nothing else until there is peace (`Group.AtWar`).

`harm(attacker, target)` names what decides whether one player can hurt another. The first that fits does:

| Rule | When | Can they hurt each other |
|---|---|---|
| `WAR` | their main groups are at war and the warning is over | as the server's rules say, even when they share a group |
| `SHARED_GROUP` | they share a group without friendly fire | no |
| `SHARED_FACTION` | their main groups are in one faction and neither type has friendly fire | no |
| `ALLIED` | their main groups are allied and both types protect allies | no |
| `SERVER_RULES` | anything else | as the server's rules say |

War only takes the protection of groups away. It never switches PvP on where the server or the world has it off.

A war ends when both sides call `peace`, when either group ends, or when an admin ends it with
`endWarByAdmin(relationId)`. The two are neutral afterwards. `wars()` lists every war.

Admins set the rules in ControlCore's settings, under HelixCore, Groups: `helixcore:wars` (switching it off ends every
war), `helixcore:war-warning-hours` (0 to 168) and `helixcore:wars-declared`, how many wars a group can have declared
at a time (one unless changed, zero for no limit).

### The main group during a war

From the declaration on, members of either group cannot change their main group (`Group.MainLocked`); only
`mainByAdmin` can. This holds while any of their groups is at war.

Whoever leaves or loses their main group in that time has none until every war their groups were in has ended. They
take no side, get no group bonuses, and a group they join meanwhile does not become their main one. They are told why
in chat and in the Group tab, and again each time they join the server. Then the group they have been in longest
becomes the main one. `waiting(player)` gives the wars they wait for.

## Contracts

Agreements between two groups that the server judges by itself. Players use the `/hx-contract` [commands](Commands) and
the hub's Group tab, mods use `api.contracts()`. There are three kinds, and mods can add more:

- **Non-aggression** (`Contract.NON_AGGRESSION`): the groups do not fight. Either can leave a deposit.
- **Delivery** (`Contract.DELIVERY`): one group pays, the other brings goods, in as many visits as it needs. The
  supplier can leave a deposit too.
- **Hired fighters** (`Contract.HIRED_FIGHTERS`): one group pays the other to defeat a number of members of a third
  group. That group is not told.

- **Offer**: `offer(player, groupId, otherGroupId, offer)`. It counts once both groups `sign`, the offering one too. An
  offer not signed by both in time expires. A group can have three offers open to the same other group.
- **Before that** either group can `withdraw`. **After it** a contract is cancelled only when both ask to `cancel`, or
  by an admin with `cancelByAdmin`.
- **It ends well** on its end date, 1 to 90 days after both signed, or for a delivery when the last goods come in.
- **A delivery is broken** when goods are still missing on the end date.
- **Non-aggression is broken** when a member kills a member of the other group, when a group declares war on the other, or when a
  group disbands. Only a player's main group counts. Killing someone who struck first breaks nothing, and neither does
  a duel. A fight is over after 30 seconds without a hit.

Two ways around non-aggression exist, and the game says so before you sign: a player can join a group, make it their
main one and kill to break the contract on purpose, and a member who leaves their group before killing breaks nothing.

Members who may sign contracts get a toast for each offer, signature and ending, and when they join while items wait.
Every member can read the contracts. `/hx-group-war` says which contract a war would break and which deposit is lost.

### Items in contracts

Payments, deposits and goods are off until an admin switches on `helixcore:contract-items` (Contracts with items). Leave
it off: whether items survive a server crash has not been tested in game yet.

- `handIn` takes the stack in the player's hand, at most what is still owed. Worn items are refused.
- Payment and deposits come first, then both groups sign. Every hand-in clears the signatures, so nobody signs for
  something they have not seen.
- When the contract ends, everything it held waits for the group that gets it until a member who may sign contracts
  uses `collect`. If that group is gone, its last owner collects it.

| How it ends | Payment | Goods | Deposit |
|---|---|---|---|
| Fulfilled | to the supplier | to the payer | back to who left it |
| The supplier breaks it or disbands | back to the payer | back to the supplier | to the payer |
| The payer disbands | to the supplier | back to the supplier | back to the supplier |
| Non-aggression is broken | | | to the group that kept it |
| Cancelled, or not signed in time | back to the payer | back to the supplier | back to who left it |

Switching items off stops new offers, signatures and hand-ins. Contracts that are already open still end and pay out, and
everything can be collected. A delivery that reaches its end date while items are off is cancelled, not broken.

### When the server stopped in the middle of an item move

The move stays on record, is named in the server log at the next start and is listed by `/hx-item-moves` and in the hub's
"All groups" tab, for admins. Nothing repeats it. When the player joins, their file shows whether the items moved, and only
that answer is accepted. Before that an admin can answer too, but a wrong answer loses or doubles the items, so it is better
to wait. The answer goes into the server log, and into the contract's history if the items were being handed in. Until then
that player cannot move other contract items. Mods use `unfinishedMoves` and `settle`.

### Rules for every contract

Two groups at war cannot agree on non-aggression (`Contract.AtWar`). When the server cannot save, every change is
refused with `Contract.NotSaved`. If items had already left your bag, the contract gets them later. `onChange` tells of every step. Ended contracts stay listed for 90 days.

Admins set two rules in ControlCore's settings, under HelixCore, Groups: `helixcore:contract-offer-days` (7 unless
changed, 1 to 30) and `helixcore:contracts-open`, how many contracts a group can have offered or signed at a time (10
unless changed, zero for no limit).

## Perks

A `Group.Perk` gives contributions to members while its conditions hold. It can need:

- a group type;
- a group level;
- a number of members online;
- a number of members nearby, within a radius;
- a rank.

Only the main group's perks count in full. An admin can let the other groups give a share of their number bonuses
(none by default). Abilities, looks and on/off traits only ever come from the main group.

A perk can also grow with each member nearby, up to a cap. `loners(gives)` sets what players in no group have, such as
a lone wolf's penalty.

## Shared progress

- `reward(signal, xp)` makes a member's signal worth experience for their main group. `configure(leveling)` sets the curve;
  `level(group)` reads the level.
- `share(signal, radius)` also fires the signal for the members near them, over all their groups: a kill that counts
  for the whole party. Each hears it once. Their copy earns group experience only if they have the same main group.
- The action target `GROUP` reaches the other members of all the holder's groups in range: a roar that strengthens the pack. See
  [Actions and kits](Actions-And-Kits).

## What is saved

Groups, ranks, join times, main groups, relationships, bans and who waits out a war are saved in `groups.json`. Invitations, requests and offers are not. An entry
that cannot be read is named in the log, counted on the admins' card in the All groups tab, and stays in the file with
its relationships, so it can be repaired. Who waits for one of those wars keeps waiting. A wait that cannot be read is
kept too, and its player gets a main group once every war there was at the start is over. When the file is protected, for
example because a newer HelixCore made it, the Group tab says that groups are not being saved.

A change counts at once and is written to the file a moment later. A normal server stop writes everything. If the server
crashes or loses power first, the latest changes are lost: a group just disbanded is back, a member just removed is a
member again, a war just declared was never declared. While saving fails, that is every change since it began. Nothing
is paid out or moved because a group is gone until its end is in the file.

Every failure
comes back with a code starting with `Group.`.

## Left to your mod

HelixCore gives the pieces, not these rules: leadership duels and votes, a group's type following what its leader
is, costs paid from a shared pool, codes of conduct, and NPC members.

## In a pack

`groupTypes`, `groupPerks` and `groups` in a [data pack](Data-Packs). The commands are on the
[Commands](Commands) page.
