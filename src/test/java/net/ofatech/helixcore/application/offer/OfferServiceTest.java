package net.ofatech.helixcore.application.offer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.offer.Offer;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonStateStore;
import net.ofatech.helixcore.infrastructure.persistence.TestSaves;
import org.junit.jupiter.api.Test;

class OfferServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.randomUUID());
    private static final List<Action> LOOT = List.of(new Action.Xp(5));

    private final TestSaves saves = new TestSaves();
    private final List<String> signals = new ArrayList<>();
    private final List<List<Action>> ran = new ArrayList<>();
    private final Set<PlayerId> dead = new HashSet<>();
    private final List<String> off = new ArrayList<>();
    private final java.util.Map<PlayerId, PlayerAbilities> granted = new java.util.HashMap<>();
    private boolean full;
    private boolean leaveOutA;
    private Runnable duringActions = () -> {};
    private Runnable duringGrant = () -> {};
    private Runnable duringSave = () -> {};
    private Runnable duringSignal = () -> {};
    private net.ofatech.controlcore.domain.event.Subscription registeredA;
    private final AbilityService abilities = abilities();
    private OfferService offers = service();

    private AbilityService abilities() {
        AbilityService service = new AbilityService(
                TestTables.fresh(),
                new AbilityStore() {
                    @Override
                    public PlayerAbilities load(PlayerId player) {
                        return granted.getOrDefault(player, PlayerAbilities.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, PlayerAbilities now) {
                        duringGrant.run();
                        granted.put(player, now);
                    }
                },
                new Energy() {
                    @Override
                    public double available(PlayerId player, String energyId) {
                        return 0;
                    }

                    @Override
                    public boolean spend(PlayerId player, String energyId, double amount) {
                        return false;
                    }
                },
                Clock.systemUTC());
        service.turnedOff(() -> off, names -> Result.success());
        registeredA = service.register("demo", 0, plain("demo:a"));
        service.register("demo", 0, plain("demo:b"));
        service.register("demo", 0, plain("demo:c"));
        return service;
    }

    private static Ability plain(String id) {
        return new Ability(id, Activation.PRESS) {
            @Override
            public String category() {
                return id;
            }
        };
    }

    private OfferService service() {
        JsonStateStore<Offer.State> disk =
                new JsonStateStore<>(saves.players(), "offers", Offer.State.class, Offer.State.EMPTY);
        StateStore<Offer.State> store = new StateStore<>() {
            @Override
            public Offer.State load(PlayerId player) {
                return disk.load(player);
            }

            @Override
            public void save(PlayerId player, Offer.State state) {
                trySave(player, state);
            }

            @Override
            public boolean trySave(PlayerId player, Offer.State state) {
                boolean kept = !full && disk.trySave(player, state);
                duringSave.run();
                return kept;
            }
        };
        OfferService service = new OfferService(
                TestTables.fresh(),
                store,
                abilities,
                (player, actions) -> {
                    ran.add(actions);
                    duringActions.run();
                },
                (player, signal) -> {
                    signals.add(signal);
                    duringSignal.run();
                },
                dead::contains,
                () -> 120,
                new Random(1));
        service.register(
                "demo", 0, offer("demo:powers", 2, 0, ability("demo:a"), ability("demo:b"), ability("demo:c")));
        service.register("demo", 0, offer("demo:loot", 1, 30, new Offer.Option("xp", Text.of("XP"), null, LOOT)));
        service.register("demo", 0, offer("demo:one", 1, 60, ability("demo:a")));
        service.register(
                "demo", 0, offer("demo:both", 1, 60, new Offer.Option("both", Text.of("Both"), "demo:a", LOOT)));
        if (leaveOutA) {
            registeredA.close();
        }
        service.joined(ANA);
        return service;
    }

    private static Offer offer(String id, int count, int seconds, Offer.Option... options) {
        return new Offer(id, Text.of(id), count, seconds, List.of(options));
    }

    private static Offer.Option ability(String id) {
        return new Offer.Option(id, Text.of(id), id, List.of());
    }

    private Offer.State give(String offerId) {
        return offers.give(ANA, offerId).value();
    }

    private static String code(Result<?> result) {
        return result.isSuccess() ? "" : result.error().code();
    }

    private List<String> owned() {
        return List.of("demo:a", "demo:b", "demo:c").stream()
                .filter(id -> abilities.owns(ANA, id))
                .toList();
    }

    @Test
    void leavingJoiningAndRestartingShowTheSameOptions() {
        Offer.State first = give("demo:powers");
        assertThat(first.options()).hasSize(2).doesNotHaveDuplicates();

        offers.left(ANA);
        offers.joined(ANA);
        assertThat(offers.current(ANA)).contains(first);

        offers = service();
        assertThat(offers.current(ANA)).contains(first);
    }

    @Test
    void aPickGivesThatOneAbilityAndClosesTheOffer() {
        Offer.State open = give("demo:powers");

        assertThat(offers.pick(ANA, open.number(), 2).isSuccess()).isTrue();

        assertThat(owned()).containsExactly(open.options().get(1));
        assertThat(signals).containsExactly("offer:demo:powers");
        assertThat(offers.current(ANA)).isEmpty();
    }

    @Test
    void twoPicksAtOnceGiveOneReward() {
        Offer.State open = give("demo:loot");
        List<String> second = new ArrayList<>();
        duringActions = () -> {
            duringActions = () -> {};
            second.add(code(offers.pick(ANA, open.number(), 1)));
        };

        offers.pick(ANA, open.number(), 1);

        assertThat(second).containsExactly("Offer.Gone");
        assertThat(ran).containsExactly(LOOT);
    }

    @Test
    void aSecondPickWhileTheAbilityIsBeingGrantedDoesNothing() {
        Offer.State open = give("demo:powers");
        List<String> second = new ArrayList<>();
        List<String> onDisk = new ArrayList<>();
        duringGrant = () -> {
            duringGrant = () -> {};
            onDisk.add(new JsonStateStore<>(saves.players(), "offers", Offer.State.class, Offer.State.EMPTY)
                    .load(ANA)
                    .picked());
            second.add(code(offers.pick(ANA, open.number(), 2)));
        };

        offers.pick(ANA, open.number(), 1);

        assertThat(onDisk).containsExactly(open.options().get(0));
        assertThat(second).containsExactly("Offer.Gone");
        assertThat(owned()).containsExactly(open.options().get(0));
    }

    @Test
    void anEarlierOfferButtonDoesNothing() {
        Offer.State old = give("demo:powers");
        offers.refuse(ANA, old.number());
        offers = service();
        Offer.State next = give("demo:powers");

        assertThat(next.number()).isNotEqualTo(old.number());
        assertThat(code(offers.pick(ANA, old.number(), 1))).isEqualTo("Offer.Gone");
        assertThat(code(offers.refuse(ANA, old.number()))).isEqualTo("Offer.Gone");
        assertThat(owned()).isEmpty();
        assertThat(offers.current(ANA)).contains(next);
    }

    @Test
    void refusingGivesNothingAndCloses() {
        Offer.State open = give("demo:loot");

        assertThat(offers.refuse(ANA, open.number()).isSuccess()).isTrue();

        assertThat(offers.current(ANA)).isEmpty();
        assertThat(ran).isEmpty();
        assertThat(signals).containsExactly("offer-refused:demo:loot");
    }

    @Test
    void aRunOutOfTimeIsHeardOnce() {
        give("demo:loot");

        seconds(29);
        assertThat(signals).isEmpty();
        seconds(5);

        assertThat(signals).containsExactly("offer-timeout:demo:loot");
    }

    @Test
    void aRefusalThatCannotBeSavedIsNotHeard() {
        Offer.State open = give("demo:loot");
        full = true;

        assertThat(code(offers.refuse(ANA, open.number()))).isEqualTo("Offer.NotSaved");

        assertThat(signals).isEmpty();
    }

    // A listener may hand out the next one from a thread of its own: nothing may be held while it is told.
    @Test
    void theNextOfferCanBeGivenWhileARefusalOrATimeoutIsHeard() {
        List<String> given = new ArrayList<>();
        duringSignal = () -> given.add(giveFromAnotherThread());

        offers.refuse(ANA, give("demo:loot").number());
        duringSignal = () -> {};
        offers.refuse(ANA, offers.current(ANA).orElseThrow().number());
        give("demo:loot");
        duringSignal = () -> given.add(giveFromAnotherThread());
        seconds(30);

        assertThat(given).containsExactly("", "");
    }

    // "blocked" rather than a thrown timeout, so that a held lock fails the assertion.
    private String giveFromAnotherThread() {
        try {
            return java.util.concurrent.CompletableFuture.supplyAsync(() -> code(offers.give(ANA, "demo:loot")))
                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            return "blocked";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aModTakesItsOfferOutAgain() {
        var added = offers.register("demo", 0, offer("demo:mine", 1, 0, ability("demo:b")));
        assertThat(offers.registered()).extracting(Offer::id).contains("demo:mine");

        added.close();

        assertThat(offers.registered()).extracting(Offer::id).doesNotContain("demo:mine");
        assertThat(code(offers.give(ANA, "demo:mine"))).isEqualTo("Offer.Unknown");
    }

    @Test
    void theTimeLimitClosesItAndStopsWhileThePlayerIsAway() {
        Offer.State open = give("demo:loot");
        assertThat(open.secondsLeft()).isEqualTo(30);
        seconds(12);
        offers.left(ANA);
        seconds(100);
        offers = service();
        assertThat(offers.current(ANA)).isPresent();
        assertThat(offers.current(ANA).orElseThrow().secondsLeft()).isEqualTo(18);

        seconds(17);
        assertThat(offers.current(ANA)).isPresent();
        seconds(1);
        assertThat(offers.current(ANA)).isEmpty();
        assertThat(code(offers.pick(ANA, open.number(), 1))).isEqualTo("Offer.Gone");
        offers = service();
        assertThat(offers.current(ANA)).isEmpty();
        assertThat(ran).isEmpty();
    }

    @Test
    void anOfferWithNoTimeOfItsOwnTakesTheSetting() {
        assertThat(give("demo:powers").secondsLeft()).isEqualTo(120);
    }

    @Test
    void anOptionThatIsOwnedOffOrGoneIsRefusedAndTheOfferStaysOpen() {
        Offer.State open = give("demo:powers");
        String first = open.options().get(0);

        off.add(first);
        assertThat(code(offers.pick(ANA, open.number(), 1))).isEqualTo("Offer.OptionGone");
        off.clear();
        abilities.grant(ANA, first);
        assertThat(code(offers.pick(ANA, open.number(), 1))).isEqualTo("Offer.OptionGone");
        assertThat(code(offers.pick(ANA, open.number(), 3))).isEqualTo("Offer.OptionGone");
        assertThat(code(offers.pick(ANA, open.number(), 0))).isEqualTo("Offer.OptionGone");

        assertThat(offers.current(ANA)).contains(open);
        assertThat(signals).isEmpty();
    }

    @Test
    void fewerPossibleOptionsAreAllShownAndNoneMakesNoOffer() {
        abilities.grant(ANA, "demo:a");
        off.add("demo:b");
        assertThat(give("demo:powers").options()).containsExactly("demo:c");
        offers.refuse(ANA, offers.current(ANA).orElseThrow().number());

        off.add("demo:c");
        assertThat(code(offers.give(ANA, "demo:powers"))).isEqualTo("Offer.NothingToOffer");
        assertThat(offers.current(ANA)).isEmpty();
        assertThat(code(offers.give(ANA, "demo:none"))).isEqualTo("Offer.Unknown");
    }

    @Test
    void aSecondOfferIsRefusedWhileOneIsOpen() {
        Offer.State open = give("demo:powers");

        assertThat(code(offers.give(ANA, "demo:loot"))).isEqualTo("Offer.Busy");
        assertThat(offers.current(ANA)).contains(open);
    }

    @Test
    void anOfferWithActionsIsClosedOnDiskBeforeTheyRun() {
        Offer.State open = give("demo:loot");
        List<Boolean> stillOpen = new ArrayList<>();
        duringActions = () -> stillOpen.add(service().current(ANA).isPresent());

        offers.pick(ANA, open.number(), 1);

        assertThat(stillOpen).containsExactly(false);
    }

    @Test
    void aCrashBetweenGrantAndCloseGivesThePickedAbilityAndNoOther() {
        Offer.State open = give("demo:powers");
        // The pick is saved, then the server dies before the ability is kept.
        new JsonStateStore<>(saves.players(), "offers", Offer.State.class, Offer.State.EMPTY)
                .save(ANA, open.picking(open.options().get(1)));

        offers = service();

        assertThat(owned()).containsExactly(open.options().get(1));
        assertThat(offers.current(ANA)).isEmpty();
    }

    @Test
    void nothingIsGivenWhenThePickCannotBeSaved() {
        Offer.State loot = give("demo:loot");
        full = true;
        assertThat(code(offers.pick(ANA, loot.number(), 1))).isEqualTo("Offer.NotSaved");
        assertThat(code(offers.refuse(ANA, loot.number()))).isEqualTo("Offer.NotSaved");
        assertThat(ran).isEmpty();
        assertThat(offers.current(ANA)).contains(loot);
    }

    @Test
    void anOfferThatCannotBeSavedIsNotMade() {
        full = true;
        assertThat(code(offers.give(ANA, "demo:powers"))).isEqualTo("Offer.NotSaved");
        assertThat(offers.current(ANA)).isEmpty();
    }

    @Test
    void aDeadPlayersPickWaits() {
        Offer.State open = give("demo:loot");
        dead.add(ANA);

        assertThat(code(offers.pick(ANA, open.number(), 1))).isEqualTo("Offer.Dead");
        assertThat(ran).isEmpty();

        dead.clear();
        assertThat(offers.pick(ANA, open.number(), 1).isSuccess()).isTrue();
    }

    @Test
    void whenEveryOptionBecomesImpossibleItCanStillBeRefusedOrTimeOut() {
        Offer.State open = give("demo:powers");
        off.addAll(open.options());

        assertThat(code(offers.pick(ANA, open.number(), 1))).isEqualTo("Offer.OptionGone");
        assertThat(code(offers.pick(ANA, open.number(), 2))).isEqualTo("Offer.OptionGone");
        assertThat(offers.refuse(ANA, open.number()).isSuccess()).isTrue();

        off.clear();
        Offer.State next = give("demo:powers");
        off.addAll(next.options());
        seconds(120);
        assertThat(offers.current(ANA)).isEmpty();
    }

    @Test
    void aRefusedGrantLeavesAnAbilityOnlyOfferOpen() {
        aRefusedGrantLeavesTheOfferOpen("demo:one");
    }

    @Test
    void aRefusedGrantLeavesAnOfferWithActionsOpenAndRunsNone() {
        aRefusedGrantLeavesTheOfferOpen("demo:both");
    }

    private void aRefusedGrantLeavesTheOfferOpen(String offerId) {
        Offer.State open = give(offerId);
        seconds(5);
        Offer.State before = offers.current(ANA).orElseThrow();
        // The ability's mod goes away between the check and the grant.
        duringSave = () -> {
            duringSave = () -> {};
            registeredA.close();
        };

        assertThat(code(offers.pick(ANA, open.number(), 1))).isEqualTo("Ability.Unknown");

        assertThat(offers.current(ANA)).contains(before);
        assertThat(service().current(ANA)).contains(before);
        assertThat(ran).isEmpty();
        assertThat(signals).isEmpty();
        registeredA = abilities.register("demo", 0, plain("demo:a"));
        assertThat(offers.pick(ANA, open.number(), 1).isSuccess()).isTrue();
        assertThat(owned()).containsExactly("demo:a");

        abilities.revoke(ANA, "demo:a");
        Offer.State next = give(offerId);
        duringSave = () -> {
            duringSave = () -> {};
            registeredA.close();
        };
        offers.pick(ANA, next.number(), 1);
        assertThat(offers.refuse(ANA, next.number()).isSuccess()).isTrue();
        assertThat(offers.current(ANA)).isEmpty();
    }

    @Test
    void aGrantedPickIsClosedEvenIfTheCloseCannotBeSaved() {
        Offer.State open = give("demo:one");
        duringGrant = () -> full = true;

        assertThat(offers.pick(ANA, open.number(), 1).isSuccess()).isTrue();

        assertThat(offers.current(ANA)).isEmpty();
        full = false;
        duringGrant = () -> {};
        assertThat(offers.give(ANA, "demo:loot").isSuccess()).isTrue();
    }

    @Test
    void aPickFinishedAtJoinIsClosedEvenIfThatCannotBeSaved() {
        Offer.State open = give("demo:one");
        new JsonStateStore<>(saves.players(), "offers", Offer.State.class, Offer.State.EMPTY)
                .save(ANA, open.picking("demo:a"));
        duringGrant = () -> full = true;

        offers = service();

        assertThat(owned()).containsExactly("demo:a");
        assertThat(offers.current(ANA)).isEmpty();
    }

    @Test
    void aPickThatCannotBeFinishedAtJoinStaysOpenEvenIfThatCannotBeSaved() {
        Offer.State open = give("demo:one");
        new JsonStateStore<>(saves.players(), "offers", Offer.State.class, Offer.State.EMPTY)
                .save(ANA, open.picking("demo:a"));
        full = true;

        leaveOutA = true;
        offers = service();

        assertThat(offers.current(ANA)).contains(open);
        full = false;
        assertThat(offers.refuse(ANA, open.number()).isSuccess()).isTrue();
    }

    private void seconds(int count) {
        for (int second = 0; second < count; second++) {
            offers.tick();
        }
    }
}
