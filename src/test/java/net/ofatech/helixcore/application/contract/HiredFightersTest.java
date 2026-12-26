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
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ContractsApi.Term;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.Contract.Held;
import net.ofatech.helixcore.domain.model.contract.Contract.Owed;
import net.ofatech.helixcore.domain.model.contract.Contract.Part;
import net.ofatech.helixcore.domain.model.contract.Contract.Party;
import net.ofatech.helixcore.domain.model.contract.Contract.Side;
import net.ofatech.helixcore.domain.model.contract.Contract.State;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.SavedGroups;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Ana hires Bo's group to defeat two members of Cy's, and terms that other mods judge. */
class HiredFightersTest {

    private static final PlayerId ANA = player(1);
    private static final PlayerId BO = player(2);
    private static final PlayerId CY = player(3);
    private static final PlayerId DEE = player(4);
    private static final Term ESCORT = new Term("test:escort", "Escort", "Bring them home safely.");

    private final MemoryGroupStore groupStore = new MemoryGroupStore();
    private final MemoryContractStore store = new MemoryContractStore();
    private final List<String> heard = new ArrayList<>();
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
    private String cy;

    private static PlayerId player(long number) {
        return PlayerId.of(new UUID(0, number));
    }

    @BeforeEach
    void start() {
        groups = groups();
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        cy = groups.create(CY, "clan", "Cy Clan").value().id();
        groups.invite(CY, cy, DEE);
        assertThat(groups.accept(DEE, cy).isSuccess()).isTrue();
        contracts = contracts();
    }

