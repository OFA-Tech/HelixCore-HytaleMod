package net.ofatech.helixcore.domain.model.item;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import net.ofatech.helixcore.domain.model.power.Contribution;
import org.junit.jupiter.api.Test;

/** What an upgraded item gives at each level. */
class ItemUpgradeTest {

    @Test
    void aTraitCountsOnceForEveryLevelAndAnythingElseFromTheFirst() {
        ItemUpgrade sword = new ItemUpgrade(
                "sword",
                5,
                Optional.empty(),
                List.of(),
                List.of(new Contribution.TraitBonus("strength", 0.5), new Contribution.AbilityGrant("cleave")));

        assertThat(sword.at(0)).isEmpty();
        assertThat(sword.at(1))
                .containsExactly(new Contribution.TraitBonus("strength", 0.5), new Contribution.AbilityGrant("cleave"));
        assertThat(sword.at(3))
                .containsExactly(new Contribution.TraitBonus("strength", 1.5), new Contribution.AbilityGrant("cleave"));
        assertThat(ItemUpgrade.State.EMPTY.with("sword", 2).levels()).containsEntry("sword", 2);
    }
}
