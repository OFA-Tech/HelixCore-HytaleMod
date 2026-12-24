# Groups Stage 3: Contracts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Two groups can sign a contract the server judges by itself, and no item is lost or doubled by it.

**Architecture:** The rules of a contract and who gets what at its end are plain records in `domain/model/contract`. `ContractService` owns the contracts and saves them in their own file, `contracts.json`. Items move one stack at a time through `ItemTransfers`, which writes a numbered record before and after each move. Only `HytaleItemMoves` touches Hytale.

**Tech Stack:** Java 25, Gson 2.14, JUnit 6, AssertJ, ControlCore 0.23.0 from `../ControlCore-HytaleMod-api`.

**Spec:** `docs/superpowers/specs/2026-12-23-groups-and-diplomacy-design.md`, sections "Contracts" and "Keeping items safe".

**Status:** approved by the lead session on 2026-12-24, with yes to all 14 decisions and four changes (settling, failed saves, the sign screen, the setting going off), which are worked in below.

## What the Hytale 0.8.3 source says about saving items

Read in the source, not seen in game:

- `Player.saveConfig(world, holder, true)` writes one player's file on request. Its future completes once the file has been moved into place, or fails if writing failed. So a hand-in can wait for the inventory to be on disk.
- While Hytale makes a backup, the save waits, and so does its future.
- Hytale also saves a changed player every 10 seconds by itself, and when they leave.
- Everything on the player is in that one file, our own components included. A number we put on the player is saved together with the inventory, never without it.
- A world can have player saving switched off (`isSavingPlayers`).
- Nothing forces the disk to write, so a power cut is less certain than a crash.

Our own `HytaleItems` cannot be used for contracts. It waits 2 seconds for the world and then answers "nothing was taken", while the queued work can still take the item.

## Decisions, all approved

The design leaves these open, or a literal reading causes harm.

1. **Item payments are built now, behind a server setting that is off.** The design wants the save test first, and the owner's rule puts every test after all the coding. `helixcore:contract-items` starts off. Off means: no new contract with items and no hand-ins; collecting what is held keeps working. It is switched on only after the test passes. Recommended: yes.
2. **A number on the player, saved with their inventory.** After a crash it tells whether a move reached the player's file. Admins see "it left the bag" or "it stayed in the bag" instead of guessing. They still settle each one; nothing is repeated automatically. Recommended: yes.
3. **Self-defence does not break a non-aggression contract.** Read literally, a member can attack, let the other side kill them and collect its deposit. Rule: the kill breaks the contract only if the killer struck first in that fight. A fight is over after 30 seconds without a hit between the two. Kills in a duel do not count. Recommended: yes.
4. **One term per contract, and no saved drafts.** One command writes a whole offer, so there is nothing to keep half-finished. The hub has no text fields yet; an editor with drafts can come with the shared hub. The tab does everything after the offer. Recommended: yes.
5. **Signing is a press, and any change of the items clears both signatures.** Each side hands in, sees exactly what the other handed in, then signs. Otherwise somebody can swap an item after the other side looked. Recommended: yes.
6. **Worn items are refused.** An offer names an item and a number, so a nearly broken sword would count as a sword. Other details on an item are kept as they are. Recommended: yes.
7. **A hand-in takes the stack in the player's hand**, at most what is still missing. The player decides which item goes, and one move is one stack. Collecting gives stacks one after another until the bag is full. Recommended: yes.
8. **An unsigned offer expires after 7 days** (`helixcore:contract-offer-days`, 1 to 30), and a group can have 10 contracts open at once (`helixcore:contracts-open`, 0 for no limit). The design has an expiry but no number, and no limit. Recommended: yes.
9. **The named group of hired fighters is not told**, and sees nothing in the tab or the commands. If that group ends, the contract is cancelled and everything goes back. The design does not cover either. Recommended: yes.
10. **Groups at war cannot sign non-aggression**; they make peace first. Recommended: yes.
11. **A side of a non-aggression contract that disbands loses its deposit to the other.** The table for a disbanding payer returns deposits, but this contract has no payer, and the design says disbanding counts as breaking. Recommended: yes.
12. **A term whose mod is missing cancels at the end date** instead of breaking, because nobody could have fulfilled it. Recommended: yes.
13. **Ended contracts stay readable for 90 days**, then leave the file, but never while an item move of theirs is unfinished. Held items never expire. Recommended: yes.
14. **The admin tab of the design is built here**, with contracts, unfinished moves, groups and wars. Stage 2 gave admins only commands. Factions join it in stage 4. Recommended: yes.

