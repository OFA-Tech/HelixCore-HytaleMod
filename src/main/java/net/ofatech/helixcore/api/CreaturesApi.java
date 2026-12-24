package net.ofatech.helixcore.api;

import java.util.OptionalInt;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.creature.Creature;

/**
 * NPCs with powers: bosses, ranked mobs, summons. Get it with {@link HelixCoreApi#creatures()}.
 *
 * <pre>{@code
 * creatures.register(new Creature("Wolf_Alpha", 10, 15,
 *         List.of(new Contribution.TraitBonus("helixcore:strength", 0.5)),
 *         List.of(new Scaling("helixcore:max-health", 0, 8)),
 *         List.of(new Creature.Tactic("mymod:howl", Duration.ofSeconds(12), 1),
 *                 new Creature.Tactic("mymod:frenzy", Duration.ofSeconds(30), 0.3))));
 * }</pre>
 *
 * A registered NPC is a holder of powers like a player: pass {@code PlayerId.of(itsEntityId)} to
 * {@link PowersApi}, {@link AbilitiesApi}, {@link FormsApi} or {@link ActionsApi}. Its level is saved with it;
 * what it holds is not, and is given again from its creature each time the NPC enters the world. Its abilities cost it no energy.
 */
public interface CreaturesApi {

    /**
     * Registers what the NPCs of a role are; registering the same role again replaces it for NPCs that appear
     * from then on.
     *
     * @param creature the creature
     */
    default void register(Creature creature) {
        register(HelixCoreApi.UNNAMED_MOD, 0, creature);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param creature what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Creature creature);

    /**
     * @param actor an NPC, by its entity id
     * @return the level it spawned with; empty if it is not a registered creature in the world
     */
    OptionalInt level(PlayerId actor);
}
