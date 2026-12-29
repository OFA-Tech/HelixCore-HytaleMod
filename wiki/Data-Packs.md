# Data packs: content as JSON

Everything a mod registers in code can also be written as a JSON file, with one difference: a pack's abilities
are made of **actions** instead of Java. Use code when an ability needs logic of its own; use a pack for the rest.

- Put `.json` files in `mods/OFATech_HelixCore/packs/`. They load at start, in
  name order. A wrong entry is logged with where it is (`mypack.json: abilities[2]: ...`) and the rest still loads.
  When two packs define the same id, the later one is used.
- Another mod can carry packs: put them in `HelixCore/packs/` at the root of its jar, zip or folder, and set
  `"IncludesAssetPack": true` in its `manifest.json`. They load at start, by mod name and then by file name, before
  the server's `packs` folder, so the server's owner has the last word on an id both define. A problem names the file
  as `Group:Mod/file.json`. A mod that is switched off, or one added while the server runs, is not read.
- Or load one from your mod: `HelixCoreApi.get().packs().load("mypack", json)` returns the problems as a list.

Times are in seconds. Ids are `yourpack:name`. Every top-level list is optional.

```json
{
  "energies":  [{"id": "blood", "name": "Blood", "max": 20, "perSecond": 0},
                {"id": "gold", "name": "Gold", "max": 1000000, "startsEmpty": true}],
  "leveling":  {"maxLevel": 100, "baseXp": 100, "growth": 1.1, "attributePoints": 3, "skillPoints": 1,
                "xp": {"kill": 20, "kill:Wolf": 30, "quest:mypack:daily": 150}},
  "attributes": [{"id": "mypack:strength", "name": "Strength", "max": 99,
                  "scales": [{"trait": "helixcore:strength", "base": 0, "perPoint": 0.02}]}],
  "ranks":     [{"id": "mypack:rank-s", "name": "S", "minLevel": 80, "gives": []}],
  "choices":   [{"group": "class", "id": "mypack:necromancer", "name": "Necromancer", "open": false, "gives": []}],
  "routines":  [{"quest": "mypack:daily", "every": 86400, "penalty": [{"do": "damage", "amount": 4}]}],
  "offers":    [{"id": "mypack:potion", "name": "Potion", "price": {"energy": "gold", "amount": 50},
                "gives": [{"do": "giveItem", "item": "Some_Game_Item_Id", "quantity": 1}]}],
  "milestones": [{"id": "mypack:capture", "minLevel": 55, "choice": "mypack:goliath", "gives": [{"ability": "mypack:capture"}]}],
  "reactions": [{"when": "quest:mypack:daily", "do": [{"do": "energy", "energy": "gold", "amount": 100}]},
                {"when": "death", "do": [{"do": "energy", "energy": "gold", "amount": -50}]}],
  "groupTypes": [{"id": "pack", "name": "Pack", "maxMembers": 0, "ranks": ["beta", "alpha"],
                  "friendlyFire": true, "alliesProtected": true, "absentDays": 7, "perPlayer": 1, "secret": false,
                  "permissions": {"invite": "beta", "kick": "beta"}}],
  "groupPerks": [{"id": "mypack:pack-bonus", "name": "Pack Bonus", "type": "pack", "minLevel": 1, "minOnline": 0,
                  "minNearby": 3, "radius": 64, "minRank": "alpha", "gives": [],
                  "perNearby": [{"trait": "helixcore:strength", "perPoint": 0.05}], "nearbyCap": 5}],
  "groups":    {"xp": {"kill": 5}, "share": {"kill": 48},
                "loners": [{"trait": "helixcore:strength", "value": -0.1}]},
  "creatures": [{"role": "Wolf_Alpha", "minLevel": 10, "maxLevel": 15,
                 "gives": [{"trait": "helixcore:strength", "value": 0.5}],
                 "perLevel": [{"trait": "helixcore:max-health", "perPoint": 8}],
                 "tactics": [{"ability": "mypack:howl", "every": 12},
                             {"ability": "mypack:frenzy", "every": 30, "healthBelow": 0.3}]}],
  "summons":   [{"id": "mypack:shadow-wolf", "name": "Shadow Wolf", "role": "Wolf", "capturedFrom": "Wolf", "max": 3}],
  "traits":    [{"id": "mypack:reach", "stacking": "add", "base": 0}],
  "abilities": [{
    "id": "mypack:shockwave", "name": "Shockwave", "category": "Storm", "group": "", "icon": "bolt",
    "activation": "press", "cooldown": 8, "maxMastery": 5,
    "cost": {"energy": "mana", "amount": 30},
    "onUse":  [{"do": "damage", "target": "around", "range": 5, "amount": 8},
               {"do": "push", "target": "around", "range": 5, "speed": 12}],
    "onOff": [], "onCombo": [], "onPerfectCombo": []
  }],
  "combos":   [{"id": "mypack:finisher", "result": "mypack:shockwave", "steps": [
                 {"ability": "mypack:jab", "within": 0.6},
                 {"ability": "mypack:kick", "within": 0.6, "perfect": [0.25, 0.45]}]}],
  "genes":    [{"id": "mypack:lycanthropy", "dormant": true, "codominant": false, "radiation": false, "alleles": [
                 {"id": "wolf", "dominance": 1, "gives": [{"species": "werewolf"}]},
                 {"id": "none"}]}],
  "triggers": [{"gene": "mypack:lycanthropy", "state": "active", "when": "night"}],
  "species":  [{"id": "mypack:werewolf", "name": "Werewolf", "tags": ["werewolf"]}],
  "races":    [{"id": "mypack:lupine", "name": "Lupine", "genes": {
                 "mypack:lycanthropy": {"fixed": ["wolf", "none"]},
                 "mypack:eyes":        {"chosen": ["amber", "grey"]},
                 "mypack:blood":       {"rolled": {"a": 3, "o": 1}}}}],
  "standings": [{"id": "mypack:karma", "name": "Karma", "min": -100, "max": 100,
                 "ranks": [{"name": "Infamous", "from": -100, "to": -50}, {"name": "Hero", "from": 50, "to": 100}],
                 "rewards": {"quest:mypack:hunt": 10}}],
  "trees":    [{"id": "mypack:pack", "name": "Pack", "ability": "", "nodes": [
                 {"id": "howl", "name": "Howl", "cost": 2, "requires": [], "gives": [{"ability": "mypack:howl"}],
                  "description": "Call the pack.", "icon": "alpha_roar", "x": 0, "y": 0, "ranks": 1,
                  "excludes": [], "needs": [{"level": 5},
                                            {"standing": "mypack:karma", "min": 50, "label": "Good Karma"}]}]}],
  "quests":   [{"id": "mypack:hunt", "name": "Hunt", "skillPoints": 2, "gives": [],
                "tasks": [{"signal": "ability:mypack:howl", "target": 3}]}],
  "forms":    [{"id": "mypack:wolf", "name": "Wolf", "lasts": 60, "cooldown": 30,
                "gives": [{"look": "model", "value": "Wolf"}, {"trait": "helixcore:move-speed", "value": 1.4}]}],
  "slots":    [{"id": "ring", "name": "Ring", "count": 2}],
  "items":    [{"item": "Some_Game_Item_Id", "slot": "ring", "gives": [{"energy": "willpower"}]},
               {"item": "Some_Armor_Id", "where": "worn", "gives": [{"trait": "helixcore:flight", "value": 1}]}]
}
```

