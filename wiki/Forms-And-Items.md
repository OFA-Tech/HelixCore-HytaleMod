# Forms, items and accessories

`api.forms()` and `api.items()`

## Forms

A form is another shape a holder takes for a while: a wolf, an alien, a suit powering up. While in it they have
what it gives. A holder is in one form at a time. A form ends when its holder leaves, unless it is made `keptOnLogout()` (pack:
`keepOnLogout`): then the form, its time left and its cooldown are saved and given back on joining.

```java
forms.register(Form.of("mymod:wolf", "Wolf", List.of(
                new Contribution.Look("model", "Wolf"),            // the whole body becomes that model
                new Contribution.TraitBonus("helixcore:move-speed", 1.4)))
        .lasting(Duration.ofSeconds(60))                           // ends by itself; leave it out for "until left"
        .withCooldown(Duration.ofSeconds(30)));
forms.enter(playerId, "mymod:wolf");   // Form.Unknown or Form.OnCooldown; fires the signal form:mymod:wolf
forms.leave(playerId);
```

The model must be one the game already has: a server cannot send new models to a client in the middle of a
session, so custom models belong in your mod's asset pack.

## Powers from items

An `ItemPower` is what an item gives while it is `HELD`, `WORN` (armour), in an `ACCESSORY` slot, or `ANY` of
them.

```java
items.register(new ItemPower("Some_Armor_Id", ItemPower.Where.WORN,
        List.of(new Contribution.TraitBonus("helixcore:flight", 1))));
```

What a player carries is checked once a second.

## Accessory slots

Accessory slots are extra equipment slots every player has: rings, a necklace, whatever you register. An item
goes in a kind of slot only after `fit`.

```java
items.register(new AccessorySlot("ring", "Ring", 2));     // two ring slots
items.fit("Some_Game_Item_Id", "ring");
items.register(new ItemPower("Some_Game_Item_Id", ItemPower.Where.ACCESSORY,
        List.of(new Contribution.EnergyAccess("willpower"), new Contribution.AbilityGrant("mymod:construct"))));
```

Players open their slots with `/hx-accessories` or the "Accessories" key: a page with the accessory slots above
their own items. Dragging an item onto a slot puts it on, dragging it back takes it off, and a double click does
either. `/hx-equip` and `/hx-unequip` do the same from chat.

- The item is kept whole, with its durability and other data.
- It is never dropped: when the inventory is full it stays in its slot.
- The slots are a page of their own, not part of the game's inventory screen.

## In a pack

`forms`, `slots` and `items` in a [data pack](Data-Packs).

## Evolving weapons

A `Weapon` grows with its wielder and is released into stronger states, like a blade that is sealed, then
released, then released again. `api.weapons()`.

```java
weapons.register(new Weapon("mymod:zangetsu", "Zangetsu", "MyMod_Zangetsu",       // the game item to hold
        Map.of("kill", 10L, "hit", 1L),                                            // what it gains experience from
        List.of(
                new Weapon.Stage("Sealed", 0, List.of(),
                        List.of(new AbilityGrant("mymod:slash")), Optional.empty(), ""),
                new Weapon.Stage("Shikai", 600,
                        List.of(new Requirement.HasTrait("mymod:reiryoku", 600, "600 Reiryoku")),
                        List.of(new AbilityGrant("mymod:getsuga"), new Contribution.Trail("Black_Flame")),
                        Optional.of(new Cost("mymod:reiryoku", 2)),                // every second it is released
                        "Your blade tells you its name."),
                new Weapon.Stage("Bankai", 2500,
                        List.of(new Requirement.HasTrait("mymod:reiryoku", 2500, "2,500 Reiryoku")),
                        List.of(new AbilityGrant("mymod:kuro-getsuga")),
                        Optional.of(new Cost("mymod:reiryoku", 6)), "Bankai."))));
```

- **It gains experience** from signals, only while it is held.
- **A stage is unlocked for good** with `weapons.evolve`, the `evolve` action, or the Evolve button on the Weapons
  tab of the character page, once the weapon has the experience and the wielder is what the stage needs. The
  needs are the same as a skill node's: a level, a trait, a karma, a class, a mastery, a node.
- **An unlocked stage is released for a while** with `weapons.release` or the `release` action, one stage at a
  time. Each stage is a moveset of its own: the wielder has what that stage gives and nothing of the others.
- **It goes back to its first stage** when it is sealed (`seal`), put away, or its upkeep can no longer be paid.

A release is usually an ability of the first stage whose action is `release`, so the player presses a key to call
the blade's name. A weapon with an empty item id is part of the body and always at hand.

## Forms that cost to hold

A form can cost an energy every second it is held: a transformation that burns ki, a rage that eats stamina.
When it cannot be paid the form ends, its cooldown starts, and the player is told.

```java
api.forms().register(Form.of("mymod:super", "Super Form", gives).costing(new Cost("mymod:ki", 4)));
```

In a pack: `"upkeep": {"energy": "mymod:ki", "amount": 4}` on the form. A form can have both a time it lasts
and an upkeep; whichever runs out first ends it. To make holding it cheaper with practice, give a trait that
raises the energy's regeneration from a skill tree on the ability that enters the form.

## Each form has its own slots

The ability slots a player sets while in a form are that form's. When they leave it their old slots come
back, and when they enter it again so do the form's. The first time in a form they start from the slots they
had. Nothing has to be set up; give the form its abilities in `gives` and the player arranges them once.

## Items that can be made better

An **upgrade** lets a player raise their level with an item, one level at a time, for a price. Each level adds
to what the item gives while it is held, worn or in an accessory slot: reinforced armour, an imbued blade.

```json
{"upgrades": [{"item": "Weapon_Sword_Iron", "levels": 5,
   "price": {"energy": "mymod:gold", "amount": 50},
   "items": [{"item": "Ingredient_Bar_Iron", "count": 2}],
   "gives": [{"trait": "helixcore:strength", "value": 0.05}]}]}
```

The action `{"do": "upgrade"}` (`new Action.Upgrade()`) upgrades the item in the player's hand; put it on an
ability of an anvil item, a shop offer or a rite. Level two costs twice the price and the items, level three
three times. A trait bonus in `gives` counts once for every level; anything else, such as an ability, comes
with the first level.

The level is the player's with that kind of item, not the one item's: a second sword of the same kind is as
good in their hands, and a sword they give away starts at the level of whoever takes it.
