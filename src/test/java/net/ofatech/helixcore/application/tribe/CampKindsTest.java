package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ofatech.helixcore.api.TribesApi.People;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import org.junit.jupiter.api.Test;

class CampKindsTest {

    private static final Race KOBOLD = new Race("mymod:kobold", "Kobold", Map.of());
    private static final String PEOPLE = "people:mymod:kobold";

    private final List<Race> races = new ArrayList<>(List.of(Race.HUMAN, Race.TRORK, KOBOLD));
    private final AtomicBoolean on = new AtomicBoolean(true);
    private final CampKinds kinds = new CampKinds();

    {
        kinds.peoples(id -> races.stream().filter(race -> race.id().equals(id)).findFirst(), () -> races, on::get);
    }

    @Test
    void everyRaceButTheTrorkHasAKindOfItsOwnReadAsItIsNow() {
        assertThat(kinds.peoples())
                .extracting(people -> people.kind() + " " + people.race())
                .containsExactly("people:helixcore:human helixcore:human", PEOPLE + " mymod:kobold");
        assertThat(kinds.has(PEOPLE)).isTrue();
        assertThat(kinds.race(PEOPLE)).isEqualTo("mymod:kobold");
        assertThat(kinds.registered(PEOPLE)).contains(Ranks.standard());
        assertThat(kinds.trees(PEOPLE)).isEqualTo(TreeKind.standard());
        assertThat(kinds.raceOf(PEOPLE)).map(Race::name).contains("Kobold");
        assertThat(kinds.raceOf(CampKinds.TRORK)).isEmpty();
        assertThat(kinds.has("people:helixcore:trork")).isFalse();
        assertThat(kinds.onNewLand()).containsExactly(CampKinds.TRORK);

        races.remove(KOBOLD);

        assertThat(kinds.has(PEOPLE)).isFalse();
        assertThat(kinds.registered(PEOPLE)).isEmpty();
    }

    @Test
    void switchedOffNoRaceHasAGeneratedKind() {
        on.set(false);

        assertThat(kinds.peoples()).isEmpty();
        assertThat(kinds.has(PEOPLE)).isFalse();
        assertThat(kinds.has(CampKinds.TRORK)).isTrue();
    }

    @Test
    void aKindMadeByHandForARaceTakesOverAndItsCampsCarryOn() {
        Ranks own = Ranks.standard().town();

        var made = kinds.register("mymod:kobold-camp", own, List.of(), "mymod:kobold");

        assertThat(kinds.peoples()).noneMatch(people -> people.race().equals("mymod:kobold"));
        assertThat(kinds.has(PEOPLE)).isTrue();
        assertThat(kinds.ranks(PEOPLE)).isEqualTo(own);
        assertThat(kinds.trees(PEOPLE)).isEmpty();
        made.close();
        assertThat(kinds.ranks(PEOPLE)).isEqualTo(Ranks.standard());
    }

    @Test
    void aModTakesARacesKindAwayAndTheLatestSayWins() {
        var off = kinds.registerPeople("mymod:kobold", new People(false));
        assertThat(kinds.has(PEOPLE)).isFalse();

        var onAgain = kinds.registerPeople("mymod:kobold", new People(true));
        off.close();
        assertThat(kinds.has(PEOPLE)).isTrue();

        kinds.registerPeople("mymod:kobold", new People(false));
        onAgain.close();
        assertThat(kinds.has(PEOPLE)).isFalse();
    }

    @Test
    void everyRaceWithAKindIsOwedATribeThroughItsOwnKindFirst() {
        kinds.registerPeople("mymod:kobold", new People(true, List.of("mt:mars")));
        assertThat(kinds.tribes())
                .containsExactly(
                        new CampKinds.Tribe("helixcore:human", "people:helixcore:human", List.of(), ""),
                        new CampKinds.Tribe("mymod:kobold", PEOPLE, List.of("mt:mars"), ""),
                        new CampKinds.Tribe(CampKinds.TRORK, CampKinds.TRORK, List.of(), "Trork_"));

        kinds.register("mymod:kobold-camp", Ranks.standard(), List.of(), "mymod:kobold");
        kinds.registerPeople("helixcore:human", new People(false));

        assertThat(kinds.tribes())
                .extracting(CampKinds.Tribe::kind)
                .containsExactly("mymod:kobold-camp", CampKinds.TRORK);
    }

    @Test
    void newLandRaisesTheNativePeoplesUpToTheLimitTheTrorkCountingAsOne() {
        kinds.register("mymod:kobold-guard", Ranks.standard(), List.of(), "mymod:kobold");
        kinds.newLand("mymod:kobold-guard", true);

        assertThat(kinds.onNewLand(tribe -> true, 0, 7, "default"))
                .containsExactlyInAnyOrder(CampKinds.TRORK, "people:helixcore:human", "mymod:kobold-guard");
        List<String> two = kinds.onNewLand(tribe -> true, 2, 7, "default");
        assertThat(two)
                .hasSize(2)
                .startsWith(CampKinds.TRORK)
                .isEqualTo(kinds.onNewLand(tribe -> true, 2, 7, "default"));
        assertThat(kinds.onNewLand(tribe -> true, 1, 7, "default")).containsExactly(CampKinds.TRORK);
        assertThat(java.util.stream.LongStream.range(0, 50)
                        .mapToObj(seed -> kinds.onNewLand(tribe -> true, 2, seed, "default")
                                .get(1))
                        .distinct())
                .hasSize(2);
        // A people that is not native here is not raised, whatever it asked.
        assertThat(kinds.onNewLand(tribe -> !tribe.race().equals("mymod:kobold"), 0, 7, "default"))
                .containsExactly(CampKinds.TRORK, "people:helixcore:human");
    }

    @Test
    void aRaceWithoutNewLandKeepsItsOwnTribeAndGetsNoMore() {
        kinds.register("mymod:kobold-guard", Ranks.standard(), List.of(), "mymod:kobold");
        kinds.newLand("mymod:kobold-guard", true);
        kinds.registerPeople("mymod:kobold", new People(true, List.of(), "", false));

        assertThat(kinds.onNewLand(tribe -> true, 0, 7, "default"))
                .containsExactly(CampKinds.TRORK, "people:helixcore:human");
        assertThat(kinds.tribes()).anyMatch(tribe -> tribe.race().equals("mymod:kobold"));

        kinds.registerPeople("mymod:kobold", new People(false, List.of(), "", false));
        assertThat(kinds.onNewLand(tribe -> true, 0, 7, "default")).doesNotContain("mymod:kobold-guard");

        kinds.registerPeople("mymod:kobold", new People(true, List.of(), "", true));
        assertThat(kinds.onNewLand(tribe -> true, 0, 7, "default")).contains("mymod:kobold-guard");
    }

    @Test
    void theGeneratedIdsAreHelixCoresOwn() {
        assertThatThrownBy(() -> kinds.register(PEOPLE, Ranks.standard(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> kinds.replace(PEOPLE, Ranks.standard(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(kinds.newLand(PEOPLE, true)).isFalse();
    }
}
