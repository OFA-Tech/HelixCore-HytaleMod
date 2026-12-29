# Using HelixCore from your mod

HelixCore is a framework: it ships no content. Your mod registers abilities, genes, races, trees and quests in
code, and HelixCore runs them.

## Dangers

`api.needs().register(modId, priority, new Stronger(trait, danger, gives))` adds a `stronger` entry;
`rating(player, danger)` answers from memory on any thread, and `exposed(player, danger, strength)` is called each
second by the mod that owns the danger. MultiversalTale does that itself. With ScienceCore, HelixCore makes the
call for radiation.

## Setup

`build.gradle.kts` (the same pattern as ControlCore):

```kotlin
dependencies {
    compileOnly("net.ofatech:helixcore:0.1.0")
    compileOnly("net.ofatech:controlcore:0.29.0")
    vineImplementation("net.ofatech:helixcore:0.1.0")     // loads it in your dev server
    vineImplementation("net.ofatech:controlcore:0.29.0")
}
```

Manifest: `OFATech:HelixCore=*` and `OFATech:ControlCore=>=0.29.0` in `Dependencies`. HelixCore publishes its API
during its own `setup()`; use it from yours:

```java
HelixCoreApi.find().ifPresent(api -> {
    /* register here */
}); // empty if HelixCore turned itself off
```

Ids are `yourmod:name` everywhere. Players are ControlCore `PlayerId`s. Expected failures come back as ControlCore
`Result`s with a code such as `Ability.OnCooldown`; nothing throws for a wrong id.

## Abilities and combos (`api.abilities()`)

An admin can turn a whole category, or one `category/group`, off for the server. `groups()` lists each as an
`AbilityGroup` with its ability ids, `setGroupOff(name, off)` switches it and checks no rights, and
`isOff(abilityId)` says whether an ability is turned off.

Subclass `Ability` and override what it needs: `cooldown`, `cost`, `maxMastery`, `displayName`, `category` and
`group` (where the skill wheel lists it), and the hooks `onUse` and `onCombo`.

```java
abilities.register(new Ability("mymod:fireball", Activation.PRESS) {
    public Duration cooldown(AbilityInstance instance) {
        return Duration.ofSeconds(3);
    }

    public Optional<Cost> cost() {
        return Optional.of(new Cost("mana", 20));
    }

    public void onUse(PlayerId player, AbilityUse use) {
        /* your effect */
    }
});
```

- `PRESS` uses the ability once per press. `TOGGLE` turns it on and off; turning off is always allowed and its
  cooldown starts then. There is no "held": no report of a key being released was found in Hytale's server code (not confirmed in game).
- Hooks run on the thread that asked for the use, which may be a world thread or a background thread. Move world work
  to the world's thread.
- `instance.mastery()` grows by one per use up to `maxMastery()`; read it in `cooldown` or in your effect.
- `abilities.beforeUse((player, ability) -> Optional.of("You are silenced."))` refuses uses (the use fails with
  `Ability.Refused` and the player sees the reason); answer `Optional.empty()` to let one go on. Turning a toggle
  off is never refused. A check runs on whichever thread asks for the use or for the lock shown on screen, which may
  be a world thread or a background thread, so answer quickly. It may be called for a use that is then refused for
  another reason.
- A combo is a list of steps, each with a time limit since the previous one and an optional "perfect" window.
  Every press still does its own thing; completing the sequence also calls `onCombo` on the combo's result ability.

```java
abilities.register(new Combo(
        "mymod:finisher",
        List.of(
                ComboStep.of("mymod:jab", gap),
                ComboStep.of("mymod:jab", gap),
                ComboStep.of("mymod:kick", gap).perfectBetween(Duration.ofMillis(250), Duration.ofMillis(450))),
        "mymod:uppercut"));
```

## Powers: what sources give (`api.powers()`)

Everything a player has comes from a source as a list of contributions. A source is replaced as a whole, and
nothing is stored: set it again when the player joins.

| Contribution | Gives |
|---|---|
| `AbilityGrant(abilityId)` | the right to use an ability |
| `TraitBonus(traitId, value)` | a bonus to a trait |
| `SpeciesTag(tag)` | a tag species are matched on |
| `EnergyAccess(resource)` / `EnergyDenied(resource)` | an energy, or the loss of one (Mana included) |
| `Look(feature, value)` | a part of the player's appearance |

```java
powers.set(playerId, "mymod:crown", List.of(new Contribution.TraitBonus("helixcore:max-health", 20)));
powers.set(playerId, "mymod:crown", List.of()); // the crown came off
```

Built-in traits: `helixcore:max-health`, `max-mana`, `max-stamina` (added to the stat's maximum), `move-speed`
(multiplier), `flight`, `fall-immunity`, `water-breathing` (on above zero), `strength` (damage dealt times one plus
it), `second-chance` (a hit that would kill leaves a fifth of health, once every five minutes), `mining-haste`
(block damage times one plus it), `dark-vision`, `wall-climb` (walk into a wall to go up, crouch to go down), and `helixcore:resistance-<damage cause id in lower case>` (damage taken times one minus it; negative is a
weakness). Register your own with `powers.register(new Trait(id, stacking, base))` and read them with
`powers.trait(player, id)`. `powers.effect(modId, priority, traitId, effect)` gives a trait an effect in the game:
`apply(holder, value)` when the total changes or the holder enters a world, `undo(holder)` when it is back at its base
or the holder leaves. Undos of those who leave run one after another on one thread, so one that never returns holds up all
the later ones; one that takes over five seconds is logged once. Do not change your own trait from either: that calls them again, for ever if the total changes every time.

Looks: the feature is a part of the game's player skin (`eyes`, `haircut`, `bodyCharacteristic` for the skin tone,
`skinFeature`, `ears`, ...) or `scale`. A value without a dot recolours the player's own part (`Red`); a value with
a dot replaces the part (`Horns_Ram.Black`). Colour ids must exist in the game's gradient sets.

## Energies (`api.energies()`)

`mana` is the game's own. Register others with a maximum and a rate per second (zero, positive or negative):

```java
energies.register(new Resource("blood", "Blood", 20, 0));
energies.add(playerId, "blood", 5); // fed
```

A player has a registered energy only while a source gives `EnergyAccess`. A new holder starts full.

## Genetics (`api.genetics()`)

- A `Gene` has alleles; each allele has a dominance and the contributions it gives while it shows. A character
  carries two alleles per gene. The more dominant shows; equal ones, or a gene made `asCodominant()`, show both.
- A gene made `openToRadiation()` (`"radiation": true` in a data pack) may be changed by a radiation sickness, if the
  admin switched that on. No other gene is ever changed that way.
- Expression is `ACTIVE`, `DORMANT` or `SUPPRESSED`. A gene made `startingDormant()` gives nothing and is hidden
  from the player until revealed. `express` changes it for good, `expressFor` for a while, and a `GeneTrigger`
  changes it while a condition holds (`atNight()`, `inSunlight()`, `healthBelow(0.3)`, `inZone(ids...)`).
- A `Species` is a set of tags. A character is the species matching the most of their tags, so hybrids need no
  special case. Nothing stores a species.
- HelixCore registers its own races (`Race.SHIPPED`): `helixcore:human` with no genes, and `helixcore:trork`, whose one
  gene gives the game's Trork body with tusks (model `HelixCore_Trork`) and 13 less health. A player of Human has a race and an
  empty genome, so ask `of(player).unpicked()`, not the genome, to know whether a race was picked.
- A `Race` is a preset for the starting DNA: each gene `Fixed`, `Rolled` from weights, or `Chosen` by the player: the race picker asks
  for each one after the race.
- DNA changes through `mutate`, `transmit` (which records the giver as sire) and `heir` + `adopt`.
- `sire(player)` and `sired(player)` give a player's line, offline players included. Neither asks a right: a mod that
  shows them should show players only their own.
- `restore` puts back the pair each radiation-changed gene had before its first change.
- `offerReset(player)` opens the race page for a character starting over; nothing changes until they confirm.
- `gifts(race, choices)` is what the race picker says a race gives: the contributions of its sure genes and of the species
  they make, any factor that species puts on a trait, and whether more is rolled. Dormant genes are never in it.
  A species that only an open or rolled gene could bring adds nothing, and what it could take away or scale is
  left out.

## Forms of a race (`api.appearance()`)

- A player whose race gives them another body is in the `TRUE` form until they switch. `switchForm(player, HUMAN)`
  takes the race's body away and makes its bonuses 10% lower; its penalties stay.
- HelixCore lets a Trork take the human-like form once they bought their node in its Heritage skill tree. A mod
  replaces that with `opening(modId, priority, raceId, rule)`, and nobody may take the form of a race with no rule.
  Players switch with `/hx-human`.
- A respec that takes the unlock away returns the player to the true form at once, with no wait. A rule that is
  only missing, for example because its mod is not loaded, leaves the saved form as it is.
- There is a 30-second wait between switches. The form is saved, and a change of race starts in the true form again.
  A child of mixed races has no human-like form.

## Progress (`api.progress()`)

- `SkillTree` nodes cost skill points, may require other nodes and give contributions. `addSkillPoints` pays.
- A `Quest` has tasks, each a signal and a target count. `start` it, `signal` what happens, `claim` it when done
  for its skill points and what it gives for good. HelixCore itself fires `ability:<id>` and `combo:<id>`.
