# Commands

Every command starts with `/hx-`. Words after a command are required. Ids are written `mod:name`, for example
`mymod:fireball`. A test in the repository fails if a command is missing from this page.

You do not have to type any of them: the hub's **Actions** tab (open the hub with Alt+H) runs every command from
lists and text fields. You can still type them in chat; none of them runs from the server console.

## For everyone

### Abilities

| Command | Does |
|---|---|
| `/hx-abilities` | Lists the abilities, yours and your slots |
| `/hx-slot <slot> <ability>` | Puts one of your abilities in a slot (1 to 6) |
| `/hx-mode <ability>` | Switches one of your abilities to its next mode |
| `/hx-construct-save <name> <size>` | Saves the shape of what is built in front of you as a construct (size 1 to 9). Asks again only when it would replace a saved one |
| `/hx-construct-choose <name>` | Chooses the construct your construct power builds |
| `/hx-construct-delete <name>` | Deletes one of your saved constructs. Use it twice within 30 seconds |
| `/hx-wheel` | Opens the wheel of all your powers |
| `/hx-hub` | Opens your character page: level, skills, quests, shop, group and summons |
| `/hx-bestiary [--entry=id]` | Opens the bestiary in the Guide at an entry; without one, says where to find it |
| `/hx-status` | Shows your species, traits and energies |
| `/hx-spell <element> <shape> <strength>` | Composes your own spell from parts you have learnt |
| `/hx-spell-parts` | Lists the spell parts you have learnt |
| `/hx-date` | Tells the date by the server's calendar |
| `/hx-info <player>` | Tells what a player online is: race, level, group and standings |

### Races and genes

| Command | Does |
|---|---|
| `/hx-races` | Lists the races |
| `/hx-human` | Switches between your race's form and a human-like one, once it is unlocked in the Heritage skill tree |
| `/hx-race-pick` | Opens the race page, for a character that has no race yet |
| `/hx-genome` | Shows the genes you know you carry |

### Progress

| Command | Does |
|---|---|
| `/hx-level` | Shows your level, rank and attributes |
| `/hx-attr <attribute> <points>` | Puts attribute points in an attribute |
| `/hx-skills` | Shows your skill points and trees |
| `/hx-buy <tree> <node>` | Buys a node of a skill tree |
| `/hx-choices` | Shows the classes, titles and other options |
| `/hx-choose <option>` | Makes an option your class, title or other choice |
| `/hx-choice-clear <player> <option-group>` | Admins: takes away a player's saved choice in one group of options. Use it twice within 30 seconds |
| `/hx-quests` | Shows the quests and your progress |
| `/hx-quest-start <quest>` | Starts a quest |
| `/hx-quest-claim <quest>` | Claims a finished quest |
| `/hx-track <goal>` | Keeps a quest under way, or a running contract of your group, on your screen. Give its name or id |
| `/hx-shop` | Shows what the shop sells |
| `/hx-shop-buy <offer>` | Buys something from the shop |

### One-holder powers

| Command | What it does |
|---|---|
| `/hx-lineage` | Tells who sired you and whom you sired |
| `/hx-lineage-of <player>` | Admins: the same for any player, online or not, by name or id |
| `/hx-uniques` | Lists the one-holder powers and who holds each |

### The server's flags

| Command | What it does |
|---|---|
| `/hx-flags` | Lists the flags of the server that are set |

### Homes

| Command | What it does |
|---|---|
| `/hx-home` | Tells you about your homes and what the room you stand in is to you |
| `/hx-home-invite <player>` | Invites a player into your homes |
| `/hx-home-uninvite <player>` | Takes back a player's invitation |

### Bonds

| Command | What it does |
|---|---|
| `/hx-bonds` | Lists your bonds and how old each is |
| `/hx-bond <player> <kind>` | Offers a player a bond |
| `/hx-bond-accept` | Accepts the bond you were offered |
| `/hx-bond-break <player> <kind>` | Ends a bond. Use it twice within 30 seconds |

### Duels

