package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.NpcsApi;
import net.ofatech.helixcore.application.progress.SignalService.Details;
import net.ofatech.helixcore.domain.ports.NpcWorld;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class NpcServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BAKER = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    private final List<String> fired = new ArrayList<>();
    private final List<Details> details = new ArrayList<>();
    private final List<String> changed = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private final FakeHand hand = new FakeHand("Food_Bread", 3);
    private Optional<String> roleInWorld = Optional.of("Baker");

    private final NpcService npcs = new NpcService(
            new NpcWorld() {
                @Override
                public void promptChanged(String role) {
                    changed.add(role + "=" + NpcServiceTest.this.npcs.hint(role).orElse("none"));
                }

                @Override
                public void role(PlayerId player, PlayerId npc, Consumer<String> found) {
                    roleInWorld.ifPresent(found);
                }
            },
            (player, name, amount, more) -> {
                fired.add(name + " " + amount);
                details.add(more);
            },
            (message, error) -> errors.add(message));

    private static final class FakeHand implements NpcService.Hand {
        private final String item;
        private int count;
        private boolean stuck;

        FakeHand(String item, int count) {
            this.item = item;
            this.count = count;
        }

        @Override
        public Optional<String> item() {
            return count == 0 ? Optional.empty() : Optional.of(item);
        }

        @Override
        public int count() {
            return count;
        }

        @Override
        public boolean plain() {
            return true;
        }

        @Override
        public boolean take(int amount) {
            if (stuck) {
                return false;
            }
            count -= amount;
            return true;
        }
    }

    private boolean use() {
        return npcs.use(ANA, BAKER, "Baker", hand);
    }

    private NpcsApi.Handler answering(String name, boolean answer) {
        return use -> {
            asked.add(name);
            return answer;
        };
    }

    @Test
    void aHandlerSeesWhoUsesWhatWithWhatInHand() {
        List<Object> seen = new ArrayList<>();
        npcs.usable("mymod", 0, "baker", "Talk", use -> {
            seen.addAll(List.of(use.player(), use.npc(), use.role(), use.item().orElse(""), use.count(), use.plain()));
            return true;
        });
        assertThat(use()).isTrue();
        assertThat(seen).containsExactly(ANA, BAKER, "Baker", "Food_Bread", 3, true);
        assertThat(fired).containsExactly("use 1", "use:Baker 1");
        assertThat(details).allMatch(new Details(BAKER, "Baker", null, null, "Food_Bread")::equals);
    }

    @Test
    void theHighestPriorityIsAskedFirstAndTheFirstYesEndsIt() {
        npcs.usable("low", 1, "Baker", "Low", answering("low", true));
        npcs.usable("no", 9, "Baker", "No", answering("no", false));
        npcs.usable("yes", 5, "Baker", "Yes", answering("yes", true));
        npcs.usable("other", 99, "Smith", "Other", answering("other", true));
        assertThat(use()).isTrue();
        assertThat(asked).containsExactly("no", "yes");
    }

    @Test
    void ifNobodyDealsWithItTheGameGoesOnAndOnlyThenItCountsAsAUse() {
        npcs.usable("mymod", 0, "Baker", "Talk", answering("no", false));
        assertThat(use()).isFalse();
        assertThat(asked).containsExactly("no");
        assertThat(fired).as("another mod can still stop it").isEmpty();
        npcs.passed(ANA, BAKER, "Baker", hand.item());
        assertThat(fired).containsExactly("use 1", "use:Baker 1");
    }

    @Test
    void aGiftIsWhatWasReallyTaken() {
        npcs.usable(
                "mymod", 0, "Baker", "Give", use -> use.take(3) && use.item().isEmpty() && use.count() == 0);
        assertThat(use()).isTrue();
        assertThat(hand.count).isZero();
        assertThat(fired).containsExactly("give 3", "give:Food_Bread 3", "use 1", "use:Baker 1");
        assertThat(details.get(0)).isEqualTo(new Details(BAKER, "Baker", null, null, "Food_Bread"));
    }

    @Test
    void aFailedTakeGivesNothing() {
        hand.stuck = true;
        npcs.usable("mymod", 0, "Baker", "Give", use -> use.take(1));
        assertThat(use()).isFalse();
        assertThat(fired).isEmpty();
    }

    @Test
    void takingMoreThanIsHeldTakesNothing() {
        npcs.usable("mymod", 0, "Baker", "Give", use -> use.take(4));
        assertThat(use()).isFalse();
        assertThat(hand.count).isEqualTo(3);
        assertThat(fired).isEmpty();
    }

    @Test
    void takingNoneOrFewerIsRefused() {
        npcs.usable("mymod", 0, "Baker", "Give", use -> use.take(0) || use.take(-2));
        assertThat(use()).isFalse();
        assertThat(hand.count).isEqualTo(3);
        assertThat(fired).isEmpty();
    }

    @Test
    void aHandlerThatThrowsCountsAsNoIsLoggedOnceAndWhatItTookIsStillAGift() {
        npcs.usable("bad", 9, "Baker", "Bad", use -> {
            use.take(1);
            throw new NoClassDefFoundError("gone");
        });
        npcs.usable("good", 0, "Baker", "Good", answering("good", true));
        assertThat(use()).isTrue();
        assertThat(use()).isTrue();
        assertThat(asked).containsExactly("good", "good");
        assertThat(errors).singleElement().asString().contains("bad", "Baker");
        assertThat(fired).startsWith("give 1", "give:Food_Bread 1", "use 1");
    }

    @Test
    void nothingCanBeTakenAfterTheAnswerOrFromAnotherThread() {
        List<NpcsApi.Use> kept = new ArrayList<>();
        npcs.usable("mymod", 0, "Baker", "Give", use -> {
            kept.add(use);
            return CompletableFuture.supplyAsync(() -> use.take(1)).join();
        });
        assertThat(use()).isFalse();
        assertThat(kept.get(0).take(1)).isFalse();
        assertThat(hand.count).isEqualTo(3);
        assertThat(fired).isEmpty();
    }

    @Test
    void aHandlerMayWaitForAnotherThreadThatUsesTheApi() {
        npcs.usable(
                "mymod",
                0,
                "Baker",
                "Talk",
                use -> CompletableFuture.supplyAsync(() -> {
                            npcs.usable("mymod", 0, "Smith", "Talk", answering("smith", true));
                            return true;
                        })
                        .join());
        assertThat(use()).isTrue();
    }

    @Test
    void thePromptIsThatOfTheHighestPriorityAndGoesWithTheLast() {
        assertThat(npcs.hint("Baker")).isEmpty();
        Subscription low = npcs.usable("low", 0, "Baker", "Low", answering("low", true));
        Subscription high = npcs.usable("high", 5, "Baker", "High", answering("high", true));
        assertThat(npcs.hint("BAKER")).contains("High");
        high.close();
        high.close();
        low.close();
        assertThat(changed).startsWith("Baker=Low", "Baker=High", "Baker=Low").endsWith("Baker=none");
        assertThat(use()).isFalse();
        assertThat(asked).isEmpty();
    }

    @Test
    void talkingIsFiredOnlyWhenTheNpcIsThere() {
        npcs.talked(ANA, BAKER);
        assertThat(fired).containsExactly("talk 1", "talk:Baker 1");
        assertThat(details.get(0)).isEqualTo(new Details(BAKER, "Baker", null, null, null));
        fired.clear();
        roleInWorld = Optional.empty();
        npcs.talked(ANA, BAKER);
        assertThat(fired).isEmpty();
    }

    @org.junit.jupiter.api.Test
    void onlyOurOwnPromptIsTakenAndARolesOwnIsLeft() {
        org.assertj.core.api.Assertions.assertThat(NpcService.prompting(false, true, false))
                .isEqualTo(NpcService.Prompt.SHOW);
        org.assertj.core.api.Assertions.assertThat(NpcService.prompting(false, false, true))
                .isEqualTo(NpcService.Prompt.TAKE);
        org.assertj.core.api.Assertions.assertThat(NpcService.prompting(false, false, false))
                .isEqualTo(NpcService.Prompt.LEAVE);
        org.assertj.core.api.Assertions.assertThat(NpcService.prompting(true, true, true))
                .isEqualTo(NpcService.Prompt.LEAVE);
    }
}
