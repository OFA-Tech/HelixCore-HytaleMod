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
}