- A `Quest`'s sixth argument, `requires`, lists quest ids that must be claimed first; `start` answers
  `Quests.NeedsOthers` until they are.
- A `Quest`'s seventh argument and an `Offer`'s fifth, `needs`, list requirements like a skill node's.
  `Requirement.When(condition, label)` takes any `GeneTrigger.Condition`; one nobody can answer is not met.
  `start` answers `Quests.Requirement` and a purchase `Shop.Requirement`, before anything is paid.

## Levels, attributes and ranks (`api.levels()`)

Signals are worth experience; a full bar is a level; a level pays attribute points and skill points and fires
`level-up` and `level:<n>`. Players put attribute points in attributes, which raise traits. A rank is held from
a level on and is never stored.

```java
levels.configure(new Leveling(
        100, 100, 1.1, 3, 1)); // max level, first level's xp, growth, attribute and skill points per level
levels.reward("kill", 20); // HelixCore fires kill and kill:<NPC role> or kill:player
levels.register(new Leveling.Attribute(
        "mymod:strength",
        "Strength",
        99,
        List.of(new Leveling.Attribute.Scaling("helixcore:strength", 0, 0.02))));
levels.register(new Leveling.Rank("mymod:rank-s", "S", 80, List.of()));
```

An admin can set what an attribute gives with every point in it, without editing your pack: `/hx-attribute-max`, or
`levels().setMaximum(attributeId, traitId, bonus)`, `clearMaximum` and `maximums(attributeId)`. The value wins over
every registration and is kept in `attribute-maximums.json`.

## Areas (`api.areas()`)

A world can set the first level of wild creatures of a registered role. New summons, named creatures and camp
members use the role's range instead. Adopting a creature or bringing one into a camp keeps its existing level.
A creature that rolled its level from an area keeps it even after the range changes or is removed. A wild creature
with no area and no recorded area level still clamps its saved level to its role's range. Older saves do not say
whether a level came from an area.

```java
var areas = api.areas();
var range = areas.area("world");
var saved = areas.setArea("world", 1, 20);
var removed = areas.removeArea("world");
var hunters = areas.hunterRoles("world");
areas.setHunterRoles("world", List.of("Wolf"));
var margin = areas.hunterLevelMargin().get();
areas.hunterLevelMargin().set(10);
var cooldown = areas.hunterCooldownMinutes().get();
areas.hunterCooldownMinutes().set(30);
```

An admin sets or removes the range with `/hx-area` and `/hx-area-remove`. The admin's area wins over a pack's;
removing it brings the pack's back. `/hx-area` saves even if the world isn't loaded, and says so. Admin areas
are kept in `areas.json`. A malformed entry is logged and skipped; the original file is copied to
`areas.json.broken` (or a numbered copy) before any save can replace it. If it can't be copied, writes are refused.

`area` and `hunterRoles` return empty for a null or blank world name. `setArea`, `removeArea` and `setHunterRoles`
return `Areas.BadWorld` for those names. `setArea` returns `Areas.BadLowest` below level 1 or
`Areas.LowestAboveHighest` for an inverted range. `setArea` and `removeArea` return `Areas.NotSaved` if the change
couldn't be saved. `setHunterRoles` returns `Areas.HunterRolesNotInPack` for a world without opted-in hunters,
a role not allowed by the pack, a null role list or a null list entry.

The pack opts in with `hunters` on an `areas` entry. An admin range changes the level threshold without
changing the hunter list. `hunterRoles` reads the effective list; `setHunterRoles` can choose a subset of
the pack's list, or pass an empty list to stop new visits. These list changes last until restart or the
pack redefines the area. Only roles registered with HelixCore can spawn. The two server settings are
also editable in ControlCore's settings screen.

## Classes, jobs and titles (`api.choices()`)

A `Choice` is one option of a group a player holds one of at a time. `open` options can be chosen by anyone;
the others after `unlock`. The chosen option of each group gives its contributions.

## Choose-one offers (`api.offers()`)

An `Offer` shows a player a few of its options and they take one; an option grants an ability, runs actions, or both.
Nothing hands an offer out by itself: your mod, a pack's `offer` action or an admin does. At most one is open per player,
and its time (0 takes the server's setting) is counted only while they are online.

`give` waits for no world, so call it from anywhere. `pick` can wait for the player's world: do not call it on another
world's thread. The signals `offer:<id>`, `offer-refused:<id>` and `offer-timeout:<id>` say what became of an offer. As
with every signal they do not say which option was taken; let the option's own actions do what depends on it.

```java
var gift = api.offers()
        .register(
                "mymod",
                0,
                new net.ofatech.helixcore.domain.model.offer.Offer(
                        "mymod:gift",
                        Text.of("A gift"),
                        1,
                        60,
                        List.of(new net.ofatech.helixcore.domain.model.offer.Offer.Option(
                                "coins", Text.of("Coins"), null, List.of(new Action.Xp(100))))));
api.signals().listen("mymod", "offer:mymod:gift", event -> event.player());
api.signals().listen("mymod", "offer-refused:mymod:gift", event -> event.player());
api.signals().listen("mymod", "offer-timeout:mymod:gift", event -> event.player());
api.offers().give(player, "mymod:gift");
var open = api.offers().current(player);
// gift.close() takes the offer out again
```

## Daily quests (`api.progress()`)

`progress.register(new Routine("mymod:daily", Duration.ofHours(24), penalty))` makes a registered quest come to
every player by itself and start over each period. A player who had not finished it pays the penalty (a list of
actions) and the signal `quest-failed:<id>` fires. Claiming any quest fires `quest:<id>`.

`Routine.daily(id, penalty)` and `Routine.weekly(id, penalty)` start over at the server's reset (00:00 UTC, weeks on
Monday, unless an admin changed it). `Routine.repeatable(id, wait)` is not given by itself: the player starts it,
and can start it again once `wait` has passed since the claim; it has no penalty, and the wait may be zero.

For every kind: a quest finished but not claimed when it starts over is claimed for the player, who is told. The
penalty is owed only for a period the player joined, left unfinished and followed by the next one; after a whole
period away nothing is owed. What `gives` lists stays once claimed, and skill points are paid on every claim. While
a player's progress cannot be saved, nothing of theirs starts over.

A quest can require other quests to be claimed first. Missing and circular requirements are logged for the quests
registered by the server's start only; one registered later is not checked and stays locked. A required quest that
repeats stops counting as claimed each time it starts over.

## Shop (`api.shop()`)

An `Offer` has a price in an energy and a list of actions to run for the buyer. Register the currency as an
energy that starts empty (`new Resource("gold", "Gold", 1_000_000, 0).startingEmpty()`) and give players access
to it with an `EnergyAccess` contribution.

## Track on HUD

HelixCore puts a player's chosen quest or contract into ControlCore's `hub().tracking()` box, with the id
`helixcore:goal`. It happens when the player presses Track, runs `/hx-track`, or a mod calls `tracking().track`.

## Hub pages

HelixCore adds nine pages to ControlCore's Mod Hub, open to every player: `helixcore:skills`, `helixcore:abilities`,
`helixcore:traits`, `helixcore:races`, `helixcore:quests`, `helixcore:training`, `helixcore:bonds`,
`helixcore:forms` and `helixcore:info`. An addon changes them through ControlCore's `hub().extensions()`.

Skills, Races, Training and Info card have buttons. Start, Claim, Track and End stay on `/hx-hub`.

Element ids: `heading`, `subtitle`, `numeral`, `bar-0`, `bar-1` and so on, `cards` (the grid), and `empty` when
there are no cards, bars or subtitle. A card's id is `card|` followed by the action of its button, or by its title when
it has no button; a repeat gets `-2`, `-3` and so on. An id made from a title follows the player's language.

## Summons (`api.summons()`)

A `Summon` is a creature a player owns a number of and calls to their side: its NPC role, how many one player
can own, and optionally the NPC role it is captured from. After killing that role a player has 30 seconds to
`captureRecent` (the `capture` action). `call` spawns one next to them; `dismiss` sends them away.
A role that the game takes away by itself is refused here and as a rival kind: nothing is registered and the
log says why.

The game has no built-in "fights for this player", so a summon is put on its owner's side with what the game
does have: a shared spawn lineage (NPCs treat it as friendly) and the owner's target set as the summon's locked
target. Whether a summon then fights depends on its NPC role; this is unverified.

### When a paid summon does not happen

A summon, dismissal or capture runs after the price is taken. When it is refused and it was all that was bought, a
shop offer, a rite, a `ScriptedAbility` and a scroll that holds one give the price back and tell the player. An
`Ability` a mod wrote itself keeps its price: HelixCore cannot know what else its `onUse` gave. Calls and results
of the existing API are unchanged.

The signals `buy:<offer>`, `rite:<id>`, `ability:<id>` and `scroll:<id>` of such a purchase fire only once the price
stands, on the thread that settled it, and never for a price that was given back. They fire even if the player has
left by then, so a listener must not assume the player is online. A purchase with no summon action fires them at once.
A combo counts a refunded press as never made: it pays `combo:<id>` and runs its result only once the price of every
press in it stands, so it too can arrive after the player left.

## Named summons (`api.individuals()`)

