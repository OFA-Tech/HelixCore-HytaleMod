package net.ofatech.helixcore.domain.model.ability;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Each form keeps its own ability slots. */
class LoadoutTest {

    @Test
    void theSlotsSetInAFormComeBackWhenItIsEnteredAgain() {
        PlayerAbilities base = new PlayerAbilities(Set.of(), Map.of(), Map.of(1, "punch"));

        PlayerAbilities first = base.withLoadout("", "demon");
        assertThat(first.slots())
                .as("a form never entered starts from what they had")
                .containsEntry(1, "punch");

        PlayerAbilities inForm = first.withSlot(1, "black-slash").withSlot(2, "wing");
        PlayerAbilities out = inForm.withLoadout("demon", "");
        assertThat(out.slots()).containsExactly(Map.entry(1, "punch"));

        PlayerAbilities again = out.withLoadout("", "demon");
        assertThat(again.slots()).containsEntry(1, "black-slash").containsEntry(2, "wing");
    }

    @Test
    void whatWasSavedBeforeFormsKeptSlotsStillLoads() {
        assertThat(new PlayerAbilities(Set.of(), Map.of(), Map.of(), null).loadouts())
                .isEmpty();
    }

    @Test
    void aPlayerSavedWhileInAFormGetsTheirOwnSlotsBack() {
        PlayerAbilities inForm = new PlayerAbilities(Set.of(), Map.of(), Map.of(1, "punch"))
                .withLoadout("", "demon")
                .withSlot(1, "black-slash");
        assertThat(inForm.loadouts())
                .as("their own are kept while the form is held")
                .containsKey("");

        PlayerAbilities afterCrash = inForm.recovered();
        assertThat(afterCrash.slots()).containsExactly(Map.entry(1, "punch"));
        assertThat(afterCrash.loadouts()).doesNotContainKey("");

        PlayerAbilities leftProperly = inForm.withLoadout("demon", "");
        assertThat(leftProperly.loadouts())
                .as("nothing is kept for no form once it is in use")
                .doesNotContainKey("");
        assertThat(leftProperly.recovered()).isEqualTo(leftProperly);
    }
}
