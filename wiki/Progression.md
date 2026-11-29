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

`SkillTree` nodes cost skill points, may require other nodes, and give contributions for good.
`progress.addSkillPoints` pays points; levels and quests pay them too. Bought nodes are never taken away.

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