A named summon is a summon with a record of its own: `name` turns one unnamed summon of a kind into an
`Individual`, `find(id)` and `findByBody(body)` look one up, `rename`, `call`, `sendAway` and `release` act on it, and `resetName` is for admins. A name is one line
of at most 32 UTF-16 units (a rare letter counts as two): letters, combining marks, numbers, spaces, straight
apostrophes, full stops and hyphens, with at least
one letter or digit. Characters that are drawn as nothing (fillers, joiners, variation selectors) are not. Nothing else is allowed, and every way in checks it the same. `listen` hears records being
made, changed, died, revived and ended.

`adopt` makes a record of any loaded creature, for a player or for nobody; it is for admins and mods, not a way for
players to tame. An adopted creature has a `role` instead of a `summonId`, may have no `owner` and may have no `name`,
so do not assume any of the three. A summon kind's limit does not count it; the player's or group's creature limit and the server's do, and
a dead one counts against the server's only. It stays
out across a restart, `sendAway` removes its body and `call` makes a new one, so what a mod put on the body is lost. A
dead one keeps its record with `diedAt`, and `call` refuses it. `releaseUnowned` is for admins: it refuses a record that a
player or a group owns, and does not ask who calls.

The methods that change something save a file and may wait for a world, so do not call them on a world thread. They
check that the record is the owner's you pass, not who is asking: your mod checks that. Apart from a group's creatures (below), no call asks for a
player's right, because your mod is trusted: that includes `all`, `adopt`, `releaseUnowned` and `resetName`, which the
commands give to admins only. The server log says which class called `resetName`.

A mod can add kinds of adopted creature: `register(modId, priority, new CreatureKind("mymod:dragon", name, role,
returns, returnAfter, ownerMayRelease))`, then `adopt(body, owner, "mymod:dragon")`. It is refused, with nothing
saved, when the kind is not registered or the body's role is not the kind's. The level range is the one
`api.creatures()` gives the role. `returns` false means players cannot bring a dead one back; `revive(id)` still can.
`returnAfter` replaces the server's wait (`null` keeps it) and `reviving` rules run after it. `ownerMayRelease` false
keeps the owner from releasing one that is alive or can still return; a dead one that does not return can always be
released, and admins' releases still work. A saved creature keeps the role it had, also if a later version of your mod
gives the kind another. While the kind is not registered (the mod is gone, or the `Subscription` is closed) its
creatures are kept, renamed, sent away and released as before, and cannot be called, revived, given or accepted. A
role the game does not have is logged once at start.

`revive(id)` brings a dead adopted creature back at once and for nothing; limits still hold, and it is away until
called. Players pay: `terms(id)` says the wait after death and the cost (`null` for free), and
`reviving((dead, terms) -> ...)` lets your mod change them for one creature or refuse with its own reason. A rule that
throws refuses the revival. `revivals()` counts how often a creature came back; one that did drops nothing.

A group may own an adopted creature: `group()` is its id, `owner()` is null, and `ofGroup(groupId)` lists them.
`rename`, `call`, `sendAway` and `release` take the acting player, who needs the group's `CREATURES` permission; a
release by anyone but the leader tells the leader. `accept` of a creature offered to a group needs it too.

Only adopted, living creatures change owner. `give(id, Recipient)` moves one at once, with limits but no accept.
`offer(giver, id, Recipient)` moves it only when the other side calls `accept(player, giver)` within 60 seconds: that
player, or for a group its leader or a `CREATURES` holder. One offer per giver; it ends on leave or restart.
A group's creature cannot be offered, only moved with `give`, and only a member can offer a creature to a group.

`tie(id, new Individual.Tie(kind, record, player))` says who the other is to this creature: `parent`, `child`,
`partner` or your own `mymod:kind`. It is saved on one record; `ties(id)` also finds what other records say about this
one, with `parent` read as `child`. A tie to a released creature disappears; one to a record that cannot be read stays,
marked `unknown`. `untie` removes a built-in tie from either side, and a mod's kind only from the record that holds it.
`setField(id, "mymod:name", value)` keeps your text on the record: at most 16 keys of 256 characters per mod, kept
also while your mod is not loaded. No effect comes with any of these, and no right is asked.

`whereabouts(creature)` says whether it is dead, away, in an unloaded area or here, and for one that is here its
health and place, read every few seconds while its owner is online.

`order(owner, id, stance)` tells one creature that is out to `FOLLOW`, `STAY`, `WANDER` or `PROTECT`, and
`NONE` takes it back; `stance(id)` reads it. A follower walks with its owner and joins their fights. One that
stays or wanders attacks nothing by its owner's doing and is not brought back for straying; a recall of all
summons brings it and ends that order. A guard walks with its owner and only goes after whoever hurts them.
The order for all summons to be passive comes first. An adopted creature does not fight for its owner, so it
refuses `PROTECT` (`Individual.CannotProtect`). Sending a creature away, calling it again or a restart ends its
order. An admin can set a wait before the same creature can be called again (`Individual.CallWait`); it is off
unless set.

`mayRide(player, entity)` says whether that player may ride the creature: a summoned one only whoever summoned it, an
adopted one its owner or the owning group, and anyone for a wild one.
With the "Riding needs familiarity" setting on, it is also false for a rider the creature does not know well enough or is
hostile to; Hytale's tamed horse, camel and ram remember nobody unless a pack gives them rules.

The server log gets one line when a ride ends, with the kind, its length and the fastest sideways speed seen
(up and down does not count). Nothing limits or punishes speed.

`answererOf(entity)` says who answers for any creature, an unnamed summon included, as HelixCore's rules for a hit do:
an `Answerer` with a `player` or a `groupId`, never both, or empty for a creature of nobody and for an id HelixCore does
not know. Call it on any thread, a world thread included; it saves nothing and waits for no world. A saved creature
answers also while it is not loaded. An unnamed summon answers while HelixCore counts it as out, loaded or not, and not
after a restart or the removal of its world.

`keeps(entity)` is for cleanup and overload mods: true for a body they must leave alone, which is a summon, a creature
with a saved record (a pet, a companion, a camp member, also one of nobody), a townsperson who moved into a home, a
rival, or a body left in the world because its record cannot be read. It is true for the body of a player who is online too: no cleanup may ever remove one. Call it on any thread.

Another player, or their creature, hurts a player's summon or adopted creature only where PvP is on in that world and
the groups let them harm the owner (`protectedFrom`); otherwise HelixCore takes the damage away before anything reads
its amount.

```java
// The player or the group that answers for a creature, such as the one that killed somebody.
var who = api.individuals().answererOf(entity);
boolean rides = api.individuals().mayRide(player, entity);
var leaveIt = api.individuals().keeps(entity);
```

Creature gear: `gear(id)` lists what a record keeps until it ends, also after a death (it asks no permission, as `find` does; show it only
to who may act on the creature). `giveGear(player, id)`, `takeGear(player, id, item)` and `collectGear(player, id)`
check the player, wait for the player's world, and answer `false` or `0` when nothing moved. `collectableGear(player)`
is the ended records whose items that player may collect. Giving is refused with `Gear.GearOff` while the
`helixcore:creature-gear` setting is off; taking and collecting still work. A dead creature cannot be given an item
(`Gear.Dead`), but its gear can be taken back without reviving it. A creature gets only an item's base power: the
player's upgrade level never applies.

## Constructs (`api.constructs()`)

The shapes players save and build. The calls are the ones behind `/hx-construct-save`, `-choose` and `-delete`, with
the same limits and refusals. The commands ask before they replace or delete a saved construct; these calls do not.
`save` reads the world, so the player has to be in one.

```java
var saved = api.constructs().save(player, "Hammer", 3);
api.constructs().choose(player, "Hammer");
var kept = api.constructs().of(player);
api.constructs().delete(player, "Hammer");
```

## The tracked goal (`api.tracking()`)

`track` puts a quest or contract of an online player on their screen, as `/hx-track` does. It takes the goal's id, a
quest's id or its name.

```java
var tracked = api.tracking().track(player, "demo:hunt");
```

## Who may call what

**No API call checks a server right**, apart from the two below. A command checks the right before it runs; a call does the work for whoever
your mod passes in. Your mod decides who may make it. What a call does check are the rules of the thing itself, such
as a group's permissions for the acting player. Calls also do not ask twice, as some commands do.

