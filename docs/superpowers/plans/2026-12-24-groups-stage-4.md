# Groups stage 4: factions and hidden membership

> **For agentic workers:** REQUIRED SUB-SKILL: use superpowers:executing-plans, task by task, tests first.

**Goal:** groups can join into factions, and some group types allow secret members.

**Architecture:** a faction is a record of its own. `GroupService` gets one rule, `side`, and every relationship is stored between sides. Faction and hiding rules live behind `GroupService`'s one lock.

**Spec:** `docs/superpowers/specs/2026-12-23-groups-and-diplomacy-design.md` (Factions, Whose side someone is on, Hidden membership).

**Status:** approved by the lead. Tasks 1 and 2 first. Decisions 5, 6, 7, 9, 10 and 11 were approved by the owner on 2026-12-24 (in decision 5 the hirer-and-target part is the lead's [call]). Tasks 3 and 4 follow in this order.

## Constraints

- Strict build (`./gradlew spotlessApply clean build -Pstrict`) and a local commit after each task; no push, merge or server run.
- Commit before breaking rules on purpose; restore each in `finally`.
- Stage 3 saves load unchanged. `groups.json` goes to version 2; `contracts.json` does not change.
- A group can be in one faction. A faction cannot join a faction. A faction gives no bonuses.
- Old data packs load unchanged.
- Faction names: 2 to 24 characters after trimming, as group names, and unique without regard to capitals against faction and group names. A new or renamed group cannot take a faction's name either.
- A stage 3 build must refuse a version 2 `groups.json` (protected, file untouched), never read it as empty and overwrite it.
- A change that rewrites relations (joining, last group left) saves the faction, the relations and the waiting players in one write.
- Player-facing text goes in `wiki/Groups.md`; code that mods use goes in `docs/api.md`.

## Where side is decided today

The design says "side" is one rule. In the code it is not yet: `side(UUID)` is used only for partners' shared signals. Everything else uses the main group directly. Task 1 fixes that before factions exist.

| Caller | Today | With factions |
|---|---|---|
| `harm` (friendly fire, war, allies) | relation between the two main groups | relation between the two sides; same faction protects |
| `protectedFrom` (hits, summons, telekinesis) | follows `harm` | follows `harm` |
| `war`, `peace`, `offer`, `rival`, `end`, `benefits`, `withdraw`, `offers`, `relations` | the named group | the named group's side |
| Main group lock, waiting, `warsOf` | wars of each of my groups | wars of each of my groups' sides |
| Partners: shared signals, who is online | partner group | every group of the partner side, hidden members left out of "online" |
| Contracts: refuse non-aggression at war; break it on a declaration | war between the two groups; breaker is `war.by()` | war between their sides; breaker is every contract group on the declaring side |
| Contracts: kill breaks non-aggression | killer's and victim's main groups | unchanged: contracts stay between groups |
| Hired fighters | victim's main group is the target | unchanged |
| `/hx-group-why`, `/hx-wars`, war toasts, relation and admin pages | group names from `groups.get(id)` | `sideName(id)`; `get` would fail on a faction id |
| Creature rivals | no groups | unchanged |
| Signals to addons | carry no group or side | unchanged; a shared copy is still not told to listeners |

## Decisions for the lead (my recommendation is in each)

1. **Friendly fire in a faction.** Two members of different groups in a faction cannot hurt each other, unless either main group's type has friendly fire. No faction types.
2. **Who may join.** Only group types that can go to war. Otherwise a party would be at war through its faction.
3. **Who decides.** A group's own members with the relationship permission decide whether it joins or leaves. Inside a faction, everything the faction does (war, peace, alliance, inviting, removing, handing over the lead) is decided only by members of the leading group with that permission. A faction is founded by one group offering a name to another.
4. **War lock.** While a war is declared (warning included) against the group or the faction: no joining, leaving, removing or handing over the lead.
5. **Hired fighters.** A group cannot join while it has an open hired-fighters contract whose two sides or target would end up in the same faction. Offering such a contract inside a faction is refused.
6. **Non-aggression of a member group.** A faction cannot declare war on a side while a member group *other than the leading one* has a non-aggression contract with a group there, so nobody loses a deposit through someone else's decision. The leading group's own contract breaks as today, after the confirm screen.
7. **A faction ends** with one group left, also in a war. That group takes over all its relationships, wars included, with the same start times.
8. **Contracts stay between groups.** A third group of the faction is not bound by them.
9. **Secret types.** A type says `"secret": true`. No built-in type does.
10. **A hidden membership gives no share of bonuses**, so its traits cannot be seen. It still counts as a group: no "loner" effects.
11. **Limits must not give it away.** Inviting or approving someone who is in too many groups answers like any other invitation; the invited player alone is told why it failed. This changes today's text for all types.
12. **Counts and names** shown to people outside the group leave hidden members out.

## Bypasses closed

- Join to escape a war: refused (4). Leave or be removed to escape: refused (4).
- A group disbands in a faction at war: its own contracts end as today; the war goes on for the others; its members wait out the war as today.
- The last group cannot shed a war by the others leaving (they cannot) or disbanding (7).
- Joining ends the group's own partnership, alliance or rivalry and drops its open offers. Both leaders see that list and confirm.
- Peace deals are non-aggression contracts between groups; joining or leaving a faction does not touch them.
- Known and unchanged: after peace a side can declare again at once, and a member who switches main group is not bound by a group's contract.

## Where a hidden membership could show

| Place | Rule | Test in task 4 |
|---|---|---|
| Invite, request, approve: limit errors | decision 11 | answer is the same for 0 and 5 other groups |
| `/hx-group-ally`, `-war` and other commands with `<player> [group]` | resolve from visible groups only | hidden name and unknown name give the same text |
| Request to join "a player's group" | main group only, never hidden | |
| "Online at your partners", `partnersOnline` | hidden left out | |
| `/hx-player`, `/hx-group-why` | main group only; "you share a group" only between its own members | outsider gets the server-rules text |
| Admin "All groups" tab, admin commands | admins see everything | non-admin cannot open them (existing) |
| Owner of a secret group (`Led by ...` on pages and lists) | the owner cannot hide in a group they own: the owner's name is public | hiding as owner is refused; handing the group over is allowed, then hiding works; receiving the lead unhides |
| Group tab, `/hx-group` | own groups only; members see hidden members | |
| Contract history, contract toasts | no player names of members | no history entry holds the hidden name |
| Group news and toasts, shared signals, companions | co-members only | |
| Chat, ControlCore History | HelixCore writes no group data to either | |
| Server log | admins only | |
| API `all(player)`, `find`, `Group.hidden`, `onChange` | full data for mods; documented, plus `visible(viewer, player)` | `visible` leaves hidden out |

Accepted: someone watching can notice that a hit between two players does nothing. The design allows that.

## Review Focus

1. A save made mid-war with a faction: restart keeps the faction, the war and who waits.
2. A damaged group that is in a faction: the faction and its relations are kept for repair, not ended.
3. A damaged faction entry: kept, and its relations are not handed to anyone.
4. A group joins while another offer to it is being accepted: one of the two loses, never both apply.
5. A player whose only other groups are hidden leaves their main group: no main group, and no name shown anywhere.

## Tasks

Paths are under `src/main/java/net/ofatech/helixcore/`.

### Task 1: one rule for sides (no behaviour change)

**Files:** `application/group/GroupService.java`, `DiplomacyCommands.java`, `RelationNews.java`, `application/contract/ContractService.java`, `ContractWords.java`, `application/hud/HubTabs.java`, `api/GroupsApi.java`.

**Produces:** `String sideId(String groupId)` (the group id for now), `String sideName(String sideId)`, `Optional<Relation> between(String groupId, String otherGroupId)`, `List<Group> groupsOf(String sideId)`.

- [ ] Pin with tests: `between` finds a war declared either way; `sideName` of a group is its name.
- [ ] Route every caller in the table through these. All existing tests pass unchanged. Commit.

### Task 2: faction records, saving and API

**Files:** create `domain/model/group/Faction.java`, `application/group/Factions.java`, `api/FactionsApi.java`; modify `GroupService`, `domain/ports/GroupStore.java` (`SavedGroups` gets `factions`), `infrastructure/persistence/JsonGroupStore.java`, `GroupUpgrades.java`, `api/HelixCoreApi.java`, `Main.java`.

**Produces:**
- `record Faction(String id, String name, String lead, Map<String, Long> joined)`, id `faction:<uuid>`.
- `FactionsApi`: `invite(player, groupId, otherGroupId, name)`, `accept(player, groupId, fromGroupId)`, `leave(player, groupId)`, `remove(player, groupId, otherGroupId)`, `lead(player, groupId, otherGroupId)`, `of(groupId)`, `all()`, `onChange(Consumer<Faction.Change>)` (FOUNDED, JOINED, LEFT, LEAD, ENDED), `endByAdmin(factionId)`. Calls return `Result<Faction>`.

- [ ] Tests: founding needs both; a party is refused (`Faction.TypeCannotJoin`); a second faction is refused; without the permission is refused; the lead leaving or disbanding passes to the longest-standing group; one group left ends it.
- [ ] Tests: a version 1 `groups.json` loads with no factions; version 2 round-trips; a damaged faction entry is written back.
- [ ] Implement. Commit.

### Task 3: sides in effect

**Files:** `GroupService`, `Factions`, `domain/model/group/HarmRule.java` (`SHARED_FACTION`), `ContractService`, `ContractRules`, `DiplomacyCommands`.

- [ ] Tests, one per decision 1 and 4 to 8 and per line of "Bypasses closed": `join_at_war_is_refused`, `leave_at_war_is_refused`, `war_locks_main_group_of_every_member_group`, `last_group_inherits_war_and_waiting_players_still_wait` (a relation id holds its sides, so waiting ids are rewritten), `faction_war_refused_over_members_non_aggression`, `faction_declaration_breaks_leaders_contract_and_leader_group_forfeits`, `same_faction_cannot_hurt_each_other`, `joining_ends_own_alliance_and_offers`.
- [ ] Implement. Commit.

### Task 4: hidden membership

**Files:** `domain/model/group/Group.java` (`Type.secret`, `Set<UUID> hidden`, missing reads as empty), `GroupService`, `JsonPacks`, `api/GroupsApi.java`.

**Produces:** `Result<Group> hide(PlayerId, String groupId, boolean hidden)`, `List<Group> visible(PlayerId viewer, PlayerId subject)`.

- [ ] Tests: only a secret type and not the main group; choosing a hidden group as main unhides it; automatic main choice skips hidden ones (also after a war); no bonus share; every row of the leak table with a test column; a stage 3 record loads; a pack without `secret` loads.
- [ ] Implement. Commit.

### Task 5: screens, commands and docs

**Files:** create `application/group/FactionCommands.java`; modify `HubTabs`, `HelixCommands` wiring in `Main`, `wiki/Groups.md`, `docs/api.md`.

- Commands: `/hx-faction`, `-invite <player> <name>`, `-accept <player>`, `-leave`, `-remove <group>`, `-lead <group>`, `/hx-faction-end <faction>` (admin), `/hx-group-hide`, `/hx-group-show`, `/hx-group-main` warns before showing a hidden membership.
- Group tab: faction card with members and confirm on join and leave; "Secret member" mark and button. Admin tab: factions with End.

- [ ] Tests: join needs a second press and lists what ends; admin card only for admins; `WikiTest` covers the commands.
- [ ] Implement, strict build, break the rules on purpose, commit, report.

## Breaking for mods

- `relations(groupId)` of a group in a faction returns relations whose sides are faction ids. Mods compare with `factions().of(groupId)` or `sideId(groupId)`, both new.
- `HarmRule` gets `SHARED_FACTION`: a `switch` over it needs a new branch.
