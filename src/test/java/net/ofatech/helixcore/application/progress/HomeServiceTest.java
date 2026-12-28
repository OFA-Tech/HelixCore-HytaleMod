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
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.model.world.Resident;
import net.ofatech.helixcore.domain.ports.HomeStore;
import net.ofatech.helixcore.domain.ports.Places;
import net.ofatech.helixcore.domain.ports.Rooms;
import org.junit.jupiter.api.Test;

/** A house that becomes a home, who lives in it, and the one who needs an invitation to cross its threshold. */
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
    // What the next look at the house finds in or around it.
    private final Map<String, Integer> blocks = new HashMap<>();
    private boolean closed = true;
    private int beds = 1;
    private int roomCount = 1;
    private int saves;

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

    // A room of 5 by 3 by 5 blocks of air; each further room is the same again, 6 blocks east. Wherever in the
    // house the bed stands, the house is the same: it is anchored on a grid of 50 blocks.
    private final Rooms rooms = new Rooms() {
        @Override
        public HomeRules.Room look(String world, int x, int y, int z, HomeRules rules) {
            int baseX = Math.floorDiv(x, 50) * 50;
            int baseZ = Math.floorDiv(z, 50) * 50;
            Set<Long> cells = new HashSet<>();
            for (int room = 0; room < roomCount; room++) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dy = 0; dy <= 2; dy++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            cells.add(Home.key(baseX + room * 6 + dx, y + dy, baseZ + dz));
                        }
                    }
                }
            }
            return new HomeRules.Room(cells, Map.copyOf(blocks), closed, 2 + (roomCount - 1) * 6, roomCount, beds);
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
        return new HomeService(
                TestTables.fresh(),
                new HomeStore() {
                    @Override
                    public Collection<Home> load() {
                        return List.copyOf(saved);
                    }

                    @Override
                    public void save(Collection<Home> all) {
                        saves++;
                        saved.clear();
                        saved.addAll(all);
                    }
                },
                places,
                rooms,
                powers,
                (player, signal) -> {
                    assertThat(net.ofatech.helixcore.application.Locks.held()).isEmpty();
                    signals.add(player.value().toString().substring(35) + " " + signal);
                },
                (player, title, body) -> told.add(title + " " + body),
                flags::contains,
                new java.time.Clock() {
                    @Override
                    public java.time.ZoneId getZone() {
                        return java.time.ZoneOffset.UTC;
                    }

                    @Override
                    public java.time.Clock withZone(java.time.ZoneId zone) {
                        return this;
                    }

                    @Override
                    public java.time.Instant instant() {
                        return now;
                    }
                });
    }

    private java.time.Instant now = java.time.Instant.EPOCH;

    // A look at the homes near Ana, once a second as the game does it.
    private void watchFor(HomeService homes, int seconds) {
        for (int second = 0; second < seconds; second++) {
            now = now.plusSeconds(1);
            homes.watch(ANA);
        }
    }

    @Test
    void aTownspersonWhoseBodyIsOnlyMissingForAWhileIsNotReplaced() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        beds = 2;
        HomeService homes = service();
        homes.register(new Resident("merchant", "Merchant", "Merchant_Role", ""));
        homes.settle(ANA, "world", 100, 64, 100);
        stands.put(ANA, at(100.5, 100.5));
        UUID body = townsfolk.keySet().iterator().next();

        townsfolk.remove(body);
        watchFor(homes, 30);
        assertThat(homes.of(ANA).get(0).residents()).containsEntry("merchant", body.toString());
        assertThat(townsfolk).as("nobody is spawned").isEmpty();

        townsfolk.put(body, "Merchant_Role");
        watchFor(homes, 1);
        townsfolk.remove(body);
        watchFor(homes, 30);
        assertThat(homes.of(ANA).get(0).residents())
                .as("being seen again starts the count anew")
                .containsEntry("merchant", body.toString());

        // Nobody near for a minute: that time does not count.
        now = now.plusSeconds(60);
        watchFor(homes, 30);
        assertThat(townsfolk).isEmpty();

        watchFor(homes, 1);
        assertThat(homes.of(ANA).get(0).residents()).as("the bed is free").isEmpty();
        assertThat(townsfolk).isEmpty();
        watchFor(homes, 1);
        assertThat(townsfolk).hasSize(1);
    }

    @Test
    void everyTownspersonNearAPlayerIsToldOfAtEachLookAndTheHomesAreNotRewritten() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        beds = 3;
        HomeService homes = service();
        List<String> heard = new ArrayList<>();
        homes.townsfolk((resident, role, world, body, name) ->
                heard.add(resident + " " + role + " " + world + " " + body + " " + name));
        String long40 = "Ambrose the Extraordinarily Long Winded!";
        homes.register(new Resident("merchant", long40, "Merchant_Role", ""));
        homes.register(new Resident("wizard", "Wizard", "Wizard_Role", ""));
        homes.settle(ANA, "world", 100, 64, 100);
        stands.put(ANA, at(100.5, 100.5));
        assertThat(told).contains(long40 + " has moved into your home.");
        Map<String, String> living = homes.of(ANA).get(0).residents();
        List<Home> before = List.copyOf(saved);
        int writes = saves;

        // Missing is not dead: the record is made from what the home says.
        townsfolk.remove(UUID.fromString(living.get("wizard")));
        watchFor(homes, 1);
        assertThat(heard)
                .containsExactlyInAnyOrder(
                        "merchant Merchant_Role world " + living.get("merchant") + " " + long40,
                        "wizard Wizard_Role world " + living.get("wizard") + " Wizard");
        assertThat(saved).isEqualTo(before);
        assertThat(saves).isEqualTo(writes);

        heard.clear();
        homes.died(UUID.fromString(living.get("merchant")));
        watchFor(homes, 1);
        assertThat(heard).as("no record is made for the dead").noneMatch(line -> line.startsWith("merchant"));

        // A home read back after the mod that gave a townsperson is gone.
        heard.clear();
        HomeService later = service();
        later.townsfolk((resident, role, world, body, name) -> heard.add(resident));
        watchFor(later, 1);
        assertThat(heard).isEmpty();
    }

    @Test
    void breakingAHomeTellsOfEveryTownspersonWhoLeftIt() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        beds = 3;
        HomeService homes = service();
        List<String> left = new ArrayList<>();
        homes.townspeopleLeft(left::add);
        homes.register(new Resident("merchant", "Merchant", "Merchant_Role", ""));
        homes.register(new Resident("wizard", "Wizard", "Wizard_Role", ""));
        homes.settle(ANA, "world", 100, 64, 100);
        stands.put(ANA, at(100.5, 100.5));
        watchFor(homes, 1);

        homes.unsettle(BO, "world", 100, 64, 100);
        assertThat(left).isEmpty();
        homes.unsettle(ANA, "world", 100, 64, 100);
        assertThat(left).containsExactlyInAnyOrder("merchant", "wizard");

        assertThat(homes.townsperson("merchant")).isEmpty();
        Individual record = new Individual(
                UUID.randomUUID(),
                null,
                null,
                null,
                null,
                null,
                "Merchant_Role",
                null,
                null,
                null,
                null,
                null,
                Map.of(Individual.TOWNSPERSON, "merchant"),
                0,
                null,
                null,
                null);
        homes.townsfolkRecords(resident -> resident.equals("merchant") ? Optional.of(record) : Optional.empty());
        assertThat(homes.townsperson("merchant")).contains(record);
    }

    @Test
    void aTownspersonKnownToHaveDiedFreesTheBedAsSoonAsTheBodyIsGone() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        beds = 2;
        HomeService homes = service();
        homes.register(new Resident("merchant", "Merchant", "Merchant_Role", ""));
        homes.settle(ANA, "world", 100, 64, 100);
        stands.put(ANA, at(100.5, 100.5));
        UUID body = townsfolk.keySet().iterator().next();

        homes.died(body);
        watchFor(homes, 1);
        assertThat(homes.of(ANA).get(0).residents())
                .as("the body still lies there")
                .containsKey("merchant");

        townsfolk.remove(body);
        watchFor(homes, 1);
        assertThat(homes.of(ANA).get(0).residents()).isEmpty();
        watchFor(homes, 1);
        assertThat(townsfolk).hasSize(1);
    }

    private static Home.Spot at(double x, double z) {
        return new Home.Spot("world", x, 64, z);
    }

    @Test
    void aCampKeepsItsDistanceFromEveryHome() {
        HomeService homes = service();
        blocks.put("Furniture_Wood_Door", 1);
        blocks.put("Deco_Wall_Torch", 2);
        assertThat(homes.settle(VLAD, "world", 0, 64, 0).isSuccess()).isTrue();

        assertThat(homes.near("world", 34, 64, 0, 32)).isTrue();
        assertThat(homes.near("world", 35, 64, 0, 32)).isFalse();
        assertThat(homes.near("other", 0, 64, 0, 32)).isFalse();
    }

    @Test
    void aBedMakesAClosedRoomAHomeAndRoomsBehindItsDoorsAreTheSameHouse() {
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
                .as("someone else's bed in her house")
                .isEqualTo("This house is someone else's home.");

        roomCount = 2;
        beds = 2;
        Home grown = homes.settle(ANA, "world", 106, 64, 101).value();
        assertThat(homes.of(ANA))
                .as("a second bed in the house is no second home")
                .hasSize(1);
        assertThat(grown.rooms()).isEqualTo(2);
        assertThat(grown.beds()).isEqualTo(2);
        assertThat(grown.x())
                .as("the house is still named by the bed that made it")
                .isEqualTo(100);
        assertThat(signals).as("and it was made once").hasSize(1);
        stands.put(BO, at(106.5, 100.5));
        assertThat(homes.standing(BO))
                .as("the room behind the door is part of the house")
                .isEqualTo(Home.Standing.UNINVITED);

        assertThat(homes.unsettle(BO, "world", 100, 64, 100)).contains("This home is not yours to take down.");
        assertThat(homes.unsettle(ANA, "world", 106, 64, 101))
                .as("another bed of the house can go")
                .isEmpty();
        assertThat(homes.of(ANA)).hasSize(1);
        assertThat(homes.unsettle(ANA, "world", 100, 64, 100)).isEmpty();
        assertThat(homes.of(ANA)).isEmpty();
    }

    @Test
    void aBreakRefusedAfterUsKeepsTheHome() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        HomeService homes = service();
        homes.settle(ANA, "world", 100, 64, 100);
        List<Runnable> later = new ArrayList<>();
        boolean[] cancelled = {false};

        assertThat(homes.breaking(BO, "world", 100, 64, 100, () -> cancelled[0], later::add))
                .contains("This home is not yours to take down.");
        assertThat(later).isEmpty();

        assertThat(homes.breaking(ANA, "world", 100, 64, 100, () -> cancelled[0], later::add))
                .isEmpty();
        assertThat(homes.of(ANA)).as("others have yet to have their say").hasSize(1);
        cancelled[0] = true; // a claim refuses the break
        later.forEach(Runnable::run);
        assertThat(homes.of(ANA)).hasSize(1);

        later.clear();
        cancelled[0] = false;
        homes.breaking(ANA, "world", 100, 64, 100, () -> cancelled[0], later::add);
        later.forEach(Runnable::run);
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
        assertThat(homes.standing(VLAD)).as("past the wall is not in the house").isEqualTo(Home.Standing.OUTSIDE);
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

    // Adopting asks this: a townsperson is not a wild creature.
    @Test
    void aTownspersonIsToldFromAnyOtherCreature() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        beds = 2;
        HomeService homes = service();
        homes.register(new Resident("merchant", "Merchant", "Merchant_Role", ""));
        homes.settle(ANA, "world", 100, 64, 100);
        UUID merchant = UUID.fromString(homes.of(ANA).get(0).residents().get("merchant"));

        assertThat(homes.isResident(merchant)).isTrue();
        assertThat(homes.isResident(UUID.randomUUID())).isFalse();
    }

    @Test
    void aTownspersonTakesEachBedPastTheOwnersOwnAndWaitsForTheirFlag() {
        blocks.put("Door", 1);
        blocks.put("Torch", 1);
        HomeService homes = service();
        homes.register(new Resident("merchant", "Merchant", "Merchant_Role", ""));
        homes.register(new Resident("wizard", "Wizard", "Wizard_Role", "boss-beaten"));

        homes.settle(ANA, "world", 100, 64, 100);
        assertThat(homes.of(ANA).get(0).residents())
                .as("the only bed is her own")
                .isEmpty();

        beds = 3;
        homes.settle(ANA, "world", 100, 64, 100);
        assertThat(homes.of(ANA).get(0).residents().keySet())
                .as("two beds to spare, but the wizard waits for the boss")
                .containsExactly("merchant");
        assertThat(told).contains("Merchant has moved into your home.");
        assertThat(signals).contains("1 resident:merchant");

        flags.add("boss-beaten");
        stands.put(ANA, at(100.5, 100.5));
        homes.watch(ANA);
        assertThat(homes.of(ANA).get(0).residents().keySet()).containsExactlyInAnyOrder("merchant", "wizard");
        assertThat(townsfolk).containsValues("Merchant_Role", "Wizard_Role");

        // The wizard dies: the bed is free, and since no one else is homeless, the wizard comes again.
        homes.died(UUID.fromString(homes.of(ANA).get(0).residents().get("wizard")));
        townsfolk.values().removeIf("Wizard_Role"::equals);
        homes.watch(ANA);
        assertThat(homes.of(ANA).get(0).residents().keySet())
                .as("the bed is free")
                .containsExactly("merchant");
        homes.watch(ANA);
        assertThat(homes.of(ANA).get(0).residents().keySet()).containsExactlyInAnyOrder("merchant", "wizard");

        assertThat(homes.unsettle(ANA, "world", 100, 64, 100)).isEmpty();
        assertThat(townsfolk).as("they left with the home").isEmpty();
    }

    @Test
    void blocksAreNamedByAWordOfTheirId() {
        assertThat(HomeRules.DEFAULT.isBed("Furniture_Crude_Bed")).isTrue();
        assertThat(HomeRules.DEFAULT.isBed("Rock_Bedrock"))
                .as("bedrock is no bed")
                .isFalse();
        assertThat(HomeRules.DEFAULT.isDoor("Furniture_Ancient_Door")).isTrue();
        assertThat(HomeRules.DEFAULT.isDoor("Furniture_Ancient_Trapdoor"))
                .as("a trapdoor joins no rooms")
                .isFalse();
        assertThat(HomeRules.DEFAULT.withBeds(List.of()).isBed("Furniture_Crude_Bed"))
                .as("homes off")
                .isFalse();
    }

    // Two rooms of two blocks each along x, a door at x=2 between them; anything else is rock.
    private static String house(int x, int y, int z) {
        if (y != 0 || z != 0 || x < 0 || x > 4) {
            return "Rock_Stone";
        }
        return x == 2 ? "Furniture_Crude_Door" : null;
    }

    @Test
    void theRoomsBehindADoorArePartOfTheHouse() {
        var found = net.ofatech.helixcore.domain.model.world.HomeRules.DEFAULT.walk(0, 0, 0, HomeServiceTest::house);

        assertThat(found.closed()).isTrue();
        assertThat(found.rooms()).isEqualTo(2);
        assertThat(found.cells()).hasSize(4);
        assertThat(found.radius()).isEqualTo(4);
        assertThat(found.beds()).isEqualTo(1);
        assertThat(found.blocks()).containsOnly(Map.entry("Rock_Stone", 18), Map.entry("Furniture_Crude_Door", 1));
    }

    @Test
    void aDoorToTheOpenIsTheWayOutAndNotARoom() {
        var found = net.ofatech.helixcore.domain.model.world.HomeRules.DEFAULT.walk(
                0,
                0,
                0,
                (x, y, z) -> x == -1 && y == 0 && z == 0 ? "Furniture_Crude_Door" : x < -1 ? null : house(x, y, z));

        assertThat(found.closed()).isTrue();
        assertThat(found.rooms()).isEqualTo(2);
        assertThat(found.cells()).hasSize(4);
    }

    @Test
    void aBedInTheOpenIsNoHomeAndARoomMayBeExactlyTheLargest() {
        var rules = net.ofatech.helixcore.domain.model.world.HomeRules.DEFAULT;
        assertThat(rules.walk(0, 0, 0, (x, y, z) -> null).closed()).isFalse();
        var two =
                new net.ofatech.helixcore.domain.model.world.HomeRules(rules.beds(), rules.doors(), 1, 2, 1, List.of());
        var small = two.walk(0, 0, 0, HomeServiceTest::house);
        assertThat(small.closed()).isTrue();
        assertThat(small.rooms()).isEqualTo(1);
        assertThat(small.radius()).isEqualTo(1);
        var one =
                new net.ofatech.helixcore.domain.model.world.HomeRules(rules.beds(), rules.doors(), 1, 1, 1, List.of());
        assertThat(one.walk(0, 0, 0, HomeServiceTest::house).closed()).isFalse();
    }

    @Test
    void aModsHouseRulesReplaceTheStandardOnes() {
        HomeService homes = service();
        HomeRules mine = new HomeRules(List.of("mymod:cot"), List.of("Door"), 12, 100, 1, List.of());

        homes.rules(mine);

        assertThat(homes.rules()).isSameAs(mine);
    }
}