Some of what a player meets before a button works is not part of the call: `tribes().befriend` does not
ask where the player stands, as the Home card does (the price and the group right still apply); `forms().enter` takes no
ability cost (the form's own cooldown holds); `genetics().assign` takes no reset item.

`admin` below is `ofatech.helixcore.admin`, `rivals` is `ofatech.helixcore.rivals` and `encounters` is
`ofatech.helixcore.encounters`. Commands not listed need no right.

| Command (`/hx-`) | Right | Call |
|---|---|---|
| `grant`, `revoke`, `use` | admin | `abilities()` `grant`, `revoke`, `use` |
| `race`, `gene-express`, `gene-reveal`, `gene-mutate`, `transmit`, `heir`, `gene-restore` | admin | `genetics()` |
| `trait` | admin | `powers().set` |
| `points`, `reveal`, `respec` | admin | `progress()` |
| `xp` | admin | `levels().addXp` |
| `unlock`, `choice-clear` | admin | `choices()` |
| `offer-give` | admin | `offers().give` |
| `form` | admin | `forms()` `enter`, `leave` |
| `ability-groups` | admin | `abilities()` `groups`, `setGroupOff` |
| `attribute-max` | admin | `levels()` `maximums`, `setMaximum`, `clearMaximum` |
| `area`, `area-remove` | admin | `areas()` `setArea`, `removeArea` |
| `age-year`, `age-gain` | admin | `aging()` `setYearDays`, `setYearGain` and their `clear` calls |
| `lineage-of` | admin | `genetics()` `of`, `sire`, `sired` |
| `age-add`, `bond-age` | admin | `aging().add`, `bonds().age` |
| `flag` | admin | `flags().set` |
| `standing`, `energy` | admin | `standings().add`, `energies().add` |
| `afflict`, `cure` | admin | `afflictions()` |
| `weapon-xp` | admin | `weapons().grow` |
| `refresh` | admin | `abilities().refresh` |
| `theme` | admin | `theme`, which only sets the fallback for HelixCore's own screens and pages |
| `creatures-forget` | admin | `memory().forget` |
| `bestiary-grant`, `bestiary-reset` | admin | `bestiary()` `mark`, `reset` |
| `fit`, `summon-give` | admin | `items().fit`, `summons().give` |
| `unique-claim`, `unique-release` | admin | `uniques()` |
| `home-beds`, `discover` | admin | `homes().rules`, `travel().discover` |
| `group-main-for`, `wars`, `war-end` | admin | `groups()` `mainByAdmin`, `wars`, `endWarByAdmin` |
| `faction-end` | admin | `factions().end` |
| `contracts-all`, `contract-end`, `item-moves`, `item-settle` | admin | `contracts()` `all`, `cancelByAdmin`, `unfinishedMoves`, `settle` |
| `adopt`, `adopted`, `adopted-give`, `adopted-revive`, `adopted-release`, `summon-name-reset` | admin | `individuals()` `adopt`, `all`, `give`, `revive`, `releaseUnowned`, `resetName` |
| `absent-creatures`, `absent-release` | admin | `individuals()` `all`, `release` with the owner. `release` keeps to the kind's `ownerMayRelease`; the command does not |
| `tribe-found`, `tribe-list`, `tribe-stop`, `tribe-start`, `tribe-remove`, `tribe-rank`, `tribe-untie` | admin | `tribes()` |
| `rivals`, `rival-send`, `rival-end`, `rivals-forget` | rivals | `rivals()` |
| `encounters`, `encounter-start`, `encounter-stop` | encounters | `encounters()` |

Two rights sit below the commands and hold however the power is reached: `ofatech.helixcore.construct` to place a
construct's blocks, and `ofatech.helixcore.flight.break` for a flight that breaks blocks.

## What an admin command can do

Experience for a weapon (`/hx-weapon-xp`), the held scroll (`/hx-read`), ending cooldowns and daily limits
(`/hx-refresh`) and the group a player's commands act on (`/hx-group-select`). No right is asked for: your mod
decides who may call them.

```java
api.weapons().grow(player, "demo:blade", 100);
var read = api.abilities().read(player);
api.abilities().refresh(player);
var selected = api.groups().select(player, "g1");
```

## Everything registered

Read-only copies of the full registries. They are not what a player may see: secret nodes, quests that cannot be
started yet and places not yet found, other players' places included, are all in them.
`api.abilities().listed(player)` is what the screens show one player: the same, without ready-made powers they do not own.

```java
var abilities = api.abilities().registered();
var quests = api.progress().registeredQuests();
var trees = api.progress().trees();
var races = api.genetics().races();
var options = api.choices().registered();
var powers = api.uniques().registered();
var places = api.travel().registered();
var forms = api.forms().registered();
var energies = api.energies().registered();
var weapons = api.weapons().registered();
var standings = api.standings().registered();
var drills = api.training().drills();
```

## Spells of one's own (`api.spells()`)

`elements(player)` and `shapes(player)` are the parts the player has learnt, `strongest(player)` how strong a spell they can
compose, and `of(player)` the spell they have. `compose(player, element, shape, strength)` checks what `/hx-spell` checks
and returns the same line. New parts are registered through the content API.

## Instances

The `EnterInstance` action sends a player into a new copy of one of the game's instance worlds (a folder under
`Server/Instances/` in an asset pack) and `LeaveInstance` brings them back. How long an instance lives is set in
the instance's own world config.

## Groups (`api.groups()`)

A group has a type (its rules), a rank per member, experience from what members do, and perks members share.

- A `Group.Type` sets the size limit, the ranks from lowest to the owner's, whether members can hurt each other,
  whether allies are protected, and after how many days offline an owner loses the lead. `Group.Type.PARTY` is
  always there.
- A type made with `secret` lets a member `hide` the membership from players outside the group, unless they own it or
  it is their main group. Mods still get hidden members from every call and event: before you show who is where, ask
  `group.shows(member, viewer)` or `visible(viewer, subject)`.
  Hiding and showing send no event, because it would name the hidden player to every listener: ask again when you
  need it rather than keeping a copy. `visible` leaves hidden members out; `Group.members()`, `find`, `all` and
  events do not. Whoever is hidden stays hidden when the type stops being secret or its mod is removed, and can still
  show themselves with `hide(player, groupId, false)`, the Group tab or `/hx-group-show`. Hiding is not perfect: somebody can notice that a hit
  between two players does nothing, or that a group has a member they were never told of.
- Members join by an invitation (it holds for a minute) or, for a group that is `open`, by asking; the owner
  answers. The owner can `kick` (with a ban, an exile: the banned are refused without being told why),
  `promote`, `transfer` the lead and `disband`. When the owner leaves, the best-ranked member takes over; among equals, the one who joined first.
- Two owners who both call `ally` for each other ally their groups.
- A `Group.Perk` can need a group type, a group level, members online, members nearby, a rank, and can grow
  with the members nearby up to a cap. `loners` is what players in no group have.
- `reward` makes a member's signal worth group experience; `share` also fires it for the members near them.
- The action target `GROUP` reaches the other members in range: a roar that strengthens the pack.
- A `Relation` names two sides. `sideId(groupId)` is the side of a group: its faction's id when it is in one, otherwise its own.
  Compare with it instead of the group id.

## Factions (`api.factions()`)

Groups joined into one. Only group types that can go to war take part. `invite` offers another group to join, or to
found a faction with a new name; `accept` takes the offer. Offers are not kept through a restart. A group decides
itself whether it joins or `leave`s; only the leading group can invite, `remove` and hand over the `lead`. In every
call the player needs the group's permission for relationships. A faction with one group left ends, and `end` ends
one for admins. `onChange` tells what happened once it is saved. Group and faction refusals' `Error.message()` carries a translation
key (`helixcore.refusal.*`, in en-US, pt-BR and es-ES); `description()` stays English.

A faction is one side: wars and relationships are between sides, and only the leading group's members decide them
(`Faction.NotLead`). A group's own partnership, alliance or rivalry and its open offers end when it joins. While a war
is declared, nobody joins, leaves, is removed or takes the lead (`Faction.AtWar`); a group can still disband, and its
members wait for the war like the others. A faction cannot declare war on a side that a member group other than the
leading one has a non-aggression contract with (`Faction.NonAggression`). Groups that a hired-fighters contract sets
apart cannot come together (`Faction.HiredFighters`), and such a contract cannot be offered within one faction
(`Contract.SameFaction`). `warBar` and `joinBar` on `GroupService` belong to contracts and are not for mods.
Two groups of one faction are no sides to each other (`Group.SameSide`).

When `contracts.json` cannot be read, nobody joins a faction and a faction cannot declare war
(`Faction.ContractsUnread`); wars between lone groups go on. A single damaged contract stops only a join or a faction
war between the groups it names, and one whose groups cannot be read stops all of them.
`api.groups().damaged()` and `api.contracts().damaged()` count what cannot be read. A group whose saved faction cannot be read starts no new
war, relationship or contract (`Faction.Damaged`). While a saved entry that may be a war names fewer than two sides
that can be read, or an entry's kind or id cannot be read, or the relationships or factions cannot be read at all, no war is declared and no faction is joined (`Group.WarsUnread`, and
`damaged().warsUnread()`). `Faction.ContractsUnread` for one pair of groups tells a player that
some damaged contract names both of them. A war that cannot be read still counts for joining, leaving and waiting. A
saved wait that cannot be read is kept: its player waits until every war there was at the start is over. A save file
that cannot be read is first copied to `.broken` (then `.broken-2` and so on) and is not written over without a copy.
Until the next restart `api.groups().damaged().setAside()` and `api.contracts().setAside()` say so to admins. A list of
relationships, waits or factions of the wrong shape is kept as one entry of a list and does not cost the groups.

A group call answers before `groups.json` is written. Group and relationship listeners hear a change after it is
written, in the order of the changes. While writing fails they wait, and it is tried again every 5 seconds; beyond 1000
waiting events the oldest go out unsaved, and a protected file holds none. `contracts` treat a group as gone only once
its end is written.

An outsider hears `Group.Full` only when the members they can see fill the group. Otherwise a request is taken and
whoever answers it hears `Group.Full`; the request is kept. An invited player whose group is full through hidden
members gets `Group.Refused`, so a refused invitation with room in sight can mean a full group, or a ban.

When one group is left, it takes over the faction's wars, relationships and offers, and their `Relation.id` changes. `onRelation` says nothing about
that move; listen to the faction's `ENDED`. When an admin ends a faction with several groups, its wars and
relationships end.