## Global Constraints

- A group acts through members with `Group.Permission.CONTRACTS`. A type that says nothing keeps it for the owner. Every member of either side can read the contract and its history.
- Factions do not sign contracts.
- Changing an offer means withdrawing it and making a new one.
- A contract is signed only when both sides handed in what they owe and both signed. Until then either side can withdraw, and everything goes to the collection lists.
- Items belong to the group that handed them in. They leave through that group's collection list, or its last owner's own list if the group no longer exists.
- Items are never dropped on the ground and never removed because somebody is offline or full.
- A change that cannot be saved is refused and undone in memory. Nothing moves on a failed save.
- `ContractService` never calls `GroupService` while holding its own lock. It reads what it needs first. The 5 second tick catches whatever changed in between.
- A group missing from the loaded groups but kept as damaged in `groups.json`, or groups that could not be loaded at all, freeze their contracts. They never count as disbanded.
- No world thread ever waits for an item move. The hub and the commands answer "on its way", and the result follows in chat.
- `domain` and `application` code touches no Hytale class.
- Each task ends with `./gradlew clean build -Pstrict` passing and its own local commit. No push, no merge, no server run.

## Review Focus

- The server stops between any two steps of a move: the item is in exactly one place, or in one unfinished record (Task 3).
- The player leaves, or swaps the stack in their hand, right after pressing "Hand in": nothing moves, or exactly the shown stack moves (Task 3).
- `groups.json` has a damaged group that is a side of a contract: nothing is paid out and nothing is lost (Task 2).
- The last goods are handed in as the end date passes: the contract waits for that move before it ends (Task 4).
- An admin settles a move whose contract ended meanwhile: the item goes to its group's collection list (Task 3).

## Files

Under `src/main/java/net/ofatech/helixcore/`.

| File | Change | Task |
|---|---|---|
| `domain/model/contract/Contract.java` (new) | offer, sides, states, history | 1 |
| `domain/model/contract/Payout.java` (new) | who gets what at each ending | 1 |
| `domain/model/contract/ItemMove.java` (new) | the numbered record of one move | 3 |
| `domain/model/contract/SavedContracts.java` (new) | everything in the file | 2 |
| `domain/ports/ContractStore.java`, `ItemMover.java` (new) | saving; moving one stack | 2, 3 |
| `infrastructure/persistence/JsonContractStore.java` (new) | `contracts.json`, version 1 | 2 |
| `application/contract/ContractService.java` (new) | the life of a contract | 2, 4, 5 |
| `application/contract/ContractSettings.java` (new) | the three settings, category "Groups" | 2, 3 |
| `application/contract/ItemTransfers.java` (new) | the steps of a move, unfinished moves | 3 |
| `application/contract/Fights.java` (new) | who struck first | 2 |
| `application/contract/ContractCommands.java`, `ContractNews.java` (new) | texts of the commands; toasts | 6 |
| `infrastructure/platforms/hytale/HytaleItemMoves.java` (new) | the only Hytale part | 3 |
| `api/ContractsApi.java` (new), `api/HelixCoreApi.java` | `contracts()` | 2, 5 |
| `application/group/GroupService.java`, `domain/ports/GroupStore.java` | `gone(groupId)` | 2 |
| `application/group/DiplomacyCommands.java` | what declaring war costs | 6 |
| `application/hud/HubTabs.java`, `Main.java` | cards, admin tab, wiring | 2 to 7 |

