package net.ofatech.helixcore.domain.model.progress;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Stream;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.progress.Requirement.Custom;
import net.ofatech.helixcore.domain.model.progress.Requirement.Facts;

/**
 * A player as requirements ask about them, with everything asked beforehand. Facts are answered by other services and
 * by addons, which may wait for a thread that wants a lock of HelixCore, so they are asked before the lock is taken
 * and only those answers are used inside. One nobody asked for is not met: its need came in after the question.
 */
public final class AskedFacts implements Facts {

    private final Map<String, Object> answers;
    private final BiPredicate<String, String> owned;
    private Facts asking;

    private AskedFacts(Facts asking, Map<String, Object> answers, BiPredicate<String, String> owned) {
        this.asking = asking;
        this.answers = answers;
        this.owned = owned;
    }

    /** @param needs what will be asked */
    public static AskedFacts of(Facts facts, Stream<Requirement> needs) {
        AskedFacts asked = new AskedFacts(facts, new HashMap<>(), null);
        needs.forEach(need -> need.unmet(asked));
        asked.asking = null;
        return asked;
    }

    /** The same answers, with the nodes the player owns read from the caller's own state. */
    public AskedFacts owning(BiPredicate<String, String> nodes) {
        return new AskedFacts(null, answers, nodes);
    }

    @SuppressWarnings("unchecked")
    private <T> T answer(String question, Function<Facts, T> ask, T unasked) {
        if (asking != null) {
            return (T) answers.computeIfAbsent(question, key -> ask.apply(asking));
        }
        return (T) answers.getOrDefault(question, unasked);
    }

    @Override
    public Optional<Boolean> holds(GeneTrigger.Condition condition) {
        // By the condition itself, not its text: a lambda has no name of its own.
        return answer("holds#" + System.identityHashCode(condition), facts -> facts.holds(condition), Optional.empty());
    }

    @Override
    public Optional<String> unmet(Custom need) {
        return answer("custom " + need, facts -> facts.unmet(need), Optional.of(need.text()));
    }

    @Override
    public int level() {
        return answer("level", Facts::level, Integer.MIN_VALUE);
    }

    @Override
    public double standing(String standingId) {
        return answer("standing " + standingId, facts -> facts.standing(standingId), Double.NaN);
    }

    @Override
    public double trait(String traitId) {
        return answer("trait " + traitId, facts -> facts.trait(traitId), Double.NaN);
    }

    @Override
    public boolean chosen(String choiceId) {
        return answer("chosen " + choiceId, facts -> facts.chosen(choiceId), false);
    }

    @Override
    public double mastery(String abilityId) {
        return answer("mastery " + abilityId, facts -> facts.mastery(abilityId), Double.NaN);
    }

    @Override
    public double energy(String energyId) {
        return answer("energy " + energyId, facts -> facts.energy(energyId), Double.NEGATIVE_INFINITY);
    }

    @Override
    public boolean owns(String treeId, String nodeId) {
        if (owned != null) {
            return owned.test(treeId, nodeId);
        }
        return answer("owns " + treeId + " " + nodeId, facts -> facts.owns(treeId, nodeId), false);
    }

    @Override
    public long age(String agingId) {
        return answer("age " + agingId, facts -> facts.age(agingId), Long.MIN_VALUE);
    }

    @Override
    public boolean flag(String name) {
        return answer("flag " + name, facts -> facts.flag(name), false);
    }
}
