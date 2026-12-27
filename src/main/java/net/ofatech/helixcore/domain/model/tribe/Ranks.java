package net.ofatech.helixcore.domain.model.tribe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.tribe.TribeRank.Right;

/**
 * The ranks of a kind of tribe, lowest first: an open one that everyone starts in, and at the top the one chief. Merit
 * comes only from the camp's own life; nothing here ever hears of a player.
 */
public record Ranks(List<TribeRank> ranks) {

    private static final double MERIT_HALF_LIFE_HOURS = 72;
    private static final double MERIT_PER_DEED = 1;

    public Ranks {
        ranks = List.copyOf(ranks);
        if (!(ranks.size() > 1)) {
            throw new IllegalArgumentException("a kind of tribe needs a chief and a rank below it");
        }
        TribeRank first = ranks.getFirst();
        if (!(first.holders() == 0 && first.merit() == 0 && first.served().isZero())) {
            throw new IllegalArgumentException("the lowest rank is open to all");
        }
        TribeRank last = ranks.getLast();
        if (!(last.holders() == 1 && last.rights().contains(Right.LEAD))) {
            throw new IllegalArgumentException("the highest rank is the one chief");
        }
        if (!(ranks.stream().map(TribeRank::id).distinct().count() == ranks.size())) {
            throw new IllegalArgumentException("a rank id is used twice");
        }
    }

    public static Ranks standard() {
        Set<Right> work = Set.of(Right.CUT, Right.BUILD, Right.PLANT);
        return new Ranks(List.of(
                new TribeRank(
                        "worker",
                        Text.key("helixcore.tribe.rank.worker", "Worker"),
                        0,
                        Set.of(Right.CUT, Right.BUILD, Right.PLANT, Right.FORAGE),
                        0,
                        Duration.ZERO,
                        0),
                new TribeRank(
                        "warrior",
                        Text.key("helixcore.tribe.rank.warrior", "Warrior"),
                        3,
                        Set.of(Right.GUARD),
                        10,
                        Duration.ZERO,
                        0),
                new TribeRank(
                        "elder",
                        Text.key("helixcore.tribe.rank.elder", "Elder"),
                        2,
                        work,
                        50,
                        Duration.ofHours(48),
                        0.1),
                new TribeRank(
                        "chief",
                        Text.key("helixcore.tribe.rank.chief", "Chief"),
                        1,
                        Set.of(Right.LEAD, Right.CUT, Right.BUILD, Right.PLANT),
                        0,
                        Duration.ZERO,
                        0)));
    }

    /** A town's ranks: twice the places in every rank that guards, and still one chief. */
    public Ranks town() {
        return new Ranks(ranks.stream()
                .map(rank -> rank == ranks.getLast() || !rank.rights().contains(Right.GUARD)
                        ? rank
                        : held(rank, rank.holders() * 2))
                .toList());
    }

    /** One place more in the lowest rank that guards. */
    public Ranks drilled() {
        List<TribeRank> next = new ArrayList<>(ranks);
        for (int at = 1; at < next.size() - 1; at++) {
            TribeRank rank = next.get(at);
            if (rank.holders() > 0 && rank.rights().contains(Right.GUARD)) {
                next.set(at, held(rank, rank.holders() + 1));
                break;
            }
        }
        return new Ranks(next);
    }

    private static TribeRank held(TribeRank rank, int holders) {
        return new TribeRank(rank.id(), rank.name(), holders, rank.rights(), rank.merit(), rank.served(), rank.pace());
    }

    /** The hourly round: who is under half its rank's need falls, then free places go to the most deserving. */
    public List<Member> review(List<Member> members) {
        Map<UUID, Member> now = byId(members);
        Set<UUID> moved = new HashSet<>();
        for (Member member : members) {
            int at = at(member);
            if (at == ranks.size() - 1 || member.merit() >= ranks.get(at).merit() / 2.0) {
                continue;
            }
            int to = at - 1;
            while (to > 0 && free(now, to) <= 0) {
                to--;
            }
            now.put(member.id(), in(member, to));
            moved.add(member.id());
        }
        for (int rank = ranks.size() - 2; rank > 0; rank--) {
            int to = rank;
            TribeRank wanted = ranks.get(to);
            List<Member> rising = now.values().stream()
                    .filter(m -> !moved.contains(m.id()) && at(m) < to)
                    .filter(m -> m.merit() >= wanted.merit() && m.inCamp().compareTo(wanted.served()) >= 0)
                    .sorted(Comparator.comparingDouble(Member::merit).reversed().thenComparing(Member::id))
                    .limit(Math.max(0, free(now, to)))
                    .toList();
            for (Member member : rising) {
                now.put(member.id(), in(member, to));
                moved.add(member.id());
            }
        }
        return List.copyOf(now.values());
    }

