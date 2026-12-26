package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;

/** Every mod's rule together: all must allow it, and one that fails has refused. */
public final class CampRules implements CampRule {

    private final BiConsumer<String, Throwable> errors;
    private final List<CampRule> rules = new CopyOnWriteArrayList<>();
    private final Set<CampRule> failed = ConcurrentHashMap.newKeySet();

    public CampRules(BiConsumer<String, Throwable> errors) {
        this.errors = errors;
    }

    public Subscription add(CampRule rule) {
        Guard.notNull(rule, "rule");
        rules.add(rule);
        return () -> {
            rules.remove(rule);
            failed.remove(rule);
        };
    }

    @Override
    public boolean mayFound(String kind, BlockSpot centre) {
        return all(rule -> rule.mayFound(kind, centre));
    }

    @Override
    public boolean mayFell(Camp camp, BlockSpot base) {
        return all(rule -> rule.mayFell(camp, base));
    }

    @Override
    public boolean mayBuild(Camp camp, int layer) {
        return all(rule -> rule.mayBuild(camp, layer));
    }

    private boolean all(Predicate<CampRule> allows) {
        return rules.stream().allMatch(rule -> {
            try {
                return allows.test(rule);
            } catch (Exception | LinkageError e) {
                if (failed.add(rule)) {
                    errors.accept("A mod's tribe rule failed; it counts as a refusal", e);
                }
                return false;
            }
        });
    }
}
