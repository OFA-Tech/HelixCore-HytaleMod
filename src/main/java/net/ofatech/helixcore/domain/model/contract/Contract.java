package net.ofatech.helixcore.domain.model.contract;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;

/**
 * An agreement between two groups that the server judges by itself. Every time is a second since 1970.
 *
 * @param parties the two groups
 * @param offeredAt when it was offered
 * @param signedAt when both had signed; zero before that
 * @param held the items it holds
 * @param progress how many members of the target the hired fighters have defeated
 * @param counted when each victim last counted for the hired fighters
 * @param cancelAgreed the sides that want to cancel it
 * @param history what happened to it, the oldest first
 */
public record Contract(
        String id,
        Offer offer,
        Map<Side, Party> parties,
        State state,
        long offeredAt,
        long signedAt,
        List<Held> held,
        int progress,
        Map<UUID, Long> counted,
        Set<Side> cancelAgreed,
        List<Entry> history) {

    public static final String NON_AGGRESSION = "helixcore:non-aggression";
    public static final String DELIVERY = "helixcore:delivery";
    public static final String HIRED_FIGHTERS = "helixcore:hired-fighters";

    /** The longest a contract can run, in days. */
    public static final int MAX_DAYS = 90;

    private static final long DAY = 86_400;

    /** The two sides. A non-aggression contract has no payer; there they are only one group and the other. */
    public enum Side {
        PAYER,
        DOER;

        public Side other() {
            return this == PAYER ? DOER : PAYER;
        }
    }

    public enum State {
        OFFERED,
        SIGNED,
        FULFILLED,
        BROKEN,
        CANCELLED,
        EXPIRED
    }

    /** What an item is handed in as. */
    public enum Part {
        PAYMENT,
        DEPOSIT,
        GOODS
    }

    public enum Ending {
        FULFILLED,
        PAYER_BROKE,
        DOER_BROKE,
        CANCELLED,
        EXPIRED,
        PAYER_GONE,
        DOER_GONE
    }

    /**
     * One of the two groups.
     *
     * @param name its name when last seen, for when it is gone
     * @param owner its owner when last seen, who gets its items when it is gone
     */
    public record Party(String groupId, String name, UUID owner, boolean signed) {

        public Party {
            Guard.notBlank(groupId, "groupId");
            Guard.notBlank(name, "name");
            Guard.notNull(owner, "owner");
        }
    }

    /** Items one side has to hand in. */
    public record Owed(Side side, Part part, String itemId, int count) {

        public Owed {
            Guard.notNull(side, "side");
            Guard.notNull(part, "part");
            Guard.notBlank(itemId, "itemId");
            check(count >= 1, "At least one " + itemId + " has to be owed");
            check(part != Part.PAYMENT || side == Side.PAYER, "Only the payer owes a payment");
            check(part != Part.GOODS || side == Side.DOER, "Only the supplier owes goods");
        }
    }

    /**
     * What one group proposes to the other.
     *
     * @param term the id of what is agreed, kept in lower case
     * @param targetGroupId the group the hired fighters fight; blank for any other term
     * @param goal how many of its members they have to defeat; zero for any other term
     * @param days how long it runs once both have signed
     */
    public record Offer(String term, Side offeredBy, List<Owed> owed, String targetGroupId, int goal, int days) {

        public Offer {
            Guard.notBlank(term, "term");
            term = term.toLowerCase(Locale.ROOT);
            Guard.notNull(offeredBy, "offeredBy");
            Guard.notNull(targetGroupId, "targetGroupId");
            owed = List.copyOf(owed);
            check(days >= 1 && days <= MAX_DAYS, "A contract runs for 1 to " + MAX_DAYS + " days");
            check(
                    owed.stream()
                                    .map(one -> one.side() + "/" + one.part())
                                    .distinct()
                                    .count()
                            == owed.size(),
                    "Each side owes a payment, a deposit or goods only once");
            boolean payment = owes(owed, Side.PAYER, Part.PAYMENT);
            boolean goods = owes(owed, Side.DOER, Part.GOODS);
            check(
                    term.equals(NON_AGGRESSION) || !owes(owed, Side.PAYER, Part.DEPOSIT),
                    "The payer hands in a payment, not a deposit");
            switch (term) {
                case NON_AGGRESSION -> check(!payment && !goods, "Non-aggression has nothing but deposits");
                case DELIVERY -> check(payment && goods, "A delivery needs goods and a payment");
                case HIRED_FIGHTERS ->
                    check(
                            payment && !goods && !targetGroupId.isBlank() && goal >= 1,
                            "Hired fighters need a payment, a group to fight and a number of members to defeat");
                default -> {
                    // Another mod's term: the mod judges it, so it may ask for whatever it needs.
                }
            }
        }

        private static boolean owes(List<Owed> owed, Side side, Part part) {
            return owed.stream().anyMatch(one -> one.side() == side && one.part() == part);
        }
    }

    /**
     * One stack the contract holds.
     *
     * @param number the number of the move that brought it in
     */
    public record Held(long number, Side from, Part part, AccessorySlot.Stored item, int count) {}

    public record Entry(long at, String text) {}

    public Contract {
        Guard.notBlank(id, "id");
        Guard.notNull(offer, "offer");
        Guard.notNull(state, "state");
        parties = Map.copyOf(parties);
        check(parties.size() == Side.values().length, "A contract needs two groups");
        String payer = parties.get(Side.PAYER).groupId();
        String doer = parties.get(Side.DOER).groupId();
        check(!payer.equals(doer), "A group cannot sign a contract with itself");
        check(
                !offer.targetGroupId().equals(payer) && !offer.targetGroupId().equals(doer),
                "Hired fighters cannot be sent against a side of their own contract");
        held = List.copyOf(held);
        counted = Map.copyOf(counted);
        cancelAgreed = Set.copyOf(cancelAgreed);
        history = List.copyOf(history);
    }

    /** When a signed contract ends; zero while it is not signed. */
    public long endsAt() {
        return signedAt == 0 ? 0 : signedAt + offer.days() * DAY;
    }

    /** How many items a side still has to hand in as that part. */
    public int missing(Side side, Part part) {
        int wanted = offer.owed().stream()
                .filter(one -> one.side() == side && one.part() == part)
                .mapToInt(Owed::count)
                .sum();
        int in = held.stream()
                .filter(one -> one.from() == side && one.part() == part)
                .mapToInt(Held::count)
                .sum();
        return Math.max(0, wanted - in);
    }

    /** Whether a side handed in all it owes before signing. Goods come later. */
    public boolean paidUp(Side side) {
        return missing(side, Part.PAYMENT) == 0 && missing(side, Part.DEPOSIT) == 0;
    }

    /** The side a group is on; empty if it is on neither. */
    public Optional<Side> sideOf(String groupId) {
        return parties.entrySet().stream()
                .filter(party -> party.getValue().groupId().equals(groupId))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    public boolean open() {
        return state == State.OFFERED || state == State.SIGNED;
    }

    /** The same with that group on its side, as it is now. */
    public Contract with(Side side, Party party) {
        Map<Side, Party> next = new EnumMap<>(parties);
        next.put(side, party);
        return copy(next, state, signedAt, cancelAgreed, history);
    }

    /** Holding one more stack. Nobody has seen the contract like that, so an offer has to be signed again. */
    Contract handedIn(Held stack) {
        List<Held> next = new ArrayList<>(held);
        next.add(stack);
        Contract with = new Contract(
                id, offer, parties, state, offeredAt, signedAt, next, progress, counted, cancelAgreed, history);
        if (state == State.OFFERED) {
            for (Side side : Side.values()) {
                Party party = parties.get(side);
                with = with.with(side, new Party(party.groupId(), party.name(), party.owner(), false));
            }
        }
        return with;
    }

    /** Whether defeating that player counts now: the same one counts once a day. */
    public boolean counts(UUID victim, long now) {
        Long last = counted.get(victim);
        return last == null || now - last >= DAY;
    }

    /** With one more member of the target defeated. */
    public Contract defeated(UUID victim, long now) {
        Map<UUID, Long> next = new HashMap<>(counted);
        next.put(victim, now);
        return new Contract(
                id, offer, parties, state, offeredAt, signedAt, held, progress + 1, next, cancelAgreed, history);
    }

    /** Signed by a side too. It counts from that second on when the other had signed already. */
    public Contract signedBy(Side side, long now) {
        Party party = parties.get(side);
        Contract next = with(side, new Party(party.groupId(), party.name(), party.owner(), true))
                .noted(now, party.name() + " signed it");
        return parties.get(side.other()).signed()
                ? next.copy(next.parties, State.SIGNED, now, cancelAgreed, next.history)
                : next;
    }

    /** Wanted cancelled by a side too. */
    public Contract cancelWantedBy(Side side, long now) {
        Set<Side> next = EnumSet.of(side);
        next.addAll(cancelAgreed);
        return copy(parties, state, signedAt, next, history)
                .noted(now, parties.get(side).name() + " wants to cancel it");
    }

    /** Over and holding nothing any more: {@link SavedContracts#ended} pays out what it held. */
    Contract ended(Ending ending, long now, String text) {
        State over = switch (ending) {
            case FULFILLED -> State.FULFILLED;
            case PAYER_BROKE, DOER_BROKE, PAYER_GONE, DOER_GONE -> State.BROKEN;
            case CANCELLED -> State.CANCELLED;
            case EXPIRED -> State.EXPIRED;
        };
        return new Contract(
                        id,
                        offer,
                        parties,
                        over,
                        offeredAt,
                        signedAt,
                        List.of(),
                        progress,
                        counted,
                        cancelAgreed,
                        history)
                .noted(now, text);
    }

    /** With an admin's decision about its items in the history, where how it ended stays the last entry. */
    public Contract settled(long now, String text) {
        List<Entry> next = new ArrayList<>(history);
        next.add(open() ? next.size() : next.size() - 1, new Entry(now, text));
        return copy(parties, state, signedAt, cancelAgreed, next);
    }

    private Contract noted(long now, String text) {
        List<Entry> next = new ArrayList<>(history);
        next.add(new Entry(now, text));
        return copy(parties, state, signedAt, cancelAgreed, next);
    }

    private Contract copy(Map<Side, Party> parties, State state, long signedAt, Set<Side> agreed, List<Entry> history) {
        return new Contract(id, offer, parties, state, offeredAt, signedAt, held, progress, counted, agreed, history);
    }

    private static void check(boolean holds, String otherwise) {
        if (!holds) {
            throw new DomainException(otherwise);
        }
    }
}