    /** Time in the camp that it was running: merit fades, and each day adds one. */
    public List<Member> age(List<Member> members, Duration elapsed) {
        double hours = elapsed.toMillis() / 3_600_000.0;
        double kept = Math.pow(0.5, hours / MERIT_HALF_LIFE_HOURS);
        return members.stream()
                .map(m -> new Member(
                        m.id(),
                        m.rank(),
                        m.inRank().plus(elapsed),
                        m.inCamp().plus(elapsed),
                        m.merit() * kept + hours / 24))
                .toList();
    }

    /** A deed of the camp's own life, by this member. */
    public List<Member> earned(List<Member> members, UUID id) {
        return members.stream()
                .map(m -> m.id().equals(id)
                        ? new Member(m.id(), m.rank(), m.inRank(), m.inCamp(), m.merit() + MERIT_PER_DEED)
                        : m)
                .toList();
    }

    /** Names the heir if there is no chief. */
    public List<Member> crown(List<Member> members) {
        int top = ranks.size() - 1;
        if (members.isEmpty() || members.stream().anyMatch(m -> at(m) == top)) {
            return members;
        }
        Member heir = members.stream()
                .max(Comparator.comparingInt(this::at)
                        .thenComparing(Member::inRank)
                        .thenComparing(Member::inCamp)
                        .thenComparing(Member::id, Comparator.reverseOrder()))
                .orElseThrow();
        return members.stream()
                .map(m -> m.id().equals(heir.id()) ? in(m, top) : m)
                .toList();
    }

    /**
     * An admin's choice. The member gets twice the merit the rank needs, so that it lasts while merit fades. A new
     * chief sends the old one one rank down.
     */
    public List<Member> set(List<Member> members, UUID id, String rank) {
        int to = ranks.indexOf(ranks.stream()
                .filter(r -> r.id().equals(rank))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no rank " + rank)));
        int top = ranks.size() - 1;
        boolean crowning = to == top && members.stream().anyMatch(m -> m.id().equals(id));
        return members.stream()
                .map(m -> {
                    if (m.id().equals(id)) {
                        return granted(m, to);
                    }
                    return crowning && at(m) == top ? granted(m, top - 1) : m;
                })
                .toList();
    }

    public double pace(List<Member> members) {
        return 1 + members.stream().mapToDouble(m -> ranks.get(at(m)).pace()).sum();
    }

    public boolean may(Member member, Right right) {
        return ranks.get(at(member)).rights().contains(right);
    }

    // A rank that is gone with its pack counts as the lowest.
    private int at(Member member) {
        for (int at = ranks.size() - 1; at > 0; at--) {
            if (ranks.get(at).id().equals(member.rank())) {
                return at;
            }
        }
        return 0;
    }

    private long free(Map<UUID, Member> members, int rank) {
        int holders = ranks.get(rank).holders();
        return holders == 0
                ? members.size()
                : holders - members.values().stream().filter(m -> at(m) == rank).count();
    }

    private Member in(Member member, int rank) {
        return new Member(member.id(), ranks.get(rank).id(), Duration.ZERO, member.inCamp(), member.merit());
    }

    private Member granted(Member member, int rank) {
        Member in = in(member, rank);
        return new Member(
                in.id(),
                in.rank(),
                in.inRank(),
                in.inCamp(),
                Math.max(in.merit(), 2.0 * ranks.get(rank).merit()));
    }

    private static Map<UUID, Member> byId(List<Member> members) {
        Map<UUID, Member> byId = new LinkedHashMap<>();
        members.forEach(m -> byId.put(m.id(), m));
        return byId;
    }
}