Tests mirror these packages: `PayoutTest`, `ContractTest`, `JsonContractStoreTest`, `FightsTest`, `ContractServiceTest`, `ItemTransfersTest`, `DeliveryTest`, `HiredFightersTest`, `ContractCommandsTest`, `HubContractsTest`.

---

### Task 1: What a contract is and who gets what

**Files:** Create `Contract.java`, `Payout.java`. Test: `ContractTest`, `PayoutTest`.

**Interfaces, produced:**

```java
public record Contract(String id, Offer offer, Map<Side, Party> parties, State state, long offeredAt, long signedAt,
        List<Held> held, int progress, Map<UUID, Long> counted, Set<Side> cancelAgreed, List<Entry> history) {
    enum Side { PAYER, DOER; Side other(); }          // for non-aggression only "one" and "the other"
    enum State { OFFERED, SIGNED, FULFILLED, BROKEN, CANCELLED, EXPIRED }
    enum Part { PAYMENT, DEPOSIT, GOODS }
    enum Ending { FULFILLED, PAYER_BROKE, DOER_BROKE, CANCELLED, EXPIRED, PAYER_GONE, DOER_GONE }
    record Party(String groupId, String name, UUID owner, boolean signed) {}
    record Owed(Side side, Part part, String itemId, int count) {}   // one list for payment, deposits and goods
    record Offer(String term, Side offeredBy, List<Owed> owed, String targetGroupId, int goal, int days) {}
    record Held(long number, Side from, Part part, AccessorySlot.Stored item, int count) {}
    record Entry(long at, String text) {}
    long endsAt();                                    // signedAt + days, 0 while not signed
    int missing(Side side, Part part);                // wanted minus held, never below 0
    boolean paidUp(Side side);                        // payment and deposit are in; goods do not count
}
public final class Payout { static Map<Long, Contract.Side> of(Contract contract, Contract.Ending ending); }
```

Term ids: `helixcore:non-aggression`, `helixcore:delivery`, `helixcore:hired-fighters`. `days` is 1 to 90, counted from the signing.

- [ ] **Step 1: Write the failing tests.** `PayoutTest` has one parameterized test per row of the design's table, each with a payment, goods and both deposits held:

| Ending | Payment | Goods | Payer's deposit | Doer's deposit |
|---|---|---|---|---|
| `FULFILLED` | DOER | PAYER | PAYER | DOER |
| `DOER_BROKE`, `DOER_GONE` | PAYER | DOER | PAYER | PAYER |
| `PAYER_GONE` | DOER | DOER | PAYER | DOER |
| `CANCELLED`, `EXPIRED` | PAYER | DOER | PAYER | DOER |
| non-aggression: `PAYER_BROKE`, `PAYER_GONE` | none | none | DOER | DOER |
| non-aggression: `DOER_BROKE`, `DOER_GONE` | none | none | PAYER | PAYER |

  Plus `everyHeldItemIsPaidOutExactlyOnce` over every ending. `ContractTest`: an offer to itself, a count below 1, `days` of 0 or 91, a delivery without goods or without payment, fighters whose target is a side, and a payer's deposit outside non-aggression are each refused with a `DomainException`.
- [ ] **Step 2: Run them.** `./gradlew test --tests '*contract*'`. Expected: they fail on the stubs.
- [ ] **Step 3: Write `Contract` and `Payout`.** `Payout` is a pure switch.
- [ ] **Step 4: Strict build, then commit** "Add the rules for contracts and what each side gets back".

### Task 2: Non-aggression without items, saved and in the API

**Files:** Create `SavedContracts`, `ContractStore`, `JsonContractStore`, `ContractService`, `ContractSettings`, `Fights`, `ContractsApi`. Modify `GroupService`, `GroupStore`, `HelixCoreApi`, `Main`.

**Interfaces, produced:**

