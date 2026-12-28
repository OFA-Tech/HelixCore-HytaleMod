# HelixCore feature check, 2026-12-27

Taken from the code on `feat/controlcore-0.30-buttons` (everything on `feat/bestiary-guide`, plus the ControlCore 0.30.0
work). Rows that exist only with ControlCore 0.30.0 are on that local branch. The in-game column is for the lead.

- "automatic test" names a test that was opened and matched to the row; `none` means no such test was found. A test of
  the logic does not show that a screen draws or a click arrives in game.
- "test server result" is "not tested" unless a server run exercised that row. Every command refuses the console, so no
  command can be run on a server without a player.
- The Actions tab repeats the same five controls for every command, so it has five rows, not one set per command.
- The findings in each part are as first found; "Fixed tonight" below says which have been changed since.

## Fixed tonight

Each was seen to fail in a test first.

- A race reset page closed and reopened within 30 seconds no longer counts the earlier press.
- The three themed Accessories pages name the slot picture as the file is spelled (not seen in game).
- A pack's `homes` that is not an object is reported; a refused `items` entry changes no slot.
- The old hub's three header buttons and the Accessories page's two headings are translated (pt-BR and es-ES need a
  native speaker).
- Guides: commands do not run from the console, `/hx-named-give-group` asks first, and `docs/api.md` on tracking,
  server rights, gear and the theme.
- `tracking().track` with a contract's id works for a group that is not the selected one.

## Waiting on the owner or the lead

| what | waits for | my pick |
|---|---|---|
| Trork with both forms and the tusks (HX-906 to HX-908) | in-game try | first: every other people waits on it |
| Camp saves, camp wood trade, camp raids, villages (48-block rule), quest reset claim | in-game try | camp saves next, they failed live |
| Character page form button (HX-907) | drawing | states Ready, Waiting, Locked, Refused |
| "Choose one" offer page (HX-902 step 5) | drawing | one card per option, time left, Refuse asks twice |
| Quests page: groups, progress bars, info pane (HX-725) | drawing | draw it with the offer page |
| Race page with Human and Trork (HX-909) | Trork try, then drawing | only those two races |
| Hub move step 4 and the Actions page (HX-839) | drawing, and a several-field form in ControlCore | keep `/hx-hub` until both exist |
| "Change" buttons and Group, Summons, All groups pages | ControlCore 0.30.0 release | push the local branch the day it is out |
| Race traits change how fast a tribe learns (HX-832) | decision | not now: camp members get no race bonuses (decision 115) |
| Learnt tribe jobs (HX-564) | a job that adds something new | wait (decision 70) |
| Creature gear switched on for players (HX-299) | crash test in game | keep off until it passes |
| Two group types such as `a:clan` and `a-clan` share one limit setting | decision | leave: a fix renames settings admins may have set |

## Row counts

| part | rows |
|---|---|
| Commands | 284 |
| Screens and buttons | 425 |
| Settings, permissions, keys, assets and pack types | 294 |
| Public API | 458 |

## Commands

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
|---|---|---|---|---|---|
| /hx-abilities | `/hx-abilities` | Lists available and owned abilities and slots. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-ability-groups | `/hx-ability-groups` (ofatech.helixcore.admin) | Lists ability groups and status. | `AbilityGroupsOffTest#theAdminCommandListsAndSwitches` | not tested | |
| /hx-ability-groups | `/hx-ability-groups --off=Helixcore/Movement` (ofatech.helixcore.admin) | Locks the group server-wide. | `AbilityGroupsOffTest#theAdminCommandListsAndSwitches` | not tested | |
| /hx-ability-groups | `/hx-ability-groups --on=Helixcore/Movement` (ofatech.helixcore.admin) | Unlocks the group server-wide. | `AbilityGroupsOffTest#theAdminCommandListsAndSwitches` | not tested | |
| /hx-ability-groups | `/hx-ability-groups --off=Helixcore --on=Helixcore/Movement` (ofatech.helixcore.admin) | Applies off then on; parent category remains off. | none | not tested | |
| /hx-absent-creatures | `/hx-absent-creatures` (ofatech.helixcore.admin) | Lists absent players' creatures. | `AdoptedCreatureTest#anAdminReleasesAnAbsentPlayersCreatureOnTheSecondUse` | not tested | |
| /hx-absent-release | `/hx-absent-release Ana Tusk` (ofatech.helixcore.admin) | Repeat within 30s to release an offline owner's creature by name. | `AdoptedCreatureTest#anAdminReleasesAnAbsentPlayersCreatureOnTheSecondUse` | not tested | |
| /hx-absent-release | `/hx-absent-release <player-uuid> Tusk` (ofatech.helixcore.admin) | Same release by owner ID. | `AdoptedCreatureTest#anAdminReleasesForAnAbsentOwnerWhateverTheKindSays` | not tested | |
| /hx-accessories | `/hx-accessories` | Opens the accessories page. | none | not tested | |
| /hx-adopt | `/hx-adopt Ana` (ofatech.helixcore.admin) | Aim at creature; preview and repeat within 30s to adopt for Ana. | `AdoptedCreatureTest#aShownCreatureThatChangedIsShownAgainBeforeItIsAdopted` | not tested | |
| /hx-adopt | `/hx-adopt nobody` (ofatech.helixcore.admin) | Aim at creature and confirm to adopt it without an owner. | `AdoptedCreatureTest#theSecondUseCountsOnlyWithin30SecondsAndForTheSameOwner` (preview) | not tested | |
| /hx-adopt | `/hx-adopt <player-uuid>` (ofatech.helixcore.admin) | Aim and confirm adoption for the specified player ID. | none | not tested | |
| /hx-adopted | `/hx-adopted` (ofatech.helixcore.admin) | Lists ownerless adopted creatures. | `AdoptedCreatureTest#anAdminListsAndReleasesTheOwnerlessAskingTwice` | not tested | |
| /hx-adopted-give | `/hx-adopted-give Tusk Bo` (ofatech.helixcore.admin) | Confirms direct transfer to Bo if no player owns it. | `AdoptedCreatureTest#anAdminHandsOverOnlyWhatNoPlayerOwns` (recipient handler) | not tested | |
| /hx-adopted-give | `/hx-adopted-give Tusk "Blue Clan"` (ofatech.helixcore.admin) | Confirms direct transfer to a group. | none | not tested | |
| /hx-adopted-give | `/hx-adopted-give Tusk nobody` (ofatech.helixcore.admin) | Confirms making the group creature ownerless. | rule only: `AdoptedCreatureTest#aModMovesAGroupsCreatureToAPlayerOrToNobody` | not tested | |
| /hx-adopted-give | `/hx-adopted-give Tusk <player-uuid>` (ofatech.helixcore.admin) | Confirms transfer to a player ID, if no player owns it. | none | not tested | |
| /hx-adopted-give | `/hx-adopted-give Tusk <group-id>` (ofatech.helixcore.admin) | Confirms transfer to a group by ID. | none | not tested | |
| /hx-adopted-release | `/hx-adopted-release Tusk` (ofatech.helixcore.admin) | Repeat within 30s to release an ownerless creature. | `AdoptedCreatureTest#anAdminListsAndReleasesTheOwnerlessAskingTwice` | not tested | |
| /hx-adopted-revive | `/hx-adopted-revive Tusk` (ofatech.helixcore.admin) | Immediately revives a dead creature without payment. | `AdoptedCreatureTest#theAdminCommandRevivesOnlyTheDeadAlsoOneOfNobody` | not tested | |
| /hx-afflict | `/hx-afflict <affliction>` (ofatech.helixcore.admin) | Applies the named affliction. | none | not tested | |
| /hx-age | `/hx-age` | Lists ages and current stages. | none | not tested | |
| /hx-age-add | `/hx-age-add <age> 7` (ofatech.helixcore.admin) | Adds seven days to that age. | rule only: `AgingServiceTest#anActionAddsDaysOnlyToAnAgeThatHasBegunAndNeverBelowNothing` | not tested | |
| /hx-age-add | `/hx-age-add <age> -7` (ofatech.helixcore.admin) | Subtracts seven days from that age. | rule only: `AgingServiceTest#anActionAddsDaysOnlyToAnAgeThatHasBegunAndNeverBelowNothing` | not tested | |
| /hx-age-gain | `/hx-age-gain <age> <trait> 1 10` (ofatech.helixcore.admin) | Sets yearly gain and cap. | rule only: `AgingAdminTest#aTraitGainAndCapAreReadAndSet` | not tested | |
| /hx-age-gain | `/hx-age-gain <age> <trait> 0 default` (ofatech.helixcore.admin) | Restores pack gain and cap; ignores gain argument. | rule only: `AgingAdminTest#clearingATraitBringsThePackBack` | not tested | |
| /hx-age-year | `/hx-age-year <age> 10` (ofatech.helixcore.admin) | Sets a year to ten days. | rule only: `AgingAdminTest#anAdminCanSetTheYearLength` | not tested | |
| /hx-age-year | `/hx-age-year <age> default` (ofatech.helixcore.admin) | Restores the pack year length. | rule only: `AgingAdminTest#clearingTheYearLengthBringsThePackBack` | not tested | |
| /hx-area | `/hx-area default 2 5` (ofatech.helixcore.admin) | Saves the wild level range; warns if world is unloaded. | `AreaServiceTest#areaCommandWarnsButSavesAnUnloadedWorld` | not tested | |
| /hx-area-remove | `/hx-area-remove default` (ofatech.helixcore.admin) | Removes the override; any pack range applies. | rule only: `AreaServiceTest#removingAnAdminAreaBringsThePackAreaBack` | not tested | |
| /hx-attr | `/hx-attr <attribute> 1` | Spends one attribute point. | rule only: `SystemServicesTest#attributePointsBuyTraitBonusesAndRanksFollowTheLevel` | not tested | |
| /hx-attribute-max | `/hx-attribute-max <attribute>` (ofatech.helixcore.admin) | Lists what full investment grants. | `AttributeMaximumTest#theCommandListsSetsAndClears` | not tested | |
| /hx-attribute-max | `/hx-attribute-max <attribute> --trait=<trait> --value=3` (ofatech.helixcore.admin) | Sets the trait bonus at maximum investment. | `AttributeMaximumTest#theCommandListsSetsAndClears` | not tested | |
| /hx-attribute-max | `/hx-attribute-max <attribute> --trait=<trait> --value=default` (ofatech.helixcore.admin) | Clears the trait override. | `AttributeMaximumTest#theCommandListsSetsAndClears` | not tested | |
| /hx-attribute-max | `/hx-attribute-max <attribute> --trait=<trait>` (ofatech.helixcore.admin) | Refuses; trait and value must be supplied together. | `AttributeMaximumTest#theCommandListsSetsAndClears` | not tested | |
| /hx-attribute-max | `/hx-attribute-max <attribute> --value=3` (ofatech.helixcore.admin) | Refuses; supply the trait with the value. | none | not tested | |
| /hx-attribute-max | `/hx-attribute-max <unloaded-attribute> --trait=<trait> --value=default` (ofatech.helixcore.admin) | Removes a saved override for an unloaded attribute. | `AttributeMaximumTest#theCommandTakesOutAValueKeptForAPackThatIsNotLoaded` | not tested | |
| /hx-bestiary | `/hx-bestiary` | Says where the Bestiary is in the Guide. | `ControlCoreBestiaryGuideTest#theCommandOpensAnEntryOrSaysWhereTheChapterIs` | not tested | |
| /hx-bestiary | `/hx-bestiary --entry=helixcore:wolf` | Opens the Guide at the wolf entry. | `ControlCoreBestiaryGuideTest#theCommandOpensAnEntryOrSaysWhereTheChapterIs` | not tested | |
| /hx-bestiary-grant | `/hx-bestiary-grant Ana helixcore:wolf seen` (ofatech.helixcore.admin) | Unlocks the entry's seen pages. | `BestiaryServiceTest#theGrantCommandTakesOneEntryOrAllAndCountsWhatChanged` | not tested | |
| /hx-bestiary-grant | `/hx-bestiary-grant Ana helixcore:wolf defeated` (ofatech.helixcore.admin) | Unlocks the entry's defeated pages. | none | not tested | |
| /hx-bestiary-grant | `/hx-bestiary-grant Ana all seen` (ofatech.helixcore.admin) | Marks every entry seen. | `BestiaryServiceTest#theGrantCommandTakesOneEntryOrAllAndCountsWhatChanged` | not tested | |
| /hx-bestiary-grant | `/hx-bestiary-grant Ana all defeated` (ofatech.helixcore.admin) | Marks every entry defeated. | none | not tested | |
| /hx-bestiary-grant | `/hx-bestiary-grant <player-uuid> all seen` (ofatech.helixcore.admin) | Grants seen pages to a player by ID, even offline. | none | not tested | |
| /hx-bestiary-reset | `/hx-bestiary-reset Ana helixcore:wolf` (ofatech.helixcore.admin) | Repeat within 30s to lock the entry again. | `BestiaryServiceTest#theResetCommandLocksOneEntryOrAllThePlayerKnows` (handler) | not tested | |
| /hx-bestiary-reset | `/hx-bestiary-reset Ana all` (ofatech.helixcore.admin) | Repeat within 30s to lock all known entries again. | `BestiaryServiceTest#theResetCommandLocksOneEntryOrAllThePlayerKnows` (handler) | not tested | |
| /hx-bestiary-reset | `/hx-bestiary-reset <player-uuid> all` (ofatech.helixcore.admin) | Confirm to lock all of that player's known entries again. | none | not tested | |
| /hx-bond | `/hx-bond Bo <kind>` | Offers Bo a bond of this kind. | none | not tested | |
| /hx-bond-accept | `/hx-bond-accept` | Accepts an outstanding bond offer. | none | not tested | |
| /hx-bond-age | `/hx-bond-age Bo <kind> 7` (ofatech.helixcore.admin) | Makes the bond seven days older. | none | not tested | |
| /hx-bond-age | `/hx-bond-age Bo <kind> -7` (ofatech.helixcore.admin) | Makes the bond seven days younger. | none | not tested | |
| /hx-bond-break | `/hx-bond-break Bo <kind>` | Repeat within 30s to end this bond. | none | not tested | |
| /hx-bonds | `/hx-bonds` | Lists your bonds and ages. | none | not tested | |
| /hx-buy | `/hx-buy <tree> <node>` | Spends points to buy an available node. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-capture | `/hx-capture` | Captures an eligible creature you killed in the last 30s. | rule only: `SystemServicesTest#aSummonIsCapturedFromAFreshKillOwnedUpToItsMaximumAndCalledOnceEach` | not tested | |
| /hx-choice-clear | `/hx-choice-clear Ana class` (ofatech.helixcore.admin) | Repeat within 30s to clear Ana's saved class. | none | not tested | |
| /hx-choices | `/hx-choices` | Lists unlocked and locked options, and active choices. | none | not tested | |
| /hx-choose | `/hx-choose <option>` | Activates an eligible option. | rule only: `SystemServicesTest#aPlayerHoldsOneOptionPerGroupAndOnlyOnesTheyUnlocked` | not tested | |
| /hx-construct-choose | `/hx-construct-choose Tower` | Selects the saved Tower blueprint. | rule only: `ConstructServiceTest#aPlayerSavesAShapeChoosesItAndTheirPowerBuildsIt` | not tested | |
| /hx-construct-delete | `/hx-construct-delete Tower` | Repeat within 30s to delete Tower. | rule only: `ConstructServiceTest#aPlayerSavesAShapeChoosesItAndTheirPowerBuildsIt` | not tested | |
| /hx-construct-save | `/hx-construct-save Tower 3` | Saves and selects a new construct from blocks ahead. | rule only: `ConstructServiceTest#aPlayerSavesAShapeChoosesItAndTheirPowerBuildsIt` | not tested | |
| /hx-construct-save | `/hx-construct-save Tower 3` | With Tower already saved, repeat within 30s to replace. | rule only: `IrreversibleTest#aCommandThatLosesSomethingOnlySometimesAsksOnlyThen` | not tested | |
| /hx-contract-cancel | `/hx-contract-cancel 1` (CONTRACTS) | List first; confirm request or consent to cancel signed contract. | none | not tested | |
| /hx-contract-collect | `/hx-contract-collect` (CONTRACTS for group items) | Collects group then personal items that fit. | `ContractCommandsTest#collectingSaysWhatIsLeft` | not tested | |
| /hx-contract-delivery | `/hx-contract-delivery Bo Iron:10 Gold:5 3` (CONTRACTS; items enabled) | Offers payment for goods within three days. | `ContractCommandsTest#aDeliveryIsPaidSignedAndBroughtByCommand` | not tested | |
| /hx-contract-delivery | `/hx-contract-delivery Bo Iron:10 Gold:5 3 --group="Blue Clan"` (CONTRACTS; items enabled) | Offers delivery to the named group. | none | not tested | |
| /hx-contract-delivery | `/hx-contract-delivery Bo Iron:10 Gold:5 3 --deposit=Gold:2` (CONTRACTS; items enabled) | Requires a delivery deposit. | `ContractCommandsTest#aDeliveryIsPaidSignedAndBroughtByCommand` | not tested | |
| /hx-contract-delivery | `/hx-contract-delivery Bo Iron:10 Gold:5 3 --deposit=Gold:2 --group="Blue Clan"` (CONTRACTS; items enabled) | Offers named group delivery with deposit. | none | not tested | |
| /hx-contract-end | `/hx-contract-end 1` (ofatech.helixcore.admin) | List first; confirm cancellation and return of escrow. | `ContractAdminTest#anAdminEndsTheContractTheyWereShown` (handler) | not tested | |
| /hx-contract-fighters | `/hx-contract-fighters Bo Cy 3 Gold:5 3` (CONTRACTS; items enabled) | Offers payment to defeat three members of Cy's main group. | `ContractCommandsTest#theTargetOfHiredFightersSeesAndHearsNothing` | not tested | |
| /hx-contract-fighters | `/hx-contract-fighters Bo Cy 3 Gold:5 3 --group="Blue Clan"` (CONTRACTS; items enabled) | Hires the named group. | none | not tested | |
| /hx-contract-fighters | `/hx-contract-fighters Bo Cy 3 Gold:5 3 --deposit=Gold:2` (CONTRACTS; items enabled) | Requires a fighters deposit. | none | not tested | |
| /hx-contract-fighters | `/hx-contract-fighters Bo Cy 3 Gold:5 3 --group="Blue Clan" --deposit=Gold:2` (CONTRACTS; items enabled) | Hires named group with deposit. | none | not tested | |
| /hx-contract-handin | `/hx-contract-handin 1` (CONTRACTS) | List first; confirm delivery of the held stack. | `ContractCommandsTest#aDeliveryIsPaidSignedAndBroughtByCommand` (handler) | not tested | |
| /hx-contract-peace | `/hx-contract-peace Bo 3` (CONTRACTS) | Offers three days of non-aggression. | `ContractCommandsTest#signingShowsTheTermsAndBothWaysAroundThemFirst` | not tested | |
| /hx-contract-peace | `/hx-contract-peace Bo 3 --group="Blue Clan"` (CONTRACTS) | Offers it to the named group. | none | not tested | |
| /hx-contract-peace | `/hx-contract-peace Bo 3 --deposit=Gold:10` (CONTRACTS; items enabled) | Pledges your group's deposit. | none | not tested | |
| /hx-contract-peace | `/hx-contract-peace Bo 3 --theirs=Gold:10` (CONTRACTS; items enabled) | Requires their group's deposit. | none | not tested | |
| /hx-contract-peace | `/hx-contract-peace Bo 3 --group="Blue Clan" --deposit=Gold:10 --theirs=Gold:10` (CONTRACTS; items enabled) | Offers named group peace with deposits on both sides. | none | not tested | |
| /hx-contract-peace | `/hx-contract-peace Bo 3 --deposit=Gold:10 --theirs=Gold:10` (CONTRACTS; items enabled) | Offers main group peace with deposits on both sides. | `ContractCommandsTest#collectingSaysWhatIsLeft` (setup) | not tested | |
| /hx-contract-peace | `/hx-contract-peace Bo 3 --group="Blue Clan" --deposit=Gold:10` (CONTRACTS; items enabled) | Offers named group peace with your deposit. | none | not tested | |
| /hx-contract-peace | `/hx-contract-peace Bo 3 --group="Blue Clan" --theirs=Gold:10` (CONTRACTS; items enabled) | Offers named group peace with their deposit. | none | not tested | |
| /hx-contract-sign | `/hx-contract-sign 1` (CONTRACTS) | List first; preview terms and repeat within 30s to sign. | `ContractCommandsTest#signingShowsTheTermsAndBothWaysAroundThemFirst` | not tested | |
| /hx-contract-withdraw | `/hx-contract-withdraw 1` (CONTRACTS) | List first; confirm withdrawal or rejection of unsigned offer. | `ContractCommandsTest#collectingSaysWhatIsLeft` | not tested | |
| /hx-contracts | `/hx-contracts` (group member) | Lists selected group's contracts and progress. | `ContractCommandsTest#signingShowsTheTermsAndBothWaysAroundThemFirst` | not tested | |
| /hx-contracts-all | `/hx-contracts-all` (ofatech.helixcore.admin) | Lists all numbered open contracts. | `ContractAdminTest#anAdminEndsTheContractTheyWereShown` | not tested | |
| /hx-creatures-forget | `/hx-creatures-forget Ana` (ofatech.helixcore.admin) | Repeat within 30s to erase Ana's creature memories and rivals. | none | not tested | |
| /hx-creatures-forget | `/hx-creatures-forget <player-uuid>` (ofatech.helixcore.admin) | Same for an offline player by ID. | none | not tested | |
| /hx-cure | `/hx-cure <affliction>` (ofatech.helixcore.admin) | Removes the named affliction. | none | not tested | |
| /hx-date | `/hx-date` | Shows calendar date; otherwise world day, or unknown date. | none | not tested | |
| /hx-discover | `/hx-discover <place>` (ofatech.helixcore.admin) | Marks a waypoint found. | rule only: `DuelServiceTest#aPlaceIsTravelledToOnceFoundForItsFeeAndOnlyAJourneyThatBeganIsPaidFor` | not tested | |
| /hx-duel | `/hx-duel Bo` | Challenges online Bo to a nonlethal duel. | rule only: `DuelServiceTest#aDuelIsAgreedSoftensOnlyTheBlowThatWouldKillAndNamesAWinner` | not tested | |
| /hx-duel-accept | `/hx-duel-accept` | Accepts an outstanding challenge. | rule only: `DuelServiceTest#aDuelIsAgreedSoftensOnlyTheBlowThatWouldKillAndNamesAWinner` | not tested | |
| /hx-duel-yield | `/hx-duel-yield` | Concedes the current duel. | rule only: `DuelServiceTest#aNoticeThatFailsCostsTheDuelNeitherItsOtherNoticeNorItsSignals` | not tested | |
| /hx-encounter-start | `/hx-encounter-start <encounter>` (ofatech.helixcore.encounters) | Starts it where you stand. | `EncounterCommandsTest#startingPutsItWhereTheAdminStands` | not tested | |
| /hx-encounter-stop | `/hx-encounter-stop 1` (ofatech.helixcore.encounters) | List first; repeat within 30s to stop and remove its spawns. | `EncounterCommandsTest#stoppingEndsTheOneThatWasShown` (handler) | not tested | |
| /hx-encounters | `/hx-encounters` (ofatech.helixcore.encounters) | Lists startable and numbered running encounters. | `EncounterCommandsTest#theListNumbersWhatRuns` | not tested | |
| /hx-energy | `/hx-energy <energy> 5` (ofatech.helixcore.admin) | Adjusts the energy by five. | none | not tested | |
| /hx-energy | `/hx-energy <energy> -5` (ofatech.helixcore.admin) | Adjusts the energy by minus five. | none | not tested | |
| /hx-equip | `/hx-equip ring 1` | Equips the held item in ring slot one. | none | not tested | |
| /hx-faction | `/hx-faction` (group member) | Shows selected group's faction and offers. | `FactionCommandsTest#theFactionIsShownWithItsLeadAndGroups` | not tested | |
| /hx-faction-accept | `/hx-faction-accept Bo` (owner or RELATIONS) | Previews what ends; repeat within 30s to join. | `FactionCommandsTest#joiningSaysWhatEndsAndIsDoneTheSecondTime` | not tested | |
| /hx-faction-accept | `/hx-faction-accept Bo --group="Blue Clan"` (owner or RELATIONS) | Previews and accepts the named group's faction offer. | none | not tested | |
| /hx-faction-end | `/hx-faction-end Alliance` (ofatech.helixcore.admin) | Previews which wars end; repeat to end faction. | `FactionCommandsTest#anAdminIsToldWhichWarsEndBeforeAFactionIsEnded` | not tested | |
| /hx-faction-invite | `/hx-faction-invite Bo Alliance` (owner or RELATIONS) | Invites Bo's main group; founds a faction if needed. | `FactionCommandsTest#joiningSaysWhatEndsAndIsDoneTheSecondTime` (setup) | not tested | |
| /hx-faction-invite | `/hx-faction-invite Bo Alliance --group="Blue Clan"` (owner or RELATIONS) | Invites Bo's named group. | none | not tested | |
| /hx-faction-lead | `/hx-faction-lead "Blue Clan"` (leading group: owner or RELATIONS) | Repeat within 30s to hand over the lead. | `FactionCommandsTest#theLeadRemovesAndHandsOverByGroupName` (handler) | not tested | |
| /hx-faction-leave | `/hx-faction-leave` (owner or RELATIONS) | Previews consequences; confirm to leave. | `FactionCommandsTest#leavingAsksFirstAndSaysThatTheFactionEnds` | not tested | |
| /hx-faction-remove | `/hx-faction-remove "Blue Clan"` (leading group: owner or RELATIONS) | Repeat within 30s to remove the named group. | `FactionCommandsTest#theLeadRemovesAndHandsOverByGroupName` (handler) | not tested | |
| /hx-fit | `/hx-fit ring` (ofatech.helixcore.admin) | Allows the held item in ring slots until restart. | none | not tested | |
| /hx-flag | `/hx-flag example on` (ofatech.helixcore.admin) | Sets the flag; any word other than off sets it. | none | not tested | |
| /hx-flag | `/hx-flag example off` (ofatech.helixcore.admin) | Clears the flag. | none | not tested | |
| /hx-flags | `/hx-flags` | Lists the server's set flags. | none | not tested | |
| /hx-form | `/hx-form <form>` (ofatech.helixcore.admin) | Enters the named form. | none | not tested | |
| /hx-form | `/hx-form none` (ofatech.helixcore.admin) | Leaves the current form. | none | not tested | |
| /hx-gear-collect | `/hx-gear-collect` | Lists ended creatures with waiting gear. | `GearCommandsTest#collectWithBlankArgumentListsWaitingCreatures` | not tested | |
| /hx-gear-collect | `/hx-gear-collect --creature=Tusk` | Collects waiting gear by name. | `GearCommandsTest#theOwnerCollectsFromAnEndedCreatureByName` | not tested | |
| /hx-gear-collect | `/hx-gear-collect --creature=<short-id>` | Collects waiting gear by short ID. | `GearCommandsTest#theLastLeaderOfADisbandedGroupCollectsByShortId` | not tested | |
| /hx-gear-give | `/hx-gear-give Tusk` (gear enabled; CREATURES for group pet) | Gives held item as base gear to a living creature. | `GearCommandsTest#aGiveThatWorksAndATakeThatWorks` | not tested | |
| /hx-gear-list | `/hx-gear-list Tusk` (CREATURES for group pet) | Shows numbered gear. | `GearCommandsTest#listNumbersItemsAndTakeUsesTheShownNumber` | not tested | |
| /hx-gear-take | `/hx-gear-take Tusk 1` (CREATURES for group pet) | List gear first; takes the shown item back. | `GearCommandsTest#listNumbersItemsAndTakeUsesTheShownNumber` | not tested | |
| /hx-gene-express | `/hx-gene-express helixcore:trork active` (ofatech.helixcore.admin) | Makes a carried gene active. | rule only: `GeneticsServiceTest#awakeningADormantGeneChangesTheSpeciesWithoutChangingTheDna` | not tested | |
| /hx-gene-express | `/hx-gene-express helixcore:trork dormant` (ofatech.helixcore.admin) | Makes a carried gene dormant. | none | not tested | |
| /hx-gene-express | `/hx-gene-express helixcore:trork suppressed` (ofatech.helixcore.admin) | Suppresses a carried gene. | `HelixCommandsTest#genesAreSwitchedAndRewrittenByCommand` | not tested | |
| /hx-gene-mutate | `/hx-gene-mutate <gene> <first> <second>` (ofatech.helixcore.admin) | Rewrites both alleles. | `HelixCommandsTest#genesAreSwitchedAndRewrittenByCommand` | not tested | |
| /hx-gene-restore | `/hx-gene-restore Ana` (ofatech.helixcore.admin) | Restores Ana's pre-radiation genes. | rule only: `GeneticsServiceTest#radiationSwapsOneAlleleOfACarriedGeneThatAllowsItAndACureRestoresTheFirstPair` | not tested | |
| /hx-gene-restore | `/hx-gene-restore <player-uuid>` (ofatech.helixcore.admin) | Restores pre-radiation genes for that player ID. | rule only: `GeneticsServiceTest#radiationSwapsOneAlleleOfACarriedGeneThatAllowsItAndACureRestoresTheFirstPair` | not tested | |
| /hx-gene-reveal | `/hx-gene-reveal <gene>` (ofatech.helixcore.admin) | Reveals a carried gene; refuses an absent gene. | `HelixCommandsTest#genesAreSwitchedAndRewrittenByCommand` (absent) | not tested | |
| /hx-genome | `/hx-genome` | Lists known genes, alleles and expression. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-grant | `/hx-grant helixcore:sense-life` (ofatech.helixcore.admin) | Grants the ability. | `HelixCommandsTest#theModeCommandGoesRoundTheModesOfAnOwnedAbility` | not tested | |
| /hx-group | `/hx-group` | Lists your groups, main and selected. | none | not tested | |
| /hx-group-accept | `/hx-group-accept` | Joins the group that invited you. | rule only: `GroupRulesTest#anExileCannotComeBackUntilTheBanEndsAndIsNotToldWhy` | not tested | |
| /hx-group-ally | `/hx-group-ally Bo` (owner or RELATIONS) | Offers an alliance or accepts the matching offer. | `DiplomacyCommandsTest#theOnlyOfferIsAcceptedWhicheverGroupItCameFrom` | not tested | |
| /hx-group-ally | `/hx-group-ally Bo --group="Blue Clan"` (owner or RELATIONS) | Offers or accepts with the named group. | `DiplomacyCommandsTest#anotherGroupCanBeNamed` | not tested | |
| /hx-group-approve | `/hx-group-approve Bo` (owner or ANSWER) | Accepts Bo's request for the selected group. | rule only: `GroupRulesTest#anInvitationRunsOutAndAnOpenGroupTakesRequests` | not tested | |
| /hx-group-create | `/hx-group-create "Red Clan"` | Founds a group. | none | not tested | |
| /hx-group-demote | `/hx-group-demote Bo` (owner or RANKS) | Demotes Bo one rank. | rule only: `GroupPermissionTest#nobodyActsOnAnEqualOrHigherRank` | not tested | |
| /hx-group-disband | `/hx-group-disband` (group owner) | Preview, then confirm to disband. | `WarCommandsTest#disbandingAsksFirstAndTellsWhatElseEnds` | not tested | |
| /hx-group-exile | `/hx-group-exile Bo` (owner or KICK) | Repeat within 30s to remove and bar Bo for a week. | rule only: `GroupRulesTest#anExileCannotComeBackUntilTheBanEndsAndIsNotToldWhy` | not tested | |
| /hx-group-hide | `/hx-group-hide "Red Clan"` | Hides eligible secret-group membership. | `FactionCommandsTest#aHiddenMembershipIsShownOnlyAfterAWarning` | not tested | |
| /hx-group-invite | `/hx-group-invite Bo` (owner or INVITE) | Invites online Bo to selected group for a minute. | rule only: `GroupRulesTest#anInvitationRunsOutAndAnOpenGroupTakesRequests` | not tested | |
| /hx-group-kick | `/hx-group-kick Bo` (owner or KICK) | Repeat within 30s to remove Bo. | `IrreversibleTest#theSecondUseSoonEnoughActsAndSaysFirstWhatWouldHappen` (guard only) | not tested | |
| /hx-group-leave | `/hx-group-leave` | Repeat within 30s to leave the selected group. | `WarCommandsTest#leavingAsksFirstAndForTheSameGroup` | not tested | |
| /hx-group-main | `/hx-group-main "Red Clan"` | Makes the group main, subject to cooldown. | none | not tested | |
| /hx-group-main | `/hx-group-main "Night Coven"` | For a hidden group, warns; repeat within 30s to make main and reveal membership. | `FactionCommandsTest#aHiddenMembershipIsShownOnlyAfterAWarning` | not tested | |
| /hx-group-main-for | `/hx-group-main-for Bo "Red Clan"` (ofatech.helixcore.admin) | Changes online Bo's main group without cooldown. | none | not tested | |
| /hx-group-main-for | `/hx-group-main-for Bo "Night Coven"` (ofatech.helixcore.admin) | Refuses if Bo's membership in that group is hidden. | rule only: `HiddenMembershipTest#anAdminCannotMakeAHiddenGroupTheMainOne` | not tested | |
| /hx-group-neutral | `/hx-group-neutral Bo` (owner or RELATIONS) | Confirm to end the relationship or retract an offer. | `WarCommandsTest#neutralAsksFirstAndForTheSameGroup` | not tested | |
| /hx-group-neutral | `/hx-group-neutral Bo --group="Blue Clan"` (owner or RELATIONS) | Confirms against the named group. | none | not tested | |
| /hx-group-open | `/hx-group-open on` (owner or EDIT) | Opens selected group to requests. | rule only: `GroupRulesTest#anInvitationRunsOutAndAnOpenGroupTakesRequests` | not tested | |
| /hx-group-open | `/hx-group-open off` (owner or EDIT) | Stops requests; any value except exact on closes. | none | not tested | |
| /hx-group-partner | `/hx-group-partner Bo` (owner or RELATIONS) | Offers a partnership or accepts theirs. | `WarCommandsTest#takingAnOfferBackAsksFirst` (offer exercised) | not tested | |
| /hx-group-partner | `/hx-group-partner Bo --group="Blue Clan"` (owner or RELATIONS) | Offers or accepts with the named group. | none | not tested | |
| /hx-group-peace | `/hx-group-peace Bo` (owner or RELATIONS) | Offers peace or accepts theirs. | `WarCommandsTest#everyAnswerNamesBothGroups` (reply) | not tested | |
| /hx-group-peace | `/hx-group-peace Bo --group="Blue Clan"` (owner or RELATIONS) | Offers or accepts peace with the named group. | none | not tested | |
| /hx-group-promote | `/hx-group-promote Bo` (owner or RANKS) | Promotes Bo one rank. | rule only: `GroupMembershipTest#theOwnerOfTwoGroupsActsOnTheOneNamed` | not tested | |
| /hx-group-request | `/hx-group-request Bo` | Requests to join Bo's open group. | rule only: `GroupRulesTest#anInvitationRunsOutAndAnOpenGroupTakesRequests` | not tested | |
| /hx-group-rival | `/hx-group-rival Bo` (owner or RELATIONS) | Declares Bo's main group a rival. | `WarCommandsTest#everyAnswerNamesBothGroups` | not tested | |
| /hx-group-rival | `/hx-group-rival Bo --group="Blue Clan"` (owner or RELATIONS) | Declares the named group a rival. | `WarCommandsTest#anotherGroupCanBeNamed` | not tested | |
| /hx-group-select | `/hx-group-select "Red Clan"` | Selects one of your groups. | rule only: `GroupMembershipTest#theSelectionFallsBackToTheMainGroup` | not tested | |
| /hx-group-show | `/hx-group-show "Red Clan"` | Repeat within 30s to reveal membership. | `FactionCommandsTest#aHiddenMembershipIsShownOnlyAfterAWarning` | not tested | |
| /hx-group-transfer | `/hx-group-transfer Bo` (group owner) | Repeat within 30s to transfer ownership to Bo. | rule only: `GroupMembershipTest#theOwnerOfTwoGroupsActsOnTheOneNamed` | not tested | |
| /hx-group-unally | `/hx-group-unally Bo` (owner or RELATIONS) | Confirm to end the alliance or withdraw the offer. | `DiplomacyCommandsTest#endingAnAllianceFollowsTheSameRule` | not tested | |
| /hx-group-unally | `/hx-group-unally Bo --group="Blue Clan"` (owner or RELATIONS) | Confirms against the named group. | `DiplomacyCommandsTest#endingAnAllianceFollowsTheSameRule` | not tested | |
| /hx-group-war | `/hx-group-war Bo` (owner or RELATIONS; wars enabled) | Preview, then repeat within 30s to declare war. | `WarCommandsTest#declaringWarNeedsTheCommandTwice` | not tested | |
| /hx-group-war | `/hx-group-war Bo --group="Blue Clan"` (owner or RELATIONS; wars enabled) | Preview and declare against the named group. | none | not tested | |
| /hx-group-why | `/hx-group-why Bo` | Explains whether you can hurt each other and why. | `WarCommandsTest#whyNamesTheRule` | not tested | |
| /hx-heir | `/hx-heir Ana Bo` (ofatech.helixcore.admin) | Repeat within 30s to receive child DNA from two online players. | `HelixCommandsTest#genesPassToAnotherPlayerAndAChildMixesTwoPlayers` (handler) | not tested | |
| /hx-home | `/hx-home` | Describes your homes and the room you are in. | none | not tested | |
| /hx-home-beds | `/hx-home-beds Bed` (ofatech.helixcore.admin) | Sets block-ID matching word for home beds. | none | not tested | |
| /hx-home-beds | `/hx-home-beds none` (ofatech.helixcore.admin) | Turns home finding off. | none | not tested | |
| /hx-home-invite | `/hx-home-invite Bo` | Invites online Bo into your homes. | none | not tested | |
| /hx-home-uninvite | `/hx-home-uninvite Bo` | Removes Bo's invitation. | none | not tested | |
| /hx-hub | `/hx-hub` | Opens the shared hub. | none | not tested | |
| /hx-human | `/hx-human` | Toggles race and human-like forms after Heritage unlock. | `HeritageTest#theNodeOpensTheHumanFormAndTheCommandSaysWhyNot` | not tested | |
| /hx-info | `/hx-info Bo` | Shows online Bo's public race, level, groups and standings. | none | not tested | |
| /hx-item-moves | `/hx-item-moves` (ofatech.helixcore.admin) | Lists unresolved item moves and bag evidence. | `ContractAdminTest#anUnknownMoveIsSettledOnTheSecondUseAfterAWarning` | not tested | |
| /hx-item-moves | `/hx-item-moves` (ofatech.helixcore.admin) | When gear is stuck in transit, lists that move too. | `ContractAdminTest#gearMovesAreListedByTheAdmin` | not tested | |
| /hx-item-settle | `/hx-item-settle 1 moved` (ofatech.helixcore.admin) | List first; repeat to settle as moved if bag evidence allows. | `ContractAdminTest#anUnknownMoveIsSettledOnTheSecondUseAfterAWarning` | not tested | |
| /hx-item-settle | `/hx-item-settle 1 not-moved` (ofatech.helixcore.admin) | List first; repeat to settle as not moved if evidence allows. | `ContractAdminTest#theOtherAnswerPutsItBackInTheBagsHands` | not tested | |
| /hx-level | `/hx-level` | Shows level, XP, rank and attributes. | none | not tested | |
| /hx-lineage | `/hx-lineage` | Shows your sire and the players you sired. | none | not tested | |
| /hx-lineage-of | `/hx-lineage-of Ana` (ofatech.helixcore.admin) | Shows online Ana's lineage. | none | not tested | |
| /hx-lineage-of | `/hx-lineage-of <player-uuid>` (ofatech.helixcore.admin) | Shows the saved player's lineage. | none | not tested | |
| /hx-mode | `/hx-mode <owned-multimode-ability>` | Cycles to the next mode. | `HelixCommandsTest#theModeCommandGoesRoundTheModesOfAnOwnedAbility` | not tested | |
| /hx-named | `/hx-named` | Lists named and adopted creatures and remaining unnamed counts. | `AdoptedCreatureTest#eachCreatureCardSaysHowItIsAndWhere` | not tested | |
| /hx-named-accept | `/hx-named-accept Ana` | Accepts Ana's personal offer. | `AdoptedCreatureTest#aGiftToAPlayerIsAskedTwiceAndThenAccepted` | not tested | |
| /hx-named-accept | `/hx-named-accept Ana` (CREATURES for group offer) | Accepts Ana's offer on behalf of your group. | rule only: `AdoptedCreatureTest#aMemberGivesToTheGroupAndOnlyAHolderAccepts` | not tested | |
| /hx-named-away | `/hx-named-away "Old Rex"` | Sends the named creature away; an adopted body may need confirmation. | `AdoptedCreatureTest#sendingAwayAndReleasingAskTwiceAndSayWhatIsLost` | not tested | |
| /hx-named-call | `/hx-named-call "Old Rex"` | Calls a named summon or adopted creature; confirms if replacing a remote body. | `NamedSummonTest#theCommandsNameCallRenameAndSendAway` | not tested | |
| /hx-named-give | `/hx-named-give Tusk Bo` | Repeat within 30s to offer an adopted creature to Bo. | `AdoptedCreatureTest#aGiftToAPlayerIsAskedTwiceAndThenAccepted` | not tested | |
| /hx-named-give-group | `/hx-named-give-group Tusk "Red Clan"` | Repeat within 30s to make a group offer. | none | not tested | |
| /hx-named-give-group | `/hx-named-give-group Tusk <group-id>` | Repeat within 30s to offer to your group by ID. | none | not tested | |
| /hx-named-order | `/hx-named-order "Old Rex" follow` | Orders a living, out creature to follow. | rule only: `AdoptedCreatureTest#anAdoptedCreatureTakesOrdersButWillNotGuard` | not tested | |
| /hx-named-order | `/hx-named-order "Old Rex" stay` | Orders the creature to stay. | `NamedSummonTest#theCommandTakesAnOrderByItsWordInAnyCase` | not tested | |
| /hx-named-order | `/hx-named-order "Old Rex" wander` | Orders the creature to wander. | none | not tested | |
| /hx-named-order | `/hx-named-order "Old Rex" protect` | Orders a creature that can guard to protect. | none | not tested | |
| /hx-named-order | `/hx-named-order "Old Rex" none` | Clears the current order. | none | not tested | |
| /hx-named-release | `/hx-named-release Rex` | Repeat within 30s; removes name and returns summon to unnamed stock. | `NamedSummonTest#aConfirmationLastsThirtySeconds` | not tested | |
| /hx-named-release | `/hx-named-release Tusk` | For an adopted creature, confirm to release it as wild. | `AdoptedCreatureTest#sendingAwayAndReleasingAskTwiceAndSayWhatIsLost` | not tested | |
| /hx-named-rename | `/hx-named-rename "Old Rex" Rex` | Renames the creature Rex. | `NamedSummonTest#theCommandsNameCallRenameAndSendAway` | not tested | |
| /hx-named-revive | `/hx-named-revive Tusk` (CREATURES for group pet) | Shows price; repeat within 30s to pay and revive. | `AdoptedCreatureTest#theCommandSaysThePriceAndPaysOnlyOnTheSecondUse` | not tested | |
| /hx-offer | `/hx-offer` | Shows the open choice and numbered options. | `OfferCommandsTest#theShippedOfferShowsThreeBuiltInPowersAndTellsThePlayer` | not tested | |
| /hx-offer | `/hx-offer --pick=2` | Accepts the second option. | `OfferCommandsTest#pickTakesTheNumberFromTheOfferOpenNow` | not tested | |
| /hx-offer | `/hx-offer --refuse=yes` | Declines the open choice. | `OfferCommandsTest#onlyYesRefuses` | not tested | |
| /hx-offer | `/hx-offer --pick=1 --refuse=yes` | Refuses to combine picking and declining. | `OfferCommandsTest#onlyYesRefuses` | not tested | |
| /hx-offer-give | `/hx-offer-give Ana helixcore:random-power` (ofatech.helixcore.admin) | Gives Ana a randomized built-in power offer. | `OfferCommandsTest#theShippedOfferShowsThreeBuiltInPowersAndTellsThePlayer` | not tested | |
| /hx-offer-give | `/hx-offer-give <player-uuid> helixcore:random-power` (ofatech.helixcore.admin) | Queues the offer for an offline player. | `OfferCommandsTest#anOfferGivenToSomeoneAwayIsToldWhenTheyJoin` | not tested | |
| /hx-partners | `/hx-partners assist` | Orders active partners to assist. | rule only: `SystemServicesTest#aPartnerGivesToItsOwnerWhileOutCostsUpkeepAndLeavesWhenItCannotBePaid` | not tested | |
| /hx-partners | `/hx-partners passive` | Orders active partners to be passive. | rule only: `SystemServicesTest#aPartnerGivesToItsOwnerWhileOutCostsUpkeepAndLeavesWhenItCannotBePaid` | not tested | |
| /hx-partners | `/hx-partners recall` | Calls active partners back. | rule only: `SystemServicesTest#aPartnerGivesToItsOwnerWhileOutCostsUpkeepAndLeavesWhenItCannotBePaid` | not tested | |
| /hx-places | `/hx-places` | Lists found waypoints. | none | not tested | |
| /hx-points | `/hx-points 2` (ofatech.helixcore.admin) | Adds two skill points. | `HelixCommandsTest#wrongNumbersAreAnsweredNotThrown` (invalid input only) | not tested | |
| /hx-quest-claim | `/hx-quest-claim <finished-quest>` | Claims a finished quest. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-quest-start | `/hx-quest-start <quest>` | Starts an eligible quest. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-quests | `/hx-quests` | Lists quest progress and claim state. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-race | `/hx-race helixcore:trork` (ofatech.helixcore.admin) | Repeat within 30s to restart DNA as Trork. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` (handler) | not tested | |
| /hx-race-pick | `/hx-race-pick` | Opens race picker if DNA is unpicked; otherwise refuses. | `RacePickWiringTest#theCommandRefusesACharacterWithDnaBeforeItOpensThePicker` (wiring) | not tested | |
| /hx-races | `/hx-races` | Lists registered race IDs. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-read | `/hx-read` | With a held scroll, learns or uses its power. | none | not tested | |
| /hx-read | `/hx-read` | With a race-reset item, uses it and opens the picker. | none | not tested | |
| /hx-refresh | `/hx-refresh` (ofatech.helixcore.admin) | Clears cooldowns and daily ability limits. | rule only: `AbilityServiceTest#aRefreshEndsTheCooldownAndTheDailyCount` | not tested | |
| /hx-respec | `/hx-respec <tree>` (ofatech.helixcore.admin) | Repeat within 30s to refund the tree's bought nodes. | none | not tested | |
| /hx-reveal | `/hx-reveal <tree> <node>` (ofatech.helixcore.admin) | Reveals a hidden skill node. | none | not tested | |
| /hx-revoke | `/hx-revoke helixcore:sense-life` (ofatech.helixcore.admin) | Repeat within 30s to revoke the grant. | rule only: `AbilityServiceTest#revokingAnAbilityEmptiesItsSlotAndTurnsItsToggleOff` | not tested | |
| /hx-rival-end | `/hx-rival-end 1` (ofatech.helixcore.rivals) | List first; repeat within 30s to end the rival. | `RivalCommandsTest#aNumberMeansTheRivalThatWasShown` (handler) | not tested | |
| /hx-rival-send | `/hx-rival-send 1` (ofatech.helixcore.rivals) | List first; sends the rival to its player now. | `RivalCommandsTest#aNumberMeansTheRivalThatWasShown` | not tested | |
| /hx-rivals | `/hx-rivals` (ofatech.helixcore.rivals) | Lists numbered rivals. | `RivalCommandsTest#theListNumbersEveryRival` | not tested | |
| /hx-rivals-forget | `/hx-rivals-forget Ana` (ofatech.helixcore.rivals) | Repeat within 30s to end all Ana's rivals. | `RivalCommandsTest#forgettingEndsAllRivalsOfAPlayer` (handler) | not tested | |
| /hx-rivals-forget | `/hx-rivals-forget <player-uuid>` (ofatech.helixcore.rivals) | Same for an offline player by ID. | none | not tested | |
| /hx-shop | `/hx-shop` | Lists stock, IDs and prices. | none | not tested | |
| /hx-shop-buy | `/hx-shop-buy <offer>` | Buys the offer if eligible and affordable. | rule only: `SystemServicesTest#theShopTakesThePriceOnceAndRefusesWhoCannotPay` | not tested | |
| /hx-skills | `/hx-skills` | Lists skill points, trees, costs and bought nodes. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-slot | `/hx-slot 1 helixcore:sense-life` | Slots an owned ability. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-spell | `/hx-spell <element> <shape> 1` | Composes a spell from learned parts. | none | not tested | |
| /hx-spell-parts | `/hx-spell-parts` | Lists learned spell elements and shapes. | none | not tested | |
| /hx-standing | `/hx-standing <standing> 5` (ofatech.helixcore.admin) | Raises the standing by five. | none | not tested | |
| /hx-standing | `/hx-standing <standing> -5` (ofatech.helixcore.admin) | Lowers the standing by five. | none | not tested | |
| /hx-status | `/hx-status` | Lists species, traits, accessible energies and looks. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-summon | `/hx-summon <owned-summon>` | Calls a summon of that kind. | rule only: `NamedSummonTest#sendingAllAwaySaysWhetherAnyWasOut` | not tested | |
| /hx-summon | `/hx-summon none` | Dismisses your unnamed active summons. | rule only: `NamedSummonTest#sendingAllAwaySaysWhetherAnyWasOut` | not tested | |
| /hx-summon-give | `/hx-summon-give <summon>` (ofatech.helixcore.admin) | Grants one summon of that kind. | rule only: `SystemServicesTest#aSummonIsCapturedFromAFreshKillOwnedUpToItsMaximumAndCalledOnceEach` | not tested | |
| /hx-summon-name | `/hx-summon-name <summon> "Old Rex"` | Names one unnamed summon of this kind. | `NamedSummonTest#theCommandsNameCallRenameAndSendAway` | not tested | |
| /hx-summon-name-reset | `/hx-summon-name-reset Ana Rex` (ofatech.helixcore.admin) | Confirm to remove the summon name; logs the action. | `NamedSummonTest#anAdminsResetIsLogged` | not tested | |
| /hx-summon-name-reset | `/hx-summon-name-reset <player-uuid> Rex` (ofatech.helixcore.admin) | Confirm to remove the named summon's name for the specified player ID. | none | not tested | |
| /hx-summons | `/hx-summons` | Lists owned summon kinds and counts. | none | not tested | |
| /hx-theme | `/hx-theme grimoire` (ofatech.helixcore.admin + ControlCore admin) | Saves ControlCore's grimoire default look. | `HudLooksTest#theCommandSavesControlCoresIdForTheActingAdmin` | not tested | |
| /hx-theme | `/hx-theme bloodmoon` (ofatech.helixcore.admin + ControlCore admin) | Saves ControlCore's bloodmoon default look. | `HudLooksTest#theCommandSavesControlCoresIdForTheActingAdmin` | not tested | |
| /hx-theme | `/hx-theme azure` (ofatech.helixcore.admin + ControlCore admin) | Saves ControlCore's azure default look. | `HudLooksTest#theCommandSavesControlCoresIdForTheActingAdmin` | not tested | |
| /hx-track | `/hx-track <quest-id>` | Tracks a started quest by ID. | `TrackerTest#theCommandTakesTheQuestIdOrTheName` | not tested | |
| /hx-track | `/hx-track "<quest title>"` | Tracks a started quest by title. | `TrackerTest#theCommandTakesTheQuestIdOrTheName` | not tested | |
| /hx-track | `/hx-track contract:<group-id>:<contract-id>` | Tracks a running group contract. | rule only: `TrackerTest#aContractThatEndsLeavesTheBox` | not tested | |
| /hx-track | `/hx-track "<contract title>"` | Tracks a running group contract by title. | none | not tested | |
| /hx-track | `/hx-track quest:<quest-id>` | Tracks the started quest by fully qualified goal ID. | none | not tested | |
| /hx-train | `/hx-train <drill>` | Opens the drill. | none | not tested | |
| /hx-trait | `/hx-trait <trait> 2.5` (ofatech.helixcore.admin) | Sets a session trait bonus. | `HelixCommandsTest#anAdminTraitBonusIsSetAndTakenAway` | not tested | |
| /hx-trait | `/hx-trait <trait> 0` (ofatech.helixcore.admin) | Clears the session trait bonus. | `HelixCommandsTest#anAdminTraitBonusIsSetAndTakenAway` | not tested | |
| /hx-transmit | `/hx-transmit Bo <carried-gene>` (ofatech.helixcore.admin) | Repeat within 30s to transmit to online Bo. | `HelixCommandsTest#genesPassToAnotherPlayerAndAChildMixesTwoPlayers` (handler) | not tested | |
| /hx-travel | `/hx-travel <found-place>` | Travels to a discovered waypoint if allowed. | rule only: `DuelServiceTest#aPlaceIsTravelledToOnceFoundForItsFeeAndOnlyAJourneyThatBeganIsPaidFor` | not tested | |
| /hx-tribe-befriend | `/hx-tribe-befriend` (CREATURES) | Ties the selected group to this camp for 20 berries. | rule only: `CampTiesTest#aHolderInTheCampPaysTwentyBerriesIntoItsStore` | not tested | |
| /hx-tribe-found | `/hx-tribe-found` (ofatech.helixcore.admin) | Starts founding a Trork camp at your location. | rule only: `FoundingTest#anAdminFoundsOnOldLandWithAirOnlyEvenWithNewCampsOff` | not tested | |
| /hx-tribe-found | `/hx-tribe-found --kind=<loaded-kind>` (ofatech.helixcore.admin) | Starts founding a camp of the named kind here. | rule only: `FoundingTest#aModsKindIsFoundedUnderItsOwnName` | not tested | |
| /hx-tribe-list | `/hx-tribe-list` (ofatech.helixcore.admin) | Lists numbered camps and members. | `CampDriverTest#anAdminListsCampsWithNumberedMembers` | not tested | |
| /hx-tribe-part | `/hx-tribe-part` (CREATURES) | Unties the camp here or your group's only camp; no refund. | rule only: `CampTiesTest#oneCampPerGroupAndOnePerPayingPlayerUntilTheTieEnds` | not tested | |
| /hx-tribe-rank | `/hx-tribe-rank 1 2 worker` (ofatech.helixcore.admin) | List first; makes the member a worker. | none | not tested | |
| /hx-tribe-rank | `/hx-tribe-rank 1 2 warrior` (ofatech.helixcore.admin) | List first; makes the member a warrior. | none | not tested | |
| /hx-tribe-rank | `/hx-tribe-rank 1 2 elder` (ofatech.helixcore.admin) | List first; makes the member an elder. | `CampDriverTest#aMemberNumberMeansWhoeverWasShownUnderIt` | not tested | |
| /hx-tribe-rank | `/hx-tribe-rank 1 2 chief` (ofatech.helixcore.admin) | List first; promotes new chief and demotes old one. | `CampDriverTest#anAdminSetsAMembersRank` | not tested | |
| /hx-tribe-rank | `/hx-tribe-rank 1 2 <custom-rank>` (ofatech.helixcore.admin) | Uses a rank declared by the loaded camp kind. | rule only: `CampDriverTest#aModsKindWakesItsCampsAndRanksThemItsOwnWay` | not tested | |
| /hx-tribe-remove | `/hx-tribe-remove 1` (ofatech.helixcore.admin) | List first; confirm removal of camp, members and store. | `CampDriverTest#anAdminStopsStartsAndRemovesACampByItsNumber` (handler) | not tested | |
| /hx-tribe-start | `/hx-tribe-start 1` (ofatech.helixcore.admin) | List first; resumes the camp. | `CampDriverTest#anAdminStopsStartsAndRemovesACampByItsNumber` | not tested | |
| /hx-tribe-stop | `/hx-tribe-stop 1` (ofatech.helixcore.admin) | List first; stops the camp. | `CampDriverTest#anAdminStopsStartsAndRemovesACampByItsNumber` | not tested | |
| /hx-tribe-untie | `/hx-tribe-untie 1` (ofatech.helixcore.admin) | List first; ends the camp's group tie. | `CampDriverTest#anAdminEndsACampsTieByItsNumber` | not tested | |
| /hx-unequip | `/hx-unequip ring 1` | Returns the first ring slot's item. | none | not tested | |
| /hx-unique-claim | `/hx-unique-claim <power>` (ofatech.helixcore.admin) | Claims the one-holder power if available. | none | not tested | |
| /hx-unique-release | `/hx-unique-release <power>` (ofatech.helixcore.admin) | Repeat within 30s to remove its current holder. | none | not tested | |
| /hx-uniques | `/hx-uniques` | Lists unique powers and holders. | none | not tested | |
| /hx-unlock | `/hx-unlock <option>` (ofatech.helixcore.admin) | Unlocks the named option. | rule only: `SystemServicesTest#aPlayerHoldsOneOptionPerGroupAndOnlyOnesTheyUnlocked` | not tested | |
| /hx-use | `/hx-use <owned-ability>` (ofatech.helixcore.admin) | Uses the ability without a key. | `HelixCommandsTest#aCharacterGoesFromRaceToAbilityToQuestToSkill` | not tested | |
| /hx-war-end | `/hx-war-end 1` (ofatech.helixcore.admin) | List first; confirm to end the shown war. | `WarCommandsTest#anAdminEndsTheWarTheyWereShown` (handler) | not tested | |
| /hx-wars | `/hx-wars` (ofatech.helixcore.admin) | Lists numbered wars. | `WarCommandsTest#anAdminEndsTheWarTheyWereShown` | not tested | |
| /hx-weapon-xp | `/hx-weapon-xp <weapon> 10` (ofatech.helixcore.admin) | Adds weapon experience. | none | not tested | |
| /hx-wheel | `/hx-wheel` | Opens the power wheel. | none | not tested | |
| /hx-xp | `/hx-xp 10` (ofatech.helixcore.admin) | Adds character XP and reports level. | rule only: `SystemServicesTest#experienceBecomesLevelsThatPayPointsAndFireSignals` | not tested | |

