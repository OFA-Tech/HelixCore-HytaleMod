package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.creature.CreatureService;
import net.ofatech.helixcore.domain.model.creature.Creature;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling;
import net.ofatech.helixcore.domain.ports.ActorFacts;
import net.ofatech.helixcore.domain.ports.GroupStore;
import net.ofatech.helixcore.infrastructure.persistence.NpcMemory;
import org.junit.jupiter.api.Test;

class GroupAndCreatureTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));
    private static final PlayerId WOLF = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-0000000000aa"));

    /** What each holder's sources give, by holder then source. */
    private final Map<PlayerId, Map<String, List<Contribution>>> given = new HashMap<>();

    private final List<Group> saved = new ArrayList<>();

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    given.computeIfAbsent((PlayerId) args[0], id -> new HashMap<>())
                            .put((String) args[1], gives);
                }
                return null;
            });

    private final GroupStore store = new GroupStore() {
        @Override
        public Collection<Group> load() {
            return List.copyOf(saved);
        }

        @Override
        public void save(Collection<Group> groups) {
            saved.clear();
            saved.addAll(groups);
        }
    };

    private List<Contribution> perks(PlayerId player) {
        return given.getOrDefault(player, Map.of()).getOrDefault("group", List.of());
    }

    @Test
    void membersShareThePerksTheirGroupQualifiesFor() {
        GroupService groups = new GroupService(TestTables.fresh(), store, powers);
        groups.configure(new Leveling(10, 100, 1, 0, 0));
        groups.reward("kill", 50);
        groups.register(new Group.Perk("demo:kin", "Kinship", 1, 2, List.of(new TraitBonus("demo:health", 10))));
        groups.register(new Group.Perk("demo:veterans", "Veterans", 2, 1, List.of(new TraitBonus("demo:strength", 1))));
        groups.load(ANA);
        groups.load(BO);

        assertThat(groups.create(ANA, "x").error().code()).isEqualTo("Group.BadName");
        Group pack = groups.create(ANA, " Night Pack ").value();
        assertThat(pack.name()).isEqualTo("Night Pack");
        assertThat(groups.create(ANA, "Other").error().code()).isEqualTo("Group.AlreadyInOne");
        assertThat(perks(ANA)).as("alone: the perk needs two online").isEmpty();

        assertThat(groups.invite(BO, ANA).error().code()).isEqualTo("Group.NotOwner");
        assertThat(groups.accept(BO).error().code()).isEqualTo("Group.NoInvitation");
        groups.invite(ANA, BO);
        assertThat(groups.accept(BO).isSuccess()).isTrue();

        assertThat(perks(ANA)).containsExactly(new TraitBonus("demo:health", 10));
        assertThat(perks(BO)).containsExactly(new TraitBonus("demo:health", 10));

        // Two kills by any member are 100 experience: level 2 opens the second perk for everyone.
        groups.onSignal(BO, "kill", 2);
        assertThat(groups.level(groups.of(ANA).orElseThrow())).isEqualTo(2);
        assertThat(perks(ANA)).containsExactly(new TraitBonus("demo:health", 10), new TraitBonus("demo:strength", 1));

        groups.forget(BO);
        assertThat(perks(ANA)).as("one online again").containsExactly(new TraitBonus("demo:strength", 1));
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).xp()).isEqualTo(100);
    }

    @Test
    void theOwnerLeavingHandsTheGroupOnAndTheLastMemberEndsIt() {
        GroupService groups = new GroupService(TestTables.fresh(), store, powers);
        groups.register(new Group.Perk("demo:kin", "Kinship", 1, 1, List.of(new TraitBonus("demo:health", 10))));
        groups.load(ANA);
        groups.load(BO);
        groups.create(ANA, "Night Pack");
        groups.invite(ANA, BO);
        groups.accept(BO);
        groups.invite(ANA, CY);
        assertThat(groups.create(BO, "Mine").error().code()).isEqualTo("Group.AlreadyInOne");

        groups.leave(ANA);

        assertThat(perks(ANA)).isEmpty();
        assertThat(groups.of(ANA)).isEmpty();
        assertThat(groups.of(BO).orElseThrow().owner()).isEqualTo(BO.value());
        assertThat(groups.accept(CY).isSuccess())
                .as("an invitation outlives the owner who sent it")
                .isTrue();

        groups.leave(BO);
        groups.leave(CY);
        assertThat(saved).isEmpty();

        // Groups come back from what was saved.
        groups.create(ANA, "Night Pack");
        assertThat(new GroupService(TestTables.fresh(), store, powers).of(ANA)).isPresent();
    }

    @Test
    void aCreatureHoldsWhatItsLevelGivesAndUsesItsAbilitiesWhileItFights() {
        Instant[] now = {Instant.parse("2026-11-29T12:00:00Z")};
        boolean[] fighting = {false};
        double[] health = {1};
        List<String> used = new ArrayList<>();
        List<PlayerId> gone = new ArrayList<>();
        boolean[] onCooldown = {false};
        AbilitiesApi abilities = (AbilitiesApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {AbilitiesApi.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("use")) {
                        return null;
                    }
                    if (onCooldown[0]) {
                        return Result.failure(Error.conflict("Ability.OnCooldown", "wait"));
                    }
                    used.add((String) args[1]);
                    return Result.success(null);
                });
        CreatureService creatures = new CreatureService(
                TestTables.fresh(),
                powers,
                abilities,
                new ActorFacts() {
                    @Override
                    public boolean fighting(PlayerId actor) {
                        return fighting[0];
                    }

                    @Override
                    public double healthFraction(PlayerId actor) {
                        return health[0];
                    }
                },
                new Random(1),
                new Clock() {
                    @Override
                    public Instant instant() {
                        return now[0];
                    }

                    @Override
                    public ZoneId getZone() {
                        return ZoneOffset.UTC;
                    }

                    @Override
                    public Clock withZone(ZoneId zone) {
                        return this;
                    }
                },
                gone::add);
        creatures.register(new Creature(
                "Wolf_Alpha",
                7,
                7,
                List.of(new TraitBonus("demo:strength", 0.5)),
                List.of(new Scaling("demo:health", 0, 8)),
                List.of(
                        new Creature.Tactic("demo:howl", Duration.ofSeconds(10), 1),
                        new Creature.Tactic("demo:frenzy", Duration.ofSeconds(30), 0.3))));

        assertThat(creatures.known("Wolf_Alpha")).isTrue();
        assertThat(creatures.known("Sheep")).isFalse();
        creatures.appeared(WOLF, "Sheep");
        assertThat(creatures.level(WOLF)).isEmpty();
        creatures.appeared(WOLF, "Wolf_Alpha");

        assertThat(creatures.level(WOLF)).hasValue(7);
        assertThat(given.get(WOLF).get("creature"))
                .containsExactly(
                        new TraitBonus("demo:strength", 0.5),
                        new TraitBonus("demo:health", 56),
                        new AbilityGrant("demo:howl"),
                        new AbilityGrant("demo:frenzy"));

        creatures.tick();
        assertThat(used).as("at peace").isEmpty();

        fighting[0] = true;
        onCooldown[0] = true;
        creatures.tick();
        onCooldown[0] = false;
        creatures.tick();
        creatures.tick();
        assertThat(used)
                .as("a refused use does not start the wait; frenzy waits for low health")
                .containsExactly("demo:howl");

        health[0] = 0.2;
        now[0] = now[0].plusSeconds(10);
        creatures.tick();
        assertThat(used).containsExactly("demo:howl", "demo:howl", "demo:frenzy");

        creatures.left(WOLF);
        assertThat(given.get(WOLF).get("creature")).isEmpty();
        assertThat(gone).containsExactly(WOLF);
        assertThat(creatures.level(WOLF)).isEmpty();
    }

    @Test
    void whatAnNpcHoldsNeverReachesThePlayersSavedData() {
        Map<PlayerId, String> players = new HashMap<>();
        boolean[] inWorld = {true};
        NpcMemory<String> store = new NpcMemory<>(
                new net.ofatech.helixcore.domain.ports.StateStore<>() {
                    @Override
                    public String load(PlayerId player) {
                        return players.getOrDefault(player, "nothing");
                    }

                    @Override
                    public void save(PlayerId player, String state) {
                        players.put(player, state);
                    }
                },
                holder -> inWorld[0] && holder.equals(WOLF),
                "empty");

        assertThat(store.load(WOLF)).isEqualTo("empty");
        store.save(WOLF, "rage 5");
        store.save(ANA, "blood 3");
        inWorld[0] = false;
        store.save(WOLF, "rage 9");

        assertThat(store.load(WOLF)).isEqualTo("rage 9");
        assertThat(players).containsExactly(Map.entry(ANA, "blood 3"));
        store.forget(WOLF);
        assertThat(store.load(WOLF)).isEqualTo("nothing");
    }
}
