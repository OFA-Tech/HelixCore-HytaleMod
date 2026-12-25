package net.ofatech.helixcore.application.tracking;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.contract.ContractWords;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.progress.Quest;

/**
 * What a player can track: a quest they have started and not claimed, and a running contract of their selected
 * group. A goal is gone once the quest is claimed or starts over, or the contract ends.
 */
public final class Goals {

    private final ProgressService progress;
    private final ContractWords contracts;
    private final Function<PlayerId, String> selected;

    public Goals(ProgressService progress, ContractWords contracts, Function<PlayerId, String> selected) {
        this.progress = progress;
        this.contracts = contracts;
        this.selected = selected;
    }

    public List<Goal> of(PlayerId player) {
        List<Goal> goals = new ArrayList<>();
        Quest.State state = progress.quests(player);
        for (Quest quest : progress.registeredQuests()) {
            Map<String, Integer> counts = state.progress().get(quest.id());
            if (counts != null && !state.claimed().contains(quest.id())) {
                goals.add(quest(player, quest, counts));
            }
        }
        String group = selected.apply(player);
        for (Contract contract : contracts.shown(group)) {
            if (contract.open() && contract.state() != Contract.State.OFFERED) {
                goals.add(new Goal(
                        "contract:" + group + ":" + contract.id(),
                        contracts.title(player, contract, group),
                        contracts.status(player, contract),
                        0,
                        0));
            }
        }
        return goals;
    }

    /** Puts the goal in the box, from the player's own press; false when it is no longer there. */
    public boolean track(PlayerId player, String goalId, GoalBox box) {
        Optional<Goal> goal = find(player, goalId);
        goal.ifPresent(found -> box.show(player, found));
        return goal.isPresent();
    }

    /** Brings the tracked goal up to date, or takes it out of the box when it is over. */
    public void refresh(PlayerId player, String goalId, GoalBox box) {
        find(player, goalId).ifPresentOrElse(goal -> box.update(player, goal), () -> box.end(player, goalId));
    }

    private Optional<Goal> find(PlayerId player, String goalId) {
        return of(player).stream().filter(goal -> goal.id().equals(goalId)).findFirst();
    }

    // The line is the first task still open.
    private static Goal quest(PlayerId player, Quest quest, Map<String, Integer> counts) {
        int done = 0;
        int target = 0;
        String line = null;
        for (Quest.Task task : quest.tasks()) {
            int count = Math.min(task.target(), counts.getOrDefault(task.signal(), 0));
            done += count;
            target += task.target();
            if (line == null && count < task.target()) {
                line = HubTabs.label(task.signal()) + " " + count + "/" + task.target();
            }
        }
        if (line == null) {
            line = Refusals.said(player, Text.key("helixcore.goal.ready", "Ready to claim"));
        }
        return new Goal("quest:" + quest.id(), quest.name(), line, done, target);
    }
}
