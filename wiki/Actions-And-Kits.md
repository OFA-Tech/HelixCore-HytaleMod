# Actions and kits

`api.actions()` and `api.movement()`

## Actions

An `Action` is one thing that happens, written as data instead of code. Actions with a target reach `SELF`, the
living thing `LOOKED_AT`, every living thing `AROUND` the holder, or the other members of their `GROUP` in range.

| Action | Does |
|---|---|
| `Damage`, `Heal` | hurts the targets, or gives health back |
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
