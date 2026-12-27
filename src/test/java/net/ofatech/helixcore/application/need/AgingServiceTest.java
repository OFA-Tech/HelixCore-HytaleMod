package net.ofatech.helixcore.application.need;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;
import org.junit.jupiter.api.Test;

/** An age that passes its stages once, grows a trait, pauses or starts over, and is asked for. */
class AgingServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private long today = 10;
    private double vampire = 1;
    private final Map<PlayerId, Aging.State> saved = new HashMap<>();
    private final Map<String, List<Contribution>> carried = new HashMap<>();
    private final List<String> happened = new ArrayList<>();
    private final List<Long> itemLooks = new ArrayList<>();

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("trait")) {
                    return vampire;
                }
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    carried.put((String) args[1], gives);
                }
                return null;
            });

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
            return false;
        }

        @Override
        public long day(PlayerId player) {
            return today;
        }
    };

    private final PlayerItems items = new PlayerItems() {
        @Override
        public boolean takeAll(
                PlayerId player, java.util.List<net.ofatech.helixcore.domain.model.ability.ItemCost> items) {
            return items.stream().allMatch(item -> count(player, item.itemId()) >= item.count())
                    && items.stream().allMatch(item -> take(player, item.itemId(), item.count()));
        }

        @Override
        public java.util.Set<String> worn(PlayerId player) {
            return java.util.Set.of();
        }

        @Override
        public Optional<String> held(PlayerId player) {
            return Optional.empty();
        }

        @Override
        public Optional<net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored> takeHeld(PlayerId player) {
            return Optional.empty();
        }

        @Override
        public Optional<String> bag(PlayerId player, int slot) {
            return Optional.empty();
        }

        @Override
        public Optional<net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored> takeBag(
                PlayerId player, int slot) {
            return Optional.empty();
        }

        @Override
        public boolean give(PlayerId player, net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored item) {
            return false;
        }

        @Override
        public int age(PlayerId player, Map<String, Aging.OfItem> rules, long day) {
            itemLooks.add(day);
            return 0;
        }
    };

    private AgingService service() {
        return new AgingService(
                TestTables.fresh(),
                new StateStore<>() {
                    @Override
                    public Aging.State load(PlayerId player) {
                        return saved.getOrDefault(player, Aging.State.EMPTY);
                    }

                    @Override
                    public void save(PlayerId player, Aging.State state) {
                        saved.put(player, state);
                    }
                },
                powers,
                facts,
                items,
                (player, actions) -> happened.add("did " + actions.size()),
                (player, signal) -> happened.add(signal),
                (player, title, body) -> happened.add("told " + body),
                null,
                Path.of("age-overrides.json"),
                null);
    }

    private static Aging vampireAge(boolean keeps) {
        return new Aging(
                "age",
                "Vampire",
                Optional.empty(),
                keeps,
                List.of(
                        new Aging.Stage("Fledgling", 0, "", List.of(), List.of()),
                        new Aging.Stage(
                                "Elder",
                                100,
                                "You are an elder.",
                                List.of(new TraitBonus("charm", 1)),
                                List.of(new Action.Xp(500)))),
                List.of(new Aging.Growth("strength", 0.01, 0.5), new Aging.Growth("fire", -0.01, -0.3)));
    }

    @Test
    void anAgeGrowsWithTheDaysPassesEachStageOnceAndIsKeptWhileItsTraitIsGone() {
        AgingService aging = service();
        aging.register(vampireAge(true));

        aging.tick(ANA);
        assertThat(aging.age(ANA, "age")).as("it began today").isZero();
        assertThat(happened).containsExactly("aged:age:Fledgling");

        today = 60;
        aging.tick(ANA);
        assertThat(aging.age(ANA, "age")).isEqualTo(50);
        assertThat(carried.get("aging:age"))
                .containsExactly(new TraitBonus("strength", 0.5), new TraitBonus("fire", -0.3));

        today = 110;
        aging.tick(ANA);
        assertThat(happened).endsWith("told You are an elder.", "aged:age:Elder", "did 1");
        assertThat(carried.get("aging:age")).contains(new TraitBonus("charm", 1));
        assertThat(aging.current(ANA)).containsEntry("Vampire", "100 day(s), Elder");

        int before = happened.size();
        AgingService restarted = service();
        restarted.register(vampireAge(true));
        restarted.tick(ANA);
        assertThat(happened).as("a return to the game enters no stage again").hasSize(before);
        assertThat(carried.get("aging:age")).as("but gives what the age gives").hasSize(3);

        restarted.add(ANA, "age", -80);
        assertThat(restarted.age(ANA, "age")).as("a draught of youth").isEqualTo(20);

        vampire = 0;
        restarted.tick(ANA);
        assertThat(carried.get("aging:age")).as("cured: it gives nothing").isEmpty();
        today = 200;
        vampire = 1;
        restarted.tick(ANA);
        assertThat(restarted.age(ANA, "age")).as("kept, and the days went on").isEqualTo(110);
    }

    @Test
    void anAgeThatIsNotKeptStartsOverAndAPlayedDayCountsTimeInTheGame() {
        AgingService aging = service();
        aging.register(vampireAge(false));
        aging.register(new Aging("bond", "Bond", Optional.of(Duration.ofSeconds(3)), true, List.of(), List.of()));

        aging.tick(ANA);
        today = 40;
        aging.tick(ANA);
        assertThat(aging.age(ANA, "age")).isEqualTo(30);
        vampire = 0;
        aging.tick(ANA);
        vampire = 1;
        aging.tick(ANA);
        assertThat(aging.age(ANA, "age")).as("it began again").isZero();

        for (int second = 0; second < 5; second++) {
            aging.tick(ANA);
        }
        assertThat(aging.age(ANA, "bond"))
                .as("seven seconds with it, three to a day; the world's days do not count")
                .isEqualTo(2);
    }

    @Test
    void itemsAreLookedAtEveryTenSecondsAndOnlyWhenSomethingAges() {
        AgingService aging = service();
        for (int second = 0; second < 25; second++) {
            aging.tick(ANA);
        }
        assertThat(itemLooks).as("nothing is registered to age").isEmpty();

        aging.register(new Aging.OfItem("Wine_Young", "Wine_Aged", 30));
        for (int second = 0; second < 25; second++) {
            aging.tick(ANA);
        }
        assertThat(itemLooks).hasSize(2);
    }

    @Test
    void anActionAddsDaysOnlyToAnAgeThatHasBegunAndNeverBelowNothing() {
        AgingService aging = service();
        aging.register(vampireAge(false));
        aging.add(ANA, "age", 30);
        aging.tick(ANA);
        assertThat(aging.age(ANA, "age"))
                .as("not begun when the days were given")
                .isZero();

        aging.add(ANA, "age", 30);
        assertThat(aging.age(ANA, "age")).isEqualTo(30);
        aging.add(ANA, "age", -100);
        assertThat(aging.age(ANA, "age")).isZero();
        aging.add(ANA, "nope", 5);
        assertThat(saved.get(ANA).added()).containsOnlyKeys("age");
    }
}