## Screens and buttons

Current checkout, static inspection. Repeated content-driven buttons (races, abilities, quests, creatures, installed packs, etc.) have one row per distinct operation unless an individual fixed slot or command has its own control. The three themes share the same page/control inventory. Tests listed exercise the application-level page, button, or named behavior; they are not evidence of Hytale `.ui` rendering. ControlCore chrome is included only where it exposes a HelixCore entry point, setting or tracking action.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
|---|---|---|---|---|---|
| /hx-hub page | Run `/hx-hub` or press Alt + Ability 4 (Alt+H on the default controls) | Opens on Character with the tab rail and header controls. | HubSessionTest#aClickRunsTheCardOfTheChosenTabAndTabsSwitch | not tested | |
| /hx-hub — Skill wheel | Click the header Skill wheel button from any tab | Opens the wheel. | none | not tested | |
| /hx-hub — Accessories | Click the header Accessories button from any tab | Opens the accessory grids. | none | not tested | |
| /hx-hub — Close | Click Close in the header | Dismisses the page. | none | not tested | |
| /hx-hub — Game Back | Use the shared Back control | Dismisses the page. | none | not tested | |
| /hx-hub — confirmation step | Click a dangerous card once, then the same button within 30 seconds | First press explains and arms it; second acts if the displayed stakes did not change. Changing tabs clears it. | HubSessionTest#aDestructiveButtonMustBePressedTwice | not tested | |
| Mod Hub — HelixCore page list | Run `/cc-hub`, open Mod Hub, then select a HelixCore page | Shows the registered pages for your permissions, including Forms; on 0.30.0 also Group, Summons and All groups. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Character — Skill wheel | Click Skill wheel below the cards | Opens the custom wheel for you. | HubPagesTest#theCharacterPageOpensTheWheelAndTheAccessories | not tested | |
| Mod Hub — Character — Accessories | Click Accessories below the cards | Opens the accessory page for you. | HubPagesTest#theCharacterPageOpensTheWheelAndTheAccessories | not tested | |
| Mod Hub — Forms page | Open Forms with learned forms | Shows current, learned and unavailable forms with benefit, cost, duration and cooldown details. A search field appears only above 12 cards. | HubPagesTest#theHubsFormsPageSearchesAboveTwelveForms | not tested | |
| Mod Hub — Forms — Search field | With 13+ forms, type in Search | Filters names by case-insensitive substring; no-match text if none. | FormsTabTest#aSearchKeepsTheFormsWhoseNameHoldsTheTextAndTheBoxStays | not tested | |
| Mod Hub — Forms — Change (needs ControlCore 0.30.0) | Click Change on a learned form that can be entered | Presses its ability off the page thread, then shows the updated form or refusal. | FormsTabTest#changePressesTheAbilityAndChangeBackPressesItAgain | not tested | |
| Mod Hub — Forms — Change back (needs ControlCore 0.30.0) | Click Change back on the current toggled form | Presses the toggle again; ends the form if successful. | FormsTabTest#changePressesTheAbilityAndChangeBackPressesItAgain | not tested | |
| Mod Hub — dangerous button confirmation | Press a dangerous card and confirm the offered action | ControlCore asks before dispatch; the button ID includes a hash of the showed stakes, so a changed card is stale. | none | not tested | |
| Mod Hub — delayed action feedback (needs ControlCore 0.30.0) | Click a slow Group/Summons/All groups/Forms action | Shows working and delivers that click's eventual answer or timeout/refusal. | MovedPagesTest#aSlowButtonRunsOffThePageAndAnswersWhenDone | not tested | |
| Home page | Run `/cc-hub` and open Home near a camp, with a tied camp, or while tracking a goal | Shows the applicable camp and tracking cards. | none | not tested | |
| Home — Camp card | Stand at a camp or belong to its tied group | Shows the camp, standing and visible details about its neighbours. | CampDriverTest#theHomeCardSaysThatACampIsATown | not tested | |
| Home — Camp — Befriend | Enter a camp with the needed berries and rank; click Befriend | Starts a camp friendship and pays the berries if permitted. | CampDriverTest#theCardBefriendsFromInsideAndShowsTheCampAnywhereOnlyToItsGroupUntilTheyPart | not tested | |
| Home — Camp — Part | With the required rank, click Part and confirm | Ends the camp friendship. | CampDriverTest#theCardBefriendsFromInsideAndShowsTheCampAnywhereOnlyToItsGroupUntilTheyPart | not tested | |
| Home — Camp trade card | Open Home as an authorized member of the camp's tied group | Shows wood-for-berries offer and reserve. | CampDriverTest#theTradeCardShowsOnlyToTheTiedGroupsCreatureHoldersAndSaysWhyItRefuses | not tested | |
| Home — Camp trade — Buy wood | Click Buy while eligible and the camp has spare wood | Trades berries for wood or shows the refusal. | CampDriverTest#theTradeCardShowsOnlyToTheTiedGroupsCreatureHoldersAndSaysWhyItRefuses | not tested | |
| Home — Camp raid card | Stand inside an enemy camp you may raid | Shows the raid limits. | CampDriverTest#theRaidCardShowsOnlyToAnEnemyStandingInTheCampWhileWarriorsFight | not tested | |
| Home — Camp raid — Raid | Click Raid and confirm while eligible | Takes wood if no warrior blocks it and the daily limit is available. | CampDriverTest#theRaidCardShowsOnlyToAnEnemyStandingInTheCampWhileWarriorsFight | not tested | |
| Home — Tracked goal card | With a quest or contract tracked, reopen Home | Shows the goal held by ControlCore and its progress. | none | not tested | |
| Home — Tracked goal — Stop tracking | Click the shared Stop tracking/Untrack control, or use `/cc-untrack` | Removes the tracker; HelixCore does not restore a manually stopped goal. | none | not tested | |
| Quest/contract tracker HUD | Click Track or run `/hx-track <name or id>` with an eligible goal | One shared objective box with text and progress bar when applicable; updates, restores if eligible, clears on completion/removal. | TrackerTest#aTrackedQuestFollowsItsCountAndLeavesOnceClaimed | not tested | |
| Ability slots/resource HUD | Enable Ability slots in ControlCore and assign some powers | Shows six slots, bindings, cooldown/state/mastery and resource bars. | SlotHudServiceTest#aPlayerSeesEverySlotWithItsKeyNameAndState | not tested | |
| Ability slots HUD — toggle | Change the Ability slots control in ControlCore HUD settings | Shows or removes the HelixCore overlay. | SlotHudServiceTest#aHiddenHudIsRemovedAndNoLongerUpdated | not tested | |
| Notice overlay | Trigger e.g. a form upkeep message, choice offer or creature transfer | Shows title/body one at a time, then hides; no click actions. | HubSessionTest#noticesShowOneAtATimeAndThenHide | not tested | |
| Bestiary chapter | Open ControlCore Guide and select Bestiary | Shows the intro and entries unlocked by meeting creatures. | ControlCoreBestiaryGuideTest#meetingOpensTheSeenPagesAndOnlyDefeatingTheRest | not tested | |
| Bestiary — entry button | Click a discovered creature name or run `/hx-bestiary <id>` | Shows seen content; defeated material appears only after defeating it. | ControlCoreBestiaryGuideTest#theCommandOpensAnEntryOrSaysWhereTheChapterIs | not tested | |
| Skill wheel page | Run `/hx-wheel`, use header button or configured key | Shows category/group rings and owned powers, page controls and contextual detail. | WheelSessionTest#theFirstCategoryOpensWithItsPowersAndNoMiddleRingForOneGroup | not tested | |
| Skill wheel — Category | Click a category chip | Shows its groups and first page of powers. | WheelSessionTest#aCategoryWithSeveralGroupsShowsTheMiddleRing | not tested | |
| Skill wheel — Group | Click middle-ring group when several exist | Shows that group's powers. | WheelSessionTest#aCategoryWithSeveralGroupsShowsTheMiddleRing | not tested | |
| Skill wheel — Power | Left-click a power; hover for details | Uses it, shows a refusal if blocked; immediate successful use closes, toggles stay open. | WheelSessionTest#anInstantPowerClosesTheWheelAndASwitchKeepsItOpen | not tested | |
| Skill wheel — Repeat last power | Click center when it shows the last power | Uses that power again. | WheelSessionTest#theCentreRepeatsTheLastPowerUsedWhereverItIs | not tested | |
| Skill wheel — Assign power | Right-click a power or the repeat cell | Opens the slot picker for that power. | WheelSessionTest#rightClickingAPowerThenASlotPutsItThere | not tested | |
| Skill wheel — Previous page | With more than 12 powers in a group, click Previous page | Moves back one page, wrapping. | WheelSessionTest#aLongGroupIsPagedTwelveAtATimeAndPagesWrapAround | not tested | |
| Skill wheel — Next page | With more than 12 powers in a group, click Next page | Moves forward one page, wrapping. | WheelSessionTest#aLongGroupIsPagedTwelveAtATimeAndPagesWrapAround | not tested | |
| Skill wheel — Next mode | Select/hover a power with more than one mode; click Next mode | Cycles its mode and updates detail. | WheelSessionTest#theModeButtonSwitchesThePowerBeingShown | not tested | |
| Skill wheel — Upgrades | Show a power with a tree, then click Upgrades | Opens that power's Skill Tree page. | none | not tested | |
| Skill wheel — Cancel | Right-click a power, then click Cancel | Exits slot picker without assignment. | WheelSessionTest#rightClickingAPowerThenASlotPutsItThere | not tested | |
| Skill wheel — Close | Click Close | Dismisses the wheel. | none | not tested | |
| Skill wheel — Game Back | Use shared Back | Dismisses the wheel. | none | not tested | |
| Skill tree page | Open a tree from Skills or the wheel's Upgrades button | Displays a pannable tree with points, rank and link indicators. | SystemServicesTest#aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens | not tested | |
| Skill tree — Node | Click a node | Shows its details, requirements and next rank. | SystemServicesTest#aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens | not tested | |
| Skill tree — Unlock/Upgrade | Select an eligible node, click the purchase button | Spends points and unlocks or upgrades the node. | SystemServicesTest#aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens | not tested | |
| Skill tree — Left | Click Left when enabled | Pans map left. | none | not tested | |
| Skill tree — Right | Click Right when enabled | Pans map right. | none | not tested | |
| Skill tree — Up | Click Up when enabled | Pans map up. | none | not tested | |
| Skill tree — Down | Click Down when enabled | Pans map down. | none | not tested | |
| Skill tree — Back to Character | Click Back in the tree | Closes the tree and opens the legacy hub. | none | not tested | |
| Skill tree — Game Back | Use shared Back | Dismisses the tree. | none | not tested | |
| Race picker page | Enter an eligible world with unpicked DNA, run `/hx-race-pick`, or click Open picker from Races | Lists eligible races; selecting one reveals choices or review plus gift previews. | RacePickTest#aRaceWithNothingToChooseIsStillAskedForOnceMore | not tested | |
| Race reset picker page | With chosen DNA, use `/hx-read` holding a configured reset item | Opens the picker with a loss warning; closing before confirming keeps the item and old DNA. | RacePickTest#aResetSaysWhatIsLostAndAsksTwice | not tested | |
| Race picker — Race option | Click a listed race | Selects that bloodline and opens gene choices or review. | RacePickTest#aRaceWithNothingToChooseIsStillAskedForOnceMore | not tested | |
| Race picker — Gene option | Click the named allele/color option | Records the choice and proceeds to the next pending gene or review. | RacePickTest#eachChosenGeneIsAskedInIdOrderAndASingleOptionIsNotAsked | not tested | |
| Race picker — Become race | Click Become on final review for a new character | Commits the chosen race, bloodlines and alleles. | RacePickTest#aRaceWithNothingToChooseIsStillAskedForOnceMore | not tested | |
| Race reset — Become race, first press | Click Become on reset review | Warns again; no changes or charge yet. | RacePickTest#aResetSaysWhatIsLostAndAsksTwice | not tested | |
| Race reset — Become race, confirm | Click the same Become again within 30 seconds | Attempts to pay the reset item and replace DNA; the chosen set is rechecked. | RacePickTest#aResetSaysWhatIsLostAndAsksTwice | not tested | |
| Race picker — Add another bloodline | Where mixing is allowed, click Add another bloodline | Returns to race options excluding the bloodlines already chosen. | RacePickTest#whereMixingIsAllowedAnotherBloodlineCanBeAddedBeforeTheLastStep | not tested | |
| Race picker — Choose another race | Click Choose another race in review | Clears the current selection, mix and gene choices. | RacePickTest#aRaceWithNothingToChooseIsStillAskedForOnceMore | not tested | |
| Race picker — Game Back | Use shared Back | Dismisses without committing. | none | not tested | |
| Accessories page | Run `/hx-accessories`, click hub Accessories or use its configured key | Shows named gear slots and your bag with equip/unequip instructions. | none | not tested | |
| Accessories — Double-click bag item | Double-click eligible gear in Your items | Equips to a compatible slot. | none | not tested | |
| Accessories — Double-click gear | Double-click equipped gear | Unequips and returns the item. | none | not tested | |
| Accessories — Drop onto gear slot | Drag bag gear to an eligible slot | Attempts to equip to the exact slot. | none | not tested | |
| Accessories — Drop back into bag | Drag an equipped accessory to the bag grid | Attempts to unequip it. | none | not tested | |
| Accessories — Game Back | Use shared Back | Dismisses the page. | none | not tested | |
| Training drill page | Click Train on an installed drill in Training | Shows timed strike or sequence mode and results. | DrillSessionTest#theMarkerTurnsRoundAtTheEndOfTheTrack | not tested | |
| Training drill — Strike | Click Strike as the marker nears the target | Records perfect, good or miss based on timing. | DrillSessionTest#aStrikeOnTheTargetIsPerfectNextToItGoodAndElsewhereOrNeverAMiss | not tested | |
| Training drill — Train again | Finish the round, then click Train again | Starts a new round. | DrillSessionTest#aStrikeOnTheTargetIsPerfectNextToItGoodAndElsewhereOrNeverAMiss | not tested | |
| Training drill — Leave | Click Leave | Closes the drill. | none | not tested | |
| Keymaps — Character | Set/check Character under HelixCore Keymaps, then press the binding | Opens `/hx-hub`; default Alt + Ability 4. | none | not tested | |
| Keymaps — Read scroll | Bind Read scroll, hold a valid scroll or reset item and press the binding | Reads the scroll or opens the reset picker. No default binding. | none | not tested | |
| Keymaps — Skill wheel | Bind Skill wheel and press it | Opens the custom wheel. No default binding. | none | not tested | |
| Keymaps — Accessories | Bind Accessories and press it | Opens accessory grids. No default binding. | none | not tested | |
| Themes — HelixCore HUD and pages | Select Grimoire, BloodMoon or Azure in ControlCore theme settings | New pages use that theme; shown slots/notice refresh when the chosen theme changes. | HudLooksTest#aChoiceRedrawsOnlyThatPlayerAndANewDefaultRedrawsTheOnlineOnes | not tested | |
| Scroll toast | Use the Read scroll binding with a readable scroll | Shows the successfully read ability name. | none | not tested | |
| Ability slot refusal toast | Press a bound slot when the ability refuses for a reason other than cooldown | Shows the slot and refusal reason. Ordinary cooldown refusal stays silent. | none | not tested | |
| Construct refusal toast | Use a construct-building power when building fails | Shows Construct and the refusal. | none | not tested | |
| Group state toasts | Trigger a group invitation, join refusal or waiting-for-main status | Shows invitation or the relevant group warning; relation news may also appear. | none | not tested | |
| Weapon refusal toast | Use a configured weapon release when prerequisites are not met | Shows the weapon refusal. | none | not tested | |
| Unique power refusal toast | Trigger a one-holder power claim that cannot succeed | Shows Power and the refusal. | none | not tested | |
| Contract news toast | Have a contract event that notifies your online group | Shows the contract event message. | none | not tested | |
| Travel refusal toast | Trigger a configured travel action that is refused | Shows Travel and the refusal, subject to the repeated-frozen notice gate. | none | not tested | |
| Skill wheel — Slot 1 | Right-click a power, then click Slot 1 | Assigns the power to slot 1 if allowed. | none | not tested | |
| Keymaps — Ability slot 1 | Assign an ability with `/hx-slot 1 <ability>` or the wheel; bind and press Ability slot 1 | Uses the power in slot 1; no default binding. | none | not tested | |
| Skill wheel — Slot 2 | Right-click a power, then click Slot 2 | Assigns the power to slot 2 if allowed. | none | not tested | |
| Keymaps — Ability slot 2 | Assign an ability with `/hx-slot 2 <ability>` or the wheel; bind and press Ability slot 2 | Uses the power in slot 2; no default binding. | none | not tested | |
| Skill wheel — Slot 3 | Right-click a power, then click Slot 3 | Assigns the power to slot 3 if allowed. | WheelSessionTest#rightClickingAPowerThenASlotPutsItThere | not tested | |
| Keymaps — Ability slot 3 | Assign an ability with `/hx-slot 3 <ability>` or the wheel; bind and press Ability slot 3 | Uses the power in slot 3; no default binding. | none | not tested | |
| Skill wheel — Slot 4 | Right-click a power, then click Slot 4 | Assigns the power to slot 4 if allowed. | none | not tested | |
| Keymaps — Ability slot 4 | Assign an ability with `/hx-slot 4 <ability>` or the wheel; bind and press Ability slot 4 | Uses the power in slot 4; no default binding. | none | not tested | |
| Skill wheel — Slot 5 | Right-click a power, then click Slot 5 | Assigns the power to slot 5 if allowed. | none | not tested | |
| Keymaps — Ability slot 5 | Assign an ability with `/hx-slot 5 <ability>` or the wheel; bind and press Ability slot 5 | Uses the power in slot 5; no default binding. | none | not tested | |
| Skill wheel — Slot 6 | Right-click a power, then click Slot 6 | Assigns the power to slot 6 if allowed. | none | not tested | |
| Keymaps — Ability slot 6 | Assign an ability with `/hx-slot 6 <ability>` or the wheel; bind and press Ability slot 6 | Uses the power in slot 6; no default binding. | none | not tested | |
| Training drill — Key 1 | Open a sequence drill and press 1 as prompted | Accepts the correct step or ends the round on a wrong key. | none | not tested | |
| Training drill — Key 2 | Open a sequence drill and press 2 as prompted | Accepts the correct step or ends the round on a wrong key. | none | not tested | |
| Training drill — Key 3 | Open a sequence drill and press 3 as prompted | Accepts the correct step or ends the round on a wrong key. | none | not tested | |
| Training drill — Key 4 | Open a sequence drill and press 4 as prompted | Accepts the correct step or ends the round on a wrong key. | none | not tested | |
| /hx-hub — Character page | `/hx-hub` → Character | Level, XP and resource bars; rank, attributes, age, air, exposure, needs, lineage, standings, genes, path-choice cards when available. | CharacterTabTest#itShowsLevelRankAttributesGeneStandingAndChoicesAndAPressChooses | not tested | |
| /hx-hub — Character — +1 attribute | `/hx-hub` → Character: With an unspent point, click +1. | Spends one point on that attribute. | ScreensTest#spendingSeveralPointsAtOnceTakesTwoPressesAndOnePointTakesOne | not tested | |
| /hx-hub — Character — +N attribute | `/hx-hub` → Character: When several points fit, click the bulk button twice. | Spends the displayed number after confirmation. | ScreensTest#spendingSeveralPointsAtOnceTakesTwoPressesAndOnePointTakesOne | not tested | |
| /hx-hub — Character — Choose path | `/hx-hub` → Character: On an available path choice, click Choose. | Saves the choice and shows chosen/locked alternatives. | CharacterTabTest#itShowsLevelRankAttributesGeneStandingAndChoicesAndAPressChooses | not tested | |
| Mod Hub — Character page | /cc-hub → Mod Hub → Character | Level, XP and resource bars; rank, attributes, age, air, exposure, needs, lineage, standings, genes, path-choice cards when available. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Character — +1 attribute | /cc-hub → Mod Hub → Character: With an unspent point, click +1. | Spends one point on that attribute. | none | not tested | |
| Mod Hub — Character — +N attribute | /cc-hub → Mod Hub → Character: When several points fit, click the bulk button twice. | Spends the displayed number after confirmation. | none | not tested | |
| Mod Hub — Character — Choose path | /cc-hub → Mod Hub → Character: On an available path choice, click Choose. | Saves the choice and shows chosen/locked alternatives. | none | not tested | |
| /hx-hub — Skills page | `/hx-hub` → Skills | Skill-tree cards with learned/total progress and points. | SystemServicesTest#theHubListsTreesAndClaimsAQuestWithoutACommand | not tested | |
| /hx-hub — Skills — Open tree | `/hx-hub` → Skills: Click Open on a tree card. | Opens its custom Skill Tree page. | SystemServicesTest#theHubListsTreesAndClaimsAQuestWithoutACommand | not tested | |
| Mod Hub — Skills page | /cc-hub → Mod Hub → Skills | Skill-tree cards with learned/total progress and points. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Skills — Open tree | /cc-hub → Mod Hub → Skills: Click Open on a tree card. | Opens its custom Skill Tree page. | none | not tested | |
| /hx-hub — Abilities page | `/hx-hub` → Abilities | Per-ability cards show ownership, availability, assignment and details. | ScreensTest#theAbilitiesTabListsEveryAbilityWhoseItIsAndItsSlot | not tested | |
| Mod Hub — Abilities page | /cc-hub → Mod Hub → Abilities | Per-ability cards show ownership, availability, assignment and details. | HubPagesTest#theRealTabsDrawForAPlayerWithNoDataInTheirOwnLanguage | not tested | |
| /hx-hub — Traits page | `/hx-hub` → Traits | Current traits and appearance modifiers. | ScreensTest#theTraitsTabShowsTraitsAndLooks | not tested | |
| Mod Hub — Traits page | /cc-hub → Mod Hub → Traits | Current traits and appearance modifiers. | HubPagesTest#theRealTabsDrawForAPlayerWithNoDataInTheirOwnLanguage | not tested | |
| /hx-hub — Races page | `/hx-hub` → Races | Registered races, requirements and gifts. | ScreensTest#theRacesTabOffersThePickerOnlyToACharacterWithoutDna | not tested | |
| /hx-hub — Races — Open picker | `/hx-hub` → Races: With no DNA, click Open picker on a race card. | Opens the race selection step. | ScreensTest#theRacesTabOffersThePickerOnlyToACharacterWithoutDna | not tested | |
| Mod Hub — Races page | /cc-hub → Mod Hub → Races | Registered races, requirements and gifts. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Races — Open picker | /cc-hub → Mod Hub → Races: With no DNA, click Open picker on a race card. | Opens the race selection step. | HubPagesTest#openButtonsOpenOurPageForThePlayerWhoPressedAndAStaleOneDoesNothing | not tested | |
| /hx-hub — Quests page | `/hx-hub` → Quests | Quest cards show missing prerequisites or locked, available, active, claimable and claimed states with progress. | SystemServicesTest#theHubListsTreesAndClaimsAQuestWithoutACommand | not tested | |
| /hx-hub — Quests — Start | `/hx-hub` → Quests: Click Start on an available quest. | Starts that quest. | SystemServicesTest#theHubListsTreesAndClaimsAQuestWithoutACommand | not tested | |
| /hx-hub — Quests — Claim | `/hx-hub` → Quests: Complete the objectives, then click Claim. | Grants the quest reward and marks it claimed. | SystemServicesTest#theHubListsTreesAndClaimsAQuestWithoutACommand | not tested | |
| /hx-hub — Quests — Track | `/hx-hub` → Quests: Click Track on a running quest. | Puts that quest on the shared tracker; card says On your screen. | TrackerTest#theQuestTabTracksAStartedQuestAndShowsThatItDid | not tested | |
| Mod Hub — Quests page | /cc-hub → Mod Hub → Quests | Quest cards show missing prerequisites or locked, available, active, claimable and claimed states with progress. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Quests — Start | /cc-hub → Mod Hub → Quests: Click Start on an available quest. | Starts that quest. | none | not tested | |
| Mod Hub — Quests — Claim | /cc-hub → Mod Hub → Quests: Complete the objectives, then click Claim. | Grants the quest reward and marks it claimed. | none | not tested | |
| Mod Hub — Quests — Track | /cc-hub → Mod Hub → Quests: Click Track on a running quest. | Puts that quest on the shared tracker; card says On your screen. | none | not tested | |
| /hx-hub — Shop page | `/hx-hub` → Shop | Offer cards show prices and whether available, locked or bought. | none | not tested | |
| /hx-hub — Shop — Buy | `/hx-hub` → Shop: Click Buy on an available offer with enough energy. | Pays the price and gives the offer reward. | none | not tested | |
| Mod Hub — Shop page | /cc-hub → Mod Hub → Shop | Offer cards show prices and whether available, locked or bought. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Shop — Buy | /cc-hub → Mod Hub → Shop: Click Buy on an available offer with enough energy. | Pays the price and gives the offer reward. | none | not tested | |
| /hx-hub — Group page | `/hx-hub` → Group | Membership and application cards, selected-group roster/perks/relations/faction, contracts, tracked contracts and retained creatures. | HubGroupTabTest#everyGroupHasACardAndTheMainOneIsMarked | not tested | |
| /hx-hub — Group — Collect contract items | `/hx-hub` → Group: With waiting items, click Collect. | Collects the pending contract items into inventory. | HubContractsTest#waitingItemsHaveACard | not tested | |
| /hx-hub — Group — Select group | `/hx-hub` → Group: Click Select on another group. | Switches the detail cards to that group. | HubGroupTabTest#theCardsBelowShowTheSelectedGroup | not tested | |
| /hx-hub — Group — Make main | `/hx-hub` → Group: On a selected non-main group, click Make main. | Makes it the main group if allowed. | HubGroupTabTest#makeMainAcceptAndApproveWorkFromTheTab | not tested | |
| /hx-hub — Group — Accept invitation | `/hx-hub` → Group: Click Accept on a group invitation. | Joins the inviting group. | HubGroupTabTest#makeMainAcceptAndApproveWorkFromTheTab | not tested | |
| /hx-hub — Group — Approve applicant | `/hx-hub` → Group: With authority, click Approve on an application. | Admits the applicant. | HubGroupTabTest#makeMainAcceptAndApproveWorkFromTheTab | not tested | |
| /hx-hub — Group — Refuse applicant | `/hx-hub` → Group: With authority, click Refuse on an application. | Declines the application. | HubGroupTabTest#makeMainAcceptAndApproveWorkFromTheTab | not tested | |
| /hx-hub — Group — Hide membership | `/hx-hub` → Group: Click Hide when the membership may be hidden. | Hides it. | HubGroupTabTest#aSecretMembershipIsHiddenAtOnceAndShownOnlyOnASecondPress | not tested | |
| /hx-hub — Group — Show membership | `/hx-hub` → Group: Click Show twice on a secret membership. | Makes the membership public. | HubGroupTabTest#aSecretMembershipIsHiddenAtOnceAndShownOnlyOnASecondPress | not tested | |
| /hx-hub — Group — Leave group | `/hx-hub` → Group: Click Leave twice as a member. | Leaves the selected group; confirmation describes consequences. | HubGroupTabTest#leavingActsOnTheSelectedGroupOnly | not tested | |
| /hx-hub — Group — Disband group | `/hx-hub` → Group: Click Disband twice as owner. | Ends the selected group with the displayed consequences. | none | not tested | |
| /hx-hub — Group — Sign contract | `/hx-hub` → Group: Click Sign on an offer you can sign twice to confirm. | Signs it, provided any required items are handed in. | HubContractsTest#anOfferIsSignedFromTheTabWithItsTermsInView | not tested | |
| /hx-hub — Group — Hand in contract items | `/hx-hub` → Group: Click Hand in when your side owes items twice to confirm. | Moves the required items into the deal. | HubContractsTest#itemsComeBeforeTheSignature | not tested | |
| /hx-hub — Group — Take back contract offer | `/hx-hub` → Group: Click Take back on your offer and confirm. | Withdraws it. | HubContractsTest#waitingItemsHaveACard | not tested | |
| /hx-hub — Group — Turn down contract offer | `/hx-hub` → Group: Click Turn down on a received offer and confirm. | Declines it. | HubContractsTest#onlyWhoMaySignGetsButtons | not tested | |
| /hx-hub — Group — Cancel active contract | `/hx-hub` → Group: Click Cancel and confirm. | Requests or completes cancellation under the deal's terms. | HubContractsTest#bothHaveToCancel | not tested | |
| /hx-hub — Group — Track contract | `/hx-hub` → Group: Click Track on your active contract. | Puts the contract on the shared tracker. | none | not tested | |
| /hx-hub — Group — Offer peace | `/hx-hub` → Group: Click Offer peace on the war card twice to confirm. | Offers peace to the other side. | HubGroupTabTest#aWarWithASideOfSeveralGroupsIsAnsweredFromTheTab | not tested | |
| /hx-hub — Group — End relation | `/hx-hub` → Group: Click End on an eligible relation and confirm. | Ends the relation shown. | HubGroupTabTest#endingARelationshipThatChangedInBetweenAsksAgain | not tested | |
| /hx-hub — Group — Share online | `/hx-hub` → Group: Click Share on Show who is online. | Enables online visibility sharing for that partner. | HubGroupTabTest#partnersTickWhatTheyShare | not tested | |
| /hx-hub — Group — Stop sharing online | `/hx-hub` → Group: Click Stop on Show who is online. | Disables online visibility sharing for that partner. | HubGroupTabTest#partnersTickWhatTheyShare | not tested | |
| /hx-hub — Group — Share signals | `/hx-hub` → Group: Click Share on Share signals. | Enables signal sharing for that partner. | HubGroupTabTest#partnersTickWhatTheyShare | not tested | |
| /hx-hub — Group — Stop sharing signals | `/hx-hub` → Group: Click Stop on Share signals. | Disables signal sharing for that partner. | none | not tested | |
| /hx-hub — Group — Accept relation offer | `/hx-hub` → Group: Click Accept on an incoming relation card. | Accepts the displayed relation/peace offer. | HubGroupTabTest#anOfferIsAcceptedFromTheTab | not tested | |
| /hx-hub — Group — Join faction | `/hx-hub` → Group: Click Join twice on an offer for the selected group. | Joins the faction if still allowed. | HubGroupTabTest#aFactionIsJoinedFromTheTabOnTheSecondPress | not tested | |
| /hx-hub — Group — Leave faction | `/hx-hub` → Group: Click Leave faction twice. | Leaves if allowed; changed consequences must be reviewed again. | HubGroupTabTest#leavingAFactionDuringAWarIsRefusedAtTheFirstPress | not tested | |
| /hx-hub — Group — Call retained creature | `/hx-hub` → Group: Click Call on an available saved creature. | Calls that individual, keeping its saved state. | none | not tested | |
| /hx-hub — Group — Send away retained creature | `/hx-hub` → Group: Click Send away on a live called creature. | Dismisses the body while keeping its saved record. | none | not tested | |
| /hx-hub — Group — Call missing-body creature | `/hx-hub` → Group: Click Call twice when its prior body could not be found (group creature). | Acknowledges the risk and calls the creature if allowed. | none | not tested | |
| /hx-hub — Group — Send away missing-body creature | `/hx-hub` → Group: Click Send away twice when its prior body could not be found. | Acknowledges the risk and records the creature as away if allowed. | none | not tested | |
| /hx-hub — Group — Revive retained creature | `/hx-hub` → Group: Wait out the delay, have the displayed cost, then click Revive twice. | Revives the saved creature. | none | not tested | |
| /hx-hub — Group — Tell: order | `/hx-hub` → Group: Click Tell on a called creature. | Cycles its order to the one shown on the button. | none | not tested | |
| /hx-hub — Group — Rename retained creature | `/hx-hub` → Group: Enter a new name and click Rename. | Saves the new name. | none | not tested | |
| /hx-hub — Group — Give held item | `/hx-hub` → Group: Hold allowed gear, then click Give held item. | Transfers that item to the creature. | none | not tested | |
| /hx-hub — Group — Take gear back | `/hx-hub` → Group: Click Take item back on a stored item card. | Returns that item if the shown gear still matches. | none | not tested | |
| /hx-hub — Group — Release retained creature | `/hx-hub` → Group: Click Release twice. | Removes the retained relationship with the consequences shown. | AdoptedCreatureTest#theGroupTabLetsAHolderActAndAMemberOnlyLook | not tested | |
| Mod Hub — Group page (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group | Membership and application cards, selected-group roster/perks/relations/faction, contracts, tracked contracts and retained creatures. | MovedPagesTest#pagesWithSlowButtonsNeedAControlCoreThatCanAnswerThemLater | not tested | |
| Mod Hub — Group — Collect contract items (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: With waiting items, click Collect. | Collects the pending contract items into inventory. | none | not tested | |
| Mod Hub — Group — Select group (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Select on another group. | Switches the detail cards to that group. | none | not tested | |
| Mod Hub — Group — Make main (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: On a selected non-main group, click Make main. | Makes it the main group if allowed. | none | not tested | |
| Mod Hub — Group — Accept invitation (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Accept on a group invitation. | Joins the inviting group. | none | not tested | |
| Mod Hub — Group — Approve applicant (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: With authority, click Approve on an application. | Admits the applicant. | none | not tested | |
| Mod Hub — Group — Refuse applicant (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: With authority, click Refuse on an application. | Declines the application. | none | not tested | |
| Mod Hub — Group — Hide membership (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Hide when the membership may be hidden. | Hides it. | none | not tested | |
| Mod Hub — Group — Show membership (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Show twice on a secret membership. | Makes the membership public. | none | not tested | |
| Mod Hub — Group — Leave group (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Leave twice as a member. | Leaves the selected group; confirmation describes consequences. | none | not tested | |
| Mod Hub — Group — Disband group (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Disband twice as owner. | Ends the selected group with the displayed consequences. | none | not tested | |
| Mod Hub — Group — Sign contract (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Sign on an offer you can sign twice to confirm. | Signs it, provided any required items are handed in. | none | not tested | |
| Mod Hub — Group — Hand in contract items (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Hand in when your side owes items twice to confirm. | Moves the required items into the deal. | none | not tested | |
| Mod Hub — Group — Take back contract offer (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Take back on your offer and confirm. | Withdraws it. | none | not tested | |
| Mod Hub — Group — Turn down contract offer (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Turn down on a received offer and confirm. | Declines it. | none | not tested | |
| Mod Hub — Group — Cancel active contract (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Cancel and confirm. | Requests or completes cancellation under the deal's terms. | none | not tested | |
| Mod Hub — Group — Track contract (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Track on your active contract (active contract). | Puts the contract on the shared tracker. | none | not tested | |
| Mod Hub — Group — Offer peace (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Offer peace on the war card twice to confirm. | Offers peace to the other side. | none | not tested | |
| Mod Hub — Group — End relation (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click End on an eligible relation and confirm. | Ends the relation shown. | none | not tested | |
| Mod Hub — Group — Share online (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Share on Show who is online. | Enables online visibility sharing for that partner. | none | not tested | |
| Mod Hub — Group — Stop sharing online (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Stop on Show who is online. | Disables online visibility sharing for that partner. | none | not tested | |
| Mod Hub — Group — Share signals (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Share on Share signals. | Enables signal sharing for that partner. | none | not tested | |
| Mod Hub — Group — Stop sharing signals (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Stop on Share signals. | Disables signal sharing for that partner. | none | not tested | |
| Mod Hub — Group — Accept relation offer (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Accept on an incoming relation card. | Accepts the displayed relation/peace offer. | none | not tested | |
| Mod Hub — Group — Join faction (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Join twice on an offer for the selected group. | Joins the faction if still allowed. | none | not tested | |
| Mod Hub — Group — Leave faction (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Leave faction twice. | Leaves if allowed; changed consequences must be reviewed again. | none | not tested | |
| Mod Hub — Group — Call retained creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Call on an available saved creature. | Calls that individual, keeping its saved state. | none | not tested | |
| Mod Hub — Group — Send away retained creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Send away on a live called creature. | Dismisses the body while keeping its saved record. | none | not tested | |
| Mod Hub — Group — Call missing-body creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Call twice when its prior body could not be found (group creature). | Acknowledges the risk and calls the creature if allowed. | none | not tested | |
| Mod Hub — Group — Send away missing-body creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Send away twice when its prior body could not be found. | Acknowledges the risk and records the creature as away if allowed. | none | not tested | |
| Mod Hub — Group — Revive retained creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Wait out the delay, have the displayed cost, then click Revive twice. | Revives the saved creature. | none | not tested | |
| Mod Hub — Group — Tell: order (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Tell on a called creature. | Cycles its order to the one shown on the button. | none | not tested | |
| Mod Hub — Group — Give held item (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Hold allowed gear, then click Give held item. | Transfers that item to the creature. | none | not tested | |
| Mod Hub — Group — Take gear back (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Take item back on a stored item card. | Returns that item if the shown gear still matches. | none | not tested | |
| Mod Hub — Group — Release retained creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Click Release twice. | Removes the retained relationship with the consequences shown. | none | not tested | |
| /hx-hub — Summons page | `/hx-hub` → Summons | Available kinds, active unnamed summons, personal retained creatures, incoming gifts and waiting gear. | NamedSummonTest#theHubCallsRenamesAndSendsAway | not tested | |
| /hx-hub — Summons — Call unnamed summon | `/hx-hub` → Summons: Click Call on an available kind. | Calls one instance. | NamedSummonTest#theButtonsOfAKindRunOffThePageThreadToo | not tested | |
| /hx-hub — Summons — Dismiss unnamed summons | `/hx-hub` → Summons: Click Dismiss on Send them away. | Dismisses unnamed summons. | NamedSummonTest#theButtonsOfAKindRunOffThePageThreadToo | not tested | |
| /hx-hub — Summons — Name unnamed summon | `/hx-hub` → Summons: Type a name on an eligible active summon, then Name. | Creates a saved named record. | NamedSummonTest#theHubNamesFromATextFieldOffThePageThread | not tested | |
| /hx-hub — Summons — Choose gift recipient | `/hx-hub` → Summons: Type a player name and click Choose. | Shows eligible creatures available to give to that player. | AdoptedCreatureTest#theSummonsTabGivesToATypedPlayerAndShowsThemTheOffer | not tested | |
| /hx-hub — Summons — Give creature to player | `/hx-hub` → Summons: Pick a recipient, then click Give twice on an adopted creature. | Sends the transfer offer to that player. | AdoptedCreatureTest#theSummonsTabGivesToATypedPlayerAndShowsThemTheOffer | not tested | |
| /hx-hub — Summons — Give to group | `/hx-hub` → Summons: With a group selected, click Give to group twice. | Transfers the creature to the selected group if allowed. | AdoptedCreatureTest#theHubGivesToTheGroupShownEvenWhenTheSelectionChangesBetweenPresses | not tested | |
| /hx-hub — Summons — Accept creature gift | `/hx-hub` → Summons: Click Accept on the incoming creature card. | Accepts the offered creature. | AdoptedCreatureTest#theSummonsTabGivesToATypedPlayerAndShowsThemTheOffer | not tested | |
| /hx-hub — Summons — Collect creature gear | `/hx-hub` → Summons: Click Collect on a waiting gear card. | Returns waiting gear to inventory. | GearCommandsTest#theWaitingCardIsGoneAfterCollectOnTheNextDraw | not tested | |
| /hx-hub — Summons — Call retained creature | `/hx-hub` → Summons: Click Call on an available saved creature. | Calls that individual, keeping its saved state. | NamedSummonTest#theHubCallsRenamesAndSendsAway | not tested | |
| /hx-hub — Summons — Send away retained creature | `/hx-hub` → Summons: Click Send away on a live called creature. | Dismisses the body while keeping its saved record. | NamedSummonTest#theHubCallsRenamesAndSendsAway | not tested | |
| /hx-hub — Summons — Call missing-body creature | `/hx-hub` → Summons: Click Call twice when its prior body could not be found. | Acknowledges the risk and calls the creature if allowed. | none | not tested | |
| /hx-hub — Summons — Send away missing-body creature | `/hx-hub` → Summons: Click Send away twice when its prior body could not be found. | Acknowledges the risk and records the creature as away if allowed. | none | not tested | |
| /hx-hub — Summons — Revive retained creature | `/hx-hub` → Summons: Wait out the delay, have the displayed cost, then click Revive twice. | Revives the saved creature. | none | not tested | |
| /hx-hub — Summons — Tell: order | `/hx-hub` → Summons: Click Tell on a called creature. | Cycles its order to the one shown on the button. | none | not tested | |
| /hx-hub — Summons — Rename retained creature | `/hx-hub` → Summons: Enter a new name and click Rename. | Saves the new name. | NamedSummonTest#theHubCallsRenamesAndSendsAway | not tested | |
| /hx-hub — Summons — Give held item | `/hx-hub` → Summons: Hold allowed gear, then click Give held item. | Transfers that item to the creature. | none | not tested | |
| /hx-hub — Summons — Take gear back | `/hx-hub` → Summons: Click Take item back on a stored item card. | Returns that item if the shown gear still matches. | GearCommandsTest#takeBackThroughTheSummonsTab | not tested | |
| /hx-hub — Summons — Release retained creature | `/hx-hub` → Summons: Click Release twice. | Removes the retained relationship with the consequences shown. | NamedSummonTest#theHubReleasesOnTheSecondPressAndAsksAgainWhenTheConsequencesChanged | not tested | |
| Mod Hub — Summons page (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons | Available kinds, active unnamed summons, personal retained creatures, incoming gifts and waiting gear. | MovedPagesTest#pagesWithSlowButtonsNeedAControlCoreThatCanAnswerThemLater | not tested | |
| Mod Hub — Summons — Call unnamed summon (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Call on an available kind. | Calls one instance. | none | not tested | |
| Mod Hub — Summons — Dismiss unnamed summons (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Dismiss on Send them away. | Dismisses unnamed summons. | none | not tested | |
| Mod Hub — Summons — Give to group (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: With a group selected, click Give to group twice. | Transfers the creature to the selected group if allowed. | none | not tested | |
| Mod Hub — Summons — Accept creature gift (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Accept on the incoming creature card. | Accepts the offered creature. | none | not tested | |
| Mod Hub — Summons — Collect creature gear (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Collect on a waiting gear card. | Returns waiting gear to inventory. | none | not tested | |
| Mod Hub — Summons — Call retained creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Call on an available saved creature. | Calls that individual, keeping its saved state. | none | not tested | |
| Mod Hub — Summons — Send away retained creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Send away on a live called creature. | Dismisses the body while keeping its saved record. | none | not tested | |
| Mod Hub — Summons — Call missing-body creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Call twice when its prior body could not be found. | Acknowledges the risk and calls the creature if allowed. | none | not tested | |
| Mod Hub — Summons — Send away missing-body creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Send away twice when its prior body could not be found. | Acknowledges the risk and records the creature as away if allowed. | none | not tested | |
| Mod Hub — Summons — Revive retained creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Wait out the delay, have the displayed cost, then click Revive twice. | Revives the saved creature. | none | not tested | |
| Mod Hub — Summons — Tell: order (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Tell on a called creature. | Cycles its order to the one shown on the button. | none | not tested | |
| Mod Hub — Summons — Give held item (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Hold allowed gear, then click Give held item. | Transfers that item to the creature. | none | not tested | |
| Mod Hub — Summons — Take gear back (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Take item back on a stored item card. | Returns that item if the shown gear still matches. | none | not tested | |
| Mod Hub — Summons — Release retained creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Click Release twice. | Removes the retained relationship with the consequences shown. | none | not tested | |
| /hx-hub — Constructs page | `/hx-hub` → Constructs | Saved blueprint cards with each size and current selection. | ConstructServiceTest#theSecondPressDoesNotDeleteAShapeThatWasSavedAgain | not tested | |
| /hx-hub — Constructs — Choose | `/hx-hub` → Constructs: Click Choose on another blueprint. | Selects the blueprint used by the construct power. | none | not tested | |
| /hx-hub — Constructs — Delete | `/hx-hub` → Constructs: Click Delete twice on a saved blueprint. | Deletes the blueprint. | ConstructServiceTest#theSecondPressDoesNotDeleteAShapeThatWasSavedAgain | not tested | |
| Mod Hub — Constructs page | /cc-hub → Mod Hub → Constructs | Saved blueprint cards with each size and current selection. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Constructs — Choose | /cc-hub → Mod Hub → Constructs: Click Choose on another blueprint. | Selects the blueprint used by the construct power. | none | not tested | |
| Mod Hub — Constructs — Delete | /cc-hub → Mod Hub → Constructs: Click Delete twice on a saved blueprint. | Deletes the blueprint. | none | not tested | |
| /hx-hub — Weapons page | `/hx-hub` → Weapons | Weapon line cards with current forms and locked/available next evolutions. | MeterAndWeaponTest#theWeaponsTabHidesAWeaponNeverWieldedAndMarksAFinishedOne | not tested | |
| /hx-hub — Weapons — Evolve | `/hx-hub` → Weapons: With required progress and weapon conditions, click Evolve. | Evolves the weapon to the shown rung. | none | not tested | |
| Mod Hub — Weapons page | /cc-hub → Mod Hub → Weapons | Weapon line cards with current forms and locked/available next evolutions. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Weapons — Evolve | /cc-hub → Mod Hub → Weapons: With required progress and weapon conditions, click Evolve. | Evolves the weapon to the shown rung. | none | not tested | |
| /hx-hub — Training page | `/hx-hub` → Training | Installed drill cards. | none | not tested | |
| /hx-hub — Training — Train | `/hx-hub` → Training: Click Train on a drill. | Opens that drill's custom page. | none | not tested | |
| Mod Hub — Training page | /cc-hub → Mod Hub → Training | Installed drill cards. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Training — Train | /cc-hub → Mod Hub → Training: Click Train on a drill. | Opens that drill's custom page. | none | not tested | |
| /hx-hub — Travel page | `/hx-hub` → Travel | Known destinations with available/locked travel cards. | TravelTabTest#aFoundPlaceHasAGoButtonAndAnotherIsLocked | not tested | |
| /hx-hub — Travel — Go | `/hx-hub` → Travel: Click Go on an available destination. | Travels to it or reports why travel failed. | none | not tested | |
| Mod Hub — Travel page | /cc-hub → Mod Hub → Travel | Known destinations with available/locked travel cards. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Travel — Go | /cc-hub → Mod Hub → Travel: Click Go on an available destination. | Travels to it or reports why travel failed. | none | not tested | |
| /hx-hub — Bonds page | `/hx-hub` → Bonds | Current bond cards sorted for the player. | BondServiceTest#theBondsTabShowsTheStageAndEndsOnlyOnTheSecondPress | not tested | |
| /hx-hub — Bonds — End | `/hx-hub` → Bonds: Click End twice on a bond. | Ends that bond if still present. | BondServiceTest#theBondsTabShowsTheStageAndEndsOnlyOnTheSecondPress | not tested | |
| Mod Hub — Bonds page | /cc-hub → Mod Hub → Bonds | Current bond cards sorted for the player. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Bonds — End | /cc-hub → Mod Hub → Bonds: Click End twice on a bond. | Ends that bond if still present. | none | not tested | |
| /hx-hub — Spell page | `/hx-hub` → Spell | Known elements and shapes, strength controls and compose card. | CustomSpellServiceTest#composedOnTheSpellTab | not tested | |
| /hx-hub — Spell — Choose element | `/hx-hub` → Spell: Click Choose on a known element. | Changes the selected element. | CustomSpellServiceTest#composedOnTheSpellTab | not tested | |
| /hx-hub — Spell — Choose shape | `/hx-hub` → Spell: Click Choose on a known shape. | Changes the selected shape. | CustomSpellServiceTest#composedOnTheSpellTab | not tested | |
| /hx-hub — Spell — Weaker | `/hx-hub` → Spell: Click Weaker. | Reduces strength, down to 1. | CustomSpellServiceTest#composedOnTheSpellTab | not tested | |
| /hx-hub — Spell — Stronger | `/hx-hub` → Spell: Click Stronger. | Increases strength, up to your limit. | CustomSpellServiceTest#composedOnTheSpellTab | not tested | |
| /hx-hub — Spell — Compose | `/hx-hub` → Spell: Choose both parts, then click Compose. | Builds the spell choice with the displayed strength. | CustomSpellServiceTest#composedOnTheSpellTab | not tested | |
| Mod Hub — Spell page | /cc-hub → Mod Hub → Spell | Known elements and shapes, strength controls and compose card. | HubPagesTest#thePagesAreMadeWithTheirIdsAndTranslatedNames | not tested | |
| Mod Hub — Spell — Choose element | /cc-hub → Mod Hub → Spell: Click Choose on a known element. | Changes the selected element. | none | not tested | |
| Mod Hub — Spell — Choose shape | /cc-hub → Mod Hub → Spell: Click Choose on a known shape. | Changes the selected shape. | none | not tested | |
| Mod Hub — Spell — Weaker | /cc-hub → Mod Hub → Spell: Click Weaker. | Reduces strength, down to 1. | none | not tested | |
| Mod Hub — Spell — Stronger | /cc-hub → Mod Hub → Spell: Click Stronger. | Increases strength, up to your limit. | none | not tested | |
| Mod Hub — Spell — Compose | /cc-hub → Mod Hub → Spell: Choose both parts, then click Compose. | Builds the spell choice with the displayed strength. | none | not tested | |
| /hx-hub — Info card page | `/hx-hub` → Info card | Character info of the player looked at or selected plus online player cards. | InfoTabTest#thePlayerLookedAtIsShownFirstAndTheOthersCanBePicked | not tested | |
| /hx-hub — Info card — Look | `/hx-hub` → Info card: Click Look beside an online player. | Shows the chosen player's info in your own view. | InfoTabTest#aPickedPlayerReplacesTheOneLookedAt | not tested | |
| Mod Hub — Info card page | /cc-hub → Mod Hub → Info card | Character info of the player looked at or selected plus online player cards. | HubPagesTest#lookOnTheInfoPageShowsThatPlayerToTheOneWhoClickedOnly | not tested | |
| Mod Hub — Info card — Look | /cc-hub → Mod Hub → Info card: Click Look beside an online player. | Shows the chosen player's info in your own view. | HubPagesTest#lookOnTheInfoPageShowsThatPlayerToTheOneWhoClickedOnly | not tested | |
| /hx-hub — Actions page | `/hx-hub` → Actions | Permission-filtered command topics; selecting a topic shows its commands. | CommandScreenTest#topicsLeadToCommandsAndOnlyThoseThePlayerMayRun | not tested | |
| /hx-hub — Actions — Open topic | `/hx-hub` → Actions: Click Open on a topic card. | Lists its allowed commands. | CommandScreenTest#topicsLeadToCommandsAndOnlyThoseThePlayerMayRun | not tested | |
| /hx-hub — Actions — Choose command | `/hx-hub` → Actions: Click Choose on an allowed command card. | Opens its argument and Run view. | CommandScreenTest#pickedAndTypedValuesReachTheHandlerInOrderThroughItsGate | not tested | |
| /hx-hub — Actions — Command argument page | `/hx-hub` → Actions: Choose a command that takes arguments. | Shows current argument values, typed inputs and offered picks. | CommandScreenTest#pickedAndTypedValuesReachTheHandlerInOrderThroughItsGate | not tested | |
| /hx-hub — Actions — Set argument | `/hx-hub` → Actions: Type a value and click Set. | Stores that value on the current command. | CommandScreenTest#pickedAndTypedValuesReachTheHandlerInOrderThroughItsGate | not tested | |
| /hx-hub — Actions — Pick argument option | `/hx-hub` → Actions: Click Pick on a suggested value. | Uses the value for that argument. | CommandScreenTest#pickedAndTypedValuesReachTheHandlerInOrderThroughItsGate | not tested | |
| /hx-hub — Actions — Run command | `/hx-hub` → Actions: Complete required arguments; click Run (again if asked). | Calls the registered handler through its permission/confirmation gates and displays its answer. | CommandScreenTest#pickedAndTypedValuesReachTheHandlerInOrderThroughItsGate | not tested | |
| /hx-hub — Actions — Back from command | `/hx-hub` → Actions: Click Back from the command view. | Returns to its topic's command list. | CommandScreenTest#topicsLeadToCommandsAndOnlyThoseThePlayerMayRun | not tested | |
| /hx-hub — Encounters page | `/hx-hub` → Encounters (encounter permission) | With encounter permission, installed encounter cards and running encounters with location and fighter counts. | EncounterCommandsTest#theTabStartsAndStops | not tested | |
| /hx-hub — Encounters — Start here | `/hx-hub` → Encounters: Click Start here on an installed encounter. | Starts that encounter where you stand. | EncounterCommandsTest#theTabStartsAndStops | not tested | |
| /hx-hub — Encounters — Stop | `/hx-hub` → Encounters: Click Stop twice on a running encounter. | Stops that run. | EncounterCommandsTest#theTabStartsAndStops | not tested | |
| Mod Hub — Encounters page | /cc-hub → Mod Hub → Encounters (encounter permission) | With encounter permission, installed encounter cards and running encounters with location and fighter counts. | MovedPagesTest#adminPagesAreForAdminsOnly | not tested | |
| Mod Hub — Encounters — Start here | /cc-hub → Mod Hub → Encounters: Click Start here on an installed encounter. | Starts that encounter where you stand. | none | not tested | |
| Mod Hub — Encounters — Stop | /cc-hub → Mod Hub → Encounters: Click Stop twice on a running encounter. | Stops that run. | none | not tested | |
| /hx-hub — Rivals page | `/hx-hub` → Rivals (rivals enabled) | When rivals enabled, hunt preference and personal rival, reward and status cards. | RivalCommandsTest#aPlayerSeesTheirOwnRivals | not tested | |
| /hx-hub — Rivals — Switch off | `/hx-hub` → Rivals: Click Switch off on Rivals may hunt me. | Opts out of rival hunts. | RivalCommandsTest#aPlayerSwitchesRivalsOffAndOn | not tested | |
| /hx-hub — Rivals — Switch on | `/hx-hub` → Rivals: Click Switch on on Rivals may hunt me. | Opts back in. | RivalCommandsTest#aPlayerSwitchesRivalsOffAndOn | not tested | |
| Mod Hub — Rivals page | /cc-hub → Mod Hub → Rivals (rivals enabled) | When rivals enabled, hunt preference and personal rival, reward and status cards. | HubPagesTest#theRivalsPageIsThereOnlyWhileRivalsAreOn | not tested | |
| Mod Hub — Rivals — Switch off | /cc-hub → Mod Hub → Rivals: Click Switch off on Rivals may hunt me. | Opts out of rival hunts. | none | not tested | |
| Mod Hub — Rivals — Switch on | /cc-hub → Mod Hub → Rivals: Click Switch on on Rivals may hunt me. | Opts back in. | none | not tested | |
| /hx-hub — All rivals page | `/hx-hub` → All rivals (rivals admin permission) | With rivals admin permission, lists rivals and persons with rivalry history. | RivalCommandsTest#anAdminSendsEndsAndForgetsInTheTab | not tested | |
| /hx-hub — All rivals — Send now | `/hx-hub` → All rivals: Click Send now on an eligible rival. | Sends the rival after its target now. | RivalCommandsTest#anAdminSendsEndsAndForgetsInTheTab | not tested | |
| /hx-hub — All rivals — End rival | `/hx-hub` → All rivals: Click End twice on the rival. | Ends that rival. | RivalCommandsTest#anAdminSendsEndsAndForgetsInTheTab | not tested | |
| /hx-hub — All rivals — Forget player | `/hx-hub` → All rivals: Click Forget twice for a player. | Clears the displayed player's rival history. | RivalCommandsTest#anAdminSendsEndsAndForgetsInTheTab | not tested | |
| Mod Hub — All rivals page | /cc-hub → Mod Hub → All rivals (rivals admin permission) | With rivals admin permission, lists rivals and persons with rivalry history. | HubPagesTest#theRivalAdminPageIsOnlyForWhoMayEndRivals | not tested | |
| Mod Hub — All rivals — Send now | /cc-hub → Mod Hub → All rivals: Click Send now on an eligible rival. | Sends the rival after its target now. | none | not tested | |
| Mod Hub — All rivals — End rival | /cc-hub → Mod Hub → All rivals: Click End twice on the rival. | Ends that rival. | none | not tested | |
| Mod Hub — All rivals — Forget player | /cc-hub → Mod Hub → All rivals: Click Forget twice for a player. | Clears the displayed player's rival history. | none | not tested | |
| /hx-hub — All groups page | `/hx-hub` → All groups (admin permission) | Admin group, war, contract, faction, disputed items/damage, lost creatures and camp cards. | HubAllGroupsTest#itListsGroupsWarsContractsAndMoves | not tested | |
| /hx-hub — All groups — Settle: It moved | `/hx-hub` → All groups: On disputed items click Settle on It moved and confirm. | Records the item move as having happened. | HubAllGroupsTest#anUnknownMoveOffersBothAnswersWithTheWarningInView | not tested | |
| /hx-hub — All groups — Settle: It did not move | `/hx-hub` → All groups: On disputed items click Settle on It did not move and confirm. | Records that the move did not happen. | none | not tested | |
| /hx-hub — All groups — End war | `/hx-hub` → All groups: Click End twice on a war. | Ends it, leaving the sides neutral. | HubAllGroupsTest#itListsGroupsWarsContractsAndMoves | not tested | |
| /hx-hub — All groups — Cancel contract | `/hx-hub` → All groups: Click Cancel twice on a contract. | Cancels the contract without waiting for both sides. | HubAllGroupsTest#itListsGroupsWarsContractsAndMoves | not tested | |
| /hx-hub — All groups — End faction | `/hx-hub` → All groups: Click End twice on a faction. | Disbands the faction and ends the displayed wars affected by it. | HubAllGroupsTest#onlyAdminsSeeAFactionAndTheyAreToldWhichWarsEndingItEnds | not tested | |
| /hx-hub — All groups — Set owner | `/hx-hub` → All groups: Type player name or ID and click Set owner. | Selects the player for adoption. | none | not tested | |
| /hx-hub — All groups — Look around | `/hx-hub` → All groups: Click Look around on Creatures near you. | Lists eligible nearby creature bodies. | none | not tested | |
| /hx-hub — All groups — Adopt | `/hx-hub` → All groups: On a nearby creature click Adopt twice. | Saves that creature for the displayed owner. | none | not tested | |
| /hx-hub — All groups — Release unowned creature | `/hx-hub` → All groups: Click Release twice on an unowned creature. | Releases the retained creature. | none | not tested | |
| /hx-hub — All groups — Release absent creature | `/hx-hub` → All groups: Click Release twice on an absent owner's creature. | Releases the retained creature. | none | not tested | |
| /hx-hub — All groups — Revive creature as admin | `/hx-hub` → All groups: Click Revive on an eligible dead creature. | Revives the creature by the admin path. | none | not tested | |
| /hx-hub — All groups — Search named summons | `/hx-hub` → All groups: Type owner/name search and click Search. | Lists matching saved names and owners. | NamedSummonTest#theAdminHubShowsSomeNamesSaysHowManyMoreAndSearches | not tested | |
| /hx-hub — All groups — Reset name | `/hx-hub` → All groups: Click Reset name twice on a search result. | Resets that saved name. | NamedSummonTest#anAdminTakesANameInTheHubWithTwoPresses | not tested | |
| /hx-hub — All groups — Start camp | `/hx-hub` → All groups: Click Start on a stopped camp. | Resumes the camp. | CampDriverTest#theAllGroupsTabStopsStartsRanksAndRemovesACamp | not tested | |
| /hx-hub — All groups — Stop camp | `/hx-hub` → All groups: Click Stop on a running camp. | Stops the camp. | CampDriverTest#theAllGroupsTabStopsStartsRanksAndRemovesACamp | not tested | |
| /hx-hub — All groups — Set camp member rank | `/hx-hub` → All groups: Type rank next to a member and click Set rank. | Changes their rank; CC page shows member read-only. | CampDriverTest#theAllGroupsTabStopsStartsRanksAndRemovesACamp | not tested | |
| /hx-hub — All groups — Remove camp | `/hx-hub` → All groups: Click Remove twice and review the stakes. | Removes the camp. | CampDriverTest#theAllGroupsTabStopsStartsRanksAndRemovesACamp | not tested | |
| Mod Hub — All groups page (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups (admin permission) | Admin group, war, contract, faction, disputed items/damage, lost creatures and camp cards. | MovedPagesTest#adminPagesAreForAdminsOnly | not tested | |
| Mod Hub — All groups — Settle: It moved (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: On disputed items click Settle on It moved and confirm. | Records the item move as having happened. | none | not tested | |
| Mod Hub — All groups — Settle: It did not move (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: On disputed items click Settle on It did not move and confirm. | Records that the move did not happen. | none | not tested | |
| Mod Hub — All groups — End war (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click End twice on a war. | Ends it, leaving the sides neutral. | none | not tested | |
| Mod Hub — All groups — Cancel contract (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Cancel twice on a contract. | Cancels the contract without waiting for both sides. | none | not tested | |
| Mod Hub — All groups — End faction (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click End twice on a faction. | Disbands the faction and ends the displayed wars affected by it. | none | not tested | |
| Mod Hub — All groups — Look around (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Look around on Creatures near you. | Lists eligible nearby creature bodies. | none | not tested | |
| Mod Hub — All groups — Adopt (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: On a nearby creature click Adopt twice (the Mod Hub cannot type an owner; uses the default unowned selection). | Saves that creature for the displayed owner. | none | not tested | |
| Mod Hub — All groups — Release unowned creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Release twice on an unowned creature. | Releases the retained creature. | none | not tested | |
| Mod Hub — All groups — Release absent creature (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Release twice on an absent owner's creature. | Releases the retained creature. | none | not tested | |
| Mod Hub — All groups — Revive creature as admin (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Revive on an eligible dead creature. | Revives the creature by the admin path. | none | not tested | |
| Mod Hub — All groups — Reset name (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Reset name twice on a search result. | Resets that saved name. | none | not tested | |
| Mod Hub — All groups — Start camp (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Start on a stopped camp. | Resumes the camp. | none | not tested | |
| Mod Hub — All groups — Stop camp (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Stop on a running camp. | Stops the camp. | none | not tested | |
| Mod Hub — All groups — Remove camp (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Click Remove twice and review the stakes. | Removes the camp. | none | not tested | |
| /hx-hub — Character — Age card | `/hx-hub` → Character: Have registered aging tracks. | Shows age per track. | none | not tested | |
| Mod Hub — Character — Age card | /cc-hub → Mod Hub → Character: Have registered aging tracks. | Shows age per track. | none | not tested | |
| /hx-hub — Character — Air card | `/hx-hub` → Character: Use a race/condition with air reserve. | Shows air and what is restricting it. | none | not tested | |
| Mod Hub — Character — Air card | /cc-hub → Mod Hub → Character: Use a race/condition with air reserve. | Shows air and what is restricting it. | none | not tested | |
| /hx-hub — Character — Exposure card | `/hx-hub` → Character: Accumulate exposure. | Shows exposure state per source. | none | not tested | |
| Mod Hub — Character — Exposure card | /cc-hub → Mod Hub → Character: Accumulate exposure. | Shows exposure state per source. | none | not tested | |
| /hx-hub — Character — Need card | `/hx-hub` → Character: Have a running need. | Shows the current need stage. | none | not tested | |
| Mod Hub — Character — Need card | /cc-hub → Mod Hub → Character: Have a running need. | Shows the current need stage. | none | not tested | |
| /hx-hub — Character — Lineage card | `/hx-hub` → Character: Have known parents/ancestors. | Shows the available ancestry. | CharacterTabTest#theLineageCardShowsOnlyWhenThereIsSomethingToSay | not tested | |
| Mod Hub — Character — Lineage card | /cc-hub → Mod Hub → Character: Have known parents/ancestors. | Shows the available ancestry. | none | not tested | |
| /hx-hub — Character — Standing card | `/hx-hub` → Character: Have registered standings. | Shows standing progress/rank. | none | not tested | |
| Mod Hub — Character — Standing card | /cc-hub → Mod Hub → Character: Have registered standings. | Shows standing progress/rank. | none | not tested | |
| /hx-hub — Character — Gene card | `/hx-hub` → Character: Have visible DNA. | Shows its visible gene entries. | none | not tested | |
| Mod Hub — Character — Gene card | /cc-hub → Mod Hub → Character: Have visible DNA. | Shows its visible gene entries. | none | not tested | |
| /hx-hub — Character — Attribute stat card | `/hx-hub` → Character: Use an attribute with no available spend. | Shows its current value without a spend button. | none | not tested | |
| Mod Hub — Character — Attribute stat card | /cc-hub → Mod Hub → Character: Use an attribute with no available spend. | Shows its current value without a spend button. | none | not tested | |
| /hx-hub — Character — Chosen/blocked path card | `/hx-hub` → Character: Select a path or lose eligibility for one. | Shows the existing choice or lock reason. | none | not tested | |
| Mod Hub — Character — Chosen/blocked path card | /cc-hub → Mod Hub → Character: Select a path or lose eligibility for one. | Shows the existing choice or lock reason. | none | not tested | |
| /hx-hub — Abilities — Ability card | `/hx-hub` → Abilities: Acquire or register an ability. | Shows ability name, status and any assigned slot. | ScreensTest#theAbilitiesTabListsEveryAbilityWhoseItIsAndItsSlot | not tested | |
| Mod Hub — Abilities — Ability card | /cc-hub → Mod Hub → Abilities: Acquire or register an ability. | Shows ability name, status and any assigned slot. | none | not tested | |
| /hx-hub — Traits — Trait card | `/hx-hub` → Traits: Gain a trait. | Shows trait and combined value. | ScreensTest#theTraitsTabShowsTraitsAndLooks | not tested | |
| Mod Hub — Traits — Trait card | /cc-hub → Mod Hub → Traits: Gain a trait. | Shows trait and combined value. | none | not tested | |
| /hx-hub — Traits — Appearance card | `/hx-hub` → Traits: Gain a look modifier. | Shows appearance part and value. | ScreensTest#theTraitsTabShowsTraitsAndLooks | not tested | |
| Mod Hub — Traits — Appearance card | /cc-hub → Mod Hub → Traits: Gain a look modifier. | Shows appearance part and value. | none | not tested | |
| /hx-hub — Races — Race description card | `/hx-hub` → Races: After picking DNA, inspect a race card. | Shows requirements and gifts without Open picker. | none | not tested | |
| Mod Hub — Races — Race description card | /cc-hub → Mod Hub → Races: After picking DNA, inspect a race card. | Shows requirements and gifts without Open picker. | none | not tested | |
| /hx-hub — Quests — Prerequisite-locked quest card | `/hx-hub` → Quests: Have an unclaimed prerequisite. | Names the missing prerequisite and blocks Start. | SystemServicesTest#theQuestTabLocksAQuestAndSaysWhichQuestToClaimFirst | not tested | |
| Mod Hub — Quests — Prerequisite-locked quest card | /cc-hub → Mod Hub → Quests: Have an unclaimed prerequisite. | Names the missing prerequisite and blocks Start. | none | not tested | |
| /hx-hub — Quests — Otherwise unavailable quest card | `/hx-hub` → Quests: Fail an availability condition. | Shows the locked quest and reason. | none | not tested | |
| Mod Hub — Quests — Otherwise unavailable quest card | /cc-hub → Mod Hub → Quests: Fail an availability condition. | Shows the locked quest and reason. | none | not tested | |
| /hx-hub — Quests — Active quest card | `/hx-hub` → Quests: Start a quest and make partial progress. | Displays objective counters; Track or On your screen where eligible. | TrackerTest#theQuestTabTracksAStartedQuestAndShowsThatItDid | not tested | |
| Mod Hub — Quests — Active quest card | /cc-hub → Mod Hub → Quests: Start a quest and make partial progress. | Displays objective counters; Track or On your screen where eligible. | none | not tested | |
| /hx-hub — Quests — Claimed quest card | `/hx-hub` → Quests: Claim a quest. | Shows claimed state without Claim. | none | not tested | |
| Mod Hub — Quests — Claimed quest card | /cc-hub → Mod Hub → Quests: Claim a quest. | Shows claimed state without Claim. | none | not tested | |
| /hx-hub — Shop — Already-bought offer card | `/hx-hub` → Shop: Buy a one-time offer, reopen Shop. | Shows bought state without Buy. | none | not tested | |
| Mod Hub — Shop — Already-bought offer card | /cc-hub → Mod Hub → Shop: Buy a one-time offer, reopen Shop. | Shows bought state without Buy. | none | not tested | |
| /hx-hub — Shop — Locked offer card | `/hx-hub` → Shop: Fail an offer requirement. | Shows the refusal rather than Buy. | none | not tested | |
| Mod Hub — Shop — Locked offer card | /cc-hub → Mod Hub → Shop: Fail an offer requirement. | Shows the refusal rather than Buy. | none | not tested | |
| /hx-hub — Group — Contracts not being saved card | `/hx-hub` → Group: With contract persistence unavailable open Group. | Shows warning. | HubContractsTest#theTabSaysFirstWhenContractsAreNotSaved | not tested | |
| Mod Hub — Group — Contracts not being saved card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: With contract persistence unavailable open Group. | Shows warning. | none | not tested | |
| /hx-hub — Group — Groups not being saved card | `/hx-hub` → Group: With group persistence unavailable open Group. | Shows warning. | HubGroupTabTest#theTabSaysFirstWhenNothingIsBeingSaved | not tested | |
| Mod Hub — Group — Groups not being saved card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: With group persistence unavailable open Group. | Shows warning. | none | not tested | |
| /hx-hub — Group — No main group card | `/hx-hub` → Group: Open with no main group. | Shows the status/reason and available invitations or memberships. | HubGroupTabTest#theTabSaysWhyThereIsNoMainGroup | not tested | |
| Mod Hub — Group — No main group card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Open with no main group. | Shows the status/reason and available invitations or memberships. | none | not tested | |
| /hx-hub — Group — Member roster card | `/hx-hub` → Group: Select a group with members. | Shows a card per member with rank. | none | not tested | |
| Mod Hub — Group — Member roster card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Select a group with members. | Shows a card per member with rank. | none | not tested | |
| /hx-hub — Group — Group perk card | `/hx-hub` → Group: Select a group with a perk. | Shows perk name/details. | none | not tested | |
| Mod Hub — Group — Group perk card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Select a group with a perk. | Shows perk name/details. | none | not tested | |
| /hx-hub — Group — Partner online roster card | `/hx-hub` → Group: Have eligible shared online visibility. | Shows the partners' online people when visible. | none | not tested | |
| Mod Hub — Group — Partner online roster card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Have eligible shared online visibility. | Shows the partners' online people when visible. | none | not tested | |
| /hx-hub — Group — Retained creature status/ties card | `/hx-hub` → Group: Select a group with retained creatures. | Shows personal ties and current status; viewers without authority cannot act. | none | not tested | |
| Mod Hub — Group — Retained creature status/ties card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Group: Select a group with retained creatures. | Shows personal ties and current status; viewers without authority cannot act. | none | not tested | |
| /hx-hub — Summons — Creature saving warning card | `/hx-hub` → Summons: Open with unreadable/unsaved creature data. | Shows the warning instead of risking discarded changes. | AdoptedCreatureTest#theScreensSayWhenCreaturesAreNotBeingSaved | not tested | |
| Mod Hub — Summons — Creature saving warning card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Open with unreadable/unsaved creature data. | Shows the warning instead of risking discarded changes. | none | not tested | |
| /hx-hub — Summons — Retained creature status/ties card | `/hx-hub` → Summons: Have a saved creature with current status, ties or gear. | Shows associated titles, health/location/order and restrictions when applicable. | AdoptedCreatureTest#eachCreatureCardSaysHowItIsAndWhere | not tested | |
| Mod Hub — Summons — Retained creature status/ties card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → Summons: Have a saved creature with current status, ties or gear. | Shows associated titles, health/location/order and restrictions when applicable. | none | not tested | |
| /hx-hub — Rivals — Rival details card | `/hx-hub` → Rivals: Acquire a rival. | Shows current hunt status, scars, reward and related facts. | RivalCommandsTest#aRivalsCardListsItsScars | not tested | |
| Mod Hub — Rivals — Rival details card | /cc-hub → Mod Hub → Rivals: Acquire a rival. | Shows current hunt status, scars, reward and related facts. | none | not tested | |
| /hx-hub — All rivals — Rival with no Send now action card | `/hx-hub` → All rivals: View a rival in a state where sending is unavailable. | Shows status/details without Send now. | none | not tested | |
| Mod Hub — All rivals — Rival with no Send now action card | /cc-hub → Mod Hub → All rivals: View a rival in a state where sending is unavailable. | Shows status/details without Send now. | none | not tested | |
| /hx-hub — All groups — Damaged entries card | `/hx-hub` → All groups: As admin view held or unreadable entries. | Lists damage or preserved unreadable copies. | none | not tested | |
| Mod Hub — All groups — Damaged entries card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: As admin view held or unreadable entries. | Lists damage or preserved unreadable copies. | none | not tested | |
| /hx-hub — All groups — Disputed items, occurrence known card | `/hx-hub` → All groups: Open with a recorded partial or settled movement. | Shows items and movement details with only applicable settlement actions. | none | not tested | |
| Mod Hub — All groups — Disputed items, occurrence known card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Open with a recorded partial or settled movement. | Shows items and movement details with only applicable settlement actions. | none | not tested | |
| /hx-hub — All groups — Group record card | `/hx-hub` → All groups: As admin view existing groups. | Shows group details in its display card. | none | not tested | |
| Mod Hub — All groups — Group record card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: As admin view existing groups. | Shows group details in its display card. | none | not tested | |
| /hx-hub — All groups — Camp read-only card | `/hx-hub` → All groups: Inspect an unmanageable camp or game village. | Shows its status without destructive options. | CampDriverTest#aVillageOfTheGameCannotBeStoppedStartedOrRemoved | not tested | |
| Mod Hub — All groups — Camp read-only card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Inspect an unmanageable camp or game village. | Shows its status without destructive options. | none | not tested | |
| Mod Hub — All groups — Camp member rank, read-only card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Inspect a member on the ControlCore page. | Displays rank; editing uses the legacy page. | none | not tested | |
| /hx-hub — All groups — Named search overflow card | `/hx-hub` → All groups: Search when more saved names match than the display cap. | Shows that more entries exist. | NamedSummonTest#theAdminHubShowsSomeNamesSaysHowManyMoreAndSearches | not tested | |
| Mod Hub — All groups — Named search overflow card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Search when more saved names match than the display cap. | Shows that more entries exist. | none | not tested | |
| /hx-hub — All groups — Retained creature ties/status card | `/hx-hub` → All groups: Search or inspect retained creatures as admin. | Shows ties and status if available. | none | not tested | |
| Mod Hub — All groups — Retained creature ties/status card (needs ControlCore 0.30.0) | /cc-hub → Mod Hub → All groups: Search or inspect retained creatures as admin. | Shows ties and status if available. | none | not tested | |
| /hx-hub — Travel — Locked destination card | `/hx-hub` → Travel: Find a locked or not-yet-known destination. | Shows its restricted status without Go. | TravelTabTest#aFoundPlaceHasAGoButtonAndAnotherIsLocked | not tested | |
| Mod Hub — Travel — Locked destination card | /cc-hub → Mod Hub → Travel: Find a locked or not-yet-known destination. | Shows its restricted status without Go. | none | not tested | |
| /hx-hub — Weapons — Current weapon card | `/hx-hub` → Weapons: Wield a weapon on an evolution line. | Shows current rung/mastery; finished rung is marked complete. | none | not tested | |
| Mod Hub — Weapons — Current weapon card | /cc-hub → Mod Hub → Weapons: Wield a weapon on an evolution line. | Shows current rung/mastery; finished rung is marked complete. | none | not tested | |
| /hx-hub — Weapons — Locked evolution card | `/hx-hub` → Weapons: Fail the next form's requirements. | Shows its refusal and hides Evolve. | none | not tested | |
| Mod Hub — Weapons — Locked evolution card | /cc-hub → Mod Hub → Weapons: Fail the next form's requirements. | Shows its refusal and hides Evolve. | none | not tested | |
| /hx-hub — Info card — Looked-at or selected player details card | `/hx-hub` → Info card: Look at a player or use Look. | Shows the person's character information. | InfoTabTest#aPickedPlayerReplacesTheOneLookedAt | not tested | |
| Mod Hub — Info card — Looked-at or selected player details card | /cc-hub → Mod Hub → Info card: Look at a player or use Look. | Shows the person's character information. | none | not tested | |
| /hx-hub — Actions — Command answer card | `/hx-hub` → Actions: Run a command that responds. | Shows each response line in its own card. | CommandScreenTest#pickedAndTypedValuesReachTheHandlerInOrderThroughItsGate | not tested | |
| Actions - topic list | `/hx-hub` > Actions | One card per command group you may use: . | none | not tested | |
| Actions - topic: Open, Back | Click Open on a topic, then Back | Lists that group's allowed commands, then returns. | none | not tested | |
| Actions - command: Choose, Back | Choose a command, then Back | Opens an empty form for it, then returns to the list. | none | not tested | |
| Actions - command form: Set | Type a value and click Set on a field | Keeps the value; nothing runs. | none | not tested | |
| Actions - command form: Run | Fill the fields and click Run (one form per command in the Commands table) | Same result as typing the command, asking first where it asks. | none | not tested | |

### Static `.ui` audit

Checked 63 layouts across Azure, BloodMoon, and Grimoire. Compared literal and constructed Java selectors with their actual root or repeated-row layout (including six wheel slots, four sequence keys, and six tree fact labels). Found no missing HelixCore element ID and no `%` asset-localization tokens to validate against the letters/digits/dots rule. Text resolved in Java uses ControlCore `Text.key`, not the Hytale `.ui` `%` parser; literal HelixCore keys in the audited UI Java resolve in all three `.lang` files.

Confirmed defects:

- **Race reset can skip a fresh confirmation.** `src/main/java/net/ofatech/helixcore/Main.java:2122` creates one shared reset confirmation store. `src/main/java/net/ofatech/helixcore/application/hud/RacePick.java:293` calls it without requiring that this page has already asked, and `src/main/java/net/ofatech/helixcore/infrastructure/platforms/hytale/HytaleRacePicker.java:166` closes the page without clearing the stored confirmation. First press Become, close, reopen and pick the same options within 30 seconds: the first Become in that reopened picker can submit the reset and charge the item. The same stored first press also persists through Choose another race and returning to the identical selection.
- **Five UI strings stay English in non-English play.** The legacy hub header never sets `#Wheel.Text`, `#Accessories.Text`, or `#CloseButton.Text` (`src/main/java/net/ofatech/helixcore/infrastructure/platforms/hytale/HytaleHub.java:109–113`). Each theme's `src/main/resources/Common/UI/Custom/Pages/HelixCore/{Azure,BloodMoon,Grimoire}/Hub.ui:25,31,37` hardcodes the three values. The accessory page likewise hardcodes the headings in each theme's `Accessories.ui:28,62`; `src/main/java/net/ofatech/helixcore/infrastructure/platforms/hytale/HytaleAccessories.java:109–116,200–227` sets other elements only.

## Settings, permissions, keys, assets and pack types

Read-only inventory of the current checkout. “Automatic test” records an inspected test, not an execution result. An architectural or resource test covers static wiring only. IDs in the referenced-assets section belong to Hytale and are not new HelixCore assets.

### Server settings

Change these in ControlCore’s server settings under HelixCore, then perform the action in the second column. Sources: `src/main/java/net/ofatech/helixcore/application/**/*Settings.java` and `application/creature/AreaService.java`.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
| --- | --- | --- | --- | --- | --- |
| `helixcore:abilities-off` | Disable a known ability category or category/group and try to cast it. | The ability is kept but casting is refused. | none | not tested | |
| `helixcore:offer-seconds` | Set 30; receive a choice offer without an explicit lifetime and stay online. | It expires after 30 online seconds. | none | not tested | |
| `helixcore:quests-reset-zone` | Set a zone distinct from UTC and cross the configured reset hour there. | Daily/weekly reset uses that zone; an invalid zone falls back to UTC. | none | not tested | |
| `helixcore:quests-reset-hour` | Set a nonzero hour; check daily and weekly quest progress before and after it. | Daily resets at that hour; weekly resets Monday at that hour. | none | not tested | |
| `helixcore:genes-radiation` | Enable with a compatible radiation provider and trigger radiation sickness with an eligible gene. | A gene change can be scheduled; disabled prevents it. | `GeneNewsTest#theSwitchIsOffTheChanceIsOnePercentAndTheTextWarnsAboutRivals` | not tested | |
| `helixcore:genes-radiation-chance` | With radiation changes enabled, compare 0% and 100% on fresh eligible players. | The roll is refused at 0% and passes at 100% if the other conditions hold. | `GeneNewsTest#theSwitchIsOffTheChanceIsOnePercentAndTheTextWarnsAboutRivals` | not tested | |
| `helixcore:hunter_level_margin` | Enter an area with pack-configured hunters; compare otherwise equal players below and at the area's maximum plus the margin. | The margin sets how far above the maximum a player must be to draw a hunter. | `AreaServiceTest#hunterSettingsAreWritableAndStartAtTenLevelsAndThirtyMinutes` | not tested | |
| `helixcore:hunter_cooldown_minutes` | Draw a hunter, then re-enter qualifying conditions before and after the cooldown. | Another attempt is allowed only once the interval elapses. | `AreaServiceTest#hunterSettingsAreWritableAndStartAtTenLevelsAndThirtyMinutes` | not tested | |
| `helixcore:rivals` | Let a configured creature kill a player with the setting off and on. | Off stops creation and return of rivals without clearing saved rivals. | `GroupSettingsTest#rivalsAreOffUntilAnAdminSwitchesThemOn` | not tested | |
| `helixcore:creature_revive_minutes` | Kill a kept creature and try reviving before and after the configured interval. | The wait runs from death, including server downtime. | `GroupSettingsTest#reviveSettingsHaveDefaultsAndNothingToPayMakesItFree` | not tested | |
| `helixcore:creature_revive_item` | Change the revive currency and revive a dead kept creature. | The configured item is charged; an empty ID makes revival free. | `GroupSettingsTest#reviveSettingsHaveDefaultsAndNothingToPayMakesItFree` | not tested | |
| `helixcore:creature_revive_count` | Set cost to zero, then to a positive number, and revive two eligible creatures. | Zero is free; the positive count is charged. | `GroupSettingsTest#reviveSettingsHaveDefaultsAndNothingToPayMakesItFree` | not tested | |
| `helixcore:creature_call_wait_seconds` | Call a kept creature, dismiss it, then try again before and after the wait. | Calls inside the interval are refused; 0 disables the wait. | none | not tested | |
| `helixcore:creature_ride_trust` | Toggle it and attempt to mount a rideable adopted creature with a configured memory rule and low familiarity. | Enabled requires familiarity of at least half and a non-hostile relationship. | none | not tested | |
| `helixcore:creatures_per_group` | Set a low limit and try giving another creature to a group already at the limit. | Additional ordinary transfers are refused; existing members of the roster stay. | `GroupSettingsTest#howManyCreaturesAreKeptAreSettings` | not tested | |
| `helixcore:creatures_per_player` | Set a low limit and try keeping another named creature at that limit. | Another ordinary kept creature is refused without removing prior entries. | `GroupSettingsTest#howManyCreaturesAreKeptAreSettings` | not tested | |
| `helixcore:creatures_per_server` | Set a low limit and use two players to reach and exceed it. | The shared roster cap prevents another ordinary addition. | `GroupSettingsTest#howManyCreaturesAreKeptAreSettings` | not tested | |
| `helixcore:groups-per-player` | Set 1 and attempt to join a second group of a different type. | The combined membership cap prevents the second join; 0 is unlimited. | `GroupSettingsTest#everyTypeHasItsOwnLimit` | not tested | |
| `helixcore:other-group-bonus` | Join two types with distinct numerical bonuses; compare 0% and 50%. | Non-main numerical group bonuses use the configured fraction and are refreshed on change. | `GroupSettingsTest#onlyTheBonusAsksForNewBonuses` | not tested | |
| `helixcore:group-limit-party` | Raise the total cap, set party cap to 1, then try joining two parties. | The second party is refused, even if the overall cap allows it. | none | not tested | |
| `helixcore:group-limit-<type>` | Load a group type from a pack, then change its separately registered limit. | Limits apply by type. The setting suffix is lowercased, substitutes `-` for invalid characters, and is capped at 100 characters. | `GroupSettingsTest#everyTypeHasItsOwnLimit` | not tested | |
| `helixcore:wars` | Attempt to declare war between qualifying groups with the setting off and on. | Off refuses war declarations. | `GroupSettingsTest#theRulesOfWarAreSettings` | not tested | |
| `helixcore:war-warning-hours` | Declare war with a nonzero warning window and check its status. | War begins after the configured warning window. | `GroupSettingsTest#theRulesOfWarAreSettings` | not tested | |
| `helixcore:wars-declared` | Set the cap to 1 and attempt to declare a second concurrent war. | The second declaration is refused. | `GroupSettingsTest#theRulesOfWarAreSettings` | not tested | |
| `helixcore:contract-offer-days` | Make a contract offer and let the configured game-day window pass before signing. | The expired offer can no longer be signed. | none | not tested | |
| `helixcore:contracts-open` | Reach the set open-contract cap, then offer another. | The extra offer is refused. | none | not tested | |
| `helixcore:contract-items` | Try offering a contract with an item clause with the setting disabled and enabled. | Disabled refuses contracts using items; permitted contracts can use item clauses. | none | not tested | |
| `helixcore:creature-gear` | Give an eligible kept creature gear with the setting off and on. | Gear handling follows the toggle; gear powers are refreshed on change. | none | not tested | |
| `helixcore:tribes-progress` | Turn off progression and visit an existing camp over multiple ticks. | Automatic progression pauses. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-new-camps` | Toggle and generate eligible new land with a camp kind opted into founding. | Automatic founding only runs when enabled. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-native-villages` | Discover a qualifying vanilla Trork village with the toggle on/off. | Only enabled villages can be taken into the camp system. | `TribeSettingsTest#theGamesVillagesAreCampsUntilAnAdminSwitchesThatOff` | not tested | |
| `helixcore:tribes-worlds` | Restrict the world list and visit matching new land in two worlds. | Tribes run only in allowed worlds. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-camp-limit` | Reach the configured server cap, then try founding another camp. | No additional camp is admitted at the cap. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-members` | Set a low normal-camp limit and wait for its members to grow. | Normal camps stop adding members at that limit. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-huts` | Set a normal-camp hut cap and let it build. | Normal camps do not exceed that hut limit. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-village-members` | Set a village limit and allow a village to recruit. | Villages stop adding members at that limit. | `TribeSettingsTest#theDefaultsAreTheStandardRules` | not tested | |
| `helixcore:tribes-village-huts` | Set a village hut cap and let it build. | Villages do not exceed that hut limit. | `TribeSettingsTest#theDefaultsAreTheStandardRules` | not tested | |
| `helixcore:tribes-towns` | Meet the town upgrade conditions with the toggle off/on. | A qualifying village can advance to town only when enabled. | `TribeSettingsTest#townsAreOnUntilAnAdminSwitchesThemOff` | not tested | |
| `helixcore:tribes-town-members` | Let a town recruit after setting its member cap. | Town recruitment stops at that cap. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-town-huts` | Set a town hut cap and let it build. | Towns do not exceed that hut limit. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-camp-distance` | Try to found an eligible camp on either side of the configured distance from another. | Founding refuses locations too close to other camps. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-spawn-distance` | Generate qualifying land inside and outside the configured spawn distance. | New camps are kept away from the spawn point. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-tree-radius` | Put an eligible tree outside a small radius, then increase it. | The camp considers the tree only once it is in range. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-banked-fellings` | Leave a camp away from players long enough to accumulate work; return. | The number of fellings saved up is capped at this value. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-hut-hours` | Remove a camp hut and wait on either side of the replacement interval. | The hut becomes eligible for replacement after that delay. | `TribeSettingsTest#eachSettingReachesItsOwnRule` | not tested | |
| `helixcore:tribes-group-camps` | Befriend a second camp as a group with this cap set to 1. | The second friendship is refused. | none | not tested | |
| `helixcore:tribes-war` | Put a group befriended by a camp at war, and compare with the toggle off/on. | Camp warriors take part in group wars only when enabled. | `TribeSettingsTest#warriorsFightInGroupWarsOnlyWhenSwitchedOn` | not tested | |

### Permission nodes

Use a non-op test player; compare granting and removing only the stated node. Source: `Main.java:241–244`, `application/runtime/HelixCommands.java:32` and guard calls.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
| --- | --- | --- | --- | --- | --- |
| `ofatech.helixcore.admin` | Try `/hx-area` or open the admin hub page. | Admin controls require the node. | `PermissionNodeTest#eachNodeGuardsItsOwnPart` | not tested | |
| `ofatech.helixcore.flight.break` | Fly with a flight power into a breakable block in an otherwise permitted area. | No flight-driven break without the node. | `PermissionNodeTest#flightBreaksNothingWithoutItsNode` | not tested | |
| `ofatech.helixcore.construct` | Use a scripted construct/design power in a permitted building area. | The construct/design action is refused without the node. | `PermissionNodeTest#eachNodeGuardsItsOwnPart` | not tested | |
| `ofatech.helixcore.encounters` | Try `/hx-encounters` and open the Encounters hub page. | The command and management page require the node. | `PermissionNodeTest#eachNodeGuardsItsOwnPart` | not tested | |
| `ofatech.helixcore.rivals` | Try `/hx-rivals` and open the rivals admin controls. | The command and admin controls require the node. | `PermissionNodeTest#eachNodeGuardsItsOwnPart` | not tested | |

### Keybinds

Source: `Main.java:1404,2070,2110,2518,3992`; the slot count is `api/AbilitiesApi.java:28`. Assign an unused binding in ControlCore for actions that have no default.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
| --- | --- | --- | --- | --- | --- |
| `helixcore:read` | Bind Read scroll and press while holding a configured scroll. | Reads it as `/hx-read` would; a race-reset item can also be handled. | none | not tested | |
| `helixcore:wheel` | Bind Skill wheel and press. | Opens the skill wheel. | none | not tested | |
| `helixcore:accessories` | Bind Accessories and press. | Opens accessory slots. | none | not tested | |
| `helixcore:hub` | Press `Alt` + the Hytale Ability 4 binding (normally `H`). | Opens the character hub. | none | not tested | |
| `helixcore:slot-1` | Put an ability into slot 1 with `/hx-slot`, bind Ability slot 1, and press it. | Uses the ability in slot 1 subject to its usual requirements. | none | not tested | |
| `helixcore:slot-2` | Put an ability into slot 2 with `/hx-slot`, bind Ability slot 2, and press it. | Uses the ability in slot 2 subject to its usual requirements. | none | not tested | |
| `helixcore:slot-3` | Put an ability into slot 3 with `/hx-slot`, bind Ability slot 3, and press it. | Uses the ability in slot 3 subject to its usual requirements. | none | not tested | |
| `helixcore:slot-4` | Put an ability into slot 4 with `/hx-slot`, bind Ability slot 4, and press it. | Uses the ability in slot 4 subject to its usual requirements. | none | not tested | |
| `helixcore:slot-5` | Put an ability into slot 5 with `/hx-slot`, bind Ability slot 5, and press it. | Uses the ability in slot 5 subject to its usual requirements. | none | not tested | |
| `helixcore:slot-6` | Put an ability into slot 6 with `/hx-slot`, bind Ability slot 6, and press it. | Uses the ability in slot 6 subject to its usual requirements. | none | not tested | |

### Shipped encounter and NPC group

There are no HelixCore block, item, or NPC role definitions under `src/main/resources`, and no Java registration of new Hytale block, item, or NPC role asset types. `HytaleEncounters` registers action builders used in encounter files; the sample and its NPC group are native Hytale JSON assets.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
| --- | --- | --- | --- | --- | --- |
| `HelixCore_Sample_Skeleton.json` | Run `/hx-encounter-start HelixCore_Sample_Skeleton` with the encounter permission. Stay in range, fight it, then stop or finish the run. | One elite skeleton; changes role around a fifth of health if it survives; clears the bar on completion. The sample has no built-in reward actions. | `SampleEncounterTest#everyPhaseIsReachedAndHandled` | not tested | |
| `HelixCore_Sample_Skeleton_Phase_2` | Run `/hx-encounter-start HelixCore_Sample_Skeleton` with the encounter permission. Resume a run with the second-phase skeleton still bound as Boss. | Recognizes `Skeleton_Elite_Phase_2` and goes straight to Phase_2. | `SampleEncounterTest#aRestartWithTheSkeletonAlreadyChangedGoesStraightToPhaseTwo` | not tested | |
| `helixcore:sample-skeleton` | Run `/hx-encounter-start HelixCore_Sample_Skeleton` with the encounter permission. Add an `encounterRewards` definition for this ID and finish the fight. | The configured actions run for eligible fighters; base checkout has no payout definition. | `SampleEncounterTest#everyPhaseIsReachedAndHandled` | not tested | |
| `HelixReward` | Use this action with a defined `Reward` in an encounter and have two players fight, with one bystander. | The payout applies only to eligible fighters. | `EncounterServiceTest#onlyThoseWhoFoughtArePaid` | not tested | |
| `HelixBeaten` | Put this action in an encounter's victory state and observe `onBeaten`. | The listener gets the winning run and fighter list once, even without prizes. | `EncounterServiceTest#beatenTellsWhoFoughtAndRaisesTheFlagOnceInARunAlsoWhenNobodyIsPaid` | not tested | |
| `HelixPhase` | Put this action with a named `Phase` in a scripted state transition and observe `onPhase`. | The named phase reaches encounter listeners. | `EncounterServiceTest#aPhaseOfTheFileReachesTheListeners` | not tested | |

### Shipped models

Source: `Server/Models/HelixCore/HelixCore_Trork.json`, `Common/NPC/HelixCore/Trork`, and `domain/model/genetics/Race.java`. Parent model, eye mesh/texture and Cream gradient exist in the installed base assets.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
| --- | --- | --- | --- | --- | --- |
| `HelixCore_Trork` | Pick Trork as a new character and view the body. | Uses the Trork parent with orange eyes and custom tusks. | none | not tested | |
| `NPC/HelixCore/Trork/Tusks.blockymodel` | Inspect the face of a Trork player using `HelixCore_Trork`. | The custom tusk geometry is attached to the face. | none | not tested | |

### Referenced NPC roles and groups

The encounter references below resolve against the installed Hytale assets. The remaining roles are vanilla roles mapped by `application/creature/BestiaryBuiltIns.java` into HelixCore entries. The aggregate `BestiaryBuiltInsTest#theBuiltInEntriesAreThirtyAndEachRoleIsInOneOfThem` checks counts and uniqueness, so it is not marked as a test of each individual role ID.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
| --- | --- | --- | --- | --- | --- |
| `Skeleton_Elite` | Run `/hx-encounter-start HelixCore_Sample_Skeleton` with the encounter permission. | The start state spawns the vanilla elite skeleton. | none | not tested | |
| `Skeleton_Elite_Phase_2` | Run `/hx-encounter-start HelixCore_Sample_Skeleton` with the encounter permission. Damage the boss to 20% without killing it. | The boss takes the vanilla second-phase role. | `SampleEncounterTest#aRestartWithTheSkeletonAlreadyChangedGoesStraightToPhaseTwo` | not tested | |
| `Skeleton_Elite_Encounter_Target` | Run `/hx-encounter-start HelixCore_Sample_Skeleton` with the encounter permission. Remain nearby until the boss appears. | The spawning-state filter finds the boss and binds the Boss target. | none | not tested | |
| `Cow` | Meet or defeat a vanilla `Cow` and open Guide → Bestiary. | Progress is attributed to `helixcore:cow`. | none | not tested | |
| `Cow_Calf` | Meet or defeat a vanilla `Cow_Calf` and open Guide → Bestiary. | Progress is attributed to `helixcore:cow`. | none | not tested | |
| `Pig` | Meet or defeat a vanilla `Pig` and open Guide → Bestiary. | Progress is attributed to `helixcore:pig`. | none | not tested | |
| `Pig_Piglet` | Meet or defeat a vanilla `Pig_Piglet` and open Guide → Bestiary. | Progress is attributed to `helixcore:pig`. | none | not tested | |
| `Chicken` | Meet or defeat a vanilla `Chicken` and open Guide → Bestiary. | Progress is attributed to `helixcore:chicken`. | none | not tested | |
| `Chicken_Chick` | Meet or defeat a vanilla `Chicken_Chick` and open Guide → Bestiary. | Progress is attributed to `helixcore:chicken`. | none | not tested | |
| `Chicken_Desert` | Meet or defeat a vanilla `Chicken_Desert` and open Guide → Bestiary. | Progress is attributed to `helixcore:chicken`. | none | not tested | |
| `Chicken_Desert_Chick` | Meet or defeat a vanilla `Chicken_Desert_Chick` and open Guide → Bestiary. | Progress is attributed to `helixcore:chicken`. | none | not tested | |
| `Sheep` | Meet or defeat a vanilla `Sheep` and open Guide → Bestiary. | Progress is attributed to `helixcore:sheep`. | none | not tested | |
| `Sheep_Lamb` | Meet or defeat a vanilla `Sheep_Lamb` and open Guide → Bestiary. | Progress is attributed to `helixcore:sheep`. | none | not tested | |
| `Goat` | Meet or defeat a vanilla `Goat` and open Guide → Bestiary. | Progress is attributed to `helixcore:goat`. | none | not tested | |
| `Goat_Kid` | Meet or defeat a vanilla `Goat_Kid` and open Guide → Bestiary. | Progress is attributed to `helixcore:goat`. | none | not tested | |
| `Horse` | Meet or defeat a vanilla `Horse` and open Guide → Bestiary. | Progress is attributed to `helixcore:horse`. | none | not tested | |
| `Horse_Foal` | Meet or defeat a vanilla `Horse_Foal` and open Guide → Bestiary. | Progress is attributed to `helixcore:horse`. | none | not tested | |
| `Rabbit` | Meet or defeat a vanilla `Rabbit` and open Guide → Bestiary. | Progress is attributed to `helixcore:rabbit`. | none | not tested | |
| `Bunny` | Meet or defeat a vanilla `Bunny` and open Guide → Bestiary. | Progress is attributed to `helixcore:rabbit`. | none | not tested | |
| `Turkey` | Meet or defeat a vanilla `Turkey` and open Guide → Bestiary. | Progress is attributed to `helixcore:turkey`. | none | not tested | |
| `Turkey_Chick` | Meet or defeat a vanilla `Turkey_Chick` and open Guide → Bestiary. | Progress is attributed to `helixcore:turkey`. | none | not tested | |
| `Boar` | Meet or defeat a vanilla `Boar` and open Guide → Bestiary. | Progress is attributed to `helixcore:boar`. | none | not tested | |
| `Boar_Piglet` | Meet or defeat a vanilla `Boar_Piglet` and open Guide → Bestiary. | Progress is attributed to `helixcore:boar`. | none | not tested | |
| `Pig_Wild` | Meet or defeat a vanilla `Pig_Wild` and open Guide → Bestiary. | Progress is attributed to `helixcore:boar`. | none | not tested | |
| `Pig_Wild_Piglet` | Meet or defeat a vanilla `Pig_Wild_Piglet` and open Guide → Bestiary. | Progress is attributed to `helixcore:boar`. | none | not tested | |
| `Warthog` | Meet or defeat a vanilla `Warthog` and open Guide → Bestiary. | Progress is attributed to `helixcore:boar`. | none | not tested | |
| `Warthog_Piglet` | Meet or defeat a vanilla `Warthog_Piglet` and open Guide → Bestiary. | Progress is attributed to `helixcore:boar`. | none | not tested | |
| `Camel` | Meet or defeat a vanilla `Camel` and open Guide → Bestiary. | Progress is attributed to `helixcore:camel`. | none | not tested | |
| `Camel_Calf` | Meet or defeat a vanilla `Camel_Calf` and open Guide → Bestiary. | Progress is attributed to `helixcore:camel`. | none | not tested | |
| `Deer_Doe` | Meet or defeat a vanilla `Deer_Doe` and open Guide → Bestiary. | Progress is attributed to `helixcore:deer`. | none | not tested | |
| `Deer_Stag` | Meet or defeat a vanilla `Deer_Stag` and open Guide → Bestiary. | Progress is attributed to `helixcore:deer`. | none | not tested | |
| `Fox` | Meet or defeat a vanilla `Fox` and open Guide → Bestiary. | Progress is attributed to `helixcore:fox`. | none | not tested | |
| `Wolf_Black` | Meet or defeat a vanilla `Wolf_Black` and open Guide → Bestiary. | Progress is attributed to `helixcore:wolf`. | none | not tested | |
| `Wolf_White` | Meet or defeat a vanilla `Wolf_White` and open Guide → Bestiary. | Progress is attributed to `helixcore:wolf`. | none | not tested | |
| `Bear_Grizzly` | Meet or defeat a vanilla `Bear_Grizzly` and open Guide → Bestiary. | Progress is attributed to `helixcore:bear`. | none | not tested | |
| `Bear_Polar` | Meet or defeat a vanilla `Bear_Polar` and open Guide → Bestiary. | Progress is attributed to `helixcore:polar_bear`. | none | not tested | |
| `Moose_Bull` | Meet or defeat a vanilla `Moose_Bull` and open Guide → Bestiary. | Progress is attributed to `helixcore:moose`. | none | not tested | |
| `Moose_Cow` | Meet or defeat a vanilla `Moose_Cow` and open Guide → Bestiary. | Progress is attributed to `helixcore:moose`. | none | not tested | |
| `Antelope` | Meet or defeat a vanilla `Antelope` and open Guide → Bestiary. | Progress is attributed to `helixcore:antelope`. | none | not tested | |
| `Crocodile` | Meet or defeat a vanilla `Crocodile` and open Guide → Bestiary. | Progress is attributed to `helixcore:crocodile`. | none | not tested | |
| `Tortoise` | Meet or defeat a vanilla `Tortoise` and open Guide → Bestiary. | Progress is attributed to `helixcore:tortoise`. | none | not tested | |
| `Frog_Blue` | Meet or defeat a vanilla `Frog_Blue` and open Guide → Bestiary. | Progress is attributed to `helixcore:frog`. | none | not tested | |
| `Frog_Green` | Meet or defeat a vanilla `Frog_Green` and open Guide → Bestiary. | Progress is attributed to `helixcore:frog`. | none | not tested | |
| `Frog_Orange` | Meet or defeat a vanilla `Frog_Orange` and open Guide → Bestiary. | Progress is attributed to `helixcore:frog`. | none | not tested | |
| `Squirrel` | Meet or defeat a vanilla `Squirrel` and open Guide → Bestiary. | Progress is attributed to `helixcore:squirrel`. | none | not tested | |
| `Rat` | Meet or defeat a vanilla `Rat` and open Guide → Bestiary. | Progress is attributed to `helixcore:rat`. | none | not tested | |
| `Bat` | Meet or defeat a vanilla `Bat` and open Guide → Bestiary. | Progress is attributed to `helixcore:bat`. | none | not tested | |
| `Bat_Ice` | Meet or defeat a vanilla `Bat_Ice` and open Guide → Bestiary. | Progress is attributed to `helixcore:bat`. | none | not tested | |
| `Spider` | Meet or defeat a vanilla `Spider` and open Guide → Bestiary. | Progress is attributed to `helixcore:spider`. | none | not tested | |
| `Spider_Cave` | Meet or defeat a vanilla `Spider_Cave` and open Guide → Bestiary. | Progress is attributed to `helixcore:spider`. | none | not tested | |
| `Spider_Cave_Ambush` | Meet or defeat a vanilla `Spider_Cave_Ambush` and open Guide → Bestiary. | Progress is attributed to `helixcore:spider`. | none | not tested | |
| `Spider_Cave_Spiderling` | Meet or defeat a vanilla `Spider_Cave_Spiderling` and open Guide → Bestiary. | Progress is attributed to `helixcore:spider`. | none | not tested | |
| `Snake_Cobra` | Meet or defeat a vanilla `Snake_Cobra` and open Guide → Bestiary. | Progress is attributed to `helixcore:snake`. | none | not tested | |
| `Snake_Marsh` | Meet or defeat a vanilla `Snake_Marsh` and open Guide → Bestiary. | Progress is attributed to `helixcore:snake`. | none | not tested | |
| `Snake_Rattle` | Meet or defeat a vanilla `Snake_Rattle` and open Guide → Bestiary. | Progress is attributed to `helixcore:snake`. | none | not tested | |
| `Scorpion` | Meet or defeat a vanilla `Scorpion` and open Guide → Bestiary. | Progress is attributed to `helixcore:scorpion`. | none | not tested | |
| `Skeleton` | Meet or defeat a vanilla `Skeleton` and open Guide → Bestiary. | Progress is attributed to `helixcore:skeleton`. | none | not tested | |
| `Skeleton_Fighter` | Meet or defeat a vanilla `Skeleton_Fighter` and open Guide → Bestiary. | Progress is attributed to `helixcore:skeleton`. | none | not tested | |
| `Skeleton_Fighter_Wander` | Meet or defeat a vanilla `Skeleton_Fighter_Wander` and open Guide → Bestiary. | Progress is attributed to `helixcore:skeleton`. | none | not tested | |
| `Skeleton_Archer` | Meet or defeat a vanilla `Skeleton_Archer` and open Guide → Bestiary. | Progress is attributed to `helixcore:skeleton`. | none | not tested | |
| `Skeleton_Archer_Wander` | Meet or defeat a vanilla `Skeleton_Archer_Wander` and open Guide → Bestiary. | Progress is attributed to `helixcore:skeleton`. | none | not tested | |
| `Skeleton_Soldier` | Meet or defeat a vanilla `Skeleton_Soldier` and open Guide → Bestiary. | Progress is attributed to `helixcore:skeleton`. | none | not tested | |
| `Skeleton_Soldier_Wander` | Meet or defeat a vanilla `Skeleton_Soldier_Wander` and open Guide → Bestiary. | Progress is attributed to `helixcore:skeleton`. | none | not tested | |
| `Zombie` | Meet or defeat a vanilla `Zombie` and open Guide → Bestiary. | Progress is attributed to `helixcore:zombie`. | none | not tested | |
| `Zombie_Burnt` | Meet or defeat a vanilla `Zombie_Burnt` and open Guide → Bestiary. | Progress is attributed to `helixcore:zombie`. | none | not tested | |
| `Zombie_Frost` | Meet or defeat a vanilla `Zombie_Frost` and open Guide → Bestiary. | Progress is attributed to `helixcore:zombie`. | none | not tested | |
| `Zombie_Sand` | Meet or defeat a vanilla `Zombie_Sand` and open Guide → Bestiary. | Progress is attributed to `helixcore:zombie`. | none | not tested | |
| `Trork_Warrior` | Meet or defeat a vanilla `Trork_Warrior` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Brawler` | Meet or defeat a vanilla `Trork_Brawler` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Guard` | Meet or defeat a vanilla `Trork_Guard` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Hunter` | Meet or defeat a vanilla `Trork_Hunter` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Mauler` | Meet or defeat a vanilla `Trork_Mauler` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Sentry` | Meet or defeat a vanilla `Trork_Sentry` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Shaman` | Meet or defeat a vanilla `Trork_Shaman` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Unarmed` | Meet or defeat a vanilla `Trork_Unarmed` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Chieftain` | Meet or defeat a vanilla `Trork_Chieftain` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Trork_Doctor_Witch` | Meet or defeat a vanilla `Trork_Doctor_Witch` and open Guide → Bestiary. | Progress is attributed to `helixcore:trork`. | none | not tested | |
| `Goblin_Scrapper` | Meet or defeat a vanilla `Goblin_Scrapper` and open Guide → Bestiary. | Progress is attributed to `helixcore:goblin`. | none | not tested | |
| `Goblin_Miner` | Meet or defeat a vanilla `Goblin_Miner` and open Guide → Bestiary. | Progress is attributed to `helixcore:goblin`. | none | not tested | |
| `Goblin_Lobber` | Meet or defeat a vanilla `Goblin_Lobber` and open Guide → Bestiary. | Progress is attributed to `helixcore:goblin`. | none | not tested | |
| `Goblin_Thief` | Meet or defeat a vanilla `Goblin_Thief` and open Guide → Bestiary. | Progress is attributed to `helixcore:goblin`. | none | not tested | |
| `Goblin_Burner` | Meet or defeat a vanilla `Goblin_Burner` and open Guide → Bestiary. | Progress is attributed to `helixcore:goblin`. | none | not tested | |
| `Goblin_Guardian` | Meet or defeat a vanilla `Goblin_Guardian` and open Guide → Bestiary. | Progress is attributed to `helixcore:goblin`. | none | not tested | |
| `Goblin_Glutton` | Meet or defeat a vanilla `Goblin_Glutton` and open Guide → Bestiary. | Progress is attributed to `helixcore:goblin`. | none | not tested | |

### Referenced block and item defaults

These are base-game dependencies used directly by built-in logic, not assets shipped by HelixCore. `TreeKind` associates existing saplings, trunks and leaves; a trunk’s full game ID is composed from its wood kind and the available variant.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
| --- | --- | --- | --- | --- | --- |
| `Ingredient_Life_Essence` | With default settings, revive a dead kept creature after its wait. | Reviving charges 20 Life Essence. | `GroupSettingsTest#reviveSettingsHaveDefaultsAndNothingToPayMakesItFree` | not tested | |
| `Plant_Crop_Berry_Block` | Let a camp find and harvest a suitable ripe berry bush. | The camp recognizes the vanilla berry block for berry gathering. | none | not tested | |
| `Plant_Fruit_Berries_Red` | Offer berries while building a relationship with a camp. | Uses the vanilla red berries as camp food and a gift. | none | not tested | |
| `Wood_Oak_Trunk` | Let a camp build a hut in a case where no wood type is selected. | Oak trunk is the builder’s fallback resource. | none | not tested | |
| `Plant_Leaves_Apple` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Apple. | none | not tested | |
| `Plant_Leaves_Ash` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Ash. | none | not tested | |
| `Plant_Leaves_Aspen` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Aspen. | none | not tested | |
| `Plant_Leaves_Azure` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Azure. | none | not tested | |
| `Plant_Leaves_Bamboo` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Bamboo. | none | not tested | |
| `Plant_Leaves_Banyan` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Banyan. | none | not tested | |
| `Plant_Leaves_Beech` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Beech, Oak. | none | not tested | |
| `Plant_Leaves_Birch` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Birch. | none | not tested | |
| `Plant_Leaves_Bottle` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Bottletree, Gumboab. | none | not tested | |
| `Plant_Leaves_Camphor` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Camphor. | none | not tested | |
| `Plant_Leaves_Cedar` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Cedar. | none | not tested | |
| `Plant_Leaves_Crystal` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Crystal. | none | not tested | |
| `Plant_Leaves_Dry` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Dry. | none | not tested | |
| `Plant_Leaves_Fig_Blue` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Fig_Blue. | none | not tested | |
| `Plant_Leaves_Fir` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Fir. | none | not tested | |
| `Plant_Leaves_Fir_Snow` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Fir. | none | not tested | |
| `Plant_Leaves_Fir_Tip` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Fir. | none | not tested | |
| `Plant_Leaves_Fir_Tip_Snow` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Fir. | none | not tested | |
| `Plant_Leaves_Fire` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Fire. | none | not tested | |
| `Plant_Leaves_Frostwood` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Ice. | none | not tested | |
| `Plant_Leaves_Goldentree` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Amber. | none | not tested | |
| `Plant_Leaves_Jungle` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Jungle. | none | not tested | |
| `Plant_Leaves_Maple` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Ash, Maple, Oak. | none | not tested | |
| `Plant_Leaves_Oak` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Oak. | none | not tested | |
| `Plant_Leaves_Palo` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Palo. | none | not tested | |
| `Plant_Leaves_Petrified` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Petrified. | none | not tested | |
| `Plant_Leaves_Poisoned` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Poisoned. | none | not tested | |
| `Plant_Leaves_Redwood` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Redwood. | none | not tested | |
| `Plant_Leaves_Sallow` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Sallow. | none | not tested | |
| `Plant_Leaves_Spiral` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Spiral. | none | not tested | |
| `Plant_Leaves_Stormbark` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Stormbark. | none | not tested | |
| `Plant_Leaves_Windwillow` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Windwillow. | none | not tested | |
| `Plant_Leaves_Wisteria_Wild` | Let a camp inspect a nearby tree carrying this canopy block. | Canopy is accepted for tree kinds: Wisteria_Wild. | none | not tested | |
| `Plant_Sapling_Amber` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Amber. | none | not tested | |
| `Plant_Sapling_Apple` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Apple. | none | not tested | |
| `Plant_Sapling_Ash` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Ash. | none | not tested | |
| `Plant_Sapling_Aspen` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Aspen. | none | not tested | |
| `Plant_Sapling_Azure` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Azure. | none | not tested | |
| `Plant_Sapling_Bamboo` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Bamboo. | none | not tested | |
| `Plant_Sapling_Banyan` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Banyan. | none | not tested | |
| `Plant_Sapling_Beech` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Beech, Oak. | none | not tested | |
| `Plant_Sapling_Birch` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Birch. | none | not tested | |
| `Plant_Sapling_Bottletree` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Bottletree. | none | not tested | |
| `Plant_Sapling_Camphor` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Camphor. | none | not tested | |
| `Plant_Sapling_Cedar` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Cedar. | none | not tested | |
| `Plant_Sapling_Crystal` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Crystal. | none | not tested | |
| `Plant_Sapling_Dry` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Dry. | none | not tested | |
| `Plant_Sapling_Fig_Blue` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Fig_Blue. | none | not tested | |
| `Plant_Sapling_Fire` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Fire. | none | not tested | |
| `Plant_Sapling_Gumboab` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Gumboab. | none | not tested | |
| `Plant_Sapling_Ice` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Ice. | none | not tested | |
| `Plant_Sapling_Jungle` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Jungle. | none | not tested | |
| `Plant_Sapling_Maple` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Ash, Maple, Oak. | none | not tested | |
| `Plant_Sapling_Oak` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Oak. | none | not tested | |
| `Plant_Sapling_Palo` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Palo. | none | not tested | |
| `Plant_Sapling_Petrified` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Petrified. | none | not tested | |
| `Plant_Sapling_Poisoned` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Poisoned. | none | not tested | |
| `Plant_Sapling_Redwood` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Redwood. | none | not tested | |
| `Plant_Sapling_Sallow` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Sallow. | none | not tested | |
| `Plant_Sapling_Spiral` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Spiral. | none | not tested | |
| `Plant_Sapling_Spruce` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Fir. | none | not tested | |
| `Plant_Sapling_Spruce_Frozen` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Fir. | none | not tested | |
| `Plant_Sapling_Stormbark` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Stormbark. | none | not tested | |
| `Plant_Sapling_Windwillow` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Windwillow. | none | not tested | |
| `Plant_Sapling_Wisteria_Wild` | Place the sapling near a growing camp and let it survey the area. | Sapling matches tree kinds: Wisteria_Wild. | none | not tested | |

### Data-pack content types

Put each property in its own valid JSON pack in the mod data directory `packs/`, or ship it in an addon asset pack under `HelixCore/packs/`. Restart the test server for a fresh load. The instructions below assume valid IDs and the normal prerequisites of each feature. `JsonPacks.load` is the source of supported top-level properties; no default data-pack JSON is shipped in the resource tree.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
| --- | --- | --- | --- | --- | --- |
| `tribes` | Register a camp kind, found it and inspect its ranks/tree choices. | The camp uses the new kind and its rules. | `PackTribesTest#aPackAddsAKindWithItsRanksAndTrees` | not tested | |
| `campRaces` | Give a camp race a valid NPC role and hut prefab, then found a camp. | That race uses its configured body and hut look. | `PackTribesTest#aKindNamesItsRaceAndAPackGivesTheRaceItsBody` | not tested | |
| `energies` | Register an energy with a distinct maximum and expose it to a character. | The energy is registered with the configured capacity. | `JsonPacksTest#aPackRegistersWhatCodeWould` | not tested | |
| `leveling` | Choose distinct level/XP rules, earn the named XP signal and inspect levels. | The configured curve, points and signal rewards apply. | none | not tested | |
| `attributes` | Set a nondefault per-point trait scaling and invest a point. | The trait changes by the configured amount. | `SystemServicesTest#aChangedPerPointInAPackReachesTheTraits` | not tested | |
| `ranks` | Create a rank with a minimum level and a visible grant, then reach it. | The rank and its grants apply at the specified level. | none | not tested | |
| `milestones` | Add a minimum-level milestone with a grant and cross its level. | The milestone is registered with the stated level, choice and grants. | `JsonPacksTest#aPackWritesALevelMilestone` | not tested | |
| `reactions` | Attach an action to a signal and trigger the signal. | The matching action runs. | `JsonPacksTest#aPackNamesTheInstanceEffectDamageAndShakeActions` | not tested | |
| `choices` | Register an open choice with a bonus and choose it. | The choice and its grant apply. | none | not tested | |
| `groupTypes` | Create a group of a pack-defined type with ranks and permissions. | Its membership and rank permissions follow the type. | `JsonPacksTest#aGroupTypeSaysWhatItsRanksMayDoAndWhetherItGoesToWar` | not tested | |
| `groupPerks` | Define a group perk with level and nearby-member requirements, and meet them. | The group's players receive the configured grants/scaling. | `JsonPacksTest#aGroupPerkOfAPackKeepsEveryNumberItSays` | not tested | |
| `groups` | Configure group XP for a signal, sharing for that signal, or loner grants. | The specified XP, share or loner rule is applied. | none | not tested | |
| `neverRivals` | Exclude a role, then let it defeat a player with rivals enabled. | The excluded role does not become a rival. | `JsonPacksTest#aPackNamesRivalsAndExcludesRoles` | not tested | |
| `npcs` | Give an NPC role a `takes` item and hint, then interact holding one plain item. | The NPC offers the interaction and takes one matching plain item. | `JsonPacksTest#anNpcOfAPackTakesOnlyAPlainItemItNames` | not tested | |
| `creatures` | Give a vanilla role configured levels and memory or rival rules, then encounter it. | The role uses the registered creature rules. | `JsonPacksTest#aCreatureRemembersOnlyWhenItsPackSaysSo` | not tested | |
| `areas` | Set a level range and optional hunter roles for a world and enter it. | The range and hunter list become available for that world. | `JsonPacksTest#aPackGivesAWorldALevelRange` | not tested | |
| `encounterRewards` | Register a reward ID with a payout action and repeat delay; finish an encounter that invokes it. | Eligible fighters receive the configured payout within its cooldown rules. | `JsonPacksTest#anEncounterRewardWaitsTwentyHoursUnlessItsPackSaysOtherwise` | not tested | |
| `summons` | Define a summon with a vanilla role and grant/call it. | The configured creature is summoned with its bond rules. | none | not tested | |
| `routines` | Give a daily or weekly routine a task and let its period lapse unfinished. | The repeat schedule and configured penalty apply. | none | not tested | |
| `offers` | Set up a shop offer and purchase it from an eligible character. | The configured offer is available and charges its configured price. | `JsonPacksTest#aQuestAndAnOfferCanNeedAConditionOfPowers` | not tested | |
| `traits` | Declare a trait with a stacking rule and apply two modifiers. | The configured stacking rule is used. | `JsonPacksTest#aTraitOfAPackStacksAsItSaysAndAddsByDefault` | not tested | |
| `abilities` | Script an ability with visible effects, grant it and cast. | The scripted actions, costs and timing are used. | `JsonPacksTest#aPackRegistersWhatCodeWould` | not tested | |
| `cycles` | Define a phase with a condition and check it on either side of the phase. | The condition changes with the configured cycle. | `JsonPacksTest#aCycleOfAPackMakesAPhaseConditionThatHoldsOnItsDaysOnly` | not tested | |
| `afflictions` | Define an affliction with a visible effect and apply it. | The configured affliction is available and applies its effects. | none | not tested | |
| `needs` | Define a need with an observable effect and flip its condition. | The effect follows whether the need is met. | `JsonPacksTest#aCycleOfAPackMakesAPhaseConditionThatHoldsOnItsDaysOnly` | not tested | |
| `weaknesses` | Define a weakness with a visible effect and trigger its condition. | The weakness reacts to the condition. | none | not tested | |
| `stronger` | Link a stronger effect to a known danger and expose an eligible player. | The stronger rule applies for that danger. | `JsonPacksTest#aPackSaysWhatADangerGivesAndAnUnknownDangerIsOnlyWarnedAbout` | not tested | |
| `breathing` | Configure a breathing rule and enter the relevant environment. | Breathing follows the registered rule. | none | not tested | |
| `air` | Configure an air rule and expose an eligible character to it. | Air follows the configured condition and effects. | none | not tested | |
| `combos` | Define a two-step combo with a timing window and perform it. | Only the specified sequence within the window triggers the combo. | `JsonPacksTest#theRestOfAPackReadsAsItsModel` | not tested | |
| `genes` | Define a gene and alleles, then give the gene to a character. | The configured expression and allele contributions are used. | `JsonPacksTest#theRestOfAPackReadsAsItsModel` | not tested | |
| `triggers` | Configure a gene expression trigger and satisfy its condition. | The gene switches to the configured expression. | `PackKindsTest#aConditionOfAnAddonIsWrittenAsTextOrWithFields` | not tested | |
| `species` | Define a species and grants/removals; assign it to a player. | The configured contributions, removals and scaling are applied. | `JsonPacksTest#aPackWritesASpeciesWithWhatItGivesRemovesAndScales` | not tested | |
| `races` | Define a race with fixed, chosen and rolled gene loci and select it on a new character. | The race is available with its configured loci. | `JsonPacksTest#theRestOfAPackReadsAsItsModel` | not tested | |
| `meters` | Define a meter and move its source across a configured threshold. | The meter and threshold logic follow the pack. | none | not tested | |
| `uniques` | Define a unique with a holder limit, then exceed the limit with multiple players. | The unique respects the configured holder count. | `JsonPacksTest#aPackSaysHowManyCanHoldAPower` | not tested | |
| `homes` | Override beds, doors or room size/needs, then attempt to claim a home. | The home is evaluated against the configured rules. | none | not tested | |
| `residents` | Add a resident type using a valid role, then use it in a qualifying home. | The resident uses that role and the configured flag. | none | not tested | |
| `mixedRaces` | Set a distinct bloodline cap, then pick multiple races. | The race picker respects the cap. | `JsonPacksTest#aPackSaysHowManyBloodlinesAndRerollsAGene` | not tested | |
| `discoveries` | Supply a discovery with an attainable condition and fulfill it. | The configured discovery is made available when its condition is met. | none | not tested | |
| `calendar` | Set a custom season length or month and check `/hx-date` on the boundary. | The mod reports the configured calendar period when applicable. | none | not tested | |
| `spellElements` | Define a spell element, then inspect spellmaking with the required unlocks. | The new element is available for composing a spell. | none | not tested | |
| `spellShapes` | Define a spell shape, then inspect spellmaking with its requirements met. | The shape can be selected for a custom spell. | none | not tested | |
| `markReactions` | Define a mark reaction, then combine the specified marks on a target. | The configured reaction emits its damage/status/actions. | `JsonPacksTest#aMarkReactionOfAPackKeepsItsMarksDamageStatusAndActions` | not tested | |
| `rites` | Define a rite, then perform it with the required conditions and participants. | The configured rite and outcomes apply. | none | not tested | |
| `bonds` | Define a bond kind, then offer and accept it. | The new bond follows the configured rules and grants. | none | not tested | |
| `aging` | Configure game days per year and per-year scaling, then let a character age. | The configured time and growth rules apply. | `JsonPacksTest#aPackWritesYearDaysAndPerYear` | not tested | |
| `itemAging` | Define an item conversion and let a stack reach the required age. | The stack converts to the specified result. | `JsonPacksTest#aPackWritesAgesAndAgeingItems` | not tested | |
| `scrolls` | Map a held vanilla item to a registered ability and use `/hx-read`. | Reading the item grants the mapped ability and consumes the item. | `AbilityServiceTest#aScrollOfALoadedPackIsReadAndUsedUp` | not tested | |
| `raceResets` | Register a vanilla item as a race reset and use `/hx-read` while holding it. | The race reset flow recognizes the item. | `AbilityServiceTest#aScrollOfALoadedPackIsReadAndUsedUp` | not tested | |
| `waypoints` | Define a waypoint, discover it and use the travel command. | The waypoint is available according to its travel rules. | none | not tested | |
| `drills` | Configure a drill with at least one visible exercise and start it. | Its configured training steps are presented. | none | not tested | |
| `weapons` | Define a weapon bonded to a valid item, then earn the configured XP signal. | The weapon advances along its configured stages. | none | not tested | |
| `bestiary` | Add a role-linked entry, then meet/defeat the role and open the Guide. | The configured entry and its parts are shown at the appropriate stage. | `JsonPacksTest#aPackAddsABestiaryEntryWithItsParts` | not tested | |
| `standings` | Define thresholds and a signal reward; earn that reward. | Standing and rank change by the configured rules. | none | not tested | |
| `trees` | Define a tree with a prerequisite node and unlock it using valid costs. | The tree and node prerequisites are honored. | `JsonPacksTest#theRestOfAPackReadsAsItsModel` | not tested | |
| `quests` | Define a quest with a signal task and prerequisites, then complete them. | The quest is gated by prerequisites and progresses on its task signal. | `JsonPacksTest#theRestOfAPackReadsAsItsModel` | not tested | |
| `forms` | Define a temporary form with a model and enter it. | The configured form, duration and appearance apply. | `JsonPacksTest#theRestOfAPackReadsAsItsModel` | not tested | |
| `chooseOffers` | Define a choose-one offer, issue it and choose a leg. | The configured choice can be offered and used. | `JsonPacksTest#aPackWritesAChooseOneOfferAndTheActionThatHandsItOut` | not tested | |
| `encounterScales` | Scale a configured encounter by fighter count and start with differing groups. | The configured stat scaling applies up to the declared cap. | none | not tested | |
| `slots` | Define an accessory slot, then open Accessories. | The number and type of slot come from the pack. | `JsonPacksTest#theRestOfAPackReadsAsItsModel` | not tested | |
| `upgrades` | Define a valid item upgrade, then pay its costs and attempt to upgrade the item. | The item gains the configured upgrade subject to its level cap. | none | not tested | |
| `items` | Map a vanilla item to a slot or give it a power; equip it. | The slot compatibility and item powers follow the pack. | `JsonPacksTest#theRestOfAPackReadsAsItsModel` | not tested | |

### Faults and audit notes

- **Three accessory screens point to an absent local slot texture.** `src/main/resources/Common/UI/Custom/Pages/HelixCore/Grimoire/Accessories.ui:9`, `BloodMoon/Accessories.ui:9`, and `Azure/Accessories.ui:9` all use `Slot.png` relative to their theme directory. The only shipped `Slot@2x.png` is under sibling `HelixCore/Textures/`; it is not under any of those three directories or in the installed base pack. The `Accessories.ui` layouts are appended by `HytaleAccessories.java:109`. Visual impact was not tested.
- **Distinct group types can share one server setting.** `src/main/java/net/ofatech/helixcore/application/group/GroupSettings.java:51–60` maps both valid type IDs `demo:clan` and `demo-clan` to `helixcore:group-limit-demo-clan`; different IDs with the same first 100 sanitized characters also collide. `Group.Type` accepts those IDs (`domain/model/group/Group.java:137`), and `GroupSettings.java:61–65` reads the resulting same setting ID for both types. They cannot have independent caps.
- **A malformed `homes` section disappears silently.** `src/main/java/net/ofatech/helixcore/infrastructure/persistence/JsonPacks.java:714` runs validation only if `homes` is already an object. A pack with only `{"homes":[]}` returns an empty problems list at line 1103 and never applies any home rules.
- **A rejected pack item can still change slot compatibility.** `src/main/java/net/ofatech/helixcore/infrastructure/persistence/JsonPacks.java:1090–1101` calls `fit` before validating `where`/`gives`. An item with a valid `slot` and invalid `where` leaves the fit in place despite producing a problem for that entry.

Scope notes: all five permission nodes have checks. All fixed registered setting handles have readers; `controlcore:default-theme` belongs to ControlCore and HelixCore observes it (`application/hud/HudLooks.java`), so it is not a HelixCore setting row. No missing literal `helixcore.*` language keys were found in en-US, es-ES or pt-BR. The sample reward is an intentional hook with no built-in prize definition; the runtime's empty-reward fallback still records its default cooldown and emits a signal. Permission/asset behavior has not been exercised in a live server.

## Public API

458 method-name rows (533 Java declarations) across 49 interfaces, including `HelixCoreApi`.
Overloads share a row. Argument names are placeholders; the API is available after HelixCore setup.
The recursive scan includes `api/kit`; it contains ability classes and no `*Api` interface. The internal `HelixCoreApi.Holder` and non-`*Api` callbacks/value types are outside the method table.

Test names are source matches for the interface method or an overriding implementation, including calls from test fixtures. An example marked **stub** calls a proxy and proves neither live wiring nor behavior. A row with a test does not imply that every overload is called.

| name | how to try it | expected result | automatic test (name) | test server result | in-game result |
|---|---|---|---|---|---|
| `HelixCoreApi.get` | from a mod: `HelixCoreApi.get()` | Returns the running API or throws IllegalStateException if it is unavailable. | `HelixCoreApiTest#thePublishedApiIsFoundUntilItIsCleared` | not tested |  |
| `HelixCoreApi.find` | from a mod: `HelixCoreApi.find()` | Returns the running API as an Optional, empty if it is unavailable. | `HelixCoreApiTest#beforeSetupGetThrowsAndFindIsEmpty` | not tested |  |
| `HelixCoreApi.abilities` | from a mod: `api.abilities()` | Returns abilities and combos. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.powers` | from a mod: `api.powers()` | Returns what sources give players: abilities, traits, species tags, energies and looks. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.energies` | from a mod: `api.energies()` | Returns energies other than the game's Mana. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.genetics` | from a mod: `api.genetics()` | Returns DNA, gene expression, species and races. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.appearance` | from a mod: `api.appearance()` | Returns the true and human-like forms of players whose race has its own body. | none | not tested |  |
| `HelixCoreApi.progress` | from a mod: `api.progress()` | Returns skill trees, skill points, quests and signals. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.movement` | from a mod: `api.movement()` | Returns ropes, powered flight, effects and who a player looks at; what the ability kits are built from. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.levels` | from a mod: `api.levels()` | Returns levels, experience, attributes and ranks. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.choices` | from a mod: `api.choices()` | Returns classes, jobs, titles: groups of options a player holds one of. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.offers` | from a mod: `api.offers()` | Returns "choose one" offers: a player is shown a few options and takes one. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.creatures` | from a mod: `api.creatures()` | Returns NPCs with powers, levels and tactics: bosses, ranked mobs. | none | not tested |  |
| `HelixCoreApi.areas` | from a mod: `api.areas()` | Returns the level range of a whole world. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.memory` | from a mod: `api.memory()` | What creatures remember about players. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.encounters` | from a mod: `api.encounters()` | Who fought in Hytale's encounters, and what they are paid. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.rivals` | from a mod: `api.rivals()` | Creatures that killed a player and come back for them. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.tribes` | from a mod: `api.tribes()` | Camps of creatures that gather wood and build. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.groups` | from a mod: `api.groups()` | Returns parties, guilds and clans whose members share perks. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.factions` | from a mod: `api.factions()` | Groups joined into factions. | none | not tested |  |
| `HelixCoreApi.contracts` | from a mod: `api.contracts()` | Contracts between two groups that the server judges by itself. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.summons` | from a mod: `api.summons()` | Returns creatures a player owns and calls to their side. | none | not tested |  |
| `HelixCoreApi.individuals` | from a mod: `api.individuals()` | Returns creatures with a saved record of their own: named summons and adopted creatures. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.spells` | from a mod: `api.spells()` | Returns the spells players compose for themselves. | none | not tested |  |
| `HelixCoreApi.shop` | from a mod: `api.shop()` | Returns a shop paid with an energy used as a currency. | none | not tested |  |
| `HelixCoreApi.forms` | from a mod: `api.forms()` | Returns forms: shapes a player takes for a while. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.items` | from a mod: `api.items()` | Returns items as a source of powers, and accessory slots. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.actions` | from a mod: `api.actions()` | Returns running actions: what scripted abilities do. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.standings` | from a mod: `api.standings()` | Returns values a player's deeds move, such as karma. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.meters` | from a mod: `api.meters()` | Returns bars that fill from what a player does, such as rage. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.uniques` | from a mod: `api.uniques()` | Returns powers only one player on the server can hold at a time. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.flags` | from a mod: `api.flags()` | Returns flags of the whole server: the progress everyone shares. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.calendar` | from a mod: `api.calendar()` | The server's years and seasons, if a pack gives it a calendar. | none | not tested |  |
| `HelixCoreApi.duels` | from a mod: `api.duels()` | Returns duels: fights two players agree to, which nobody dies of. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.travel` | from a mod: `api.travel()` | Returns places players find and travel between. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.homes` | from a mod: `api.homes()` | Returns homes: places that belong to players, with a list of who has been invited in. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.aging` | from a mod: `api.aging()` | Returns things that grow older: what a player is, what is bonded to them, and the items they keep. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.bonds` | from a mod: `api.bonds()` | Returns ties between two players that deepen with age. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.rites` | from a mod: `api.rites()` | Returns rites: patterns of blocks that do something when their centre is used. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.training` | from a mod: `api.training()` | Returns training minigames that pay an energy for the points scored. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.weapons` | from a mod: `api.weapons()` | Returns weapons that grow with their wielder and are released into stronger states. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.afflictions` | from a mod: `api.afflictions()` | Returns things that worsen with time until cured, such as a venom. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.needs` | from a mod: `api.needs()` | Returns what a race needs to survive: food, water, air. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.kinds` | from a mod: `api.kinds()` | Returns kinds of actions, requirements, conditions and contributions your mod invents, for packs and code. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.npcs` | from a mod: `api.npcs()` | Returns using, giving to and talking to NPCs. | none | not tested |  |
| `HelixCoreApi.signals` | from a mod: `api.signals()` | Returns telling your code what happens to players. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.bestiary` | from a mod: `api.bestiary()` | Returns the API for bestiary entries and discoveries. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.constructs` | from a mod: `api.constructs()` | Returns the shapes players save and build. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.tracking` | from a mod: `api.tracking()` | Returns the quest or contract a player keeps on their screen. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HelixCoreApi.packs` | from a mod: `api.packs()` | Returns loading content written as JSON. | none | not tested |  |
| `HelixCoreApi.theme` | from a mod: `api.theme(theme)` | Sets the fallback look of HelixCore's own HUD and pages: one of the three that ship with HelixCore, or a folder of a content mod's own asset pack. | none | not tested |  |
| `AbilitiesApi.register` | from a mod: `api.abilities().register(ability)` / `api.abilities().register(modId, priority, ability)` / `api.abilities().register(combo)` / `api.abilities().register(modId, priority, combo)` | Registers an ability or combo; explicit mod and priority control collision resolution. | `AddonClashTest#theCallWithoutAModStillReplacesWhatItRegisteredBefore` | not tested |  |
| `AbilitiesApi.find` | from a mod: `api.abilities().find(abilityId)` | Returns the registered ability, or empty. | `AddonClashTest#theHigherPriorityWinsInEitherOrder` | not tested |  |
| `AbilitiesApi.grant` | from a mod: `api.abilities().grant(player, abilityId)` | Lets a player use an ability. | `LockOrderTest#anAbilitysGettersAreReadWithNoLock` | not tested |  |
| `AbilitiesApi.revoke` | from a mod: `api.abilities().revoke(player, abilityId)` | Takes an ability from a player: it leaves their slots and, if it is a toggle that is on, turns off. | `AbilityServiceTest#aRevokeAndASwitchOffThatMeetALeaveAreStillDone` | not tested |  |
| `AbilitiesApi.use` | from a mod: `api.abilities().use(player, abilityId)` | Uses an ability as if the player pressed its key. | `LockOrderTest#anAbilitysGettersAreReadWithNoLock` | not tested |  |
| `AbilitiesApi.beforeUse` | from a mod: `api.abilities().beforeUse(check)` | Lets a mod refuse uses: a silenced player, a no-magic area. | `AbilityServiceTest#aCheckRefusesAUseButNeverTurningAToggleOff` | not tested |  |
| `AbilitiesApi.locked` | from a mod: `api.abilities().locked(player, abilityId)` | Says why a player cannot use an ability right now for a reason other than its cooldown or its cost: a beforeUse check refuses it, or its daily limit is reached. | `AbilityServiceTest#anAbilityHasModesADailyLimitAndALockThatScreensCanAsk` | not tested |  |
| `AbilitiesApi.lastUsed` | from a mod: `api.abilities().lastUsed(player)` | The ability this player used last, whether or not they still have it. | none | not tested |  |
| `AbilitiesApi.comboProgress` | from a mod: `api.abilities().comboProgress(player)` | Returns the combo the player is part of the way through and can still go on with, for a HUD to show. | none | not tested |  |
| `AbilitiesApi.switchOff` | from a mod: `api.abilities().switchOff(player, abilityId)` | Switches a toggled ability off without running it: no onUse, no cooldown. | `AbilityServiceTest#aRevokeAndASwitchOffThatMeetALeaveAreStillDone` | not tested |  |
| `AbilitiesApi.charging` | from a mod: `api.abilities().charging(player, abilityId)` | Returns how long the player has been charging it; empty if they are not charging it now. | `AbilityGroupsOffTest#aChargeStartedBeforeTheSwitchIsRefusedAndDropped` | not tested |  |
| `AbilitiesApi.mode` | from a mod: `api.abilities().mode(player, abilityId)` | Returns the mode the player has it in; empty if the ability has no modes. | `AbilityServiceTest#anAbilityHasModesADailyLimitAndALockThatScreensCanAsk` | not tested |  |
| `AbilitiesApi.nextMode` | from a mod: `api.abilities().nextMode(player, abilityId)` | Switches an ability to its next mode, going round to the first after the last. | `LockOrderTest#anAbilitysGettersAreReadWithNoLock` | not tested |  |
| `AbilitiesApi.setSlot` | from a mod: `api.abilities().setSlot(player, slot, abilityId)` | Puts an ability in one of a player's slots. | `AbilityServiceTest#slotsRunTheAbilityAPlayerPutInThem` | not tested |  |
| `AbilitiesApi.useSlot` | from a mod: `api.abilities().useSlot(player, slot)` | Uses the ability in a slot. | `AbilityGroupsOffTest#slotsIncantationsAndScrollsAreRefusedAndTheScrollStays` | not tested |  |
| `AbilitiesApi.of` | from a mod: `api.abilities().of(player)` | Returns the player's granted abilities, their state and their slots. | `AbilityServiceTest#aCheckRefusesAUseButNeverTurningAToggleOff` | not tested |  |
| `AbilitiesApi.registered` | from a mod: `api.abilities().registered()` | A read-only copy of everything registered. | `ScriptingApiTest#aScrollIsReadAndCooldownsEnd` | not tested |  |
| `AbilitiesApi.listed` | from a mod: `api.abilities().listed(player)` | What the screens and pickers show a player: registered() without the ready-made powers HelixCore ships that the player does not own. | `AbilitiesBuiltInsTest#onlyABuiltInNobodyGaveIsLeftOffThePlayersLists` | not tested |  |
| `AbilitiesApi.read` | from a mod: `api.abilities().read(player)` | Reads the scroll the player is holding, as /hx-read does: the scroll is used up and its ability cast once. | `ScriptingApiTest#aScrollIsReadAndCooldownsEnd` | not tested |  |
| `AbilitiesApi.refresh` | from a mod: `api.abilities().refresh(player)` | Ends a player's cooldowns and daily limits, as /hx-refresh does. | `ScriptingApiTest#aScrollIsReadAndCooldownsEnd` | not tested |  |
| `AbilitiesApi.groups` | from a mod: `api.abilities().groups()` | Returns every category and group, and every turned-off name, sorted by name. | `AbilityGroupsOffTest#theApiListsEveryCategoryGroupAndKeptName` | not tested |  |
| `AbilitiesApi.setGroupOff` | from a mod: `api.abilities().setGroupOff(name, off)` | Turns a category or group off for the whole server, or on again. | `AbilityGroupsOffTest#theApiTurnsAGroupOffOnceAndOnAgainByAnyCasing` | not tested |  |
| `AbilitiesApi.isOff` | from a mod: `api.abilities().isOff(abilityId)` | Returns whether the ability is in a turned-off category or group; false for one that is not registered. | `AbilityGroupsOffTest#theApiListsEveryCategoryGroupAndKeptName` | not tested |  |
| `ActionsApi.run` | from a mod: `api.actions().run(player, actions)` | Runs actions in order for a player. | `ActionServiceTest#anInstanceThatDoesNotStartCostsNothing` | not tested |  |
| `ActionsApi.on` | from a mod: `api.actions().on(signal, actions)` | Runs actions for a player every time a signal fires for them: a quest's rewards on quest:, a penalty on death, gold on kill. | `ActionServiceTest#aReactionRunsWhenItsSignalFiresAndInstanceActionsReachTheWorld` | not tested |  |
| `ActionsApi.react` | from a mod: `api.actions().react(reaction)` | Registers what happens when marks meet on one target. | none | not tested |  |
| `ActionsApi.cast` | from a mod: `api.actions().cast(player, school, windUp, actions)` | Runs actions as a cast of a school of magic: after a wind-up that being hurt breaks, and with the caster's power in that school. | `CastScaleTest#aCastWaitsGrowsWithItsSchoolAndBreaksWhenTheCasterIsHurt` | not tested |  |
| `AfflictionsApi.register` | from a mod: `api.afflictions().register(affliction)` / `api.afflictions().register(modId, priority, affliction)` | The same, saying which mod registers it. | `ServiceCallsTest#actionsAfflictionsAndAges` | not tested |  |
| `AfflictionsApi.afflict` | from a mod: `api.afflictions().afflict(player, afflictionId)` | Gives a player an affliction, from its beginning. | `AfflictionServiceTest#anAfflictionIsStillThereAfterARestartAndIsNotAnnouncedAgain` | not tested |  |
| `AfflictionsApi.cure` | from a mod: `api.afflictions().cure(player, afflictionId)` | Ends an affliction of a player, at whatever stage it is. | `ServiceCallsTest#actionsAfflictionsAndAges` | not tested |  |
| `AfflictionsApi.stage` | from a mod: `api.afflictions().stage(player, afflictionId)` | Returns the stage of it the player is in; empty if they do not have it. | `AfflictionServiceTest#anAfflictionIsStillThereAfterARestartAndIsNotAnnouncedAgain` | not tested |  |
| `AgingApi.register` | from a mod: `api.aging().register(aging) [Aging aging]` / `api.aging().register(modId, priority, aging) [String modId,int priority,Aging aging]` / `api.aging().register(aging) [OfItem aging]` / `api.aging().register(modId, priority, aging) [String modId,int priority,OfItem aging]` | Registers player aging rules or aging rules for an item. | `AgingServiceTest#anAgeGrowsWithTheDaysPassesEachStageOnceAndIsKeptWhileItsTraitIsGone` | not tested |  |
| `AgingApi.age` | from a mod: `api.aging().age(player, agingId)` | Returns a player's age in days; zero for one that has not begun. | `AgingServiceTest#anActionAddsDaysOnlyToAnAgeThatHasBegunAndNeverBelowNothing` | not tested |  |
| `AgingApi.add` | from a mod: `api.aging().add(player, agingId, days)` | Makes a player's age older or younger: an elder's blood, a draught of youth. | `AgingServiceTest#anActionAddsDaysOnlyToAnAgeThatHasBegunAndNeverBelowNothing` | not tested |  |
| `AgingApi.yearDays` | from a mod: `api.aging().yearDays(agingId)` | The length of a year in that age's own days: the admin's value, if one is set, otherwise the pack's. | `AgingAdminTest#anAdminCanSetTheYearLength` | not tested |  |
| `AgingApi.setYearDays` | from a mod: `api.aging().setYearDays(agingId, days)` | Sets how long a year is in that age's own days. | `AgingAdminTest#blankAgeIdsAreRefused` | not tested |  |
| `AgingApi.clearYearDays` | from a mod: `api.aging().clearYearDays(agingId)` | Goes back to what the pack says. | `AgingAdminTest#blankAgeIdsAreRefused` | not tested |  |
| `AgingApi.yearGain` | from a mod: `api.aging().yearGain(agingId, traitId)` | Returns the trait’s growth per year and its cap, including admin overrides. | `AgingAdminTest#aTraitGainAndCapAreReadAndSet` | not tested |  |
| `AgingApi.setYearGain` | from a mod: `api.aging().setYearGain(agingId, traitId, gain, cap)` | Sets what one trait gains per whole year and the most it ever adds. | `AgingAdminTest#blankTraitIdsAreRefused` | not tested |  |
| `AgingApi.clearYearGain` | from a mod: `api.aging().clearYearGain(agingId, traitId)` | Goes back to what the pack says for one trait's gain and cap. | `AgingAdminTest#blankTraitIdsAreRefused` | not tested |  |
| `AppearanceApi.form` | from a mod: `api.appearance().form(player)` | Returns the form the player is in; TRUE until they switch, and again after their race changes. | `GeneticsServiceTest#theFormIsSavedAndARaceChangeStartsInTheTrueForm` | not tested |  |
| `AppearanceApi.switchForm` | from a mod: `api.appearance().switchForm(player, to)` | Switches the player's form. | `GeneticsServiceTest#askingForTheFormOneIsInStartsNoWait` | not tested |  |
| `AppearanceApi.opening` | from a mod: `api.appearance().opening(modId, priority, raceId, rule)` | Says who may take a race's human-like form. | `GeneticsServiceTest#aSlowRaceIsNoFasterInHumanForm` | not tested |  |
| `AreasApi.area` | from a mod: `api.areas().area(world)` | Returns the area of that world: the admin's, if one is set, otherwise the pack's, or empty for a missing name or a world without an area. | `AreaServiceTest#aPackAreaAppliesUntilAnAdminSetsOne` | not tested |  |
| `AreasApi.setArea` | from a mod: `api.areas().setArea(world, lowest, highest)` | Sets the level range of a world, as an admin does. | `AreaServiceTest#settingAnAreaWithoutAWorldReturnsBadWorld` | not tested |  |
| `AreasApi.removeArea` | from a mod: `api.areas().removeArea(world)` | Removes the admin's area of a world, so a pack's one, if there is one, applies again. | `AreaServiceTest#removingAnAreaWithoutAWorldReturnsBadWorld` | not tested |  |
| `AreasApi.hunterRoles` | from a mod: `api.areas().hunterRoles(world)` | Returns the effective list of hunter roles, empty for a null or blank name or when the pack has not opted in. | `AreaServiceTest#hunterCallsAlsoHandleMissingWorldsAndInvalidRoleLists` | not tested |  |
| `AreasApi.setHunterRoles` | from a mod: `api.areas().setHunterRoles(world, roles)` | Replaces the hunter list until restart or until a pack redefines the area. | `AreaServiceTest#hunterCallsAlsoHandleMissingWorldsAndInvalidRoleLists` | not tested |  |
| `AreasApi.hunterLevelMargin` | from a mod: `api.areas().hunterLevelMargin()` | Returns the writable server setting for how many levels above the area's maximum count as strong. | `AreaServiceTest#hunterSettingsAreWritableAndStartAtTenLevelsAndThirtyMinutes` | not tested |  |
| `AreasApi.hunterCooldownMinutes` | from a mod: `api.areas().hunterCooldownMinutes()` | Returns the writable server setting for the minimum minutes between attempts for one player. | `AreaServiceTest#hunterSettingsAreWritableAndStartAtTenLevelsAndThirtyMinutes` | not tested |  |
| `BestiaryApi.register` | from a mod: `api.bestiary().register(modId, priority, entry)` | Adds an entry. | `BestiaryServiceTest#anIdTheGuideCouldNotTakeOrTellApartIsRefused` | not tested |  |
| `BestiaryApi.entries` | from a mod: `api.bestiary().entries()` | The entries in use, by id. | `BestiaryBuiltInsTest#theBuiltInEntriesAreThirtyAndEachRoleIsInOneOfThem` | not tested |  |
| `BestiaryApi.of` | from a mod: `api.bestiary().of(player)` | What a player knows, by entry id, including entries whose mod is not loaded now. | `BestiaryServiceTest#aFailedWriteIsKeptRetriedAndLoggedOncePerOutage` | not tested |  |
| `BestiaryApi.mark` | from a mod: `api.bestiary().mark(player, entryId, discovery)` | Unlocks an entry for a player, who may be offline. | `ControlCoreBestiaryGuideTest#theMostEntriesAllFitAndUnlock` | not tested |  |
| `BestiaryApi.reset` | from a mod: `api.bestiary().reset(player, entryId)` | Makes an entry unknown to a player again. | `BestiaryServiceTest#aFailedWriteIsKeptRetriedAndLoggedOncePerOutage` | not tested |  |
| `BestiaryApi.onChange` | from a mod: `api.bestiary().onChange(listener)` | Subscribes to changes to bestiary entries. | `BestiaryServiceTest#resetLocksAgainAndListenersHearEveryChangeEvenIfOneThrows` | not tested |  |
| `BondsApi.register` | from a mod: `api.bonds().register(kind)` / `api.bonds().register(modId, priority, kind)` | The same, saying which mod registers it. | `ServiceCallsTest#bonds` | not tested |  |
| `BondsApi.offer` | from a mod: `api.bonds().offer(from, to, kindId)` | Offers another player a bond; the offer stands for 60 seconds. | `BondServiceTest#aBondIsAgreedGrowsOldGivesWhileTheTwoAreTogetherAndCanBeBroken` | not tested |  |
| `BondsApi.accept` | from a mod: `api.bonds().accept(player)` | Accepts the bond a player was offered. | `BondServiceTest#aBondIsAgreedGrowsOldGivesWhileTheTwoAreTogetherAndCanBeBroken` | not tested |  |
| `BondsApi.end` | from a mod: `api.bonds().end(player, other, kindId)` | Ends a bond; either of the two can. | `BondServiceTest#aBondThatEndsWhileTheDistanceIsAskedGivesNothing` | not tested |  |
| `BondsApi.of` | from a mod: `api.bonds().of(player)` | Returns a player's bonds. | `BondServiceTest#theBondsTabShowsTheStageAndEndsOnlyOnTheSecondPress` | not tested |  |
| `BondsApi.age` | from a mod: `api.bonds().age(player, other, kindId)` | Returns how many days old the bond between two players is; -1 if they have none of that kind. | `BondServiceTest#aBondIsAgreedGrowsOldGivesWhileTheTwoAreTogetherAndCanBeBroken` | not tested |  |
| `CalendarApi.kept` | from a mod: `api.calendar().kept()` | Returns whether a pack gave this server a calendar with seasons. | `CalendarServiceTest#aServerWithNoCalendarHasNoDate` | not tested |  |
| `CalendarApi.seasons` | from a mod: `api.calendar().seasons()` | Returns the seasons of a year with their days, in order; none with no calendar. | `CalendarServiceTest#aServerWithNoCalendarHasNoDate` | not tested |  |
| `CalendarApi.date` | from a mod: `api.calendar().date(worldId)` | Returns the date there; empty with no calendar, or before the main world has told its day after a start. | `CalendarServiceTest#aServerWithNoCalendarHasNoDate` | not tested |  |
| `ChoicesApi.register` | from a mod: `api.choices().register(choice)` / `api.choices().register(modId, priority, choice)` | The same, saying which mod registers it. | `LateGiveTest#aChoiceMadeJustBeforeTheyLeftGivesNothingAfter` | not tested |  |
| `ChoicesApi.unlock` | from a mod: `api.choices().unlock(player, choiceId)` | Lets a player choose an option from now on. | `SystemServicesTest#aPlayerHoldsOneOptionPerGroupAndOnlyOnesTheyUnlocked` | not tested |  |
| `ChoicesApi.choose` | from a mod: `api.choices().choose(player, choiceId)` | Makes an option the player's choice in its group, replacing the one they had there. | `LateGiveTest#aChoiceMadeJustBeforeTheyLeftGivesNothingAfter` | not tested |  |
| `ChoicesApi.clear` | from a mod: `api.choices().clear(player, group)` | Leaves a group without a choice. | `ServiceCallsTest#choicesUniquesAndLevels` | not tested |  |
| `ChoicesApi.of` | from a mod: `api.choices().of(player)` | Returns what they unlocked and what they chose in each group. | `SystemServicesTest#aPlayerHoldsOneOptionPerGroupAndOnlyOnesTheyUnlocked` | not tested |  |
| `ChoicesApi.registered` | from a mod: `api.choices().registered()` | A read-only copy of everything registered. | `ScriptingApiTest#theOptionsPowersPlacesAndFormsAreListed` | not tested |  |
| `ConstructsApi.save` | from a mod: `api.constructs().save(player, name, size)` | Saves the shape of what stands in front of a player, in place of one with the same name, and chooses it. | `ConstructServiceTest#anotherModSavesChoosesListsAndDeletes` | not tested |  |
| `ConstructsApi.choose` | from a mod: `api.constructs().choose(player, name)` | Returns the construct that the player's construct power now builds, or Constructs.Unknown. | `ConstructServiceTest#anotherModSavesChoosesListsAndDeletes` | not tested |  |
| `ConstructsApi.delete` | from a mod: `api.constructs().delete(player, name)` | Returns the construct that was deleted, or Constructs.Unknown. | `ConstructServiceTest#anotherModSavesChoosesListsAndDeletes` | not tested |  |
| `ConstructsApi.of` | from a mod: `api.constructs().of(player)` | Returns the player's saved constructs and the name of the chosen one. | `ConstructServiceTest#anotherModSavesChoosesListsAndDeletes` | not tested |  |
| `ContractsApi.damaged` | from a mod: `api.contracts().damaged()` | Returns how many entries in the saved contracts cannot be read, for admins. | none | not tested |  |
| `ContractsApi.setAside` | from a mod: `api.contracts().setAside()` | Returns a line saying contracts.json could not be read and what its copy is called; empty otherwise. | none | not tested |  |
| `ContractsApi.offer` | from a mod: `api.contracts().offer(player, groupId, otherGroupId, offer)` | Proposes a contract. | `ContractServiceTest#whatMakesNoSenseIsRefused` | not tested |  |
| `ContractsApi.sign` | from a mod: `api.contracts().sign(player, groupId, contractId)` | Signs an offer. | `ContractServiceTest#theWarWarningCountsContractsWithAnyGroupOfTheEnemysSide` | not tested |  |
| `ContractsApi.withdraw` | from a mod: `api.contracts().withdraw(player, groupId, contractId)` | Takes back or turns down an offer that not both have signed. | `ItemTransfersTest#aGroupThatIsGoneLeavesItsListToItsLastOwner` | not tested |  |
| `ContractsApi.cancel` | from a mod: `api.contracts().cancel(player, groupId, contractId)` | Asks to cancel a signed contract, or agrees to it. | `HubGroupTabTest#whatASecondPressConfirmsIsWhatLeavingAndCancellingWouldDoNow` | not tested |  |
| `ContractsApi.handIn` | from a mod: `api.contracts().handIn(player, groupId, contractId)` | Hands in the stack the player holds, at most what their group still owes: the payment or deposit before the signing, the goods after it. | `DeliveryTest#goodsOnTheirWayHoldBackTheEndDate` | not tested |  |
| `ContractsApi.collect` | from a mod: `api.contracts().collect(player, groupId)` | Gives the player what waits for their group, one stack after another until the bag is full. | `DeliveryTest#anOpenDeliveryIsCancelledAtItsEndDateWhileItemsAreOff` | not tested |  |
| `ContractsApi.collections` | from a mod: `api.contracts().collections()` | What waits to be collected, by group: and the group's id, or player: and the player's id. | `DeliveryTest#aDamagedGroupFreezesItEvenWhenEverythingIsDelivered` | not tested |  |
| `ContractsApi.cancelByAdmin` | from a mod: `api.contracts().cancelByAdmin(contractId)` | Cancels an offer or a signed contract without asking the groups. | `ContractServiceTest#anEndedContractWithNoHistoryDoesNotStopTheTick` | not tested |  |
| `ContractsApi.unfinishedMoves` | from a mod: `api.contracts().unfinishedMoves()` | Every item move that is not over, the oldest first. | `ContractAdminTest#aMoveTheServerStillWorksOnCannotBeSettled` | not tested |  |
| `ContractsApi.settle` | from a mod: `api.contracts().settle(moveNumber, moved, by)` | Settles a move that a crash left behind. | `GearMovesTest#anAdminCannotSettleAGearMoveThatIsStillRunning` | not tested |  |
| `ContractsApi.register` | from a mod: `api.contracts().register(modId, priority, term)` | Adds a kind of contract that your mod judges: call fulfilled or broken with the same mod id when it is decided. | `HiredFightersTest#anUnfinishedTermBreaksAtTheEndDateButIsCancelledWithoutItsMod` | not tested |  |
| `ContractsApi.terms` | from a mod: `api.contracts().terms()` | Every kind of contract there is, by id. | `HiredFightersTest#aModAddsATermAndTakesItAway` | not tested |  |
| `ContractsApi.fulfilled` | from a mod: `api.contracts().fulfilled(modId, contractId)` | Ends a signed contract as done, so the doer gets the payment. | `HiredFightersTest#aModCannotJudgeWhatIsNotItsOwn` | not tested |  |
| `ContractsApi.broken` | from a mod: `api.contracts().broken(modId, contractId, groupId)` | Ends a signed contract as broken by one of its groups. | `HiredFightersTest#aModCannotJudgeWhatIsNotItsOwn` | not tested |  |
| `ContractsApi.of` | from a mod: `api.contracts().of(groupId)` | Every contract and offer of a group, the newest first. | `ContractServiceTest#itCountsOnlyOnceBothHaveSigned` | not tested |  |
| `ContractsApi.all` | from a mod: `api.contracts().all()` | Every contract and offer there is, the newest first. | `JsonContractStoreTest#anEntryWithoutBothPartiesInFullIsSetAsideAndTheOthersStillEnd` | not tested |  |
| `ContractsApi.find` | from a mod: `api.contracts().find(contractId)` | Returns the contract with this ID, if known. | `HiredFightersTest#oneDefeatCanCountForOneContractAndBreakAnother` | not tested |  |
| `ContractsApi.onChange` | from a mod: `api.contracts().onChange(listener)` | Hears of every change to a contract, on a thread of its own and in order. | `ContractServiceTest#aBrokenListenerDoesNotStopTheNext` | not tested |  |
| `CreaturesApi.register` | from a mod: `api.creatures().register(creature)` / `api.creatures().register(modId, priority, creature)` | The same, saying which mod registers it. | `CreatureLevelTest#aNonWildCreatureRollsFromItsRoleEvenInAnArea` | not tested |  |
| `CreaturesApi.level` | from a mod: `api.creatures().level(actor)` | Returns the level it spawned with; empty if it is not a registered creature in the world. | `CreatureLevelTest#aRoleThatIsNoCreatureKeepsWhatWasSaved` | not tested |  |
| `DuelsApi.challenge` | from a mod: `api.duels().challenge(challenger, challenged)` | Asks another player for a duel; the challenge stands for 30 seconds. | `ContractServiceTest#aCreaturesHitAndKillReachTheDuelAndTheContractAsItsOwners` | not tested |  |
| `DuelsApi.accept` | from a mod: `api.duels().accept(challenged)` | Accepts the challenge a player was sent; the duel begins. | `ContractServiceTest#aCreaturesHitAndKillReachTheDuelAndTheContractAsItsOwners` | not tested |  |
| `DuelsApi.giveUp` | from a mod: `api.duels().giveUp(player)` | Gives up the duel a player is in; the other wins. | `DuelServiceTest#aNoticeThatFailsCostsTheDuelNeitherItsOtherNoticeNorItsSignals` | not tested |  |
| `DuelsApi.opponent` | from a mod: `api.duels().opponent(player)` | Returns who the player is duelling now. | `DuelServiceTest#aDuelIsAgreedSoftensOnlyTheBlowThatWouldKillAndNamesAWinner` | not tested |  |
| `EncountersApi.installed` | from a mod: `api.encounters().installed()` | Returns the ids of the encounters that can be started, in order. | `EncounterRunsTest#installedEncountersAreListedInOrder` | not tested |  |
| `EncountersApi.start` | from a mod: `api.encounters().start(encounter, at)` | Starts an encounter. | `EncounterRunsTest#anInstalledEncounterStartsWhereAsked` | not tested |  |
| `EncountersApi.stop` | from a mod: `api.encounters().stop(run)` | Stops a run and removes the creatures it spawned. | `EncounterRunsTest#stoppingAsksTheWorldTheEncounterIsIn` | not tested |  |
| `EncountersApi.running` | from a mod: `api.encounters().running()` | Returns every encounter in a loaded part of a world, by encounter id. | `EncounterRunsTest#runningOnesAreListedUntilTheyEnd` | not tested |  |
| `EncountersApi.onStart` | from a mod: `api.encounters().onStart(listener)` | Registers a listener for new and reloaded encounters. | `EncounterRunsTest#aBrokenListenerDoesNotSilenceTheNext` | not tested |  |
| `EncountersApi.onEnd` | from a mod: `api.encounters().onEnd(listener)` | Registers a listener for stopped, removed, or unloaded encounters. | `EncounterRunsTest#listenersHearOneStartAndOneEnd` | not tested |  |
| `EncountersApi.onBeaten` | from a mod: `api.encounters().onBeaten(listener)` | Listens for an encounter’s HelixBeaten action, once per run. | `EncounterServiceTest#aFlagThatCannotBeRaisedDoesNotSilenceTheListeners` | not tested |  |
| `EncountersApi.onPhase` | from a mod: `api.encounters().onPhase(listener)` | Listens for named phase changes from the encounter’s HelixPhase action. | `EncounterServiceTest#aPhaseOfTheFileReachesTheListeners` | not tested |  |
| `EncountersApi.setPhase` | from a mod: `api.encounters().setPhase(run, state)` | Puts a running encounter in one of the states of its own file. | `EncounterServiceTest#aPhaseIsSetInTheWorldOfTheRun` | not tested |  |
| `EncountersApi.scale` | from a mod: `api.encounters().scale(scale)` / `api.encounters().scale(modId, priority, scale)` | Makes the creatures of an encounter grow with the players in it, counted once for each creature when it appears. | `EncounterServiceTest#creaturesGrowWithThePlayersBeyondTheFirstUpToTheMost` | not tested |  |
| `EncountersApi.reward` | from a mod: `api.encounters().reward(reward)` / `api.encounters().reward(modId, priority, reward)` | Registers what a reward name gives. A name nobody registered still fires its signal, with the default wait. | `EncounterServiceTest#aRunPaysAPlayerOnceForANameEvenWithoutAWait` | not tested |  |
| `EncountersApi.fighters` | from a mod: `api.encounters().fighters(run)` | Returns who fought in it so far. | `EncounterServiceTest#aBlowMakesAFighterOfThePlayerWhoFacedTheCreature` | not tested |  |
| `EncountersApi.onReward` | from a mod: `api.encounters().onReward(listener)` | Listens after players receive encounter rewards. | `EncounterServiceTest#aBrokenListenerDoesNotStopTheNextOne` | not tested |  |
| `EnergiesApi.register` | from a mod: `api.energies().register(resource)` / `api.energies().register(modId, priority, resource)` | The same, saying which mod registers it. | `ScriptingApiTest#theEnergiesStandingsAndDrillsAreListed` | not tested |  |
| `EnergiesApi.available` | from a mod: `api.energies().available(player, resourceId)` | Returns how much the player has now; zero if they do not have this energy. | `EnergyServiceTest#aPlayerWithoutAnEnergyHasNoneOfItAndCannotBeGivenIt` | not tested |  |
| `EnergiesApi.add` | from a mod: `api.energies().add(player, resourceId, amount)` | Gives a player energy, for example blood for feeding; negative amounts take it. | `EnergyServiceTest#aPlayerWithoutAnEnergyHasNoneOfItAndCannotBeGivenIt` | not tested |  |
| `EnergiesApi.registered` | from a mod: `api.energies().registered()` | A read-only copy of everything registered. | `ScriptingApiTest#theEnergiesStandingsAndDrillsAreListed` | not tested |  |
| `FactionsApi.invite` | from a mod: `api.factions().invite(player, groupId, otherGroupId, name)` | Offers another group to join this group's faction, or, when this group has none, to found one with it. | `FactionTest#onlyTheLeadingGroupInvitesRemovesAndHandsOver` | not tested |  |
| `FactionsApi.accept` | from a mod: `api.factions().accept(player, groupId, fromGroupId)` | Takes the offer fromGroupId made to groupId. | `FactionTest#aGroupIsInOneFactionOnly` | not tested |  |
| `FactionsApi.invites` | from a mod: `api.factions().invites(player, groupId)` | Returns the open offers to this group; empty when the player may not answer them. | `FactionTest#aGroupIsInOneFactionOnly` | not tested |  |
| `FactionsApi.leave` | from a mod: `api.factions().leave(player, groupId)` | Returns the faction as it is afterwards; with one group left it has ended. | `FactionSidesTest#anOfferTheFactionMadeIsTheLastGroups` | not tested |  |
| `FactionsApi.remove` | from a mod: `api.factions().remove(player, groupId, otherGroupId)` | Lets the leading group remove another group from the faction, or returns a refusal. | `FactionTest#onlyTheLeadingGroupInvitesRemovesAndHandsOver` | not tested |  |
| `FactionsApi.lead` | from a mod: `api.factions().lead(player, groupId, otherGroupId)` | Hands the lead to another member group. | `FactionTest#onlyTheLeadingGroupInvitesRemovesAndHandsOver` | not tested |  |
| `FactionsApi.of` | from a mod: `api.factions().of(groupId)` | Returns the faction that group is in. | `FactionTest#foundingNeedsBoth` | not tested |  |
| `FactionsApi.all` | from a mod: `api.factions().all()` | Returns every faction. | `FactionSidesTest#joiningAtWarIsRefused` | not tested |  |
| `FactionsApi.end` | from a mod: `api.factions().end(factionId)` | Ends a faction, whatever its groups say; for admins. | `FactionSidesTest#aFactionEndedByAnAdminDropsItsRelations` | not tested |  |
| `FactionsApi.onChange` | from a mod: `api.factions().onChange(listener)` | Listens for faction changes after they are saved. | `FactionTest#foundingNeedsBoth` | not tested |  |
| `FlagsApi.set` | from a mod: `api.flags().set(name, on)` | Sets or clears a flag. | `PowerServiceTest#aFlagOfTheServerIsKeptTellsWhenItIsRaisedAndMeetsARequirement` | not tested |  |
| `FlagsApi.has` | from a mod: `api.flags().has(name)` | Reports whether the server-wide flag is set. | `PowerServiceTest#aFlagOfTheServerIsKeptTellsWhenItIsRaisedAndMeetsARequirement` | not tested |  |
| `FlagsApi.all` | from a mod: `api.flags().all()` | Returns every flag that is set, in name order. | none | not tested |  |
| `FormsApi.register` | from a mod: `api.forms().register(form)` / `api.forms().register(modId, priority, form)` | The same, saying which mod registers it. | `FormKeepTest#whatHappensWhileTheConditionIsAskedWins` | not tested |  |
| `FormsApi.enter` | from a mod: `api.forms().enter(player, formId)` | Puts a player in a form, ending the one they were in. | `FormUpkeepTest#aFormIsPaidForEverySecondAndEndsWhenItCannotBe` | not tested |  |
| `FormsApi.leave` | from a mod: `api.forms().leave(player)` | Ends the player's form and starts its cooldown; does nothing if they are in none. | `FormKeepTest#loggingOutAndInDoesNotSkipTheCooldownOfAKeptForm` | not tested |  |
| `FormsApi.current` | from a mod: `api.forms().current(player)` | Returns the form they are in, if any. | `FormKeepTest#aConditionNobodyCanAnswerLeavesTheSaveUntouched` | not tested |  |
| `FormsApi.remaining` | from a mod: `api.forms().remaining(player)` | Returns how long their form still holds; empty if they are in none or it holds until left. | `FormKeepTest#aKeptFormIsGivenAgainOnceWithTheTimeThatWasLeftAndNoSignal` | not tested |  |
| `FormsApi.registered` | from a mod: `api.forms().registered()` | A read-only copy of everything registered. | `LearnedFormsTest#aFormIsLearnedWhileAnAbilityThatEntersItIsOwned` | not tested |  |
| `FormsApi.learned` | from a mod: `api.forms().learned(player)` | The forms a player has learned: those an ability they own can put them in (Ability#entersForm()). | `LearnedFormsTest#aFormEnteredInsideAConditionARepeatOrADelayCounts` | not tested |  |
| `GeneticsApi.register` | from a mod: `api.genetics().register(gene)` / `api.genetics().register(modId, priority, gene)` / `api.genetics().register(species)` / `api.genetics().register(modId, priority, species)` / `api.genetics().register(race)` / `api.genetics().register(modId, priority, race)` / `api.genetics().register(trigger)` | Registers a gene, species, race, or gene trigger. | `GeneticsServiceTest#aPickedTrorkWearsTheGamesTrorkBodyWithItsHealth` | not tested |  |
| `GeneticsApi.assign` | from a mod: `api.genetics().assign(player, raceId, choices)` | Starts a character over with a race's DNA: expression and discoveries are reset. | `GeneticsServiceTest#theFormIsSavedAndARaceChangeStartsInTheTrueForm` | not tested |  |
| `GeneticsApi.offerReset` | from a mod: `api.genetics().offerReset(player)` | Opens a screen to confirm changing the player’s race and genes while keeping other progress. | `GeneticsServiceTest#aCharacterWithNoDnaHasNothingToResetAndLosesNothing` | not tested |  |
| `GeneticsApi.express` | from a mod: `api.genetics().express(player, geneId, state)` | Switches a gene the character carries on or off for good, without changing their DNA. | `ServiceCallsTest#genetics` | not tested |  |
| `GeneticsApi.assignMixed` | from a mod: `api.genetics().assignMixed(player, raceIds, choices)` | Gives a player the DNA of a character of mixed heritage: a hybrid of two races, a tribrid of three. | `ServiceCallsTest#genetics` | not tested |  |
| `GeneticsApi.mixing` | from a mod: `api.genetics().mixing(most)` | Says how many races one new character can be of on the race page: 1 for no mixing (the default), 2 for hybrids, 3 for tribrids. | none | not tested |  |
| `GeneticsApi.expressFor` | from a mod: `api.genetics().expressFor(player, geneId, state, time)` | Switches a gene for a while, as a full moon or a potion does; afterwards it is as it was before. | `ServiceCallsTest#genetics` | not tested |  |
| `GeneticsApi.reveal` | from a mod: `api.genetics().reveal(player, geneId)` | Lets the player know about a dormant gene they carry. | `GeneticsServiceTest#theFormIsSavedAndARaceChangeStartsInTheTrueForm` | not tested |  |
| `GeneticsApi.mutate` | from a mod: `api.genetics().mutate(player, geneId, first, second)` | Rewrites one gene of a character's DNA, or gives them a gene they did not carry. | `GeneChangesTest#aGeneChangedOnPurposeAfterwardsIsNotPutBack` | not tested |  |
| `GeneticsApi.transmit` | from a mod: `api.genetics().transmit(giver, receiver, geneIds)` | Passes genes from one character to another, as a bite or a blood rite does, and records the giver as the receiver's sire. | `ServiceCallsTest#genetics` | not tested |  |
| `GeneticsApi.heir` | from a mod: `api.genetics().heir(mother, father)` | Mixes two characters' DNA into a child's, one allele per gene from each. | `GeneticsServiceTest#anHeirOfTwoPlayersCanBeAdopted` | not tested |  |
| `GeneticsApi.adopt` | from a mod: `api.genetics().adopt(player, genome)` | Replaces a character's whole DNA, for example with an heir's; expression and discoveries are reset. | `GeneticsServiceTest#anHeirOfTwoPlayersCanBeAdopted` | not tested |  |
| `GeneticsApi.restore` | from a mod: `api.genetics().restore(player)` | Cures what radiation changed: every changed gene gets the pair it had before its first change. | `GeneChangesTest#aGeneChangedOnPurposeAfterwardsIsNotPutBack` | not tested |  |
| `GeneticsApi.of` | from a mod: `api.genetics().of(player)` | Returns the character's DNA, expression, discoveries, sire and race. | `GeneticsServiceTest#aBiteTurnsAHumanAndRecordsTheSire` | not tested |  |
| `GeneticsApi.sire` | from a mod: `api.genetics().sire(player)` | Works for a player who is offline. | `LineageTest#thoseSiredAreFoundAfterARestartWithoutAnyoneOnline` | not tested |  |
| `GeneticsApi.sired` | from a mod: `api.genetics().sired(player)` | Works for players who are offline. | `LineageTest#siresSavedBeforeTheyWereListedAreReadOnceFromEveryone` | not tested |  |
| `GeneticsApi.expression` | from a mod: `api.genetics().expression(player, geneId)` | Returns the gene's state right now, including a temporary one; empty if the character does not carry it or no mod registers it. | `GeneticsServiceTest#aTriggerSwitchesAGeneWhileItsConditionHoldsAndSavesNothing` | not tested |  |
| `GeneticsApi.species` | from a mod: `api.genetics().species(player)` | Returns what the character is right now, from the species tags of everything they have; empty if no species matches. | `GeneticsServiceTest#aBiteTurnsAHumanAndRecordsTheSire` | not tested |  |
| `GeneticsApi.visibleGenes` | from a mod: `api.genetics().visibleGenes(player)` | Returns the genes the player may be shown: the carried ones that are not dormant, plus revealed ones. | `GeneticsServiceTest#awakeningADormantGeneChangesTheSpeciesWithoutChangingTheDna` | not tested |  |
| `GeneticsApi.races` | from a mod: `api.genetics().races()` | A read-only copy of everything registered. | `ScriptingApiTest#theRacesAreListed` | not tested |  |
| `GeneticsApi.gifts` | from a mod: `api.genetics().gifts(raceId, choices)` | What a race is sure to give, as the race picker shows it before the pick. | `GeneticsServiceTest#aCampOfARaceLearnsAsFastAsTheRacesSureGenesSay` | not tested |  |
| `GroupsApi.damaged` | from a mod: `api.groups().damaged()` | Returns the counts and recovery details of unreadable group data. | `JsonGroupStoreTest#aHealthyFileBlocksNothingAfterASaveAndARestart` | not tested |  |
| `GroupsApi.register` | from a mod: `api.groups().register(type)` / `api.groups().register(modId, priority, type)` / `api.groups().register(perk)` / `api.groups().register(modId, priority, perk)` | Registers a group type or group perk. | `GroupPermissionTest#aTypeThatSaysNothingKeepsEverythingForTheOwner` | not tested |  |
| `GroupsApi.loners` | from a mod: `api.groups().loners(gives)` | Sets what players who are in no group have, such as a lone wolf's penalty. | `GroupMembershipTest#onlyWhoIsInNoGroupAtAllIsALoner` | not tested |  |
| `GroupsApi.configure` | from a mod: `api.groups().configure(leveling)` | Sets how groups level up from their experience; until this is called Leveling#DEFAULT applies. | `GroupAndCreatureTest#membersShareThePerksTheirGroupQualifiesFor` | not tested |  |
| `GroupsApi.reward` | from a mod: `api.groups().reward(signal, xp)` | Makes a signal fired for a member worth experience for their main group, times its amount. | `GroupMembershipTest#experienceGoesToTheMainGroupOnly` | not tested |  |
| `GroupsApi.share` | from a mod: `api.groups().share(signal, radius)` | Shares a member’s signal once with each nearby member across all their groups. | `GroupRulesTest#aSharedSignalReachesTheMembersNearbyOnce` | not tested |  |
| `GroupsApi.create` | from a mod: `api.groups().create(owner, name)` / `api.groups().create(owner, typeId, name)` | Founds a group of a type. | `GroupAndCreatureTest#membersShareThePerksTheirGroupQualifiesFor` | not tested |  |
| `GroupsApi.invite` | from a mod: `api.groups().invite(owner, invited)` / `api.groups().invite(owner, groupId, invited)` | PlayerId) for a group by its id; invitations from several groups can be open. | `GroupAndCreatureTest#membersShareThePerksTheirGroupQualifiesFor` | not tested |  |
| `GroupsApi.accept` | from a mod: `api.groups().accept(invited)` / `api.groups().accept(invited, groupId)` | Accept(PlayerId) for the invitation of one group. | `GroupAndCreatureTest#membersShareThePerksTheirGroupQualifiesFor` | not tested |  |
| `GroupsApi.request` | from a mod: `api.groups().request(player, member)` / `api.groups().request(player, groupId)` | PlayerId) for a group by its id. | `HiddenMembershipTest#askingToJoinAPlayersGroupNeverReachesAHiddenOne` | not tested |  |
| `GroupsApi.answer` | from a mod: `api.groups().answer(owner, requester, approve)` / `api.groups().answer(owner, groupId, requester, approve)` | PlayerId, boolean) for a group by its id. | `GroupRulesTest#anInvitationRunsOutAndAnOpenGroupTakesRequests` | not tested |  |
| `GroupsApi.open` | from a mod: `api.groups().open(owner, open)` / `api.groups().open(owner, groupId, open)` | Boolean) for a group by its id. | `GroupRulesTest#anInvitationRunsOutAndAnOpenGroupTakesRequests` | not tested |  |
| `GroupsApi.leave` | from a mod: `api.groups().leave(player)` / `api.groups().leave(player, groupId)` | Leave(PlayerId) for a group by its id. | `GroupAndCreatureTest#theOwnerLeavingHandsTheGroupOnAndTheLastMemberEndsIt` | not tested |  |
| `GroupsApi.kick` | from a mod: `api.groups().kick(owner, member, ban)` / `api.groups().kick(owner, groupId, member, ban)` | PlayerId, Duration) for a group by its id. | `GroupMembershipTest#losingTheMainGroupMovesItToTheLongestHeldOne` | not tested |  |
| `GroupsApi.transfer` | from a mod: `api.groups().transfer(owner, member)` / `api.groups().transfer(owner, groupId, member)` | PlayerId) for a group by its id. | `GroupRulesTest#aNewRankKeepsTheTimeAMemberJoinedAndLeavingLosesIt` | not tested |  |
| `GroupsApi.promote` | from a mod: `api.groups().promote(owner, member, up)` / `api.groups().promote(owner, groupId, member, up)` | PlayerId, boolean) for a group by its id. | `GroupRulesTest#aTypeSetsTheSizeTheRanksAndWhoIsNew` | not tested |  |
| `GroupsApi.disband` | from a mod: `api.groups().disband(owner)` / `api.groups().disband(owner, groupId)` | Disband(PlayerId) for a group by its id. | `GroupRulesTest#groupsThatAgreeToAnAllianceAndPartiesProtectTheirOwn` | not tested |  |
| `GroupsApi.ally` | from a mod: `api.groups().ally(owner, otherOwner)` / `api.groups().ally(owner, groupId, otherGroupId)` | Offers an alliance from one group to another, or accepts the one the other offered. | `GroupMembershipTest#anAllianceCountsBetweenMainGroups` | not tested |  |
| `GroupsApi.unally` | from a mod: `api.groups().unally(owner, otherOwner)` / `api.groups().unally(owner, groupId, otherGroupId)` | Ends the alliance of two groups, or takes back an offer. | `GroupRulesTest#groupsThatAgreeToAnAllianceAndPartiesProtectTheirOwn` | not tested |  |
| `GroupsApi.relations` | from a mod: `api.groups().relations(groupId)` | Returns what it is to other groups, one relationship for each; none means neutral. | `RelationsTest#aRivalNeedsOnlyOneSideAndOnlyThatSideEndsIt` | not tested |  |
| `GroupsApi.sideId` | from a mod: `api.groups().sideId(groupId)` | Returns whose side a group is on in relationships, which is what Relation names; its own id, unless it shares a side with other groups. | `FactionSidesTest#theFactionIsTheSideOfItsGroups` | not tested |  |
| `GroupsApi.offer` | from a mod: `api.groups().offer(player, groupId, otherGroupId, kind)` | Offers a partnership or an alliance to a group, or accepts the same offer from it. | `HubGroupTabTest#joiningAFactionTakesASecondPressAndSaysWhatEnds` | not tested |  |
| `GroupsApi.offers` | from a mod: `api.groups().offers(player, groupId)` | Returns the offers to a group nobody answered yet, the oldest first; none for who may not answer them. | `FactionSidesTest#anOfferTheFactionMadeIsTheLastGroups` | not tested |  |
| `GroupsApi.rival` | from a mod: `api.groups().rival(player, groupId, otherGroupId)` | Declares a group a rival, which the other side need not agree to. | `FactionSidesTest#aGroupWhoseFactionCannotBeReadStartsNothingNew` | not tested |  |
| `GroupsApi.end` | from a mod: `api.groups().end(player, groupId, otherGroupId)` | Ends a partnership or an alliance from either side, or a rivalry from the side that declared it. | `RelationsTest#aRivalNeedsOnlyOneSideAndOnlyThatSideEndsIt` | not tested |  |
| `GroupsApi.benefits` | from a mod: `api.groups().benefits(player, groupId, otherGroupId, ticked)` | Sets what a group is willing to share with a partner. | `RelationsTest#onlyWhoMayManageRelationshipsCan` | not tested |  |
| `GroupsApi.partnersOnline` | from a mod: `api.groups().partnersOnline(player, groupId)` | Returns the online members of its partners, where both sides share that; none for who is not a member. | `FactionSidesTest#whatTheFactionSharedIsSharedByTheLastGroup` | not tested |  |
| `GroupsApi.onRelation` | from a mod: `api.groups().onRelation(listener)` | Tells a mod about every relationship made or ended, after it is saved. | `SideRuleTest#everyGroupOnTheSideHearsOfItsWar` | not tested |  |
| `GroupsApi.war` | from a mod: `api.groups().war(player, groupId, otherGroupId)` | Declares war on a group, in place of what they were to each other. | `FactionSidesTest#aGroupWhoseFactionCannotBeReadStartsNothingNew` | not tested |  |
| `GroupsApi.peace` | from a mod: `api.groups().peace(player, groupId, otherGroupId)` | Offers peace, or accepts the peace the other side offered; they are neutral afterwards. | `WarTest#peaceNeedsBothAndLeavesThemNeutral` | not tested |  |
| `GroupsApi.wars` | from a mod: `api.groups().wars()` | Returns every war, those whose warning is still running included. | `FactionCommandsTest#anAdminIsToldWhichWarsEndBeforeAFactionIsEnded` | not tested |  |
| `GroupsApi.endWarByAdmin` | from a mod: `api.groups().endWarByAdmin(relationId)` | Ends a war whatever its sides want. | `WarTest#anAdminEndsAnyWar` | not tested |  |
| `GroupsApi.waiting` | from a mod: `api.groups().waiting(player)` | A player who loses their main group while any of their groups is at war has none until those wars end. | `FactionSidesTest#anAdminEndingAFactionAtWarSettlesThoseWhoWaited` | not tested |  |
| `GroupsApi.harm` | from a mod: `api.groups().harm(attacker, target)` | Returns what decides whether one player can hurt another. | `HiddenMembershipTest#anOutsiderHearsNothingOfASharedHiddenGroup` | not tested |  |
| `GroupsApi.protectedFrom` | from a mod: `api.groups().protectedFrom(attacker, target)` | Returns whether these two may not hurt each other: harm is SHARED_GROUP, SHARED_FACTION or ALLIED. | `FactionSidesTest#groupsOfOneFactionCannotHurtEachOther` | not tested |  |
| `GroupsApi.of` | from a mod: `api.groups().of(player)` | Returns their main group; empty when they are in none. | `GroupAndCreatureTest#theOwnerLeavingHandsTheGroupOnAndTheLastMemberEndsIt` | not tested |  |
| `GroupsApi.all` | from a mod: `api.groups().all(player)` / `api.groups().all()` | Every group there is, the oldest first. | `AdoptedCreatureTest#aNameThatMeansSeveralIsRefusedAndListedForTheAdmin` | not tested |  |
| `GroupsApi.invitations` | from a mod: `api.groups().invitations(player)` | Returns the groups with an open invitation for them, the newest last. | `GroupMembershipTest#invitationsFromTwoGroupsStayOpenTogether` | not tested |  |
| `GroupsApi.requests` | from a mod: `api.groups().requests(owner, groupId)` | Returns who asked to join the owner's group and has no answer yet; empty when they do not own it. | `GroupMembershipTest#aRequestToOneGroupIsNotAnsweredByAnother` | not tested |  |
| `GroupsApi.onChange` | from a mod: `api.groups().onChange(listener)` | Tells a listener whenever a player joins or leaves a group or their main group changes. | `GroupMembershipTest#otherModsHearOfJoiningLeavingAndMainChanges` | not tested |  |
| `GroupsApi.hide` | from a mod: `api.groups().hide(player, groupId, hidden)` | Keeps a membership from players outside the group, or shows it again. | `GroupLocksTest#noChangeToAGroupGivesPowersUnderItsLock` | not tested |  |
| `GroupsApi.visible` | from a mod: `api.groups().visible(viewer, subject)` | The groups of a player that another player may know about. | `HiddenMembershipTest#membersStillSeeAHiddenMember` | not tested |  |
| `GroupsApi.find` | from a mod: `api.groups().find(groupId)` | Returns the group, if there is one. | `RelationsTest#aSharedSignalReachesPartnersWithoutExperience` | not tested |  |
| `GroupsApi.main` | from a mod: `api.groups().main(player, groupId)` | Makes one of a player's groups their main one, as if they chose it themselves: once every 24 hours. | `GroupLocksTest#noChangeToAGroupGivesPowersUnderItsLock` | not tested |  |
| `GroupsApi.mainByAdmin` | from a mod: `api.groups().mainByAdmin(player, groupId)` | Makes one of a player's groups their main one at any time, for admins and for mods acting on their own. | `WarTest#whoLosesTheirMainGroupIsToldWhy` | not tested |  |
| `GroupsApi.may` | from a mod: `api.groups().may(player, groupId, permission)` | Returns whether a player is the group's owner or has a rank its type trusts with this. | `GroupPermissionTest#aRankCanBeTrustedWithEachPermission` | not tested |  |
| `GroupsApi.level` | from a mod: `api.groups().level(group)` | Returns its level, from 1. | `GroupAndCreatureTest#membersShareThePerksTheirGroupQualifiesFor` | not tested |  |
| `GroupsApi.select` | from a mod: `api.groups().select(player, groupId)` | Chooses which of the player's groups their group commands act on, as /hx-group-select does. | `HubGroupTabTest#joiningAFactionTakesASecondPressAndSaysWhatEnds` | not tested |  |
| `HomesApi.rules` | from a mod: `api.homes().rules(rules)` | Says which blocks are beds and doors and what a house needs. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `HomesApi.register` | from a mod: `api.homes().register(resident)` / `api.homes().register(modId, priority, resident)` | The same, saying which mod registers it. | `HomeServiceTest#breakingAHomeTellsOfEveryTownspersonWhoLeftIt` | not tested |  |
| `HomesApi.invite` | from a mod: `api.homes().invite(owner, guest, invited)` | Invites a player into every home of the owner, or takes the invitation back. | `HomeServiceTest#theOneWhoNeedsAnInvitationIsPutBackOutsideUntilInvitedIn` | not tested |  |
| `HomesApi.of` | from a mod: `api.homes().of(player)` | Returns the player's homes. | `HomeServiceTest#aBedMakesAClosedRoomAHomeAndRoomsBehindItsDoorsAreTheSameHouse` | not tested |  |
| `HomesApi.townsperson` | from a mod: `api.homes().townsperson(residentId)` | Returns their saved creature, once one was made. | `HomeServiceTest#breakingAHomeTellsOfEveryTownspersonWhoLeftIt` | not tested |  |
| `HomesApi.standing` | from a mod: `api.homes().standing(player)` | Returns what the home a player stands in is to them. | `HomeServiceTest#aBedMakesAClosedRoomAHomeAndRoomsBehindItsDoorsAreTheSameHouse` | not tested |  |
| `IndividualsApi.of` | from a mod: `api.individuals().of(owner)` | Lists the saved creatures belonging to the player. | `AdoptedCreatureTest#releasedAndDeletedGearRecordsAreOnlyWaitingItemsAfterRestart` | not tested |  |
| `IndividualsApi.ofGroup` | from a mod: `api.individuals().ofGroup(groupId)` | The creatures a group owns. | `AdoptedCreatureTest#aHolderActsOnTheGroupsCreatureAndAMemberOrOutsiderDoesNot` | not tested |  |
| `IndividualsApi.all` | from a mod: `api.individuals().all()` | Every record there is, for admins. | `AdoptedCreatureTest#releasedAndDeletedGearRecordsAreOnlyWaitingItemsAfterRestart` | not tested |  |
| `IndividualsApi.gear` | from a mod: `api.individuals().gear(id)` | The items a creature keeps as gear, by item id; an item whose mod is gone is listed by its id and never deleted. | none | not tested |  |
| `IndividualsApi.giveGear` | from a mod: `api.individuals().giveGear(player, creature)` | Gives the item in the player's hand to the creature's record. | none | not tested |  |
| `IndividualsApi.takeGear` | from a mod: `api.individuals().takeGear(player, creature, item)` | Takes one item of the creature's gear back into the player's bag, by its item. | none | not tested |  |
| `IndividualsApi.collectableGear` | from a mod: `api.individuals().collectableGear(player)` | The ended creatures whose waiting gear this player may collect, by id. | none | not tested |  |
| `IndividualsApi.collectGear` | from a mod: `api.individuals().collectGear(player, creature)` | Collects the waiting gear of an ended creature into the player's bag, and deletes the record once its last item is collected and saved. | none | not tested |  |
| `IndividualsApi.find` | from a mod: `api.individuals().find(id)` | Returns the creature record with this ID, if known. | `AdoptedCreatureTest#aBrokenHomeLeavesTheRecordWaitingForTheNextOne` | not tested |  |
| `IndividualsApi.findByBody` | from a mod: `api.individuals().findByBody(body)` | The record that body belongs to, if it has one. | `AdoptedCreatureTest#aModFindsARecordByItsBody` | not tested |  |
| `IndividualsApi.whereabouts` | from a mod: `api.individuals().whereabouts(individual)` | Returns whether a creature is dead, away, unloaded, or here, with sight data when available. | `AdoptedCreatureTest#eachCreatureCardSaysHowItIsAndWhere` | not tested |  |
| `IndividualsApi.mayRide` | from a mod: `api.individuals().mayRide(rider, body)` | Reports whether the player may ride the creature under its ownership and familiarity rules. | `AdoptedCreatureTest#nobodyRidesACreatureWhoseRecordCannotBeReadAndItIsLoggedOnce` | not tested |  |
| `IndividualsApi.answererOf` | from a mod: `api.individuals().answererOf(body)` | Returns the player or group responsible for this creature, or empty if neither is known. | `AdoptedCreatureTest#aModAsksWhoAnswersForACreature` | not tested |  |
| `IndividualsApi.keeps` | from a mod: `api.individuals().keeps(body)` | Reports whether cleanup must leave this creature body alone, including bodies with unreadable records. | `AdoptedCreatureTest#aCleanupIsToldWhichBodiesAreKept` | not tested |  |
| `IndividualsApi.name` | from a mod: `api.individuals().name(owner, summonId, name)` | Gives one of the owner's unnamed summons of this kind a name and a record. | `NamedSummonTest#aNameIsOneShortLineWithoutMarkup` | not tested |  |
| `IndividualsApi.rename` | from a mod: `api.individuals().rename(owner, id, name)` | Changes the name of the owner’s saved creature, or returns a refusal. | `AdoptedCreatureTest#noModCanMakeAPlayersCreatureATownsperson` | not tested |  |
| `IndividualsApi.call` | from a mod: `api.individuals().call(owner, id)` | Calls the owner’s saved creature to them, or returns a refusal. | `AdoptedCreatureTest#aTownspersonIsNobodysToChange` | not tested |  |
| `IndividualsApi.sendAway` | from a mod: `api.individuals().sendAway(owner, id)` | Dismisses the owner’s saved creature without deleting its record, or returns a refusal. | `AdoptedCreatureTest#aTownspersonIsNobodysToChange` | not tested |  |
| `IndividualsApi.order` | from a mod: `api.individuals().order(owner, id, stance)` | Tells one creature that is out and loaded what to do. NONE takes the order back. | `AdoptedCreatureTest#aTownspersonIsNobodysToChange` | not tested |  |
| `IndividualsApi.stance` | from a mod: `api.individuals().stance(id)` | What this creature has been told; NONE also when it is not out. | `AdoptedCreatureTest#anAdoptedCreatureTakesOrdersButWillNotGuard` | not tested |  |
| `IndividualsApi.adopt` | from a mod: `api.individuals().adopt(body, owner)` / `api.individuals().adopt(body, owner, kindId)` | Adopts a wild body into a saved creature record for a player or group, or returns a refusal. | `AdoptedCreatureTest#adoptingIsRefusedForOneNotThereOneTakenOneWithARecordAtTheLimitsAndWithoutTheDisk` | not tested |  |
| `IndividualsApi.register` | from a mod: `api.individuals().register(modId, priority, kind)` | Adds a kind of adopted creature. | `GearCommandsTest#aCreatureWhoseKindCannotBeReleasedShowsNoRelease` | not tested |  |
| `IndividualsApi.releaseUnowned` | from a mod: `api.individuals().releaseUnowned(id)` | For admins: releases an adopted creature that belongs to nobody. | `AdoptedCreatureTest#aMemberCannotBeAdoptedGivenReleasedOrRevived` | not tested |  |
| `IndividualsApi.give` | from a mod: `api.individuals().give(id, to)` | Moves an adopted creature without asking anyone to accept; limits still hold. | `AdoptedCreatureTest#aGiftThatFailsOrThrowsGivesTheReceiversPlaceBack` | not tested |  |
| `IndividualsApi.offer` | from a mod: `api.individuals().offer(giver, id, to)` | Offers the giver's adopted creature. | `AdoptedCreatureTest#aMemberGivesToTheGroupAndOnlyAHolderAccepts` | not tested |  |
| `IndividualsApi.accept` | from a mod: `api.individuals().accept(player, giver)` | Takes what the giver offers this player, or a group they may answer for. | `AdoptedCreatureTest#aGiverWhoLeftTheGroupNoLongerGivesToIt` | not tested |  |
| `IndividualsApi.ties` | from a mod: `api.individuals().ties(id)` | What this creature is to others, whichever record holds it. | `AdoptedCreatureTest#aTieIsStoredOnOneRecordAndSeenFromBoth` | not tested |  |
| `IndividualsApi.tie` | from a mod: `api.individuals().tie(id, tie)` | Saves a tie on this creature's record: tie says who the other is to it. | `AdoptedCreatureTest#aTieIsStoredOnOneRecordAndSeenFromBoth` | not tested |  |
| `IndividualsApi.untie` | from a mod: `api.individuals().untie(id, tie)` | Removes a tie. A built-in one may be stored on either record; a mod's only on this one. | `AdoptedCreatureTest#aBuiltInTieIsUndoneFromEitherSide` | not tested |  |
| `IndividualsApi.field` | from a mod: `api.individuals().field(id, key)` | Reads the named field from a saved creature. | `AdoptedCreatureTest#aModsFieldsAreBoundedPerMod` | not tested |  |
| `IndividualsApi.setField` | from a mod: `api.individuals().setField(id, key, value)` | Keeps a text on the record under a mod's prefix, mymod:name: at most 16 keys of 256 characters each for one mod. | `AdoptedCreatureTest#aTownspersonWhoDiedAndWasReplacedIsNotRemovedAsOutdated` | not tested |  |
| `IndividualsApi.release` | from a mod: `api.individuals().release(owner, id)` | Deletes the record. A summon stays owned, without a name; an adopted creature stays as a wild one. | `AdoptedCreatureTest#aPlaceJustFilledIsCountedOnce` | not tested |  |
| `IndividualsApi.resetName` | from a mod: `api.individuals().resetName(id)` | For admins: takes a name away. | `AdoptedCreatureTest#aTownspersonIsNobodysToChange` | not tested |  |
| `IndividualsApi.reviving` | from a mod: `api.individuals().reviving(rule)` | Registers a rule that can refuse to revive a creature. | `AdoptedCreatureTest#aModCanReadChangeOrRefuseTheTerms` | not tested |  |
| `IndividualsApi.terms` | from a mod: `api.individuals().terms(id)` | What reviving this creature needs now, or why a mod refuses it. | `AdoptedCreatureTest#theKindsWaitReplacesTheServersAndARuleStillRunsAfter` | not tested |  |
| `IndividualsApi.revive` | from a mod: `api.individuals().revive(id)` | Brings a dead adopted creature back at once and for nothing; limits still hold. | `AdoptedCreatureTest#aMemberCannotBeAdoptedGivenReleasedOrRevived` | not tested |  |
| `IndividualsApi.damaged` | from a mod: `api.individuals().damaged()` | Returns how many records are there but cannot be read. | `NamedSummonTest#oneWithoutAReadableOwnerCountsForTheServerOnlyAndIsSaidSo` | not tested |  |
| `IndividualsApi.listen` | from a mod: `api.individuals().listen(listener)` | Listeners are told on HelixCore's news thread, never under its locks. | `NamedSummonTest#aModMayActOnWhatItHears` | not tested |  |
| `ItemsApi.register` | from a mod: `api.items().register(power)` / `api.items().register(slot)` / `api.items().register(modId, priority, slot)` / `api.items().register(upgrade)` / `api.items().register(modId, priority, upgrade)` | Registers an item’s powers, accessory slot, or item upgrade. | `EquipmentServiceTest#anItemFromTheInventoryGoesToTheFirstFreeSlotItFits` | not tested |  |
| `ItemsApi.fit` | from a mod: `api.items().fit(itemId, slotId)` | Lets an item go in a kind of accessory slot. | `EquipmentServiceTest#aPlayerWhoLeavesKeepsWhatWaitsForThem` | not tested |  |
| `ItemsApi.slots` | from a mod: `api.items().slots()` | Returns the kinds of accessory slot, in id order. | none | not tested |  |
| `ItemsApi.accessories` | from a mod: `api.items().accessories(player)` | Returns the id of the item in each of their filled accessory slots, by slot key such as ring#0. | `EquipmentServiceTest#anAccessoryLeavesTheHandGivesItsPowerIsSavedAndComesBackAsItWas` | not tested |  |
| `ItemsApi.waiting` | from a mod: `api.items().waiting(player)` | Returns the ids of the items kept for them because their inventory had no room; each is handed back once there is room. | `EquipmentServiceTest#anItemKeptInMemoryOnlyOutlivesLeavingAndIsSavedLater` | not tested |  |
| `ItemsApi.equip` | from a mod: `api.items().equip(player, slotId, index)` | Moves the item in the player's hand into an accessory slot. | `EquipmentServiceTest#aRefusedItemNeverLeavesTheHand` | not tested |  |
| `ItemsApi.unequip` | from a mod: `api.items().unequip(player, slotKey)` | Gives the item in an accessory slot back to the player. | `EquipmentServiceTest#anAccessoryLeavesTheHandGivesItsPowerIsSavedAndComesBackAsItWas` | not tested |  |
| `KindsApi.action` | from a mod: `api.kinds().action(modId, priority, id, kind)` | Returns close it to take the kind out again. | `KindsServiceTest#anIdWithoutItsModIsRefused` | not tested |  |
| `KindsApi.requirement` | from a mod: `api.kinds().requirement(modId, priority, id, kind)` | Registers a requirement kind for packs; close the subscription to unregister it. | `KindsServiceTest#aRequirementOfAMissingOrFailingKindIsNotMet` | not tested |  |
| `KindsApi.condition` | from a mod: `api.kinds().condition(modId, priority, id, kind)` | Registers a condition kind for pack conditions; close the subscription to unregister it. | `KindsServiceTest#aConditionNobodyCanAnswerIsFalseAlsoBehindNot` | not tested |  |
| `KindsApi.contribution` | from a mod: `api.kinds().contribution(modId, priority, id, kind)` | Registers a contribution kind for pack grants; close the subscription to unregister it. | `KindsServiceTest#aContributionIsAppliedOnceForEqualFieldsAndUndoneWithItsLastSource` | not tested |  |
| `LevelsApi.configure` | from a mod: `api.levels().configure(leveling)` | Sets how players level up; until this is called Leveling#DEFAULT applies. | `CharacterTabTest#itShowsLevelRankAttributesGeneStandingAndChoicesAndAPressChooses` | not tested |  |
| `LevelsApi.register` | from a mod: `api.levels().register(attribute)` / `api.levels().register(modId, priority, attribute)` / `api.levels().register(rank)` / `api.levels().register(modId, priority, rank)` / `api.levels().register(milestone)` / `api.levels().register(modId, priority, milestone)` | Registers an attribute, rank, or level milestone. | `AttributeMaximumTest#morePointsThanALoweredPackMaximumGiveNoMoreThanTheSetValue` | not tested |  |
| `LevelsApi.reward` | from a mod: `api.levels().reward(signal, xp)` | Makes a signal worth experience each time it fires, times its amount. | `SystemServicesTest#experienceBecomesLevelsThatPayPointsAndFireSignals` | not tested |  |
| `LevelsApi.addXp` | from a mod: `api.levels().addXp(player, xp)` | Returns their level afterwards. | `SystemServicesTest#aMilestonePaysAtItsLevelAndNotBefore` | not tested |  |
| `LevelsApi.spend` | from a mod: `api.levels().spend(player, attributeId, points)` | Spends a player's attribute points. | `SystemServicesTest#attributePointsBuyTraitBonusesAndRanksFollowTheLevel` | not tested |  |
| `LevelsApi.setMaximum` | from a mod: `api.levels().setMaximum(attributeId, traitId, bonus)` | Sets what an attribute gives for one trait with every point in it. | `AttributeMaximumTest#whatCannotBeSetIsRefusedAndChangesNothing` | not tested |  |
| `LevelsApi.clearMaximum` | from a mod: `api.levels().clearMaximum(attributeId, traitId)` | Goes back to what the pack or mod says. | `AttributeMaximumTest#whatCannotBeSetIsRefusedAndChangesNothing` | not tested |  |
| `LevelsApi.maximums` | from a mod: `api.levels().maximums(attributeId)` | Returns what each trait it raises gives at its maximum now, or Levels.UnknownAttribute. | `AttributeMaximumTest#theSetValueIsWhatEveryPointGivesAndReachesPlayersAtOnce` | not tested |  |
| `LevelsApi.of` | from a mod: `api.levels().of(player)` | Returns their level, experience and attribute points. | `CharacterTabTest#itShowsLevelRankAttributesGeneStandingAndChoicesAndAPressChooses` | not tested |  |
| `LevelsApi.rank` | from a mod: `api.levels().rank(player)` | Returns the rank with the highest level they have reached, if any. | `SystemServicesTest#attributePointsBuyTraitBonusesAndRanksFollowTheLevel` | not tested |  |
| `MemoryApi.of` | from a mod: `api.memory().of(creature, player)` | Returns how well the creature knows the player and what it thinks of them, already faded; zeros if it does not remember them. | `CreatureMemoryServiceTest#otherModsReadAndChangeIt` | not tested |  |
| `MemoryApi.view` | from a mod: `api.memory().view(creature, player)` | Returns what the creature makes of the player now. | `CreatureMemoryServiceTest#aBigHitCostsThePartOfItsHealth` | not tested |  |
| `MemoryApi.change` | from a mod: `api.memory().change(creature, player, familiarity, regard)` | Adds familiarity and regard to a creature’s memory of this player, within their limits. | `CreatureMemoryServiceTest#aForgottenPlayerIsForgottenByLoadedAndUnloadedCreatures` | not tested |  |
| `MemoryApi.remembered` | from a mod: `api.memory().remembered(creature)` | Returns every player the creature remembers, already faded. | `CreatureMemoryServiceTest#otherModsReadAndChangeIt` | not tested |  |
| `MemoryApi.forget` | from a mod: `api.memory().forget(player)` | Makes every creature forget a player, also those that are not loaded now. | `CreatureMemoryServiceTest#aForgottenPlayerIsForgottenByLoadedAndUnloadedCreatures` | not tested |  |
| `MemoryApi.onChange` | from a mod: `api.memory().onChange(listener)` | Listens for memory changes in order on a background thread. | `CreatureMemoryServiceTest#aListenerFromAModThatIsGoneDoesNotStopTheOthers` | not tested |  |
| `MetersApi.register` | from a mod: `api.meters().register(meter)` / `api.meters().register(modId, priority, meter)` | The same, saying which mod registers it. | `ServiceCallsTest#metersFormsAndPlaces` | not tested |  |
| `MovementApi.pull` | from a mod: `api.movement().pull(player, range, speed)` | Throws the player toward the block they look at, like a grappling hook reeling in. | `FrozenStaysTest#aFrozenPlayerNeitherPullsNorSwings` | not tested |  |
| `MovementApi.swing` | from a mod: `api.movement().swing(player, range)` | Ties the player to the block they look at with a rope as long as their distance to it, so they swing under it until release. | `FrozenStaysTest#aFrozenPlayerNeitherPullsNorSwings` | not tested |  |
| `MovementApi.release` | from a mod: `api.movement().release(player)` | Lets go of the rope; does nothing if the player holds none. | `FrozenStaysTest#theOtherMovesStillReachTheGame` | not tested |  |
| `MovementApi.fly` | from a mod: `api.movement().fly(player, flight)` | Turns powered flight on or off. | `FrozenStaysTest#theOtherMovesStillReachTheGame` | not tested |  |
| `MovementApi.grab` | from a mod: `api.movement().grab(player, range, distance)` | Lifts the creature or player the player looks at and holds it in front of them wherever they look, until hurl. | `FrozenStaysTest#aFrozenPlayerGrabsNothing` | not tested |  |
| `MovementApi.hurl` | from a mod: `api.movement().hurl(player, speed)` | Throws what the player holds the way they look. | `FrozenStaysTest#theOtherMovesStillReachTheGame` | not tested |  |
| `MovementApi.particles` | from a mod: `api.movement().particles(player, effect)` | Shows a particle effect at the player, for everyone nearby. | `FrozenStaysTest#theOtherMovesStillReachTheGame` | not tested |  |
| `MovementApi.lookedAt` | from a mod: `api.movement().lookedAt(player, range)` | Returns the player they are looking at, if any. | `FrozenStaysTest#theOtherMovesStillReachTheGame` | not tested |  |
| `NeedsApi.register` | from a mod: `api.needs().register(need)` / `api.needs().register(modId, priority, need)` / `api.needs().register(breath)` / `api.needs().register(modId, priority, breath)` / `api.needs().register(weakness)` / `api.needs().register(modId, priority, weakness)` / `api.needs().register(stronger)` / `api.needs().register(modId, priority, stronger)` | Registers a need, breath rule, weakness, or danger-linked power bonus. | `ScienceCoreLinkTest#aStrongerKindFeedsWhileAnotherHarms` | not tested |  |
| `NeedsApi.rating` | from a mod: `api.needs().rating(player, danger)` | How a player stands up to a danger now, from their traits. | `DangerRatingTest#traitsSayTheRatingAndStrongerBeatsImmuneBeatsTheRest` | not tested |  |
| `NeedsApi.exposed` | from a mod: `api.needs().exposed(player, danger, strength)` | Says that a danger reaches a player now. A mod with dangers calls it each second; the bonuses of Stronger end about two seconds after the last call. | `DangerRatingTest#bonusesGrowInStepsAreSetOnlyOnAStepAndEndWhenTheCallsStop` | not tested |  |
| `NeedsApi.air` | from a mod: `api.needs().air(zone, air)` | Says what there is to breathe in a zone of the world. | `NeedServiceTest#aBodyChokesWhereTheAirDoesNotFitItAndOnlyIfItBreathes` | not tested |  |
| `NpcsApi.usable` | from a mod: `api.npcs().usable(modId, priority, role, hint, handler)` | Shows the prompt to use them on NPCs of a role, and asks your code when a player does. A role that already handles its own use keeps its own prompt. | `NpcServiceTest#theHighestPriorityIsAskedFirstAndTheFirstYesEndsIt` | not tested |  |
| `NpcsApi.talked` | from a mod: `api.npcs().talked(player, npc)` | Fires talk and talk: for a player. | `NpcServiceTest#talkingIsFiredOnlyWhenTheNpcIsThere` | not tested |  |
| `OffersApi.register` | from a mod: `api.offers().register(offer)` / `api.offers().register(modId, priority, offer)` | The same, saying which mod registers it. | `OfferServiceTest#aModTakesItsOfferOutAgain` | not tested |  |
| `OffersApi.registered` | from a mod: `api.offers().registered()` | Returns a read-only copy of every registered offer. | `OfferServiceTest#aModTakesItsOfferOutAgain` | not tested |  |
| `OffersApi.give` | from a mod: `api.offers().give(player, offerId)` | Opens an offer for a player. | `OfferServiceTest#aGrantedPickIsClosedEvenIfTheCloseCannotBeSaved` | not tested |  |
| `OffersApi.current` | from a mod: `api.offers().current(player)` | Returns their open offer. | `OfferCommandsTest#onlyYesRefuses` | not tested |  |
| `OffersApi.pick` | from a mod: `api.offers().pick(player, number, index)` | Takes an option for a player. | `OfferServiceTest#anEarlierOfferButtonDoesNothing` | not tested |  |
| `OffersApi.refuse` | from a mod: `api.offers().refuse(player, number)` | Closes an offer and gives nothing. | `OfferServiceTest#anEarlierOfferButtonDoesNothing` | not tested |  |
| `PacksApi.load` | from a mod: `api.packs().load(name, json)` | Registers everything in a pack. | `JsonPacksTest#aWrongEntryIsReportedWithWhereItIsAndTheRestStillLoads` | not tested |  |
| `PowersApi.register` | from a mod: `api.powers().register(trait)` / `api.powers().register(modId, priority, trait)` | The same, saying which mod registers it. | `GeneticsServiceTest#aSlowRaceIsNoFasterInHumanForm` | not tested |  |
| `PowersApi.find` | from a mod: `api.powers().find(traitId)` | Returns the trait, if it is registered. | none | not tested |  |
| `PowersApi.effect` | from a mod: `api.powers().effect(modId, priority, traitId, effect)` | Gives a trait an effect in the game. | `TraitEffectTest#anEffectThatThrowsIsLoggedOnceAndStopsNobodyElse` | not tested |  |
| `PowersApi.set` | from a mod: `api.powers().set(player, source, contributions)` | Replaces everything one source gives a player; an empty list removes the source. | `PowerServiceTest#aTrailLastsAsLongAsItsSourceAndAConstructKnowsItsShape` | not tested |  |
| `PowersApi.of` | from a mod: `api.powers().of(player)` | Returns everything every source gives the player now. | `PowerServiceTest#tagsEnergiesAndLooksAreReadFromEverySource` | not tested |  |
| `PowersApi.trait` | from a mod: `api.powers().trait(player, traitId)` | Returns the trait's value for the player; zero for an unregistered trait. | `DodgePackTest#aPackMakesADodgeOfAThrowAndAMomentOfInvulnerability` | not tested |  |
| `PowersApi.suppress` | from a mod: `api.powers().suppress(player, source, ids)` | Takes things away from a player whatever gives them: a trait, an ability, an energy, a look or a trail, each by its id. | `KindsServiceTest#aSuppressedContributionIsNotApplied` | not tested |  |
| `PowersApi.scale` | from a mod: `api.powers().scale(player, source, factors)` | Makes traits of a player count for more or less, whatever gives them: a hybrid with half the strength of each bloodline. | `PowerServiceTest#aTraitsTotalCanBeScaledAndTheFactorsOfSeveralSourcesMultiply` | not tested |  |
| `PowersApi.traits` | from a mod: `api.powers().traits(player)` | Returns the value of every registered trait for the player. | `PowerServiceTest#whatSourcesGiveAddsUpAndEachSourceIsReplacedAsAWhole` | not tested |  |
| `PowersApi.speciesTags` | from a mod: `api.powers().speciesTags(player)` | Returns the species tags the player has through their powers. | `PowerServiceTest#removingAnIdNeverTakesASpeciesTagAway` | not tested |  |
| `PowersApi.energies` | from a mod: `api.powers().energies(player)` | Returns the energy IDs the player’s powers give access to. | `PowerServiceTest#tagsEnergiesAndLooksAreReadFromEverySource` | not tested |  |
| `PowersApi.deniedEnergies` | from a mod: `api.powers().deniedEnergies(player)` | Returns the energies a source takes from the player, which they cannot spend whatever else gives them. | `PowerServiceTest#aSourceDeniesAnEnergyUntilItIsGone` | not tested |  |
| `PowersApi.looks` | from a mod: `api.powers().looks(player)` | Returns the player's appearance values by feature. | `GeneticsServiceTest#aPickedTrorkWearsTheGamesTrorkBodyWithItsHealth` | not tested |  |
| `ProgressApi.register` | from a mod: `api.progress().register(tree)` / `api.progress().register(modId, priority, tree)` / `api.progress().register(quest)` / `api.progress().register(modId, priority, quest)` / `api.progress().register(routine)` / `api.progress().register(modId, priority, routine)` | Registers a skill tree, quest, or repeating routine. | `SystemServicesTest#aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens` | not tested |  |
| `ProgressApi.addSkillPoints` | from a mod: `api.progress().addSkillPoints(player, points)` | Adds to the player’s unspent skill points. | `HeritageTest#onlyATrorkSeesAndBuysTheTrorkNodeForOnePoint` | not tested |  |
| `ProgressApi.buy` | from a mod: `api.progress().buy(player, treeId, nodeId)` | Buys a node of a skill tree for a player. | `ProgressServiceTest#aGateThatIsOpenStaysOpenAfterARespec` | not tested |  |
| `ProgressApi.price` | from a mod: `api.progress().price(treeId, nodeId, items)` | Sets items a node costs on top of its skill points and its energy price: a rare core for the last node of a tree. | `ProgressServiceTest#anUnpaidNodeLeavesEverythingAsItWasAndNoChargeWaitsUnderTheLock` | not tested |  |
| `ProgressApi.skills` | from a mod: `api.progress().skills(player)` | Returns the player’s saved skill progress. | `HeritageTest#onlyATrorkSeesAndBuysTheTrorkNodeForOnePoint` | not tested |  |
| `ProgressApi.respec` | from a mod: `api.progress().respec(player, treeId)` | Takes back every node of a tree the player bought, with what the nodes gave, and returns the skill points they cost. | `ProgressServiceTest#aGateThatIsOpenStaysOpenAfterARespec` | not tested |  |
| `ProgressApi.reveal` | from a mod: `api.progress().reveal(player, treeId, nodeId)` | Shows a hidden node of a skill tree to a player, for good. | `SystemServicesTest#aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens` | not tested |  |
| `ProgressApi.start` | from a mod: `api.progress().start(player, questId)` | Starts a quest for a player: from then on signals count toward it. | `SharedSignalTest#aSharedSignalCountsForTheMemberNearbyButNoModIsToldTheyDidIt` | not tested |  |
| `ProgressApi.signal` | from a mod: `api.progress().signal(player, signal, amount)` | Tells HelixCore something happened, for quests that count it. | `SharedSignalTest#aSharedSignalCountsForTheMemberNearbyButNoModIsToldTheyDidIt` | not tested |  |
| `ProgressApi.claim` | from a mod: `api.progress().claim(player, questId)` | Claims a finished quest's reward: its skill points once, and what it gives for good. | `GoalsTest#aStartedQuestIsTrackedByItsOpenTaskAndLeavesTheBoxOnceClaimed` | not tested |  |
| `ProgressApi.quests` | from a mod: `api.progress().quests(player)` | Returns the player’s saved quest progress. | `SharedSignalTest#aSharedSignalCountsForTheMemberNearbyButNoModIsToldTheyDidIt` | not tested |  |
| `ProgressApi.registeredQuests` | from a mod: `api.progress().registeredQuests()` | A read-only copy of everything registered. | `ScriptingApiTest#theQuestsAndSkillTreesAreListed` | not tested |  |
| `ProgressApi.trees` | from a mod: `api.progress().trees()` | A read-only copy of everything registered. | `ScriptingApiTest#theQuestsAndSkillTreesAreListed` | not tested |  |
| `RitesApi.register` | from a mod: `api.rites().register(rite)` / `api.rites().register(modId, priority, rite)` | The same, saying which mod registers it. | `RiteServiceTest#aRefundedRiteIsNeverCounted` | not tested |  |
| `RivalsApi.register` | from a mod: `api.rivals().register(modId, priority, role, kind)` | Lets a kind of creature become rivals. | `RivalVisitTest#aRoleThatLooksLikeABossOrAPetIsWarnedAboutOnce` | not tested |  |
| `RivalsApi.exclude` | from a mod: `api.rivals().exclude(role)` | Keeps a role from becoming a rival, whoever registered it; rivals it already has stay away. | `RivalVisitTest#aRoleThatLooksLikeABossOrAPetIsWarnedAboutOnce` | not tested |  |
| `RivalsApi.all` | from a mod: `api.rivals().all()` | Lists saved rivals. | `RivalServiceTest#aRestartEndsEveryVisitWithNothingWonOrLost` | not tested |  |
| `RivalsApi.of` | from a mod: `api.rivals().of(player)` | Lists rivals belonging to the player. | `RivalServiceTest#forgettingAPlayerInCreatureMemoryEndsTheirRivalsToo` | not tested |  |
| `RivalsApi.title` | from a mod: `api.rivals().title(rival)` | Returns its name with the title of its newest scar. | none | not tested |  |
| `RivalsApi.make` | from a mod: `api.rivals().make(creature, player)` | Makes a creature a player's rival without the roll. | `RivalVisitTest#aKillerStaysWhenItsRivalCannotBeWritten` | not tested |  |
| `RivalsApi.send` | from a mod: `api.rivals().send(rival)` | Sends a rival now, without its wait and the roll. | `RivalVisitTest#anExcludedRoleMakesAndSendsNoRivals` | not tested |  |
| `RivalsApi.end` | from a mod: `api.rivals().end(rival)` | Ends a rival's story, paying nobody; its body leaves at once. | `RivalVisitTest#otherModsHearWhatHappens` | not tested |  |
| `RivalsApi.forget` | from a mod: `api.rivals().forget(player)` | Ends every rival of a player. | `RivalVisitTest#forgettingAPlayerEndsAllTheirRivals` | not tested |  |
| `RivalsApi.refused` | from a mod: `api.rivals().refused(player)` | Returns whether the player wants no rivals. | `RivalCommandsTest#aPlayerSwitchesRivalsOffAndOn` | not tested |  |
| `RivalsApi.refuse` | from a mod: `api.rivals().refuse(player, refused)` | Opts the player out of rivals or back in; existing rivals wait while opted out. | `RivalVisitTest#aModMakesARivalWithoutTheRollButWithinTheRules` | not tested |  |
| `RivalsApi.onChange` | from a mod: `api.rivals().onChange(listener)` | Listens for rival changes in order on a background thread. | `RivalVisitTest#aListenerThatFailsHarmsNothing` | not tested |  |
| `ShopApi.register` | from a mod: `api.shop().register(offer)` / `api.shop().register(modId, priority, offer)` | The same, saying which mod registers it. | `SharedConditionsTest#aBuyerWhoDoesNotMeetAnOfferPaysNothing` | not tested |  |
| `ShopApi.offers` | from a mod: `api.shop().offers()` | Returns the offers, in id order. | none | not tested |  |
| `ShopApi.buy` | from a mod: `api.shop().buy(player, offerId)` | Buys an offer: takes the price and runs what it gives. | `ServiceCallsTest#standingsTheShopAndConstructs` | not tested |  |
| `SignalsApi.listen` | from a mod: `api.signals().listen(modId, signal, listener)` | Returns close it when your mod stops. | `SignalServiceTest#aClosedListenerHearsNothingMoreNotEvenWhatWaits` | not tested |  |
| `SpellsApi.elements` | from a mod: `api.spells().elements(player)` | Returns the elements the player has learnt, by id. | none | not tested |  |
| `SpellsApi.shapes` | from a mod: `api.spells().shapes(player)` | Returns the shapes the player has learnt, by id. | none | not tested |  |
| `SpellsApi.strongest` | from a mod: `api.spells().strongest(player)` | Returns the strongest spell the player can compose, at least 1. | none | not tested |  |
| `SpellsApi.of` | from a mod: `api.spells().of(player)` | Returns the spell the player composed, if any. | `CustomSpellServiceTest#aSpellIsComposedFromLearntPartsAndCastForWhatTheyCost` | not tested |  |
| `SpellsApi.compose` | from a mod: `api.spells().compose(player, elementId, shapeId, strength)` | Makes a spell the player's own, in place of the one they had, with the same checks as the command. | `CustomSpellServiceTest#aSpellIsComposedFromLearntPartsAndCastForWhatTheyCost` | not tested |  |
| `StandingsApi.register` | from a mod: `api.standings().register(standing)` / `api.standings().register(modId, priority, standing)` | The same, saying which mod registers it. | `ScriptingApiTest#theEnergiesStandingsAndDrillsAreListed` | not tested |  |
| `StandingsApi.reward` | from a mod: `api.standings().reward(signal, standingId, amount)` | Makes a signal move a standing every time it fires, for the player it fires for. | `SystemServicesTest#aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens` | not tested |  |
| `StandingsApi.add` | from a mod: `api.standings().add(player, standingId, amount)` | Moves a player's standing. | `ServiceCallsTest#standingsTheShopAndConstructs` | not tested |  |
| `StandingsApi.of` | from a mod: `api.standings().of(player, standingId)` | Returns the player's value; zero until something moves it. | `SystemServicesTest#aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens` | not tested |  |
| `StandingsApi.rank` | from a mod: `api.standings().rank(player, standingId)` | Returns the named range the player's value is in. | `SystemServicesTest#aTreeIsAMapWithForksRanksAndPathsThatKarmaOpens` | not tested |  |
| `StandingsApi.registered` | from a mod: `api.standings().registered()` | A read-only copy of everything registered. | `ScriptingApiTest#theEnergiesStandingsAndDrillsAreListed` | not tested |  |
| `SummonsApi.register` | from a mod: `api.summons().register(summon)` / `api.summons().register(modId, priority, summon)` | The same, saying which mod registers it. | `AddonClashTest#aSummonKeepsTheLeashOfTheOneInUse` | not tested |  |
| `SummonsApi.give` | from a mod: `api.summons().give(player, summonId)` | Gives a player one more of a kind of summon. | `NamedSummonTest#nothingIsKeptForSomebodyWhoIsNotOnline` | not tested |  |
| `SummonsApi.captureRecent` | from a mod: `api.summons().captureRecent(player)` | Gives a player the summon captured from what they killed last, if that was within CAPTURE_SECONDS and has not been captured yet. | `NamedSummonTest#aFailedCaptureNeitherReplacesANewerKillNorBringsOneBackForSomebodyWhoLeft` | not tested |  |
| `SummonsApi.call` | from a mod: `api.summons().call(player, summonId)` | Calls one of a player's summons to their side. | `NamedSummonTest#oneOwnersFailureDoesNotEndTheRoundForTheOthers` | not tested |  |
| `SummonsApi.dismiss` | from a mod: `api.summons().dismiss(player)` | Sends every summon a player has out away; they still own them. | `NamedSummonTest#aBodyThatGoesTakesItsOrderWithIt` | not tested |  |
| `SummonsApi.order` | from a mod: `api.summons().order(player, order)` | Tells every partner a player has out what to do. | `SystemServicesTest#aPartnerGivesToItsOwnerWhileOutCostsUpkeepAndLeavesWhenItCannotBePaid` | not tested |  |
| `SummonsApi.owned` | from a mod: `api.summons().owned(player)` | Returns how many of each kind they own, by summon id. | `NamedSummonTest#nothingIsKeptForSomebodyWhoIsNotOnline` | not tested |  |
| `TrackingApi.track` | from a mod: `api.tracking().track(player, goal)` | Shows the goal by ID or quest name and returns its title, or returns a refusal. | `TrackerTest#anotherModTracksAGoalAndIsToldWhyNot` | not tested |  |
| `TrainingApi.register` | from a mod: `api.training().register(drill)` / `api.training().register(modId, priority, drill)` | The same, saying which mod registers it. | `ScriptingApiTest#theEnergiesStandingsAndDrillsAreListed` | not tested |  |
| `TrainingApi.open` | from a mod: `api.training().open(player, drillId)` | Opens a drill's page for a player. | `TrainingServiceTest#aDrillNobodyRegisteredIsRefused` | not tested |  |
| `TrainingApi.drills` | from a mod: `api.training().drills()` | A read-only copy of everything registered. | `ScriptingApiTest#theEnergiesStandingsAndDrillsAreListed` | not tested |  |
| `TravelApi.register` | from a mod: `api.travel().register(waypoint)` / `api.travel().register(modId, priority, waypoint)` | The same, saying which mod registers it. | `DuelServiceTest#aPlaceIsTravelledToOnceFoundForItsFeeAndOnlyAJourneyThatBeganIsPaidFor` | not tested |  |
| `TravelApi.discover` | from a mod: `api.travel().discover(player, waypointId)` | Marks a place as found by a player. | `DuelServiceTest#aPlaceIsTravelledToOnceFoundForItsFeeAndOnlyAJourneyThatBeganIsPaidFor` | not tested |  |
| `TravelApi.travel` | from a mod: `api.travel().travel(player, waypointId)` | Sends a player to a place they have found, for its fee. | `DuelServiceTest#aPlaceIsTravelledToOnceFoundForItsFeeAndOnlyAJourneyThatBeganIsPaidFor` | not tested |  |
| `TravelApi.registered` | from a mod: `api.travel().registered()` | A read-only copy of everything registered. | `ScaleAndWarpTest#aPlaceThatIsSomebodysIsOnlyForThoseTheyWelcome` | not tested |  |
| `TribesApi.register` | from a mod: `api.tribes().register(kind, ranks, trees)` / `api.tribes().register(kind, ranks, trees, race)` | As Ranks, List), for a kind whose camps are of this race. | `CampDriverTest#theBuiltInKindCannotBeTakenOver` | not tested |  |
| `TribesApi.replace` | from a mod: `api.tribes().replace(kind, ranks, trees)` / `api.tribes().replace(kind, ranks, trees, race)` | As Ranks, List), for a kind whose camps are of this race. | none | not tested |  |
| `TribesApi.newLand` | from a mod: `api.tribes().newLand(kind, found)` | Whether new land raises camps of a kind of your own too. | none | not tested |  |
| `TribesApi.registerLook` | from a mod: `api.tribes().registerLook(race, role, prefab, from)` | Gives the camps of a race their own body and hut. | none | not tested |  |
| `TribesApi.registerHuts` | from a mod: `api.tribes().registerHuts(race, learningSpeed, huts, from)` / `api.tribes().registerHuts(race, huts, from)` | Registers larger hut designs for a camp race and how quickly camps learn them. | none | not tested |  |
| `TribesApi.huts` | from a mod: `api.tribes().huts(race)` | The bigger huts of a race, in the order they are learnt. | none | not tested |  |
| `TribesApi.look` | from a mod: `api.tribes().look(race)` | The look camps of this race get now. | none | not tested |  |
| `TribesApi.camps` | from a mod: `api.tribes().camps()` | Also empty while the saved camps cannot be read. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `TribesApi.find` | from a mod: `api.tribes().find(camp)` | Returns the camp with this ID, if known. | `CampDriverTest#anotherModStopsAndStartsACamp` | not tested |  |
| `TribesApi.ranks` | from a mod: `api.tribes().ranks(kind)` | Returns the ranks of a kind, lowest first; empty if the kind is not registered. | `CampDriverTest#aModsKindWakesItsCampsAndRanksThemItsOwnWay` | not tested |  |
| `TribesApi.found` | from a mod: `api.tribes().found(kind, world, x, z, answer)` | Asks for a camp on land of any age, with the refusals an admin's own command gets. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `TribesApi.stop` | from a mod: `api.tribes().stop(camp)` | Pauses a running camp; returns false for a village or if the pause cannot be saved. | `CampDriverTest#anotherModStopsAndStartsACamp` | not tested |  |
| `TribesApi.start` | from a mod: `api.tribes().start(camp)` | Starts tending the camp again, or returns a refusal. | `CampDriverTest#anotherModStopsAndStartsACamp` | not tested |  |
| `TribesApi.remove` | from a mod: `api.tribes().remove(camp)` | Its members and store go and what it owes the land is paid; the huts stay as blocks. | `CampDriverTest#aCampWhoseModIsGoneLiesDormantButCanBeRemoved` | not tested |  |
| `TribesApi.rank` | from a mod: `api.tribes().rank(camp, member, rank)` | Setting a chief moves the old one down. | `CampDriverTest#aCampWhoseModIsGoneLiesDormantButCanBeRemoved` | not tested |  |
| `TribesApi.befriend` | from a mod: `api.tribes().befriend(player, camp)` | The player's chosen group befriends a camp, wherever the player is, and 20 berries leave their bag for the camp's store. | `CampDriverTest#theApiBefriendsListsPartsAndUnties` | not tested |  |
| `TribesApi.part` | from a mod: `api.tribes().part(player, camp)` | One of the player's groups parts from the camp. | `CampDriverTest#theApiBefriendsListsPartsAndUnties` | not tested |  |
| `TribesApi.buyWood` | from a mod: `api.tribes().buyWood(player, camp)` | A member of the group that befriended a camp, with the right over creatures, buys 10 of its wood for 10 berries, wherever they are. | none | not tested |  |
| `TribesApi.raid` | from a mod: `api.tribes().raid(player, camp)` | A player at war with the group that befriended a camp takes 10 of its wood, standing in it with none of its warriors within 16 blocks. | none | not tested |  |
| `TribesApi.untie` | from a mod: `api.tribes().untie(camp)` | Ends a camp's tie, whichever group it is to, as an admin's command does. | `CampDriverTest#theApiBefriendsListsPartsAndUnties` | not tested |  |
| `TribesApi.of` | from a mod: `api.tribes().of(group)` | The camps a group has befriended; none once the group is gone. | `CampDriverTest#theApiBefriendsListsPartsAndUnties` | not tested |  |
| `TribesApi.neighbours` | from a mod: `api.tribes().neighbours(player, camp)` | What a camp's card tells a member of the group that befriended it: the nearest 4 camps of its world within 400 blocks. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `TribesApi.onChange` | from a mod: `api.tribes().onChange(listener)` | Told after the change is saved, on a thread of its own. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `TribesApi.rule` | from a mod: `api.tribes().rule(rule)` | Registers a rule that allows or refuses camp actions. | `ApiDocTest#everyExampleBuildsWhatItRegisters` (stub) | not tested |  |
| `UniquesApi.register` | from a mod: `api.uniques().register(unique)` / `api.uniques().register(modId, priority, unique)` | The same, saying which mod registers it. | `UniqueServiceTest#severalHoldItUpToTheLimitAndALowerLimitTakesItFromNobody` | not tested |  |
| `UniquesApi.claim` | from a mod: `api.uniques().claim(player, uniqueId)` | Makes a player a holder. A lowered limit takes the power from nobody; only new claims are refused. | `UniqueServiceTest#onlyOneHoldsItUntilItIsTakenOrLetGoAndARestartForgetsNothing` | not tested |  |
| `UniquesApi.release` | from a mod: `api.uniques().release(uniqueId)` / `api.uniques().release(player, uniqueId)` | Takes a power from one player; the others keep it. | `ServiceCallsTest#choicesUniquesAndLevels` | not tested |  |
| `UniquesApi.holder` | from a mod: `api.uniques().holder(uniqueId)` | Returns who holds the power now; the earliest of them if several do. | `UniqueServiceTest#severalHoldItUpToTheLimitAndALowerLimitTakesItFromNobody` | not tested |  |
| `UniquesApi.holders` | from a mod: `api.uniques().holders(uniqueId)` | Returns everyone who holds the power now, earliest first. | `UniqueServiceTest#severalHoldItUpToTheLimitAndALowerLimitTakesItFromNobody` | not tested |  |
| `UniquesApi.registered` | from a mod: `api.uniques().registered()` | A read-only copy of everything registered. | `ScriptingApiTest#theOptionsPowersPlacesAndFormsAreListed` | not tested |  |
| `WeaponsApi.register` | from a mod: `api.weapons().register(weapon)` / `api.weapons().register(modId, priority, weapon)` | The same, saying which mod registers it. | `MeterAndWeaponTest#theWeaponsTabHidesAWeaponNeverWieldedAndMarksAFinishedOne` | not tested |  |
| `WeaponsApi.evolve` | from a mod: `api.weapons().evolve(player, weaponId)` | Unlocks the next stage of a player's weapon, for good. | `MeterAndWeaponTest#aWeaponGrowsWhileWieldedUnlocksStagesAndIsReleasedWhileItCanBePaidFor` | not tested |  |
| `WeaponsApi.release` | from a mod: `api.weapons().release(player, weaponId)` | Releases a weapon one stage further, into a stage the player has unlocked. | `MeterAndWeaponTest#aWeaponGrowsWhileWieldedUnlocksStagesAndIsReleasedWhileItCanBePaidFor` | not tested |  |
| `WeaponsApi.seal` | from a mod: `api.weapons().seal(player, weaponId)` | Puts a weapon back into its first stage. | `MeterAndWeaponTest#whatAStageGivesAndWhatItSaysLeaveTheWeaponsLock` | not tested |  |
| `WeaponsApi.released` | from a mod: `api.weapons().released(player, weaponId)` | Returns the number of the stage the weapon is released into right now, from 0. | `MeterAndWeaponTest#aWeaponGrowsWhileWieldedUnlocksStagesAndIsReleasedWhileItCanBePaidFor` | not tested |  |
| `WeaponsApi.of` | from a mod: `api.weapons().of(player)` | Returns the experience and unlocked stages of the player's weapons. | `MeterAndWeaponTest#aWeaponGrowsWhileWieldedUnlocksStagesAndIsReleasedWhileItCanBePaidFor` | not tested |  |
| `WeaponsApi.registered` | from a mod: `api.weapons().registered()` | A read-only copy of everything registered. | `ScriptingApiTest#aWeaponGainsExperienceAndTheWeaponsAreListed` | not tested |  |
| `WeaponsApi.grow` | from a mod: `api.weapons().grow(player, weaponId, xp)` | Gives one of a player's weapons experience, as /hx-weapon-xp does. | `ScriptingApiTest#aWeaponGainsExperienceAndTheWeaponsAreListed` | not tested |  |

### Reachability

All 48 feature interfaces are directly reachable from `HelixCoreApi`. The live object in `Main.java:4217–4462` provides all accessors; `spellsLater` and `packsLater` are populated before publication (`Main.java:3624,4508–4509`).

### Methods whose names are missing from `docs/api.md`

102 rows lack a clearly attributable method name. A feature described without naming the method still counts as an omission; a mention of any overload covers its row. Code references below point to the first declaration.

- **AbilitiesApi:** `find` ([AbilitiesApi.java:54](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L54>)), `locked` ([AbilitiesApi.java:126](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L126>)), `lastUsed` ([AbilitiesApi.java:131](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L131>)), `comboProgress` ([AbilitiesApi.java:136](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L136>)), `switchOff` ([AbilitiesApi.java:142](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L142>)), `charging` ([AbilitiesApi.java:149](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L149>)), `mode` ([AbilitiesApi.java:156](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L156>)), `nextMode` ([AbilitiesApi.java:166](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L166>)), `setSlot` ([AbilitiesApi.java:176](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L176>)), `useSlot` ([AbilitiesApi.java:185](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L185>)), `of` ([AbilitiesApi.java:191](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AbilitiesApi.java#L191>)).
- **ActionsApi:** `react` ([ActionsApi.java:37](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ActionsApi.java#L37>)), `cast` ([ActionsApi.java:57](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ActionsApi.java#L57>)).
- **AgingApi:** `yearGain` ([AgingApi.java:108](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AgingApi.java#L108>)).
- **AppearanceApi:** `form` ([AppearanceApi.java:14](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/AppearanceApi.java#L14>)).
- **BondsApi:** `of` ([BondsApi.java:61](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/BondsApi.java#L61>)).
- **ChoicesApi:** `register` ([ChoicesApi.java:27](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ChoicesApi.java#L27>)), `choose` ([ChoicesApi.java:59](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ChoicesApi.java#L59>)), `of` ([ChoicesApi.java:73](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ChoicesApi.java#L73>)).
- **CreaturesApi:** `register` ([CreaturesApi.java:31](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/CreaturesApi.java#L31>)), `level` ([CreaturesApi.java:50](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/CreaturesApi.java#L50>)).
- **EncountersApi:** `installed` ([EncountersApi.java:68](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/EncountersApi.java#L68>)), `running` ([EncountersApi.java:90](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/EncountersApi.java#L90>)), `fighters` ([EncountersApi.java:156](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/EncountersApi.java#L156>)).
- **EnergiesApi:** `available` ([EnergiesApi.java:39](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/EnergiesApi.java#L39>)).
- **FactionsApi:** `invites` ([FactionsApi.java:33](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/FactionsApi.java#L33>)), `of` ([FactionsApi.java:56](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/FactionsApi.java#L56>)), `all` ([FactionsApi.java:61](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/FactionsApi.java#L61>)).
- **FlagsApi:** `all` ([FlagsApi.java:24](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/FlagsApi.java#L24>)).
- **FormsApi:** `current` ([FormsApi.java:58](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/FormsApi.java#L58>)), `remaining` ([FormsApi.java:64](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/FormsApi.java#L64>)).
- **GeneticsApi:** `register` ([GeneticsApi.java:28](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GeneticsApi.java#L28>)), `assign` ([GeneticsApi.java:88](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GeneticsApi.java#L88>)), `assignMixed` ([GeneticsApi.java:117](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GeneticsApi.java#L117>)), `mixing` ([GeneticsApi.java:123](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GeneticsApi.java#L123>)), `reveal` ([GeneticsApi.java:143](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GeneticsApi.java#L143>)), `expression` ([GeneticsApi.java:222](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GeneticsApi.java#L222>)), `species` ([GeneticsApi.java:229](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GeneticsApi.java#L229>)), `visibleGenes` ([GeneticsApi.java:235](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GeneticsApi.java#L235>)).
- **GroupsApi:** `register` ([GroupsApi.java:65](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L65>)), `configure` ([GroupsApi.java:113](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L113>)), `create` ([GroupsApi.java:137](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L137>)), `invite` ([GroupsApi.java:154](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L154>)), `accept` ([GroupsApi.java:161](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L161>)), `request` ([GroupsApi.java:170](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L170>)), `answer` ([GroupsApi.java:179](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L179>)), `unally` ([GroupsApi.java:238](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L238>)), `relations` ([GroupsApi.java:244](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L244>)), `offer` ([GroupsApi.java:263](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L263>)), `offers` ([GroupsApi.java:268](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L268>)), `rival` ([GroupsApi.java:277](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L277>)), `benefits` ([GroupsApi.java:292](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L292>)), `partnersOnline` ([GroupsApi.java:298](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L298>)), `peace` ([GroupsApi.java:324](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L324>)), `waiting` ([GroupsApi.java:346](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L346>)), `harm` ([GroupsApi.java:351](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L351>)), `invitations` ([GroupsApi.java:384](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L384>)), `requests` ([GroupsApi.java:396](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L396>)), `onChange` ([GroupsApi.java:443](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L443>)), `may` ([GroupsApi.java:486](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L486>)), `level` ([GroupsApi.java:492](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/GroupsApi.java#L492>)).
- **HelixCoreApi:** `get` ([HelixCoreApi.java:27](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/HelixCoreApi.java#L27>)).
- **IndividualsApi:** `of` ([IndividualsApi.java:33](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/IndividualsApi.java#L33>)), `field` ([IndividualsApi.java:214](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/IndividualsApi.java#L214>)), `damaged` ([IndividualsApi.java:262](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/IndividualsApi.java#L262>)).
- **ItemsApi:** `accessories` ([ItemsApi.java:69](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ItemsApi.java#L69>)), `waiting` ([ItemsApi.java:76](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ItemsApi.java#L76>)), `equip` ([ItemsApi.java:90](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ItemsApi.java#L90>)), `unequip` ([ItemsApi.java:99](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ItemsApi.java#L99>)).
- **LevelsApi:** `spend` ([LevelsApi.java:117](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/LevelsApi.java#L117>)), `of` ([LevelsApi.java:150](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/LevelsApi.java#L150>)), `rank` ([LevelsApi.java:156](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/LevelsApi.java#L156>)).
- **MemoryApi:** `of` ([MemoryApi.java:21](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/MemoryApi.java#L21>)), `remembered` ([MemoryApi.java:37](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/MemoryApi.java#L37>)).
- **MetersApi:** `register` ([MetersApi.java:19](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/MetersApi.java#L19>)).
- **OffersApi:** `registered` ([OffersApi.java:42](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/OffersApi.java#L42>)), `refuse` ([OffersApi.java:79](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/OffersApi.java#L79>)).
- **PacksApi:** `load` ([PacksApi.java:21](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PacksApi.java#L21>)).
- **PowersApi:** `find` ([PowersApi.java:50](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PowersApi.java#L50>)), `of` ([PowersApi.java:101](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PowersApi.java#L101>)), `suppress` ([PowersApi.java:119](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PowersApi.java#L119>)), `traits` ([PowersApi.java:135](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PowersApi.java#L135>)), `speciesTags` ([PowersApi.java:137](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PowersApi.java#L137>)), `energies` ([PowersApi.java:139](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PowersApi.java#L139>)), `deniedEnergies` ([PowersApi.java:145](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PowersApi.java#L145>)), `looks` ([PowersApi.java:151](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/PowersApi.java#L151>)).
- **ProgressApi:** `buy` ([ProgressApi.java:83](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ProgressApi.java#L83>)), `price` ([ProgressApi.java:94](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ProgressApi.java#L94>)), `skills` ([ProgressApi.java:97](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ProgressApi.java#L97>)).
- **RitesApi:** `register` ([RitesApi.java:17](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/RitesApi.java#L17>)).
- **RivalsApi:** `refused` ([RivalsApi.java:96](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/RivalsApi.java#L96>)).
- **ShopApi:** `register` ([ShopApi.java:26](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ShopApi.java#L26>)), `offers` ([ShopApi.java:44](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/ShopApi.java#L44>)).
- **StandingsApi:** `of` ([StandingsApi.java:59](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/StandingsApi.java#L59>)).
- **SummonsApi:** `register` ([SummonsApi.java:32](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/SummonsApi.java#L32>)), `order` ([SummonsApi.java:83](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/SummonsApi.java#L83>)), `owned` ([SummonsApi.java:89](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/SummonsApi.java#L89>)).
- **TrainingApi:** `register` ([TrainingApi.java:21](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/TrainingApi.java#L21>)).
- **TravelApi:** `register` ([TravelApi.java:20](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/TravelApi.java#L20>)).
- **TribesApi:** `find` ([TribesApi.java:102](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/TribesApi.java#L102>)).
- **UniquesApi:** `register` ([UniquesApi.java:18](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/UniquesApi.java#L18>)).
- **WeaponsApi:** `register` ([WeaponsApi.java:21](<D:/Development/OFA-TECH/HytaleMod/HelixCore-HytaleMod/src/main/java/net/ofatech/helixcore/api/WeaponsApi.java#L21>)).

### Verified guide discrepancies

- `docs/api.md:300–301` says there is no HelixCore tracking call. `TrackingApi.java:7–15` exposes `track`; it is wired in `Main.java:4224–4225` and documented again at `docs/api.md:456–463`.
- `docs/api.md:467` says no API call checks a server right; the same guide lists two downstream exceptions at `docs/api.md:505–506`.
- `docs/api.md:490` describes the fallback as only for pages. `HelixCoreApi.java:259–267` specifies HelixCore HUD and pages.
- `docs/api.md:435` says `gear` lists gear only for a living record. `GearMoves.java:171–179` checks that the record exists and has not ended; dead records can still have gear.

### Code defect confirmed by source

- `src/main/java/net/ofatech/helixcore/application/tracking/Tracker.java:73–95`: a full contract goal ID returns `Goals.Gone` when a different group is selected, even if the caller belongs to the contract’s group. `Goals.java:46–59` limits the candidate list to the selected group but its exact-ID lookup handles other member groups; `track` never reaches that lookup for this case. `TrackerTest.java:239–244` already asserts the difference between the two `Goals` lookups.
