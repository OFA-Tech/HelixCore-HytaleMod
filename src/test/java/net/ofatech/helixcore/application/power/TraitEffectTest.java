package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi.TraitEffect;
import net.ofatech.helixcore.application.Addon;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class TraitEffectTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Deque<Runnable> world = new ArrayDeque<>();
    private final Deque<Runnable> away = new ArrayDeque<>();
    private final List<String> calls = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private boolean inWorld = true;

    private final AbilityStore nothing = new AbilityStore() {
        @Override
        public PlayerAbilities load(PlayerId player) {
            return PlayerAbilities.EMPTY;
        }

        @Override
        public void save(PlayerId player, PlayerAbilities value) {}
    };
    private final Energy free = (Energy) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {Energy.class}, (proxy, method, args) -> 0.0);
    private final PowerService powers = new PowerService(
            TestTables.fresh(),
            new AbilityService(TestTables.fresh(), nothing, free, Clock.systemUTC()),
            (player, values) -> {});

    @BeforeEach
    void start() {
        powers.lasting(
                (holder, work) -> {
                    if (inWorld) {
                        world.add(work);
                    }
                    return inWorld;
                },
                away::add,
                (message, error) -> errors.add(message));
    }

    @Test
    void anInventedTraitIsAppliedWhenItsTotalChangesAndUndoneAtItsBase() {
        powers.effect("mymod", 0, "mymod:gills", noting("gills"));

        give("genes", "mymod:gills", 2);
        assertThat(calls).containsExactly("gills 2.0");
        give("skills", "mymod:gills", 3);
        assertThat(calls).containsExactly("gills 2.0", "gills 5.0");
        give("quests", "mymod:other", 1);
        assertThat(calls).as("another trait changed").hasSize(2);

        powers.set(ANA, "genes", List.of());
        powers.set(ANA, "skills", List.of());
        runAll();
        assertThat(calls).containsExactly("gills 2.0", "gills 5.0", "gills undo");
    }

    @Test
    void anUndoThatTakesLongIsLoggedOnceWhileItStillRuns() throws Exception {
        var release = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CountDownLatch>();
        powers.slowUndo(java.time.Duration.ofMillis(20));
        powers.effect("mymod", 0, "mymod:gills", new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {}

            @Override
            public void undo(PlayerId holder) {
                try {
                    release.get().await();
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
        for (int visit = 0; visit < 2; visit++) {
            release.set(new java.util.concurrent.CountDownLatch(1));
            give("genes", "mymod:gills", 2);
            powers.forget(ANA);
            Thread leaving = new Thread(away.remove());
            leaving.start();
            for (int i = 0; i < 200 && errors.isEmpty(); i++) {
                Thread.sleep(10);
            }
            // Longer than the limit again, so a second warning would have come.
            Thread.sleep(100);
            assertThat(errors).singleElement().asString().contains("mymod").contains("mymod:gills");
            release.get().countDown();
            leaving.join();
        }
    }

    @Test
    void theBaseOfARegisteredTraitIsNoEffect() {
        powers.register(new Trait("mymod:size", Trait.Stacking.MULTIPLY, 1));
        powers.effect("mymod", 0, "mymod:size", noting("size"));

        give("genes", "mymod:other", 1);
        assertThat(calls).isEmpty();
        give("genes", "mymod:size", 2);
        give("genes", "mymod:size", 1);
        assertThat(calls).containsExactly("size 2.0", "size undo");
    }

    @Test
    void twoQuickChangesEndWithTheNewestTotal() {
        powers.effect("mymod", 0, "mymod:gills", noting("gills"));
        powers.set(ANA, "genes", List.of(new TraitBonus("mymod:gills", 1)));
        powers.set(ANA, "genes", List.of(new TraitBonus("mymod:gills", 7)));
        assertThat(calls).as("never outside the world's thread").isEmpty();
        runAll();
        assertThat(calls).containsExactly("gills 7.0");
    }

    @Test
    void enteringAWorldAppliesTheSameValueAgain() {
        powers.effect("mymod", 0, "mymod:gills", noting("gills"));
        inWorld = false;
        give("genes", "mymod:gills", 2);
        assertThat(calls).as("there is no world to do it in yet").isEmpty();

        inWorld = true;
        powers.reapply(ANA);
        runAll();
        powers.reapply(ANA);
        runAll();
        assertThat(calls).containsExactly("gills 2.0", "gills 2.0");

        give("quests", "mymod:other", 1);
        assertThat(calls).as("only once for each world").hasSize(2);
    }

    @Test
    void enteringAWorldWhileAnEffectIsAppliedAppliesItAgainAfterwards() {
        powers.effect("mymod", 0, "mymod:gills", new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {
                calls.add("start");
                if (calls.size() == 1) {
                    powers.reapply(ANA);
                    world.remove().run();
                }
                calls.add("end");
            }

            @Override
            public void undo(PlayerId holder) {}
        });
        give("genes", "mymod:gills", 1);
        assertThat(calls).containsExactly("start", "end", "start", "end");
    }

    @Test
    void nothingIsKeptForAHolderWhoHasNothing() {
        java.util.Map<String, Lasting.Wanted> wanted = new java.util.HashMap<>();
        Lasting lasting = new Lasting(
                holder -> java.util.Map.copyOf(wanted),
                (holder, work) -> {
                    work.run();
                    return true;
                },
                Runnable::run,
                (message, error) -> {});
        lasting.changed(ANA);
        assertThat(lasting.holders()).isEmpty();

        wanted.put("a", new Lasting.Wanted(new Addon("a", (message, error) -> {}), 1, () -> {}, () -> {}));
        lasting.changed(ANA);
        assertThat(lasting.holders()).containsExactly(ANA);
        lasting.left(ANA);
        assertThat(lasting.holders()).isEmpty();
    }

    @Test
    void aHolderWhoLeftIsUndoneAwayFromTheWorldAndOnlyOnce() {
        powers.effect("mymod", 0, "mymod:gills", noting("gills"));
        give("genes", "mymod:gills", 2);
        calls.clear();

        powers.forget(ANA);
        assertThat(world).isEmpty();
        runAll();
        assertThat(calls).containsExactly("gills undo");
        powers.forget(ANA);
        runAll();
        assertThat(calls).hasSize(1);
    }

    @Test
    void whoAlreadyHasTheTraitGetsAnEffectRegisteredLateAndLosesItWhenItIsClosed() {
        give("genes", "mymod:gills", 2);
        Subscription effect = powers.effect("mymod", 0, "mymod:gills", noting("gills"));
        runAll();
        assertThat(calls).containsExactly("gills 2.0");

        effect.close();
        runAll();
        give("genes", "mymod:gills", 9);
        assertThat(calls).containsExactly("gills 2.0", "gills undo");
    }

    @Test
    void onlyTheEffectWithTheHighestPriorityIsUsedAndTheOtherComesBack() {
        powers.effect("one", 0, "mymod:gills", noting("one"));
        give("genes", "mymod:gills", 2);
        Subscription stronger = powers.effect("two", 5, "mymod:gills", noting("two"));
        runAll();
        assertThat(calls).containsExactly("one 2.0", "one undo", "two 2.0");

        stronger.close();
        runAll();
        assertThat(calls).endsWith("two undo", "one 2.0").hasSize(5);
    }

    @Test
    void anEffectThatThrowsIsLoggedOnceAndStopsNobodyElse() {
        powers.effect("broken", 0, "a:broken", new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {
                throw new IllegalStateException("no");
            }

            @Override
            public void undo(PlayerId holder) {
                throw new NoClassDefFoundError("gone");
            }
        });
        powers.effect("mymod", 0, "b:gills", noting("gills"));

        for (int value = 1; value <= 3; value++) {
            powers.set(ANA, "genes", List.of(new TraitBonus("a:broken", value), new TraitBonus("b:gills", value)));
            runAll();
        }
        powers.set(ANA, "genes", List.of());
        runAll();

        assertThat(calls).containsExactly("gills 1.0", "gills 2.0", "gills 3.0", "gills undo");
        assertThat(errors).singleElement().asString().contains("broken").contains("a:broken");
    }

    @Test
    void anEffectMayCallBackFromAnotherThreadAndWaitForIt() {
        powers.effect("mymod", 0, "mymod:gills", new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {
                calls.add("gills " + value);
                if (value < 2) {
                    Thread other =
                            new Thread(() -> powers.set(ANA, "mymod", List.of(new TraitBonus("mymod:gills", 5))));
                    other.start();
                    try {
                        other.join();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }

            @Override
            public void undo(PlayerId holder) {}
        });
        give("genes", "mymod:gills", 1);
        assertThat(calls).containsExactly("gills 1.0", "gills 6.0");
    }

    @Test
    void workFromASecondWorldWaitsForTheFirstAndIsNotLost() {
        // The holder changes worlds while an effect is still being applied in the old one.
        powers.effect("mymod", 0, "mymod:gills", new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {
                calls.add("start " + value);
                if (value == 1) {
                    powers.set(ANA, "genes", List.of(new TraitBonus("mymod:gills", 2)));
                    world.remove().run();
                }
                calls.add("end " + value);
            }

            @Override
            public void undo(PlayerId holder) {}
        });
        give("genes", "mymod:gills", 1);
        assertThat(calls).containsExactly("start 1.0", "end 1.0", "start 2.0", "end 2.0");
    }

    @Test
    void whoIsBackBeforeTheUndoRanStillEndsWithTheEffect() {
        powers.effect("mymod", 0, "mymod:gills", noting("gills"));
        give("genes", "mymod:gills", 2);

        powers.forget(ANA);
        powers.set(ANA, "genes", List.of(new TraitBonus("mymod:gills", 2)));
        world.remove().run();
        assertThat(calls).as("the undo comes first").containsExactly("gills 2.0");
        runAll();
        assertThat(calls).containsExactly("gills 2.0", "gills undo", "gills 2.0");
    }

    @Test
    void whoLeavesWhileAnEffectIsAppliedIsUndoneAfterIt() {
        powers.effect("mymod", 0, "mymod:gills", new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {
                powers.forget(ANA);
                assertThat(away).as("not while it is being applied").isEmpty();
                calls.add("applied");
            }

            @Override
            public void undo(PlayerId holder) {
                calls.add("undone");
            }
        });
        give("genes", "mymod:gills", 1);
        assertThat(calls).containsExactly("applied", "undone");
        assertThat(errors).isEmpty();
    }

    @Test
    void aSlowUndoRunsOnAThreadOfItsOwn() throws InterruptedException {
        var started = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var thread = new java.util.concurrent.atomic.AtomicReference<String>();
        Runnable stop = powers.lasting(
                (holder, work) -> {
                    work.run();
                    return true;
                },
                (message, error) -> errors.add(message));
        powers.effect("mymod", 0, "mymod:gills", new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {}

            @Override
            public void undo(PlayerId holder) {
                thread.set(Thread.currentThread().getName());
                started.countDown();
                try {
                    release.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        powers.set(ANA, "genes", List.of(new TraitBonus("mymod:gills", 1)));

        powers.forget(ANA);

        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(thread.get()).isEqualTo("helixcore-undo");
        release.countDown();
        stop.run();
    }

    @Test
    void anotherThreadMayChangeWhatLastsWhileAnEffectIsApplied() {
        var finished = new java.util.concurrent.atomic.AtomicBoolean();
        powers.effect("mymod", 0, "mymod:gills", new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {
                Thread other = new Thread(() -> powers.forget(ANA));
                other.setDaemon(true);
                other.start();
                try {
                    finished.set(other.join(java.time.Duration.ofSeconds(2)));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            @Override
            public void undo(PlayerId holder) {}
        });

        give("genes", "mymod:gills", 1);

        assertThat(finished).isTrue();
    }

    private void give(String source, String trait, double value) {
        powers.set(ANA, source, List.of(new TraitBonus(trait, value)));
        runAll();
    }

    private void runAll() {
        while (!world.isEmpty() || !away.isEmpty()) {
            (world.isEmpty() ? away : world).remove().run();
        }
    }

    private TraitEffect noting(String name) {
        return new TraitEffect() {
            @Override
            public void apply(PlayerId holder, double value) {
                calls.add(name + " " + value);
            }

            @Override
            public void undo(PlayerId holder) {
                calls.add(name + " undo");
            }
        };
    }
}
