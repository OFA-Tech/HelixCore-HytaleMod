package net.ofatech.helixcore.application.action;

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
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Rite;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import org.junit.jupiter.api.Test;

/** A pattern of blocks that works once it is drawn, paid for, and the hour is right. */
class RiteServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private Instant now = Instant.parse("2026-11-30T12:00:00Z");
    private boolean night;
    private final Map<String, Integer> bag = new HashMap<>();
    private final Map<String, String> world = new HashMap<>();
    private final List<String> happened = new ArrayList<>();

    private final Clock clock = new Clock() {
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
    };

    private boolean slipped;

    @Test
    void offeringsThatCannotBeTakenLeaveTheRiteUnworked() {
        RiteService rites = new RiteService(
                TestTables.fresh(),
                items,
                facts,
                (player, actions) -> happened.add("did"),
                (player, signal) -> happened.add(signal),
                clock);
        rites.register(new Rite(
                "pillar",
                "Stone Pillar",
                "Chalk",
                List.of(),
                List.of(),
                List.of(new ItemCost("stone", 2)),
                Optional.empty(),
                Duration.ofSeconds(30),
                List.of(new Action.Xp(10))));
        bag.put("stone", 2);
        slipped = true;

        assertThat(rites.use(ANA, "Chalk", this::at)).isEqualTo("Stone Pillar asks for 2 stone.");
        assertThat(happened).isEmpty();
        slipped = false;
        assertThat(rites.use(ANA, "Chalk", this::at)).isEqualTo("You work Stone Pillar.");
    }

    private final PlayerItems items = new PlayerItems() {
        @Override
        public java.util.Set<String> worn(PlayerId player) {
            return java.util.Set.of();
        }

        @Override
        public Optional<String> held(PlayerId player) {
            return Optional.empty();
        }

        @Override
        public Optional<Stored> takeHeld(PlayerId player) {
            return Optional.empty();
        }

        @Override
        public Optional<String> bag(PlayerId player, int slot) {
            return Optional.empty();
        }

        @Override
        public Optional<Stored> takeBag(PlayerId player, int slot) {
            return Optional.empty();
        }

        @Override
        public boolean give(PlayerId player, Stored item) {
            return false;
        }

        @Override
        public boolean takeAll(PlayerId player, List<net.ofatech.helixcore.domain.model.ability.ItemCost> items) {
            return items.stream().allMatch(item -> count(player, item.itemId()) >= item.count())
                    && items.stream().allMatch(item -> take(player, item.itemId(), item.count()));
        }

        @Override
        public int count(PlayerId player, String itemId) {
            return bag.getOrDefault(itemId, 0);
        }

        @Override
        public boolean take(PlayerId player, String itemId, int count) {
            if (slipped) {
                return false;
            }
            bag.merge(itemId, -count, Integer::sum);
            return true;
        }
    };

    private final PlayerFacts facts = new PlayerFacts() {
        @Override
        public boolean inSunlight(PlayerId player) {
            return false;
        }

        @Override
        public double healthFraction(PlayerId player) {
            return 1;
        }

        @Override
        public boolean night(PlayerId player) {
            return night;
        }
    };

    private String at(int x, int y, int z) {
        return world.getOrDefault(x + "," + y + "," + z, "");
    }

    @Test
    void aRiteWorksOnceItIsDrawnPaidForAndTheHourIsRight() {
        RiteService rites = new RiteService(
                TestTables.fresh(),
                items,
                facts,
                (player, actions) -> happened.add("did " + actions.size()),
                (player, signal) -> happened.add(signal),
                clock);
        rites.register(new Rite(
                "pillar",
                "Stone Pillar",
                "Chalk",
                List.of(new Rite.Ring("Chalk", 2, 4)),
                List.of(new Rite.Point(0, 1, 3, "Candle")),
                List.of(new ItemCost("stone", 2)),
                Optional.of(GeneTrigger.Condition.atNight()),
                Duration.ofSeconds(30),
                List.of(new Action.Xp(10))));

        assertThat(rites.centre("Deco_Chalk_White")).isTrue();
        assertThat(rites.centre("Rock_Stone")).isFalse();
        assertThat(rites.use(ANA, "Rock_Stone", this::at))
                .as("no rite's centre")
                .isEmpty();

        world.put("2,0,0", "Deco_Chalk_White");
        world.put("-2,0,0", "Deco_Chalk_White");
        assertThat(rites.use(ANA, "Deco_Chalk_White", this::at))
                .isEqualTo("Stone Pillar still needs 2 more Chalk 2 block(s) out, Candle at 0 1 3 from the centre.");

        world.put("0,0,2", "Deco_Chalk_Red");
        world.put("1,0,2", "Deco_Chalk_Red");
        world.put("0,1,3", "Deco_Candle");
        assertThat(rites.use(ANA, "Deco_Chalk_White", this::at)).isEqualTo("Stone Pillar cannot be worked now.");
        night = true;
        assertThat(rites.use(ANA, "Deco_Chalk_White", this::at)).isEqualTo("Stone Pillar asks for 2 stone.");
        bag.put("stone", 3);
        assertThat(rites.use(ANA, "Deco_Chalk_White", this::at)).isEqualTo("You work Stone Pillar.");
        assertThat(bag.get("stone")).isEqualTo(1);
        assertThat(happened).containsExactly("did 1", "rite:pillar");

        assertThat(rites.use(ANA, "Deco_Chalk_White", this::at)).startsWith("Stone Pillar can be worked again in");
        assertThat(bag.get("stone")).as("nothing taken while it rests").isEqualTo(1);
    }

    @Test
    void aRiteWhoseSummonWasRefusedGivesTheOfferingsBackAndNeedsNoRest() {
        List<String> given = new ArrayList<>();
        PlayerItems offered = (PlayerItems) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {PlayerItems.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "count" -> 9;
                    case "takeAll" -> true;
                    case "giveAll" -> {
                        given.add(args[1].toString());
                        yield List.of();
                    }
                    default -> null;
                });
        RiteService rites = new RiteService(
                TestTables.fresh(),
                offered,
                facts,
                (player, actions) ->
                        net.ofatech.helixcore.application.Purchase.take().giveBack(),
                (player, signal) -> {},
                clock);
        rites.register(new Rite(
                "pillar",
                "Stone Pillar",
                "Chalk",
                List.of(),
                List.of(),
                List.of(new ItemCost("stone", 2)),
                Optional.empty(),
                Duration.ofSeconds(30),
                List.of(new Action.Summon("wolf"))));

        rites.use(ANA, "Deco_Chalk_White", this::at);
        rites.use(ANA, "Deco_Chalk_White", this::at);

        assertThat(given).hasSize(2).first().asString().contains("stone", "2");
    }

    @Test
    void aRefundedRiteIsNeverCounted() {
        RiteService rites = new RiteService(
                TestTables.fresh(),
                items,
                facts,
                (player, actions) ->
                        net.ofatech.helixcore.application.Purchase.take().giveBack(),
                (player, signal) -> happened.add(signal),
                clock);
        rites.register(new Rite(
                "pillar",
                "Stone Pillar",
                "Chalk",
                List.of(),
                List.of(),
                List.of(),
                Optional.empty(),
                Duration.ofSeconds(30),
                List.of(new Action.Dismiss())));

        rites.use(ANA, "Chalk", this::at);

        assertThat(happened).isEmpty();
    }
}
