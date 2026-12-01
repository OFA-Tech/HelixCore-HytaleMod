package net.ofatech.helixcore.domain.model.action;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * What happens when marks meet on one target: wet and cold freeze, oil and fire burst. It does not matter who
 * placed which mark, so one player's water sets up another's frost. When the last of the marks lands, all of
 * them are spent and the reaction happens once.
 *
 * @param id unique id, such as {@code mymod:freeze}; the signal {@code reaction:<id>} fires for the player
 *     whose mark completed it
 * @param marks the kinds of mark that must all be on the target, two or more
 * @param damage what the target takes; zero for none
 * @param status a timed trait bonus the target gets, such as a root; empty for none
 * @param then what else happens, for the player whose mark completed it
 */
public record Reaction(String id, List<String> marks, double damage, Optional<Action.Bonus> status, List<Action> then) {

    public Reaction {
        Guard.notBlank(id, "id");
        marks = List.copyOf(marks);
        Guard.notNull(status, "status");
        then = List.copyOf(then);
        if (marks.size() < 2 || damage < 0) {
            throw new DomainException("The reaction " + id + " needs two or more marks and no negative damage");
        }
    }
}