```java
public interface ContractsApi {
    Result<Contract> offer(PlayerId player, String groupId, String otherGroupId, Contract.Offer offer);
    Result<Contract> sign(PlayerId player, String groupId, String contractId);
    Result<Contract> withdraw(PlayerId player, String groupId, String contractId);   // before both signed
    Result<Contract> cancel(PlayerId player, String groupId, String contractId);     // asks, or agrees
    Result<Contract> cancelByAdmin(String contractId);
    List<Contract> of(String groupId);                                              // newest first
    List<Contract> all();
    Optional<Contract> find(String contractId);
    void onChange(Consumer<Change> listener);
    record Change(Step step, Contract contract) {}
    enum Step { OFFERED, CHANGED, SIGNED, PROGRESS, ENDED }
}
// GroupService: whether a group is certainly over: not loaded, not kept as damaged, and the groups were readable
public synchronized boolean gone(String groupId);
// ContractService, called by Main
void killed(PlayerId killer, PlayerId victim);  void struck(PlayerId by, PlayerId hurt);  void tick();
// Fights
void struck(UUID by, UUID hurt, long now);  Optional<UUID> startedBy(UUID one, UUID other, long now);
// ContractStore
SavedContracts load();  boolean save(SavedContracts contracts);  boolean kept();
```

Errors: `Contract.NotFound`, `Contract.NotYours`, `Contract.AtWar`, `Contract.TooMany`, `Contract.ItemsOff`, `Contract.NotPaidUp`, `Contract.WrongState`, `Contract.NotSaved`. Missing permission answers `Group.NotOwner` or `Group.NoPermission`, as everywhere else.

- [ ] **Step 1: Write the failing tests.**
  - `ContractServiceTest`: both sides must sign; a member without the permission gets `Group.NoPermission`; an offer expires 7 days after it was made and not a second earlier; the end date fulfils a signed contract; the 11th open contract is refused; two groups at war are refused; a cancellation needs both sides; a listener that throws a `LinkageError` does not stop the next.
  - Breaking: a kill between the main groups breaks it for the killer's side; the same kill does nothing if the victim struck first; it breaks if the victim struck first 31 seconds before the last hit; a duel kill does nothing; a kill by a member for whom it is not the main group does nothing; declaring war breaks it for the declarer, also when only the tick sees the war.
  - Groups: a side that is gone ends it as broken by that side; a damaged group leaves it untouched after ten ticks; unreadable groups leave every contract untouched.
  - Saving: with a store that refuses, `offer` answers `Contract.NotSaved` and `all()` is unchanged.
  - `JsonContractStoreTest`: everything comes back the same; one damaged contract stays in the file after the next save and the rest load; a newer version is never written over; a file without a contract list is kept as `.broken`.
- [ ] **Step 2: Run them.** Expected: they fail on the stubs.
- [ ] **Step 3: Write the store and the service.** Listeners run through the same single-thread executor as group news. The tick refreshes each party's name and owner, so a group that ends is still known by its last owner. Ended contracts older than 90 days go.
- [ ] **Step 4: Wire `Main`.** `killed` from the existing kill listener when the victim is a player; `struck` from the hook that already tells duels of every hit between players; `tick` on its own 5 second task; the war listener through `groups.onRelation`.
- [ ] **Step 5: Add to `docs/in-game-checks.md`**: a player's arrow and summon name the player as the striker. Fallback: read the shooter from the projectile.
- [ ] **Step 6: Strict build, then commit** "Let groups sign non-aggression contracts".

### Task 3: Moving one stack safely

**Files:** Create `ItemMove`, `ItemMover`, `ItemTransfers`, `HytaleItemMoves`. Modify `ContractSettings`, `SavedContracts`, `Main`. Test: `ItemTransfersTest`.

**Interfaces, produced:**

