package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.hud.BarView;
import net.ofatech.helixcore.domain.model.hud.SlotView;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.SlotHud;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SlotHudServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final TestClock clock = new TestClock();
    private final Map<PlayerId, PlayerAbilities> saved = new HashMap<>();
    private final AbilityService abilities = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return saved.getOrDefault(player, PlayerAbilities.EMPTY);
                }

                @Override
                public void save(PlayerId player, PlayerAbilities value) {
                    saved.put(player, value);
                }
            },
            new Energy() {
                @Override
                public double available(PlayerId player, String resource) {
                    return 100;
                }

                @Override
                public boolean spend(PlayerId player, String resource, double amount) {
                    return true;
                }
            },
            clock);
    private final List<List<SlotView>> shown = new ArrayList<>();
    private int hidden;
    private final List<List<BarView>> statuses = new ArrayList<>();
    private List<BarView> energy = List.of();
    private final SlotHudService hud = new SlotHudService(
            abilities,
            new SlotHud() {
                @Override
                public void show(PlayerId player, List<SlotView> slots, List<BarView> status) {
                    shown.add(slots);
                    statuses.add(status);
                }

                @Override
                public void hide(PlayerId player) {
                    hidden++;
                }
            },
            (player, slot) -> "key" + slot,
            player -> energy,
            clock);

    @BeforeEach
    void setUp() {
        abilities.register(new Ability("demo:fire-bolt", Activation.PRESS) {
            @Override
            public Duration cooldown(AbilityInstance instance) {
                return Duration.ofMillis(2500);
            }

            @Override
            public double maxMastery() {
                return 10;
            }
        });
        abilities.register(new Ability("demo:aura", Activation.TOGGLE) {
            @Override
            public String displayName() {
                return "Battle Aura";
            }
        });
        abilities.onChange(hud::refresh);
        abilities.grant(ANA, "demo:fire-bolt");
        abilities.grant(ANA, "demo:aura");
        abilities.setSlot(ANA, 1, "demo:fire-bolt");
        abilities.setSlot(ANA, 2, "demo:aura");
    }

    private SlotView last(int slot) {
        return shown.getLast().get(slot - 1);
    }

    @Test
    void aPlayerSeesEverySlotWithItsKeyNameAndState() {
        hud.show(ANA);

        assertThat(shown.getLast()).hasSize(6);
        assertThat(last(1)).isEqualTo(new SlotView(1, "key1", "Fire Bolt", SlotView.State.READY, 0, 0));
        assertThat(last(2).name()).isEqualTo("Battle Aura");
        assertThat(last(3)).isEqualTo(new SlotView(3, "key3", "", SlotView.State.EMPTY, 0, 0));
    }

    @Test
    void usingAnAbilityUpdatesTheHudAtOnce() {
        hud.show(ANA);

        abilities.use(ANA, "demo:fire-bolt");
        abilities.use(ANA, "demo:aura");

        assertThat(last(1)).isEqualTo(new SlotView(1, "key1", "Fire Bolt", SlotView.State.COOLDOWN, 3, 1));
        assertThat(last(2).state()).isEqualTo(SlotView.State.ON);
    }

    @Test
    void theCooldownCountsDownAndNothingIsSentWhileNothingChanges() {
        hud.show(ANA);
        abilities.use(ANA, "demo:fire-bolt");
        int sent = shown.size();

        hud.tick();
        clock.advance(600);
        hud.tick();
        assertThat(shown).hasSize(sent + 1);
        assertThat(last(1).secondsLeft()).isEqualTo(2);

        clock.advance(2000);
        hud.tick();
        assertThat(last(1).state()).isEqualTo(SlotView.State.READY);
    }

    @Test
    void theStatusLineIsSentWhenItChanges() {
        energy = List.of(new BarView("Blood", 20, 20));
        hud.show(ANA);
        int sent = statuses.size();

        hud.tick();
        energy = List.of(new BarView("Blood", 15, 20));
        hud.tick();

        assertThat(statuses).hasSize(sent + 1).endsWith(List.of(new BarView("Blood", 15, 20)));
    }

    @Test
    void aHiddenHudIsRemovedAndNoLongerUpdated() {
        hud.show(ANA);
        int sent = shown.size();

        hud.hide(ANA);
        abilities.use(ANA, "demo:fire-bolt");
        hud.tick();

        assertThat(hidden).isEqualTo(1);
        assertThat(shown).hasSize(sent);
    }

    @Test
    void aSlotWhoseAbilityIsNoLongerRegisteredSaysSo() {
        saved.put(ANA, saved.get(ANA).withGranted("gone:skill").withSlot(4, "gone:skill"));
        abilities.forget(ANA);

        hud.show(ANA);

        assertThat(last(4)).isEqualTo(new SlotView(4, "key4", "gone:skill", SlotView.State.MISSING, 0, 0));
    }

    private static final class TestClock extends Clock {

        private Instant now = Instant.parse("2026-11-28T12:00:00Z");

        void advance(long millis) {
            now = now.plusMillis(millis);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
