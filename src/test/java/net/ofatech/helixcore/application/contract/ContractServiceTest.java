package net.ofatech.helixcore.application.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.duel.DuelService;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Non-aggression, and what every contract shares. */
class ContractServiceTest {

    private static final PlayerId ANA = player(1);
    private static final PlayerId BO = player(2);
    private static final PlayerId CY = player(3);
    private static final PlayerId DEE = player(4);

    private final MemoryGroupStore groupStore = new MemoryGroupStore();
    private final MemoryContractStore store = new MemoryContractStore();
    private final List<String> heard = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();
    private Instant now = Instant.parse("2026-12-24T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };
    private boolean duelling;
    private GroupService groups;
    private ContractService contracts;
    private String ana;
    private String bo;

    private static PlayerId player(long number) {
        return PlayerId.of(new UUID(0, number));
    }

    @BeforeEach
    void start() {
        groups = groups();
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        contracts = contracts();
    }

    private GroupService groups() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService service =
                new GroupService(TestTables.fresh(), groupStore, powers, (center, others, radius) -> Set.of(), clock);
        service.register(new Group.Type(
                "clan",
                "Clan",
                0,
                List.of("member", "chief"),
                false,
                true,
                0,
                3,
                true,
                Map.of(Group.Permission.CONTRACTS, "chief")));
        List.of(ANA, BO, CY, DEE).forEach(service::load);
        return service;
    }

