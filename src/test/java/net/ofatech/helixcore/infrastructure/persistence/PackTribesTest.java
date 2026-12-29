package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.api.TribesApi;
import net.ofatech.helixcore.application.tribe.CampKinds;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.tribe.HutDesign;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TribeRank;
import org.junit.jupiter.api.Test;

/** Kinds of camp in a pack file. */
class PackTribesTest {

    private static final String KOBOLD = "mypack:kobold";
    private static final String DIGGER = """
            {"id": "digger", "name": "Digger", "rights": ["CUT", "build", "PLANT"]}""";
    private static final String BOSS = """
            {"id": "boss", "name": "Boss", "holders": 1, "rights": ["LEAD"], "merit": 20,
             "servedHours": 48, "pace": 0.1}""";
    private static final String OAK = """
            {"sapling": "Plant_Sapling_Oak", "woods": ["Wood_Oak_Trunk"], "leaves": ["Plant_Leaves_Oak"]}""";

    private final CampKinds kinds = new CampKinds();
    private final net.ofatech.helixcore.application.tribe.CampLooks looks =
            new net.ofatech.helixcore.application.tribe.CampLooks(
                    role -> true, prefab -> java.util.Optional.empty(), List::of, (message, cause) -> {});
    // Whether the kind was there each time a pack changed it.
    private final List<Boolean> there = new java.util.ArrayList<>();

