# Mod author quick start

HelixCore is a framework: it ships no content. Your mod registers abilities, genes, races, trees, quests and the
rest, and HelixCore runs them, saves them and shows them. If your content needs no logic of its own, you can skip
Java and write a [data pack](Data-Packs) instead.

## 1. Add the dependency

No release is published yet. These are the coordinates it will have; until then, build HelixCore yourself (see
[Installing](Installing)).

```kotlin
dependencies {
    compileOnly("net.ofatech:helixcore:0.1.0")
    compileOnly("net.ofatech:controlcore:0.29.0")
    vineImplementation("net.ofatech:helixcore:0.1.0")     // loads it in your dev server (runServer)
    vineImplementation("net.ofatech:controlcore:0.29.0")
}
```

Use `compileOnly`, never `implementation`: server owners install HelixCore once in `mods/`.

## 2. Declare it in your manifest

```properties
manifest_dependencies = OFATech:HelixCore=*,OFATech:ControlCore=>=0.29.0
```

## 3. Use it

HelixCore publishes its API during its own `setup()`. Use it from yours:

```java
HelixCoreApi.find().ifPresent(api -> {
    api.energies().register(new Resource("blood", "Blood", 20, 0));
    api.abilities().register(new Ability("mymod:fireball", Activation.PRESS) {
        public Duration cooldown(AbilityInstance instance) { return Duration.ofSeconds(3); }
        public Optional<Cost> cost() { return Optional.of(new Cost("mana", 20)); }
        public void onUse(PlayerId player, AbilityUse use) { /* your effect */ }
    });
});
```

`find()` is empty when HelixCore turned itself off (ControlCore too old); `HelixCoreApi.get()` throws instead.

## The rules that hold everywhere

- **Ids** are `yourmod:name`.
- **Two mods, one id.** Say who you are when you register: `api.energies().register("mymod", 0, resource)`. The higher
  priority is used, then the mod id that comes first in the alphabet, whatever the loading order. Admins see each clash
  on ControlCore's Health page. Use a priority above 0 only to replace another mod's entry on purpose. The call returns a
  `Subscription`; close it to take the entry out. Calls without a mod id still work and all count as one mod named
  `unnamed`; data packs count as one named `packs`. HelixCore's own entries always give way.
- **Holders** are ControlCore `PlayerId`s. An NPC is a holder too: `PlayerId.of(itsEntityId)`. See
  [NPCs and summons](Creatures-And-Summons).
- **Failures** you can expect come back as ControlCore `Result`s with a code such as `Ability.OnCooldown`. Nothing
  throws for a wrong id.
- **Sources.** Everything a holder has is the sum of what named sources give. You never "add an ability to a
  player": you set what your source gives, and set it to nothing to take it back. See
  [Powers, traits and energies](Powers-And-Traits).
- **Signals.** Things that happen are fired as named signals, and quests, experience and reactions count them. See
  [Signals](Signals).
- **Threads.** Ability hooks run on a background thread. Touch the world only on the world's thread.

## The API

| `api.` | Page |
|---|---|
| `abilities()` | [Abilities and combos](Abilities-And-Combos) |
| `powers()`, `energies()`, `meters()` | [Powers, traits, energies and meters](Powers-And-Traits) |
| `genetics()` | [Genetics and races](Genetics) |
| `needs()`, `afflictions()` | [Survival needs, weaknesses, afflictions and cycles](Needs) |
| `standings()` | [Karma and other standings](Progression) |
| `forms()`, `items()`, `weapons()` | [Forms, items and evolving weapons](Forms-And-Items) |
| `actions()`, `movement()` | [Actions and kits](Actions-And-Kits) |
| `levels()`, `choices()`, `progress()`, `shop()` | [Levels, classes, quests and shop](Progression) |
| `groups()` | [Groups](Groups) |
| `contracts()` | [Contracts](Groups#contracts) |
| `creatures()`, `summons()` | [NPCs and summons](Creatures-And-Summons) |
| `memory()` | [Creatures that remember](Creatures-And-Summons#creatures-that-remember) |
| `encounters()` | [Encounter rewards](Creatures-And-Summons#encounter-rewards) |
| `signals()` | [Signals](Signals) |
| `individuals()`, `npcs()` | [NPCs and summons](Creatures-And-Summons), [NPCs that take gifts](Data-Packs#npcs-that-take-gifts) |
| `calendar()`, `aging()`, `bonds()` | [Survival needs, weaknesses, afflictions and cycles](Needs) |
| `rivals()`, `factions()`, `flags()`, `duels()`, `travel()`, `homes()`, `rites()`, `training()`, `uniques()` | the Javadoc of each |
| `packs()`, `kinds()` | [Data packs](Data-Packs) and [kinds of your own](Data-Packs#kinds-from-other-mods) |

Every public type has Javadoc.

## Make the screens yours

HelixCore draws its HUD, its character page and its notices from what you registered, in one of three pixel-art
looks. A player who chose Grimoire, Blood Moon or Azure in ControlCore gets that one. Set the look for everyone else
(Slate, ControlCore's default, and other mods' looks) when your mod starts:

```java
HelixCoreApi.get().theme(Theme.BLOOD_MOON); // or Theme.GRIMOIRE (the default), Theme.TENSURA
```

To ship your own look, copy one of the folders `Common/UI/Custom/Pages/HelixCore/Grimoire`, `BloodMoon` or
`Tensura` into your asset pack under your own name, repaint the sprites, set your text colours at the top of its
`Kit.ui`, and name the folder:

```java
HelixCoreApi.get().theme(new Theme("Pages/MyMod/Look"));
```

Keep every file name and every `#Id` in the layouts: HelixCore fills them by name. The call saves nothing and never
changes the server's default look; if two mods make it, the last one wins.

## Testing in your dev server

`./gradlew runServer` with the `vineImplementation` lines above loads HelixCore and ControlCore next to your mod.
Join, `/op add <you>` in the console, then `/hx-abilities` lists what you registered and `/hx-grant <ability>`
gives you one.
