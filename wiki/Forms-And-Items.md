# Forms, items and accessories

`api.forms()` and `api.items()`

## Forms

A form is another shape a holder takes for a while: a wolf, an alien, a suit powering up. While in it they have
what it gives. A holder is in one form at a time, and forms are not saved.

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
