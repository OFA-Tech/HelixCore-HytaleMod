package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.ports.CampStore;

/**
 * What a camp does as its running time passes: rank rounds, saved-up work and merit. Only the time given counts, so a
 * server that is off and a stopped camp move nobody.
 */
public final class CampLife {

    /** The work time of one felling. */
    public static final Duration FELLING = Duration.ofMinutes(10);

    private static final Duration MOST_BANKED = FELLING.multipliedBy(5);
    private static final Duration ROUND = Duration.ofHours(1);
    private static final int MOST_TREES = 32;

    private final CampStore camps;
    private final Ranks ranks;
    private final Lumber lumber;

    public CampLife(CampStore camps, Ranks ranks, Lumber lumber) {
        this.camps = camps;
        this.ranks = ranks;
        this.lumber = lumber;
    }

    /**
     * @param elapsed server time that passed
     * @param loaded whether the camp's land is loaded
     */
    public Camp lived(Camp camp, Duration elapsed, boolean loaded) {
        List<Member> members = camp.members();
        Camp.Work work = camp.work();
        if (camp.state() == Camp.State.RUNNING) {
            Duration since = work.sinceRound().plus(elapsed);
            while (since.compareTo(ROUND) >= 0) {
                members = ranks.review(ranks.age(members, ROUND));
                since = since.minus(ROUND);
            }
            Duration banked = work.banked();
            if (!loaded) {
                banked = banked.plusMillis(Math.round(elapsed.toMillis() * ranks.pace(members)));
                banked = banked.compareTo(MOST_BANKED) > 0 ? MOST_BANKED : banked;
            }
            work = new Camp.Work(since, banked, work.trees());
        }
        // A stopped camp still names a dead chief's heir.
        return camp.settled(ranks.crown(members), camp.plants()).working(work);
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
        return camp.state() == Camp.State.RUNNING
                ? camp.settled(ranks.earned(camp.members(), member), camp.plants())
                : camp;
    }

    /**
     * A member hit a creature.
     *
     * @param attacking whether that creature was attacking the camp
     * @param playersOwn a player, or a player's or group's creature: {@code CreatureHarm.playersOwn} of the one hit
     */
    public Camp defended(Camp camp, UUID member, boolean attacking, boolean playersOwn) {
        return attacking && !playersOwn ? finished(camp, member) : camp;
    }

    private static Camp spent(Camp camp, BlockSpot base, Duration time) {
        List<BlockSpot> trees = new ArrayList<>(camp.work().trees());
        trees.remove(base);
        return camp.working(
                new Camp.Work(camp.work().sinceRound(), camp.work().banked().minus(time), trees));
    }
}
