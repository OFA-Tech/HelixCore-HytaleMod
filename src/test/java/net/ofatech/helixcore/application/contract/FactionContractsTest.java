package net.ofatech.helixcore.application.contract;

import static net.ofatech.helixcore.application.contract.ContractWorld.ANA;
import static net.ofatech.helixcore.application.contract.ContractWorld.BO;
import static net.ofatech.helixcore.application.contract.ContractWorld.CY;
import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.helixcore.api.FactionsApi;
import net.ofatech.helixcore.domain.model.contract.Contract;
import org.junit.jupiter.api.Test;

/** What factions may not do because of contracts between groups. */
class FactionContractsTest {

    private final ContractWorld world = new ContractWorld();
    private final FactionsApi factions = world.groups.factions();

    private void pact(String other, net.ofatech.controlcore.domain.model.PlayerId owner) {
        factions.invite(ANA, world.ana, other, "Pact").value();
        factions.accept(owner, other, world.ana).value();
    }

    private Contract.Offer hired(String target) {
        return new Contract.Offer(
                Contract.HIRED_FIGHTERS,
                Contract.Side.PAYER,
                java.util.List.of(new Contract.Owed(Contract.Side.PAYER, Contract.Part.PAYMENT, "Gold", 10)),
                target,
                3,
                7);
    }

    @Test
    void aFactionCannotDeclareOverAMembersNonAggression() {
        pact(world.cy, CY);
        // Cy's group, not the leading one, keeps the peace with Bo's.
        world.contracts
                .offer(
                        CY,
                        world.cy,
                        world.bo,
                        new Contract.Offer(Contract.NON_AGGRESSION, Contract.Side.PAYER, java.util.List.of(), "", 0, 7))
                .value();
        world.contracts.sign(CY, world.cy, world.latest().id()).value();
        world.contracts.sign(BO, world.bo, world.latest().id()).value();

        assertThat(world.groups.war(ANA, world.ana, world.bo).error().code()).isEqualTo("Faction.NonAggression");
        assertThat(world.groups.wars()).isEmpty();
    }

    @Test
    void theLeadersOwnNonAggressionBreaksWhenTheFactionDeclares() {
        world.signedPeace();
        pact(world.cy, CY);

        world.groups.war(ANA, world.ana, world.bo).value();
        world.contracts.tick();

        assertThat(world.latest().state()).isNotEqualTo(Contract.State.SIGNED);
        assertThat(world.latest().history().getLast().text()).contains("declaring war");
    }

    @Test
    void aGroupCannotJoinWhenBothSidesOfHiredFightersWouldBeInIt() {
        world.contracts.offer(ANA, world.ana, world.bo, hired(world.cy)).value();

        factions.invite(ANA, world.ana, world.bo, "Pact").value();
        assertThat(factions.accept(BO, world.bo, world.ana).error().code()).isEqualTo("Faction.HiredFighters");
    }

    @Test
    void neitherCanTheHirerAndTheTarget() {
        world.contracts.offer(ANA, world.ana, world.bo, hired(world.cy)).value();

        factions.invite(ANA, world.ana, world.cy, "Pact").value();
        assertThat(factions.accept(CY, world.cy, world.ana).error().code()).isEqualTo("Faction.HiredFighters");
    }

    @Test
    void hiredFightersCannotBeOfferedInsideAFaction() {
        pact(world.bo, BO);

        assertThat(world.contracts
                        .offer(ANA, world.ana, world.bo, hired(world.cy))
                        .error()
                        .code())
                .isEqualTo("Contract.SameFaction");
    }

    private static final net.ofatech.controlcore.domain.model.PlayerId EVE =
            net.ofatech.controlcore.domain.model.PlayerId.of(new java.util.UUID(0, 5));

    private String eves() {
        world.groups.load(EVE);
        return world.groups.create(EVE, "clan", "Eve Clan").value().id();
    }

    private void peace(
            net.ofatech.controlcore.domain.model.PlayerId one,
            String ones,
            net.ofatech.controlcore.domain.model.PlayerId other,
            String others) {
        Contract.Offer offer =
                new Contract.Offer(Contract.NON_AGGRESSION, Contract.Side.PAYER, java.util.List.of(), "", 0, 7);
        world.contracts.offer(one, ones, others, offer).value();
        world.contracts.sign(one, ones, world.latest().id()).value();
        world.contracts.sign(other, others, world.latest().id()).value();
    }

    @Test
    void contractsThatCannotBeReadStopJoining() {
        factions.invite(ANA, world.ana, world.bo, "Pact").value();
        world.store.unread = true;

        assertThat(factions.accept(BO, world.bo, world.ana).error().code()).isEqualTo("Faction.ContractsUnread");
    }

    @Test
    void contractsThatCannotBeReadStopAFactionsWarButNotALoneGroups() {
        String eve = eves();
        pact(world.bo, BO);
        world.store.unread = true;

        assertThat(world.groups.war(ANA, world.ana, world.cy).error().code()).isEqualTo("Faction.ContractsUnread");
        assertThat(world.groups.war(CY, world.cy, eve).isSuccess()).isTrue();
    }

    @Test
    void theAdminIsToldADamagedEntryMayBeAMissingDeal() {
        world.store.damaged = 1;

        assertThat(world.admin.damaged(net.ofatech.controlcore.domain.model.PlayerId.of(java.util.UUID.randomUUID())))
                .contains("faction");
    }

