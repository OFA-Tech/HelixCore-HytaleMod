package net.ofatech.helixcore.application.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.model.world.Resident;
import net.ofatech.helixcore.domain.ports.HomeStore;
import net.ofatech.helixcore.domain.ports.Places;
import net.ofatech.helixcore.domain.ports.Rooms;
import org.junit.jupiter.api.Test;

/** A room that becomes a home, who lives in it, and the one who needs an invitation to cross its threshold. */
class HomeServiceTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId VLAD = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private final Map<PlayerId, Home.Spot> stands = new HashMap<>();
    private final List<Home> saved = new ArrayList<>();
    private final List<String> signals = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private final Set<String> flags = new HashSet<>();
    private final Map<UUID, String> townsfolk = new HashMap<>();
    // What the next look at the room finds in or around it.
    private final Map<String, Integer> blocks = new HashMap<>();
    private boolean closed = true;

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

    // A room of 5 by 3 by 5 blocks of air around the home block.
    private final Rooms rooms = new Rooms() {
        @Override
        public HomeRules.Room look(String world, int x, int y, int z, int largest) {
            Set<Long> cells = new HashSet<>();
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = 0; dy <= 2; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        cells.add(Home.key(x + dx, y + dy, z + dz));
                    }
                }
            }
            return new HomeRules.Room(cells, Map.copyOf(blocks), closed, 2);
        }

        @Override
        public Optional<UUID> settle(String world, int x, int y, int z, String role) {
            UUID id = UUID.randomUUID();
            townsfolk.put(id, role);
            return Optional.of(id);
        }

        @Override
        public boolean keep(String world, int x, int y, int z, UUID entity, int farthest) {
            return townsfolk.containsKey(entity);
        }

        @Override
        public void dismiss(String world, UUID entity) {
            townsfolk.remove(entity);
        }
    };

    // Only Vlad needs an invitation.
    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] {PowersApi.class},
            (proxy, method, args) ->
                    method.getName().equals("trait") ? (Object) (args[0].equals(VLAD) ? 1.0 : 0.0) : null);

    private HomeService service() {
        HomeService homes = new HomeService(
                new HomeStore() {
                    @Override
                    public Collection<Home> load() {
                        return List.copyOf(saved);
                    }

                    @Override
                    public void save(Collection<Home> all) {
                        saved.clear();
                        saved.addAll(all);
                    }
                },
                places,
                rooms,
                powers,
                (player, signal) -> signals.add(player.value().toString().substring(35) + " " + signal),
                (player, title, body) -> told.add(title + " " + body),
                flags::contains);
        homes.rules(HomeRules.OFF.withMarker("Bed"));
        return homes;
    }

    private static Home.Spot at(double x, double z) {
        return new Home.Spot("world", x, 64, z);
    }

    @Test
    void aRoomIsAHomeOnceItIsClosedAndHasWhatAHomeNeeds() {
        HomeService homes = service();

        closed = false;
        assertThat(homes.settle(ANA, "world", 100, 64, 100).error().description())
                .isEqualTo("This room still needs walls all round, a floor and a roof (it is open somewhere).");
        closed = true;
        assertThat(homes.settle(ANA, "world", 100, 64, 100).error().description())
                .isEqualTo("This room still needs a door, a light.");
        blocks.put("Furniture_Wood_Door", 1);
        blocks.put("Deco_Wall_Torch", 2);
        assertThat(homes.settle(ANA, "world", 100, 64, 100).isSuccess()).isTrue();
        assertThat(signals).containsExactly("1 home:made");
        assertThat(homes.settle(ANA, "world", 100, 64, 100).isSuccess())
                .as("looking again is no new home")
                .isTrue();
        assertThat(signals).hasSize(1);

        assertThat(homes.settle(BO, "world", 100, 64, 100).error().code()).isEqualTo("Homes.Taken");
        assertThat(homes.settle(BO, "world", 101, 64, 100).error().description())
                .as("a second home block in the same room")
                .isEqualTo("This room already has a home block.");
        assertThat(homes.unsettle(BO, "world", 100, 64, 100)).contains("This home is not yours to take down.");
        assertThat(homes.unsettle(ANA, "world", 100, 64, 100)).isEmpty();
        assertThat(homes.of(ANA)).isEmpty();
    }

    @Test
    void theOneWhoNeedsAnInvitationIsPutBackOutsideUntilInvitedIn() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        HomeService homes = service();
        homes.settle(ANA, "world", 100, 64, 100);

        stands.put(BO, at(101.5, 100.5));
        homes.watch(BO);
        assertThat(stands.get(BO)).as("an ordinary player walks in").isEqualTo(at(101.5, 100.5));
        assertThat(homes.standing(BO)).isEqualTo(Home.Standing.UNINVITED);

        stands.put(VLAD, at(110, 100));
        homes.watch(VLAD);
        assertThat(homes.standing(VLAD)).as("past the wall is not in the room").isEqualTo(Home.Standing.OUTSIDE);
        stands.put(VLAD, at(101.5, 100.5));
        homes.watch(VLAD);
        assertThat(stands.get(VLAD)).as("back where he last stood outside").isEqualTo(at(110, 100));
        assertThat(told).contains("Threshold You have not been invited in.");
        assertThat(signals).contains("2 home:refused");

        assertThat(homes.invite(ANA, VLAD, true)).isTrue();
        stands.put(VLAD, at(101.5, 100.5));
        homes.watch(VLAD);
        assertThat(stands.get(VLAD)).as("invited: he stays").isEqualTo(at(101.5, 100.5));
        assertThat(homes.standing(VLAD)).isEqualTo(Home.Standing.GUEST);
        assertThat(signals).contains("2 home:enter");
        stands.put(VLAD, at(120, 100));
        homes.watch(VLAD);
        assertThat(signals).endsWith("2 home:leave");

        HomeService restarted = service();
        assertThat(restarted.of(ANA).get(0).guests())
                .as("the invitation outlives a restart")
                .hasSize(1);
        restarted.invite(ANA, VLAD, false);
        stands.put(VLAD, at(101.5, 100.5));
        restarted.watch(VLAD);
        assertThat(stands.get(VLAD))
                .as("uninvited again, and nowhere remembered outside: put beyond the nearest wall")
                .isEqualTo(at(105, 100.5));
    }

    @Test
    void aTownspersonMovesIntoAHomeThatHasNobodyOneRoomEachAndWaitsForTheirFlag() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        HomeService homes = service();
        homes.register(new Resident("merchant", "Merchant", "Merchant_Role", ""));
        homes.register(new Resident("wizard", "Wizard", "Wizard_Role", "boss-beaten"));

        homes.settle(ANA, "world", 100, 64, 100);
        assertThat(homes.of(ANA).get(0).resident()).isEqualTo("merchant");
        assertThat(told).contains("Merchant has moved into your home.");
        assertThat(signals).contains("1 resident:merchant");

        homes.settle(ANA, "world", 200, 64, 100);
        assertThat(homes.of(ANA).get(1).resident())
                .as("the wizard waits for the boss")
                .isEmpty();
        flags.add("boss-beaten");
        stands.put(ANA, at(200.5, 100.5));
        homes.watch(ANA);
        assertThat(homes.of(ANA).get(1).resident()).isEqualTo("wizard");
        assertThat(townsfolk).containsValues("Merchant_Role", "Wizard_Role");

        // The wizard dies: the room is free, and since no one else is homeless, the wizard comes again.
        townsfolk.values().removeIf("Wizard_Role"::equals);
        homes.watch(ANA);
        assertThat(homes.of(ANA).get(1).resident()).as("the room is free").isEmpty();
        homes.watch(ANA);
        assertThat(homes.of(ANA).get(1).resident()).isEqualTo("wizard");

        assertThat(homes.unsettle(ANA, "world", 100, 64, 100)).isEmpty();
        assertThat(townsfolk).as("the merchant left with the home").doesNotContainValue("Merchant_Role");
    }
}