| Command | What it does |
|---|---|
| `/hx-duel <player>` | Challenges a player to a duel; nobody dies of one |
| `/hx-duel-accept` | Accepts the duel you were challenged to |
| `/hx-duel-yield` | Gives up the duel you are in |

### Travel

| Command | What it does |
|---|---|
| `/hx-places` | Lists the places you can travel to |
| `/hx-travel <place>` | Travels to a place you have found; the Travel tab of `/hx-hub` does the same |

### Ageing

| Command | What it does |
|---|---|
| `/hx-age` | Tells you how old each thing about you is, and the stage it is in |

### Scrolls

| Command | What it does |
|---|---|
| `/hx-read` | Reads the scroll you are holding, or uses a race reset item; the "Read scroll" key does the same |

### Training

| Command | What it does |
|---|---|
| `/hx-train <drill>` | Opens a training drill; the Training tab of `/hx-hub` lists them |

### Choices

| Command | What it does |
|---|---|
| `/hx-offer [--pick=number] [--refuse=yes]` | Shows your open choice, takes an option or refuses it |

### Tribe camps

| Command | What it does |
|---|---|
| `/hx-tribe-befriend` | Your selected group befriends the camp you stand in, for 20 berries, which go into its store. You need the creatures right in that group. One camp per group and one per paying player. The camp and the group cannot hurt each other. The camp card on the Home page does the same. A group can end up over its creature limit (a lowered limit, a returning camp mod, an heir); nobody is removed. With the limit above 1, the card seen from far away shows only one of the camps. The card tells a visitor whose group is at war or allied with the camp's group, and tells members of the tied group the nearest 4 camps within 400 blocks, with direction and stance. If an admin turns on "Camp warriors fight in group wars" (off by default, not timed on a server), the camp's warriors attack war enemies within 16 blocks |
| `/hx-tribe-part` | Your selected group parts from the camp you stand in, or from its only camp. The berries are not returned |

A camp with 2 finished huts and 8 members becomes a village. A village with 4 finished huts and 16 members becomes a
town and stays one: up to 6 huts and 24 members, with the new huts on the corners, and twice the warrior places of a
village. The places fill as members earn them. The camp card says when a camp is a town. Admins set the huts and
members of a town, or switch "Villages become towns" off. Off only stops new towns: an existing town keeps its 6 huts
and 24 members. A befriended town still does not grow past its group's creature limit. There are no cities.

A camp learns from the trees it fells and the huts it builds. At 50 knowledge a new member costs 8 berries instead of
10. At 150 knowledge it has one more warrior place. The camp card shows what it has learnt and what comes next.

The group that befriended a camp can buy wood from it on the Home page's Camp trade card: 10 trunks for 10 berries,
while you stand in the camp and hold the creatures right. The camp sells only what it has above 100 trunks. Wood your bag
has no room for stays with the camp, and you get its berries back.

A camp of a group you are at war with can be raided. Stand in it with none of its warriors within 16 blocks and press
Raid on the Home page's Camp raid card to take 10 wood. A camp can be raided once a day, by anyone, and keeps 100
trunks. Villages cannot be raided, and there are no raids while camp warriors do not fight in group wars.

### Accessories

| Command | Does |
|---|---|
| `/hx-accessories` | Opens your accessory slots |
| `/hx-equip <slot> <number>` | Puts the item in your hand in an accessory slot, for example `ring 1` |
| `/hx-unequip <slot> <number>` | Gives back the item in an accessory slot |

### Summons

