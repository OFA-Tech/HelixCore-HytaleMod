package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.power.Contribution;
import org.junit.jupiter.api.Test;

class RacePickTest {

    private static final Race HUMAN = new Race("demo:human", "Human", Map.of("demo:blood", new Race.Fixed("a", "a")));
    private static final Race ELF = new Race(
                    "demo:elf",
                    "Elf",
                    Map.of(
                            "demo:eyes", new Race.Chosen(List.of("green", "silver")),
                            "demo:ears", new Race.Chosen(List.of("long", "short")),
                            "demo:hair", new Race.Chosen(List.of("only"))))
            .withDescription("Tall and old.");

    @Test
    void aRaceWithNothingToChooseIsStillAskedForOnceMore() {
        RacePick pick = new RacePick(PlayerId.of(java.util.UUID.randomUUID()), List.of(HUMAN, ELF));

        assertThat(pick.view().options())
                .containsExactly(new RacePick.Option("demo:human", "Human"), new RacePick.Option("demo:elf", "Elf"));
        assertThat(pick.click("demo:human"))
                .as("a race is for good: one click is not enough")
                .isEmpty();
        assertThat(pick.view().info()).isEqualTo("Human This cannot be changed afterwards.");
        assertThat(pick.view().options())
                .containsExactly(
                        new RacePick.Option(RacePick.CONFIRM, "Become Human"),
                        new RacePick.Option(RacePick.BACK, "Choose another race"));
        assertThat(pick.click(RacePick.BACK)).isEmpty();
        assertThat(pick.view().options()).hasSize(2).first().isEqualTo(new RacePick.Option("demo:human", "Human"));
        pick.click("demo:human");
        assertThat(pick.click(RacePick.CONFIRM)).contains(new RacePick.Done("demo:human", Map.of()));
    }

    @Test
    void eachChosenGeneIsAskedInIdOrderAndASingleOptionIsNotAsked() {
        RacePick pick = new RacePick(PlayerId.of(java.util.UUID.randomUUID()), List.of(HUMAN, ELF));

        assertThat(pick.click("demo:elf")).isEmpty();
        assertThat(pick.view().info()).isEqualTo("Elf: choose your ears.");
        assertThat(pick.view().options())
                .containsExactly(new RacePick.Option("long", "long"), new RacePick.Option("short", "short"));
        assertThat(pick.click("short")).isEmpty();
        assertThat(pick.view().info()).isEqualTo("Elf: choose your eyes.");
        assertThat(pick.click("silver")).isEmpty();
        assertThat(pick.view().info())
                .isEqualTo("Elf: Tall and old. You chose short, silver. This cannot be changed afterwards.");
        assertThat(pick.click(RacePick.CONFIRM))
                .contains(new RacePick.Done("demo:elf", Map.of("demo:ears", "short", "demo:eyes", "silver")));
    }

    @Test
    void anOptionWhoseGeneColoursTheBodyCarriesThatColour() {
        var green = new Contribution.Look("eyes", "Green");
        var horns = new Contribution.Look("skinFeature", "Horns_Ram.Black.Small");
        RacePick pick = new RacePick(PlayerId.of(java.util.UUID.randomUUID()), List.of(ELF))
                .colouredBy((gene, allele) -> gene.equals("demo:ears")
                        ? RacePick.colourOf(List.of(new Contribution.Look("scale", "1.2"), horns))
                        : RacePick.colourOf(List.of(green)));
        pick.click("demo:elf");

        assertThat(pick.view().options().get(0).colour())
                .as("a whole part is shown in its colour, and size is not a colour")
                .contains(new Contribution.Look("skinFeature", "Black"));
        pick.click("short");
        assertThat(pick.view().options().get(0).colour()).contains(green);
    }

    @Test
    void aClickOnSomethingNotShowingChangesNothing() {
        RacePick pick = new RacePick(PlayerId.of(java.util.UUID.randomUUID()), List.of(ELF));

        assertThat(pick.click("demo:nope")).isEmpty();
        assertThat(pick.view().options()).containsExactly(new RacePick.Option("demo:elf", "Elf"));
        pick.click("demo:elf");
        assertThat(pick.click("green")).isEmpty();
        assertThat(pick.view().info()).isEqualTo("Elf: choose your ears.");
    }

    @Test
    void whereMixingIsAllowedAnotherBloodlineCanBeAddedBeforeTheLastStep() {
        RacePick pick = new RacePick(PlayerId.of(java.util.UUID.randomUUID()), List.of(HUMAN, ELF), 2);

        pick.click("demo:human");
        assertThat(pick.view().options())
                .extracting(RacePick.Option::id)
                .containsExactly(RacePick.CONFIRM, RacePick.MORE, RacePick.BACK);
        assertThat(pick.click(RacePick.MORE)).isEmpty();
        assertThat(pick.view().info()).isEqualTo("Your blood so far: Human. Choose another bloodline to mix with it.");
        assertThat(pick.view().options())
                .as("the one already in the blood is not offered twice")
                .containsExactly(new RacePick.Option("demo:elf", "Elf"));

        pick.click("demo:elf");
        pick.click("long");
        pick.click("green");
        assertThat(pick.view().info()).startsWith("Human and Elf: Tall and old.");
        assertThat(pick.view().options())
                .as("two is the most here")
                .containsExactly(
                        new RacePick.Option(RacePick.CONFIRM, "Become Human-Elf"),
                        new RacePick.Option(RacePick.BACK, "Choose another race"));
        assertThat(pick.click(RacePick.CONFIRM))
                .contains(new RacePick.Done(
                        List.of("demo:human", "demo:elf"), Map.of("demo:ears", "long", "demo:eyes", "green")));
    }
}
