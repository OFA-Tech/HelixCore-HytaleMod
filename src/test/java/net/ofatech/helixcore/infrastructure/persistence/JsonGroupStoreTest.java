package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.group.Group;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonGroupStoreTest {

    private static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID BO = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID CY = UUID.fromString("00000000-0000-0000-0000-000000000003");

    /** As written before members had a main group. */
    private static final String OLD = """
            [{"id":"g1","name":"Night Pack","type":"pack","owner":"%1$s","ranks":{"%1$s":"alpha","%2$s":"beta"},
              "xp":150,"allies":["g2"],"banned":{"%3$s":900},"open":true,"ownerSeen":700,"founded":500,
              "joined":{"%1$s":500,"%2$s":600}}]""".formatted(ANA, BO, CY);

    @TempDir
    Path folder;

    private final List<String> problems = new ArrayList<>();
    private Path file;
    private JsonGroupStore store;

    @BeforeEach
    void start() {
        file = folder.resolve("groups.json");
        store = new JsonGroupStore(file, (message, cause) -> problems.add(message));
    }

    private Path beside(String ending) {
        return folder.resolve("groups.json" + ending);
    }

    @Test
    void anOldSaveLoadsAndEveryMemberKeepsTheirGroupAsMain() throws IOException {
        Files.writeString(file, OLD);

        assertThat(store.load())
                .containsExactly(new Group(
                        "g1",
                        "Night Pack",
                        "pack",
                        ANA,
                        Map.of(ANA, "alpha", BO, "beta"),
                        150,
                        Set.of("g2"),
                        Map.of(CY, 900L),
                        true,
                        700,
                        500,
                        Map.of(ANA, 500L, BO, 600L),
                        Map.of(ANA, 0L, BO, 0L)));
        assertThat(problems).isEmpty();
    }

    @Test
    void theOldFileIsKeptOnceAsABackup() throws IOException {
        Files.writeString(file, OLD);
        store.load();
        assertThat(beside(".before-main-groups")).hasContent(OLD);

        Files.writeString(file, OLD.replace("Night Pack", "Day Pack"));
        store.load();
        assertThat(beside(".before-main-groups")).hasContent(OLD);
    }

    @Test
    void aSavedMainGroupComesBack() {
        Group group = new Group("g1", "Night Pack", Group.Type.PARTY, ANA, 500)
                .withMember(BO, "member", 600)
                .withMember(CY, "member", 600)
                .withMain(BO, 700);
        store.save(List.of(group));

        assertThat(store.load()).containsExactly(group);
        assertThat(group.mains()).isEqualTo(Map.of(ANA, 0L, BO, 700L));
        assertThat(beside(".before-main-groups")).doesNotExist();
    }

    @Test
    void oneDamagedGroupIsNamedAndTheOthersLoad() throws IOException {
        String saved = """
                [{"id":"g1","name":"One","owner":"%1$s","ranks":{"%1$s":"leader"},"mains":{}},
                 {"id":"g2","name":"Two","ranks":{}},
                 7,
                 {"id":"g3","name":"Three","owner":"%2$s","ranks":{"%2$s":"leader"},"mains":{}}]""".formatted(ANA, BO);
        Files.writeString(file, saved);

        assertThat(store.load()).extracting(Group::name).containsExactly("One", "Three");
        assertThat(problems).hasSize(2);
        assertThat(problems.get(0)).contains("Two");
        assertThat(problems.get(1)).contains("number 3");
        assertThat(beside(".broken")).hasContent(saved);
    }

    @Test
    void aFileThatIsNoListIsKeptAndStartsWithNoGroups() throws IOException {
        Files.writeString(file, "{ broken");

        assertThat(store.load()).isEmpty();
        assertThat(problems).hasSize(1);
        assertThat(beside(".broken")).hasContent("{ broken");
    }

    @Test
    void leavingAGroupAlsoEndsItAsTheMainOne() {
        Group group = new Group("g1", "Night Pack", Group.Type.PARTY, ANA, 500)
                .withMember(BO, "member", 600)
                .withMain(BO, 7);

        assertThat(group.withoutMember(BO).mains()).containsOnlyKeys(ANA);
        assertThat(group.withoutMain(BO).mains()).containsOnlyKeys(ANA);
        assertThat(group.withoutMain(BO).members()).contains(BO);
        assertThat(group.withRank(BO, "officer").withXp(5).withOpen(true).mains())
                .isEqualTo(group.mains());
    }
}
