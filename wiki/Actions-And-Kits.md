# Actions and kits

`api.actions()` and `api.movement()`

## Actions

An `Action` is one thing that happens, written as data instead of code. Actions with a target reach `SELF`, the
living thing `LOOKED_AT`, every living thing `AROUND` the holder, only the creatures around them (`CREATURES_AROUND`,
`creatures-around` in a pack; never a player), or the other members of their `GROUP` in range.

| Action | Does |
|---|---|
| `Damage`, `Heal` | hurts the targets, or gives health back |
| `Regard` | changes what [creatures that remember](Creatures-And-Summons#creatures-that-remember) think of the player |
| `Effect` | puts one of the game's entity effects on the targets |
| `Launch` | throws the holder along where they look and upwards |
| `Push` | pushes the targets away; a negative speed pulls them in |
| `Projectile` | shoots one of the game's projectile configs |
| `Particles`, `Sound`, `Animation` | shows or plays one of the game's own |
| `AddEnergy` | adds to an energy; negative takes away |
| `Bonus` | a trait bonus for a while |
| `EnterForm`, `LeaveForm` | see [Forms](Forms-And-Items) |
| `Xp`, `Unlock`, `GiveItem` | experience, a class or title, one of the game's items |
| `Summon`, `Dismiss`, `Capture` | see [NPCs and summons](Creatures-And-Summons) |
| `EnterInstance`, `LeaveInstance` | sends the player into a new copy of one of the game's instance worlds, or back |
| `Signal` | fires a [signal](Signals) |

The fields of each are listed under "Actions" in [Data packs](Data-Packs).

## Scripted abilities

`ScriptedAbility` is an ability made only of actions:

```java
abilities.register(new ScriptedAbility(api.actions(), new ScriptedAbility.Spec("mymod:shockwave", Activation.PRESS)
        .cooldown(Duration.ofSeconds(8))
        .cost(new Cost("mana", 30))
        .onUse(List.of(new Action.Damage(Target.AROUND, 5, 8), new Action.Push(Target.AROUND, 5, 12)))));
```

Every ability in a data pack is a scripted one. From your own ability's code, `api.actions().run(player, actions)`
runs a list.

## Reactions

Actions that run for a holder whenever a signal fires for them: quest rewards, a death penalty, gold per kill.

```java
api.actions().on("quest:mymod:daily", List.of(new Action.Xp(150)));
```

## Instances

`EnterInstance` names a folder under `Server/Instances/` in an asset pack. How long an instance lives is set in
the instance's own world config. A dungeon is built from this action plus [creatures](Creatures-And-Summons) and
quests.

## Moves that depend on the moment

`Action.If` does one list of actions or another, by something true of the player right now. It is how one key is
a dive in the air and a sweep on the ground, or a finisher only below half health.

```java
new Action.If(
        GeneTrigger.Condition.moving("airborne"),
        List.of(new Action.Launch(0, -30), new Action.Damage(Action.Target.AROUND, 5, 14)),      // dive
        List.of(new Action.Damage(Action.Target.AROUND, 3, 6)));                                  // sweep
```

Any condition works: the ways of moving (`airborne`, `sneaking`, `sprinting`, `swimming`, `flying`, `gliding`,
`climbing`, `sliding`, `falling`), `healthBelow`, `inSunlight`, `atNight`, `inZone`, `nearBlock`, `nearItem`,
`moonPhase`, and `and`, `or`, `not` of them. In a pack:
`{"do": "if", "when": "airborne", "then": [actions], "else": [actions]}`, with `when` written as in a trigger and
`not:<when>` for the opposite. An `if` inside a `then` works, for more than two cases.

## Moves that take time

`Action.Repeat` does a list of actions several times, a beat apart: a barrage, a volley, a pulse. `Action.After`
does one after a wait: the blast that follows the wind-up.

```java
new Action.Repeat(12, Duration.ofMillis(120), List.of(new Action.Damage(Action.Target.LOOKED_AT, 4, 2)));   // ORA ORA
new Action.After(Duration.ofSeconds(1), List.of(new Action.Damage(Action.Target.AROUND, 6, 20)));
```

A repeat runs 1 to 40 times, at least 50 milliseconds apart; a wait is up to a minute. Each run aims again, so a
barrage follows where the player looks. In a pack: `{"do": "repeat", "times": 12, "every": 0.12, "actions":
[...]}` and `{"do": "after", "delay": 1, "actions": [...]}`. Nothing stops a repeat once it has begun, not even
the player's death; keep them short.

## Marks and statuses

**Marks** are stacks one move builds on a target and another spends. A mark belongs to the fighter who placed
it, so two players marking the same enemy do not feed each other, and it fades a while after the last stack.

```java
new Action.Mark(Action.Target.LOOKED_AT, 12, "mymod:thunder", 1, 5, Duration.ofSeconds(10));   // build one, up to 5
new Action.Burst(Action.Target.AROUND, 8, "mymod:thunder", 4, 6);                              // 4, plus 6 a stack
```

`Burst` hurts every target in reach and takes its stacks: the base damage, plus the damage for each stack that
target carried. For stacks on yourself that build as you fight and fade when you stop, use a
[meter](Powers-And-Traits).

**Statuses** are trait bonuses a move puts on its targets for a while. With the traits HelixCore knows, they are
what gates a fight:

| Status | Give the target |
|---|---|
| Silence: cannot use abilities | `helixcore:silenced` 1 |
| Root: cannot move | `helixcore:move-speed` 0 |
| Stun | both of the above |
| Slow, weaken | `helixcore:move-speed` 0.5, `helixcore:strength` -0.3 |
| Invulnerable: takes no damage at all | `helixcore:invulnerable` 1 |
| Guard: stops whole hits from other fighters | `helixcore:guard` 1 to 5 |
| Guard break: a hit that gets through | `helixcore:pierce`, at least the guard |

```java
new Action.Status(Action.Target.LOOKED_AT, 10, "helixcore:silenced", 1, Duration.ofSeconds(3));
new Action.Status(Action.Target.SELF, 0, "helixcore:guard", 3, Duration.ofSeconds(2));         // a block
new Action.Status(Action.Target.SELF, 0, "helixcore:pierce", 4, Duration.ofSeconds(1));        // then strike
```

A guard of 3 stops every hit from a fighter whose pierce is under 3, and lets a hit through whole from one whose
pierce is 3 or more: give a technique its attack priority by raising the user's pierce for a second before its
damage. Only players and the creatures that hold powers can carry a status, the newest of the same trait
replaces the older, and time is counted in whole seconds, so a status lasts at least one.

In a pack: `{"do": "mark", "target": "looked_at", "range": 12, "mark": id, "stacks": 1, "max": 5, "time": 10}`,
`{"do": "burst", "target": "around", "range": 8, "mark": id, "amount": 4, "perStack": 6}` and
`{"do": "status", "target": "looked_at", "range": 10, "trait": id, "value": 1, "time": 3}`.

## Constructs, telekinesis, suits and trails

Powers made of something conjured, not of the body.

**Constructs.** The `construct` action builds blocks in a shape in front of the player, and they vanish again:

```java
new Action.Construct(Action.Shape.WALL, "Rock_Crystal_Green", 3, Duration.ofSeconds(20));
```

| Shape | What it builds |
|---|---|
| `WALL` | a wall two blocks ahead, as wide and as high as the size |
| `PLATFORM` | a square floor under the feet |
| `BRIDGE` | a walkway two wide ahead, three times the size long, at foot level |
| `PILLAR` | a column two blocks ahead |
| `DOME` | a hollow half sphere around the player |

The size goes from 1 to 6 and a construct stays two minutes at most. It only fills empty space, and when its time
is up only the blocks that are still its own are taken away, so it cannot break anything or remove what a player
built into it. A player needs the permission `ofatech.helixcore.construct`; without it the action does nothing.
For a construct that fights, such as a conjured beast, use a [summon](Creatures-And-Summons).

**Constructs players design.** A player can also make their own. They build a shape out of any blocks, stand two
blocks in front of it, and run `/hx-construct-save <name> <size>`: the shape of what is in the cube of that size
ahead of them is saved, without its materials. They keep up to 8, of up to 512 blocks each, and choose one on the
Constructs tab of their character page. The `design` action then builds the chosen one, out of the power's block:

```java
new Action.Design("Rock_Crystal_Green", Duration.ofSeconds(30));
// in a pack: {"do": "design", "block": "Rock_Crystal_Green", "time": 30}
```

Only the shape is kept, so a blueprint of a gold statue conjures a statue of hard light, never gold. Use a block
of your own that drops nothing when broken for constructs: a conjured block that drops itself could be mined for
free material.

**Telekinesis.** `grab` lifts the creature or player the player looks at and holds it in front of them wherever
they look; `hurl` throws it the way they look. What is held follows at 30 blocks a second at most and is let go
if it dies or is dragged more than 40 blocks away. Sweeping the aim just before letting go throws it the way of
the sweep, and anything thrown at 12 blocks a second or more is hurt by the first wall or ground that stops it.
Grabbing what another player holds takes it from them, and members of the holder's own group and its allies
cannot be lifted. As a ready-made toggle ability:

```java
abilities.register(new TelekinesisAbility("mymod:telekinesis", api.movement(), 20, 4, 25));
// reach 20 blocks, held 4 blocks in front, thrown at 25 blocks a second
```

Switching it on grabs, switching it off throws. It moves creatures and players, not blocks.

**Suits.** A suit-up is a [form](Forms-And-Items): it swaps the model or the skin parts, carries the suit's
traits and energies for as long as it lasts, and has a duration and a cooldown. Give it a trail and a sound for
the moment it closes.

**Trails.** A `Trail` is a particle effect that stays on a holder for as long as its source does: the streak of
a speedster, the glow of a suit, the aura of a form. It is a contribution, so anything can carry one: a gene, a
form, a node, an item.

```java
new Contribution.Trail("Spark_Trail");      // in a pack: {"trail": "Spark_Trail"}
```

In a pack, telekinesis is a toggle ability with `"onUse": [{"do": "grab", "range": 20, "distance": 4}]` and
`"onOff": [{"do": "hurl", "speed": 25}]`, and a construct is
`{"do": "construct", "shape": "wall", "block": "Rock_Crystal_Green", "size": 3, "time": 20}`.

## Kits

Ready-made abilities you configure with numbers. Subclass them to add a cost, a cooldown or effects.

```java
abilities.register(GrappleAbility.pull("mymod:hook", api.movement(), 30, 28));
abilities.register(GrappleAbility.swing("mymod:web", api.movement(), 40));
abilities.register(new FlightAbility("mymod:flight", api.movement(),
        new MovementApi.Flight(2.5, true, 4, 12, "")));       // speed, breaks blocks, landing radius and damage
abilities.register(new TransmitAbility("mymod:turn", api.movement(), api.genetics(), Set.of("mymod:vampirism"), 4));
```

| Kit | Does |
|---|---|
| `GrappleAbility.pull` | throws the player to the block they look at, within a range |
| `GrappleAbility.swing` | a toggle: a rope to the block, to swing under until let go |
| `FlightAbility` | a toggle: powered flight, optionally breaking blocks and damaging what is near on a hard landing |
| `TransmitAbility` | passes genes to who the player looks at |

Flight breaks blocks only for players with the permission `ofatech.helixcore.flight.break`.
`api.movement().particles(player, effectId)` shows one of the game's particle effects at a player.

The wall-climb, dark-vision, mining-haste and second-chance behaviours are [traits](Powers-And-Traits), not kits.

## Rites

A **rite** is a pattern of blocks in the world that does something when the block at its centre is used: an
alchemy circle, a witch's rite, a summoning ring. The player draws it, carries what it asks for, and uses the
centre.

```json
{"rites": [{"id": "mymod:stone-pillar", "name": "Stone Pillar", "centre": "Chalk",
   "rings":  [{"block": "Chalk", "radius": 2, "least": 8}],
   "points": [{"x": 0, "y": 1, "z": 3, "block": "Candle"}],
   "items":  [{"item": "Rock_Stone", "count": 4}],
   "when": "night", "cooldown": 30,
   "do": [{"do": "construct", "shape": "pillar", "block": "Rock_Stone", "size": 4, "time": 60}]}]}
```

- **centre**, and every `block`, is a word of a block's id: `Chalk` matches `Deco_Chalk_White`.
- **rings** asks for a number of blocks at a distance from the centre, level with it and counted to the nearest
  whole block, so a ring need not be perfect: `least` says how many of the cells at that distance must be
  filled.
- **points** asks for a block at an exact place from the centre (x east, y up, z south).
- **items** are taken from the player when the rite works, all or none; **when** is a condition as for a
  trigger; **cooldown** is counted for each player.
- **do** is any list of actions, run for the player who worked it. The signal `rite:<id>` fires.

Using a centre whose pattern is not drawn says what is missing ("Stone Pillar still needs 3 more Chalk 2
block(s) out"), for the rite that comes closest. Several rites can share a centre block; the first whose
pattern is drawn is worked, in id order, so draw the larger pattern for the greater rite. Patterns reach at
most 6 blocks from the centre. From code: `api.rites().register(new Rite(...))`.

A rite can also be set off from a few steps away: the action `{"do": "rite", "range": 6}`
(`new Action.WorkRite(6)`) works the rite whose centre the player looks at, as using the block would. Put it on
an ability for the clap that lights a circle.

Known limits: the pattern is not used up, so the blocks stay for the next working; add an action that changes
them if they should not. Actions happen at the player, not at the centre. Using the centre block also does
whatever the game does with that block.

## Countering what others do

- **Dispel**: `new Action.Dispel(Action.Target.AROUND, 6)` ends what moves put on the targets: the statuses
  others gave them, every mark they carry, and the game's effects on them. Aimed at enemies it strips their
  guards and buffs; with `SELF` it cleanses the player. Pack: `{"do": "dispel", "target": "self"}`.
- **Reflect**: the trait `helixcore:reflect` turns a part of every hit back on whoever dealt it, from 0 to
  0.9, and the holder takes the rest. Give it as a status for a mirror that lasts a few seconds.
- **Pierce** (already there): `helixcore:pierce` lets hits through a `helixcore:guard`. With dispel and
  reflect it covers anti-magic, mirrors and seals.
- **Copy**: `new Action.Copy(12, Duration.ofSeconds(30))` gives the player, for that long, the ability the one
  they look at used last. Pack: `{"do": "copy", "range": 12, "time": 30}`. Only one copy is held at a time;
  the player puts it in a slot from the wheel like any other ability.

## Reaching someone who is not in front of you

- **Link**: `new Action.Link(8, Duration.ofMinutes(5))` ties the player to the one they look at. For that
  long, any action with the target `LINKED` reaches them from anywhere in the same world: damage, a status, a
  curse. A voodoo doll is an item ability that links, and another that hurts the linked. A new link replaces
  the old. Pack: `{"do": "link", "range": 8, "time": 300}`, then `"target": "linked"` on other actions.
- **Curse**: `new Action.Curse(Action.Target.LINKED, 0, "mymod:withering")` gives the targets an affliction
  from its beginning, with its stages and its cure. Only players can carry one. Pack:
  `{"do": "curse", "target": "linked", "affliction": "mymod:withering"}`.
- **Warded**: a holder with the trait `helixcore:warded` above zero cannot be linked or cursed. Give it from
  an amulet, a gene or a status.

## Elements that react

Marks of different kinds can meet. A **reaction** names two or more marks; when the last of them lands on a
target, whoever placed the others, all are spent and the reaction happens once.

```json
{"markReactions": [{"id": "mymod:freeze", "marks": ["mymod:wet", "mymod:cold"], "damage": 6,
   "status": {"trait": "helixcore:silenced", "value": 1, "time": 3},
   "do": [{"do": "energy", "energy": "mymod:mana", "amount": 5}]}]}
```

The target takes `damage` and the `status`; `do` runs for the player whose mark completed it, and the signal
`reaction:<id>` fires for them. So one player's water sets up another's frost. Reactions are tried in id
order, and one mark landing sets off at most one. From code: `api.actions().react(new Reaction(...))`.
