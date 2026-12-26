package net.ofatech.helixcore.application.tribe;

import static net.ofatech.helixcore.application.tribe.TickBudget.User.SURVEY;
import static net.ofatech.helixcore.application.tribe.TickBudget.User.TREES;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TickBudgetTest {

    private static final String WORLD = "default";

    private final TickBudget budget = new TickBudget();

    // Takes what it is offered and uses all of it.
    private int[] use(String world, TickBudget.User user) {
        TickBudget.Grant grant = budget.take(world, user);
        int[] got = {grant.reads, grant.looks};
        grant.reads = 0;
        grant.looks = 0;
        budget.spent(world, user, grant);
        return got;
    }

    @Test
    void oneAloneGetsTheWholeTickAndNoMore() {
        budget.tick(WORLD);

        assertThat(use(WORLD, TREES)).containsExactly(512, 1024);
        assertThat(use(WORLD, TREES)).containsExactly(0, 0);
    }

    @Test
    void theTwoShareOneTickAndNeitherStarvesTheOtherWhicheverComesFirst() {
        for (TickBudget.User[] order : new TickBudget.User[][] {{TREES, SURVEY}, {SURVEY, TREES}}) {
            String world = order[0].name();
            budget.tick(world);
            use(world, order[0]);
            use(world, order[1]);
            for (int tick = 0; tick < 3; tick++) {
                budget.tick(world);
                assertThat(use(world, order[0])).containsExactly(256, 512);
                assertThat(use(world, order[1])).containsExactly(256, 512);
            }
        }
    }

    @Test
    void aHalfTheOtherNoLongerAsksForIsFreeAgain() {
        budget.tick(WORLD);
        use(WORLD, SURVEY);
        budget.tick(WORLD);
        budget.tick(WORLD);

        assertThat(use(WORLD, TREES)).containsExactly(512, 1024);
    }

    @Test
    void whatOneUsedTheOtherCannotAndItsHalfIsHeldForTheTick() {
        budget.tick(WORLD);
        TickBudget.Grant grant = budget.take(WORLD, TREES);
        grant.reads -= 100;
        grant.looks -= 1000;
        budget.spent(WORLD, TREES, grant);

        assertThat(use(WORLD, SURVEY)).containsExactly(256, 24);
    }

    @Test
    void eachWorldHasItsOwnTick() {
        budget.tick(WORLD);
        budget.tick("other");
        use(WORLD, TREES);

        assertThat(use("other", TREES)).containsExactly(512, 1024);
    }
}
