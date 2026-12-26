package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.Test;

class PowerBreaksTest {

    private final List<Integer> asked = new ArrayList<>();
    private final List<Integer> broken = new ArrayList<>();

    private static Result<Void> no(String code) {
        return Result.failure(Error.forbidden(code, Text.of(code)));
    }

    @Test
    void onlyWhatControlCoreAllowsIsBroken() {
        List<Integer> left = PowerBreaks.run(
                List.of(1, 2, 3), cell -> cell == 2 ? no("Blocks.Claimed") : Result.success(), broken::addAll);

        assertThat(broken).containsExactly(1, 3);
        assertThat(left).isEmpty();
    }

    @Test
    void whatTheTicksLimitLeftOutIsReturnedToBeAskedAgain() {
        List<Integer> left = PowerBreaks.run(
                List.of(1, 2, 3, 4),
                cell -> {
                    asked.add(cell);
                    return cell == 1 ? no("Blocks.Claimed") : cell == 2 ? Result.success() : no("Blocks.Busy");
                },
                broken::addAll);

        assertThat(broken).containsExactly(2);
        assertThat(left).containsExactly(3, 4);
        assertThat(asked).containsExactly(1, 2, 3);
    }

    @Test
    void nothingAllowedBreaksNothing() {
        PowerBreaks.run(List.of(1), cell -> no("Blocks.Refused"), cells -> asked.add(0));

        assertThat(asked).isEmpty();
    }
}
