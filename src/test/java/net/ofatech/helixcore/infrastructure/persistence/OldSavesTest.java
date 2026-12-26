package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.ConstructBlock;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.world.Home;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What was saved before saves had a version number loads unchanged, through ControlCore's own save code. */
class OldSavesTest {

    private static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID BO = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final PlayerId PLAYER = PlayerId.of(ANA);

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final List<String> problems = new ArrayList<>();
    private final BiConsumer<String, Throwable> errors = (message, cause) -> problems.add(message);

    private Path old(String name, String text) throws IOException {
        return Files.writeString(folder.resolve(name), text);
    }

    private JsonGroupStore groups(Path file) {
        return new JsonGroupStore(saves.file(file, JsonGroupStore.FORMAT), file, errors);
    }

    private FileFlagStore flags(Path file) {
        return new FileFlagStore(saves.file(file, FileFlagStore.FORMAT), file, errors);
    }

    private FileUniqueStore uniques(Path file) {
        return new FileUniqueStore(saves.file(file, FileUniqueStore.FORMAT), file, errors);
    }

    private JsonConstructStore constructs(Path file) {
        return new JsonConstructStore(saves.file(file, JsonConstructStore.FORMAT), file, errors);
    }

    @Test
    void oldGroupsLoadAndACopyIsKept() throws IOException {
        String text = """
                [{"id":"g1","name":"Night Pack","type":"party","owner":"%1$s","ranks":{"%1$s":"leader"},"xp":150,
                  "allies":[],"banned":{},"open":true,"ownerSeen":700,"founded":500,"joined":{"%1$s":500},
                  "mains":{"%1$s":600}}]""".formatted(ANA);
        Path file = old("groups.json", text);

        List<Group> loaded = groups(file).load().groups();

        assertThat(loaded)
                .containsExactly(new Group(
                        "g1",
                        "Night Pack",
                        "party",
                        ANA,
                        Map.of(ANA, "leader"),
                        150,
                        Map.of(),
                        true,
                        700,
                        500,
                        Map.of(ANA, 500L),
                        Map.of(ANA, 600L)));
        assertThat(folder.resolve("groups.json.v0")).hasContent(text);
        saves.restart();
        assertThat(groups(file).load().groups()).containsExactlyElementsOf(loaded);
        assertThat(problems).isEmpty();
    }

    @Test
    void oldHomesAndBondsLoad() throws IOException {
        Path homes = old("homes.json", """
                [{"owner":"%1$s","world":"world","x":1,"y":2,"z":3,"radius":4,"guests":["%2$s"],"cells":[5],
                  "rooms":1,"beds":2,"residents":{}}]""".formatted(ANA, BO));
        Path bonds = old("bonds.json", """
                [{"kind":"demo:friendship","first":"%s","second":"%s","since":100,"reached":-1}]""".formatted(ANA, BO));

        assertThat(new JsonHomeStore(saves.file(homes, SavedJson.FORMAT), homes, errors).load())
                .containsExactly(new Home(ANA, "world", 1, 2, 3, 4, Set.of(BO), Set.of(5L), 1, 2, Map.of()));
        assertThat(new JsonBondStore(saves.file(bonds, SavedJson.FORMAT), bonds, errors).load())
                .containsExactly(new Bond("demo:friendship", ANA, BO, 100, -1));
        assertThat(problems).isEmpty();
    }

    @Test
    void oldFlagsLoadAndSaveTheNewWay() throws IOException {
        Path file = old("flags.txt", "dragon-slain\ngate \"north\" open");
        FileFlagStore store = flags(file);

        assertThat(store.load()).containsExactly("dragon-slain", "gate \"north\" open");

        store.save(Set.of("dawn"));
        saves.restart();
        assertThat(flags(file).load()).containsExactly("dawn");
        assertThat(problems).isEmpty();
    }

    @Test
    void oldHoldersLoadAndADamagedLineIsReported() throws IOException {
        Path file = old("uniques.tsv", "demo:crown\t" + ANA + "\ndemo:sword\tnobody\ndemo:ring\t" + BO);

        assertThat(uniques(file).load()).isEqualTo(Map.of("demo:crown", List.of(ANA), "demo:ring", List.of(BO)));
        assertThat(problems).singleElement().asString().contains("demo:sword");
    }

    @Test
    void oldConstructsLoadAndADamagedLineIsReported() throws IOException {
        Path file = old(
                "constructs.tsv", "world\t1\t-2\t3\tStone\t900\nworld\tx\t2\t3\tStone\t900\nworld\t4\t5\t6\tIce\t800");
        JsonConstructStore store = constructs(file);

        List<ConstructBlock> loaded = store.load();

        assertThat(loaded)
                .containsExactly(
                        new ConstructBlock("world", 1, -2, 3, "Stone", 900),
                        new ConstructBlock("world", 4, 5, 6, "Ice", 800));
        assertThat(problems).hasSize(1);
        store.save(loaded);
        saves.restart();
        assertThat(constructs(file).load()).isEqualTo(loaded);
    }

    // Older versions left an empty file when there was nothing to keep, which is not damage.
    @Test
    void anEmptyOldTextFileIsNotReportedAsDamaged() throws IOException {
        assertThat(flags(old("flags.txt", "")).load()).isEmpty();
        assertThat(uniques(old("uniques.tsv", "")).load()).isEmpty();
        assertThat(constructs(old("constructs.tsv", "")).load()).isEmpty();

        assertThat(saves.damaged()).isZero();
        assertThat(problems).isEmpty();
    }

    @Test
    void aPlayersOldAbilitiesLoadUnchangedAndACopyIsKept() {
        String text = """
                {"granted":["demo:jab"],"instances":{"demo:jab":{"mastery":3.5,"cooldownUntil":1764331203250,\
                "toggled":false}},"slots":{"1":"demo:jab"}}""";
        saves.put(PLAYER, "abilities", text);
        PlayerAbilities expected = new PlayerAbilities(
                Set.of("demo:jab"),
                Map.of("demo:jab", new AbilityInstance(3.5, Instant.ofEpochMilli(1764331203250L), false)),
                Map.of(1, "demo:jab"));

        assertThat(new JsonAbilityStore(saves.players()).load(PLAYER)).isEqualTo(expected);
        assertThat(saves.all()).contains(text);

        saves.restart();
        assertThat(new JsonAbilityStore(saves.players()).load(PLAYER)).isEqualTo(expected);
    }

    // Going back to an older HelixCore must not cost a player what a newer one saved.
    @Test
    void aPlayersSaveFromANewerVersionIsNeverWrittenOverAndTheyAreToldOnce() {
        String newer = "{\"saveVersion\": 99, \"data\": {}}";
        saves.put(PLAYER, "abilities", newer);
        JsonAbilityStore store = new JsonAbilityStore(saves.players());

        store.save(PLAYER, PlayerAbilities.EMPTY);
        store.save(PLAYER, PlayerAbilities.EMPTY);

        assertThat(saves.get(PLAYER, "abilities")).isEqualTo(newer);
        assertThat(saves.refused).containsExactly(PLAYER);
    }
}
