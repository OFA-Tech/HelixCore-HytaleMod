# Levels, classes, quests and shop

`api.levels()`, `api.choices()`, `api.progress()` and `api.shop()`

All of these are counted by [signals](Signals) and pay in [contributions](Powers-And-Traits).

## Levels, attributes and ranks

Signals are worth experience. A full bar is a level; a level pays attribute points and skill points and fires
`level-up` and `level:<n>`.

```java
levels.configure(new Leveling(100, 100, 1.1, 3, 1));   // max level, first level's xp, growth, points per level
levels.reward("kill", 20);
levels.register(new Leveling.Attribute("mymod:strength", "Strength", 99,
        List.of(new Leveling.Attribute.Scaling("helixcore:strength", 0, 0.02))));
levels.register(new Leveling.Rank("mymod:rank-s", "S", 80, List.of()));
```

- **Attributes**: players put points in them, and each point raises traits. The bonus is
  `base + perPoint * points`; use a base of 1 for traits that multiply, such as move speed.
- **Ranks**: held from a level on, with what they give. A rank follows from the level and is never stored.
- **Milestones**: a `Leveling.Milestone` gives contributions from a level on. With a choice, only while that class
  or title is chosen: a class's skills unlocking at levels 55, 70 and 90.

## Classes, jobs and titles

A `Choice` is one option of a group (`class`, `title`, anything). A player holds one option per group at a time,
and it gives its contributions while chosen.

- `open` options can be chosen by anyone. The others need `unlock` first, for example an `Unlock` action bought in
  the shop or paid by a quest.
- Choosing fires `choice:<id>`; unlocking fires `unlock:<id>`.

## Skill trees

A `SkillTree` is a map of nodes bought with skill points. `progress.addSkillPoints` pays points; levels and quests
pay them too. Bought nodes are never taken away. A player opens a tree from the Skills tab of the character page
and sees its nodes with the lines between them; a tree larger than the window is moved through with four buttons,
so a tree can be as large as you like.

**A tree for every ability.** Give a tree the id of an ability and it is that ability's upgrades. There is no limit
on trees or on nodes: one general tree, and one large tree per ability, work side by side.

A node has:

| Part | What it does |
|---|---|
| `cost` | skill points for one rank |
| `requires` | nodes that must be bought first; the lines on the map |
| `gives` | what the player has from then on: abilities, trait bonuses, energies. Given again for every rank |
| `withRanks(n)` | it can be bought `n` times |
| `withExcludes(ids)` | a fork: once this node is bought those can never be, and the other way round |
| `withNeeds(list)` | what the player must be: a level, a karma, a class, a trait, a mastery |
| `withDescription`, `withIcon` | what the panel says and the picture on the node |
| `at(column, row)` | where it is on the map; left out, it goes one column after the nodes it requires |
| `withPrice(cost)` | an energy one rank also costs, such as a currency or the game's `mana` |
| `asGate()` | it buys itself as soon as it can be bought: a marker that a point was reached. Give it a cost of 0 |
| `asHidden()` | nobody sees or can buy it until `progress.reveal(player, tree, node)` or the `reveal` action |
| `withStats(lines)` | short facts shown in the panel, such as `Damage 8` or `Range 12 blocks` |

An upgrade of an ability is usually a trait bonus the ability reads: the node gives `mymod:bolt.chains` +1, and
the ability asks `powers.trait(player, "mymod:bolt.chains")` when it is used.

```java
progress.register(new SkillTree("mymod:melee", "Melee", List.of(
        new SkillTree.Node("strike", "Strike", 1, Set.of(), List.of(new TraitBonus("mymod:melee.power", 1)))
                .withRanks(3).withIcon("claw").withDescription("Hits harder with every rank."),
        new SkillTree.Node("heal", "Karmic Healing", 2, Set.of("strike"), List.of(new AbilityGrant("mymod:heal")))
                .withExcludes(Set.of("execute"))
                .withNeeds(List.of(new Requirement.InStanding("mymod:karma", 50, 100, "Good Karma"))),
        new SkillTree.Node("execute", "Execute", 2, Set.of("strike"), List.of(new AbilityGrant("mymod:execute")))
                .withNeeds(List.of(new Requirement.InStanding("mymod:karma", -100, -50, "Evil Karma")))),
        "mymod:strike"));                       // the ability this tree upgrades; leave out for a general tree
```

