package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.LevelsApi;
import net.ofatech.helixcore.api.StandingsApi;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Standing;
import org.junit.jupiter.api.Test;

class InfoCardTest {

    private final PlayerId asker = PlayerId.of(UUID.randomUUID());
    private final PlayerId ann = PlayerId.of(UUID.randomUUID());

    private Optional<Species> species = Optional.empty();
    private Optional<Group> group = Optional.empty();
    private List<Standing> standings = List.of();

    @SuppressWarnings("unchecked")
    private <T> T answering(Class<T> type, String method, java.util.function.Function<Object[], Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, called, args) -> {
            assertThat(called.getName()).isEqualTo(method);
            assertThat(args[0]).as("about the one named, not the one asking").isEqualTo(ann);
            return answer.apply(args);
        });
    }

    private String card(String name) {
        StandingsApi ranks = answering(
                StandingsApi.class,
                "rank",
                args -> Optional.of(new Standing.Rank("Hero", 0, 10)).filter(rank -> args[1].equals("demo:fame")));
        return InfoCard.of(
                        asked -> asked.equals("Ann") ? Optional.of(ann) : Optional.empty(),
                        answering(GeneticsApi.class, "species", args -> species),
                        answering(LevelsApi.class, "of", args -> new Leveling.State(3, 0, 0, java.util.Map.of())),
                        answering(GroupsApi.class, "of", args -> group),
                        ranks,
                        () -> standings)
                .apply(asker, name);
    }

    @Test
    void aBareCardSaysNoSpeciesAndTheLevel() {
        assertThat(card("Ann")).isEqualTo("Ann: of no species, level 3.");
    }

    @Test
    void theSpeciesTheGroupAndTheRankedStandingsFollow() {
        species = Optional.of(new Species("demo:vampire", "Vampire", java.util.Set.of("vampire")));
        group = Optional.of(new Group("g", "Moths", Group.Type.PARTY, ann.value(), 1));
        standings = List.of(
                new Standing("demo:fame", "Fame", 0, 10, List.of()),
                new Standing("demo:dread", "Dread", 0, 10, List.of()));

        assertThat(card("Ann")).isEqualTo("Ann: Vampire, level 3, of Moths, Fame: Hero.");
    }

    @Test
    void aNameNobodyHasSaysSo() {
        assertThat(card("Zed")).isEqualTo("There is no player Zed online.");
    }
}