    @Test
    void aGroupWhoseFactionCannotBeReadGetsNoContract() {
        world.groupStore.heldBack.add(world.bo);

        assertThat(world.contracts
                        .offer(ANA, world.ana, world.bo, hired(world.cy))
                        .error()
                        .code())
                .isEqualTo("Faction.Damaged");
        assertThat(world.contracts
                        .offer(BO, world.bo, world.ana, hired(world.cy))
                        .error()
                        .code())
                .isEqualTo("Faction.Damaged");
        assertThat(world.contracts
                        .offer(ANA, world.ana, world.cy, hired(world.bo))
                        .error()
                        .code())
                .isEqualTo("Faction.Damaged");
    }

    @Test
    void anOfferMadeBeforeTheFactionBrokeCannotBeSigned() {
        world.peace("", "");
        world.groupStore.heldBack.add(world.bo);

        assertThat(world.contracts
                        .sign(BO, world.bo, world.latest().id())
                        .error()
                        .code())
                .isEqualTo("Faction.Damaged");
    }

    @Test
    void theRulesContractsSetCannotBeReplaced() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> world.groups.warBar((one, other) -> java.util.Optional.empty()))
                .isInstanceOf(IllegalStateException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> world.groups.joinBar(parts -> java.util.Optional.empty()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aWarIsRefusedOverTheDealOfATargetsMemberThatDoesNotLead() {
        String eve = eves();
        factions.invite(ANA, world.ana, world.cy, "Pact").value();
        factions.accept(CY, world.cy, world.ana).value();
        factions.invite(BO, world.bo, eve, "Coven").value();
        factions.accept(EVE, eve, world.bo).value();
        peace(CY, world.cy, EVE, eve);

        assertThat(world.groups.war(ANA, world.ana, world.bo).error().code()).isEqualTo("Faction.NonAggression");
    }

    @Test
    void theLeadingGroupPaysWhenTheFactionBreaksItsOwnDeal() {
        world.signedPeace();
        pact(world.cy, CY);

        world.groups.war(ANA, world.ana, world.bo).value();
        world.contracts.tick();

        assertThat(world.latest().history().getLast().text()).startsWith("Ana Clan broke it by declaring war");
    }

    @Test
    void aThirdGroupCannotJoinOverAContractWithAMemberThatDoesNotLead() {
        String eve = eves();
        pact(world.bo, BO);
        world.contracts.offer(BO, world.bo, eve, hired(world.cy)).value();
        factions.invite(ANA, world.ana, eve, "").value();

        assertThat(factions.accept(EVE, eve, world.ana).error().code()).isEqualTo("Faction.HiredFighters");
    }

    @Test
    void aSignedContractForHiredFightersKeepsItsSidesApartToo() {
        world.contracts.offer(ANA, world.ana, world.bo, hired(world.cy)).value();
        world.holds(ANA, "Gold", 10);
        world.contracts.handIn(ANA, world.ana, world.latest().id()).join().value();
        world.contracts.sign(ANA, world.ana, world.latest().id()).value();
        world.contracts.sign(BO, world.bo, world.latest().id()).value();
        assertThat(world.latest().state()).isEqualTo(Contract.State.SIGNED);
        factions.invite(ANA, world.ana, world.bo, "Pact").value();

        assertThat(factions.accept(BO, world.bo, world.ana).error().code()).isEqualTo("Faction.HiredFighters");
    }

    @Test
    void theFightersAndTheirTargetCannotComeTogether() {
        world.contracts.offer(ANA, world.ana, world.bo, hired(world.cy)).value();
        factions.invite(BO, world.bo, world.cy, "Pact").value();

        assertThat(factions.accept(CY, world.cy, world.bo).error().code()).isEqualTo("Faction.HiredFighters");
    }

    @Test
    void theFirstPressOfAWarNamesADealWithAnyGroupOfTheOtherFaction() {
        String id = world.contracts
                .offer(
                        ContractWorld.ANA,
                        world.ana,
                        world.cy,
                        new Contract.Offer(Contract.NON_AGGRESSION, Contract.Side.PAYER, java.util.List.of(), "", 0, 7))
                .value()
                .id();
        world.contracts.sign(ContractWorld.ANA, world.ana, id).value();
        world.contracts.sign(ContractWorld.CY, world.cy, id).value();
        world.groups
                .factions()
                .invite(ContractWorld.BO, world.bo, world.cy, "Horde")
                .value();
        world.groups.factions().accept(ContractWorld.CY, world.cy, world.bo).value();

        assertThat(world.diplomacy.war(ContractWorld.ANA, ContractWorld.BO, "Bo", ""))
                .contains("non-aggression contract with Cy Clan", "again");
    }

    @Test
    void aDamagedDealStopsOnlyTheFactionWarOrJoinThatCouldBreakIt() {
        pact(world.bo, ContractWorld.BO);
        world.store.damagedDeal = java.util.Set.of(world.bo, world.cy);

        assertThat(world.groups.war(ANA, world.ana, world.cy).error().code()).isEqualTo("Faction.ContractsUnread");
        world.store.damagedDeal = java.util.Set.of(world.bo, "elsewhere");
        assertThat(world.groups.war(ANA, world.ana, world.cy).isSuccess()).isTrue();
    }

    @Test
    void aDamagedDealStopsJoiningTheGroupsItNames() {
        world.store.damagedDeal = java.util.Set.of(world.ana, world.bo);
        factions.invite(ANA, world.ana, world.bo, "Pact").value();

        assertThat(factions.accept(ContractWorld.BO, world.bo, world.ana)
                        .error()
                        .code())
                .isEqualTo("Faction.ContractsUnread");
    }
}
