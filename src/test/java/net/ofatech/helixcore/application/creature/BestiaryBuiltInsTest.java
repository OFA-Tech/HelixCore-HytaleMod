package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.helixcore.api.BestiaryApi.Entry;
import net.ofatech.helixcore.application.TestTables;
import org.junit.jupiter.api.Test;

class BestiaryBuiltInsTest {

    // Registering checks each id and its parts, and reports a role two entries share.
    @Test
    void theBuiltInEntriesAreThirtyAndEachRoleIsInOneOfThem() {
        List<String> problems = new ArrayList<>();
        BestiaryService bestiary = new BestiaryService(
                TestTables.fresh(), null, (player, signal) -> {}, (problem, cause) -> problems.add(problem));

        BestiaryBuiltIns.register(bestiary);

        assertThat(bestiary.entries()).hasSize(30);
        assertThat(problems).isEmpty();
        assertThat(bestiary.entries().values().stream().flatMap(entry -> entry.roles().stream()))
                .hasSize(81)
                .doesNotHaveDuplicates();
        assertThat(bestiary.entries().values()).extracting(Entry::seen).noneMatch(List::isEmpty);
    }
}
