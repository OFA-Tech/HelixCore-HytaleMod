# Groups Stage 2: Rank Permissions, Relationships and War Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ranks can be trusted with parts of running a group, and groups can be partners, allies, rivals or at war.

**Architecture:** Rank permissions are rules of `Group.Type`. Relationships are one record per pair of sides, kept by a new class `Relations` that `GroupService` calls under its own lock. Groups, relationships and players waiting out a war are saved together in `groups.json`, through ControlCore's shared save versions, so one write can never leave them disagreeing.

**Tech Stack:** Java 25, Gson 2.14, JUnit 6, AssertJ, ControlCore 0.23.0 (API 2.7.0) from Task 2 on.

**Spec:** `docs/superpowers/specs/2026-12-23-groups-and-diplomacy-design.md`

**Status:** approved by the lead session on 2026-12-24, with yes to all five decisions and two additions, which are worked in below. Tasks 2 to 6 are built against `../ControlCore-HytaleMod-api`, the coming 0.23.0.

## What it waits for

- **Task 1** needs nothing new and can start once approved.
- **Tasks 2 to 6** need `api.saves()`. It is being built on ControlCore's `feature/0.23.0-saves-and-links`, read on 2026-12-24 while still changing. Read `SavesApi`, `Save` and `SaveFormat` again before Task 2.
- The build takes ControlCore from `../ControlCore-HytaleMod`, so Task 2 starts when 0.23.0 is in that folder.

## Decisions, all approved

1. **Relationships show in today's Group tab, not in the shared hub.** Same choice as stage 1; the tab moves with the rest later. Recommended: yes.
2. **One declared war at a time per side.** Peace needs both sides, and a war locks every member's main group. Without a limit, one person with a one-member group could declare war on every group of the server and keep all of them locked until an admin steps in. The spec has no limit. Recommended: a setting `helixcore:wars-declared`, default 1, 0 for no limit. Being declared on does not count.
3. **Losing the main group while any of the player's groups is at war leaves them with no main group until those wars end.** The spec says this only for a war of the main group itself. Without the wider rule, a player leaves a peaceful main group and lands on a side of their other group's war, although changing the main group is locked. Recommended: yes.
4. **Switching wars off ends the running ones**, and both sides are told. The other way is that running wars go on and only new ones are refused. Recommended: end them, because "off" with fighting still going on is surprising. Switching back on does not bring them back.
5. **`Group.allies()` leaves the record.** Relationships replace it, and two places for the same fact can disagree. `GroupsApi.relations(groupId)` answers instead. In this repo only `GroupService` and `AllianceCommands` read it. Recommended: yes, before 1.0.0.

## Global Constraints

- Permissions: invite, answer requests, kick, change ranks, manage relationships, sign contracts, edit the group. A type that says nothing about one keeps it for the owner.
- Nobody can act on a member of equal or higher rank. Only the owner can transfer or disband.
- Two sides have one relationship at a time. Neutral is having no record.
- War starts after a warning period, default 24 hours. The main-group lock starts with the declaration.
- War never switches PvP on.
- A type can go to war only if it says so. The built-in party cannot. A pack that says nothing cannot.
- Partner benefits: seeing each other's online members, and shared signals without group experience. Only those both sides ticked count.
- An admin's `mainByAdmin` works during a war.
- A command that answers an offer never sends a new one when it is clear which is meant: exactly one open offer of that kind from any of the named player's groups to the selected group is accepted; several are listed and `--group` is asked for. Alliances do this already.
- "Side" is one method, `side(UUID)`: the main group's id until factions arrive in stage 4. Nothing else may read the main group to decide a relationship.
- Existing `GroupsApi` calls keep working. Old saves and old packs load.
- `domain` and `application` code touches no Hytale class.
- Each task ends with `./gradlew clean build -Pstrict` passing, and its own commit.

## Review Focus

