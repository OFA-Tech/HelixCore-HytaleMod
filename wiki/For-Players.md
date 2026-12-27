# For players

What you can do depends on the content your server installed. This page covers what is the same everywhere.

## Your first join

If the server has races, a page asks you to choose one, and then any genes that race lets you choose (eye colour,
for example). You choose once.

## Using abilities

You have six ability slots, shown at the bottom right with their cooldowns and your energy.

1. Bind the keys. "Ability slot 1" to "6", "Skill wheel", "Accessories" and "Read scroll" have no keys until you choose them:
   open your preferences with `/prefs` and go to the key binds. "Character" starts on Alt + Ability 4 (Alt+H on the default controls); change it there too.
2. Put an ability in a slot: `/hx-slot 1 <ability>`, or right-click it in the skill wheel and click a slot.
3. Press the key.

`/hx-wheel` (or its key) opens the skill wheel: categories on the inner ring, groups on the middle one, powers
on the outer one. Point at a power to read about it in the panel beside the wheel; click it to use it.

Alt + Ability 4 (the "Character" key; Alt+H on the default controls) or `/hx-hub` opens your character page. Its tabs are Character (level, attributes, genes,
classes and titles), Skills, Quests, Shop, Group, Summons, Constructs, Weapons, Training, Travel and Bonds, plus
Rivals, Encounters and admin tabs when the server and your permissions allow. Everything is a card: one with a button can be
used now, one with a lock says why it is locked, one with a check is done. Disbanding or leaving a group asks
for a second press.

ControlCore's Mod Hub also has Skills, Abilities, Traits, Races, Training, Quests, Bonds, Forms and Info card pages. Forms lists the forms your abilities
can put you in: what each gives, how long it lasts, and whether it is ready or why it is locked. Skills, Races, Training and Info card have buttons; the other pages only show
for now; you act through `/hx-hub`, your ability keys and commands.

Above your slots, one bar shows each energy you have. A slot shows its ability's icon and key, and is lit while
the ability is ready or switched on. The label under it is the ability's name, or `ON`, the seconds of cooldown
left, `Locked` or `Empty`. A level gained or a quest
claimed shows at the top of the screen for a few seconds.

Some abilities have modes: point at one in the skill wheel and press "Next mode", or use `/hx-mode <ability>`.
A slot or wheel cell that says Locked cannot be used for now; the wheel's panel says why.

A toggle ability stays on until you press it again. Some abilities form combos: use them in the right order,
quickly enough, and a finisher is added.

## Skill trees

On the Skills tab of your character page, each tree opens as a map: nodes joined by lines. Click a node to read
what it does, what it costs and what it still needs. A lit node is bought, one with a lock cannot be bought yet,
and the number on a node is its cost or its ranks. Some nodes shut each other out for good, and some open only to
a certain karma, level or class, so two players can grow the same power differently. Use Left, Up, Down and Right
to move across a tree larger than the window.

## What your body needs

Some races must eat or drink. Each such need is a bar next to your energies. It drains with time and you are
warned once when it runs out; an empty bar weakens you until you fill it again.

Some races must breathe. That is the game's own breath bar, the one you see under water: it also drains where the
air is wrong for your body, and you are warned when you walk into such air. Other races, such as a vampire, may
need none of this.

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
- **Not being saved**: if the server cannot save your progress, the shop and paid journeys take nothing and the
  HelixCore pages say so. Tell an admin. A server crash within 5 minutes of a purchase can keep only half of it.

## Accessories

`/hx-accessories` (or its key) opens your extra equipment slots above your own items. Drag an item onto a slot to
wear it and back to take it off, or double-click it. An item only goes in the kind of slot it fits.

If an item has to be handed back and your inventory is full, it is kept for you, also while you are offline, and
comes back by itself once there is room. The accessories page says how many are waiting. Like the rest of your
saved data it reaches the disk within a few minutes, and apart from your inventory, so a server crash right after can
lose it or give it to you twice.

## Groups

`/hx-group-create <name>` founds a party; `/hx-group-invite <player>` invites, and they have a minute to
`/hx-group-accept`. Depending on the kind of group, members cannot hurt each other, and being near each other can
make you stronger.

You can be in several groups. The first is your main group, and its bonuses are the ones you get; you can make another
one your main group once a day, but not while one of your groups is at war. If you leave or lose your main group during a
war, you have none, and no group bonuses, until that war ends; the Group tab says which war you wait for. The hub's Group tab lists your groups, invitations and who asks to join. All group commands are on the [Commands](Commands) page.

Groups can be partners, allies, rivals or at war. Partners choose what they share, such as who is online; allies
usually cannot hurt each other. `/hx-group-war <player>` first tells you what a war would do, and declares it when you
use it again within 30 seconds. The fighting starts after a warning, a day unless the server changed it, and ends when
both sides offer peace. `/hx-group-why <player>` tells you why you can or cannot hurt somebody.

Groups can also sign contracts, such as a promise not to fight for a week: `/hx-contract-peace <player> 7` offers one.
`/hx-contracts` and the Group tab list them. Both groups have to sign, and you see all the terms before you do.

## Rivals

If the server has them: a creature that kills you may become your rival, grow, and come back for you. Beating it for good
pays you and everyone who fought it or healed a fighter. Whoever is away gets it when next in a world; a server crash
at the wrong moment can lose it. You can get a rival reward once in 20 hours, counted when it is paid; a reward due
sooner than that is dropped and you are told. The **Rivals** tab of the hub lists
yours and has the switch **Rivals may hunt me**.

## Bonds

If the server has them: should its disk fail, a bond you ended can be back after a restart.

## Summons

If the server has them: after killing the right creature you have 30 seconds to `/hx-capture` it. `/hx-summons`
lists what you own, `/hx-summon <summon>` calls one and `/hx-summon none` sends them away.

You can give a summon a name, on the Summons tab of the hub or with `/hx-summon-name`. A named summon has its own
cards there: call or send away, rename, and release. Releasing asks twice; it deletes the name, and you keep the
summon. An admin can take a name away. Calling the kind also calls a named one that is away once the others are out,
and /hx-summon none sends named ones away too.

If something you paid for only calls, sends away or captures a summon and that is refused, you get back what you
paid (price, items, energy, the cooldown) and are told why. If it also gave you something else, the price stays. If
you have left the server by then, it cannot be handed back: the server log records it and an admin can make it good.
