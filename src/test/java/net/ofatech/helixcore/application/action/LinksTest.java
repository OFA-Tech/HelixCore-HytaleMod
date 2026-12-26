package net.ofatech.helixcore.application.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Link and curse: who can be reached by them, and for how long a link holds. */
class LinksTest {

    private final UUID ana = UUID.randomUUID();
    private final UUID bo = UUID.randomUUID();
    private final Set<UUID> warded = new HashSet<>();
    private final Links<String> links = new Links<>(warded::contains);

    @Test
    void aLinkReachesItsTargetUntilItsTimeIsUp() {
        links.link(ana, bo, "bo", 1000);

        assertThat(links.linked(ana, 999, target -> true)).contains("bo");
        assertThat(links.linked(ana, 1000, target -> true)).isEmpty();
        assertThat(links.linked(ana, 999, target -> true)).as("gone for good").isEmpty();
    }

    @Test
    void aTargetThatIsGoneEndsItsLink() {
        links.link(ana, null, "boar", 1000);

        assertThat(links.linked(ana, 0, target -> false)).isEmpty();
        assertThat(links.linked(ana, 0, target -> true)).isEmpty();
    }

    @Test
    void aWardedHolderIsNeitherLinkedNorCursed() {
        warded.add(bo);

        links.link(ana, bo, "bo", 1000);

        assertThat(links.linked(ana, 0, target -> true)).isEmpty();
        assertThat(links.curses(bo)).isFalse();
        assertThat(links.curses(ana)).isTrue();
        assertThat(links.curses(null)).as("a creature that holds nothing").isFalse();
    }

    @Test
    void aForgottenPlayerHasNoLink() {
        links.link(ana, bo, "bo", 1000);

        links.forget(ana);

        assertThat(links.linked(ana, 0, target -> true)).isEmpty();
    }
}
