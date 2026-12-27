package net.ofatech.helixcore.domain.model.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import org.junit.jupiter.api.Test;

/** The shared move counter and open-move check every kind of item move uses. */
class SavedContractsTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final ItemMove MOVE = new ItemMove(
            7,
            ItemMove.Way.IN,
            ANA,
            "deal",
            Contract.Side.PAYER,
            Contract.Part.PAYMENT,
            SavedContracts.ofGroup("g"),
            new Stored("Gold", "{}"),
            10,
            1000);

    @Test
    void theNextNumberFollowsTheClockWhenTheClockIsAhead() {
        SavedContracts saved = new SavedContracts(List.of(), List.of(), List.of(), 5);

        assertThat(saved.nextMoveNumber(100)).isEqualTo(100_000L);
    }

    @Test
    void theNextNumberIsAboveTheLastOneWhenTheClockIsBehind() {
        SavedContracts saved = new SavedContracts(List.of(), List.of(), List.of(), 50_000);

        long next = saved.nextMoveNumber(1);

        assertThat(next).isEqualTo(50_001L);
    }

    @Test
    void moveIsOpenIsTrueOnlyWhileThePlayersMoveIsUnfinished() {
        SavedContracts saved = new SavedContracts(List.of(), List.of(), List.of(MOVE), MOVE.number());

        assertThat(saved.moveIsOpen(ANA)).isTrue();
        assertThat(saved.moveIsOpen(new UUID(0, 2))).isFalse();

        SavedContracts finished = saved.finished(MOVE.number(), true);

        assertThat(finished.moveIsOpen(ANA)).isFalse();
        assertThat(finished.lastMove()).isEqualTo(MOVE.number());
    }
}
