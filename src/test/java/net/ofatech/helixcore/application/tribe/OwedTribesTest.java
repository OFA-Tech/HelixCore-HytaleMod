package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.api.TribesApi.People;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.LostStore;
import org.junit.jupiter.api.Test;

class OwedTribesTest {

    private static final Race KOBOLD = new Race("mymod:kobold", "Kobold", Map.of());

    private final List<Race> races = List.of(Race.TRORK, KOBOLD);
    private boolean villages;
    private final List<Camp> camps = new ArrayList<>();
    private TribeRules rules = TribeRules.standard();
    private final Map<String, List<String>> at = new java.util.HashMap<>();
    private final Set<String> names = new java.util.HashSet<>();
    private final List<String> looked = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private List<BlockSpot> players = List.of(new BlockSpot("default", 1000, 70, -1000));

    private final CampKinds kinds = new CampKinds();
    // Null stands for a file that cannot be read.
    private Map<String, Long> filed = Map.of();

    {
        kinds.peoples(id -> races.stream().filter(race -> race.id().equals(id)).findFirst(), () -> races, () -> true);
    }

    private final OwedTribes owed = new OwedTribes(
            kinds,
            new CampStore() {
                @Override
                public List<Camp> load() {
                    return List.copyOf(camps);
                }

                @Override
                public boolean save(Camp camp) {
                    return camps.add(camp);
                }

                @Override
                public boolean delete(UUID id) {
                    return camps.removeIf(camp -> camp.id().equals(id));
                }
            },
            () -> rules,
            () -> villages,
            new NativePlaces() {
                @Override
                public List<String> of(String world) {
                    return at.getOrDefault(world, List.of());
                }

                @Override
                public boolean knows(String name) {
                    return names.contains(name);
                }
            },
            world -> players,
            (kind, world, x, z, answer) -> {
                double away = Math.hypot(x - 1000, z + 1000);
                assertThat(away).isBetween(OwedTribes.NEAREST - 2.0, OwedTribes.FURTHEST + 2.0);
                return looked.add(world + " " + kind);
            },
            new SplittableRandom(1),
            log::add,
            new LostTribes(new LostStore() {
                @Override
                public Optional<Map<String, Long>> load() {
                    return Optional.ofNullable(filed);
                }

                @Override
                public boolean save(Map<String, Long> lost) {
                    filed = lost;
                    return true;
                }
            }));

    private void pass(String world) {
        owed.tick(world, OwedTribes.EVERY);
    }

    private void camp(String kind, String race) {
        camps.add(Camp.founded(UUID.randomUUID(), kind, race, new BlockSpot("default", 0, 70, 0)));
    }

    @Test
    void theRacesWithNoCampAreLookedForInTurnOnceEveryFiveSeconds() {
        owed.tick("default", Duration.ofSeconds(4));
        assertThat(looked).isEmpty();
        owed.tick("default", Duration.ofSeconds(1));
        pass("default");
        pass("default");

        assertThat(looked)
                .containsExactly("default people:mymod:kobold", "default trork", "default people:mymod:kobold");
    }

    @Test
    void theGamesOwnPeopleWaitsForItsVillageWhileVillagesAreOn() {
        villages = true;

        pass("default");
        pass("default");

        assertThat(looked).containsOnly("default people:mymod:kobold");
    }

    @Test
    void aVillageOrACampOfTheRaceIsItsTribe() {
        camp(Camp.VILLAGE, CampKinds.TRORK);
        camp("people:mymod:kobold", "mymod:kobold");

        pass("default");

        assertThat(looked).isEmpty();
    }

    @Test
    void aPeopleWithVillagesIsFoundedOnlyAwayFromTheNormalWorlds() {
        camp(CampKinds.TRORK, CampKinds.TRORK);
        villages = true;
        kinds.registerPeople("mymod:kobold", new People(true, List.of(), "Goblin_"));

        pass("default");
        assertThat(looked).isEmpty();
        villages = false;
        pass("default");
        assertThat(looked).containsExactly("default people:mymod:kobold");

        villages = true;
        kinds.registerPeople("mymod:kobold", new People(true, List.of("mt:mars"), "Goblin_"));
        names.add("mt:mars");
        rules = rules.withWorlds(Set.of("default", "dust"));
        at.put("dust", List.of("mt:mars"));
        // A village in a normal world is not the tribe of a people at home on Mars.
        camp(Camp.VILLAGE, "mymod:kobold");
        pass("dust");
        assertThat(looked).containsExactly("default people:mymod:kobold", "dust people:mymod:kobold");
    }