| Command | Does |
|---|---|
| `/hx-summons` | Shows the summons you own |
| `/hx-summon <summon>` | Calls one of your summons; `none` sends them away |
| `/hx-partners <order>` | Tells the partners you have out to `assist`, be `passive`, or come back (`recall`) |
| `/hx-capture` | Captures a summon from what you killed in the last 30 seconds |
| `/hx-named` | Lists your named summons, and how many of each kind have no name. Put a name with spaces in quotes: `"Old Rex"`. A name in single quotes, such as `'Rex'`, is looked for as typed first |
| `/hx-summon-name <summon> <name>` | Gives one unnamed summon of that kind a name, up to 32 characters (a rare letter counts as two) |
| `/hx-named-call <name>` | Calls a named summon to your side |
| `/hx-named-away <name>` | Sends a named summon away |
| `/hx-named-order <name> <order>` | Tells a creature that is out to `follow`, `stay`, `wander` or `protect`; `none` takes it back |
| `/hx-named-rename <name> <new-name>` | Gives it another name |
| `/hx-named-revive <name>` | Brings back a dead adopted creature for its price. The first use says the price; use it again within 30 seconds |
| `/hx-named-release <name>` | Deletes its name and record for good; you keep the summon, without a name. Use it twice within 30 seconds |
| `/hx-gear-list <name>` | Lists what a creature keeps as gear |
| `/hx-gear-give <name>` | Gives the item in your hand to a living creature you may keep gear on; waits for your world. The creature gets the item's base power only, never your upgrade level |
| `/hx-gear-take <name> <number>` | Takes one item back from a creature's gear, by its number in /hx-gear-list |
| `/hx-gear-collect [--creature=name]` | Lists the ended creatures whose waiting gear you may collect, or collects one of them |

`<name>` is the name, or the first 8 characters of the id when two of yours share a name.

The `hx-named` commands also act on a creature an admin adopted for you. Until you name it, it is called by its kind
and the first 8 characters of its id, such as `"Boar 1a2b3c4d"`. Sending it away, or calling it from somewhere else,
asks first: it comes back as a new body, so what the old one carried is lost. Releasing it leaves it in the world as a
wild one if it is loaded.

A dead adopted creature can be revived 10 minutes after its death, for 20 Life Essence (admins set the wait, the item
and the number). A group's creature is paid for by the member with `CREATURES` who revives it. It comes back as the
same creature, and is refused while its owner is at the creature limit. From then on it drops nothing when it dies,
also after it is released. A named summon needs no reviving: call it again.

An adopted creature can change owner; a named summon cannot.

| Command | What it does |
|---|---|
| `/hx-named-give <name> <player>` | Offers it to a player. The first use asks; use it again within 30 seconds to make the offer |
| `/hx-named-give-group <name> <group>` | Offers it to a group you are in. The first use asks; use it again within 30 seconds. **It cannot be taken back**. When two of your groups share the name, use the group's id |
| `/hx-named-accept <player>` | Accepts what that player offers you, or your group |

An offer waits 60 seconds, and you have one open at a time. A creature offered to a group is accepted by its leader or a rank
with `CREATURES`. They can also rename, call, send away and release the group's creatures with the `hx-named` commands; a release by
someone other than the leader is told to the leader.

### Groups

With several groups, these commands act on the group you selected; that is your main group until you select another.

| Command | Does |
|---|---|
| `/hx-group` | Shows your groups, and which is your main and your selected one |
| `/hx-group-select <group>` | Selects one of your groups, by name |
| `/hx-group-main <group>` | Makes one of your groups your main one, once every 24 hours |
| `/hx-group-create <name>` | Founds a group |
| `/hx-group-invite <player>` | Invites a player; the invitation holds for a minute |
| `/hx-group-accept` | Joins the group you were last invited to |
| `/hx-group-request <player>` | Asks to join that player's group, if it is open |
| `/hx-group-hide <group>` | Hides that you are in a secret group |
| `/hx-group-show <group>` | Shows that you are in it again. Use it twice within 30 seconds |
| `/hx-faction` | Shows your selected group's faction and the offers to it |
| `/hx-faction-invite <player> <name> [--group=<name>]` | Asks that player's main group to join your faction, or to found one with that name |
| `/hx-faction-accept <player> [--group=<name>]` | Accepts their offer; says what ends and asks again |
| `/hx-faction-leave` | Takes your selected group out of its faction; asks again |
| `/hx-faction-remove <group>` | Removes a group, for the leading group. Use it twice within 30 seconds |
| `/hx-faction-lead <group>` | Hands the lead to another group. Use it twice within 30 seconds |
| `/hx-faction-end <faction>` | Admins: ends a faction; says which wars end and asks again |
| `/hx-group-leave` | Leaves the selected group; use it again within 30 seconds to do it |
| `/hx-group-why <player>` | Tells which rule decides whether you and that player can hurt each other |