## Asking before a step that cannot be taken back

The API does at once what it is asked. Some of HelixCore's screens and commands ask twice and others act at once. A
screen of yours must ask twice:
show what would happen, ask again, and when that changed in between, show it again instead of acting.

| Call | Show first |
| --- | --- |
| `factions().accept` | the faction's wars, relationships and contracts that become the group's; its own partnership, alliance, rivalry and offers end |
| `factions().leave`, `remove`, `lead`, `end` | what the group or faction loses; with one group left, that group takes over the wars and relationships; an admin's `end` of several groups ends them |
| `groups().war` | that the alliance or partnership ends at once, the warning time, the side's groups, and that nobody in them can change their main group until it ends; a non-aggression contract it breaks and what that costs |
| `groups().end` (a relationship) | what is no longer shared or protected |
| `groups().disband`, `leave`, `kick`, `transfer` | who loses the group, its level and perks, and who leads it afterwards |
| `groups().main` | that a hidden membership made main is shown to everybody |
| `contracts().sign` | the terms, what each side loses if it breaks them, and that it is then binding |
| `contracts().cancel`, `withdraw`, `cancelByAdmin`, `settle` | what returns to whom; a `cancel` the other side already asked for is final |
| `individuals().adopt` | the creature's kind, level and how many it remembers, and whose it becomes; then adopt that same one |
| `individuals().sendAway`, `call` of an adopted creature that has a body | that what the body carries is lost |
| `individuals().releaseUnowned` | that the record is gone for good |
| `individuals().offer`, `give` | whose it becomes; to a group, the giver cannot take it back |
| `individuals().release`, `rivals().end`, `forget`, `bonds().end` | that what is named is gone for good |
| `individuals().resetName` | the name that is lost |
| `progress().respec` | every node of the tree and what it gave; skill points come back, energy and item prices do not |
| `abilities().revoke` | the ability leaves the player's slots and turns off; its mastery is kept |
| `choices().clear` | what the choice gave |
| `uniques().release` | that anyone can claim the power next |

A payment is taken before what it pays for is saved. A crash in between costs the payment; nothing is ever given
without it. When a later step fails, what was taken is given back, and what cannot be given back is logged. An
offer of the shop that fails while being given stays paid (`Shop.Failed`), because part of it may have arrived.
While a player's progress cannot be saved (a value made by a newer HelixCore, or one that cannot be read), `buy` takes
nothing and refuses with `Shop.NotSaved`.

Known limit: saved values reach the disk within 5 minutes. A server that crashes, or a disk that refuses until
the server dies, can keep one half of a recent purchase or journey, such as the items without the price paid.

## Camps of creatures (`api.tribes()`)

A camp is a group of creatures that gathers wood and builds huts. A camp of kind `helixcore:village` is a village of the game's own: it has no members, is never tended, and its id of kind cannot be registered. New land raises the built-in `trork` kind, and also the kinds that ask with `newLand(kind, true)`. A mod can register a kind of its own, with its ranks and the trees its camps may cut, ask for a camp, and stop, start, rank or remove camps (a village refuses stop, start and remove). A camp whose kind is not registered lies dormant and is kept. `replace` changes a kind of your own in one step; closing it and registering again would leave its camps without it for a moment.

```java
TribeRank digger = new TribeRank(
        "digger",
        Text.of("Digger"),
        0,
        Set.of(TribeRank.Right.CUT, TribeRank.Right.BUILD),
        0,
        Duration.ZERO,
        0);
TribeRank boss = new TribeRank("boss", Text.of("Boss"), 1, Set.of(TribeRank.Right.LEAD), 0, Duration.ZERO, 0);
api.tribes().register("mymod:kobold", new Ranks(List.of(digger, boss)), TreeKind.standard());
api.tribes().found("mymod:kobold", "default", 100, 200, answer -> System.out.println(answer));
api.tribes().peoples().forEach(people -> System.out.println(people.kind() + " for " + people.race()));
api.tribes().registerPeople("mymod:golem", new TribesApi.People(false));
api.tribes().camps().forEach(camp -> api.tribes().stop(camp.id()));
api.tribes().onChange(change -> System.out.println(change.what()));
api.tribes().camps().forEach(camp -> {
    if (api.tribes().befriend(player, camp.id())) {
        api.tribes().part(player, camp.id());
    }
    api.tribes().untie(camp.id());
});
api.tribes().of("my-group").forEach(ours -> {
    System.out.println(ours.tie());
    api.tribes().neighbours(player, ours.id()).forEach(near -> System.out.println(near.standing()));
});
api.tribes().rule(new CampRule() {
    @Override
    public boolean mayFell(Camp camp, BlockSpot base) {
        return base.y() > 40;
    }
});
```

Every race but the Trork has a kind of its own with no call: `people:` and the race's id, with the built-in ranks and trees. `peoples()` lists those that can be founded, `registerPeople(race, new TribesApi.People(false))` takes a race's away and `new TribesApi.People(true)` gives it back; the later call wins, and closing one takes back what it said. A kind you register for a race takes the generated one's place: change ranks and trees that way, and camps already founded of the generated kind follow yours. `new TribesApi.People(true, List.of("mt:mars"))`, or `"home"` on a `campRaces` entry, says where its people lives: a world's name, or with MultiversalTale a place, anything that place is in, or the other universe it is in (while "Other universes" is on). The server setting "Race peoples" switches all generated kinds off. Camps of a kind that is off lie dormant and are kept. New land and the tick that gives every race a tribe found them too, as `found` and the admin command do. `new TribesApi.People(true, List.of(), "", false)`, or `"newLand": false` on a pack's `campRaces` entry, leaves a race with only the tribe of its own: new land raises no more of it, a mod's own kind for that race included. The default is true, and it says nothing about the Trork. A race the game has villages of says what their spawn markers start with, `new TribesApi.People(true, List.of(), "Goblin_")` or `"villages": "Goblin_"` on a pack's `campRaces` entry: they are recorded as its camps, and none is founded for it in the normal worlds while "Native villages are camps" is on.

`befriend(player, camp)` ties the player's chosen group to a camp for 20 of their berries, `part(player, camp)` and `untie(camp)` end it, and `of(groupId)` lists a group's camps. `buyWood(player, camp)` lets a member of the tied group with the creatures right buy 10 of the camp's wood for 10 berries while standing in it; the camp keeps 100 trunks, and wood with no room in the bag goes back with its berries. `raid(player, camp)` lets a player at war with that group take 10 wood while standing in the camp with none of its warriors within 16 blocks, once a day for each camp; it is never possible on a village or while camp warriors do not fight in group wars, and it waits for the player's world. `befriend` can wait for the player's world, so do not call it holding the thread of another world. The camp's members count towards the group's creature limit; a group can end up over it (a lowered limit, a returning camp mod, an heir), and nobody is removed. If an admin raises the camps-per-group limit above 1, the camp card seen from far away shows only one of them.

`neighbours(player, camp)` gives what the camp's card tells a member of the tied group: the nearest 4 camps of the same world within 400 blocks, each with `WAR`, `WAR_SOON`, `ALLY` or `NEUTRAL`. It is empty for anyone else and while the groups cannot be read.

A `CampRule` has a say before a founding, a felling, a hut layer, a tie and a village becoming a town (`mayBecomeTown`; `camp.growth().town()` reads it). A town has twice the places in every rank with `GUARD`; `ranks(kind)` still gives the places below a town. `mayTie` is asked before the berries are taken and again as the tie is saved, on the caller's thread; one that throws refuses. A founding a rule says no to is refused for good: that land never gets a camp. A rule that throws does not allow the step either, but the land keeps waiting and is asked about again later. `mayFell` and `mayBuild` are asked again on the camp's later turns, so a no there only holds the camp back while you keep saying it.

A rank's rights may also be `FORAGE`: the built-in Trork camp gives it to workers, who pick the camp's ripe berries. Picking never depends on the job - a camp without a Forager right, or without one alive, picks as today - and it adds no food, only the camp's work time. The Home card names the camp's forager with one line.

`registerLook(race, role, prefab, from)` gives the camps of a race their own body role and hut prefab, and `look(race)` says what they get now. The race ids are those of the players' races, and `register` and `replace` take one. Register while your mod loads: camps wait for the server to finish booting, and a look registered after that changes their bodies when their turn comes. Calling `registerLook` again also makes HelixCore look for a prefab it could not find.

`registerHuts(race, learningSpeed, huts, from)` gives the camps of a race bigger huts to learn from their own finished work, each a `HutDesign(prefab, knowledge, beds)`; `huts(race)` lists them in the order they are learnt. `registerHuts(race, huts, from)` sets no speed: the race then learns as fast as the `helixcore:training-gain` its genes are sure to give, from 0.5 to 2, and 1 without one. What a camp has learnt is `camp.growth().knowledge()`.

Listeners hear about camps founded and ended, members joining, dying and changing rank, trees felled, huts finished, and camps tied (`TIED`) and untied (`UNTIED`, where `camp().tie()` is the tie that ended). They run on a thread of their own, after the change is saved.

## Calendar (`api.calendar()`)

`kept()` says whether a pack gave the server a calendar, `seasons()` lists its seasons with their days, and
`date(worldId)` gives the year, the day of the year and the season there. Every world follows the main world's day.
Without a calendar this API says there is none, while the condition `season:` follows the id of MultiversalTale's season
of the world, if that mod has one there.
The date is empty with no calendar, and for a moment after a start. It never waits and can be asked from any thread.

