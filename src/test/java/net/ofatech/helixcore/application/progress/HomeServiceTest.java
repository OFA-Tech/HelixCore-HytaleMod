package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.HomeStore;
import net.ofatech.helixcore.domain.ports.Places;
import org.junit.jupiter.api.Test;

/** A home, its guests, and the one who needs an invitation to cross its threshold. */
class HomeServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId VLAD = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private final Map<PlayerId, Home.Spot> stands = new HashMap<>();
    private final List<Home> saved = new ArrayList<>();
    private final List<String> signals = new ArrayList<>();
    private final List<String> told = new ArrayList<>();

    private final Places places = new Places() {
        @Override
        public Optional<Home.Spot> where(PlayerId player) {
            return Optional.ofNullable(stands.get(player));
        }

        @Override
        public void move(PlayerId player, Home.Spot to) {
            stands.put(player, to);
        }
    };

    // Only Vlad needs an invitation.
    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] {PowersApi.class},
            (proxy, method, args) ->
                    method.getName().equals("trait") ? (Object) (args[0].equals(VLAD) ? 1.0 : 0.0) : null);

    private HomeService service() {
        return new HomeService(
                new HomeStore() {
                    @Override
                    public Collection<Home> load() {
                        return List.copyOf(saved);
                    }

                    @Override
                    public void save(Collection<Home> homes) {
                        saved.clear();
                        saved.addAll(homes);
                    }
                },
                places,
                powers,
                (player, signal) -> signals.add(player.value().toString().substring(35) + " " + signal),
                (player, title, body) -> told.add(body));
    }

    private static Home.Spot at(double x, double z) {
        return new Home.Spot("world", x, 64, z);
    }

    @Test
    void theOneWhoNeedsAnInvitationIsPutBackOutsideUntilInvitedIn() {
        HomeService homes = service();
        assertThat(homes.claim(ANA, 5).error().code()).as("she is nowhere yet").isEqualTo("Homes.NoPlace");
        stands.put(ANA, at(100, 100));
        assertThat(homes.claim(ANA, 1).error().code()).isEqualTo("Homes.Radius");
        assertThat(homes.claim(ANA, 5).isSuccess()).isTrue();

        stands.put(BO, at(108, 100));
        assertThat(homes.claim(BO, 5).error().code())
                .as("it would reach into hers")
                .isEqualTo("Homes.Taken");
        stands.put(BO, at(102, 100));
        homes.watch(BO);
        assertThat(stands.get(BO)).as("an ordinary player walks in").isEqualTo(at(102, 100));
        assertThat(homes.standing(BO)).isEqualTo(Home.Standing.UNINVITED);

        stands.put(VLAD, at(110, 100));
        homes.watch(VLAD);
        stands.put(VLAD, at(103, 100));
        homes.watch(VLAD);
        assertThat(stands.get(VLAD)).as("back where he last stood outside").isEqualTo(at(110, 100));
        assertThat(told).containsExactly("You have not been invited in.");
        assertThat(signals).contains("2 home:refused");

        assertThat(homes.invite(ANA, VLAD, true)).isTrue();
        stands.put(VLAD, at(103, 100));
        homes.watch(VLAD);
        assertThat(stands.get(VLAD)).as("invited: he stays").isEqualTo(at(103, 100));
        assertThat(homes.standing(VLAD)).isEqualTo(Home.Standing.GUEST);
        assertThat(signals).contains("2 home:enter");

        stands.put(VLAD, at(120, 100));
        homes.watch(VLAD);
        assertThat(signals).endsWith("2 home:leave");

        HomeService restarted = service();
        assertThat(restarted.of(ANA).orElseThrow().guests())
                .as("the invitation outlives a restart")
                .hasSize(1);
        restarted.invite(ANA, VLAD, false);
        stands.put(VLAD, at(104, 100));
        restarted.watch(VLAD);
        assertThat(stands.get(VLAD))
                .as("uninvited again, and nowhere remembered outside: put at the nearest edge")
                .isEqualTo(at(107, 100));
        assertThat(restarted.standing(ANA)).isEqualTo(Home.Standing.OWN);
        assertThat(restarted.release(ANA)).isTrue();
        assertThat(restarted.standing(ANA)).isEqualTo(Home.Standing.OUTSIDE);
    }
}