The requirements a node can carry: `Requirement.Level(min)`, `InStanding(standing, min, max, label)`,
`HasTrait(trait, min, label)`, `Chosen(choice, label)` (a class or title), `Mastery(ability, min, label)` and
`OwnsNode(tree, node, label)`, a node of another tree. The label is what the player reads, as "Requires Evil
Karma".

## Karma and other standings

A `Standing` is a value a player's deeds move up and down between two ends, starting at zero: karma, honour, a
faction's regard. `api.standings()`.

```java
standings.register(new Standing("mymod:karma", "Karma", -100, 100, List.of(
        new Standing.Rank("Infamous", -100, -50), new Standing.Rank("Hero", 50, 100))));
standings.reward("kill:Villager", "mymod:karma", -10);      // a signal moves it
standings.add(player, "mymod:karma", 15);                    // or your code does
```

The `standing` [action](Actions-And-Kits) moves one from an ability, an item or a reaction. A standing shows on the
Character tab with its value and rank. Nodes that need a range of it open and close as it moves, which is how a
good path and an evil path of one tree unlock different powers. A node already bought stays bought.

## Quests

A `Quest` has tasks, each a signal and a target count. `start` it, let signals count, and `claim` it when done for
its skill points and what it gives for good. Claiming fires `quest:<id>`, which a [reaction](Actions-And-Kits) can
pay further rewards on.

A quest can name other quests in `requires`: it can only be started once their rewards are claimed, and the Quests
tab and `/hx-quest-start` say which are missing. A quest already started keeps going. A repeating quest waits only
before it first comes to a player. A required quest that repeats stops counting as claimed each time it starts over.
A required quest that nobody registered, or a circle of them, is logged at server start and those quests cannot be
started.

**Track** on a quest under way keeps it in a small box on your screen: its name, the first open task with its count,
and a bar over all tasks. A running contract has the same button on the Group tab. There is one box, shared with other
mods, so tracking something else replaces it. Stop it on the Home tab or with `/cc-untrack`. It comes back after a
restart, and leaves when the quest is claimed or gone, or the contract ends. A daily quest that starts over before you
claim it stays, counted from zero.

## Daily quests

```java
progress.register(new Routine("mymod:daily", Duration.ofHours(24), penalty));
```

A routine makes a registered quest come to every player by itself and start over each period. A player who had
not finished it pays the penalty, a list of [actions](Actions-And-Kits), and `quest-failed:<id>` fires.

| Kind | Starts over |
|---|---|
| `Routine.daily(id, penalty)` | every day at the server's reset |
| `Routine.weekly(id, penalty)` | every Monday at the server's reset |
| `new Routine(id, period, penalty)` | every period, counted for each player |
| `Routine.repeatable(id, wait)` | the player starts it, and again once the wait after the claim is over |

The server resets at 00:00 UTC; admins change the zone and hour with the "Quest reset" settings. Finished but
unclaimed quests are claimed for the player when they start over. A player away for a whole period pays no penalty.
Gifts stay once claimed, and skill points are paid every time.

## Shop

An `Offer` has a price in an energy and a list of actions to run for the buyer. Buying fires `buy:<id>`.

The currency is an energy that starts empty:

```java
energies.register(new Resource("gold", "Gold", 1_000_000, 0).startingEmpty());
```

Give players access to it with an `EnergyAccess` contribution, and pay it out with `AddEnergy` actions.

## Not built in

Players reach these from the Character, Skills, Quests and Shop tabs of the hub, or with chat [commands](Commands).
There is no leaderboard, and a class cannot be limited to one holder per server.