- A pack that misspells a rank in `permissions`: refused with the pack's name. `Type.height` gives an unknown rank 0, so without a check every member would get that permission (Task 1).
- One damaged group in the save: the others load, and the damaged one is still in the file after the next save (Task 2).
- `groups.json` made by a newer version: groups start empty, the file is untouched, and players are told nothing is being kept (Task 2).
- A player with no main group who shares a party with someone: still protected by the party. Today's `protectedFrom` stops at a missing main group (Task 4).
- Leaving every group and joining one again during a war, or to get around the 24 hours: neither works (Task 5).

## Files

| File | Change | Task |
|---|---|---|
| `domain/model/group/Group.java` | `Permission`; `Type` gets `war` and `permissions`; `allies` goes | 1, 2 |
| `domain/model/group/Relation.java` (new) | the record of a pair of sides | 2 |
| `domain/model/group/HarmRule.java` (new) | which rule decides whether one may hurt the other | 4 |
| `domain/ports/GroupStore.java` | loads and saves `SavedGroups`, says whether it is kept | 2 |
| `infrastructure/persistence/JsonGroupStore.java`, `GroupUpgrades.java` (new) | uses `Save`; the step from today's file | 2 |
| `application/group/Relations.java` (new) | the relationships and open offers; no lock of its own | 2, 3, 4 |
| `application/group/GroupService.java` | asks `Relations`; permissions; main-group lock | 1 to 5 |
| `application/group/WarSettings.java` (new) | the three war settings | 4 |
| `api/GroupsApi.java` | new calls, all additive | 1 to 5 |
| `infrastructure/persistence/JsonPacks.java` | `war`, `permissions` of a group type | 1 |
| `application/group/AllianceCommands.java` → `DiplomacyCommands.java` | every relationship command | 6 |
| `application/hud/HubTabs.java`, `Main.java` | cards, commands, messages | 2, 4, 6 |

Tests: `GroupPermissionTest`, `RelationsTest`, `WarTest`, `DiplomacyCommandsTest` (new), and `JsonGroupStoreTest`, `HubGroupTabTest`.

---

### Task 1: Rank permissions

**Files:** `Group.java`, `GroupService.java`, `GroupsApi.java`, `JsonPacks.java`; `GroupPermissionTest`; wiki Groups, Data-Packs.

**Produces:**
- `enum Group.Permission { INVITE, ANSWER, KICK, RANKS, RELATIONS, CONTRACTS, EDIT }`.
- `Group.Type` gets last components `boolean war` and `Map<Permission, String> permissions` (the lowest rank that has it). The 7- and 8-value constructors stay and give `false` and an empty map.
- `boolean Group.may(UUID member, Permission permission, Type rules)`: true for the owner; else true when the type names a rank for it and the member's is at least as high.
- `boolean GroupsApi.may(PlayerId player, String groupId, Group.Permission permission)`.
- Pack keys: `"war": true` and `"permissions": {"invite": "beta", "kick": "beta"}`, permission names in lower case.
- Error `Group.NoPermission` when the type gives the permission to a rank the player is below. `Group.NotOwner` stays for a permission the type says nothing about, and for transfer and disband.

- [x] **Step 1: Failing tests** with a type of ranks `cub, beta, alpha` that gives INVITE, ANSWER, KICK, RANKS, RELATIONS and EDIT to `beta`:
  - `aTypeThatSaysNothingKeepsEverythingForTheOwner`: every call by a `beta` of such a type gives `Group.NotOwner`.
  - `aRankCanBeTrustedWithEachPermission`: a `beta` can invite, answer, kick a `cub`, open the group and offer an alliance; a `cub` gets `Group.NoPermission` for each.
  - `nobodyActsOnAnEqualOrHigherRank`: `beta` kicking or demoting another `beta` or the `alpha` gives `Group.NoPermission`.
  - `nobodyRaisesAnyoneToTheirOwnRank`: `beta` promoting a `cub` gives `Group.NoSuchRank`; the `alpha` can.
  - `onlyTheOwnerHandsOverOrDisbands`.
  - `aPermissionForAnUnknownRankIsRefused`: the `Type` constructor throws `DomainException` naming the rank; in a pack it is one problem naming the pack and the other types still load.
