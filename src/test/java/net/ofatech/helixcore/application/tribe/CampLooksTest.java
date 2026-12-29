package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.helixcore.domain.model.tribe.HutDesign;
import net.ofatech.helixcore.domain.model.tribe.Piece;
import org.junit.jupiter.api.Test;

class CampLooksTest {

    private static final String KOBOLD = "mypack:kobold";
    private static final String BODY = "Kobold";
    private static final String HOUSE = "Npc/Kobold/House.prefab.json";
    private static final List<Piece> TENT = List.of(new Piece(0, 0, 0, "Wood_Oak_Trunk", 0));
    private static final List<Piece> BURROW = List.of(new Piece(9, 0, 0, "Wood_Oak_Trunk", 0));

    private final List<String> roles = new ArrayList<>(List.of(BODY));
    private final Map<String, List<Piece>> prefabs = new HashMap<>(Map.of(HOUSE, BURROW));
    private final List<String> reported = new ArrayList<>();
    private int lookups;
    private boolean booted = true;
    private final CampLooks looks = new CampLooks(
            roles::contains,
            prefab -> {
                lookups++;
                return Optional.ofNullable(prefabs.get(prefab));
            },
            () -> TENT,
            (message, cause) -> reported.add(message),
            () -> booted);

    @Test
    void aPrefabIsLookedUpOnceWhetherItIsThereOrNotUntilALookIsRegisteredAgain() {
        looks.register(KOBOLD, null, "Late.prefab.json", "kobolds.json");
        for (int i = 0; i < 3; i++) {
            looks.prefab(KOBOLD);
            looks.design("Late.prefab.json");
        }
        assertThat(lookups).isEqualTo(1);

        prefabs.put("Late.prefab.json", BURROW);
        looks.register(KOBOLD, null, "Late.prefab.json", "kobolds.json");

        assertThat(looks.prefab(KOBOLD)).isEqualTo("Late.prefab.json");
        looks.prefab(KOBOLD);
        assertThat(lookups).isEqualTo(2);
    }

    @Test
    void whatIsMissingBeforeTheServerHasBootedIsNotRememberedOrReported() {
        booted = false;
        looks.register(KOBOLD, "Late", "Late.prefab.json", "kobolds.json");
        looks.role(KOBOLD);
        looks.prefab(KOBOLD);
        assertThat(reported).isEmpty();

        booted = true;
        roles.add("Late");
        prefabs.put("Late.prefab.json", BURROW);

        assertThat(looks.role(KOBOLD)).isEqualTo("Late");
        assertThat(looks.prefab(KOBOLD)).isEqualTo("Late.prefab.json");
    }

    @Test
    void aRaceGivesItsOwnBodyAndHut() {
        looks.register(KOBOLD, BODY, HOUSE, "kobolds.json");

        assertThat(looks.role(KOBOLD)).isEqualTo(BODY);
        assertThat(looks.prefab(KOBOLD)).isEqualTo(HOUSE);
        assertThat(looks.design(HOUSE)).contains(BURROW);
        assertThat(reported).isEmpty();
    }

    @Test
    void whatIsNotGivenStaysTrork() {
        looks.register(KOBOLD, null, null, "kobolds.json");

        assertThat(looks.role(KOBOLD)).isEqualTo("Trork_Unarmed");
        assertThat(looks.prefab(KOBOLD)).isEqualTo(CampLooks.TENT);
        assertThat(looks.role("nobody:known")).isEqualTo("Trork_Unarmed");
        assertThat(looks.design(CampLooks.TENT)).contains(TENT);
        assertThat(reported).isEmpty();
    }

    @Test
    void aRaceWithNoRoleOfItsOwnIsMadeOfPeopleAndTheTrorkIsNot() {
        roles.add(PersonLook.ROLE);
        looks.people(race -> true);

        assertThat(looks.role(KOBOLD)).isEqualTo(PersonLook.ROLE);
        assertThat(looks.role(CampKinds.TRORK)).isEqualTo("Trork_Unarmed");

        looks.register(KOBOLD, BODY, null, "kobolds.json");
        assertThat(looks.role(KOBOLD)).isEqualTo(BODY);
    }

    @Test
    void aBodyOrPrefabTheGameLacksIsReportedOnceWithItsPackAndFallsBack() {
        looks.register(KOBOLD, "Nope", "Nope.prefab.json", "kobolds.json");

        for (int i = 0; i < 3; i++) {
            assertThat(looks.role(KOBOLD)).isEqualTo("Trork_Unarmed");
            assertThat(looks.prefab(KOBOLD)).isEqualTo(CampLooks.TENT);
        }
        assertThat(reported).hasSize(2).allMatch(said -> said.contains("kobolds.json"));
    }

    @Test
    void aPrefabTooWideForAPlotFallsBack() {
        prefabs.put(HOUSE, List.of(new Piece(CampLooks.WIDEST + 1, 0, 0, "Wood_Oak_Trunk", 0)));
        looks.register(KOBOLD, BODY, HOUSE, "kobolds.json");

        assertThat(looks.prefab(KOBOLD)).isEqualTo(CampLooks.TENT);
        assertThat(looks.design(HOUSE)).isEmpty();
        assertThat(reported).hasSize(1);
    }