A form ends when its player leaves the server. With `"keepOnLogout": true` they are in it again on joining, with the
time that was left; with a condition, as in `"when"`, only if it holds then: `"keepOnLogout": ["moon:2", "night"]`. Only `moon:`, `night`, `day`, `season:`, `flag:` and `is:` work here (also with `not:`), because what is around the player may not be loaded when they join; a pack with another condition is refused. While the game cannot yet say whether it is night or what the moon is, the form stays saved and is asked for again every few seconds.

An ability also takes `"modes": ["Single", "Chain"]` and `"dailyUses": 3`. A node also takes
`"price": {"energy": "mypack:gold", "amount": 5}`, `"auto": true` (a gate that buys itself), `"hidden": true` and
`"stats": ["Damage 8"]`; a `needs` entry can be `{"tree": id, "node": id, "label": text}`; and the action
`{"do": "reveal", "tree": id, "node": id}` shows a hidden node.

A charged ability has `"activation": "charge"`, `"charge": {"tiers": [{"after": 0, "cost": 0.1}, {"after": 2,
"cost": 1}], "fizzleBefore": 0, "cancelAfter": 0}`, `"onCharge"` (actions on the first press) and `"onTiers"` (a
list of action lists, one for each tier). A meter is `{"energy": id, "gains": {"hit": 5}, "decay": 4,
"decayAfter": 6, "thresholds": [{"at": 0.5, "notice": text, "onReach": [actions], "gives": [...]}]}` under
`"meters"`. Quests, offers, skill nodes and weapon stages take `"needs"`; `{"when": "night", "label": "night"}` there takes
any condition powers use. A weapon is `{"id", "name", "item", "xpFrom": {"kill": 10}, "stages": [{"name", "xp", "needs",
"gives", "upkeep": {"energy", "amount"}, "notice"}]}` under `"weapons"`, with the actions `evolve`, `release` and
`seal`, each taking `"weapon": id`.