- [x] **Step 2:** Run `./gradlew test --tests "*GroupPermissionTest"`. Expected: FAIL.
- [x] **Step 3:** Replace `owned(...)` with `allowed(player, groupId, permission)` in every call except `transfer` and `disband`: `invite` INVITE; `answer` and `requests` ANSWER; `kick` KICK; `promote` RANKS; `ally` and `unally` RELATIONS; `open` EDIT. A new rank must be below the acting player's own, which for the owner is today's rule. CONTRACTS is declared and not used until stage 3.
- [x] **Step 4:** `GroupRulesTest` and `GroupMembershipTest` pass unchanged; strict build passes. Commit `Let group types trust ranks with permissions`.

### Task 2: Versioned save and one record per relationship

Players notice nothing except that alliances keep working.

**Files:** `Relation.java`, `Group.java`, `GroupStore.java`, `JsonGroupStore.java`, `GroupUpgrades.java`, `Relations.java`, `GroupService.java`, `GroupsApi.java`, `HubTabs.java`, `Main.java`, `gradle.properties` (`controlcore_version` 0.23.0, dependency `>=0.23.0`); wiki Groups.

**Consumes:** `Save SavesApi.file(String modId, Path file, SaveFormat format)`; `Save.read()`, `write(String)`, `state()`.

**Produces:**
- `record Relation(String first, String second, Kind kind, long since, String by, long fightsFrom, Map<String, Set<Benefit>> benefits)` with `Kind { PARTNER, ALLY, RIVAL, WAR }` and `Benefit { ONLINE, SIGNALS }`. The constructor puts the two ids in alphabetical order and refuses equal ones. `by` is the side that declared, blank for an agreement. `fightsFrom` is 0 unless it is a war.
- `String Relation.id()`: `first|second|since`. `String other(String side)`. `boolean has(String side)`.
- `record SavedGroups(List<Group> groups, List<Relation> relations, Map<UUID, Waiting> waiting)` and `record Waiting(Set<String> wars, long chosenAt)`, both in `domain/model/group`. `waiting` is added by Task 5; a save without it reads as empty. `controlcore_version` changes when ControlCore sets 0.23.0.
- `GroupStore`: `SavedGroups load()`, `void save(SavedGroups)`, `boolean kept()`.
- `JsonGroupStore(Save save, BiConsumer<String, Throwable> errors)` and `static final SaveFormat FORMAT = SaveFormat.version(1).upgrade(0, GroupUpgrades::relations)`.
- `List<Relation> GroupsApi.relations(String groupId)`.

- [x] **Step 1: Failing tests** in `JsonGroupStoreTest`, over an in-memory `Save` that runs the steps of `FORMAT`:
  - `mutualAlliesBecomeOneRecord`: the hand-written old save from the stage 1 server check gives one `ALLY` record of `g1` and `g2`; ranks, main groups, xp and bans are unchanged; no `allies` is left in the text.
  - `anAllianceOnlyOneSideKnowsIsDropped`, and so is one with a group that no longer exists.
  - `aSaveFromBeforeMainGroupsUpgradesToo`.
  - `aDamagedGroupStaysInTheFile`: it is named in one error, the others load, and after `save` its text is still there.
  - `whatIsSavedComesBack`: groups and all four kinds.
  - `aProtectedSaveIsReported`: after a refused `write`, `kept()` is false and one error is logged, not one per save.
  - In `GroupRulesTest`, change only how alliances are read: `relations` instead of `allies()`.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** The step works on `JsonArray` and leaves entries it cannot read as they are. The store keeps unreadable entries as `JsonElement` and writes them back. `keepOld` and `keepBroken` go: ControlCore keeps `groups.json.v0` and moves a damaged file aside. `Relations` holds the records and today's ally offers; ending a group removes both in the same save. When `kept()` is false the Group tab starts with a card "Groups are not being saved. Tell an admin."