```java
public record ItemMove(long number, Way way, UUID player, String contractId, Contract.Side side, Contract.Part part,
        String owner, AccessorySlot.Stored item, int count, long at, Seen seen) {
    enum Way { IN, OUT }
    enum Seen { RUNNING, UNSAVED, MOVED, NOT_MOVED, UNKNOWN }  // what the player's file is known to say
}
public interface ItemMover {
    record Stack(AccessorySlot.Stored item, int count, boolean worn) {}
    CompletableFuture<Result<Stack>> inHand(PlayerId player, int most);
    // true: moved and in the player's file. false: nothing moved. Failed future: moved, but the file is uncertain.
    CompletableFuture<Boolean> take(PlayerId player, Stack exactly, long number);
    CompletableFuture<Boolean> give(PlayerId player, AccessorySlot.Stored item, long number);
    CompletableFuture<Boolean> save(PlayerId player);         // only saves the player again; moves nothing
    CompletableFuture<Optional<Long>> lastNumber(PlayerId player);   // asked only on joining, when it comes from the file
}
// ItemTransfers
CompletableFuture<Result<Contract.Held>> handIn(PlayerId player, String contractId, Contract.Side side, Contract.Part part, String itemId, int missing);
CompletableFuture<Integer> collect(PlayerId player, String owner);   // stacks given; owner is "group:<id>" or "player:<uuid>"
List<ItemMove> unfinished();
Result<ItemMove> settle(long number, boolean moved);                  // an admin's answer
void joined(PlayerId player);                                         // fills in Seen from the file just loaded
void left(PlayerId player);                                           // UNSAVED becomes UNKNOWN
void tick();                                                          // retries saves, never moves
```

Errors: `Contract.NothingHeld`, `Contract.WrongItem`, `Contract.Worn`, `Contract.PlayersNotSaved` (that world does not save players), `Contract.Moving` (that player has an unfinished move).

The order, which is the point of this task:

| | Hand in | Collect |
|---|---|---|
| 1 | read the stack in the hand | pick the first stack of the list |
| 2 | save the record | save the record, with the stack out of the list |
| 3 | on the world thread: take it if it is still exactly that stack, set the number on the player | on the world thread: give it if it fits, set the number |
| 4 | save the player and wait for the file | the same |
| 5 | save it as held and drop the record, in one write | drop the record |

"Nothing moved" drops the record and, for a collection, puts the stack back in the list, in one write. If step 4 or 5 fails, the record stays as unfinished.

**When a save fails and the server keeps running.** The bag has already changed, so the number on the live player proves nothing about the file.

- Step 4 failed: the record becomes `UNSAVED`. Every 30 seconds, while the player is online, `tick` asks only for the player's save again. Once it succeeds, the move goes on with step 5. The move itself is never repeated.
- The player leaves first: the record becomes `UNKNOWN`. When they join again, their bag and number come from the file, and that gives `MOVED` or `NOT_MOVED`.
- Step 5 failed: the player's file is already right, so the record is `MOVED` and `tick` retries only our own write.
- After a restart every record starts as `UNKNOWN` until its player joins. Then an admin settles it.

**What an admin may answer.** `RUNNING` and `UNSAVED` cannot be settled. `MOVED` and `NOT_MOVED` accept only the matching answer; the other is refused with a text saying what the player's file shows. `UNKNOWN` accepts both, but the second press warns that a wrong answer loses or doubles the item, and that waiting until the player joins gives the answer.

A player with an unfinished move starts no other, so the number on them always answers for that move: at least the record's number means moved, lower or none means not moved.

- [ ] **Step 1: Write the failing tests** with a fake world that has a live inventory, a saved inventory and a stop after any step:
  - `anItemIsInExactlyOnePlaceWhereverTheServerStops`: for each way and each step, stop, load again, let an admin settle by what `Seen` says, and count bag, held, lists and records. The total never changes.
  - `aSaveThatIsRefusedMovesNothing`, `aStackThatChangedIsNotTaken`, `aPlayerWhoLeftLosesNothing`, `aFullBagLeavesTheRestInTheList`, `wornItemsAreRefused`, `nothingIsRepeatedAfterARestart`, `twoPressesMoveOneStack`.
  - `aFailedPlayerSaveIsRetriedAndFinishesOnce`, `theLivePlayerIsNeverReadAsIfItWereTheFile`, `leavingBeforeTheRetryWaitsForTheNextJoin`, `aFailedWriteOfOurOwnFinishesLaterWithoutMovingAgain`.
  - `anAnswerAgainstThePlayersFileIsRefused`, for both answers, and `aMoveThatIsStillBeingSavedCannotBeSettled`.
  - `settledAfterTheContractEndedGoesToTheGroupsList`, `aGroupThatIsGoneLeavesItsListToItsLastOwner`.