    private final HelixCoreApi api = (HelixCoreApi) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] {HelixCoreApi.class},
            (proxy, method, args) -> method.getName().equals("tribes") ? tribes() : null);
    private final JsonPacks packs = new JsonPacks(api);

    @SuppressWarnings("unchecked")
    private TribesApi tribes() {
        return (TribesApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {TribesApi.class}, (proxy, method, args) -> {
                    there.add(kinds.has((String) args[0]));
                    if (method.getName().equals("newLand")) {
                        return kinds.newLand((String) args[0], (boolean) args[1]);
                    }
                    if (method.getName().equals("registerHuts") && args.length == 3) {
                        return looks.learning(
                                (String) args[0],
                                (List<net.ofatech.helixcore.domain.model.tribe.HutDesign>) args[1],
                                (String) args[2]);
                    }
                    if (method.getName().equals("registerHuts")) {
                        return looks.learning(
                                (String) args[0],
                                (double) args[1],
                                (List<net.ofatech.helixcore.domain.model.tribe.HutDesign>) args[2],
                                (String) args[3]);
                    }
                    if (method.getName().equals("registerPeople")) {
                        return kinds.registerPeople((String) args[0], (TribesApi.People) args[1]);
                    }
                    if (method.getName().equals("registerLook")) {
                        return looks.register((String) args[0], (String) args[1], (String) args[2], (String) args[3]);
                    }
                    return method.getName().equals("replace")
                            ? kinds.replace(
                                    (String) args[0], (Ranks) args[1], (List<TreeKind>) args[2], (String) args[3])
                            : kinds.register(
                                    (String) args[0], (Ranks) args[1], (List<TreeKind>) args[2], (String) args[3]);
                });
    }

    private static String kind(String id, String ranks) {
        return "{\"id\": \"" + id + "\", \"ranks\": [" + ranks + "], \"trees\": [" + OAK + "]}";
    }

    private List<String> load(String... entries) {
        return packs.load("a.json", "{\"tribes\": [" + String.join(",", entries) + "]}");
    }

    @Test
    void aPackAddsAKindWithItsRanksAndTrees() {
        assertThat(load(kind(KOBOLD, DIGGER + "," + BOSS))).isEmpty();

        assertThat(kinds.has(KOBOLD)).isTrue();
        TribeRank boss = kinds.ranks(KOBOLD).ranks().getLast();
        assertThat(boss.id()).isEqualTo("boss");
        assertThat(boss.holders()).isEqualTo(1);
        assertThat(boss.merit()).isEqualTo(20);
        assertThat(boss.served()).isEqualTo(Duration.ofHours(48));
        assertThat(boss.pace()).isEqualTo(0.1);
        assertThat(kinds.ranks(KOBOLD).ranks().getFirst().rights())
                .containsExactlyInAnyOrder(TribeRank.Right.CUT, TribeRank.Right.BUILD, TribeRank.Right.PLANT);
        assertThat(kinds.trees(KOBOLD)).singleElement().satisfies(tree -> {
            assertThat(tree.sapling()).isEqualTo("Plant_Sapling_Oak");
            assertThat(tree.woods()).containsExactly("Wood_Oak_Trunk");
            assertThat(tree.leaves()).containsExactly("Plant_Leaves_Oak");
        });
    }

    @Test
    void aPackLoadedAgainNeverLeavesItsCampsWithoutTheKind() {
        load(kind(KOBOLD, DIGGER + "," + BOSS));
        load(kind(KOBOLD, DIGGER + "," + BOSS));

        assertThat(there).containsExactly(false, true);
        assertThat(kinds.has(KOBOLD)).isTrue();
    }

    @Test
    void closingAReplacedKindLeavesTheNewOneAndTheBuiltInOneStays() {
        Ranks ranks = Ranks.standard();
        var old = kinds.register(KOBOLD, ranks, List.of());
        kinds.replace(KOBOLD, ranks, List.of());
        old.close();

        assertThat(kinds.has(KOBOLD)).isTrue();
        assertThatThrownBy(() -> kinds.replace(CampKinds.TRORK, ranks, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aKindFoundsOnNewLandOnlyWhenItsPackAsks() {
        load(kind(KOBOLD, DIGGER + "," + BOSS));
        assertThat(kinds.onNewLand()).containsExactly(CampKinds.TRORK);

        load(kind(KOBOLD, DIGGER + "," + BOSS).replaceFirst("\\{", "{\"newLand\": true, "));
        assertThat(kinds.onNewLand()).containsExactly(CampKinds.TRORK, KOBOLD);

        load(kind(KOBOLD, DIGGER + "," + BOSS));
        assertThat(kinds.onNewLand()).containsExactly(CampKinds.TRORK);
    }

    @Test
    void aKindNamesItsRaceAndAPackGivesTheRaceItsBody() {
        load(kind(KOBOLD, DIGGER + "," + BOSS).replaceFirst("\\{", "{\"race\": \"mypack:kobold\", "));
        assertThat(kinds.race(KOBOLD)).isEqualTo("mypack:kobold");

        packs.load("looks.json", "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"body\": \"Kobold\"}]}");
        assertThat(looks.role("mypack:kobold")).isEqualTo("Kobold");
        assertThat(looks.prefab("mypack:kobold")).isEqualTo("");
    }

    @Test
    void aPackNamesWhereARacesPeopleIsAtHomeOrThatItHasNone() {
        Race kobold = new Race("mypack:kobold", "Kobold", Map.of());
        kinds.peoples(id -> Optional.of(kobold), () -> List.of(kobold), () -> true);

        packs.load("home.json", "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"home\": [\"mt:mars\"]}]}");
        assertThat(kinds.tribes())
                .contains(new CampKinds.Tribe("mypack:kobold", "people:mypack:kobold", List.of("mt:mars"), ""));

        packs.load("own.json", "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"villages\": \"Kobold_\"}]}");
        assertThat(kinds.villageRace("Kobold_Miner")).contains("mypack:kobold");

        packs.load("none.json", "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"counterpart\": false}]}");
        assertThat(kinds.tribes()).noneMatch(tribe -> tribe.race().equals("mypack:kobold"));
    }

    @Test
    void aPackSaysWhetherNewLandRaisesMoreOfARace() {
        Race kobold = new Race("mypack:kobold", "Kobold", Map.of());
        kinds.peoples(id -> Optional.of(kobold), () -> List.of(kobold), () -> true);

        packs.load("few.json", "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"newLand\": false}]}");
        assertThat(kinds.onNewLand(tribe -> true, 0, 7, "default")).containsExactly(CampKinds.TRORK);

        packs.load(
                "more.json",
                "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"newLand\": true, \"counterpart\": true}]}");
        assertThat(kinds.onNewLand(tribe -> true, 0, 7, "default"))
                .containsExactly(CampKinds.TRORK, "people:mypack:kobold");
    }

    @Test
    void aWrongEntryIsNamedByFileAndPlaceAndTheOthersStillLoad() {
        List<String> problems = load(
                kind("mypack:a", DIGGER.replace("\"PLANT\"", "\"FLY\"") + "," + BOSS),
                kind("mypack:b", DIGGER),
                kind("trork", DIGGER + "," + BOSS),
                kind(KOBOLD, DIGGER + "," + BOSS));

        assertThat(problems).hasSize(3);
        assertThat(problems.get(0)).startsWith("a.json: tribes[0]: ").contains("FLY");
        assertThat(problems.get(1)).startsWith("a.json: tribes[1]: ").contains("chief");
        assertThat(problems.get(2)).startsWith("a.json: tribes[2]: ").contains("exists already");
        assertThat(kinds.has(KOBOLD)).isTrue();
        assertThat(kinds.has("mypack:a")).isFalse();
    }

    @Test
    void loadingAPackAgainReplacesItsKindAndAWrongEntryLeavesTheOldOne() {
        load(kind(KOBOLD, DIGGER + "," + BOSS));

        assertThat(load(kind(KOBOLD, DIGGER + "," + BOSS.replace("20", "30")))).isEmpty();
        assertThat(kinds.ranks(KOBOLD).ranks().getLast().merit()).isEqualTo(30);

        assertThat(load(kind(KOBOLD, DIGGER))).hasSize(1);
        assertThat(kinds.ranks(KOBOLD).ranks().getLast().merit()).isEqualTo(30);
    }

    @Test
    void aPackGivesARaceItsBiggerHutsAndLearningSpeed() {
        assertThat(packs.load(
                        "looks.json",
                        "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"learningSpeed\": 2, \"huts\": ["
                                + "{\"prefab\": \"Hall\", \"knowledge\": 40, \"beds\": 7}]}]}"))
                .isEmpty();

        assertThat(looks.designs("mypack:kobold")).containsExactly(new HutDesign("Hall", 40, 7));
        assertThat(looks.speed("mypack:kobold", 0)).isEqualTo(2);
    }

    @Test
    void aWrongBiggerHutIsNamed() {
        assertThat(packs.load(
                        "looks.json",
                        "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"huts\": [{\"prefab\": \"Hall\","
                                + " \"knowledge\": -1, \"beds\": 7}]}]}"))
                .singleElement()
                .asString()
                .startsWith("looks.json: campRaces[0]: ");
        assertThat(looks.designs("mypack:kobold")).isEmpty();
    }

    @Test
    void onlyAPackThatSetsNoSpeedLeavesItToTheRacesTraits() {
        looks.aptitudes(
                race -> new net.ofatech.helixcore.domain.model.genetics.RaceGifts(List.of(), false),
                gives -> java.util.Map.of(net.ofatech.helixcore.application.tribe.CampLooks.LEARNING_TRAIT, 1.5));
        packs.load(
                "a.json",
                "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"huts\": "
                        + "[{\"prefab\": \"Hall\", \"knowledge\": 40, \"beds\": 6}]}]}");
        assertThat(looks.speed(KOBOLD, 0)).isEqualTo(1.5);

        packs.load("a.json", "{\"campRaces\": [{\"id\": \"mypack:kobold\", \"learningSpeed\": 1}]}");
        assertThat(looks.speed(KOBOLD, 0)).isEqualTo(1);
    }
}
