package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Growth;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;

/**
 * What a camp does as its running time passes: rank rounds, saved-up work and merit. Only the time given counts, so a
 * server that is off and a stopped camp move nobody.
 */
public final class CampLife {

    /** The work time of one felling. */
    public static final Duration FELLING = Duration.ofMinutes(10);

    private static final Duration ROUND = Duration.ofHours(1);
    static final int MOST_TREES = 32;
    private static final int MOST_DEFENCES = 1000;

    private final CampStore camps;
    private final CampKinds kinds;
    private final Lumber lumber;

    private final Supplier<TribeRules> rules;
    // Who already earned merit against which creature. Not saved: after a restart the first hit counts again.
    private final Set<Defence> defences = new LinkedHashSet<>();

    private record Defence(UUID member, UUID creature) {}

    public CampLife(CampStore camps, CampKinds kinds, Lumber lumber, Supplier<TribeRules> rules) {
        this.camps = camps;
        this.kinds = kinds;
        this.lumber = lumber;
        this.rules = rules;
    }

    /**
     * @param elapsed server time that passed
     * @param loaded whether the camp's land is loaded
     */
    public Camp lived(Camp camp, Duration elapsed, boolean loaded) {
        TribeRules now = rules.get();
        boolean runs = now.runs(camp);
        Camp aged = camp.aged(elapsed);
        // A lost hut's wait is running time too.
        camp = runs ? aged : aged.housed(aged.huts(), aged.lost(), camp.rest());
        List<Member> members = camp.members();
        Camp.Work work = camp.work();
        if (runs) {
            Duration since = work.sinceRound().plus(elapsed);
            Ranks ranks = camp.growth().town() ? kinds.ranks(camp.kind()).town() : kinds.ranks(camp.kind());
            if (camp.growth().drilled()) {
                ranks = ranks.drilled();
            }
            while (since.compareTo(ROUND) >= 0) {
                members = ranks.review(ranks.age(members, ROUND));
                since = since.minus(ROUND);
            }
            Duration banked = work.banked();
            if (!loaded) {
                Duration most = FELLING.multipliedBy(now.banked());
                Duration more = banked.plusMillis(
                        Math.round(elapsed.toMillis() * kinds.ranks(camp.kind()).pace(members)));
                more = more.compareTo(most) > 0 ? most : more;
                // A cap lowered since keeps what was already saved.
                banked = more.compareTo(banked) > 0 ? more : banked;
            }
            work = new Camp.Work(since, banked, work.trees());
            // Away from its land a camp's wait goes on, as far as the next member and no further.
            Duration left = Growth.BETWEEN_MEMBERS.minus(camp.growth().sinceMember());
            Duration waited = loaded || elapsed.compareTo(left) < 0 ? elapsed : left;
            if (waited.isPositive()) {
                camp = camp.grown(camp.growth().waited(waited));
            }
        }
        // A stopped camp still names a dead chief's heir.
        return camp.settled(kinds.ranks(camp.kind()).crown(members), camp.plants())
                .working(work);
    }

    /** Remembers a tree seen while the land is loaded. */
    public Camp note(Camp camp, BlockSpot base) {
        List<BlockSpot> trees = camp.work().trees();
        if (trees.size() >= MOST_TREES || trees.contains(base)) {
            return camp;
        }
        List<BlockSpot> next = new ArrayList<>(trees);
        next.add(base);
        return camp.working(new Camp.Work(camp.work().sinceRound(), camp.work().banked(), next));
    }

    /** A noted tree did not pass the second look: it is forgotten and costs nothing. */
    public Camp noTree(Camp camp, BlockSpot base) {
        return spent(camp, base, Duration.ZERO);
    }

    /** Spends saved time on a noted tree that was just checked again. Empty if nothing was started. */
    public Optional<Camp> fellSaved(
            Camp camp, BlockSpot base, String sapling, List<Felling.Cell> cells, boolean forHut) {
        if (camp.work().banked().compareTo(FELLING) < 0 || !camp.work().trees().contains(base)) {
            return Optional.empty();
        }
        return lumber.fell(spent(camp, base, FELLING), base, sapling, cells, forHut);
    }

    /** A member finished a felling or a layer of a hut. */
    public Camp finished(Camp camp, UUID member) {
        return rules.get().runs(camp)
                ? camp.settled(kinds.ranks(camp.kind()).earned(camp.members(), member), camp.plants())
                : camp;
    }

    /**
     * A member hit a creature. Each member earns once per creature.
     *
     * @param attacking whether that creature was attacking the camp
     * @param playersOwn a player, or a player's or group's creature: {@code CreatureHarm.playersOwn} of the one hit
     */
    public synchronized Camp defended(Camp camp, UUID member, UUID creature, boolean attacking, boolean playersOwn) {
        if (!attacking || playersOwn || !rules.get().runs(camp) || !defences.add(new Defence(member, creature))) {
            return camp;
        }
        if (defences.size() > MOST_DEFENCES) {
            defences.remove(defences.iterator().next());
        }
        return finished(camp, member);
    }

    private static Camp spent(Camp camp, BlockSpot base, Duration time) {
        List<BlockSpot> trees = new ArrayList<>(camp.work().trees());
        trees.remove(base);
        return camp.working(
                new Camp.Work(camp.work().sinceRound(), camp.work().banked().minus(time), trees));
    }
}
