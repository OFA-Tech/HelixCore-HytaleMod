package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import net.ofatech.helixcore.domain.model.genetics.Race;
import org.junit.jupiter.api.Test;

class RacePickTest {

    private static final Race HUMAN = new Race("demo:human", "Human", Map.of("demo:blood", new Race.Fixed("a", "a")));
    private static final Race ELF = new Race(
            "demo:elf",
            "Elf",
            Map.of(
                    "demo:eyes", new Race.Chosen(List.of("green", "silver")),
                    "demo:ears", new Race.Chosen(List.of("long", "short")),
                    "demo:hair", new Race.Chosen(List.of("only"))));

    @Test
    void aRaceWithNothingToChooseIsDoneInOneClick() {
        RacePick pick = new RacePick(List.of(HUMAN, ELF));

        assertThat(pick.view().options())
                .containsExactly(new RacePick.Option("demo:human", "Human"), new RacePick.Option("demo:elf", "Elf"));
        assertThat(pick.click("demo:human")).contains(new RacePick.Done("demo:human", Map.of()));
    }

    @Test
    void eachChosenGeneIsAskedInIdOrderAndASingleOptionIsNotAsked() {
        RacePick pick = new RacePick(List.of(HUMAN, ELF));

        assertThat(pick.click("demo:elf")).isEmpty();
        assertThat(pick.view().info()).isEqualTo("Elf: choose your ears.");
        assertThat(pick.view().options())
                .containsExactly(new RacePick.Option("long", "long"), new RacePick.Option("short", "short"));
        assertThat(pick.click("short")).isEmpty();
        assertThat(pick.view().info()).isEqualTo("Elf: choose your eyes.");
        assertThat(pick.click("silver"))
                .contains(new RacePick.Done("demo:elf", Map.of("demo:ears", "short", "demo:eyes", "silver")));
    }

    @Test
    void aClickOnSomethingNotShowingChangesNothing() {
        RacePick pick = new RacePick(List.of(ELF));

        assertThat(pick.click("demo:nope")).isEmpty();
        assertThat(pick.view().options()).containsExactly(new RacePick.Option("demo:elf", "Elf"));
        pick.click("demo:elf");
        assertThat(pick.click("green")).isEmpty();
        assertThat(pick.view().info()).isEqualTo("Elf: choose your ears.");
    }
}
