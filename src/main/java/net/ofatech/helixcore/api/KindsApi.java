package net.ofatech.helixcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.kind.Values;

/**
 * Kinds of actions, requirements, conditions and contributions that your mod invents. A data pack uses them by id,
 * and so does code, with the {@code Custom} case of each type. Get it with {@link HelixCoreApi#kinds()}.
 *
 * <pre>{@code
 * kinds.action("mymod", 0, "mymod:shockwave", (player, values) -> shake(player, values.number("radius", 5)));
 * }</pre>
 * <pre>{@code
 * {"do": "mymod:shockwave", "radius": 6}
 * }</pre>
 *
 * <p>An id always has your mod in front, as in {@code mymod:shockwave}. Close what a call returns when your mod
 * stops. While a kind is not registered, or when it throws, an action is skipped, a requirement is not met, a
 * condition makes the whole {@code when} false, also behind a {@code not:}, and a contribution gives nothing. What a
 * kind throws is logged once.
 */
public interface KindsApi {

    /** What every kind may do. */
    interface Kind {

        /**
         * Looks at what a pack wrote, once, when the server has started. A field that is missing or of the wrong type
         * can simply be asked for: what {@link Values} throws is told to the admin too.
         *
         * @return what is wrong with it; empty if nothing is
         */
        default Optional<String> check(Values values) {
            return Optional.empty();
        }
    }

    /** Something that happens to a holder. Runs on the thread of their world. */
    @FunctionalInterface
    interface ActionKind extends Kind {

        /**
         * @param holder a player, or a creature that holds powers
         */
        void run(PlayerId holder, Values values);
    }

    /**
     * Something a player must be before they can buy a node or unlock a stage. Answer at once, on whatever thread
     * asks: do not wait for a world. What players read is the {@code label} the pack writes.
     */
    @FunctionalInterface
    interface RequirementKind extends Kind {

        boolean met(PlayerId player, Values values);
    }

    /**
     * Something that is true or not about a player right now, for a {@code when}. Asked up to once a second for each
     * player. Answer at once, on whatever thread asks: do not wait, and do not call HelixCore.
     */
    @FunctionalInterface
    interface ConditionKind extends Kind {

        boolean holds(PlayerId player, Values values);
    }

    /** Something a source gives a holder while it applies. Both methods run as {@link PowersApi.TraitEffect} says. */
    interface ContributionKind extends Kind {

        /** Set it, never add to it: this can be called twice. Two sources that give the same fields count once. */
        void apply(PlayerId holder, Values values);

        void undo(PlayerId holder, Values values);
    }

    /**
     * @param modId your mod's id
     * @param priority with several of one id, the one with the highest is used
     * @param id what packs write after {@code "do"}
     * @return close it to take the kind out again
     */
    Subscription action(String modId, int priority, String id, ActionKind kind);

    /**
     * @param id what packs write after {@code "kind"} in a list of needs
     * @see #action
     */
    Subscription requirement(String modId, int priority, String id, RequirementKind kind);

    /**
     * @param id what packs write after {@code is:} in a {@code when}
     * @see #action
     */
    Subscription condition(String modId, int priority, String id, ConditionKind kind);

    /**
     * @param id what packs write after {@code "kind"} in a list of gives
     * @see #action
     */
    Subscription contribution(String modId, int priority, String id, ContributionKind kind);
}