For the group's owner, and for ranks the group's type trusts with it (see [Groups](Groups#what-ranks-may-do)). Handing over and disbanding are always the owner's:

| Command | Does |
|---|---|
| `/hx-group-approve <player>` | Lets a player who asked join |
| `/hx-group-open <on\|off>` | Lets players ask to join with exactly `on`; any other word stops it |
| `/hx-group-kick <player>` | Removes a member. Use it twice within 30 seconds |
| `/hx-group-exile <player>` | Removes a member and bars them for a week. Use it twice within 30 seconds |
| `/hx-group-promote <player>` | Moves a member one rank up |
| `/hx-group-demote <player>` | Moves a member one rank down |
| `/hx-group-transfer <player>` | Hands the group to a member. Use it twice within 30 seconds |
| `/hx-group-ally <player>` | Accepts the alliance one of that player's groups offered yours; without an offer, offers one to their main group. Add `--group=<name>` for another of their groups, or to choose between several offers |
| `/hx-group-unally <player>` | Ends an alliance with that player's main group, or takes your offer back; use it again within 30 seconds to do it; also takes `--group=<name>` |
| `/hx-group-partner <player>` | Accepts the partnership one of that player's groups offered yours, or offers one. This and the next four take `--group=<name>` too |
| `/hx-group-rival <player>` | Declares that player's main group a rival |
| `/hx-group-neutral <player>` | Ends a partnership, an alliance or your own rivalry with that group, or takes your offer back; use it again within 30 seconds to do it |
| `/hx-group-war <player>` | Says what a war would do; the same command again within 30 seconds declares it |
| `/hx-group-peace <player>` | Offers peace, or accepts theirs |
| `/hx-group-disband` | Ends the group; use it again within 30 seconds to do it |

[Contracts](Groups#contracts) with another group. Everyone in the group can list them; the rest is for the owner and ranks trusted with contracts. Items are written `ITEM:COUNT`, such as `Gold:10`, and need the server setting for contracts with items, which is off by default. Offers go to that player's main group; add `--group=<name>` for another of theirs:

| Command | Does |
|---|---|
| `/hx-contract-peace <player> <days>` | Offers a contract not to fight each other. `--deposit=ITEM:COUNT` is what your group leaves, `--theirs=ITEM:COUNT` what theirs does |
| `/hx-contract-delivery <player> <goods> <payment> <days>` | Asks that group to bring the goods for the payment. `--deposit=ITEM:COUNT` is what they leave |
| `/hx-contract-fighters <player> <target> <count> <payment> <days>` | Hires that group to defeat so many members of the target player's main group. `--deposit=ITEM:COUNT` is what they leave |
| `/hx-contracts` | Lists your group's contracts, each with a number, and what each still needs |
| `/hx-contract-sign <number>` | Shows the whole contract; the same command again within 30 seconds signs it |
| `/hx-contract-withdraw <number>` | Takes back or turns down a contract that not both groups signed. Use it twice within 30 seconds |
| `/hx-contract-cancel <number>` | Asks to cancel a signed contract, or agrees to it. Use it twice within 30 seconds |
| `/hx-contract-handin <number>` | Hands in the stack in your hand. Use it twice within 30 seconds |
| `/hx-contract-collect` | Gives you what waits for your group, then what waits for you |

For admins (`ofatech.helixcore.admin`):

| Command | Does |
|---|---|
| `/hx-group-main-for <player> <group>` | Makes one of that player's groups their main one, at any time |
| `/hx-wars` | Lists every war between groups, each with a number |
| `/hx-war-end <number>` | Ends the war with that number in the list you were last shown. Use it twice within 30 seconds |
| `/hx-contracts-all` | Lists every open contract, each with a number |
| `/hx-contract-end <number>` | Cancels that contract; everything goes back to who handed it in. Use it twice within 30 seconds |
| `/hx-item-moves` | Lists the item moves of contracts that are not finished, and what each player's file says |
| `/hx-item-settle <number> <moved\|not-moved>` | Says what the answer means; the same command again within 30 seconds settles the move |

The hub tab "All groups" shows the same, with every group.

## For admins

These need the permission `ofatech.helixcore.admin`. They act on the player who types them.

| Command | Does |
|---|---|
| `/hx-ability-groups [--off=group] [--on=group]` | Lists the ability groups, and turns one off or on for the whole server. A group is a category (`Helixcore`) or `category/group` (`Helixcore/Movement`). Players keep the abilities and see them locked. Custom spells are not covered |
| `/hx-offer-give <player> <offer>` | Admins only. Gives a player a choice, such as `helixcore:random-power` (three built-in powers they do not own). The `helixcore:offer-seconds` setting (120, 10 to 3600) is the time to choose, counted while online |
| `/hx-grant <ability>` | Gives you an ability |
| `/hx-revoke <ability>` | Takes an ability you were granted. Use it twice within 30 seconds |
| `/hx-use <ability>` | Uses one of your abilities without a key |
| `/hx-trait <trait> <value>` | Gives you a trait bonus until you leave; 0 takes it away |
| `/hx-form <form>` | Puts you in a form; `none` ends it |
| `/hx-race <race>` | Starts your character over as a race. Use it twice within 30 seconds |
| `/hx-gene-express <gene> <active\|dormant\|suppressed>` | Switches one of your genes |
| `/hx-gene-restore <player>` | Admins: puts back the genes radiation changed |
| `/hx-gene-reveal <gene>` | Reveals a dormant gene you carry |
| `/hx-gene-mutate <gene> <first> <second>` | Rewrites the two alleles of one of your genes |
| `/hx-transmit <player> <gene>` | Passes one of your genes to another player, as a bite does. Use it twice within 30 seconds |
| `/hx-heir <mother> <father>` | Gives you the DNA of a child of two players. Use it twice within 30 seconds |
| `/hx-attribute-max <attribute> [--trait=<trait> --value=<number or default>]` | Admin: shows or sets what an attribute gives with every point in it |
| `/hx-area <world> <lowest> <highest>` | Sets the starting level range of wild creatures in a world. Saves and warns if no loaded world has that name |
| `/hx-area-remove <world>` | Removes the admin's level range. Any pack range applies again; creatures keep levels already rolled from the area |
| `/hx-xp <amount>` | Gives you experience |
| `/hx-points <points>` | Gives you skill points |
| `/hx-standing <standing> <amount>` | Moves one of your standings, such as karma |
| `/hx-energy <energy> <amount>` | Adds to one of your energies: a currency, a meter, a need |
| `/hx-afflict <affliction>` | Gives you an affliction |
| `/hx-cure <affliction>` | Cures one of your afflictions |
| `/hx-weapon-xp <weapon> <amount>` | Gives one of your weapons experience |
| `/hx-reveal <tree> <node>` | Shows you a hidden node of a skill tree |
| `/hx-respec <tree>` | Takes back the nodes you bought in a skill tree and returns their points. Use it twice within 30 seconds |
| `/hx-unique-claim <power>` | Makes you the holder of a one-holder power |
| `/hx-unique-release <power>` | Takes a one-holder power from whoever holds it. Use it twice within 30 seconds |
| `/hx-flag <name> <on or off>` | `off` clears a flag of the server; any other word sets it |
| `/hx-discover <place>` | Marks a place as found by you |
| `/hx-home-beds <word or none>` | Sets which blocks make a home, by a word of their id (`Bed` by default); `none` turns homes off |
| `/hx-age-add <age> <days>` | Makes one of your ages older or younger |
| `/hx-age-year <age> <days|default>` | Sets how long a year is in an age that grows per year |
| `/hx-age-gain <age> <trait> <gain> <cap|default>` | Sets what a trait gains per whole year and its cap. With `default` as the cap, the pack's values come back and the gain you typed is ignored |
| `/hx-bond-age <player> <kind> <days>` | Makes a bond older or younger |
| `/hx-refresh` | Ends your cooldowns and daily limits |
| `/hx-creatures-forget <player>` | Makes every creature forget a player, also those not loaded now, and ends that player's rivals. Takes an online player's name, or a player id for someone offline. Use it twice within 30 seconds |
| `/hx-encounters` | Lists the encounters you can start and, with numbers, the ones that run. This and the next two need `ofatech.helixcore.encounters` instead |
| `/hx-encounter-start <encounter>` | Starts an encounter where you stand |
| `/hx-encounter-stop <number>` | Stops the encounter with that number in the list you were last shown, and removes the creatures it spawned. Use it twice within 30 seconds |
| `/hx-rivals` | Lists every rival with a number. This and the next three need `ofatech.helixcore.rivals` instead |
| `/hx-rival-send <number>` | Sends the rival with that number to its player now |
| `/hx-rival-end <number>` | Ends the rival with that number for good. Use it twice within 30 seconds |
| `/hx-rivals-forget <player>` | Ends every rival of a player. Takes an online player's name, or a player id for someone offline. Use it twice within 30 seconds |
| `/hx-theme <look>` | Deprecated: saves ControlCore's default look, for HelixCore's and ControlCore's pages: grimoire, bloodmoon or azure. Needs ControlCore admin rights too. Players who chose a look keep it |
| `/hx-unlock <option>` | Unlocks a class, title or other option for you |
| `/hx-summon-give <summon>` | Gives you a summon |
| `/hx-summon-name-reset <player> <name>` | Takes a summon's name away. Use it twice within 30 seconds. The server log says who did it |
| `/hx-adopt <owner>` | Adopts the creature you look at for a player, or `nobody`. The first use shows its kind, level and how many players it remembers; use it again within 30 seconds to adopt that one |
| `/hx-absent-creatures` | Lists the creatures of players who are not online |
| `/hx-absent-release <owner> <name>` | Releases one of them for good, by the owner's name or id. Use it twice within 30 seconds. Refused while the owner is online |
| `/hx-adopted` | Lists the adopted creatures that nobody owns |
| `/hx-adopted-revive <name>` | Revives any dead creature at once, for nothing. One that nobody owns appears beside you |
| `/hx-adopted-release <name>` | Releases one that nobody owns. Use it twice within 30 seconds |
| `/hx-adopted-give <name> <to>` | Gives a creature no player owns (nobody's or a group's) to a player, a group or `nobody`, without an accept. Use it twice within 30 seconds. A name that means more than one is refused and listed with ids; `<to>` takes an id |
| `/hx-fit <slot>` | Lets the item in your hand go in a kind of accessory slot, until the server restarts |
| `/hx-tribe-list` | Lists every tribe camp and its members with numbers |
| `/hx-tribe-stop <number>` | Stops the camp with that number. A tree already being felled is still finished and replanted |
| `/hx-tribe-start <number>` | Lets a stopped camp go on |
| `/hx-tribe-remove <number>` | Removes a camp for good, with its members and store. Its huts stay. Use it twice within 30 seconds |
| `/hx-tribe-rank <camp> <member> <rank>` | Sets a member's rank: `worker`, `warrior`, `elder` or `chief`. A new chief moves the old one down |
| `/hx-tribe-untie <number>` | Ends the tie between a camp and the group that befriended it |
| `/hx-tribe-found [--kind=id]` | Founds a camp where you stand, on land of any age, and tells you later how it went. Without `--kind` it is a Trork camp; with it, any kind that is loaded. Every race but the Trork has one, `people:` and the race id, for example `--kind=people:helixcore:human`, unless the server setting "Race peoples" is off. Each race is also given one such tribe on its own near a player. Its members are people with their own face, hair and clothes, unless the race gives them a role. If the spot will not do, the nearest one within 64 blocks that will is taken, and you are told where. It refuses what new land would refuse, except that a race's tribe (`people:` or one given on its own) takes ground with one-block steps and needs no trees. Huts only go into air |

## Keys

"Character" opens your character page and is Alt + Ability 4 by default (Alt+H on the default controls). "Ability slot 1" to "6", "Skill wheel",
"Accessories" and "Read scroll" have no default keys. All are ControlCore key actions: change them in ControlCore's key binds.
