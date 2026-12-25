package net.ofatech.helixcore.application.tracking;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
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
 * group. A goal is gone once the quest is claimed or its pack is, or the contract ends. A daily quest that starts
 * over unclaimed is still under way, from zero.
 */
public final class Goals {

    /** How a goal's id starts. */
    public static final String QUEST = "quest:";

    public static final String CONTRACT = "contract:";

    private final ProgressService progress;
    private final ContractWords contracts;
    private final Function<PlayerId, String> selected;
    private final BiPredicate<PlayerId, String> member;

    public Goals(
            ProgressService progress,
            ContractWords contracts,
            Function<PlayerId, String> selected,
            BiPredicate<PlayerId, String> member) {
        this.progress = progress;
        this.contracts = contracts;
        this.selected = selected;
        this.member = member;
    }

    /** Quests, and the contracts of the selected group. */
    public List<Goal> of(PlayerId player) {
        List<Goal> goals = quests(player);
        goals.addAll(contracts(player, selected.apply(player)));
        return goals;
    }

    /** By id, also a contract of a group that is not the selected one, as long as the player is in it. */
    public Optional<Goal> find(PlayerId player, String goalId) {
        String[] parts = goalId.split(":", 3);
        List<Goal> among = !parts[0].equals("contract")
                ? quests(player)
                : parts.length == 3 && member.test(player, parts[1]) ? contracts(player, parts[1]) : List.of();
        return among.stream().filter(goal -> goal.id().equals(goalId)).findFirst();
    }

    private List<Goal> quests(PlayerId player) {
        List<Goal> goals = new ArrayList<>();
        Quest.State state = progress.quests(player);
        for (Quest quest : progress.registeredQuests()) {
            Map<String, Integer> counts = state.progress().get(quest.id());
            if (counts != null && !state.claimed().contains(quest.id())) {
                goals.add(quest(player, quest, counts));
            }
        }
        return goals;
    }

    private List<Goal> contracts(PlayerId player, String group) {
        List<Goal> goals = new ArrayList<>();
        for (Contract contract : contracts.shown(group)) {
            if (contract.open() && contract.state() != Contract.State.OFFERED) {
                goals.add(new Goal(
                        CONTRACT + group + ":" + contract.id(),
                        contracts.title(player, contract, group),
                        contracts.status(player, contract),
                        0,
                        0));
            }
        }
        return goals;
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
        return new Goal(QUEST + quest.id(), quest.name(), line, done, target);
    }
}
