# Groups and Diplomacy Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Players can be in several groups with one main group (stage 1, planned in full here), then groups get rank permissions, relationships, war, contracts and factions (stages 2 to 4, outlined here).

**Architecture:** Extend `Group` and `GroupService`; no second system. Which members have a group as their main one is one new field of `Group`, so `groups.json` stays the plain list it is today. Perks are worked out per player over all their groups instead of per group.

**Tech Stack:** Java 25, Gson 2.14, JUnit 6, AssertJ, ControlCore 0.22.0.

**Spec:** `docs/superpowers/specs/2026-12-23-groups-and-diplomacy-design.md`

**Status:** stage 1 approved on 2026-12-24 by the lead session, which the owner asked to decide. Its six tasks are coded, and the dev server check passed on 2026-12-24 with a hand-written old save, because the run folder had no real `groups.json`. Stage 2 is planned in `2026-12-24-groups-stage-2.md`. Stages 2 to 4 are not started.

## Decisions, all approved

1. **Stage 1 starts before the shared save versions and the shared hub.** The spec makes it wait for both. Checked against the code: stage 1 only needs one extra field, which Gson leaves empty for an old file. No version number is needed until stage 2 adds new kinds of records. The Group tab is improved where it is and moves with the rest of the hub later. The third condition, the save fixes, is merged (PR #1).
2. **A "selected group" for commands.** Today's commands act on "your group". With several groups, `/hx-group-select <group>` picks which one the commands and the Group tab act on. It starts as the main group and is not saved. Without it, managing a second group would mean changing the main one, which is allowed once a day.
3. **On/off bonuses are not shared by the "other groups" percentage.** Half of "can breathe under water" means nothing, so traits that stack by `MAX` count like abilities: main group only.
4. **One damaged group no longer loses the others.** Today one bad entry in `groups.json` makes the server start with no groups at all. Task 1 touches that code, and the framework plan already has the rule, so it is fixed there.

## Global Constraints

- Limit per group type: default 1, 0 means no limit; admins can change it.
- Limit per player over all types: default 5, 0 means no limit.
- Share of number bonuses from other groups: 0 to 100%, default 0. Abilities only ever come from the main group.
- The main group can be changed once every 24 hours; an admin can override it.
- Leaving is always allowed. Losing the main group makes the longest-held remaining membership the main one.
- Lowering a limit never removes anyone from a group.
- `of(player)` and every existing `GroupsApi` call keep working and act on the main group.
- Old group saves and old data packs load unchanged. The old file is kept as a backup.
- `domain` and `application` code touches no Hytale class (`ArchitectureTest`).
- Each task ends with `./gradlew clean build -Pstrict` passing, and its own commit.

## Review Focus

- A hand-edited file where a player has two main groups or none: they end up with exactly one (Task 1).
- Two groups with nearby bonuses: updating one must not switch the other's off (Task 3).
- Two players who share two groups: a shared kill reaches each once (Task 4).
- An addon still calling the 7-value `Group.Type` constructor: compiles, limit 1 (Task 2).
- A listener of another mod that throws or calls back into groups: the change still happens and other listeners are told (Task 5).

## Files of stage 1

| File | Change |
|---|---|
| `domain/model/group/Group.java` | `mains` field; `perPlayer` in `Type`; `Change` record |
| `domain/model/power/Trait.java` | how much of a bonus a share gives |
| `infrastructure/persistence/JsonGroupStore.java` | backup, one bad entry at a time |
| `application/group/GroupService.java` | several memberships, main group, per-player perks |
| `application/group/GroupLimits.java` (new) | the admin's limits, as an interface with defaults |
| `api/GroupsApi.java`, `api/PowersApi.java` | new calls, all additive |
| `infrastructure/persistence/JsonPacks.java` | `perPlayer` of a group type |
| `application/hud/HubTabs.java`, `Main.java` | Group tab, commands, settings |
| `wiki/Groups.md`, `wiki/Commands.md`, `wiki/Data-Packs.md`, `wiki/For-Players.md` | what changed, in the task that changes it |

Tests go in `GroupMembershipTest` (new, same fixture style as `GroupRulesTest`) unless a task names another class.

---

## Stage 1: several memberships and a main group

### Task 1: Keep the main group in the save

**Files:** `Group.java`, `JsonGroupStore.java`; tests in new `JsonGroupStoreTest`.

**Produces:**
- `Group` gets a last component `Map<UUID, Long> mains`: members whose main group this is, with the second they last chose a main group; 0 if they never chose.
- `Group withMain(UUID member, long chosenAt)`, `Group withoutMain(UUID member)`; `withoutMember` also drops the main entry; every other `with…` keeps it.
- The constructor for a new group makes it the owner's main one with 0. The service corrects that in Task 2.

- [x] **Step 1: Failing tests**, using a file written by today's code as a literal string:
  - `anOldSaveLoadsAndEveryMemberKeepsTheirGroupAsMain`: `mains` missing gives `mains` equal to all members with 0; ranks, xp, allies, bans, join times and founding are unchanged.
  - `theOldFileIsKeptOnceAsABackup`: loading a list where an entry has no `mains` copies it to `groups.json.before-main-groups`; a second load of an old file does not overwrite an existing backup.
  - `aSavedMainGroupComesBack`: save, load, equal.
  - `oneDamagedGroupIsNamedAndTheOthersLoad`: middle entry has no owner; two groups load, one error names the entry's `name` (or its position when it has none), and the file is copied to `groups.json.broken`.
- [x] **Step 2:** Run `./gradlew test --tests "*JsonGroupStoreTest"`. Expected: FAIL.
- [x] **Step 3:** Add the field. A null `mains` becomes all members with 0 in the compact constructor. Load through `JsonArray`, one entry at a time, catching `RuntimeException` per entry. A file that is not a list keeps today's behaviour.
- [x] **Step 4:** Full strict build passes. Commit `Save each member's main group with the group`.

### Task 2: Several memberships, limits and the main group

**Files:** `Group.java`, `GroupService.java`, `GroupLimits.java`, `GroupsApi.java`, `JsonPacks.java`; wiki Groups and Data-Packs.

**Produces:**
- `Group.Type` gets a last component `int perPlayer`; a 7-value constructor stays and gives 1. Pack key `perPlayer`, default 1.
- `interface GroupLimits { int perType(Group.Type type); int perPlayer(); int otherBonusPercent(); }` with `DEFAULT` (`type.perPlayer()`, 5, 0). `GroupService.limits(GroupLimits)`.
- `GroupsApi`: `List<Group> all(PlayerId player)` (main first, then by join time), `Result<Group> main(PlayerId player, String groupId)`, `Result<Group> mainByAdmin(PlayerId player, String groupId)`, `Optional<Group> find(String groupId)`.
- Error codes: `Group.AlreadyInOne` stays and now means the limit of that type is reached; new `Group.TooMany` (limit per player), `Group.AlreadyMember`, `Group.MainTooSoon`.

- [x] **Step 1: Failing tests**
  - `aPlayerCanJoinOneGroupOfEachKind`: ANA in a party founds a pack; `all(ANA)` has both, `of(ANA)` is the party.
  - `theLimitsOfTheTypeAndOfThePlayerHold`: a second party gives `Group.AlreadyInOne`; with a player limit of 1 a pack gives `Group.TooMany`; limit 0 lets both through; inviting a member gives `Group.AlreadyMember`.
  - `loweringALimitRemovesNobody`.
  - `theMainGroupChangesOnceADay`: first change succeeds; a second within 24 h gives `Group.MainTooSoon`; at 24 h it succeeds; `mainByAdmin` succeeds at any time; a group they are not in gives `Group.NotMember`.
  - `losingTheMainGroupMovesItToTheLongestHeldOne`: by leaving, kick and disband; the time of the last choice moves with it, so the daily limit still holds.
  - `aSaveWithTwoMainGroupsOrNoneIsPutRight`: two keep the first in the file; none gets the longest-held membership.
  - `anAbsentOwnersReturnCountsForEveryGroupTheyOwn`: `ownerSeen` is updated in all of them on `load` and `forget`.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Replace `find(UUID)` with `mainOf(UUID)` and `allOf(UUID)`, and settle each of its 13 callers on one of them. `loners` apply only when `allOf` is empty. Normalise main groups in the service constructor.
- [x] **Step 4:** `GroupRulesTest` and `GroupAndCreatureTest` pass unchanged; strict build passes. Commit `Let players be in several groups with one main group`.

### Task 3: Bonuses from the main group, a share from the others

**Files:** `Trait.java`, `PowersApi.java`, `PowerService.java`, `GroupService.java`; tests also in new `TraitTest`.

**Produces:**
- `OptionalDouble Trait.share(double bonus, double fraction)`: `ADD` gives `bonus * fraction`; `MULTIPLY` gives `1 + (bonus - 1) * fraction`; `MAX` gives empty.
- `Optional<Trait> PowersApi.find(String traitId)`.
- In `GroupService`, `sync(Group)` calls a new `give(UUID member)`, which sets the one source `group` from all of that member's groups. The last nearby counts are kept per group id.

- [x] **Step 1: Failing tests**
  - `aShareOfABonusFollowsHowTheTraitStacks`: half of +10 is +5, half of x1.2 is x1.1, `MAX` is empty.
  - `onlyTheMainGroupGivesByDefault`.
  - `aShareOfTheOtherGroupsNumbersCanBeAllowed`: at 50%, +10 in the other group gives +5, and its ability is not given.
  - `changingTheMainGroupMovesTheBonuses`.
  - `updatingOneGroupKeepsTheNearbyBonusOfAnother`: both groups have a nearby perk at 100%; after a tick both count; when someone joins one, the other's bonus stays.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Implement. Counts of a player who goes offline and of a group that ends are dropped. An unregistered trait is not shared.
- [x] **Step 4:** Strict build passes. Commit `Give bonuses by main group, with an optional share from the others`.

### Task 4: Experience, shared signals and protection

**Files:** `GroupService.java`; wiki Groups.

- [x] **Step 1: Failing tests**
  - `experienceGoesToTheMainGroupOnly`.
  - `aSharedSignalReachesEachCompanionOnceOverAllGroups`: ANA and BO share a party and a pack; BO hears one kill. CY, only in the pack, hears it too.
  - `aRepeatedSignalEarnsExperienceOnlyWithTheSameMainGroup`: the copy earns for BO when both main groups match, and nothing when they differ.
  - `sharingAnyGroupWithoutFriendlyFireProtects`: both in a friendly-fire pack and in a party: protected.
  - `anAllianceCountsBetweenMainGroups`: allied main groups protect; an alliance of another group of theirs does not.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** `echoing` holds the main group id of whoever caused the signal instead of true or false. `companions` covers all groups.
- [x] **Step 4:** Strict build passes. Commit `Share signals over every group and count experience for the main one`.

### Task 5: Calls that name the group, several invitations, and news for other mods

**Files:** `Group.java`, `GroupService.java`, `GroupsApi.java`; wiki Groups.

**Produces:**
- Overloads with a `String groupId` after the acting player: `invite`, `accept`, `answer`, `open`, `leave`, `kick`, `transfer`, `promote`, `disband`; `request(PlayerId player, String groupId)`; `ally` and `unally` with `(PlayerId owner, String groupId, String otherGroupId)`. The old calls delegate with the main group. The old `accept(player)` takes the newest open invitation.
- `List<Group> invitations(PlayerId player)`, `List<PlayerId> requests(PlayerId owner, String groupId)`.
- `record Group.Change(Kind kind, UUID player, String groupId)` with `Kind { JOINED, LEFT, MAIN }`, and `void onChange(Consumer<Group.Change> listener)`.

- [x] **Step 1: Failing tests**
  - `invitationsFromTwoGroupsStayOpenTogether`, each ending after 60 seconds on its own.
  - `aRequestToOneGroupIsNotAnsweredByAnother`.
  - `theOwnerOfTwoGroupsActsOnTheOneNamed`, and naming a group they do not own gives `Group.NotOwner`.
  - `anAllianceNeedsBothOwnersForTheGroupsNamed`; one group can have offers open to two others.
  - `otherModsHearOfJoiningLeavingAndMainChanges`: founding is `JOINED`, disbanding is `LEFT` for every member, automatic main changes count.
  - `aFailingListenerStopsNothing`.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Pending invitations and requests are kept per player and group; offers per pair. Changes go to an `Executor` set by `Main`, one at a time and in order, so no listener runs inside the service's lock. Tests use `Runnable::run`. Without one set, changes are delivered on the calling thread.
- [x] **Step 4:** Strict build passes. Commit `Name the group in every group call and tell other mods what changed`.

### Task 6: Settings, commands and the Group tab

**Files:** `HubTabs.java`, `Main.java`, `GroupService.java`; new `HubGroupTabTest`; wiki Commands, Groups, For-Players; `docs/first-run.md`.

**Produces:**
- ControlCore server settings: `helixcore:groups-per-player` (0 to 100, default 5), `helixcore:other-group-bonus` (0 to 100, default 0), and one `helixcore:group-limit-<type>` per registered type (0 to 100, default the type's own). Characters a setting id does not allow become `-`. Changing one works out online players' bonuses again.
- `GroupService.select(PlayerId, String groupId)` and `selected(PlayerId)`; the main group when nothing is selected or the selected one is gone.
- Commands: `/hx-group` lists all groups and marks the main and selected ones; new `/hx-group-select <group>`, `/hx-group-main <group>` (name or id, among your own), and for admins `/hx-group-main-for <player> <group>`. Every other group command acts on the selected group.
- Group tab: one card per group (select, make main), one card per open invitation (accept), one per request to the selected group (approve, refuse), then today's cards for the selected group.

- [x] **Step 1: Failing tests** on the tab's page and actions: `everyGroupHasACardAndTheMainOneIsMarked`, `makeMainAcceptAndApproveWorkFromTheTab`, `theCardsBelowShowTheSelectedGroup`, `leavingActsOnTheSelectedGroupOnly`, `aRefusedMainChangeSaysWhy`. In `GroupMembershipTest`: `theSelectionFallsBackToTheMainGroup`.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Implement. `/hx-group-leave` names the group left instead of "You are in no group."
- [x] **Step 4:** Strict build and `WikiTest` pass. Commit `Manage several groups from the Group tab, commands and settings`.

Typing a name (founding a group) and picking a player (invite, kick, ranks) stay commands until the shared hub has text fields and a player picker. That gap exists today.

**Stage 1 is done when** all six tasks pass and a copy of a real `groups.json` loads in the dev server with every member's main group right. The dev server run needs the leader's go-ahead.

---

## Stages 2 to 4: order and what each step waits for

Each stage gets its own detailed plan before code, written against the code as it is then. Each line is one step that builds and passes tests alone.

| Step | What it adds | Waits for |
|---|---|---|
| 2.1 | Rank permissions: each type says the lowest rank for each of the seven permissions; silent types stay owner-only; nobody acts on an equal or higher rank | stage 1 |
| 2.2 | The "side" rule and one record per pair of sides: neutral, partner, ally, rival. Mutual `allies` become ally records, one-sided ones are dropped | shared save versions |
| 2.3 | War: warning period, peace, main-group lock, no main group until the war ends for whoever leaves it, admin switch, the four "who can hurt whom" rules | 2.2 |
| 2.4 | Partner benefits, "why can I hurt this player" lookup, Relationships page, admin list of wars | 2.3; page: shared hub |
| 3.1 | Contract records, offers, expiry, history; non-aggression without deposits | 2.3 |
| 3.2 | In-game test: can we make Hytale save a player's inventory at a hand-in? | owner's go for a test |
| 3.3 | Hand-in and collection records, held items, collection list; tests that stop the save at each step and count items | 3.2 passing |
| 3.4 | Deposits, Delivery, Hired fighters, terms added by other mods | 3.3 |
| 4.1 | Factions; "side" becomes the faction | 2.4 |
| 4.2 | Hidden membership and its mark in the API | 2.4 |

If 3.2 fails, 3.3 and 3.4 stay off, as the spec says.

**To settle in the stage 2 plan:** leaving every group and joining again resets the 24-hour limit in stage 1. That is harmless without wars, but the main-group lock must not be avoidable that way. Settled in Task 5 of the stage 2 plan.
