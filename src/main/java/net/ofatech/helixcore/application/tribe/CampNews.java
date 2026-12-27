package net.ofatech.helixcore.application.tribe;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampChange;
import net.ofatech.helixcore.domain.model.tribe.CampChange.What;
import net.ofatech.helixcore.domain.model.tribe.Felling;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.ports.CampStore;

/**
 * The camp store, telling listeners what each saved write changed. They are told on a thread of their own, so never
 * under a tribe lock, and one that fails stops nothing.
 */
public final class CampNews implements CampStore {

    private final CampStore camps;
    private final Executor tell;
    private final BiConsumer<String, Throwable> errors;
    private final List<Consumer<CampChange>> listeners = new CopyOnWriteArrayList<>();

    public CampNews(CampStore camps, Executor tell, BiConsumer<String, Throwable> errors) {
        this.camps = camps;
        this.tell = tell;
        this.errors = errors;
    }

    public Subscription onChange(Consumer<CampChange> listener) {
        Guard.notNull(listener, "listener");
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    @Override
    public List<Camp> load() {
        return camps.load();
    }

    @Override
    public boolean readable() {
        return camps.readable();
    }

    @Override
    public synchronized boolean save(Camp camp) {
        Optional<Camp> was = find(camp.id());
        boolean saved = camps.save(camp);
        if (saved) {
            changed(was.orElse(null), camp);
        }
        return saved;
    }

    @Override
    public synchronized void keep(Camp camp) {
        Optional<Camp> was = find(camp.id());
        camps.keep(camp);
        changed(was.orElse(null), camp);
    }

    @Override
    public synchronized boolean delete(UUID id) {
        Optional<Camp> was = find(id);
        boolean deleted = camps.delete(id);
        if (deleted) {
            was.ifPresent(camp -> tell(camp, What.ENDED, null, null));
        }
        return deleted;
    }

    @Override
    public void died(Camp camp, List<UUID> members) {
        members.forEach(member -> tell(camp, What.MEMBER_DIED, member, null));
    }

    private Optional<Camp> find(UUID id) {
        return camps.load().stream().filter(camp -> camp.id().equals(id)).findFirst();
    }

    private void changed(Camp was, Camp now) {
        if (now.state() == Camp.State.FOUNDING) {
            return;
        }
        if (was == null || was.state() == Camp.State.FOUNDING) {
            tell(now, What.FOUNDED, null, null);
            now.members().forEach(member -> tell(now, What.MEMBER_JOINED, member.id(), null));
            return;
        }
        if (!Objects.equals(was.tie(), now.tie())) {
            if (was.tie() != null) {
                tell(now.tied(was.tie()), What.UNTIED, null, null);
            }
            if (now.tie() != null) {
                tell(now, What.TIED, null, null);
            }
        }
        Map<UUID, String> ranks = new HashMap<>();
        was.members().forEach(member -> ranks.put(member.id(), member.rank()));
        for (Member member : now.members()) {
            String rank = ranks.remove(member.id());
            if (rank == null) {
                tell(now, What.MEMBER_JOINED, member.id(), null);
            } else if (!rank.equals(member.rank())) {
                tell(now, What.RANK_CHANGED, member.id(), null);
            }
        }
        // A camp being removed loses its members without any of them dying.
        if (now.state() != Camp.State.REMOVING) {
            ranks.keySet().forEach(member -> tell(now, What.MEMBER_DIED, member, null));
        }
        for (Felling felling : now.recent()) {
            if (!Bush.BERRY.block().equals(felling.sapling())
                    && was.debts().stream().anyMatch(debt -> debt.base().equals(felling.base()) && !debt.counted())
                    && now.debts().stream().noneMatch(debt -> debt.base().equals(felling.base()))
                    && felling.cells().stream().anyMatch(cell -> !cell.got().isEmpty())) {
                tell(now, What.TREE_FELLED, null, felling.base());
            }
        }
        if (finished(now) > finished(was)) {
            tell(now, What.HUT_FINISHED, null, null);
        }
    }

    private static long finished(Camp camp) {
        return camp.huts().stream().filter(Hut::finished).count();
    }

    private void tell(Camp camp, What what, UUID member, BlockSpot at) {
        if (listeners.isEmpty()) {
            return;
        }
        CampChange change = new CampChange(camp, what, member, at);
        tell.execute(() -> listeners.forEach(listener -> {
            try {
                listener.accept(change);
            } catch (Exception | LinkageError e) {
                errors.accept("A mod's tribe listener failed", e);
            }
        }));
    }
}
