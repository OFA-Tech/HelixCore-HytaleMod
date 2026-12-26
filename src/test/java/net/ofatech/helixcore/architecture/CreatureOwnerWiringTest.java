package net.ofatech.helixcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * That every place a creature's deed counts is given whom it counts for, read from the source: Main needs the game to
 * run. What the lookup answers is tested with {@code CreatureHarm}.
 */
class CreatureOwnerWiringTest {

    @Test
    void mainHandsTheOwnerLookupToEveryPlaceThatJudgesACreature() throws IOException {
        // Without line breaks and indents, so that formatting does not matter.
        String main = Files.readString(Path.of("src/main/java/net/ofatech/helixcore/Main.java"))
                .replaceAll("\\s+", " ")
                .replace("( ", "(");

        assertThat(main)
                // The lookup itself, and the late set that fills the one handed out early.
                .containsPattern("striker = \\(body, store\\) -> \\{[^}]*return creatureHarm ?\\.answers\\(")
                .contains("creatureOwner = (body, store) -> owners.get().apply(body, store);")
                .contains("owners.set(striker);")
                // Creature memory, traits, encounters, rivals, duels and contracts.
                .containsPattern("actors\\.hits\\([^;]*memories\\.attacked\\([^;]*, creatureOwner\\)\\);")
                .containsPattern("new HytaleTraitSystems\\.Dealt\\([^;]*, creatureOwner\\);")
                .containsPattern("new HytaleEncounters\\(encounters, creatureOwner,")
                .containsPattern("new HytaleRivals\\([^;]*, creatureOwner,")
                .contains("taken.blows(deeds::struck, striker);")
                .contains("deeds.killed(striker.apply(body, body.getStore()), victim)");
    }

    @Test
    void mainTellsAdoptingWhichBodiesAreTownspeopleRivalsOrHunters() throws IOException {
        String main = Files.readString(Path.of("src/main/java/net/ofatech/helixcore/Main.java"))
                .replaceAll("\\s+", " ");

        assertThat(main)
                .containsPattern(
                        "summons\\.wild\\(\\s*adopted,\\s*body -> homes\\.isResident\\(body\\) \\|\\| rivals\\.isBody\\(body\\)"
                                + " \\|\\| hunters\\.visit\\(body\\)\\.isPresent\\(\\)\\);");
    }
}
