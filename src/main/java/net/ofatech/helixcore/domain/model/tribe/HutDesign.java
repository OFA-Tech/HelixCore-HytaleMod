package net.ofatech.helixcore.domain.model.tribe;

import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A bigger hut a race's camps learn to build.
 *
 * @param prefab the hut's prefab
 * @param knowledge how much a camp must know before it builds it
 * @param beds how many members a standing one houses
 */
public record HutDesign(String prefab, double knowledge, int beds) {

    public HutDesign {
        Guard.notBlank(prefab, "prefab");
        if (!(knowledge >= 0) || beds < 1) {
            throw new IllegalArgumentException("a hut design needs knowledge of 0 or more and at least one bed");
        }
    }
}