- [x] **Step 4:** Strict build passes. Commit `Save groups with a version and alliances as one record per pair`.

### Task 3: Partners, rivals and news about relationships

**Files:** `Relations.java`, `GroupService.java`, `GroupsApi.java`; `RelationsTest`; wiki Groups.

**Produces:**
- `Result<Relation.Offer> offer(PlayerId player, String groupId, String otherGroupId, Relation.Kind kind)` for `PARTNER` and `ALLY`: opens an offer, or accepts the same offer from the other side. `record Relation.Offer(String from, String to, Kind kind, boolean accepted)`. `ally` calls it.
- `Result<Relation> rival(PlayerId player, String groupId, String otherGroupId)`.
- `Result<Relation> end(PlayerId player, String groupId, String otherGroupId)`: ends a partnership or alliance from either side, a rivalry only from the side that declared it (`Group.NotYours`). `unally` ends only an alliance.
- `Result<Relation> benefits(PlayerId player, String groupId, String otherGroupId, Set<Relation.Benefit> ticked)`.
- `List<Relation.Offer> offers(PlayerId player, String groupId)`: open offers to the group, for who may manage relationships.
- `Set<UUID> partnersOnline(PlayerId player, String groupId)`: online members of partners where both ticked `ONLINE`; for members of the group only.
- `void onRelation(Consumer<Relation.Change> listener)` with `record Relation.Change(Step step, Relation relation)` and `Step { MADE, FIGHTING, ENDED }`.

- [ ] **Step 1: Failing tests**
  - `aPartnershipNeedsBoth` and `anOfferOfOneKindDoesNotAcceptAnother`.
  - `aRivalNeedsOnlyOneSideAndOnlyThatSideEndsIt`, and it changes nothing in `protectedFrom`.
  - `twoSidesHaveOneRelationshipAtATime`: an accepted alliance replaces a partnership or a rivalry; declaring a rival ends an alliance; listeners hear `ENDED` for the old one, then `MADE` for the new.
  - `onlyBenefitsBothTickedCount`: a new partnership shares nothing; `ONLINE` ticked by one side shows nobody, by both shows each other's online members.
  - `aSharedSignalReachesPartnersWithoutExperience`: with `SIGNALS` ticked by both, a nearby partner hears one kill and neither group earns from the copy; `companions(player)`, which powers use, does not include partners.
  - `endingAGroupEndsItsRelationshipsAndOffers`.
  - `theOnlyPartnerOfferIsAcceptedWhicheverGroupItCameFrom` and `severalPartnerOffersAreListed`, with the choice made in one method for every kind of offer; an alliance offer does not count for a partnership.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3:** Implement. Offers are not saved, like invitations. Changes go through the existing one-at-a-time executor, after the save. `onSignal` adds partners only to who hears a shared signal.
- [ ] **Step 4:** Strict build passes. Commit `Add partners, rivals and news about relationships`.

### Task 4: War and who can hurt whom

**Files:** `HarmRule.java`, `Relations.java`, `WarSettings.java`, `GroupService.java`, `GroupsApi.java`, `Main.java`; `WarTest`; wiki Groups.

**Produces:**
- `Result<Relation> war(PlayerId player, String groupId, String otherGroupId)`; errors `Group.NoWar` (a type cannot, or wars are off), `Group.AtWar` (already), `Group.TooManyWars`.
- `offer(..., Relation.Kind.WAR)` is refused; peace is `Result<Relation.Offer> peace(PlayerId player, String groupId, String otherGroupId)`, accepted the same way. After peace the sides are neutral.
- `Result<Relation> endWarByAdmin(String relationId)`, `List<Relation> wars()`.
- `enum HarmRule { WAR, SHARED_GROUP, ALLIED, SERVER_RULES }`; `HarmRule GroupsApi.harm(PlayerId attacker, PlayerId target)`. `protectedFrom` is true for `SHARED_GROUP` and `ALLIED`.
- `interface WarRules { boolean allowed(); int warningHours(); int declaredAtOnce(); }` with `DEFAULT` (true, 24, 1), set by `GroupService.wars(WarRules)`. `WarSettings` registers `helixcore:wars` (on), `helixcore:war-warning-hours` (0 to 168, default 24) and `helixcore:wars-declared` (0 to 100, default 1).