## Contracts (`api.contracts()`)

Agreements between two groups that the server judges by itself: non-aggression, with or without deposits,
deliveries, and fighters hired to defeat members of a third group. Anything with items needs the server setting `helixcore:contract-items`, which is off by default.

```java
var peace = new Contract.Offer(Contract.NON_AGGRESSION, Contract.Side.PAYER, List.of(), "", 0, 7);
api.contracts().offer(player, groupId, otherGroupId, peace);
```

- Both groups `sign`, the offering one too, and it counts from then on. The player needs the group's `CONTRACTS`
  permission.
- `handIn` takes the stack the player holds: the payment or deposit before the signing, the goods after it. Both groups
  must have handed in what they owe before either can sign, and a hand-in while the contract is still an offer clears the signatures.
- `collect` gives a player what waits for their group after a contract ended; a blank group is their own list.
  `collections()` shows what waits for whom. `handIn` and `collect` answer later, so never wait for them on a world's
  thread.
- `withdraw` before both signed, `cancel` afterwards; a cancellation needs both groups.
- Hired fighters name a `targetGroupId` and a `goal`. A defeat counts when the target is the victim's main group and the
  fighters are the killer's. The same player counts once a day, and duels never count.
- `register` adds a kind of contract of your own. Your mod calls `fulfilled` or `broken` when it is decided. At the end
  date an undecided one is broken by the doer, or cancelled if your mod is gone. `terms()` lists every kind.
- `onChange` tells of every step on a background thread. The contract's `state()` and `history()` say how it ended.
- `all`, `cancelByAdmin`, `unfinishedMoves` and `settle` are what admins use; `settle` refuses an answer that goes
  against the player's file. `api.groups().all()` lists every group.
- A group can have three offers open to the same other group (`Contract.TooManyToThem`). What a group receives in
  total is not limited.
- `fulfilled` and `broken` take your mod id, as `register` does, and refuse a kind another mod registered, so no mod
  ends another's contract by mistake. This is not security: mods are trusted code, and `settle` does not ask who calls.
- A change that cannot be saved is refused with `Contract.NotSaved`, and nothing changed. The one
  exception is `Contract.NotSavedYet` when moving items in: they have left the bag, and the contract gets them later.
- Never change a contract from code that runs while HelixCore is changing a group, such as an effect or power listener
  that a group's bonus sets off: it is stopped with an error, because waiting could freeze the server. Do it on your own
  thread or a moment later. Reading (`of`, `all`, `find`) is fine anywhere, and so are group, faction and war listeners,
  which HelixCore tells on a thread of their own.

## NPCs with powers (`api.creatures()`)

A `Creature` says what every NPC of a role is: its level range, what all of them have, traits that grow with
the level, and tactics (which ability it uses every so many seconds, optionally only below a part of its
health). Such an NPC is a holder of powers like a player: pass `PlayerId.of(itsEntityId)` to the powers,
abilities, forms and actions APIs. What an NPC holds is kept in memory only and given again each time it enters
the world; its abilities cost it no energy. Killing one fires `kill-level` with its level as the amount.

How many players one creature remembers is yours to set, without a ceiling. The cost follows the players it has
really met, not the number you allow. Measured on a development PC for one creature with a record: at 1,000
remembered players about 110 KB and some 10 ms to save or load; at 10,000 about 1 MB, 50 ms, and 8 ms on the world
thread each time its memory changes; at 100,000 about 11 MB, 400 ms to load, and 70 ms per change, which players
feel. Records are saved in the background and read when the server starts, so the load times add up over all of them.

Not for NPCs yet: genes, skill trees, quests, accessories and item powers, movement kits, and looks.

## Reactions and milestones

`api.actions().on("quest:mymod:daily", actions)` runs actions for a player whenever a signal fires for them:
quest rewards, a death penalty, gold per kill. A `Leveling.Milestone` gives contributions from a level on, and
with a choice only while that class or title is chosen: a class's skills unlocking at levels 55, 70 and 90.

## Forms (`api.forms()`)

A form is another shape a player takes for a while: a wolf, an alien, a suit powering up. While in it they have
what it gives; a player is in one form at a time. A form ends when its player leaves the server, unless it says
otherwise:

```java
forms.register(werewolf.keptOnLogout(GeneTrigger.Condition.knownNight()));
```

On joining, the player is in it again with the time that was left and no second `form:<id>` signal, if the condition
holds then (`keptOnLogout()` always holds). If it does not, the cooldown counts from when they left. If nobody can
say, because the mod that answers or the form's own mod is missing, the save waits.

`forms.learned(player)` lists the forms an ability the player owns can put them in, each with that ability. Nothing
is saved for it: a form goes when the ability does. A `ScriptedAbility` answers from its actions; an ability written
in code overrides `entersForm()` to appear.

The condition is asked as the player enters the world, when blocks, items and places around them may not be loaded.
If yours cannot tell yet, answer empty (`Condition.ask`), never `false`: empty keeps the save and asks again every 5
seconds of that visit, `false` drops it.

```java
forms.register(Form.of(
                "mymod:wolf",
                "Wolf",
                List.of(
                        new Contribution.Look("model", "Wolf"), // the whole body becomes that model
                        new Contribution.TraitBonus("helixcore:move-speed", 1.4)))
        .lasting(Duration.ofSeconds(60)) // ends by itself; leave it out for "until left"
        .withCooldown(Duration.ofSeconds(30)));
forms.enter(playerId, "mymod:wolf"); // Form.Unknown or Form.OnCooldown; fires the signal form:mymod:wolf
forms.leave(playerId);
```

## Items and accessory slots (`api.items()`)

An `ItemPower` is what an item gives while it is `HELD`, `WORN` (armour), in an `ACCESSORY` slot, or `ANY` of them.
Accessory slots are extra equipment slots every player has; an item goes in a kind of slot only after `fit`.

```java
items.register(new AccessorySlot("ring", "Ring", 2));
items.fit("Some_Game_Item_Id", "ring");
items.register(new ItemPower(
        "Some_Game_Item_Id",
        ItemPower.Where.ACCESSORY,
        List.of(new Contribution.EnergyAccess("willpower"), new Contribution.AbilityGrant("mymod:construct"))));
items.register(new ItemPower(
        "Some_Armor_Id", ItemPower.Where.WORN, List.of(new Contribution.TraitBonus("helixcore:flight", 1))));
```

Players open their slots with `/hx-accessories` or the "Accessories" key: a page with the accessory slots above
their own items, as real item slots. Dragging an item onto a slot puts it on, dragging it back takes it off, and a
double click does either. `/hx-equip <slot> <number>` puts the item in hand into that slot, and
`/hx-unequip <slot> <number>` takes the item out of it. The item is kept whole (durability and other data) and is
never dropped: it stays in its slot when the inventory is full. What a player carries is checked once a second.

## Actions and scripted abilities (`api.actions()`)

An `Action` is one thing an ability does, as data: `Damage`, `Heal`, `Effect`, `Launch`, `Push`, `Projectile`,
`Particles`, `Sound`, `Animation`, `AddEnergy`, `Bonus`, `EnterForm`, `LeaveForm`, `Signal` and others (see `Action`). Those with a target
reach `SELF`, the living thing `LOOKED_AT`, every living thing `AROUND` the player, only the creatures
around them (`CREATURES_AROUND`, never a player), the other members of their `GROUP` in
range, or those `LINKED` to them. `ScriptedAbility` is an
ability made only of actions:

```java
abilities.register(new ScriptedAbility(
        api.actions(),
        new ScriptedAbility.Spec("mymod:shockwave", Activation.PRESS)
                .cooldown(Duration.ofSeconds(8))
                .cost(new Cost("mana", 30))
                .onUse(List.of(
                        new Action.Damage(Target.AROUND, 5, 8), new Action.Push(Target.AROUND, 5, 12)))));
```

`api.actions().run(player, actions)` runs them from your own ability's code.

## Hearing what happens (`api.signals()`)

`listen(modId, signal, listener)` calls your code for every signal of exactly that name; the names are in
[Signals](../wiki/Signals.md).

```java
Subscription kills = api.signals()
        .listen(
                "mymod",
                "kill",
                event -> event.what()
                        .ifPresent(role -> remember(
                                event.player(), role, event.damage().orElse(0))));
```

- `hit`, `hurt`, `harmed`, `kill` and `death` also know the damage done and its cause. All but `harmed`, and a `death`
  that nobody caused, know the other side too.
- A listener hears what already happened and cannot change or cancel it. It runs on a thread of its own, so go to the
  world's thread before you touch the game, and do not wait: a slow listener delays those of every mod.
- A signal that a group shares with members nearby counts for their quests and experience, but listeners hear only
  the one who did it.
- `hit` and `hurt` name the player as `other()` when players hurt themselves. A listener that causes its own signal
  again goes round for ever: deal damage back with no attacker, so it arrives as `harmed`, and never deal damage from
  a `harmed` listener.
- At most 1024 events wait. When that is full, listeners miss the new ones, and the log names the slowest mod once.
  Quests, experience and everything HelixCore saves never miss any, so count with a quest or a flag.
- `hit` and `hurt` reach quests before resistances, and listeners after them. A hit that is resisted completely counts
  for a quest, but no listener hears it.

