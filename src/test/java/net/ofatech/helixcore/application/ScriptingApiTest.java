package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.api.ChoicesApi;
import net.ofatech.helixcore.api.EnergiesApi;
import net.ofatech.helixcore.api.FormsApi;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.api.StandingsApi;
import net.ofatech.helixcore.api.TrainingApi;
import net.ofatech.helixcore.api.TravelApi;
import net.ofatech.helixcore.api.UniquesApi;
import net.ofatech.helixcore.api.WeaponsApi;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.genetics.GeneticsService;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.item.WeaponService;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.application.power.FormService;
import net.ofatech.helixcore.application.power.UniqueService;
import net.ofatech.helixcore.application.progress.ChoiceService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.application.progress.StandingService;
import net.ofatech.helixcore.application.progress.TrainingService;
import net.ofatech.helixcore.application.progress.TravelService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.item.Weapon;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Drill;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.GeneticsStore;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;
import net.ofatech.helixcore.domain.ports.StateStore;
import net.ofatech.helixcore.domain.ports.Traveller;
import net.ofatech.helixcore.domain.ports.UniqueStore;
import org.junit.jupiter.api.Test;

/** What the commands do and the screens list, asked through the interfaces other mods get. */
class ScriptingApiTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final PowersApi powers = stub(PowersApi.class);
    private final Map<PlayerId, PlayerAbilities> abilityState = new HashMap<>();
    private String held = "";
    private int scrolls;

    private final AbilityService abilityService = new AbilityService(
            TestTables.fresh(),
            new AbilityStore() {
                @Override
                public PlayerAbilities load(PlayerId player) {
                    return abilityState.getOrDefault(player, PlayerAbilities.EMPTY);
                }

                @Override
                public void save(PlayerId player, PlayerAbilities state) {
                    abilityState.put(player, state);
                }
            },
            stub(Energy.class),
            Clock.systemUTC());

    @Test
    void aScrollIsReadAndCooldownsEnd() {
        abilityService.inventory((PlayerItems) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PlayerItems.class}, (proxy, method, args) -> {
                    if (method.getName().equals("held")) {
                        return held.isEmpty() ? Optional.empty() : Optional.of(held);
                    }
                    if (method.getName().equals("take")) {
                        return scrolls-- > 0;
                    }
                    return method.getReturnType() == boolean.class ? false : Optional.empty();
                }));
        abilityService.register(new Ability("demo:jab", Activation.PRESS) {
            @Override
            public Duration cooldown(AbilityInstance instance) {
                return Duration.ofHours(1);
            }
        });
        abilityService.scroll("Scroll_Of_Jab", "demo:jab");
        AbilitiesApi api = abilityService;

        assertThat(api.read(ANA).error().code()).isEqualTo("Scrolls.None");
        held = "Scroll_Of_Jab";
        scrolls = 1;
        assertThat(api.read(ANA).value().id()).isEqualTo("demo:jab");
        assertThat(scrolls).isZero();

        api.grant(ANA, "demo:jab");
        assertThat(api.use(ANA, "demo:jab").isSuccess()).isTrue();
        assertThat(api.use(ANA, "demo:jab").isSuccess()).isFalse();
        api.refresh(ANA);
        assertThat(api.use(ANA, "demo:jab").isSuccess()).isTrue();
        fullList(api.registered(), "demo:jab", Ability::id);
    }

    @Test
    void aWeaponGainsExperienceAndTheWeaponsAreListed() {
        WeaponService service = new WeaponService(
                TestTables.fresh(),
                memory(Weapon.State.EMPTY),
                powers,
                player -> Optional.empty(),
                stub(Energy.class),
                player -> null,
                (player, title, text) -> {});
        service.register(new Weapon(
                "demo:blade",
                "Blade",
                "Demo_Blade",
                Map.of(),
                List.of(new Weapon.Stage("Sealed", 0, List.of(), List.of(), Optional.empty(), ""))));
        WeaponsApi api = service;

        assertThat(api.grow(ANA, "demo:blade", 30)).isEqualTo(30);
        assertThat(api.grow(ANA, "demo:blade", -50)).isZero();
        assertThat(api.grow(ANA, "demo:none", 5)).isZero();
        fullList(api.registered(), "demo:blade", Weapon::id);
    }

    @Test
    void aGroupIsSelected() {
        GroupService service = new GroupService(
                TestTables.fresh(), new net.ofatech.helixcore.application.group.MemoryGroupStore(), powers);
        service.register(new Group.Type("pack", "Pack", 0, List.of("alpha"), true, true, 0));
        service.register(new Group.Type("party", "Party", 0, List.of("lead"), true, true, 0));
        String party = service.create(ANA, "party", "First").value().id();
        String pack = service.create(ANA, "pack", "Second").value().id();
        GroupsApi api = service;

        assertThat(api.select(ANA, pack).value().id()).isEqualTo(pack);
        assertThat(service.selectedId(ANA)).isEqualTo(pack);
        assertThat(api.select(ANA, party).value().id()).isEqualTo(party);
        assertThat(service.selectedId(ANA)).isEqualTo(party);
        assertThat(api.select(ANA, "g99").error().code()).isEqualTo("Group.NotMember");
    }

    @Test
    void theQuestsAndSkillTreesAreListed() {
        ProgressService service = new ProgressService(
                TestTables.fresh(), memory(SkillTree.State.EMPTY), memory(Quest.State.EMPTY), powers);
        service.register(new Quest("demo:hunt", "Hunt", List.of(new Quest.Task("demo:fed", 1)), 0, List.of()));
        service.register(new SkillTree("demo:tree", "Tree", List.of(), ""));
        ProgressApi api = service;

        fullList(api.registeredQuests(), "demo:hunt", Quest::id);
        fullList(api.trees(), "demo:tree", SkillTree::id);
    }

    @Test
    void theRacesAreListed() {
        GeneticsService service = new GeneticsService(
                TestTables.fresh(),
                stub(GeneticsStore.class),
                powers,
                stub(PlayerFacts.class),
                new Random(1),
                Clock.systemUTC());
        service.register(new Race("demo:human", "Human", Map.of()));
        GeneticsApi api = service;

        fullList(api.races(), "demo:human", Race::id);
    }

    @Test
    void theOptionsPowersPlacesAndFormsAreListed() {
        ChoiceService choices =
                new ChoiceService(TestTables.fresh(), memory(Choice.State.EMPTY), powers, (player, signal) -> {});
        choices.register(new Choice("class", "demo:mage", "Mage", false, List.of()));
        ChoicesApi choicesApi = choices;
        fullList(choicesApi.registered(), "demo:mage", Choice::id);

        UniqueService uniques =
                new UniqueService(TestTables.fresh(), stub(UniqueStore.class), powers, (player, title, body) -> {});
        uniques.register(new Unique("stone", "Stone", List.of(), true));
        UniquesApi uniquesApi = uniques;
        fullList(uniquesApi.registered(), "stone", Unique::id);

        TravelService travel = new TravelService(
                TestTables.fresh(),
                memory(Waypoint.State.EMPTY),
                stub(Traveller.class),
                stub(Energy.class),
                (player, signal) -> {},
                (player, title, text) -> {});
        travel.register(new Waypoint("town", "Town", "", 0, 0, 0, Optional.empty(), false));
        TravelApi travelApi = travel;
        fullList(travelApi.registered(), "town", Waypoint::id);

        FormService forms = new FormService(TestTables.fresh(), powers, (player, signal) -> {}, Clock.systemUTC());
        forms.register(Form.of("demo:wolf", "Wolf", List.of()));
        FormsApi formsApi = forms;
        fullList(formsApi.registered(), "demo:wolf", Form::id);
    }

    @Test
    void theEnergiesStandingsAndDrillsAreListed() {
        EnergyService energies = new EnergyService(
                TestTables.fresh(),
                stub(Energy.class),
                memory(Resource.State.EMPTY),
                (player, energy) -> false,
                (player, energy) -> false,
                Clock.systemUTC());
        energies.register(new Resource("chi", "Chi", 10, 0));
        EnergiesApi energiesApi = energies;
        fullList(energiesApi.registered(), "chi", Resource::id);

        StandingService standings = new StandingService(TestTables.fresh(), memory(Standing.State.EMPTY));
        standings.register(new Standing("fame", "Fame", 0, 10, List.of()));
        StandingsApi standingsApi = standings;
        fullList(standingsApi.registered(), "fame", Standing::id);

        TrainingService training =
                new TrainingService(TestTables.fresh(), energies, powers, (player, signal, amount) -> {});
        training.register(new Drill("my:run", "Run", Drill.Kind.TIMING, 3, 9, Duration.ofSeconds(10), "chi", 2));
        TrainingApi trainingApi = training;
        fullList(trainingApi.drills(), "my:run", Drill::id);
    }

    private static <T> void fullList(Collection<T> list, String id, java.util.function.Function<T, String> ids) {
        assertThat(list).extracting(ids::apply).containsExactly(id);
        assertThatThrownBy(list::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> gives = method.getReturnType();
            if (gives == boolean.class) {
                return false;
            }
            if (gives == double.class) {
                return 1.0;
            }
            if (gives == int.class) {
                return 0;
            }
            if (gives == long.class) {
                return 0L;
            }
            if (gives == Set.class) {
                return Set.of();
            }
            if (gives == List.class) {
                return List.of();
            }
            if (gives == Map.class) {
                return Map.of();
            }
            return gives == Optional.class ? Optional.empty() : null;
        });
    }

    private static <T> StateStore<T> memory(T empty) {
        Map<PlayerId, T> saved = new HashMap<>();
        return new StateStore<>() {
            @Override
            public T load(PlayerId player) {
                return saved.getOrDefault(player, empty);
            }

            @Override
            public void save(PlayerId player, T value) {
                saved.put(player, value);
            }
        };
    }
}
