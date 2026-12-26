package net.ofatech.helixcore.application.action;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.result.Result;

/** Blocks a power breaks by the game's own means, each asked of ControlCore first. */
public final class PowerBreaks {

    static final String BUSY = "Blocks.Busy";

    private PowerBreaks() {}

    /**
     * @param ask ControlCore's answer for a cell, which counts against this tick's limit
     * @param breaker gets the allowed cells, to break in the same tick
     * @return the cells the limit left unasked, for the next tick
     */
    public static <C> List<C> run(List<C> cells, Function<C, Result<Void>> ask, Consumer<List<C>> breaker) {
        List<C> allowed = new ArrayList<>();
        int next = 0;
        for (; next < cells.size(); next++) {
            Result<Void> answer = ask.apply(cells.get(next));
            if (answer.isSuccess()) {
                allowed.add(cells.get(next));
            } else if (answer.error().code().equals(BUSY)) {
                break;
            }
        }
        if (!allowed.isEmpty()) {
            breaker.accept(allowed);
        }
        return List.copyOf(cells.subList(next, cells.size()));
    }
}