## Bestiary (`api.bestiary()`)

The creatures each player has met (`SEEN`) or got the kill on (`DEFEATED`). A creature is seen when it hurts the player,
is used by them or is defeated. HelixCore lists about 30 vanilla creatures, with ids starting `helixcore:`.

Register an entry and close what comes back to take it out:

```java
api.bestiary()
        .register(
                "mymod",
                0,
                new BestiaryApi.Entry(
                        "mymod:wyrm",
                        Text.of("Wyrm"),
                        Text.of("Dragons"),
                        Text.of("Look up."),
                        List.of("My_Dragon"),
                        List.of(new BestiaryApi.Part(
                                BestiaryApi.Part.Kind.PARAGRAPH, Text.of("Sleeps a lot."), null)),
                        List.of()));
```

Players read the entries in the Bestiary chapter of ControlCore's Guide, which shows nothing of an entry they have not
met. Do not register HelixCore's entries with the Guide yourself.

The id is `mod:key` of at most 48 characters (letters, digits, `_` and `-`; the key may also have dots; case is ignored, and what is saved and signalled is lower case), an entry has at most 40 parts and there are at most 500 entries; past a
limit `register` throws `IllegalArgumentException`. A role counts for one entry: another mod's wins over HelixCore's.

`entries()` lists them, `of(player)` says what a player knows, `mark` and `reset` change it (also for an offline
player), and `onChange` hears every change. Each new step also fires the signal `bestiary-seen:<id>` or
`bestiary-defeated:<id>`, so quests and experience can reward it. A pack lists entries under `"bestiary"`, with `id`,
`name`, `group`, `hint`, `roles`, and `seen` and `defeated` parts written as `{"heading": …}`, `{"text": …}` or
`{"fact": …, "value": …}`.

## NPCs (`api.npcs()`)

- `usable(modId, priority, role, hint, handler)` puts the use prompt on NPCs of a role and asks the handler when a
  player uses one. It runs at once on the world's thread. Answering `true` stops the game's own answer and the lower
  priorities. `use.take(count)` takes from the hand, all or nothing; ask `use.plain()` first unless named and
  empowered items may go too.
- `talked(player, npc)`: call it from your dialogue, for the `talk` signals.
- Signals: `use` and `talk`, each also as `use:<role>` and `talk:<role>`; `give`, and `give:<item>`.

## Your own kinds (`api.kinds()`)

Packs can use actions, needs, conditions and gives that your mod invents. Register them in `setup()`, with your mod in
front of the id:

```java
KindsApi kinds = api.kinds();
kinds.action("mymod", 0, "mymod:shockwave", (player, values) -> shake(player, values.number("radius", 5)));
kinds.requirement("mymod", 0, "mymod:bloodline-age", (player, values) -> age(player) >= values.number("min"));
kinds.condition("mymod", 0, "mymod:full-moon", (player, values) -> moon.full());
```

`contribution(...)` takes a `ContributionKind` with `apply` and `undo`. Actions and contributions run on the thread of the holder's world;
requirements and conditions must answer at once and must not call HelixCore. The needs of nodes that buy themselves are
asked again after every purchase and reset, so a node whose need the purchase meets opens with it. Override
`check(values)` to tell the admin what is wrong with a pack when the server starts. In code, use the `Custom` record of
`Action`, `Requirement` and `Contribution`, and `GeneTrigger.Condition.is(id, values)`.

`Action`, `Requirement` and `Contribution` can get new cases: give a `switch` over them a `default`.

## Data packs (`api.packs()`)

The same content as JSON instead of Java: see [Data packs](../wiki/Data-Packs.md).

## Afflictions (`api.afflictions()`)

Things that get worse with time until cured. `afflict` starts one at its first stage and leaves a player who already has it where they are; `cure` ends it at any stage; `stage` says which stage they are in. Each `Affliction.Stage` says after how long it begins, what it warns, what the player carries in it, what happens on entering it and whether it ends the affliction.

```java
var bitten = new Affliction.Stage(
        "Bitten", Duration.ZERO, "The bite burns.", List.of(), List.of(new Action.Xp(1)), false);
api.afflictions().register("mypack", 0, new Affliction("mypack:venom", "Venom", List.of(bitten)));
api.afflictions().afflict(player, "mypack:venom");
api.afflictions().cure(player, "mypack:venom");
```

## Aging (`api.aging()`)

Things that grow older. An `Aging` runs for a player while their trait of the same id is above zero; reaching a stage fires `aged:<id>:<stage name>`. An `Aging.OfItem` turns one item into another after some days. `add` makes an age that has begun older or younger. An age may say how many of its own days make a year (`yearDays`) and give growth `perYear`; the bonus is `min(most, perDay * days + perYear * whole years)`, whole years only. An admin sets the year's length and each trait's gain and cap without writing the pack: `setYearDays`, `clearYearDays`, `setYearGain` and `clearYearGain`. The cap sits on the same side of zero as the gain. Refusals: `Aging.BadAge`, `Aging.NoSuchAge`, `Aging.NotAYear`, `Aging.BadDays`, `Aging.NoSuchTrait`, `Aging.BadGain`, `Aging.BadCap`, `Aging.NotSaved`.

```java
var elder = new Aging.Stage(
        "Elder",
        300,
        "You are an elder now.",
        List.of(new Contribution.TraitBonus("mypack:guile", 1)),
        List.of());
api.aging()
        .register(
                "mypack",
                0,
                new Aging("mypack:vampire", "Vampire", Optional.empty(), true, List.of(elder), List.of()));
api.aging().register("mypack", 0, new Aging.OfItem("mypack:young_wine", "mypack:old_wine", 7));
api.aging().add(player, "mypack:vampire", 10);
long days = api.aging().age(player, "mypack:vampire");
api.aging().setYearDays("mypack:vampire", 365);
api.aging().clearYearDays("mypack:vampire");
api.aging().setYearGain("mypack:vampire", "mypack:strength", 1, 5);
api.aging().clearYearGain("mypack:vampire", "mypack:strength");
```

## Bonds (`api.bonds()`)

Ties between two players that deepen with age. `offer` stands for 60 seconds and `accept` takes it; either player can `end` it. Signals: `bond:<kind>`, `bond-stage:<kind>:<stage name>` and `bond-broken:<kind>`.

```java
var sworn = new Bond.Stage("Sworn", 30, "Your bond holds.", List.of());
api.bonds().register("mypack", 0, new Bond.Kind("mypack:oath", "Oath", 1, 16, List.of(sworn)));
var offered = api.bonds().offer(player, other, "mypack:oath");
var made = api.bonds().accept(other);
api.bonds().end(player, other, "mypack:oath");
```

## Duels (`api.duels()`)

A fight both players agree to, which nobody dies of. A challenge stands for 30 seconds. `giveUp` makes the other player the winner. Signals: `duel:win` and `duel:loss`.

```java
var challenged = api.duels().challenge(player, other);
var begun = api.duels().accept(other);
var opponent = api.duels().opponent(player);
api.duels().giveUp(player);
```

## Encounters (`api.encounters()`)

Hytale's encounters, and what HelixCore pays those who fought in them. `reward` registers what a `HelixReward` name in an encounter file gives, `scale` makes its creatures grow with the players in it, and `onStart`, `onEnd`, `onBeaten`, `onPhase` and `onReward` tell you what happens. `start`, `stop` and `setPhase` answer on the world's thread: do not wait for them on another world's thread.

```java
api.encounters()
        .reward(
                "mypack",
                0,
                new EncounterReward("mypack:den", List.of(new Action.Xp(50)), Duration.ofHours(20)));
api.encounters()
        .scale(
                "mypack",
                0,
                new EncounterScale(
                        "Den", List.of(new Leveling.Attribute.Scaling("helixcore:strength", 0, 0.1)), 4));
api.encounters().onReward(paid -> System.out.println(paid.players().size() + " paid"));
api.encounters().start("Den", new Home.Spot("default", 0, 64, 0));
```

## Flags (`api.flags()`)

Progress the whole server shares. Setting a clear flag fires `flag:<name>` for every player online.

```java
api.flags().set("mypack:seal_broken", true);
boolean broken = api.flags().has("mypack:seal_broken");
```

## Homes (`api.homes()`)

A closed room with a bed is a home, and the closed rooms joined to it by doors are the same house. `rules` says which blocks are beds and doors and what a house needs, `register` adds a townsperson who moves into an empty home, and `invite` lets a guest into a house that asks for an invitation.

`townsperson` gives the saved creature of a resident, if there is one yet. It is the same record through death and moving house, and has no body while they have no home. Townspeople have no owner, so they cannot be given, released, renamed, called, ordered or given gear. A resident's name shows over their head when it fits the name rule (at most 32 letters, digits, spaces, apostrophes, hyphens or full stops); otherwise the game's default stays.

```java
api.homes().rules(HomeRules.DEFAULT);
api.homes().register("mypack", 0, new Resident("mypack:smith", "Smith", "Smith_Role", "beaten:Den"));
api.homes().invite(player, guest, true);
var homes = api.homes().of(player);
var standing = api.homes().standing(guest);
var smith = api.homes().townsperson("mypack:smith");
```

## Memory (`api.memory()`)

