package net.ofatech.helixcore.infrastructure.platforms.multiversaltale;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.multiversaltale.api.CanMove;
import net.ofatech.multiversaltale.api.GroupSource;
import org.junit.jupiter.api.Test;

class MultiversalTaleLinkTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final UUID BO = new UUID(0, 2);

    private final Map<Class<?>, Object> offered = new HashMap<>();
    private final LinkContext context = new LinkContext() {
        @Override
        public <E extends DomainEvent> void subscribe(Class<E> type, Consumer<? super E> listener) {}

        @Override
        public <S> void offer(Class<S> service, int priority, S provider) {
            offered.put(service, provider);
        }

        @Override
        public void run(Runnable work) {
            work.run();
        }

        @Override
        public void onStop(Runnable cleanup) {}
    };

    @Test
    void bothServicesAnswerInMultiversalTalesOwnTypes() {
        MultiversalTaleLink.start(
                context,
                player -> player.equals(PlayerId.of(ANA)) ? Set.of(BO) : Set.of(),
                player -> player.equals(PlayerId.of(ANA)));
        var ana = new net.ofatech.multiversaltale.domain.model.PlayerId(ANA);
        var bo = new net.ofatech.multiversaltale.domain.model.PlayerId(BO);

        assertThat(offered).containsOnlyKeys(GroupSource.class, CanMove.class);
        GroupSource groups = (GroupSource) offered.get(GroupSource.class);
        assertThat(groups.membersWith(ana)).containsExactly(bo);
        assertThat(groups.membersWith(bo)).isEmpty();
        CanMove moves = (CanMove) offered.get(CanMove.class);
        assertThat(moves.canMove(ana)).isTrue();
        assertThat(moves.canMove(bo)).isFalse();
    }
}
