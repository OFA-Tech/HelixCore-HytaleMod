# Groups and diplomacy

Date: 2026-12-23. Status: **approved by the owner on 2026-12-23, including the [call] proposals.** Nothing here is built. A second reader checked it once for gaps, and the answers are included.

Marks: **[owner]** is what the owner decided. **[call]** is a proposal he can change. Everything else describes the code as it is.

## Why

Players should be able to belong to several groups, and groups should have real relationships: contracts, partnerships, alliances, factions **[owner]**. The aim is politics that feels real between players, and later with the living tribes **[call]**.

## Goals

- A player can be in several groups at once **[owner]**.
- Each player has one main group. When two of their groups are at war, the main group decides their side **[owner]**.
- Groups can be partners, allies, rivals or at war, and can sign contracts.
- Everything works from the interface and from the public API, with the same permission checks (existing project rule).
- Existing saved groups carry over without loss.

## Not in this design

- Money. Neither HelixCore nor ControlCore has a currency. Contracts pay in items.
- Land access and rent. ControlCore has no land claims yet. The contract system leaves room for such terms, and they arrive with claims.
- Tribes themselves. They will use these rules when they are built.
- Capturing settlements.

## What would make it a failure

- A player loses items through a contract, or a contract creates items from nothing.
- Joining many groups becomes the best way to be strong.
- A player is attacked or protected and cannot find out why.

## How it works today

- `GroupService` finds "the" group of a player. Creating or joining a second one fails with `Group.AlreadyInOne`.
- `Group` holds its members as player ids with a rank, and its allies as a set of group ids. The only relationship is ally, and it only stops harm.
- `protectedFrom` can only prevent harm. It cannot allow PvP where the server forbids it. Moving others with a power uses the same check.
- A shared signal, such as a kill, is repeated for nearby members of the same group, and each repeat also earns the group experience.
- Only the owner can invite, kick, promote, ally or disband.
- One pending invitation and one pending join request are kept per player.
- Group bonuses are set on the player under one source named `group`.
- `groups.json` is a plain list of groups with no version number.
- `PlayerItems` can take an exact item, wear included, from a hand or a bag slot. Taking by name and count does not keep that detail.
- The Group page only shows members and perks, and offers leave or disband. The rest is chat commands.

## Approaches

1. **Extend the current groups (chosen).** Keep `Group`, allow several per player, and add separate records for relationships, factions and contracts. Less new code, and addon group types keep working. Every place that assumes one group must be revisited.
2. **A separate "organisation" system beside groups.** Safer for existing code, but players would face two similar systems with two sets of ranks and screens.
3. **Only parties plus one faction, fixed.** Simplest, but it does not give the several memberships the owner asked for.

The comparison is written here for the owner to confirm.

## Design

### Membership

- Each group type gets a limit on how many groups of that type one player can be in. Default 1, and 0 means no limit **[call]**. Admins can change it.
- An overall limit per player applies too. Default 5 **[call]**.
- The first group joined becomes the main group. The player can change it on the Group page.
- The main group cannot be changed while any of the player's groups is at war, and only once every 24 hours otherwise **[call]**. An admin can override it.
- Leaving is always allowed. In peace, leaving or losing the main group makes the longest-held remaining membership the main one, skipping hidden ones.
- During a war, a player who leaves or is removed from their main group has **no main group until that war ends** **[call]**. They take no side, get no group bonuses, and cannot switch sides by leaving. Joining a new group in that time does not make it their main one.
- A player with no main group can have one chosen automatically or by hand once the war is over.
- Invitations and requests are kept per player and group, so several can be open.

### Bonuses and experience

- Full bonuses come from the main group. Other groups give none by default. A setting from 0 to 100% lets admins allow a share of the number bonuses; abilities only ever come from the main group **[call]**.
- What a member does earns experience for their main group only **[call]**.
- Shared signals and "companions" cover all of a player's groups, so a party still shares kills for quests. Each nearby companion gets a signal once, even when several groups are shared.
- A repeated signal earns group experience only when the companion has the same main group as the player who caused it. This keeps today's behaviour and stops other groups gaining experience from it.
- The "loner" effects apply only to players in no group.

### Factions: groups made of groups