- [ ] **Step 2: Run them.** Expected: they fail on the stubs.
- [ ] **Step 3: Write `ItemTransfers`.** Saves go through `ContractService`, so contracts, lists and records are always in one write.
- [ ] **Step 4: Write `HytaleItemMoves`.** It checks `isSavingPlayers`, compares the encoded stack, uses a saved component `HelixCore_ItemMoves` holding the last number, and calls `Player.saveConfig` with a copy of the player and `required` true. No waiting on any thread.
- [ ] **Step 5: Add the setting** `helixcore:contract-items`, default off, described as "Off until item payments are proven safe on this server's version of Hytale."
- [ ] **Step 6: Add to `docs/in-game-checks.md`**: the steps to stop the server process right after a hand-in and right after a collection, and count the items; the number on the player surviving a restart. Fallback for both: the setting stays off.
- [ ] **Step 7: Strict build, then commit** "Move contract items one stack at a time, with a record of each move".

### Task 4: Deposits and delivery

**Files:** Modify `ContractService`, `ContractsApi`, `Main`. Test: `DeliveryTest`, `ContractServiceTest`.

**Interfaces, added to `ContractsApi`:**

```java
CompletableFuture<Result<Contract>> handIn(PlayerId player, String groupId, String contractId);
CompletableFuture<Integer> collect(PlayerId player, String groupId);   // blank group: the player's own list
Map<String, List<Contract.Held>> collections();                        // for admins and mods
```

A hand-in fills the payment or deposit that side owes before the signing, and the goods after it.

- [ ] **Step 1: Write the failing tests.** Signing is refused with `Contract.NotPaidUp`; a hand-in clears both signatures; withdrawing puts everything in the right lists; goods over three visits fulfil the contract at the last one; the end date breaks it and the supplier's goods return; an unfinished move holds back the end date; a broken non-aggression contract pays the deposit to the other side; an ending puts each `Payout` in the right list in one write; with the setting off, an offer with items and a hand-in answer `Contract.ItemsOff`; contracts with items that were already open when it went off still end by date, by breaking and by cancelling, pay out, and can be collected; collecting needs the permission.
- [ ] **Step 2: Run them.** Expected: they fail on the stubs.
- [ ] **Step 3: Write it.**
- [ ] **Step 4: Strict build, then commit** "Add deposits and delivery contracts".

### Task 5: Hired fighters, and terms from other mods

**Files:** Modify `ContractService`, `ContractsApi`, `Main`. Test: `HiredFightersTest`, `ContractServiceTest`.

**Interfaces, added to `ContractsApi`:**

```java
record Term(String id, String name, String text) {}       // text is shown to both sides before they sign
Subscription register(String modId, int priority, Term term);
Result<Contract> fulfilled(String contractId);             // only for registered terms, not the three built in
Result<Contract> broken(String contractId, String groupId);
```

- [ ] **Step 1: Write the failing tests.** A kill counts when the killer's main group is the fighters and the victim's is the target; the same victim counts again after 24 hours and not before; duel kills do not count; the last kill fulfils it; the end date breaks it; a target that is gone cancels it; a damaged target does not; `fulfilled` on a built-in term is refused; a term nobody registers cancels at the end date; one kill can count for fighters and break a non-aggression contract at the same time.
- [ ] **Step 2: Run them.** Expected: they fail on the stubs.
- [ ] **Step 3: Write it.** Terms use `AddonTable`, as the other register calls do.
- [ ] **Step 4: Strict build, then commit** "Add hired fighters, and let mods add contract terms".

