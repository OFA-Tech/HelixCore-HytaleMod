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