    private ContractService contracts() {
        ContractService service =
                new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> duelling);
        service.announce(Runnable::run, (message, cause) -> problems.add(message));
        service.onChange(change -> heard.add(change.step().name()));
        return service;
    }

    private void restart() {
        groups = groups();
        contracts = contracts();
    }

    private void after(Duration time) {
        now = now.plus(time);
    }

    private static Contract.Offer peace(int days) {
        return new Contract.Offer(Contract.NON_AGGRESSION, Side.PAYER, List.of(), "", 0, days);
    }

    private Contract offered() {
        return contracts.offer(ANA, ana, bo, peace(7)).value();
    }

    private Contract signed() {
        String id = offered().id();
        contracts.sign(ANA, ana, id);
        return contracts.sign(BO, bo, id).value();
    }

    private Contract latest(Contract contract) {
        return contracts.find(contract.id()).orElseThrow();
    }

    private void join(PlayerId owner, String groupId, PlayerId member) {
        groups.invite(owner, groupId, member);
        assertThat(groups.accept(member, groupId).isSuccess()).isTrue();
    }

    private void brokenBy(Contract contract, String breaker) {
        assertThat(latest(contract).state()).isEqualTo(State.BROKEN);
        assertThat(latest(contract).history().getLast().text()).startsWith(breaker + " broke it");
    }

    @Test
    void itCountsOnlyOnceBothHaveSigned() {
        Contract offer = offered();
        assertThat(offer.state()).isEqualTo(State.OFFERED);

        assertThat(contracts.sign(ANA, ana, offer.id()).value().state()).isEqualTo(State.OFFERED);
        Contract signed = contracts.sign(BO, bo, offer.id()).value();

        assertThat(signed.state()).isEqualTo(State.SIGNED);
        assertThat(signed.endsAt()).isEqualTo(now.plus(Duration.ofDays(7)).getEpochSecond());
        assertThat(heard).containsExactly("OFFERED", "CHANGED", "SIGNED");
        assertThat(contracts.of(bo)).containsExactly(signed);
    }

    private void pact(String owner) {
        groups.factions().invite(ANA, ana, bo, owner);
        assertThat(groups.factions().accept(BO, bo, ana).isSuccess()).isTrue();
    }

    @Test
    void groupsThatComeToShareASideKeepTheirContract() {
        Contract contract = signed();
        pact("Pact");
        String dee = groups.create(DEE, "clan", "Dee Clan").value().id();
        assertThat(groups.war(ANA, ana, dee).isSuccess()).isTrue();

        contracts.tick();

        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);
        assertThat(problems).isEmpty();
    }

    @Test
    void aWarOfTheSideCountsForEveryGroupOnIt() {
        String dee = groups.create(DEE, "clan", "Dee Clan").value().id();
        pact("Pact");
        assertThat(groups.war(ANA, ana, dee).isSuccess()).isTrue();

        assertThat(contracts.offer(BO, bo, dee, peace(7)).error().code()).isEqualTo("Contract.AtWar");
    }

    @Test
    void theWarWarningCountsContractsWithAnyGroupOfTheEnemysSide() {
        String dee = groups.create(DEE, "clan", "Dee Clan").value().id();
        String id = contracts.offer(DEE, dee, bo, peace(7)).value().id();
        contracts.sign(DEE, dee, id);
        contracts.sign(BO, bo, id);
        pact("Pact");

        assertThat(new ContractWords(contracts, groups).brokenByWar(PlayerId.of(java.util.UUID.randomUUID()), dee, ana))
                .contains("Bo Clan");
    }

    @Test
    void onlyWhoMaySignActsForAGroup() {
        join(BO, bo, CY);
        Contract offer = offered();

        assertThat(contracts.sign(CY, bo, offer.id()).error().code()).isEqualTo("Group.NoPermission");
        assertThat(contracts.sign(DEE, bo, offer.id()).error().code()).isEqualTo("Group.NotOwner");
        assertThat(contracts.offer(CY, bo, ana, peace(7)).error().code()).isEqualTo("Group.NoPermission");
    }

    @Test
    void aGroupActsOnlyOnItsOwnContracts() {
        String cy = groups.create(CY, "clan", "Cy Clan").value().id();

        assertThat(contracts.sign(CY, cy, offered().id()).error().code()).isEqualTo("Contract.NotYours");
        assertThat(contracts.sign(CY, cy, "none").error().code()).isEqualTo("Contract.NotFound");
    }

    @Test
    void whatMakesNoSenseIsRefused() {
        assertThat(contracts.offer(ANA, ana, ana, peace(7)).error().code()).isEqualTo("Contract.BadOffer");
        assertThat(contracts.offer(ANA, ana, "none", peace(7)).error().code()).isEqualTo("Group.NotFound");
        Contract.Offer race = new Contract.Offer("example:race", Side.PAYER, List.of(), "", 0, 7);
        assertThat(contracts.offer(ANA, ana, bo, race).error().code()).isEqualTo("Contract.UnknownTerm");
        assertThat(contracts.all()).isEmpty();
    }

    @Test
    void itemsAreRefusedWhileTheyAreOff() {
        Contract.Offer deposit = new Contract.Offer(
                Contract.NON_AGGRESSION,
                Side.PAYER,
                List.of(new Contract.Owed(Side.PAYER, Contract.Part.DEPOSIT, "Gold", 1)),
                "",
                0,
                7);

        assertThat(contracts.offer(ANA, ana, bo, deposit).error().code()).isEqualTo("Contract.ItemsOff");
    }

    @Test
    void anOfferExpiresAfterSevenDaysAndNotASecondEarlier() {
        Contract offer = offered();

        after(Duration.ofDays(7).minusSeconds(1));
        contracts.tick();
        assertThat(latest(offer).state()).isEqualTo(State.OFFERED);

        after(Duration.ofSeconds(1));
        contracts.tick();
        assertThat(latest(offer).state()).isEqualTo(State.EXPIRED);
        assertThat(contracts.sign(BO, bo, offer.id()).error().code()).isEqualTo("Contract.WrongState");
    }

    @Test
    void theEndDateFulfilsIt() {
        Contract contract = signed();

        after(Duration.ofDays(7).minusSeconds(1));
        contracts.tick();
        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);

        after(Duration.ofSeconds(1));
        contracts.tick();
        assertThat(latest(contract).state()).isEqualTo(State.FULFILLED);
        assertThat(heard).endsWith("ENDED");
    }

    @Test
    void theEleventhOpenContractIsRefusedButOffersReceivedDoNotCount() {
        for (int count = 0; count < 7; count++) {
            signed();
        }
        for (int count = 0; count < 3; count++) {
            assertThat(contracts.offer(ANA, ana, bo, peace(7)).isSuccess()).isTrue();
        }

        assertThat(contracts.offer(ANA, ana, bo, peace(7)).error().code()).isEqualTo("Contract.TooMany");
        assertThat(contracts.offer(BO, bo, ana, peace(7)).isSuccess()).isTrue();
    }

    @Test
    void eitherSideCanWithdrawBeforeBothSigned() {
        Contract first = offered();
        Contract second = offered();

        assertThat(contracts.withdraw(ANA, ana, first.id()).value().state()).isEqualTo(State.CANCELLED);
        assertThat(contracts.withdraw(BO, bo, second.id()).value().state()).isEqualTo(State.CANCELLED);
        assertThat(contracts.withdraw(BO, bo, signed().id()).error().code()).isEqualTo("Contract.WrongState");
    }

    @Test
    void aSignedOneIsCancelledOnlyByBoth() {
        Contract contract = signed();

        assertThat(contracts.cancel(ANA, ana, contract.id()).value().state()).isEqualTo(State.SIGNED);
        assertThat(contracts.cancel(ANA, ana, contract.id()).value().state()).isEqualTo(State.SIGNED);
        assertThat(contracts.cancel(BO, bo, contract.id()).value().state()).isEqualTo(State.CANCELLED);
    }

    @Test
    void anAdminCancelsAnyThatIsOpen() {
        Contract contract = signed();

        assertThat(contracts.cancelByAdmin(contract.id()).value().state()).isEqualTo(State.CANCELLED);
        assertThat(contracts.cancelByAdmin(contract.id()).error().code()).isEqualTo("Contract.WrongState");
    }

    @Test
    void aKillBreaksItForTheSideOfTheKiller() {
        Contract contract = signed();

        contracts.struck(BO, ANA);
        contracts.killed(BO, ANA);

        brokenBy(contract, "Bo Clan");
    }

    // Ana and Bo stand for the owners of the creatures that struck: the game passes whoever answers.
    @Test
    void aCreaturesHitAndKillReachTheDuelAndTheContractAsItsOwners() {
        DuelService duels = new DuelService((player, signal) -> {}, (player, body) -> {}, clock);
        CreatureDeeds deeds = new CreatureDeeds(contracts, duels);
        duels.challenge(ANA, BO);
        duels.accept(BO);

        assertThat(deeds.struck(BO.value(), ANA.value(), 50, 15)).isEqualTo(14);
        // That blow is no excuse later.
        after(Duration.ofMinutes(5));

        Contract contract = signed();
        deeds.struck(ANA.value(), BO.value(), 5, 20);
        deeds.killed(BO.value(), ANA.value());

        brokenBy(contract, "Bo Clan");
    }

    @Test
    void aCreatureOfNobodyAndAnOwnersOwnAreNoDeed() {
        CreatureDeeds deeds = new CreatureDeeds(contracts, new DuelService((p, s) -> {}, (p, b) -> {}, clock));
        Contract contract = signed();

        assertThat(deeds.struck(ANA.value(), null, 5, 20)).isEqualTo(5);
        assertThat(deeds.struck(ANA.value(), ANA.value(), 5, 20)).isEqualTo(5);
        deeds.killed(null, ANA.value());
        deeds.killed(ANA.value(), ANA.value());

        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);
    }

    @Test
    void aCreaturesFirstHitMakesItsOwnerTheOneWhoStarted() {
        CreatureDeeds deeds = new CreatureDeeds(contracts, new DuelService((p, s) -> {}, (p, b) -> {}, clock));
        Contract contract = signed();

        deeds.struck(BO.value(), ANA.value(), 5, 20);
        deeds.killed(BO.value(), ANA.value());

        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);
    }

    @Test
    void aHitThatDoesNoDamageStartsNothingButTheDuelStillHearsIt() {
        DuelService duels = new DuelService((p, s) -> {}, (p, b) -> {}, clock);
        CreatureDeeds deeds = new CreatureDeeds(contracts, duels);
        duels.challenge(ANA, BO);
        duels.accept(BO);
        // At one health the duel ends on any hit it hears of, and leaves what health there is.
        assertThat(deeds.struck(BO.value(), ANA.value(), 0, 1)).isZero();
        assertThat(duels.onHit(BO, ANA, 50, 15)).isEqualTo(50);
        after(Duration.ofMinutes(5));
        Contract contract = signed();

        deeds.struck(BO.value(), ANA.value(), 0, 20);
        deeds.struck(ANA.value(), BO.value(), 5, 20);
        deeds.killed(BO.value(), ANA.value());

        brokenBy(contract, "Bo Clan");
    }

    @Test
    void defendingYourselfBreaksNothing() {
        Contract contract = signed();

        contracts.struck(ANA, BO);
        after(Duration.ofSeconds(29));
        contracts.struck(BO, ANA);
        contracts.killed(BO, ANA);

        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);
    }

    @Test
    void anOldFightIsNoExcuse() {
        Contract contract = signed();

        contracts.struck(ANA, BO);
        after(Duration.ofSeconds(31));
        contracts.struck(BO, ANA);
        contracts.killed(BO, ANA);

        brokenBy(contract, "Bo Clan");
    }

    @Test
    void aDuelBreaksNothing() {
        Contract contract = signed();
        duelling = true;

        contracts.struck(BO, ANA);
        contracts.killed(BO, ANA);

        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);
    }

    @Test
    void onlyMembersWithItAsTheirMainGroupBreakIt() {
        groups.create(CY, "clan", "Cy Clan");
        join(BO, bo, CY);
        Contract contract = signed();

        contracts.struck(CY, ANA);
        contracts.killed(CY, ANA);

        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);
    }

    @Test
    void aKillBeforeBothSignedBreaksNothing() {
        Contract offer = offered();

        contracts.struck(BO, ANA);
        contracts.killed(BO, ANA);

        assertThat(latest(offer).state()).isEqualTo(State.OFFERED);
    }

    @Test
    void declaringWarBreaksItForWhoDeclares() {
        Contract contract = signed();

        assertThat(groups.war(BO, bo, ana).isSuccess()).isTrue();
        contracts.tick();

        brokenBy(contract, "Bo Clan");
    }

    @Test
    void groupsAtWarCannotAgreeOnIt() {
        Contract offer = offered();
        contracts.sign(ANA, ana, offer.id());
        groups.war(BO, bo, ana);

        assertThat(contracts.sign(BO, bo, offer.id()).error().code()).isEqualTo("Contract.AtWar");
        assertThat(contracts.offer(ANA, ana, bo, peace(7)).error().code()).isEqualTo("Contract.AtWar");
    }

    @Test
    void disbandingBreaksItAndCancelsAnOffer() {
        Contract contract = signed();
        Contract offer = offered();

        groups.disband(BO, bo);
        contracts.tick();

        brokenBy(contract, "Bo Clan");
        assertThat(latest(offer).state()).isEqualTo(State.CANCELLED);
    }

    @Test
    void aDamagedGroupLeavesItAsItIs() {
        Contract contract = signed();
        groupStore.saved = new SavedGroups(
                groupStore.saved.groups().stream()
                        .filter(group -> !group.id().equals(bo))
                        .toList(),
                List.of());
        groupStore.unread.add(bo);
        restart();

        after(Duration.ofDays(30));
        contracts.tick();

        assertThat(latest(contract)).isEqualTo(contract);
    }

    @Test
    void theLastKnownOwnerIsKept() {
        join(BO, bo, CY);
        Contract contract = signed();

        assertThat(groups.transfer(BO, bo, CY).isSuccess()).isTrue();
        contracts.tick();

        assertThat(latest(contract).parties().get(Side.DOER).owner()).isEqualTo(CY.value());
        // Not news for anyone.
        assertThat(heard).endsWith("SIGNED");
    }

    @Test
    void whatCannotBeSavedDoesNotHappen() {
        Contract contract = signed();
        List<Contract> before = contracts.all();
        store.refuses = true;

        assertThat(contracts.offer(ANA, ana, bo, peace(7)).error().code()).isEqualTo("Contract.NotSaved");
        assertThat(contracts.cancelByAdmin(contract.id()).error().code()).isEqualTo("Contract.NotSaved");
        assertThat(contracts.all()).isEqualTo(before);
        assertThat(contracts.kept()).isFalse();

        after(Duration.ofDays(8));
        contracts.tick();
        assertThat(contracts.all()).isEqualTo(before);

        store.refuses = false;
        contracts.tick();
        assertThat(latest(contract).state()).isEqualTo(State.FULFILLED);
    }

    @Test
    void itSurvivesARestart() {
        Contract contract = signed();

        restart();

        assertThat(contracts.all()).containsExactly(contract);
    }

    @Test
    void anEndedOneIsForgottenAfterNinetyDays() {
        Contract contract = signed();
        contracts.cancelByAdmin(contract.id());

        after(Duration.ofDays(90));
        contracts.tick();
        assertThat(contracts.all()).hasSize(1);

        after(Duration.ofSeconds(1));
        contracts.tick();
        assertThat(contracts.all()).isEmpty();
    }

    /** A contract that breaks whatever pays it out, as a hand-edited file could hold. */
    private Contract broken(Contract contract) {
        Contract bad = new Contract(
                contract.id(),
                contract.offer(),
                contract.parties(),
                contract.state(),
                contract.offeredAt(),
                contract.signedAt(),
                List.of(new Contract.Held(1, null, null, null, 1)),
                contract.progress(),
                contract.counted(),
                contract.cancelAgreed(),
                contract.history());
        store.saved = store.saved.with(bad);
        restart();
        return bad;
    }

    @Test
    void oneContractThatThrowsDoesNotStopTheOthers() {
        Contract bad = broken(signed());
        Contract good = signed();

        after(Duration.ofDays(8));
        contracts.tick();
        contracts.tick();

        assertThat(latest(good).state()).isEqualTo(State.FULFILLED);
        assertThat(latest(bad)).isEqualTo(bad);
        assertThat(problems).singleElement().asString().contains(bad.id());
    }

    @Test
    void anEndedContractWithNoHistoryDoesNotStopTheTick() {
        Contract empty = signed();
        contracts.cancelByAdmin(empty.id());
        Contract ended = latest(empty);
        store.saved = store.saved.with(new Contract(
                ended.id(),
                ended.offer(),
                ended.parties(),
                ended.state(),
                ended.offeredAt(),
                ended.signedAt(),
                ended.held(),
                ended.progress(),
                ended.counted(),
                ended.cancelAgreed(),
                List.of()));
        restart();
        Contract good = signed();

        after(Duration.ofDays(8));
        contracts.tick();

        assertThat(latest(good).state()).isEqualTo(State.FULFILLED);
    }

    @Test
    void aKillStillCountsForTheHealthyContractsAndDoesNotStayInTheWay() {
        Contract bad = broken(signed());
        Contract good = signed();

        contracts.struck(BO, ANA);
        contracts.killed(BO, ANA);

        brokenBy(good, "Bo Clan");
        after(Duration.ofDays(8));
        Contract later = signed();
        after(Duration.ofDays(8));
        contracts.tick();
        assertThat(latest(later).state()).isEqualTo(State.FULFILLED);
        assertThat(problems).allMatch(line -> line.contains(bad.id()));
    }

    @Test
    void aKillThatNoSignedContractCaresAboutStartsNothing() {
        List<Runnable> tasks = new ArrayList<>();
        contracts.countsOn(tasks::add);
        offered();

        contracts.killed(BO, ANA);

        assertThat(tasks).isEmpty();
    }

    @Test
    void oneTaskCountsAllTheKillsThatWait() {
        Contract contract = signed();
        List<Runnable> tasks = new ArrayList<>();
        contracts.countsOn(tasks::add);
        contracts.struck(BO, ANA);

        contracts.killed(BO, ANA);
        contracts.killed(BO, ANA);

        assertThat(tasks).hasSize(1);
        tasks.removeFirst().run();
        brokenBy(contract, "Bo Clan");
    }

    @Test
    void theNextKillStartsATaskAgain() {
        signed();
        List<Runnable> tasks = new ArrayList<>();
        contracts.countsOn(tasks::add);
        signed();
        contracts.killed(BO, ANA);
        tasks.removeFirst().run();
        signed();

        contracts.killed(BO, ANA);

        assertThat(tasks).hasSize(1);
    }

    @Test
    void theKillsThatWaitHaveALimitThatIsSaidOnce() {
        signed();
        store.refuses = true;

        for (int i = 0; i < 10_002; i++) {
            contracts.killed(BO, ANA);
        }

        assertThat(problems).singleElement().asString().contains("10000");
    }

    @Test
    void aKillIsReportedWithoutWaitingForTheContracts() throws InterruptedException {
        signed();
        contracts.countsOn(task -> {});
        Thread game = new Thread(() -> contracts.killed(BO, ANA));

        synchronized (contracts) {
            game.start();
            game.join(2_000);
        }

        assertThat(game.isAlive()).isFalse();
    }

    @Test
    void aBrokenListenerDoesNotStopTheNext() {
        List<Contract> second = new ArrayList<>();
        contracts.onChange(change -> {
            throw new NoClassDefFoundError("gone");
        });
        contracts.onChange(change -> second.add(change.contract()));

        Result<Contract> offer = contracts.offer(ANA, ana, bo, peace(7));

        assertThat(second).containsExactly(offer.value());
        assertThat(problems).hasSize(1);
    }
}