## In a pack

`leveling`, `attributes`, `ranks`, `milestones`, `choices`, `trees`, `quests`, `routines` and `offers` in a
[data pack](Data-Packs).

### Respec

`api.progress().respec(player, treeId)` takes back every node of a tree a player bought, with what the nodes
gave, and returns the skill points they cost. Energy prices are not returned, hidden nodes stay revealed, and a
gate that can still open does so again at once. Sell it with the action `new Action.Respec(treeId)` (in a pack,
`{"do": "respec", "tree": id}`) from a shop offer or a quest; admins have `/hx-respec <tree>`.

## Progress the whole server shares

A **flag** belongs to the server, not to a player: a floor cleared, a seal broken, an age begun. Set one with
`api.flags().set("floor-1-cleared", true)` or the action `new Action.Flag("floor-1-cleared", true)` (from a boss
quest's reward, say). Anything can ask for it:

- a skill node, a weapon stage or any other requirement: `new Requirement.WorldFlag("floor-1-cleared", "Floor 1
  cleared")`, in a pack `{"flag": "floor-1-cleared", "label": "Floor 1 cleared"}`;
- a condition, for a gene trigger, a weakness or an `if`: `GeneTrigger.Condition.flag(name)`, in a pack
  `"when": "flag:floor-1-cleared"`.

When a flag goes from clear to set, every player online gets the signal `flag:<name>`, so a quest can count it.
Flags are kept in `flags.txt` in the mod's data folder. `/hx-flags` lists them; admins set them with `/hx-flag`.

## Travel between places found

A **waypoint** is a place a player can travel to once they have found it: a town's gate, a labyrinth's door.

```java
api.travel().register(new Waypoint("mymod:town-1", "Town of Beginnings", "", 120, 64, -30,
        Optional.of(new Cost("mymod:col", 50)), false));
api.travel().discover(player, "mymod:town-1");     // found: fires discover:mymod:town-1
api.travel().travel(player, "mymod:town-1");       // pays the fee and teleports
```

The world is the game world's name, or empty for the one the traveller is in. The last argument makes a place
known to everyone from the start. Find places with the action `new Action.Discover(id)`, from a quest, a zone's
trigger or an item, and travel with `new Action.Travel(id)`: a teleport crystal is an item whose ability does
that. Players also have the **Travel** tab of their character page, `/hx-places` and `/hx-travel <place>`. In a
pack: `"waypoints": [{"id", "name", "world": "", "x", "y", "z", "fee": {"energy": id, "amount": 50},
"known": false}]` and the actions `{"do": "discover", "waypoint": id}` and `{"do": "travel", "waypoint": id}`.

## Duels

A duel is a fight two players agree to, which nobody dies of: the blow that would have felled one of them
leaves them a point of health and ends it. `/hx-duel <player>` challenges, `/hx-duel-accept` begins, and
`/hx-duel-yield` gives up. A duel lasts five minutes at most, and leaving the server loses it. The winner gets
the signal `duel:win` and the loser `duel:loss`, for quests, standings and experience. Hits from anyone else are
not softened, and a duel changes nothing about whether the server allows players to hurt each other at all.

## Training drills

A **drill** is a minigame played on a page, for points that pay an energy: training points, ki, coin. There are
two games.

- **Timing**: a marker runs back and forth along a track; strike when it is on the lit cell. On it is perfect
  (2 points), one cell off is good (1).
- **Sequence**: a row of keys to press in order before the time is up; every round is one key longer. In half
  the time is perfect (2), in time is good (1), a wrong key is nothing.

```java
api.training().register(new Drill("mymod:weights", "Weights", Drill.Kind.TIMING, 5, 0, Duration.ofSeconds(3), "mymod:tp", 10));
api.training().register(new Drill("mymod:kata", "Kata", Drill.Kind.SEQUENCE, 4, 3, Duration.ofSeconds(6), "mymod:tp", 15));
```

When a play ends the drill pays its amount for each point, times the player's `helixcore:training-gain` trait
(a multiplier, 1 by default: give 2 from a weighted suit, a gravity room's zone or a teacher's perk). It also
fires the signals `training` and `training:<drill id>` with the points as the amount, so a quest can ask for
"score 20 points at Weights" and `leveling.xp` can pay experience for it.

Players start a drill from the **Training** tab of their character page or with `/hx-train <drill>`; an ability
or a reaction opens one with `new Action.Train("mymod:weights")`. Spend what a drill pays the usual ways: a
skill node's `price`, a shop offer, an ability's cost.

In a pack: `"drills": [{"id", "name", "kind": "timing" | "sequence", "rounds": 5, "size": 3, "time": 3,
"pays": {"energy": id, "amount": 10}}]` and the action `{"do": "train", "drill": id}`.

A strike is judged by where the marker is when the click reaches the server, so with a high ping the marker a
player sees runs behind; the good cells either side of the target are there to forgive it. The keys of a
sequence are buttons on the page, not the keyboard: a page cannot read keys.

## Recipes: things that need no new feature

- **Ammo**: an energy with `"perSecond": 0` is a magazine. The ability's `cost` takes one round; a reload ability,
  an item's `gives`, or a shop offer adds rounds with the `energy` action. Its bar shows on the HUD.
- **Stat points bought with training**: make a drill pay an energy such as `mymod:tp`, then give a skill tree
  nodes with `"price": {"energy": "mymod:tp", "amount": 50}`, `"cost": 0`, several `ranks`, and a trait in
  `gives`. Each rank bought is one more point of the stat.
- **A weighted suit or gravity room**: a form, an accessory or a zone-triggered gene that gives
  `helixcore:training-gain` 2 and `helixcore:move-speed` 0.7.
- **A counter**: `status` yourself `helixcore:guard` for a second, and react to the `hurt` signal with a `burst`.
- **A limited-use ultimate**: `"dailyUses": 1` on the ability, behind a meter threshold's `onReach`.

## Signals the game fires for you

Besides kills, levels, abilities and combos, HelixCore turns what the game announces into signals a quest,
a journey or a standing can count:

| Signal | When | Amount |
|---|---|---|
| `craft`, `craft:<item id>` | the player crafted a recipe | how many |
| `zone`, `zone:<zone name>` | they found a zone of the world | 1 |
| `pickup:<item id>` | they picked an item up | the stack |
| `drop:<item id>` | they dropped one | the stack |
| `respawn` | they came back to life | 1 |
| `swing`, `swing:<interaction id>` | they started the main attack of what they hold | 1 |

So "craft ten potions" is a task on `craft:Potion_Health` with a target of 10.

## Flags and standings the game shares

- A **flag** is also set as one of the game's own flags (level 1, or 0 when cleared), and a game flag above
  zero counts as set for us. The game's creatures and blocks can read ours, and ours theirs.
- A **standing** whose id is the id of one of the game's reputation groups moves that reputation by the same
  amount, in whole numbers, so the game's own creatures warm or cool to the player with it.

## The game's warps as places

A warp of the game, such as the one a teleporter block makes when a player sets it down, shows up as a place
to travel to with the id `warp:<warp id>`. It is its maker's: the maker can travel to it, and so can the
members of the maker's group and the guests of the maker's home. Nobody else sees it. Nothing has to be
registered and nothing is saved; a warp removed is gone from the list.

Known limit: the game keeps only the maker's name, so for group members and guests the maker has to be online.

## Nodes that cost items

A node of a skill tree can cost items on top of its skill points and its energy price:

```json
{"id": "awakening", "name": "Awakening", "cost": 3,
 "items": [{"item": "Ingredient_Crystal_Red", "count": 1}]}
```

They are taken from the inventory when the node is bought, all or none. A node that buys itself (`"auto"`)
asks for no items. From code: `api.progress().price(treeId, nodeId, items)`.