- [ ] **Step 1: Failing tests**
  - `warStartsAfterTheWarning`: at 23 h 59 min allies-of-old are neutral and a shared party still protects; at 24 h `harm` is `WAR` even inside a shared party. `FIGHTING` is told once.
  - `theFirstRuleThatFitsDecides`: one case for each of the four, in the spec's order; a member with no main group is still protected by a shared party.
  - `bothTypesMustAllowWar`; a party gives `Group.NoWar`.
  - `declaringOnAnAllyEndsTheAllianceFirst`, and an offer or rivalry between two sides at war gives `Group.AtWar`.
  - `peaceNeedsBothAndLeavesThemNeutral`.
  - `theOnlyPeaceOfferIsAcceptedWhicheverGroupItCameFrom` and `severalPeaceOffersAreListed`, through the same method as in Task 3.
  - `aSideDeclaresOneWarAtATime`: the second gives `Group.TooManyWars`; being declared on does not count; 0 is no limit.
  - `warEndsWithEitherGroup` and `anAdminEndsAnyWar`.
  - `switchingWarsOffEndsThemAll`: listeners hear `ENDED` for each.
  - `changingTheWarningLeavesDeclaredWarsAlone`.
  - `aWarSurvivesARestart`, and one whose warning ended while the server was off is fighting after the load without `FIGHTING` being told again.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3:** Implement. `tick` tells `FIGHTING`; `harm` compares the clock itself, so it does not wait for a tick.
- [ ] **Step 4:** Strict build passes. Commit `Add war between groups`.

### Task 5: The main group during a war

**Files:** `GroupService.java`, `GroupsApi.java`, `HubTabs.java`, `Main.java`; `WarTest`, `GroupMembershipTest`, `HubGroupTabTest`; wiki Groups, For-Players.

**Produces:** error `Group.MainLocked`; `Optional<Waiting> GroupsApi.waiting(PlayerId player)`; `Optional<String> GroupService.waitingText(PlayerId player)`, the one text used everywhere: why they have no main group, both sides of every war they wait for, and that group bonuses are paused until those wars end.

- [ ] **Step 1: Failing tests**
  - `theMainGroupIsLockedFromTheDeclarationOn`: while any of their groups is at war `main` gives `Group.MainLocked`; `mainByAdmin` works.
  - `whoLeavesDuringAWarHasNoMainGroupUntilItEnds`: by leaving and by kick, for a war of the main group and of another of their groups; they have no side, `of` is empty, and a group founded or joined meanwhile does not become the main one.
  - `whoHasNoMainGroupGetsNoBonuses`: nothing from any group, and not the loner effects either, unless they are in no group at all.
  - `theLongestHeldGroupBecomesMainWhenTheWarsEnd`: only once every war they wait for has ended, by peace, by an admin or with a group.
  - `disbandingEndsTheWarAndTheWait`.
  - `leavingEverythingKeepsTheDailyLimit`: choose a main group, leave all, join two: `main` gives `Group.MainTooSoon` until 24 h after the choice.
  - `waitingSurvivesARestart`, and a waiting entry for a war that no longer exists is settled at load.
  - `whoIsInNoMainGroupStillSharesSignals` with the members of their groups.
  - `whoLosesTheirMainGroupIsToldWhy`: the text names each war and says bonuses are paused; it is told once when it happens, by leaving and by kick, and is empty for who only waits out the 24 hours.
  - In `HubGroupTabTest`: `theTabSaysWhyThereIsNoMainGroup`, also for a player who is in no group at all, and the card is gone when the wars end.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3:** `left` writes a `Waiting` entry instead of choosing a new main group when any of the player's groups, the one they leave included, is at war. It also writes one with no wars when they are in no group and chose less than 24 hours ago; joining then carries the time over. Entries that no longer matter are dropped in `tick`. Go through every caller of `mainOf`: `give`, `refresh`, `load`, `onSignal`, `settleMain` and `selectedId` take "no main group" to mean "in no group" today. `selectedId` falls back to the group held longest. The player gets the text as a toast and in chat when it happens, or on joining the server if they were offline when kicked; the Group tab shows it as the first card for as long as it lasts.
