package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.hud.WheelSession.Cell;
import net.ofatech.helixcore.application.hud.WheelSession.View;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WheelSessionTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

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
                    return 0;
                }

                @Override
                public boolean spend(PlayerId player, String resource, double amount) {
                    return true;
                }
            },
            Clock.systemUTC());
    private final WheelSession wheel = new WheelSession(ANA, abilities, Clock.systemUTC());

    private void add(String id, Activation activation, String group, long cooldownSeconds) {
        abilities.register(new Ability(id, activation) {
            @Override
            public String group() {
                return group;
            }

            @Override
            public Duration cooldown(AbilityInstance instance) {
                return Duration.ofSeconds(cooldownSeconds);
            }
        });
        abilities.grant(ANA, id);
    }

    private static List<String> labels(View view) {
        return view.cells().stream().map(Cell::label).toList();
    }

    @BeforeEach
    void setUp() {
        add("blood:bite", Activation.PRESS, "", 30);
        add("blood:mist", Activation.TOGGLE, "", 0);
        add("magic:spark", Activation.PRESS, "Spells", 0);
        add("magic:lunge", Activation.PRESS, "Arts", 0);
    }

    @Test
    void aPowerUnderTheMouseShowsInThePanelWithWhatItIsDoing() {
        View open = wheel.view();
        assertThat(open.detail().title()).as("nothing was pointed at yet").isEmpty();
        Cell bite = open.cells().get(2);
        assertThat(bite.ring()).isEqualTo(2);
        assertThat(bite.hover()).isEqualTo("see:blood:bite");
        assertThat(open.cells().get(0).hover()).as("a category opens on hover").isEqualTo("cat:Blood");

        View seen = wheel.act("see:blood:mist");
        assertThat(seen.detail().title()).isEqualTo("Mist");
        assertThat(seen.detail().kind()).isEqualTo("Blood");
        assertThat(seen.detail().how()).startsWith("Toggle");
        assertThat(seen.detail().state()).isEqualTo("Ready");
        assertThat(seen.detail().slot()).isEqualTo("In no slot");

        View on = wheel.act("use:blood:mist");
        assertThat(on.detail().state()).isEqualTo("Switched on");
        assertThat(on.cells().get(3).badge()).isEqualTo("ON");

        wheel.act("use:blood:bite");
        assertThat(wheel.view().cells().get(2).badge()).isEqualTo("30s");
        assertThat(wheel.act("see:blood:bite").detail().state()).isEqualTo("Cooling down, 30s");
    }

    @Test
    void aPowersNameAndDescriptionAreInThePlayersWords() {
        net.ofatech.helixcore.application.Refusals.words((player, text) -> "pt " + text.fallbackText());
        try {
            View seen = wheel.act("see:blood:mist");
            assertThat(seen.detail().title()).isEqualTo("pt Mist");
            assertThat(seen.cells()).anyMatch(cell -> cell.label().contains("pt Mist"));
        } finally {
            net.ofatech.helixcore.application.Refusals.words((player, text) -> text.fallbackText());
        }
    }

    @Test
    void theBuiltInGroupsAreInThePlayersWordsAndAModsOwnAreNot() {
        add("helixcore:leap", Activation.PRESS, "Movement", 0);
        add("helixcore:shove", Activation.PRESS, "Combat", 0);
        add("magic:dash", Activation.PRESS, "Movement", 0);
        net.ofatech.helixcore.application.Refusals.words((player, text) -> "pt " + text.fallbackText());
        try {
            wheel.act("cat:Helixcore");
            assertThat(labels(wheel.view())).contains("pt Movement", "pt Combat");
            assertThat(wheel.act("see:helixcore:leap").detail().kind()).isEqualTo("Helixcore - pt Movement");
            wheel.act("cat:Magic");
            assertThat(labels(wheel.view())).contains("Movement").doesNotContain("pt Movement");
        } finally {
            net.ofatech.helixcore.application.Refusals.words((player, text) -> text.fallbackText());
        }
    }

    @Test
    void theCentreRepeatsTheLastPowerUsedWhereverItIs() {
        assertThat(wheel.view().cells()).as("nothing used yet").noneMatch(cell -> cell.ring() == 3);

        abilities.use(ANA, "magic:spark");
        abilities.use(ANA, "magic:lunge");

        Cell centre = wheel.view().cells().getLast();
        assertThat(centre.ring()).isEqualTo(3);
        assertThat(centre.label()).isEqualTo("Lunge");
        assertThat(centre.action()).isEqualTo("use:magic:lunge");
        assertThat(centre.assign()).isEqualTo("pick:magic:lunge");
        assertThat(centre.x() + centre.width() / 2).isEqualTo(WheelSession.SIZE / 2);
        assertThat(centre.y() + centre.height() / 2).isEqualTo(WheelSession.SIZE / 2);
        // Another category is open, and the panel still tells of it.
        assertThat(wheel.act(centre.hover()).detail().title()).isEqualTo("Lunge");
    }

    @Test
    void aPowerTakenAwayLeavesTheCentreAndNothingSaysItsName() {
        abilities.use(ANA, "magic:spark");
        abilities.revoke(ANA, "magic:spark");

        View open = wheel.view();

        assertThat(open.cells()).noneMatch(cell -> cell.ring() == 3);
        assertThat(labels(open)).noneMatch(label -> label.contains("Spark"));
        assertThat(wheel.act("see:magic:spark").detail().title()).isEmpty();
    }

    @Test
    void aLockedPowerShowsAsLockedWithItsReason() {
        abilities.beforeUse((player, ability) -> ability.id().equals("blood:bite")
                ? java.util.Optional.of("Only at night")
                : java.util.Optional.empty());

        View open = wheel.view();

        assertThat(open.cells().get(2).badge()).isEqualTo("Lock");
        assertThat(wheel.act("see:blood:bite").detail().state()).isEqualTo("Locked: Only at night");
        wheel.act("cat:Magic");
        assertThat(wheel.view().cells())
                .filteredOn(cell -> cell.ring() == 2)
                .allMatch(cell -> cell.badge().isEmpty());
    }

    @Test
    void theModeButtonSwitchesThePowerBeingShown() {
        abilities.register(new Ability("blood:claw", Activation.PRESS) {
            @Override
            public List<String> modes() {
                return List.of("Single", "Chain");
            }
        });
        abilities.grant(ANA, "blood:claw");
        assertThat(wheel.act("see:blood:claw").detail().mode()).isEqualTo("Single");

        View next = wheel.act("mode:blood:claw");

        assertThat(next.detail().mode()).isEqualTo("Chain");
        assertThat(next.info()).isEqualTo("Claw is now in the mode Chain.");
        assertThat(wheel.act("mode:blood:bite").info()).isEqualTo("Bite has only one mode.");
    }

    @Test
    void anEmptyWheelSaysSo() {
        View view = new WheelSession(PlayerId.of(UUID.randomUUID()), abilities, Clock.systemUTC()).view();

        assertThat(view.cells()).isEmpty();
        assertThat(view.info()).isEqualTo("You have no powers yet.");
    }

    @Test
    void theFirstCategoryOpensWithItsPowersAndNoMiddleRingForOneGroup() {
        View view = wheel.view();

        assertThat(labels(view)).containsExactly("Blood", "Magic", "Bite", "Mist [off]");
        assertThat(view.cells().get(0).chosen()).isTrue();
        assertThat(view.cells().get(2).action()).isEqualTo("use:blood:bite");
        assertThat(view.cells().get(2).assign()).isEqualTo("pick:blood:bite");
    }

    @Test
    void aCategoryWithSeveralGroupsShowsTheMiddleRing() {
        View magic = wheel.act("cat:Magic");

        assertThat(labels(magic)).containsExactly("Blood", "Magic", "Arts", "Spells", "Lunge");

        assertThat(labels(wheel.act("grp:Spells"))).containsExactly("Blood", "Magic", "Arts", "Spells", "Spark");
    }

    @Test
    void anInstantPowerClosesTheWheelAndASwitchKeepsItOpen() {
        View mistOn = wheel.act("use:blood:mist");
        assertThat(mistOn.close()).isFalse();
        assertThat(labels(mistOn)).contains("Mist [ON]");
        assertThat(labels(wheel.act("use:blood:mist"))).contains("Mist [off]");

        View bite = wheel.act("use:blood:bite");
        assertThat(bite.close()).isTrue();
        assertThat(labels(wheel.view())).contains("Bite (30s)");

        View again = wheel.act("use:blood:bite");
        assertThat(again.close()).isFalse();
        assertThat(again.info()).isEqualTo("blood:bite is on cooldown.");
    }

    @Test
    void rightClickingAPowerThenASlotPutsItThere() {
        View picking = wheel.act("pick:blood:bite");
        assertThat(picking.picking()).isTrue();
        assertThat(picking.info()).isEqualTo("Pick a slot for Bite.");

        View put = wheel.act("put:3");

        assertThat(put.picking()).isFalse();
        assertThat(put.info()).isEqualTo("Bite is in slot 3.");
        assertThat(labels(put)).contains("3. Bite");
        assertThat(abilities.of(ANA).slots()).isEqualTo(Map.of(3, "blood:bite"));

        assertThat(wheel.act("put:4").picking())
                .as("a slot click with nothing picked does nothing")
                .isFalse();
        assertThat(abilities.of(ANA).slots()).hasSize(1);
        wheel.act("pick:blood:mist");
        assertThat(wheel.act("cancel").picking()).isFalse();
    }

    @Test
    void aLongGroupIsPagedTwelveAtATimeAndPagesWrapAround() {
        for (int number = 1; number <= 14; number++) {
            add("many:power-" + (char) ('a' + number - 1), Activation.PRESS, "", 0);
        }

        View first = wheel.act("cat:Many");
        assertThat(first.pages()).isEqualTo(2);
        assertThat(first.cells().stream().filter(cell -> cell.action().startsWith("use:")))
                .hasSize(12);

        View second = wheel.act("page:1");
        assertThat(labels(second)).contains("Power M", "Power N").doesNotContain("Power A");

        assertThat(labels(wheel.act("page:1"))).contains("Power A");
        assertThat(labels(wheel.act("page:-1"))).contains("Power N");
    }

    @Test
    void cellsOfARingSitEvenlyAroundTheCentreStartingAtTheTop() {
        View view = wheel.view();
        Cell blood = view.cells().get(0);
        Cell magic = view.cells().get(1);
        int centre = WheelSession.SIZE / 2;

        assertThat(blood.x() + blood.width() / 2).isEqualTo(centre);
        assertThat(blood.y()).isLessThan(centre);
        assertThat(magic.x() + magic.width() / 2).isEqualTo(centre);
        assertThat(magic.y()).isGreaterThan(centre);
        assertThat(view.cells())
                .allSatisfy(cell -> assertThat(cell.x()).isBetween(0, WheelSession.SIZE - cell.width()))
                .allSatisfy(cell -> assertThat(cell.y()).isBetween(0, WheelSession.SIZE - cell.height()));
    }
}