What creatures remember about players. Only creatures registered with `CreatureMemory.Rules`, and only those in the world, can be asked; for any other there is nothing to read and a change does nothing. A creature is `PlayerId.of(itsEntityId)`. `forget` returns false when part of it failed; the server log says which.

```java
PlayerId creature = PlayerId.of(entity);
api.memory().change(creature, player, 0.2, -0.5);
var view = api.memory().view(creature, player);
api.memory().onChange(change -> System.out.println(change));
boolean forgotten = api.memory().forget(player);
```

## Meters (`api.meters()`)

Bars that fill from what a player does. Register the energy first, with no regeneration and starting empty; the meter then names it. A `Threshold` is a share of the bar from 0 to 1.

```java
var full = new Meter.Threshold(1, "Rage!", List.of(), List.of());
api.meters()
        .register(
                "mypack",
                0,
                new Meter(
                        "mypack:rage",
                        Map.of("hit", 5.0, "hurt", 10.0),
                        2,
                        Duration.ofSeconds(8),
                        List.of(full)));
```

## Needs (`api.needs()`)

What a body needs to survive: food and water (`Need`), air (`Breath` and `air(zone, air)`), what harms it (`Weakness`), and what a danger of a place gives a trait (`Stronger`). A mod with dangers calls `exposed` each second; `rating` says how a player stands up to one.

```java
api.needs().register("mypack", 0, Need.consumed("mypack:blood", 0.01));
api.needs()
        .register(
                "mypack",
                0,
                new Weakness(
                        "mypack:sunlight",
                        "Sunlight",
                        (who, facts) -> true,
                        "The sun burns.",
                        List.of(),
                        List.of()));
api.needs().exposed(player, "mypack:heat", 0.5);
var rating = api.needs().rating(player, "mypack:heat");
```

A weakness with translated words; `Text.of` or the plain `String` form shows the same words to everybody.

```java
api.needs()
        .register(
                "mypack",
                0,
                new Weakness(
                        "mypack:sunlight",
                        Text.key("mypack.sunlight.name", "Sunburn"),
                        (who, facts) -> true,
                        Text.key("mypack.sunlight.warning", "The sun burns."),
                        List.of(),
                        List.of()));
```

## Rites (`api.rites()`)

Patterns of blocks that do something when the block at their centre is used. Working one fires `rite:<id>`.

```java
api.rites()
        .register(
                "mypack",
                0,
                new Rite(
                        "mypack:circle",
                        "Circle",
                        "Rock_Stone",
                        List.of(new Rite.Ring("Rock_Stone", 3, 8)),
                        List.of(),
                        List.of(),
                        Optional.empty(),
                        Duration.ofMinutes(5),
                        List.of(new Action.Xp(25))));
```

## Rivals (`api.rivals()`)

Creatures that killed a player and come back for them. Nothing makes or sends one while an admin has rivals off, or for a player who refused them. `register` lets a role become a rival (never a boss or a pet: its body is taken out of the world after its kill) and `exclude` keeps one from it. `make` answers once the rival is saved, so do not wait for it on a world thread. `all`, `of`, `title`, `send`, `end`, `forget` and `onChange` read and steer them.

A rival's final defeat raises the signal `rival:defeated` for its player and for those who fought or healed, before the kind's actions run, so a quest, a standing or experience can count it. A player who was paid for a rival in the last 20 hours gets neither.

```java
api.rivals()
        .register(
                "mypack",
                0,
                "Trork_Warrior",
                new RivalKind(0.25, 2, List.of("Grim"), Map.of(), Map.of(), List.of(new Action.Xp(100))));
api.rivals().make(PlayerId.of(entity), player);
api.rivals().of(player).forEach(rival -> api.rivals().send(rival.id()));
api.rivals().onChange(change -> System.out.println(change.what()));
api.rivals().refuse(player, true);
```

## Standings (`api.standings()`)

Values a player's deeds move up and down, such as karma. A standing needs zero between its two ends. `reward` makes a signal move one every time it fires.

```java
var saint = new Standing.Rank("Saint", 50, 100);
api.standings().register("mypack", 0, new Standing("mypack:karma", "Karma", -100, 100, List.of(saint)));
api.standings().reward("kill:Villager", "mypack:karma", -10);
double karma = api.standings().add(player, "mypack:karma", 5);
var rank = api.standings().rank(player, "mypack:karma");
```

## Training (`api.training()`)

Minigames that pay an energy for the points. A `Drill` has 1 to 12 rounds and lasts a second or more; `open` shows its page to a player.

```java
api.training()
        .register(
                "mypack",
                0,
                new Drill(
                        "mypack:strikes",
                        "Strikes",
                        Drill.Kind.TIMING,
                        5,
                        9,
                        Duration.ofSeconds(10),
                        "mypack:ki",
                        2));
boolean opened = api.training().open(player, "mypack:strikes");
```

## Travel (`api.travel()`)

Places players find and travel between. Finding one fires `discover:<id>`. `travel` sends a player to a place they have found, for its fee, or refuses with `Travel.Unknown`, `Travel.NotFound`, `Travel.Fee` or `Travel.Failed`. A journey with a fee is also refused with `Travel.NotSaved` while the player's progress cannot be saved.

```java
api.travel()
        .register(
                "mypack", 0, new Waypoint("mypack:gate", "Gate", "default", 0, 64, 0, Optional.empty(), false));
api.travel().discover(player, "mypack:gate");
var gone = api.travel().travel(player, "mypack:gate");
```

## Uniques (`api.uniques()`)

Powers that only so many players on the server hold at a time: one, unless the last argument of `Unique` says more.
`claim` refuses with `Uniques.Held` when all places are taken. `release(uniqueId)` takes it from everyone and
`release(player, uniqueId)` from one; `holders` lists who has it, and `holder` gives the earliest. Lowering the number
takes it from nobody. A power taken by a kill passes from the victim to the killer, unless the killer already holds it.

```java
api.uniques()
        .register(
                "mypack",
                0,
                new Unique(
                        "mypack:crown",
                        "Crown",
                        List.of(new Contribution.TraitBonus("helixcore:strength", 0.2)),
                        true));
var claimed = api.uniques().claim(player, "mypack:crown");
var holder = api.uniques().holder("mypack:crown");
api.uniques().release("mypack:crown");
```

## Weapons (`api.weapons()`)

Weapons that grow with their wielder. `evolve` unlocks the next stage for good, `release` goes one unlocked stage further while the weapon is wielded, and `seal` puts it back to the first. `released` and `of` read where a player is.

```java
var sealed = new Weapon.Stage("Sealed", 0, List.of(), List.of(), Optional.empty(), "");
var awake = new Weapon.Stage("Awake", 100, List.of(), List.of(), Optional.empty(), "It wakes.");
api.weapons()
        .register(
                "mypack",
                0,
                new Weapon(
                        "mypack:fang",
                        "Fang",
                        "Weapon_Sword_Iron",
                        Map.of("kill", 5L),
                        List.of(sealed, awake)));
var unlocked = api.weapons().evolve(player, "mypack:fang");
var released = api.weapons().release(player, "mypack:fang");
api.weapons().seal(player, "mypack:fang");
```

## Movement (`api.movement()`)

The moves the kits are built from, for abilities of your own. `pull` throws a player toward the block they look
at, and `swing` ties them to it with a rope until `release`; both answer false when there is no block in range.
`fly` turns powered flight on with its speed and hard landing, and off with an empty value. `grab` holds the
creature or player looked at in front of the player until `hurl` throws it. `particles` shows one of the game's
effects at a player, and `lookedAt` finds the player being looked at.

```java
var movement = api.movement();
boolean hooked = movement.pull(player, 30, 28);
boolean tied = movement.swing(player, 40);
movement.release(player);
movement.fly(player, Optional.of(new MovementApi.Flight(2.5, true, 4, 12, "")));
movement.fly(player, Optional.empty());
if (movement.grab(player, 20, 4)) {
    movement.hurl(player, 25);
}
movement.particles(player, "Explosion_Small");
var target = movement.lookedAt(player, 16);
```

## Kits (package `net.ofatech.helixcore.api.kit`, built on `api.movement()`)

Ready-made abilities you configure with numbers; subclass them to add a cost, a cooldown or effects.

```java
abilities.register(GrappleAbility.pull("mymod:hook", api.movement(), 30, 28));
abilities.register(GrappleAbility.swing("mymod:web", api.movement(), 40));
abilities.register(new FlightAbility(
        "mymod:flight",
        api.movement(),
        new MovementApi.Flight(2.5, true, 4, 12, ""))); // speed, breaks blocks, landing radius and damage
abilities.register(
        new TransmitAbility("mymod:turn", api.movement(), api.genetics(), Set.of("mymod:vampirism"), 4));
```

Flight breaks blocks only for players with the permission node `ofatech.helixcore.flight.break`.
`ScriptedAbility` is an ability made of actions instead of code (more under Actions and scripted abilities):

```java
abilities.register(new ScriptedAbility(
        api.actions(),
        new ScriptedAbility.Spec("mymod:roar", Activation.PRESS)
                .cooldown(Duration.ofSeconds(20))
                .onUse(List.of(new Action.Push(Target.AROUND, 8, 6)))));
```

`TelekinesisAbility` lifts what the player looks at and throws it when switched off:

```java
abilities.register(
        new TelekinesisAbility("mymod:telekinesis", api.movement(), 20, 4, 25).switchingOffWith(abilities));
```