### Task 6: Commands, the Group tab and toasts

**Files:** Create `ContractCommands`, `ContractNews`. Modify `DiplomacyCommands`, `HubTabs`, `Main`, `wiki/Groups.md`, `wiki/Commands.md`, `wiki/Mod-Author-Quick-Start.md`, `docs/first-run.md`. Test: `ContractCommandsTest`, `HubContractsTest`, `WikiTest`.

They act from the group the player selected. The other side is the named player's main group unless `--group=<name>` says otherwise, as for relationships.

| Command | Does |
|---|---|
| `/hx-contract-peace PLAYER DAYS [--deposit=ITEM:COUNT] [--theirs=ITEM:COUNT]` | offers non-aggression |
| `/hx-contract-delivery PLAYER GOODS:COUNT PAYMENT:COUNT DAYS [--deposit=ITEM:COUNT]` | asks that group to deliver |
| `/hx-contract-fighters PLAYER TARGET COUNT PAYMENT:COUNT DAYS [--deposit=ITEM:COUNT]` | hires that group against TARGET's main group |
| `/hx-contracts` | numbers the selected group's contracts and says what each still needs |
| `/hx-contract-sign N`, `-withdraw N`, `-cancel N` | acts on the contract the player was shown under that number |
| `/hx-contract-handin N` | hands in the stack in the hand |
| `/hx-contract-collect` | collects for the selected group, then the player's own list |

- [ ] **Step 1: Write the failing tests.** A list that changed since cannot act on another contract; signing first shows the full terms and what the other side handed in, and signs on the second use within 30 seconds; for non-aggression that text names both ways around it, a member who joins to break it and a member who leaves before killing; an unknown item id is refused before the offer is made; the war text names each non-aggression contract that would break and its deposit; tab buttons show only to members with the permission; withdraw and cancel need a second press; the target of hired fighters sees nothing; a toast goes to online members with the permission for an offer, a signature, an ending and items to collect, and once on joining when items wait.
- [ ] **Step 2: Run them.** Expected: they fail on the stubs.
- [ ] **Step 3: Write it.** Contract cards come after the relationship cards. When contracts cannot be saved, the first card says so.
- [ ] **Step 4: Strict build, then commit** "Add contract commands, cards and toasts".

### Task 7: The admin tab

**Files:** Modify `HubTabs`, `ContractCommands`, `Main`, `wiki/Commands.md`, `docs/first-run.md`. Test: `HubContractsTest`, `ContractCommandsTest`.

The tab "All groups" and these commands need the permission the group admin commands use today, `HelixCommands.ADMIN`.

| Command | Does |
|---|---|
| `/hx-contracts-all` | numbers every open contract |
| `/hx-contract-end N` | cancels it; everything goes back to who handed it in |
| `/hx-item-moves` | numbers the unfinished moves, with player, item, time and what the player's file says |
| `/hx-item-settle N moved\|not-moved` | settles one |

- [ ] **Step 1: Write the failing tests.** The tab is hidden and its actions refused without the permission; it lists groups, wars, contracts and unfinished moves; settling needs a second press and uses the record's own number; for `UNKNOWN` that press carries the warning of Task 3; an answer against the player's file is refused and says what the file shows; a move still running or being saved cannot be settled; every settlement is in the contract's history with the admin's name.
- [ ] **Step 2: Run them.** Expected: they fail on the stubs.
- [ ] **Step 3: Write it.** Unfinished moves are also logged once at the start of the server.
- [ ] **Step 4: Strict build, then commit** "Give admins a page for groups, contracts and unfinished item moves".

## Known limits

- A spy can join a group, make it their main one and break its contract on purpose. A deposit is a risk each group takes knowingly; the sign screen says so.
- A member who leaves the group before killing breaks nothing. The sign screen says this too.
- If a player's file is damaged and Hytale falls back to its backup copy, that player's bag is older than our records.
- A power cut can lose the last writes of either file.
