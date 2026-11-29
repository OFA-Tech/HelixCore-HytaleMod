package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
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
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.summon.SummonService;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Rank;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Routine;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Summoner;
import org.junit.jupiter.api.Test;

/** Levels, choices, the shop, repeating quests and summons: the parts a "system" style mod is built from. */
class SystemServicesTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, List<Contribution>> sources = new HashMap<>();
    private final List<String> signals = new ArrayList<>();
    private Instant now = Instant.parse("2026-11-29T12:00:00Z");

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

    // Only set() matters: it records what each source gives.
    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    sources.put((String) args[1], gives);
                }
                return null;
            });

    private static <T> StateStore<T> memory(T empty) {
        Map<PlayerId, T> saved = new HashMap<>();
        return new StateStore<>() {
            @Override
            public T load(PlayerId player) {
                return saved.getOrDefault(player, empty);
            }

            @Override
            public void save(PlayerId player, T state) {
                saved.put(player, state);
            }
        };
    }

    private final ProgressService progress = new ProgressService(
            memory(SkillTree.State.EMPTY), memory(Quest.State.EMPTY), memory(Routine.State.EMPTY), powers, clock);

    @Test
    void experienceBecomesLevelsThatPayPointsAndFireSignals() {
        LevelService levels = new LevelService(memory(Leveling.State.EMPTY), powers, progress);
        levels.configure(new Leveling(3, 100, 2, 3, 1));
        levels.reward("kill", 60);
        progress.onSignal(levels::onSignal);
        progress.onSignal((player, signal, amount) -> signals.add(signal + " x" + amount));

        progress.signal(ANA, "kill", 1);
        assertThat(levels.of(ANA)).isEqualTo(new Leveling.State(1, 60, 0, Map.of()));

        // 100 for level 2, 200 for level 3: 60 + 300 = 360 reaches level 3, the last one, where experience stops.
        progress.signal(ANA, "kill", 5);

        assertThat(levels.of(ANA)).isEqualTo(new Leveling.State(3, 0, 6, Map.of()));
        assertThat(progress.skills(ANA).points()).isEqualTo(2);
        assertThat(signals).contains("level-up x2", "level:3 x1");
        assertThat(levels.addXp(ANA, 500).level()).isEqualTo(3);
    }

    @Test
    void attributePointsBuyTraitBonusesAndRanksFollowTheLevel() {
        LevelService levels = new LevelService(memory(Leveling.State.EMPTY), powers, progress);
        levels.configure(new Leveling(50, 10, 1, 2, 0));
        levels.register(new Attribute(
                "demo:agility",
                "Agility",
                3,
                List.of(new Scaling("demo:speed", 1, 0.1), new Scaling("demo:dodge", 0, 2))));
        levels.register(new Rank("demo:e", "E", 1, List.of()));
        levels.register(new Rank("demo:d", "D", 3, List.of(new TraitBonus("demo:aura", 1))));

        levels.load(ANA);
        assertThat(sources.get("attributes")).as("no points, no bonus").isEmpty();
        assertThat(levels.rank(ANA).map(Rank::name)).contains("E");
        assertThat(levels.spend(ANA, "demo:agility", 1).error().code()).isEqualTo("Levels.NotEnoughPoints");
        levels.addXp(ANA, 20);

        assertThat(levels.rank(ANA).map(Rank::name)).contains("D");
        assertThat(sources.get("rank")).containsExactly(new TraitBonus("demo:aura", 1));
        assertThat(levels.spend(ANA, "demo:nope", 1).error().code()).isEqualTo("Levels.UnknownAttribute");
        assertThat(levels.spend(ANA, "demo:agility", 3).isSuccess()).isTrue();
        assertThat(sources.get("attributes"))
                .containsExactly(new TraitBonus("demo:speed", 1.3), new TraitBonus("demo:dodge", 6));
        assertThat(levels.spend(ANA, "demo:agility", 1).error().code()).isEqualTo("Levels.AttributeFull");
        assertThat(levels.of(ANA).points()).isEqualTo(1);
    }

    @Test
    void aPlayerHoldsOneOptionPerGroupAndOnlyOnesTheyUnlocked() {
        ChoiceService choices =
                new ChoiceService(memory(Choice.State.EMPTY), powers, (player, signal) -> signals.add(signal));
        choices.register(new Choice("class", "demo:mage", "Mage", true, List.of(new TraitBonus("demo:mana", 50))));
        choices.register(
                new Choice("class", "demo:necromancer", "Necromancer", false, List.of(new TraitBonus("demo:army", 1))));
        choices.register(new Choice("title", "demo:wolf-slayer", "Wolf Slayer", false, List.of()));

        assertThat(choices.choose(ANA, "demo:nope").error().code()).isEqualTo("Choice.Unknown");
        assertThat(choices.choose(ANA, "demo:necromancer").error().code()).isEqualTo("Choice.Locked");
        assertThat(choices.choose(ANA, "demo:mage").isSuccess()).isTrue();
        assertThat(sources.get("choice:class")).containsExactly(new TraitBonus("demo:mana", 50));

        choices.unlock(ANA, "demo:necromancer");
        choices.unlock(ANA, "demo:necromancer");
        choices.choose(ANA, "demo:necromancer");

        assertThat(sources.get("choice:class")).containsExactly(new TraitBonus("demo:army", 1));
        assertThat(choices.of(ANA).active()).containsExactly(Map.entry("class", "demo:necromancer"));
        assertThat(signals).containsExactly("choice:demo:mage", "unlock:demo:necromancer", "choice:demo:necromancer");

        choices.clear(ANA, "class");
        assertThat(sources.get("choice:class")).isEmpty();
        assertThat(choices.of(ANA).unlocked()).containsExactly("demo:necromancer");
    }

    @Test
    void theShopTakesThePriceOnceAndRefusesWhoCannotPay() {
        Resource gold = new Resource("gold", "Gold", 1000, 0).startingEmpty();
        assertThat(gold.amount(Resource.State.EMPTY, now)).isZero();
        Map<String, Double> purse = new HashMap<>(Map.of("gold", 70.0));
        List<List<Action>> ran = new ArrayList<>();
        ShopService shop = new ShopService(
                new Energy() {
                    @Override
                    public double available(PlayerId player, String resource) {
                        return purse.getOrDefault(resource, 0.0);
                    }

                    @Override
                    public void spend(PlayerId player, String resource, double amount) {
                        purse.merge(resource, -amount, Double::sum);
                    }
                },
                (player, actions) -> ran.add(actions),
                (player, signal) -> signals.add(signal));
        List<Action> potion = List.of(new Action.GiveItem("Potion", 1));
        shop.register(new Offer("demo:potion", "Potion", new Cost("gold", 50), potion));

        assertThat(shop.buy(ANA, "demo:nope").error().code()).isEqualTo("Shop.Unknown");
        assertThat(shop.buy(ANA, "demo:potion").isSuccess()).isTrue();
        assertThat(shop.buy(ANA, "demo:potion").error().code()).isEqualTo("Shop.CannotAfford");

        assertThat(purse).containsEntry("gold", 20.0);
        assertThat(ran).containsExactly(potion);
        assertThat(signals).containsExactly("buy:demo:potion");
    }

    @Test
    void aRepeatingQuestComesByItselfAndStartsOverWithAPenaltyForTheUnfinished() {
        List<List<Action>> penalties = new ArrayList<>();
        List<Action> penalty = List.of(new Action.Damage(Action.Target.SELF, 0, 5));
        progress.register(new Quest("demo:daily", "Daily", List.of(new Quest.Task("push-up", 2)), 1, List.of()));
        progress.register(new Routine("demo:daily", Duration.ofHours(24), penalty));
        progress.onPenalty((player, actions) -> penalties.add(actions));
        progress.onSignal((player, signal, amount) -> signals.add(signal));
        progress.load(ANA);

        progress.tick();
        progress.signal(ANA, "push-up", 2);
        assertThat(progress.claim(ANA, "demo:daily").isSuccess()).isTrue();

        now = now.plus(Duration.ofHours(23));
        progress.tick();
        assertThat(progress.quests(ANA).claimed()).contains("demo:daily");

        // A day after it was given: it starts over, and a finished one costs nothing.
        now = now.plus(Duration.ofHours(1));
        progress.tick();
        assertThat(progress.quests(ANA).claimed()).isEmpty();
        assertThat(penalties).isEmpty();
        progress.signal(ANA, "push-up", 1);

        now = now.plus(Duration.ofHours(24));
        progress.tick();

        assertThat(penalties).containsExactly(penalty);
        assertThat(signals).contains("quest:demo:daily", "quest-failed:demo:daily");
        assertThat(progress.quests(ANA).progress().get("demo:daily")).isEmpty();
    }

    @Test
    void aSummonIsCapturedFromAFreshKillOwnedUpToItsMaximumAndCalledOnceEach() {
        Map<String, Integer> out = new HashMap<>();
        SummonService summons = new SummonService(
                new Summoner() {
                    @Override
                    public boolean spawn(PlayerId owner, String summonId, String role) {
                        out.merge(summonId, 1, Integer::sum);
                        return true;
                    }

                    @Override
                    public int active(PlayerId owner, String summonId) {
                        return out.getOrDefault(summonId, 0);
                    }

                    @Override
                    public void dismiss(PlayerId owner) {
                        out.clear();
                    }
                },
                memory(Summon.State.EMPTY),
                (player, signal) -> signals.add(signal),
                clock);
        summons.register(new Summon("demo:shadow-wolf", "Shadow Wolf", "Wolf", Optional.of("Wolf"), 2));

        assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");
        summons.onSignal(ANA, "kill:Sheep");
        assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");
        summons.onSignal(ANA, "kill:Wolf");
        now = now.plusSeconds(31);
        assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");

        summons.onSignal(ANA, "kill:Wolf");
        assertThat(summons.captureRecent(ANA).isSuccess()).isTrue();
        assertThat(summons.captureRecent(ANA).error().code()).isEqualTo("Summon.NothingToCapture");
        assertThat(summons.give(ANA, "demo:shadow-wolf").isSuccess()).isTrue();
        assertThat(summons.give(ANA, "demo:shadow-wolf").error().code()).isEqualTo("Summon.Full");
        assertThat(summons.owned(ANA)).containsExactly(Map.entry("demo:shadow-wolf", 2));
        assertThat(signals).containsExactly("capture:demo:shadow-wolf", "capture:demo:shadow-wolf");

        assertThat(summons.call(ANA, "demo:nope").error().code()).isEqualTo("Summon.Unknown");
        assertThat(summons.call(ANA, "demo:shadow-wolf").isSuccess()).isTrue();
        assertThat(summons.call(ANA, "demo:shadow-wolf").isSuccess()).isTrue();
        assertThat(summons.call(ANA, "demo:shadow-wolf").error().code()).isEqualTo("Summon.NotOwned");
        summons.dismiss(ANA);
        assertThat(summons.call(ANA, "demo:shadow-wolf").isSuccess()).isTrue();
    }
}
