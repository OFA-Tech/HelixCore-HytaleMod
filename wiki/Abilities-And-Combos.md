# Abilities and combos

`api.abilities()`

## An ability

Subclass `Ability` and override what it needs: `cooldown`, `cost`, `maxMastery`, `displayName`, `category` and
`group` (where the skill wheel lists it), `icon`, and the hooks `onUse` and `onCombo`.

`icon` is the picture of the ability in the HUD and the skill wheel. Return the name of one of HelixCore's
pixel-art icons (`fang`, `bite`, `bolt`, `spark`, `shield`, `eye`, `claw`, `heart`, `boot`, `vial`, `sun`, `key`
and about 115 more: the file names in `Common/UI/Custom/Pages/HelixCore/Icons/32`), or the path of your own
square image relative to `Common/UI/Custom/`, such as `Pages/MyMod/Icons/storm.png`. With no icon, or a name
HelixCore does not have, the ability's name is written instead.

More an ability can say about itself:

| Override | What it does |
|---|---|
| `modes()` | variants the player switches between, such as `Single` and `Chain`. In `onUse`, `mode(use.instance())` is the one chosen. Players switch in the skill wheel's panel or with `/hx-mode` |
| `dailyUses()` | how often it may be used in one day of the server's clock |
| `cost()` | an energy of yours, or the game's own `mana`, `stamina` or `health` |

**Charged abilities.** An ability whose activation is `Activation.CHARGE` is two presses: the first starts
gathering, the second lets go, and the time between them decides the tier. (The server is never told when a key
is released, so a charge cannot be "hold and let go".) Its `charge()` says when each tier is reached and what it
multiplies the cost by, and can add a timing window:

```java
abilities.register(new Ability("mymod:getsuga", Activation.CHARGE) {
    public Optional<Cost> cost() { return Optional.of(new Cost("mymod:reiryoku", 100)); }
    public Charge charge() {
        return new Charge(List.of(
                new Charge.Tier(0, 0.1),      // let go at once: a tenth of the cost
                new Charge.Tier(1, 0.5),      // after a second: half
                new Charge.Tier(2, 1)),       // after two: all of it
                0, 0);                        // no "too soon", no "too long"
    }
    public void onUse(PlayerId player, AbilityUse use) {
        if (use.kind() == AbilityUse.Kind.RELEASED) { /* use.tier() and use.charged() say how strong */ }
    }
});
```

`new Charge(tiers, 1, 2)` is a window: let go before one second and nothing happens, after two and the charge is
lost. Nothing is spent until the release. The HUD slot shows the seconds while it gathers.

`abilities.beforeUse(check)` refuses a use for a reason of your own ("You are silenced"). The HUD and the wheel
ask `abilities.locked(player, ability)` and draw a lock with that reason before the player presses anything; a
reached daily limit locks an ability the same way.

```java
abilities.register(new Ability("mymod:fireball", Activation.PRESS) {
    public Duration cooldown(AbilityInstance instance) { return Duration.ofSeconds(3); }
    public Optional<Cost> cost() { return Optional.of(new Cost("mana", 20)); }
    public void onUse(PlayerId player, AbilityUse use) { /* your effect */ }
});
```

- `PRESS` uses the ability once per press.
- `TOGGLE` turns it on and off. Turning off is always allowed, and the cooldown starts then.
- There is no "held" ability: no report of a key being released was found in Hytale's server code (not confirmed in game).
- `instance.mastery()` grows by one per use up to `maxMastery()`. Read it in `cooldown` or in your effect.
- Hooks run on a background thread. Touch the world only on the world's thread.

For an ability that only needs damage, pushes, effects and the like, use a scripted ability and write no hook:
see [Actions and kits](Actions-And-Kits).

## Who can use it

A holder can use an ability only while a source gives it:

```java
powers.set(playerId, "mymod:wand", List.of(new Contribution.AbilityGrant("mymod:fireball")));
```

Genes, skill nodes, forms, items, classes and milestones give abilities the same way. Players put abilities in
their six slots and use them with keys. Each use fires the signal `ability:<id>`.

## Refusing a use

```java
abilities.beforeUse((player, ability) -> silenced(player) ? Optional.of("You are silenced.") : Optional.empty());
```

A refused use fails with `Ability.Refused` and the player sees the reason. Turning a toggle off is never refused.

## Combos