    @Test
    void theLaterOneWinsAndClosingTheEarlierLeavesIt() {
        var first = looks.register(KOBOLD, null, null, "a.json");
        var second = looks.register(KOBOLD, BODY, null, "b.json");
        first.close();

        assertThat(looks.role(KOBOLD)).isEqualTo(BODY);
        second.close();
        assertThat(looks.role(KOBOLD)).isEqualTo("Trork_Unarmed");
    }

    @Test
    void theBuiltInRaceKeepsItsLook() {
        assertThatThrownBy(() -> looks.register(CampKinds.TRORK, BODY, null, "a.json"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRaceLearnsBiggerHutsAndGetsFasterWithEachOne() {
        CampLooks looks = new CampLooks(
                role -> true,
                prefab -> prefab.equals("Gone") ? Optional.empty() : Optional.of(TENT),
                () -> TENT,
                (message, cause) -> {});
        looks.learning(
                "mypack:kobold",
                2,
                List.of(new HutDesign("Hall", 50, 8), new HutDesign("House", 10, 6), new HutDesign("Gone", 60, 9)),
                "mypack");

        assertThat(looks.designs("mypack:kobold"))
                .extracting(HutDesign::prefab)
                .containsExactly("House", "Hall", "Gone");
        assertThat(looks.prefab("mypack:kobold", 9)).isEqualTo(CampLooks.TENT);
        assertThat(looks.prefab("mypack:kobold", 10)).isEqualTo("House");
        assertThat(looks.prefab("mypack:kobold", 1000)).isEqualTo("Hall");
        assertThat(looks.speed("mypack:kobold", 9)).isEqualTo(2);
        assertThat(looks.speed("mypack:kobold", 10)).isEqualTo(2.2);
        assertThat(looks.beds("mypack:kobold", "Hall")).isEqualTo(8);
        assertThat(looks.beds("mypack:kobold", CampLooks.TENT)).isEqualTo(4);
        assertThat(looks.speed("mypack:other", 1000)).isEqualTo(1);
    }

    private static CampLooks clever(Map<String, Double> gain) {
        CampLooks looks = CampLooks.trork(() -> TENT);
        looks.aptitudes(
                race -> new net.ofatech.helixcore.domain.model.genetics.RaceGifts(
                        List.of(new net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus(
                                race, gain.getOrDefault(race, 1.0))),
                        false),
                gives -> {
                    var bonus = (net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus) gives.getFirst();
                    return Map.of(CampLooks.LEARNING_TRAIT, bonus.value());
                });
        return looks;
    }

    @Test
    void aRaceWithNoSpeedSetLearnsAsFastAsItsTraitsSayWithinTheLimits() {
        CampLooks looks = clever(Map.of("quick", 1.5, "genius", 9.0, "dull", 0.0, "odd", Double.NaN, "trork", 2.0));

        assertThat(looks.speed("quick", 0)).isEqualTo(1.5);
        assertThat(looks.speed("genius", 0)).isEqualTo(2);
        assertThat(looks.speed("dull", 0)).isEqualTo(0.5);
        assertThat(looks.speed("odd", 0)).isEqualTo(1);
        assertThat(looks.speed(CampKinds.TRORK, 0)).isEqualTo(1);

        looks.learning("quick", List.of(new HutDesign("House", 10, 6)), "mypack");
        assertThat(looks.speed("quick", 10)).isCloseTo(1.65, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    void aPersonHasTheHealthItsRaceIsSureToAdd() {
        CampLooks looks = CampLooks.trork(() -> TENT);
        looks.aptitudes(
                race -> new net.ofatech.helixcore.domain.model.genetics.RaceGifts(
                        List.of(), false, race.equals("halved") ? Map.of("*", 0.5) : Map.of()),
                gives -> Map.of("helixcore:max-health", 20.0));

        assertThat(looks.health("tough")).isEqualTo(20);
        assertThat(looks.health("halved")).isEqualTo(10);
        assertThat(looks.health(CampKinds.TRORK)).isZero();
    }

    @Test
    void aSpeedSetByHandWinsOverTheTraitsAndKeepsNoLimits() {
        CampLooks looks = clever(Map.of("quick", 1.5));
        looks.learning("quick", 5, List.of(), "mypack");

        assertThat(looks.speed("quick", 0)).isEqualTo(5);
    }

    @Test
    void learningSpeedRisesByAtMostHalf() {
        CampLooks looks = CampLooks.trork(() -> TENT);
        looks.learning(
                "mypack:kobold",
                1,
                java.util.stream.IntStream.range(0, 8)
                        .mapToObj(i -> new HutDesign("H" + i, i, 4))
                        .toList(),
                "mypack");

        assertThat(looks.speed("mypack:kobold", 100)).isEqualTo(1.5);
    }
}