- [ ] **Step 4:** Strict build passes. Commit `Hold the main group still while a war lasts`.

### Task 6: Commands, the Group tab and messages

**Files:** `DiplomacyCommands.java`, `HubTabs.java`, `Main.java`; `DiplomacyCommandsTest`, `HubGroupTabTest`; wiki Commands, Groups, For-Players; `docs/first-run.md`.

**Produces:** every command below goes from the selected group to the other player's main group, or to the one named with `--group=<name>`, and its answer names both, as `/hx-group-ally` does.

| Command | Does |
|---|---|
| `/hx-group-partner`, `/hx-group-rival`, `/hx-group-peace <player>` | offers or accepts; declares; offers or accepts peace |
| `/hx-group-neutral <player>` | ends a partnership, alliance or own rivalry, or takes back an offer |
| `/hx-group-war <player>` | first says what it does; the same command again within 30 seconds declares |
| `/hx-group-why <player>` | which rule decides whether you can hurt them, and whether they can hurt you |
| `/hx-wars`, `/hx-war-end <number>` | admins: the list, and ending one by its number in the list last shown to them |

- The war text names both groups, the hours until fighting starts, any alliance or partnership that ends, that members' main groups are locked, and, when the world the player is in has PvP off, "PvP is off in this world, so nobody can be hurt here even at war." PvP comes from `WorldConfig.isPvpEnabled()`, the call ControlCore uses.
- Group tab, for the selected group: one card per relationship with its state (`At war`, `War in 5 h`, `Ally`), with a button for ending it or offering peace; one per open offer to accept; for a partner, one card per benefit to tick and one with who is online. Buttons show only for who may manage relationships. Ending asks for a second press.
- Online members of both sides get a toast when a relationship is made, starts fighting or ends. Whoever joins the server while their side is at war gets one naming the enemy.

- [ ] **Step 1: Failing tests**
  - `everyAnswerNamesBothGroups`, for each command and each refusal that has two groups.
  - `declaringWarNeedsTheCommandTwice`: another target or 31 seconds later starts over.
  - `theWarTextSaysWhatItCosts`: with an alliance, and with PvP off and on.
  - `whyNamesTheRule`: one text per `HarmRule`, both ways.
  - `anAdminEndsTheWarTheyWereShown`: when the list changed in between, the number still means the war they saw.
  - In `HubGroupTabTest`: `relationshipsShowWithTheirState`, `onlyWhoMayManageThemGetsButtons`, `anOfferIsAcceptedFromTheTab`.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3:** Implement. `/hx-group-ally` and `/hx-group-unally` move into `DiplomacyCommands` unchanged.
- [ ] **Step 4:** Strict build and `WikiTest` pass. Commit `Manage relationships and war from commands and the Group tab`.

**Stage 2 is done when** all six tasks pass, and a dev server without a player upgrades a copy of a stage 1 `groups.json`, keeps `groups.json.v0`, and leaves both unchanged on a second start. That run needs the lead's go-ahead.

## Known limits

- Commands reach only groups with a member online, because they name a player. The API and the tab's buttons work on any group. Choosing from a list of all groups waits for the shared hub.
- Offers, peace offers included, are lost when the server restarts, like invitations.

## To check in game, later, with two players

- War allows harm inside a shared party, and only where PvP is on.
- The rules also cover ranged attacks, area damage and summoned creatures. So far this was only read in code.