A combo is a list of steps, each with a time limit since the previous one and an optional "perfect" window.
Every press still does its own thing; completing the sequence also calls `onCombo` on the combo's result ability,
and fires `combo:<id>`.

```java
abilities.register(new Combo("mymod:finisher",
        List.of(ComboStep.of("mymod:jab", gap), ComboStep.of("mymod:jab", gap),
                ComboStep.of("mymod:kick", gap).perfectBetween(Duration.ofMillis(250), Duration.ofMillis(450))),
        "mymod:uppercut"));
```

- Steps are abilities, not keys, so players can rebind without breaking a combo.
- A step that fails (too late, on cooldown, no energy) breaks the chain. Nothing is refunded.
- Timing is measured on the server, so network delay eats into the windows: keep them generous.

## In a pack

`abilities` and `combos` in a [data pack](Data-Packs).

## Descriptions and upgrades

Give an ability a sentence about what it does with `description(...)` on a `ScriptedAbility.Spec`, by overriding
`Ability.description()`, or with `"description"` in a pack. The skill wheel shows it under the ability's name.

When a skill tree names an ability as its `ability`, the wheel shows an **Upgrades** button for that ability,
which opens the tree.

`api.abilities().switchOff(player, abilityId)` switches a toggled ability off without running it, for a switch
whose turning on came to nothing. `TelekinesisAbility.switchingOffWith(api.abilities())` uses it when a grab
catches nothing; a pack's `grab` action cannot, so there a missed grab still leaves the toggle on until the next
press.

## A combo under way

While a player is part of the way through a combo, the HUD shows a bar above their energies, named after the
finisher with the steps done (`Crescent  1/2`), that runs down with the time left to press the next step.
`api.abilities().comboProgress(player)` gives the same to your own HUD. The HUD redraws when an ability is used
and once a second, so the bar steps down rather than gliding.

## Spoken abilities

An ability with an **incantation** is used when its owner says the words in chat: a spell spoken aloud, a
system call. Capitals, punctuation and extra spaces do not matter, so `System call! Generate thermal element.`
matches `system call generate thermal element`. The words stay in chat for others to read. Everything else about
the ability is the same: cost, cooldown, locks, combos. Set it with `incantation(...)` on a
`ScriptedAbility.Spec`, by overriding `Ability.incantation()`, or with `"incantation"` in a pack. Two abilities
with the same words: the one whose id comes first in the alphabet answers.

## Abilities that cost items, and scrolls

An ability can take **items** on each use, next to its energy cost: reagents, ammunition, an offering. They come
from what the player carries, all or none, and a use that lacks them is refused with `Ability.MissingItems`.
Switching a toggle off costs nothing. Set them with `items(List.of(new ItemCost("Ingredient_Bone", 2)))` on a
`ScriptedAbility.Spec`, by overriding `Ability.items()`, or in a pack with
`"items": [{"item": "Ingredient_Bone", "count": 2}]`.

A **scroll** is an item that uses an ability once and is used up: `api` users call
`abilities.scroll(itemId, abilityId)`, and a pack has `"scrolls": [{"item": id, "ability": id}]`. The reader
need not have the ability, pays no energy and starts no cooldown. A player reads the scroll in their hand with
the "Read scroll" key or `/hx-read`; the signal `scroll:<ability id>` fires.

Two more pieces work with items: the action `new Action.TakeItem(itemId, quantity)` (in a pack
`{"do": "takeItem", "item": id, "quantity": 1}`), and the condition `GeneTrigger.Condition.hasItem(itemId, n)`
(in a pack `"when": "has-item:<id>,<n>"`), for an `if` that only goes on when the player carries something.

## Abilities that are discovered

Not every ability has to be given. A **discovery** is a pool of abilities a character comes to know by
fighting: the spells of a grimoire that write themselves in as it is used.

```json
{"discoveries": [{"id": "mymod:fire-grimoire", "name": "Fire Grimoire",
   "pool": ["mymod:ember", "mymod:fire-ball", "mymod:flame-wall", "mymod:inferno"],
   "chance": 0.05, "desperate": 2, "novice": 2, "noviceBelow": 3}]}
```

It runs for a player while they have the trait named by its id above zero, so a gene's allele gives a mage
their grimoire. Give them one ability of the pool to begin with. Each time they use an ability of the pool
there is a `chance` they learn another of it. The chance is multiplied by `desperate` while they are under a
third of their health, and by `novice` while they know fewer than `noviceBelow` of the pool. What they learn is
kept for good, shown in a notice, and fires the signal `discovered:<ability id>`.

