package net.ofatech.helixcore.application.contract;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.group.DiplomacyCommands;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.MemoryGroupStore;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.ItemMover;

/**
 * Three clans with an owner each, Ana, Bo and Cy, and Dee as a plain member of Ana's. Only owners may sign contracts.
 * For what players see of them.
 */
public final class ContractWorld {

    public static final PlayerId ANA = player(1);
    public static final PlayerId BO = player(2);
    public static final PlayerId CY = player(3);
    public static final PlayerId DEE = player(4);

    private final class Hands implements ItemMover {

        @Override
        public CompletableFuture<Result<Stack>> inHand(PlayerId player, int most) {
            Stack hand = hands.get(player);
            return CompletableFuture.completedFuture(
                    hand == null
                            ? Result.failure(Error.validation("Contract.NothingHeld", "You hold nothing."))
                            : Result.success(new Stack(hand.item(), Math.min(hand.count(), most), false)));
        }

        @Override
        public CompletableFuture<Boolean> take(PlayerId player, Stack exactly, long number) {
            return answer;
        }

        @Override
        public CompletableFuture<Boolean> give(PlayerId player, Stored item, long number) {
            boolean fits = room > 0;
            room--;
            return CompletableFuture.completedFuture(fits);
        }

        @Override
        public CompletableFuture<Boolean> save(PlayerId player) {
            playerSaves++;
            return saving;
        }

        @Override
        public CompletableFuture<Optional<Long>> lastNumber(PlayerId player) {
            return CompletableFuture.completedFuture(Optional.of(fileNumber));
        }
    }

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
    private final Map<PlayerId, ItemMover.Stack> hands = new HashMap<>();

    /** Set to hold back what a hand-in answers. */
    public CompletableFuture<Boolean> answer = CompletableFuture.completedFuture(true);
    /** Set to hold back what saving a player again answers. */
    public CompletableFuture<Boolean> saving = CompletableFuture.completedFuture(true);

    public int playerSaves;
    /** How many stacks still fit in a bag. */
    public int room = 100;

    private long fileNumber;

    public final MemoryContractStore store = new MemoryContractStore();
    /** What players were told later, such as "2: Handed in". */
    public final List<String> said = new ArrayList<>();
    /** The toasts, written the same way. */
    public final List<String> toasts = new ArrayList<>();

    public final MemoryGroupStore groupStore = new MemoryGroupStore();
    public final GroupService groups;
    public final ContractService contracts;
    public final ContractWords words;
    public final ContractCommands commands;
    public final DiplomacyCommands diplomacy;
    public final ContractNews news;
    public final ItemTransfers transfers;
    public final List<String> problems = new java.util.ArrayList<>();
    public final ContractAdmin admin;
    /** What went to the server log. */
    public final List<String> logged = new ArrayList<>();

    public final String ana;
    public final String bo;
    public final String cy;

    public ContractWorld() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(TestTables.fresh(), groupStore, powers, (center, others, radius) -> Set.of(), clock);
        groups.register(
                new Group.Type("clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, Map.of()));
        List.of(ANA, BO, CY, DEE).forEach(groups::load);
        ana = groups.create(ANA, "clan", "Ana Clan").value().id();
        bo = groups.create(BO, "clan", "Bo Clan").value().id();
        cy = groups.create(CY, "clan", "Cy Clan").value().id();
        groups.invite(ANA, ana, DEE);
        groups.accept(DEE, ana);
        contracts = new ContractService(TestTables.fresh(), store, groups, clock, (one, other) -> false);
        groups.warBar(contracts::warBarred);
        groups.joinBar(contracts::joinBarred);
        contracts.rules(new ContractRules() {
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
        transfers = new ItemTransfers(contracts, new Hands(), Runnable::run, (message, cause) -> problems.add(message));
        contracts.movesWith(transfers);
        words = new ContractWords(contracts, groups);
        diplomacy = new DiplomacyCommands(groups, player -> true, clock);
        diplomacy.warCost(words::brokenByWar);
        commands = new ContractCommands(
                contracts,
                groups,
                diplomacy,
                words,
                Set.of("Gold", "Iron", "Gem")::contains,
                (player, text) -> said.add(number(player) + ": " + text),
                clock);
        news = new ContractNews(
                contracts, groups, words, (player, title, text) -> toasts.add(number(player) + ": " + text));
        contracts.onChange(news::changed);
        admin = new ContractAdmin(contracts, words, id -> "player " + id.getLeastSignificantBits(), logged::add, clock);
    }

    private static PlayerId player(long number) {
        return PlayerId.of(new UUID(0, number));
    }

    private static long number(PlayerId player) {
        return player.value().getLeastSignificantBits();
    }

    public void after(Duration time) {
        now = now.plus(time);
        contracts.tick();
    }

    public void holds(PlayerId player, String itemId, int count) {
        hands.put(player, new ItemMover.Stack(new Stored(itemId, "{}"), count, false));
    }

    public String peace(String deposit, String theirs) {
        return commands.peace(ANA, BO, "Bo", "7", deposit, theirs, "");
    }

    /** The newest contract. */
    public Contract latest() {
        return contracts.all().getFirst();
    }

    /** Non-aggression between Ana's and Bo's, signed by both. */
    public Contract signedPeace() {
        peace("", "");
        String id = latest().id();
        contracts.sign(ANA, ana, id);
        return contracts.sign(BO, bo, id).value();
    }

    /** Ana's group offers a delivery, and she holds the 10 Gold for it; it is number 1 in her list. */
    public void offerDelivery() {
        commands.delivery(ANA, BO, "Bo", "Iron:64", "Gold:10", "7", "", "");
        commands.list(ANA);
        holds(ANA, "Gold", 10);
    }

    /** Ana's 10 Gold for a delivery left her bag, the save failed and she left. */
    public void unknownPayment() {
        offerDelivery();
        answer = CompletableFuture.failedFuture(new IllegalStateException("disk full"));
        commands.handIn(ANA, "1");
        transfers.left(ANA);
    }

    /** Ana comes back, with that number of a last move in her file. */
    public void joinsWithNumber(long number) {
        fileNumber = number;
        transfers.joined(ANA);
    }

    public int waitingFor(String groupId) {
        return store.saved.listOf(SavedContracts.ofGroup(groupId)).size();
    }

    /** Time goes by and no tick happens. */
    public void pass(Duration time) {
        now = now.plus(time);
    }

    public Instant time() {
        return now;
    }
}