    private GroupService groups() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        GroupService service =
                new GroupService(TestTables.fresh(), groupStore, powers, (center, others, radius) -> Set.of(), clock);
        service.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, Map.of()));
        List.of(ANA, BO, CY, DEE).forEach(service::load);
        return service;
    }

    private ContractService contracts() {
        ContractService service =
                new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> duelling);
        service.rules(new ContractRules() {
            @Override
            public int offerDays() {
                return 7;
            }

            @Override
            public int openAtOnce() {
                return 10;
            }

            @Override
            public boolean items() {
                return true;
            }
        });
        service.onChange(change -> heard.add(change.step().name()));
        return service;
    }

    private void after(Duration time) {
        now = now.plus(time);
    }

    private static Contract.Offer hire(String target, int goal) {
        return new Contract.Offer(
                Contract.HIRED_FIGHTERS,
                Side.PAYER,
                List.of(new Owed(Side.PAYER, Part.PAYMENT, "Gold", 10)),
                target,
                goal,
                7);
    }

    /** Signed and paid, as the save has it after both did their part. */
    private Contract signed(Contract.Offer offer, Held... held) {
        long at = now.getEpochSecond();
        Contract contract = new Contract(
                "contract-" + store.saved.contracts().size(),
                offer,
                Map.of(
                        Side.PAYER, new Party(ana, "Ana Clan", ANA.value(), true),
                        Side.DOER, new Party(bo, "Bo Clan", BO.value(), true)),
                State.SIGNED,
                at,
                at,
                List.of(held),
                0,
                Map.of(),
                Set.of(),
                List.of(new Contract.Entry(at, "signed")));
        store.saved = store.saved.with(contract);
        contracts = contracts();
        return contract;
    }

    private Contract hired() {
        return signed(hire(cy, 2), new Held(1, Side.PAYER, Part.PAYMENT, new Stored("Gold", "{}"), 10));
    }

    private Contract escort() {
        return signed(new Contract.Offer(ESCORT.id(), Side.PAYER, List.of(), "", 0, 7));
    }

    private Contract latest(Contract contract) {
        return contracts.find(contract.id()).orElseThrow();
    }

    private int waitingFor(String groupId) {
        return store.saved.listOf(SavedContracts.ofGroup(groupId)).size();
    }

    private static String code(Result<?> result) {
        return result.isSuccess() ? "" : result.error().code();
    }

    @Test
    void theLastDefeatFulfilsItAndPaysTheFighters() {
        Contract contract = hired();

        contracts.killed(BO, CY);
        assertThat(latest(contract).progress()).isEqualTo(1);
        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);
        assertThat(store.saved.find(contract.id()).orElseThrow().progress())
                .as("it is saved")
                .isEqualTo(1);

        contracts.killed(BO, DEE);
        assertThat(latest(contract).progress()).isEqualTo(2);
        assertThat(latest(contract).state()).isEqualTo(State.FULFILLED);
        assertThat(waitingFor(bo)).isEqualTo(1);
        assertThat(heard).containsExactly("PROGRESS", "ENDED");
    }

    @Test
    void aVictimCountsOnlyForTheirMainGroup() {
        Contract contract = hired();
        String other = groups.create(DEE, "clan", "Dee Clan").value().id();
        assertThat(groups.mainByAdmin(DEE, other).isSuccess()).isTrue();

        contracts.killed(BO, DEE);

        assertThat(latest(contract).progress()).isZero();
    }

    @Test
    void theSameVictimCountsAgainAfterADay() {
        Contract contract = hired();
        contracts.killed(BO, CY);

        after(Duration.ofDays(1).minusSeconds(1));
        contracts = contracts();
        contracts.killed(BO, CY);
        assertThat(latest(contract).progress()).as("also after a restart").isEqualTo(1);

        after(Duration.ofSeconds(1));
        contracts.killed(BO, CY);
        assertThat(latest(contract).state()).isEqualTo(State.FULFILLED);
    }

    @Test
    void onlyTheFightersAgainstTheTargetCount() {
        Contract contract = hired();
        contracts.killed(ANA, CY);
        contracts.killed(BO, ANA);
        contracts.killed(CY, BO);
        assertThat(latest(contract).progress()).isZero();
    }

    @Test
    void aMemberWithAnotherMainGroupDoesNotCount() {
        Contract contract = hired();
        String other = groups.create(DEE, "clan", "Dee Clan").value().id();
        assertThat(groups.main(DEE, other).isSuccess()).isTrue();

        contracts.killed(BO, DEE);
        assertThat(latest(contract).progress()).isZero();
    }

    @Test
    void aDuelDoesNotCount() {
        Contract contract = hired();
        duelling = true;
        contracts.killed(BO, CY);
        assertThat(latest(contract).progress()).isZero();
    }

    @Test
    void itCountsWhoeverStartedTheFight() {
        Contract contract = hired();
        contracts.struck(CY, BO);
        contracts.killed(BO, CY);
        assertThat(latest(contract).progress()).isEqualTo(1);
    }

    @Test
    void theEndDateBreaksItAndThePayerGetsThePaymentBack() {
        Contract contract = hired();
        contracts.killed(BO, CY);

        after(Duration.ofDays(7));
        contracts.killed(BO, DEE);
        assertThat(latest(contract).progress()).as("too late").isEqualTo(1);

        contracts.tick();
        assertThat(latest(contract).state()).isEqualTo(State.BROKEN);
        assertThat(waitingFor(ana)).isEqualTo(1);
    }

    @Test
    void aTargetThatIsGoneCancelsIt() {
        Contract contract = hired();
        assertThat(groups.disband(CY, cy).isSuccess()).isTrue();

        contracts.tick();
        assertThat(latest(contract).state()).isEqualTo(State.CANCELLED);
        assertThat(waitingFor(ana)).isEqualTo(1);
    }

    @Test
    void aGoneGroupInAnotherModsTermIsUpToThatMod() {
        hired();
        Contract other = signed(new Contract.Offer(ESCORT.id(), Side.PAYER, List.of(), cy, 0, 7));
        contracts.register("test", 0, ESCORT);
        groups.disband(CY, cy);

        contracts.tick();
        assertThat(latest(other).state()).isEqualTo(State.SIGNED);
    }

    @Test
    void aDamagedTargetLeavesItAsItIs() {
        Contract contract = hired();
        groupStore.saved = new SavedGroups(
                groupStore.saved.groups().stream()
                        .filter(group -> !group.id().equals(cy))
                        .toList(),
                List.of());
        groupStore.unread.add(cy);
        groups = groups();
        contracts = contracts();

        after(Duration.ofDays(8));
        contracts.tick();
        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);
    }

    @Test
    void nobodyIsHiredAgainstAGroupThatIsNotThere() {
        assertThat(code(contracts.offer(ANA, ana, bo, hire("nobody", 1)))).isEqualTo("Group.NotFound");
        assertThat(contracts.offer(ANA, ana, bo, hire(cy, 1)).isSuccess()).isTrue();
    }

    @Test
    void oneDefeatCanCountForOneContractAndBreakAnother() {
        Contract contract = hired();
        String id = contracts
                .offer(BO, bo, cy, new Contract.Offer(Contract.NON_AGGRESSION, Side.PAYER, List.of(), "", 0, 7))
                .value()
                .id();
        contracts.sign(BO, bo, id);
        assertThat(contracts.sign(CY, cy, id).value().state()).isEqualTo(State.SIGNED);

        contracts.killed(BO, CY);
        assertThat(latest(contract).progress()).isEqualTo(1);
        assertThat(contracts.find(id).orElseThrow().state()).isEqualTo(State.BROKEN);
    }

    @Test
    void aModAddsATermAndTakesItAway() {
        Contract.Offer offer = new Contract.Offer("Test:Escort", Side.PAYER, List.of(), "", 0, 7);
        assertThat(code(contracts.offer(ANA, ana, bo, offer))).isEqualTo("Contract.UnknownTerm");
        assertThat(contracts.terms())
                .extracting(Term::id)
                .containsExactly(Contract.DELIVERY, Contract.HIRED_FIGHTERS, Contract.NON_AGGRESSION);

        Subscription escort = contracts.register("test", 0, ESCORT);
        assertThat(contracts.terms()).contains(ESCORT);
        assertThat(contracts.offer(ANA, ana, bo, offer).isSuccess()).isTrue();

        escort.close();
        assertThat(contracts.terms()).doesNotContain(ESCORT);
    }

    @Test
    void aBuiltInTermInOtherLettersKeepsItsRules() {
        Contract.Offer offer = new Contract.Offer("HelixCore:Non-Aggression", Side.PAYER, List.of(), "", 0, 7);
        assertThat(offer.term()).isEqualTo(Contract.NON_AGGRESSION);
    }

    @Test
    void theModSaysHowItsTermEnds() {
        Contract done = escort();
        contracts.register("test", 0, ESCORT);
        assertThat(contracts.fulfilled("test", done.id()).value().state()).isEqualTo(State.FULFILLED);
        assertThat(code(contracts.fulfilled("test", done.id()))).isEqualTo("Contract.WrongState");

        Contract failed = escort();
        contracts.register("test", 0, ESCORT);
        assertThat(code(contracts.broken("test", failed.id(), cy))).isEqualTo("Contract.NotYours");
        Contract ended = contracts.broken("test", failed.id(), ana).value();
        assertThat(ended.state()).isEqualTo(State.BROKEN);
        assertThat(ended.history().getLast().text()).startsWith("Ana Clan broke it");
    }

    @Test
    void aModCannotEndATermAnotherModRegistered() {
        Contract contract = escort();
        contracts.register("test", 0, ESCORT);

        assertThat(code(contracts.fulfilled("other", contract.id()))).isEqualTo("Contract.NotYourTerm");
        assertThat(code(contracts.broken("other", contract.id(), ana))).isEqualTo("Contract.NotYourTerm");
        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);

        contracts.register("other", 1, ESCORT);
        assertThat(code(contracts.fulfilled("test", contract.id()))).isEqualTo("Contract.NotYourTerm");
        assertThat(contracts.fulfilled("other", contract.id()).isSuccess()).isTrue();
    }

    @Test
    void aKillThatWaitedForASaveCountsOnce() {
        Contract contract = hired();
        store.refuses = true;
        contracts.killed(BO, CY);
        store.refuses = false;

        contracts.tick();
        contracts.tick();

        assertThat(latest(contract).progress()).isEqualTo(1);
        assertThat(heard).containsOnlyOnce("PROGRESS");
    }

    @Test
    void aModCannotJudgeWhatIsNotItsOwn() {
        Contract built = hired();
        assertThat(code(contracts.fulfilled("test", built.id()))).isEqualTo("Contract.BuiltIn");
        assertThat(code(contracts.broken("test", built.id(), bo))).isEqualTo("Contract.BuiltIn");
        assertThat(code(contracts.fulfilled("test", "none"))).isEqualTo("Contract.NotFound");
        Contract unknown = escort();
        assertThat(code(contracts.fulfilled("test", unknown.id()))).isEqualTo("Contract.UnknownTerm");
        assertThat(latest(built).state()).isEqualTo(State.SIGNED);
    }

    @Test
    void anUnfinishedTermBreaksAtTheEndDateButIsCancelledWithoutItsMod() {
        Contract contract = escort();
        after(Duration.ofDays(7));

        ContractService without = contracts();
        without.tick();
        assertThat(without.find(contract.id()).orElseThrow().state()).isEqualTo(State.CANCELLED);

        store.saved = store.saved.with(contract);
        ContractService with = contracts();
        with.register("test", 0, ESCORT);
        with.tick();
        assertThat(with.find(contract.id()).orElseThrow().state()).isEqualTo(State.BROKEN);
    }

    private Contract peace() {
        return signed(new Contract.Offer(Contract.NON_AGGRESSION, Side.PAYER, List.of(), "", 0, 7));
    }

    @Test
    void aKillThatCannotBeSavedIsCountedLaterWithItsOwnTime() {
        Contract contract = peace();
        long at = now.getEpochSecond();
        store.refuses = true;
        contracts.killed(BO, ANA);
        store.refuses = false;
        after(Duration.ofDays(1));

        contracts.tick();

        assertThat(latest(contract).state()).isEqualTo(State.BROKEN);
        assertThat(latest(contract).history().getLast().at()).isEqualTo(at);
    }

    @Test
    void aContractDoesNotEndAsKeptWhileAKillFromBeforeItsEndWaits() {
        Contract contract = peace();
        store.refuses = true;
        contracts.killed(BO, ANA);
        after(Duration.ofDays(8));
        store.refuses = false;
        // The kill's write fails once more, and the write that would end the contract would work.
        store.failing = 1;
        contracts.tick();
        assertThat(latest(contract).state()).isEqualTo(State.SIGNED);

        contracts.tick();

        assertThat(latest(contract).history().getLast().text()).startsWith("Bo Clan broke it by killing");
    }

    @Test
    void aWaitingKillCountsOnce() {
        Contract contract = hired();
        store.refuses = true;
        contracts.killed(BO, CY);
        store.refuses = false;

        contracts.tick();
        contracts.tick();

        assertThat(latest(contract).progress()).isEqualTo(1);
    }

    @Test
    void anAdminCancelDoesNotWipeAWaitingKill() {
        Contract contract = peace();
        store.refuses = true;
        contracts.killed(BO, ANA);
        store.refuses = false;

        assertThat(code(contracts.cancelByAdmin(contract.id()))).isEqualTo("Contract.WrongState");

        assertThat(latest(contract).history().getLast().text()).startsWith("Bo Clan broke it by killing");
    }

    @Test
    void bothCancellingDoesNotWipeAWaitingKill() {
        Contract contract = peace();
        contracts.cancel(ANA, ana, contract.id());
        store.refuses = true;
        contracts.killed(BO, ANA);
        store.refuses = false;

        contracts.cancel(BO, bo, contract.id());

        assertThat(latest(contract).history().getLast().text()).startsWith("Bo Clan broke it by killing");
    }

    @Test
    void theThreadThatReportsAKillDoesNotWrite() {
        Contract contract = hired();
        List<Runnable> tasks = new ArrayList<>();
        contracts.countsOn(tasks::add);
        int before = store.saves;

        contracts.killed(BO, CY);

        assertThat(store.saves).isEqualTo(before);
        tasks.forEach(Runnable::run);
        assertThat(latest(contract).progress()).isEqualTo(1);
    }

    @Test
    void aKillDoesNotCountForAContractSignedAfterIt() {
        Contract contract = hired();
        after(Duration.ofSeconds(-1));

        contracts.killed(BO, CY);

        assertThat(latest(contract).progress()).isZero();
    }
}