For an ability that should only be found another way (a dungeon reward, a trial), leave it out of the pool and
grant it from a quest or an item.

## Camera shake

`new Action.Shake(Action.Target.AROUND, 8, "Battleaxe_Bash", 1.5)` shakes the camera of every player in reach,
and with `Action.Target.SELF` only the caster's. The id is one of the game's camera effects (the files under
`Server/Camera/CameraEffect/` in its assets) and the last number is how strong, 1 being as the game made it.
In a pack: `{"do": "shake", "target": "around", "range": 8, "effect": "Battleaxe_Bash", "intensity": 1.5}`.

## Moves and frozen players

A frozen player cannot use an ability that moves them, and pays nothing for trying. The grapple kits say so
themselves. A frozen player grabs nothing with telekinesis, and a freeze lets go of their rope and of what they
hold. Say it for your own: `.movesUser(true)` on a scripted ability (pack: `"movesUser": true`), or override
`movesUser()` in an `Ability`. An ability that does not say so is used as any other, and HelixCore still moves no
frozen player.

## Casting: wind-up, schools, haste

- **Cast time**: `.castTime(Duration.ofSeconds(2))` on a scripted ability (pack: `"castTime": 2`) makes what
  it does happen after a wind-up. Being hurt in that time breaks the cast; what it cost is not given back.
  Put a sound or particles in `onCharge`-style actions of your own with an `after` if the wind-up should show.
- **School**: an ability's `category` is its school. Four traits read it, with the category in lower case:

| Trait | What it does |
|---|---|
| `helixcore:power:<category>` | adds to the damage, bursts and healing of casts of that school: 0.25 is a quarter more |
| `helixcore:haste:<category>` | shortens their cooldowns: 0.25 is a quarter less, up to 0.9 |
| `helixcore:cast-speed` | shortens every wind-up, up to 0.9 |
| `helixcore:steady-casting` | above zero, a hit does not break a cast |

So a fire staff gives `helixcore:power:fire`, a tree node gives haste, and a ring keeps casts steady. From
code, anything can be cast: `api.actions().cast(player, "fire", Duration.ofSeconds(2), actions)`.

Known limits: power grows only the cast's own damage, burst and heal actions, not ones nested in an `if`, a
`repeat` or an `after`. A spoken ability can already be used from a slot without speaking, so there is no
separate silent casting.

## A cinematic cut

`new Action.Cinematic("orbit", 4, Duration.ofSeconds(2))` takes the player's own camera on a short shot around
them: `orbit` circles them once, `front` pulls in on their face, `above` rises over them. The numbers are how
far the camera stays, in blocks, and how long the shot lasts. Put it first in an ultimate or on entering a
form. Pack: `{"do": "cinematic", "shot": "orbit", "distance": 4, "time": 2}`.

Not yet seen in a running game: whether the game hands the camera back by itself when the shot ends, and what
`front` shows when the player faces another way (the shot is placed by compass, not by where they look).

## Spells of one's own

A player can put a spell together from parts they have learnt: an **element**, a **shape** and a strength.

```json
{"spellElements": [{"id": "mymod:fire", "name": "Fire", "energy": "mymod:mana", "cost": 5, "damage": 4,
    "mark": "mymod:burning"}],
 "spellShapes": [{"id": "mymod:bolt", "name": "Bolt", "target": "looked_at", "range": 16, "cooldown": 2},
    {"id": "mymod:burst", "name": "Burst", "target": "around", "range": 5, "costTimes": 2, "cooldown": 6}]}
```

- A part is learnt while the player has the trait named by its id above zero, so a gene, a tree node or an item
  teaches it. `/hx-spell-parts` lists what a player knows.
- `/hx-spell <element> <shape> <strength>` makes the spell theirs and gives them the ability **My Spell**
  (`helixcore:custom-spell`) to put in a slot. A new one replaces the old.
- A cast costs the element's cost, times the shape's `costTimes`, times the strength, and does the element's
  damage times the strength to whoever the shape reaches. The element can leave a `mark`, so composed spells
  react with each other, and a `status`.
- The highest strength a player can compose is their `helixcore:spell-strength` trait, 1 without it.
- The element is the spell's school: `helixcore:power:<element id>` raises it.

One spell for each player, composed by command; there is no page for it yet.
