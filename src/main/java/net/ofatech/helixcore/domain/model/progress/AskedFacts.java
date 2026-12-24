package net.ofatech.helixcore.domain.model.progress;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.ofatech.helixcore.domain.model.progress.Requirement.Custom;
import net.ofatech.helixcore.domain.model.progress.Requirement.Facts;

/**
 * A player whose addon requirements were asked beforehand. Addon code may wait for a thread that wants a lock of
 * HelixCore, so it is asked before the lock is taken and the answers are used inside.
 */
public record AskedFacts(Facts facts, Map<Custom, Optional<String>> answers) implements Facts {

    /**
     * @param needs what will be asked; only the ones of addons are asked now
     */
    public static Facts of(Facts facts, Stream<Requirement> needs) {
        List<Custom> custom =
                needs.filter(Custom.class::isInstance).map(Custom.class::cast).toList();
        if (custom.isEmpty()) {
            return facts;
        }
        Map<Custom, Optional<String>> answers = new HashMap<>();
        custom.forEach(need -> answers.computeIfAbsent(need, facts::unmet));
        return new AskedFacts(facts, answers);
    }

    @Override
    public Optional<String> unmet(Custom need) {
        // One nobody asked about is not met: it came in after the question.
        return answers.getOrDefault(need, Optional.of(need.text()));
    }

    @Override
    public int level() {
        return facts.level();
    }

    @Override
    public double standing(String standingId) {
        return facts.standing(standingId);
    }

    @Override
    public double trait(String traitId) {
        return facts.trait(traitId);
    }

    @Override
    public boolean chosen(String choiceId) {
        return facts.chosen(choiceId);
    }

    @Override
    public double mastery(String abilityId) {
        return facts.mastery(abilityId);
    }

    @Override
    public double energy(String energyId) {
        return facts.energy(energyId);
    }

    @Override
    public boolean owns(String treeId, String nodeId) {
        return facts.owns(treeId, nodeId);
    }

    @Override
    public long age(String agingId) {
        return facts.age(agingId);
    }

    @Override
    public boolean flag(String name) {
        return facts.flag(name);
    }
}