A tree's `ability` makes it that ability's upgrade tree. Of a node, only `id` and `name` are needed: `cost` is 1,
`ranks` 1, and a node with no `x` and `y` is placed after the nodes it requires. A `needs` entry is one of
`{"level": n}`, `{"standing": id, "min": a, "max": b, "label": text}`, `{"trait": id, "min": n, "label": text}`,
`{"choice": id, "label": text}`, `{"mastery": abilityId, "min": n, "label": text}`, `{"aged": id, "days": n,
"label": text}` or `{"flag": name, "label": text}` (a flag of the server). The action
`{"do": "standing", "id": "mypack:karma", "amount": -10}` moves a standing.

## Area hunters

An area is a whole world. For example, this pack gives new wild creatures in `den` levels 10–20 and allows a wolf to
visit strong players:

```json
{"areas": [{"world":"den", "lowest":10, "highest":20, "hunters":["Wolf"]}]}
```

Omit `hunters` or leave it empty for no visits. List HelixCore-registered NPC roles with combat behavior.
The level of other creatures is unaffected by a hunter's arrival. An admin's area range takes precedence,
while the list of roles still comes from the pack. The Hunter level margin and Hunter cooldown are in
ControlCore's server settings.

## What `gives` can hold

| Entry | Gives |
|---|---|
| `{"ability": "id"}` | the right to use an ability |
| `{"trait": "id", "value": 1.5}` | a bonus to a trait |
| `{"species": "tag"}` | a tag species are matched on |
| `{"energy": "id"}` / `{"denyEnergy": "id"}` | an energy, or the loss of one |
| `{"look": "eyes", "value": "Red"}` | a part of the player's appearance; `model` changes the whole body |
| `{"trail": "id"}` | a trail effect while the source holds |

## Actions

A dodge is two of these on one ability: a throw backwards and a moment in which no blow counts. None ships by
default. A timed trait is taken away once a second, so `"time": 1` protects for one to two seconds.
`"movesUser": true` says that using it moves the player, so a frozen player is refused before anything is spent.

```json
{"abilities": [{"id": "my:dodge", "name": "Dodge", "cooldown": 6, "movesUser": true, "onUse": [
  {"do": "launch", "forward": -12, "up": 3},
  {"do": "bonus", "trait": "helixcore:invulnerable", "value": 1, "time": 1}]}]}
```

