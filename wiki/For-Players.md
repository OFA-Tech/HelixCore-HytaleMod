# For players

What you can do depends on the content your server installed. This page covers what is the same everywhere.

## Your first join

If the server has races, a page asks you to choose one, and then any genes that race lets you choose (eye colour,
for example). You choose once.

## Using abilities

You have six ability slots, shown at the bottom right with their cooldowns and your energy.

1. Bind the keys. "Ability slot 1" to "6", "Skill wheel" and "Accessories" have no keys until you choose them:
   open your preferences with `/prefs` and go to the key binds.
2. Put an ability in a slot: `/hx-slot 1 <ability>`, or right-click it in the skill wheel and click a slot.
3. Press the key.

`/hx-wheel` (or its key) opens the skill wheel: every power you have, by category. Click one to use it.

A toggle ability stays on until you press it again. Some abilities form combos: use them in the right order,
quickly enough, and a finisher is added.

## What you are

| Command | Shows |
|---|---|
| `/hx-status` | Your species, traits and energies |
| `/hx-genome` | The genes you know you carry. Some stay hidden until something reveals them |
| `/hx-abilities` | Your abilities and slots |
| `/hx-level` | Your level, rank and attributes |

## Growing

- **Levels**: you gain experience from what the server rewards (kills, quests). Each level pays attribute points;
  spend them with `/hx-attr <attribute> <points>`.
- **Skill trees**: `/hx-skills` lists them, `/hx-buy <tree> <node>` buys a node with skill points.
- **Classes and titles**: `/hx-choices` lists the options, `/hx-choose <option>` takes one. Some must be unlocked
  first.
- **Quests**: `/hx-quests` shows them. Daily quests start by themselves; leaving one unfinished can cost you.
- **Shop**: `/hx-shop` lists what is sold, `/hx-shop-buy <offer>` buys.

## Accessories

`/hx-accessories` (or its key) opens your extra equipment slots above your own items. Drag an item onto a slot to
wear it and back to take it off, or double-click it. An item only goes in the kind of slot it fits.

## Groups

`/hx-group-create <name>` founds a party; `/hx-group-invite <player>` invites, and they have a minute to
`/hx-group-accept`. Depending on the kind of group, members cannot hurt each other, and being near each other can
make you stronger. All group commands are on the [Commands](Commands) page.

## Summons

If the server has them: after killing the right creature you have 30 seconds to `/hx-capture` it. `/hx-summons`
lists what you own, `/hx-summon <summon>` calls one and `/hx-summon none` sends them away.
