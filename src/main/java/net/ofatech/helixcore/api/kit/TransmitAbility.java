package net.ofatech.helixcore.api.kit;

import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;

/**
 * Passes genes to the player the user is looking at, as a bite or a blood rite does: one allele of each named gene
 * the user carries goes to the target, and the user becomes their sire. Subclass it to add a cost, a cooldown,
 * effects, or a check on who may be turned by overriding {@link #onTransmit}.
 *
 * <pre>{@code
 * abilities.register(new TransmitAbility(
 *         "mymod:turn", api.movement(), api.genetics(), Set.of("mymod:vampirism"), 3));
 * }</pre>
 */
public class TransmitAbility extends Ability {

    private final MovementApi movement;
    private final GeneticsApi genetics;
    private final Set<String> geneIds;
    private final double reach;

    /**
     * @param id the ability's id
     * @param movement HelixCore's movement API, used to find who the user looks at
     * @param genetics HelixCore's genetics API
     * @param geneIds the genes to pass on
     * @param reach how close the target must be, in blocks
     */
    public TransmitAbility(String id, MovementApi movement, GeneticsApi genetics, Set<String> geneIds, double reach) {
        super(id, Activation.PRESS);
        this.movement = Guard.notNull(movement, "movement");
        this.genetics = Guard.notNull(genetics, "genetics");
        this.geneIds = Set.copyOf(Guard.notNull(geneIds, "geneIds"));
        this.reach = reach;
    }

    @Override
    public void onUse(PlayerId player, AbilityUse use) {
        Optional<PlayerId> target = movement.lookedAt(player, reach);
        target.ifPresent(receiver -> {
            genetics.transmit(player, receiver, geneIds);
            onTransmit(player, receiver);
        });
    }

    /**
     * Runs after genes were passed on.
     *
     * @param giver who used the ability
     * @param receiver who received the genes
     */
    protected void onTransmit(PlayerId giver, PlayerId receiver) {}
}