- A faction is its own record. Its members are groups, never single players.
- One member group leads it. That group's owner is the faction's leader and can hand the lead to another member group.
- Each member group keeps its own leader, ranks and bonuses. A faction gives no bonuses of its own in this version.
- A group can be in one faction. A faction cannot join another **[call]**.
- A group joins by agreement between the two leaders, and can leave or be removed at any time except during a war **[call]**.
- If the leading group disbands, the longest-standing member group leads. A faction with one group left ends, also in a war, and that group takes over its wars and relationships **[owner]**.
- A group cannot join when that would put both sides of a hired-fighters contract in the faction **[owner]**. The same holds for the hirer and the target, and such a contract cannot be offered inside a faction **[call]**.
- A faction cannot declare war on a side one of its member groups has a non-aggression deal with **[owner]**. If the deal is the leading group's own, it can still declare war after a warning, and that breaks its deal **[owner]**.

### Whose side someone is on

A player's **side** is their main group's faction if it has one, otherwise their main group. A player with no main group has no side.

- War, alliance, partnership and rivalry exist between sides. When a group joins a faction, its own relationships end and the faction's apply. Both leaders see that list before agreeing.
- Groups of one faction cannot be at war with each other.

### Who can hurt whom

The first rule that fits decides:

1. The two sides are at war: group protection does not apply, even if the players share another group.
2. They share a group, or a faction, whose type has no friendly fire: they cannot hurt each other.
3. Their sides are allied and both main group types protect allies: they cannot.
4. Otherwise the normal server rules apply.

War only removes group protection. It **never** switches PvP on where the server or world has it off **[call]**. The declare-war screen says so when PvP is off.

The screen shows a player which rule applies to someone they look up. If the reason is a membership hidden from them, it only says that normal server rules apply. Members of a group see each other's membership, so rule 2 reveals nothing new to them.

### Relationships

| Relationship | How it starts | What it does |
|---|---|---|
| Neutral | default | nothing |
| Partner | both agree | shares only the benefits both ticked |
| Ally | both agree | today's protection from harm |
| Rival | one side declares | a visible mark only |
| At war | one side declares | rule 1 above, after a warning period |

- Two sides have one relationship at a time, stored once as a record of the pair.
- War starts after a warning period, default 24 hours **[call]**, and both sides are told. The main-group lock starts with the declaration, not with the fighting.
- Declaring war on an ally or partner first ends that relationship. Declaring war on a side with which you have a non-aggression contract breaks that contract, and the screen says what it will cost.
- War ends when both agree to peace, or when either side no longer exists. Admins can end any war and switch wars off for the server.
- Each type says whether it can go to war. The built-in party cannot **[call]**.
- Partner benefits in the first version: seeing each other's online members, and shared signals for quests, without group experience **[call]**. Trade and land benefits come with those systems.

### Rank permissions

- Permissions: invite, answer requests, kick, change ranks, manage relationships, sign contracts, edit the group.
- Each type lists which rank has which permission. Types that say nothing behave as today: only the owner.
- Nobody can act on a member of equal or higher rank. Only the owner can transfer or disband.
- Faction decisions are made by members of the leading group with the matching permission.

### Contracts

A contract is an agreement between two groups. Factions do not sign contracts in this version.

First terms, all things the server can check itself **[call]**:

| Term | Who does what | What is handed in at signing | Fulfilled when | Broken when |
|---|---|---|---|---|
| Non-aggression | both promise peace | an optional deposit from each side | the end date passes | a member whose main group is one side kills a member whose main group is the other, or one side declares war |
| Delivery | the supplier brings goods to the payer | the payer's payment; the supplier's optional deposit | all agreed goods are handed in | the end date passes first |
| Hired fighters | the fighters defeat members of a named group for the payer | the payer's payment; the fighters' optional deposit | the agreed number is reached | the end date passes first |

Protection, trade routes and land rent wait, because the server cannot judge them fairly yet.

- Delivery goods can be handed in over several visits. The contract holds them until all are in.
- For hired fighters, the same victim counts once per day **[call]**, so friends cannot farm kills. The named group cannot be either signing group.
- **Steps:** draft, offered, signed, then fulfilled, broken, or cancelled. An offer nobody signs expires, and nothing has been handed in yet.
- **Changing an offer** makes a new offer, so nobody signs terms they have not seen.
- **Signing:** each side hands in what it owes on its own screen. The contract becomes signed only when both have. Until then either side can withdraw and take its items back.

Where the held items go:

| Ending | Payment | Goods delivered so far | Deposits |
|---|---|---|---|
| Fulfilled | to the supplier or fighters | to the payer | back to whoever posted them |
| Broken by the supplier or fighters | back to the payer | back to the supplier | theirs goes to the payer |
| Non-aggression broken | none | none | the breaker's goes to the other side; the other's returns |
| Cancelled by both, or by an admin | back to the payer | back to the supplier | back to whoever posted them |
| The payer's group disbands | to the supplier or fighters | back to the supplier | back to whoever posted them |
| The other group disbands | back to the payer | back to the supplier | theirs goes to the payer |

A side that disbands counts as having broken the contract, so nobody can disband to avoid paying.

- **Items belong to the group that handed them in**, not to the person. They go to that group's collection list, where a member with the signing permission takes them. If that group no longer exists, they go to its last owner personally.
- Items never drop on the ground or vanish because someone is offline or has a full inventory.
- **Exact items:** items are taken slot by slot, so wear and special details are kept and returned.
- **History:** every signing, payment and ending is recorded and visible to both groups and to admins.

Other mods can add terms through the API: a term has an id, a text for players, and reports fulfilled or broken.

### Keeping items safe

Hytale saves a player's inventory by itself, separately from our contract file. If the server crashes between the two saves, an item could be lost or doubled. So:

- Every hand-in and collection gets a record with its own number, saved before and after the item moves. At the next start, unfinished records are listed for admins, and nothing is repeated automatically.
- Item payments need an in-game test first: whether we can make Hytale save the player at the moment of a hand-in.
- **If that test fails, item payments and deposits stay off.** Non-aggression without deposits still ships, and the other terms wait for a safe way to hold items **[call]**.
- The build needs tests that stop the save at each step and count the items.

### Hidden membership

- A type can allow secret members. A member can then hide their membership from players outside the group. Other mods can add such types; none of ours is secret **[owner]**.
- A hidden member does not count towards the bonuses a group shares **[owner]**.
- Inviting a player who is already in the most groups allowed shows the same message as any other invitation, so the limit cannot reveal a secret group. Only the invited player is told why it failed **[owner]**.
- The group's own members and admins always see it.
- The main group cannot be hidden, because it decides whom others can fight **[call]**. A hidden membership becomes the main one only if the player chooses it, after a warning that it will be visible.
- The API marks a membership as hidden and leaves showing it to the other mod. Mods on the server are installed by the admin and are trusted, and the documentation says to respect the mark.

## Saving and moving existing data

- Relationships, factions, contracts, held items and each player's main group are saved on the server. The file gets a version number, using the shared save-version helper from build order step 3.
- On first load, each player's current group becomes their main one, and today's mutual allies become ally records. An alliance recorded by only one side is dropped, because today it protects nobody.
- The old file is kept as a backup.

## API

- `of(player)` keeps working and returns the main group. A new call returns all of a player's groups.
- Calls that act on "the owner's group" get a version that names the group. The old ones act on the main group.
- Other mods are told about joining, leaving, main group changes, relationship and faction changes, and every contract step.
- Group types and permissions stay definable in data packs, and old packs load unchanged.

## Interface

The Group page moves to the shared hub and becomes:

```
My groups:  [Red Wolves (main)]  [Miners' Guild]  [+ New]
Red Wolves   level 7   12 members
[Members] [Relationships] [Contracts] [Perks] [Settings]

Contracts
  Delivery to Iron Keep    64 iron   2 days left   [View]
  Non-aggression, Ravens   signed    9 days left   [View]
[+ Offer a contract]
```

Admins get a page to see every group, relationship, faction and contract, end wars, cancel contracts and settle unfinished item records.

## Stages

Each stage gets its own plan and is usable by itself:

1. Several memberships, main group, move of saved data.
2. Rank permissions, relationships and war.
3. Contracts, with item payments only if the save test passes.
4. Factions and hidden membership.

"Side" is written as its own small rule from stage 2, meaning just the main group until factions arrive in stage 4.

**Stage 1 waits for three things that are not built yet:** the shared save versions (build order step 3), the HelixCore save fixes (step 4) and the shared hub (step 5). It should come before tribes (step 8), so they can use it **[call]**.

## To check in game

- Making Hytale save a player's inventory at the moment of a hand-in.
- That the harm rules also cover ranged attacks, area damage and summoned creatures. Today's check was only read in code.

## Left to the builder

File layout, class names, how records are indexed, exact wording and colours, and how often time limits are checked.