    @Test
    void aHomeOtherThanTheNormalWorldsWaitsForItsOwnWorld() {
        camp(CampKinds.TRORK, CampKinds.TRORK);
        kinds.registerPeople("mymod:kobold", new People(true, List.of("mt:mars")));
        names.add("mt:mars");
        rules = rules.withWorlds(Set.of("default", "dust"));
        at.put("dust", List.of("mt:phobos", "mt:mars", "mt:sol"));

        pass("default");
        assertThat(looked).isEmpty();

        pass("dust");
        assertThat(looked).containsExactly("dust people:mymod:kobold");
    }

    @Test
    void aHomeTheServerDoesNotKnowMeansTheNormalWorldsAndIsSaidOnce() {
        camp(CampKinds.TRORK, CampKinds.TRORK);
        kinds.registerPeople("mymod:kobold", new People(true, List.of("mt:mars")));
        rules = rules.withWorlds(Set.of("default", "moon"));
        at.put("moon", List.of("multiversaltale:moon", NativePlaces.EARTH));

        pass("moon");
        assertThat(looked).as("a moon of Earth is no normal world").isEmpty();
        pass("default");
        pass("default");

        assertThat(looked).hasSize(2).containsOnly("default people:mymod:kobold");
        assertThat(log).singleElement().asString().contains("mt:mars", "mymod:kobold");
    }

    @Test
    void aNativeWorldWithoutTribesKeepsItsRaceWaitingAndSaysSo() {
        camp(CampKinds.TRORK, CampKinds.TRORK);
        kinds.registerPeople("mymod:kobold", new People(true, List.of("caves")));
        names.add("caves");

        pass("caves");
        pass("caves");

        assertThat(looked).isEmpty();
        assertThat(log).singleElement().asString().contains("mymod:kobold", "caves");
    }

    @Test
    void nothingIsFoundedWithNewCampsOffProgressOffOrNobodyThere() {
        rules = rules.withNewCamps(false);
        pass("default");
        rules = TribeRules.standard().withProgress(false);
        pass("default");
        rules = TribeRules.standard();
        players = List.of();
        pass("default");

        assertThat(looked).isEmpty();
    }

    @Test
    void aTribeThatDiedOutReturnsAfterSevenGameDaysAndARemovedOneNever() {
        camp(CampKinds.TRORK, CampKinds.TRORK);
        var file = new java.util.HashMap<String, Long>();
        LostStore store = new LostStore() {
            @Override
            public Optional<Map<String, Long>> load() {
                return Optional.of(file);
            }

            @Override
            public boolean save(Map<String, Long> lost) {
                file.clear();
                file.putAll(lost);
                return true;
            }
        };
        LostTribes lost = new LostTribes(store);
        lost.today(10);
        lost.diedOut("mymod:kobold");
        lost.removed("mymod:elf");

        lost.today(16);
        assertThat(lost.waits("mymod:kobold")).isTrue();
        lost.today(17);
        assertThat(lost.waits("mymod:kobold")).isFalse();
        assertThat(lost.waits("mymod:elf")).isTrue();
        // What was filed holds after a restart.
        LostTribes again = new LostTribes(store);
        // Until the day is known, nothing that died out returns.
        assertThat(again.waits("mymod:kobold")).isTrue();
        again.today(12);
        assertThat(again.waits("mymod:kobold")).isTrue();
        assertThat(again.waits("mymod:elf")).isTrue();
        assertThat(again.waits("mymod:gnome")).isFalse();
    }

    @Test
    void nothingIsFoundedForARaceThatWaitsOrWhileTheFileCannotBeRead() {
        camp(CampKinds.TRORK, CampKinds.TRORK);
        filed = Map.of("mymod:kobold", -1L);
        pass("default");
        assertThat(looked).isEmpty();
    }
}