`target` is `self` (the default), `looked-at`, `around` or `group` (the other members of the player's group);
`range` is in blocks and only matters for the last three.

| `do` | Other fields | Does |
|---|---|---|
| `damage` | `target`, `range`, `amount` | hurts the targets |
| `heal` | `target`, `range`, `amount` | gives health back |
| `regard` | `target`, `range`, `amount`, `familiarity` | changes what the [creatures that remember](Creatures-And-Summons#creatures-that-remember) among the targets think of the player (-1 to 1) and how well they know them (0 to 1) |
| `effect` | `target`, `range`, `effect`, `time` | puts one of the game's entity effects on the targets |
| `launch` | `forward`, `up` | throws the player along where they look and upwards, in blocks per second |
| `push` | `target`, `range`, `speed` | pushes the targets away; a negative speed pulls them in |
| `projectile` | `id` | shoots one of the game's projectile configs |
| `particles` | `id` | shows one of the game's particle effects at the player |
| `sound` | `id` | plays one of the game's sound events at the player |
| `animation` | `id` | plays one of the player model's animations |
| `energy` | `energy`, `amount` | adds to an energy; negative takes away |
| `bonus` | `trait`, `value`, `time` | a trait bonus for a while |
| `enterForm` / `leaveForm` | `form` | puts the player in a form, or ends it |
| `signal` | `name`, `amount` | fires a signal for quests |
| `xp` | `amount` | gives experience |
| `unlock` | `choice` | unlocks a class, title or other option |
| `offer` | `offer` | hands the player a "choose one" offer; nothing happens if one is already open, and a price paid for it is given back |
| `giveItem` | `item`, `quantity` | gives one of the game's items |
| `capture` | | captures a summon from what the player killed in the last 30 seconds |
| `summon` / `dismiss` | `summon` | calls one of the player's summons, or sends them all away |
| `enterInstance` / `leaveInstance` | `instance` | sends the player into a new copy of one of the game's instance worlds, or back |

## NPCs that take gifts

```json
{"npcs": [{"role": "Kweebec_Merchant", "hint": "Give bread", "takes": ["Food_Bread"]}]}
```

A player who uses such an NPC with a listed item in hand gives one of it, and `give:Food_Bread` fires; what follows
is an ordinary reaction or quest. Only a plain item is taken, never one that is named, empowered or worn down. With
anything else in hand the NPC answers as it always does. An NPC with this prompt is never removed by the game's timed
despawning, so do not use it on common wild animals. `role`, `hint` and `takes` are all needed.

## Tribe camps

The game's own Trork villages are listed as camps too, under the kind `helixcore:village`, which no pack or mod can
register. Three Trork spawn markers close together make one. Such a camp has no members of HelixCore's: the game keeps
its villagers, a village cannot be stopped, started or removed (switching the setting "Native villages are camps" off
records no more; those recorded stay listed), and nothing is built, felled, befriended or counted toward the camp limit there.

`tribes` adds kinds of camp: their ranks, lowest first, and the trees they may cut with the sapling each is
replanted with.

```json
{"tribes": [{
  "id": "mypack:kobold",
  "ranks": [
    {"id": "digger", "name": "Digger", "rights": ["CUT", "BUILD", "PLANT"]},
    {"id": "boss", "name": "Boss", "holders": 1, "rights": ["LEAD"], "merit": 20, "servedHours": 48, "pace": 0.1}
  ],
  "trees": [
    {"sapling": "Plant_Sapling_Oak", "woods": ["Wood_Oak_Trunk"], "leaves": ["Plant_Leaves_Oak"]}
  ]
}]}
```

The first rank is where everyone starts, so it has no `holders`, `merit` or `servedHours`. The last is the one chief:
`holders` 1 and the right `LEAD`. The rights are `LEAD`, `CUT`, `BUILD`, `PLANT`, `GUARD` and `FORAGE`. The built-in Trork camp gives
`FORAGE` to workers, who pick the camp's ripe berries: a camp still picks when it has no Forager right or
none alive, and its Home card names the forager with one line. `merit` and
`servedHours` are what it takes to rise to a rank, and `pace` is how much faster the camp works for each member
holding it. New land raises the game's Trork camps. A kind with `"newLand": true` is raised on new land too, picked evenly
among the Trork and the kinds that ask. Without it, a camp of the kind is founded by an admin with
`/hx-tribe-found --kind=mypack:kobold`, or by a mod through the API.
Its members and huts look like a Trork camp's, unless the kind names a `race` that has a look of its own.

`campRaces` gives the camps of a race their own members and huts. The id is the race's, the same one players'
races use; a kind points at it with `"race"`.

```json
{"campRaces": [{"id": "mypack:kobold", "body": "Kobold", "hut": "Npc/Kobold/House.prefab.json"}]}
```

With that, add `"race": "mypack:kobold"` to the kind above. `body` is the name of an NPC role and `hut` a prefab
under `Server/Prefabs` in any asset pack, reaching at most 10 blocks from its middle. Leave either out to keep the
Trork's. One the game does not have is logged once with the pack's name, and the Trork's is used. A hut costs one
trunk per block, and keeps the prefab it was planned with: while that prefab is missing, its camp neither cuts nor
builds.

A race can also give its camps bigger huts to learn:

```json
{"campRaces": [{"id": "mypack:kobold", "learningSpeed": 1, "huts": [
    {"prefab": "Npc/Kobold/Hall.prefab.json", "knowledge": 40, "beds": 6}]}]}
```

A camp learns 1 for each tree felled and each hut layer built, times `learningSpeed`. Leave `learningSpeed` out and the
race learns as fast as the `helixcore:training-gain` its genes are sure to give, from 0.5 to 2 (1 without one). It learns and a tenth faster for each design
it already knows, at most half as fast again. At `knowledge` it builds with that design, and rebuilds its finished huts
with it on the same side of the camp, one at a time, at most one every 6 hours. `beds` is how many members that hut
houses; the village limit still counts. A rebuild takes down every old block the new design does not use, also outside
the new hut, and its wood goes back to the store. A block a player placed or changed, another hut's block and a block in
a claim stay. An old hut is left as it is while anything but its own blocks or wild plants
stands where the new one would go. No huts are listed by default, and the built-in Trorks keep their tent.

### Where a race's people lives

Every race but the Trork gets one tribe of its own, founded on loaded land near a player, outside the camp limit.
The Trork have their village; with villages off they get a camp. `home` names where that tribe belongs: a world's
name, or with MultiversalTale a place such as a moon, a planet, a star system or a galaxy. With no `home`, or none
this server has, it is the normal worlds. With MultiversalTale's "Other universes" setting on, `home` may also
name another universe, and then means any place inside it. The world must also be one of the worlds with tribes. `"counterpart":
false` gives the race no people.
If that tribe dies out, it is founded again after 7 game days; one an admin removed stays removed. New land raises
more camps of the peoples native to a world, at most 4 peoples per world with the Trork among them (server setting
"Peoples per world", 0 for all). `"newLand": false` leaves a race with only the one tribe of its own: new land raises
no more of it, not through a mod's own kind for that race either. It says nothing about the Trork.

```json
{"campRaces": [{"id": "mypack:kobold", "home": ["mt:mars"]}]}
```

`villages` names the game's villages of a people, by what their spawn markers' ids start with, such as `Goblin_`.
Those villages are listed as that people's camps, and while "Native villages are camps" is on no camp with huts is
founded for it in the normal worlds. A home world that is not a normal one still gets its tribe.

```json
{"campRaces": [{"id": "mypack:goblin", "villages": "Goblin_"}]}
```

## Kinds from other mods

A mod can add actions, needs, gives and conditions of its own. Their names always have the mod in front:

```json
{"do": "mymod:shockwave", "radius": 6}
{"kind": "mymod:bloodline-age", "min": 100, "label": "an elder"}
{"kind": "mymod:aura", "color": "red"}
{"when": "is:mymod:full-moon"}
{"when": ["night", {"is": "mymod:full-moon", "days": 2}]}
```

The second goes in a list of `needs`, where players read "Requires an elder"; the third in a list of `gives`. The
other fields are the mod's own: see its page.

If the mod is not on the server, the entry stays and does nothing, and the log says so once when the server starts:
the action is skipped, the need is not met, what is given gives nothing, and the whole `when` is false, also behind a
`not:`. The same happens while the mod's code fails.

## Other fields

- `"raceResets": [{"item": "My_Item"}]` makes an item a race reset. Holding it, `/hx-read` or the "Read scroll"
  key opens the race page. Confirming a new race (the button twice) takes one item and replaces the race, the genes
  and what they gave; level, skills, creatures, groups, items and the sire stay. HelixCore ships no such item, recipe
  or drop: your server decides who gets one.
- `leveling.xp` maps a signal to the experience one of it is worth. `growth` multiplies the experience needed
  by each level. An attribute's bonus to a trait is `base + perPoint * points`: use `base` 1 for traits that
  multiply, such as move speed.
- A choice that is not `open` must be unlocked first (an `unlock` action, for example bought in the shop).
- A routine takes exactly one of `"every"` (its period in seconds, counted for each player), `"reset"` (`"daily"` or
  `"weekly"`, at the server's reset time) or `"repeatAfter"` (seconds after a claim before the player can start it
  again; `0` is allowed, and it takes no `penalty`). The quest it names must be in a `quests` list.
- An energy with `startsEmpty` is a currency: nobody starts with any.
- A milestone gives from its level on; with a `choice` only while that class or title is chosen.
- A reaction runs its actions for the player a signal fires for. HelixCore fires `kill`, `kill:<NPC role>`,
  `kill:player`, `kill-level` (amount: the level of the creature killed), `death`, `level-up`, `level:<n>`,
  `quest:<id>`, `quest-failed:<id>`, `ability:<id>`, `combo:<id>`, `form:<id>`, `choice:<id>`, `unlock:<id>`,
  `buy:<id>`, `capture:<id>` and `encounter:<reward>`.
- A creature's abilities should be scripted ones: an NPC uses them by itself while it fights and pays no energy.

- `activation`: `press` (default) or `toggle`. `stacking`: `add`, `multiply` or `max`.
- `when` of a trigger: `night`, `day`, `sunlight`, `health-below:0.3` or `zone:7,19`; [all of them](Needs#weaknesses).
  A list holds while every one in it does: `["moon:2", "night"]`. `state`: `active`, `dormant` or `suppressed`.
- An item's `where`: `held`, `worn`, `accessory` or `any`. With a `slot` it defaults to `accessory`, and the item
  then fits that kind of slot.
- Effect, projectile, particle, sound, model and item ids are the game's own. One that does not exist is logged
  when the action runs; nothing else stops.

A race also takes `"description"`: a sentence or two shown on the last step of the race page, where the player
is asked once more before the race becomes theirs for good.

## Ages

An `aging` entry can say how many of its own days make a year (`yearDays`) and give growth `perYear` to a trait
in `grows`, on top of `perDay`. The bonus is `min(most, perDay * days + perYear * whole years)`, whole years
only; `perDay` stays as it is.

```json
{"aging": [{"id": "mymod:vampire-age", "name": "Vampire age", "yearDays": 365,
  "grows": [{"trait": "mymod:strength", "perDay": 0.01, "perYear": 1, "most": 10}]}]}
```

An admin can change the year's length and a trait's yearly gain and cap with `/hx-age-year` and
`/hx-age-gain`, but only for an age that already grows per year: they cannot add a trait to an age. The cap sits on the same side of zero as the gain: a gain below 0 takes a cap of 0 or below. HelixCore
ships no such age.

## Ready-made weaknesses and powers

HelixCore ships ready-made weaknesses and powers under its own `helixcore:` ids. Nobody has any of them unless a
content pack or an addon grants one, so they change no one's play. A pack that registers the same id replaces the
built-in.

| Id | What it does |
|---|---|
| `helixcore:sunburn` | Hurt over time while standing in sunlight. |
| `helixcore:night-frail` | Less strength at night. |
| `helixcore:water-sick` | Slower while swimming. |
| `helixcore:frost-weak` | Takes more ice damage. |
| `helixcore:fire-weak` | Takes more fire damage. |
| `helixcore:moon-mad` | Stronger, and hurt more, on the night of a full moon. |
| `helixcore:second-wind` | Heal yourself, on a long cooldown. |
| `helixcore:leap` | Launch yourself forward and up; a frozen player is refused. |
| `helixcore:sense-life` | Marks creatures near you for a few seconds, never players. Everybody who can see a marked creature sees the mark. |
| `helixcore:shove` | Push away what is in front of you. |
| `helixcore:night-eyes` | See in the dark for 10 minutes; only usable at night. |

A player sees a ready-made power on their screens only once they own it.

## Choose-one offers

`chooseOffers` are offers where the player takes one option of a few. (`offers` is the shop.) An option needs an
`ability`, a list of actions in `do`, or both. `count` (3) is how many options are drawn, `seconds` (0 takes the
server's setting) is counted only while the player is online. The signals `offer:<id>`, `offer-refused:<id>` and `offer-timeout:<id>` can start reactions and quests. Keep the option ids stable: they are saved.

```json
{"chooseOffers": [{"id": "mymod:gift", "name": "A gift", "count": 2, "options": [
  {"id": "mymod:leap", "name": "Leap", "ability": "helixcore:leap"},
  {"id": "mymod:coins", "name": "Coins", "do": [{"do": "xp", "amount": 100}]}]}]}
```
