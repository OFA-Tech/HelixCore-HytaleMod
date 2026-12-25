package net.ofatech.helixcore.application.kind;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.KindsApi;
import net.ofatech.helixcore.application.Addon;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.power.Lasting;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.kind.Values;
import net.ofatech.helixcore.domain.model.progress.Requirement;

/** The kinds addons registered, looked up each time one is used, so an addon that is reloaded works again. */
public final class KindsService implements KindsApi {

    /** What an entry of a pack can be a kind of. */
    public enum Type {
        ACTION,
        REQUIREMENT,
        CONDITION,
        CONTRIBUTION
    }

    /**
     * @param addon whose it is; everything of the kind is called through it
     */
    public record Registered<K extends Kind>(Addon addon, K kind) {}

    private final Entries<Registered<ActionKind>> actions;
    private final Entries<Registered<RequirementKind>> requirements;
    private final Entries<Registered<ConditionKind>> conditions;
    private final Entries<Registered<ContributionKind>> contributions;
    private final Map<Type, Entries<? extends Registered<?>>> byType = new EnumMap<>(Type.class);
    private final Lasting.Worlds worlds;
    private final BiConsumer<String, Throwable> errors;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    /**
     * @param worlds runs work on the thread of a holder's world
     * @param errors receives what an addon threw
     */
    public KindsService(Tables tables, Lasting.Worlds worlds, BiConsumer<String, Throwable> errors) {
        actions = new Entries<>(tables, "action-kinds", "Kinds of actions");
        requirements = new Entries<>(tables, "requirement-kinds", "Kinds of requirements");
        conditions = new Entries<>(tables, "condition-kinds", "Kinds of conditions");
        contributions = new Entries<>(tables, "contribution-kinds", "Kinds of contributions");
        byType.put(Type.ACTION, actions);
        byType.put(Type.REQUIREMENT, requirements);
        byType.put(Type.CONDITION, conditions);
        byType.put(Type.CONTRIBUTION, contributions);
        this.worlds = worlds;
        this.errors = errors;
    }

    @Override
    public Subscription action(String modId, int priority, String id, ActionKind kind) {
        return put(actions, Type.ACTION, modId, priority, id, kind);
    }

    @Override
    public Subscription requirement(String modId, int priority, String id, RequirementKind kind) {
        return put(requirements, Type.REQUIREMENT, modId, priority, id, kind);
    }

    @Override
    public Subscription condition(String modId, int priority, String id, ConditionKind kind) {
        return put(conditions, Type.CONDITION, modId, priority, id, kind);
    }

    @Override
    public Subscription contribution(String modId, int priority, String id, ContributionKind kind) {
        Subscription entry = put(contributions, Type.CONTRIBUTION, modId, priority, id, kind);
        listeners.forEach(Runnable::run);
        return () -> {
            entry.close();
            listeners.forEach(Runnable::run);
        };
    }

    private <K extends Kind> Subscription put(
            Entries<Registered<K>> entries, Type type, String modId, int priority, String id, K kind) {
        Guard.notNull(kind, "kind");
        String name = "the " + type.name().toLowerCase(Locale.ROOT) + " " + id + " of " + modId;
        return entries.put(modId, priority, Values.kindId(id), new Registered<>(new Addon(name, errors), kind));
    }

    /** @param listener told when a contribution kind came or went */
    public void onContributions(Runnable listener) {
        listeners.add(listener);
    }

    /** Runs an action on the thread of the holder's world; nothing happens for a holder who is in none. */
    public void run(PlayerId holder, Action.Custom action) {
        Registered<ActionKind> found = actions.get(action.kind());
        if (found != null) {
            worlds.run(holder, () -> found.addon().run(() -> found.kind().run(holder, action.values())));
        }
    }

    /**
     * @return what the player is told; empty if the requirement is met
     */
    public Optional<String> unmet(PlayerId player, Requirement.Custom need) {
        Registered<RequirementKind> found = requirements.get(need.kind());
        if (found == null) {
            return Optional.of(Refusals.said(
                    player,
                    Text.key("helixcore.refusal.needs_mod", "Needs {mod}, which is not on this server")
                            .with("mod", mod(need.kind()))));
        }
        boolean met =
                found.addon().ask(() -> found.kind().met(player, need.values())).orElse(false);
        return met ? Optional.empty() : Optional.of(need.text());
    }

    /**
     * @return whether the condition holds; empty if nobody can say
     */
    public Optional<Boolean> holds(PlayerId player, String id, Values values) {
        Registered<ConditionKind> found = conditions.get(id);
        return found == null
                ? Optional.empty()
                : found.addon().ask(() -> found.kind().holds(player, values));
    }

    /** The contribution kind in use for an id. */
    public Optional<Registered<ContributionKind>> contribution(String id) {
        return Optional.ofNullable(contributions.get(id));
    }

    /**
     * @return what is wrong with an entry of a pack that uses a kind; empty if nothing is
     */
    public Optional<String> problem(Type type, String id, Values values) {
        Registered<?> found = byType.get(type).get(id);
        if (found == null) {
            return Optional.of("no mod on this server has the " + type.name().toLowerCase(Locale.ROOT) + " " + id
                    + ", so it does nothing");
        }
        try {
            return found.kind().check(values);
        } catch (DomainException e) {
            return Optional.of(e.getMessage());
        } catch (RuntimeException | LinkageError e) {
            return Optional.of(id + " could not check it (" + e + ")");
        }
    }

    private static String mod(String kindId) {
        return kindId.substring(0, kindId.indexOf(':'));
    }
}
