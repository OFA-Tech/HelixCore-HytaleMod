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

## Daily quests

```java
progress.register(new Routine("mymod:daily", Duration.ofHours(24), penalty));
```

A routine makes a registered quest come to every player by itself and start over each period. A player who had
not finished it pays the penalty, a list of [actions](Actions-And-Kits), and `quest-failed:<id>` fires.

## Shop

An `Offer` has a price in an energy and a list of actions to run for the buyer. Buying fires `buy:<id>`.

The currency is an energy that starts empty:

```java
energies.register(new Resource("gold", "Gold", 1_000_000, 0).startingEmpty());
```

Give players access to it with an `EnergyAccess` contribution, and pay it out with `AddEnergy` actions.

## Not built in

Menus for these are chat [commands](Commands), not pages. There is no leaderboard, and a class cannot be limited
to one holder per server.

## In a pack

`leveling`, `attributes`, `ranks`, `milestones`, `choices`, `trees`, `quests`, `routines` and `offers` in a
[data pack](Data-Packs).
