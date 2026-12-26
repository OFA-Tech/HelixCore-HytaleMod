package net.ofatech.helixcore.application.power;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.ports.UniqueStore;
import org.junit.jupiter.api.Test;

/** A power with one holder: claimed, refused to a second, taken by a kill, and kept across a restart. */
class UniqueServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final Unique STONE = new Unique("stone", "Mind Stone", List.of(new TraitBonus("strength", 1)), true);

    private final Map<String, List<UUID>> saved = new HashMap<>();
    private final Map<String, List<Contribution>> carried = new HashMap<>();
    private final List<String> told = new ArrayList<>();

    private final UniqueStore store = new UniqueStore() {
        @Override
        public Map<String, List<UUID>> load() {
            return Map.copyOf(saved);
        }

        @Override
        public void save(Map<String, List<UUID>> holders) {
            saved.clear();
            saved.putAll(holders);
        }
    };

    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (method.getName().equals("set")) {
                    @SuppressWarnings("unchecked")
                    List<Contribution> gives = (List<Contribution>) args[2];
                    carried.put(((PlayerId) args[0]).value() + "|" + args[1], gives);
                }
                return null;
            });

    private UniqueService service() {
        UniqueService uniques = new UniqueService(
                TestTables.fresh(), store, powers, (player, title, body) -> told.add(player.value() + ": " + body));
        uniques.register(STONE);
        return uniques;
    }

    @Test
    void severalHoldItUpToTheLimitAndALowerLimitTakesItFromNobody() {
        PlayerId cy = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));
        UniqueService uniques = service();
        uniques.register(new Unique("stone", "Mind Stone", STONE.gives(), true, 2));

        assertThat(uniques.claim(ANA, "stone").isSuccess()).isTrue();
        assertThat(uniques.claim(BO, "stone").isSuccess()).isTrue();
        var third = uniques.claim(cy, "stone");
        assertThat(third.isSuccess()).isFalse();
        assertThat(third.error().code()).isEqualTo("Uniques.Held");
        assertThat(uniques.holders("stone")).containsExactly(ANA, BO);
        assertThat(uniques.holder("stone")).contains(ANA);
        uniques.onKill(BO, ANA);
        assertThat(uniques.holders("stone"))
                .as("a killer who holds it takes nothing")
                .containsExactly(ANA, BO);

        uniques.register(STONE);
        assertThat(uniques.claim(ANA, "stone").isSuccess()).as("still theirs").isTrue();
        assertThat(uniques.claim(cy, "stone").isSuccess()).isFalse();
        carried.clear();
        uniques.load(BO);
        assertThat(carried.get(BO.value() + "|unique:stone")).hasSize(1);

        uniques.onKill(cy, ANA);
        assertThat(uniques.holders("stone"))
                .as("taken over, over the limit or not")
                .containsExactly(BO, cy);
        assertThat(uniques.release(ANA, "stone")).isFalse();
        assertThat(uniques.release(BO, "stone")).isTrue();
        assertThat(uniques.holders("stone")).containsExactly(cy);
        assertThat(uniques.claim(ANA, "stone").isSuccess()).isFalse();

        uniques.register(new Unique("stone", "Mind Stone", STONE.gives(), true, 2));
        uniques.claim(ANA, "stone");
        assertThat(service().holders("stone")).as("after a restart").containsExactly(cy, ANA);
        assertThat(uniques.release("stone")).isTrue();
        assertThat(uniques.holders("stone")).isEmpty();
        assertThat(saved).isEmpty();
    }

    @Test
    void onlyOneHoldsItUntilItIsTakenOrLetGoAndARestartForgetsNothing() {
        UniqueService uniques = service();

        assertThat(uniques.claim(ANA, "nope").error().code()).isEqualTo("Uniques.Unknown");
        assertThat(uniques.claim(ANA, "stone").isSuccess()).isTrue();
        assertThat(uniques.claim(ANA, "stone").isSuccess())
                .as("claiming what is yours is no error")
                .isTrue();
        assertThat(uniques.claim(BO, "stone").error().code()).isEqualTo("Uniques.Held");
        assertThat(carried.get(ANA.value() + "|unique:stone")).containsExactly(new TraitBonus("strength", 1));

        UniqueService restarted = service();
        assertThat(restarted.holder("stone")).contains(ANA);
        carried.clear();
        restarted.load(ANA);
        assertThat(carried.get(ANA.value() + "|unique:stone"))
                .as("given again on joining")
                .hasSize(1);

        restarted.onKill(ANA, BO);
        assertThat(restarted.holder("stone"))
                .as("killing someone who holds nothing takes nothing")
                .contains(ANA);
        restarted.onKill(BO, ANA);
        assertThat(restarted.holder("stone")).contains(BO);
        assertThat(carried.get(ANA.value() + "|unique:stone")).isEmpty();
        assertThat(carried.get(BO.value() + "|unique:stone")).hasSize(1);

        assertThat(restarted.release("stone")).isTrue();
        assertThat(restarted.release("stone")).isFalse();
        assertThat(saved).isEmpty();
        assertThat(told).last().isEqualTo(BO.value() + ": It is yours no longer.");
    }
}
