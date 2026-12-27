package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;

/** Every mod's rule together: all must allow it, and one that fails does not allow it. */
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
        return founding(kind, centre).orElse(false);
    }

    /** As {@link #mayFound}, but empty when a rule failed and none said no: a refused founding is for good. */
    public Optional<Boolean> founding(String kind, BlockSpot centre) {
        boolean unknown = false;
        for (CampRule rule : rules) {
            Optional<Boolean> said = ask(rule, asked -> asked.mayFound(kind, centre));
            if (said.isPresent() && !said.get()) {
                return said;
            }
            unknown |= said.isEmpty();
        }
        return unknown ? Optional.empty() : Optional.of(true);
    }

    @Override
    public boolean mayFell(Camp camp, BlockSpot base) {
        return all(rule -> rule.mayFell(camp, base));
    }

    @Override
    public boolean mayTie(Camp camp, String group, PlayerId player) {
        return all(rule -> rule.mayTie(camp, group, player));
    }

    @Override
    public boolean mayAttack(Camp camp, PlayerId player) {
        return all(rule -> rule.mayAttack(camp, player));
    }

    @Override
    public boolean mayBecomeTown(Camp camp) {
        return all(rule -> rule.mayBecomeTown(camp));
    }

    @Override
    public boolean mayBuild(Camp camp, int layer) {
        return all(rule -> rule.mayBuild(camp, layer));
    }

    private boolean all(Predicate<CampRule> allows) {
        return rules.stream().allMatch(rule -> ask(rule, allows).orElse(false));
    }

    // Empty when the rule failed.
    private Optional<Boolean> ask(CampRule rule, Predicate<CampRule> allows) {
        try {
            return Optional.of(allows.test(rule));
        } catch (Exception | LinkageError e) {
            if (failed.add(rule)) {
                errors.accept("A mod's tribe rule failed; it counts as a refusal", e);
            }
            return Optional.empty();
        }
    }
}
