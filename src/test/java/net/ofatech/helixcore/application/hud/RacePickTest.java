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
    void aResetSaysWhatIsLostAndAsksTwice() {
        var clock = java.time.Clock.fixed(java.time.Instant.EPOCH, java.time.ZoneOffset.UTC);
        RacePick pick = new RacePick(PlayerId.of(java.util.UUID.randomUUID()), List.of(HUMAN, ELF))
                .resetting(new net.ofatech.helixcore.application.Confirmations(clock));

        assertThat(pick.view().info()).contains("lose your old race, genes").contains("keeps the item");
        pick.click("demo:human");
        assertThat(pick.view().info()).contains("lose your old race, genes").doesNotContain("again within 30 seconds");
        assertThat(pick.click(RacePick.CONFIRM)).isEmpty();
        assertThat(pick.view().info()).contains("again within 30 seconds");

        pick.click(RacePick.BACK);
        pick.click("demo:elf");
        pick.click("short");
        pick.click("silver");
        assertThat(pick.view().info()).doesNotContain("again within 30 seconds");
        assertThat(pick.click(RacePick.CONFIRM)).as("another pick asks again").isEmpty();
        assertThat(pick.click(RacePick.CONFIRM)).isPresent();
    }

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
    void whatARaceGivesIsSaidOnceItIsBeingLookedAt() {
        List<Map<String, String>> asked = new java.util.ArrayList<>();
        RacePick pick = new RacePick(PlayerId.of(java.util.UUID.randomUUID()), List.of(HUMAN, ELF), 2)
                .showing((race, choices) -> {
                    asked.add(Map.copyOf(choices));
                    return race.equals("demo:elf")
                            ? new RacePick.Preview(
                                    new java.util.TreeMap<>(Map.of("demo:fire_resistance", 0.5, "demo:strength", 4.0)),
                                    List.of("Bite", "Howl"),
                                    true)
                            : new RacePick.Preview(Map.of(), List.of(), false);
                });
        assertThat(pick.view().gives()).isEmpty();

        pick.click("demo:human");
        assertThat(pick.view().gives()).as("nothing to say, so no heading").isEmpty();
        pick.click(RacePick.MORE);
        pick.click("demo:elf");
        assertThat(pick.view().gives())
                .containsExactly(
                        "Elf on its own gives:",
                        "Fire resistance: 0.5",
                        "Strength: 4",
                        "Abilities: Bite, Howl",
                        "Some of it is left to chance.");
        pick.click("long");
        pick.view();
        assertThat(asked.get(asked.size() - 1)).containsEntry("demo:ears", "long");

        RacePick alone = new RacePick(PlayerId.of(java.util.UUID.randomUUID()), List.of(ELF))
                .showing((race, choices) -> new RacePick.Preview(Map.of(), List.of("Bite"), false));
        alone.click("demo:elf");
        assertThat(alone.view().gives()).containsExactly("Elf gives:", "Abilities: Bite");
    }

    @Test
    void thePreviewCombinesTraitsAsPlayDoesAndNamesEachAbilityOnce() {
        var gives = List.<Contribution>of(
                new Contribution.AbilityGrant("demo:bite"),
                new Contribution.TraitBonus("demo:strength", 4),
                new Contribution.AbilityGrant("demo:bite"),
                new Contribution.SpeciesTag("vampire"));

        var preview = RacePick.preview(
                new net.ofatech.helixcore.domain.model.genetics.RaceGifts(gives, true),
                given -> Map.of("demo:strength", (double) given.size()),
                id -> "name of " + id);

        assertThat(preview.traits()).containsExactly(Map.entry("demo:strength", 4.0));
        assertThat(preview.abilities()).containsExactly("name of demo:bite");
        assertThat(preview.chance()).isTrue();
    }

    @Test
    void thePreviewScalesTraitsAsTheSpeciesDoes() {
        var preview = RacePick.preview(
                new net.ofatech.helixcore.domain.model.genetics.RaceGifts(
                        List.of(), false, Map.of("*", 0.5, "demo:fury", 2.0)),
                given -> Map.of("demo:strength", 4.0, "demo:fury", 3.0),
                id -> id);

        assertThat(preview.traits()).containsOnly(Map.entry("demo:strength", 2.0), Map.entry("demo:fury", 6.0));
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

    @Test
    void aResetPageOpenedAgainAsksAgain() {
        var clock = java.time.Clock.fixed(java.time.Instant.EPOCH, java.time.ZoneOffset.UTC);
        var twice = new net.ofatech.helixcore.application.Confirmations(clock);
        PlayerId player = PlayerId.of(java.util.UUID.randomUUID());
        RacePick closed = new RacePick(player, List.of(HUMAN, ELF)).resetting(twice);
        closed.click("demo:human");
        assertThat(closed.click(RacePick.CONFIRM)).isEmpty();

        RacePick reopened = new RacePick(player, List.of(HUMAN, ELF)).resetting(twice);
        reopened.click("demo:human");

        assertThat(reopened.click(RacePick.CONFIRM)).isEmpty();
        assertThat(reopened.click(RacePick.CONFIRM)).isPresent();
    }
}
