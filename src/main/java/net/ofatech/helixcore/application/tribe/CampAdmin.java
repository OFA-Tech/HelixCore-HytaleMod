package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.Settlers;

/** What an admin does to one camp. Each change is saved before anything acts on it. */
public final class CampAdmin {

    private final CampStore camps;
    private final Settlers settlers;
    private final Lumber lumber;
    private final Builder builder;

    private LostTribes lost;

    /** Remembers the races that lose their only tribe. */
    public void remember(LostTribes lost) {
        this.lost = lost;
    }

    public CampAdmin(CampStore camps, Settlers settlers, Lumber lumber, Builder builder) {
        this.camps = camps;
        this.settlers = settlers;
        this.lumber = lumber;
        this.builder = builder;
    }

    public Optional<Camp> stop(Camp camp) {
        return !camp.village() && camp.state() == Camp.State.RUNNING
                ? saved(camp.in(Camp.State.STOPPED))
                : Optional.empty();
    }

    public Optional<Camp> start(Camp camp) {
        return !camp.village() && camp.state() == Camp.State.STOPPED
                ? saved(camp.in(Camp.State.RUNNING))
                : Optional.empty();
    }

    /** Marks it, so that a crash finishes the removal at the next start; {@link #clearUp} does the rest. */
    public Optional<Camp> remove(Camp camp) {
        Optional<Camp> marked = mark(camp);
        if (marked.isPresent() && lost != null && only(camp)) {
            lost.removed(camp.race());
        }
        return marked;
    }

    /** {@link #remove} for a camp whose last members died. */
    Optional<Camp> dieOut(Camp camp) {
        Optional<Camp> marked = mark(camp);
        if (marked.isPresent() && lost != null) {
            lost.diedOut(camp.race());
        }
        return marked;
    }

    private Optional<Camp> mark(Camp camp) {
        return camp.village() ? Optional.empty() : saved(camp.in(Camp.State.REMOVING));
    }

    private boolean only(Camp camp) {
        return camps.load().stream()
                .noneMatch(other -> !other.id().equals(camp.id())
                        && other.race().equals(camp.race())
                        && other.state() != Camp.State.REMOVING);
    }

    /**
     * Goes on removing a camp: its members and store go, then what it owes the land is paid. The huts stay as blocks,
     * and the cell stays decided.
     *
     * @return the camp while something is left to do; empty once its file is gone
     */
    public Optional<Camp> clearUp(Camp camp, int blocks) {
        if (camp.state() != Camp.State.REMOVING) {
            return Optional.of(camp);
        }
        if (!camp.members().isEmpty()) {
            if (!settlers.delete(camp.members().stream().map(m -> m.id()).toList())) {
                return Optional.of(camp);
            }
            camp = camp.settled(List.of(), camp.plants());
        }
        camp = builder.giveBack(lumber.work(camp, blocks)).stored(Map.of());
        if (camp.gone() && camps.delete(camp.id())) {
            return Optional.empty();
        }
        camps.save(camp);
        return Optional.of(camp);
    }

    private Optional<Camp> saved(Camp camp) {
        return camps.save(camp) ? Optional.of(camp) : Optional.empty();
    }
}
