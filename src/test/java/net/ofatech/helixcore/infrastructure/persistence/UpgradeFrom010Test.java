package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.creature.AreaService;
import net.ofatech.helixcore.application.need.AgingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The files under upgrade010 were written by the save code of tag v0.1.0, with made-up values in every field. Each is
 * read by today's code and saved again, and every old value has to be in what is written.
 */
class UpgradeFrom010Test {

    private static final PlayerId PLAYER = PlayerId.of(new UUID(1, 1));

    @TempDir
    Path folder;

    private final TestSaves saves = new TestSaves();
    private final List<String> problems = new ArrayList<>();
    private final BiConsumer<String, Throwable> errors = (message, cause) -> problems.add(message + " " + cause);

    @Test
    void everyPlayerValueOfTheReleasedVersionIsReadAndKept() throws Exception {
        JsonObject old = json(resource("player.json"));
        for (var each : old.entrySet()) {
            saves.data().put(PLAYER, each.getKey(), each.getValue().getAsString());
        }

        state("hunter-visit", Long.class);
        state("energies", net.ofatech.helixcore.domain.model.power.Resource.State.class);
        state("bestiary", net.ofatech.helixcore.application.creature.BestiaryService.State.class);
        state("skills", net.ofatech.helixcore.domain.model.progress.SkillTree.State.class);
        state("quests", net.ofatech.helixcore.domain.model.progress.Quest.State.class);
        state("routines", net.ofatech.helixcore.domain.model.progress.Routine.State.class);
        state("levels", net.ofatech.helixcore.domain.model.progress.Leveling.State.class);
        state("choices", net.ofatech.helixcore.domain.model.progress.Choice.State.class);
        state("standings", net.ofatech.helixcore.domain.model.progress.Standing.State.class);
        state("form", net.ofatech.helixcore.domain.model.power.FormSave.class);
        state("accessories", net.ofatech.helixcore.domain.model.item.AccessorySlot.State.class);
        state("upgrades", net.ofatech.helixcore.domain.model.item.ItemUpgrade.State.class);
        state("summons", net.ofatech.helixcore.domain.model.summon.Summon.State.class);
        state("offers", net.ofatech.helixcore.domain.model.offer.Offer.State.class);
        state("encounter-rewards", net.ofatech.helixcore.domain.model.creature.EncounterReward.State.class);
        state("aging", net.ofatech.helixcore.domain.model.need.Aging.State.class);
        state("constructs", net.ofatech.helixcore.domain.model.action.Blueprint.State.class);
        state("weapons", net.ofatech.helixcore.domain.model.item.Weapon.State.class);
        state("afflictions", net.ofatech.helixcore.domain.model.need.Affliction.State.class);
        state("rivals", net.ofatech.helixcore.domain.model.rival.RivalChoice.class);
        state("travel", net.ofatech.helixcore.domain.model.world.Waypoint.State.class);
        state("discovered", net.ofatech.helixcore.domain.model.ability.Discovery.State.class);
        state("spell", net.ofatech.helixcore.domain.model.ability.CustomSpell.State.class);
        state("tracked", net.ofatech.helixcore.application.tracking.TrackedGoal.class);

        var abilities = new JsonAbilityStore(saves.players());
        var held = abilities.load(PLAYER);
        forget("abilities");
        abilities.save(PLAYER, held);
        var exposures = new JsonGeneExposureStore(saves.players());
        var exposure = exposures.load(PLAYER);
        forget("gene-exposure");
        exposures.save(PLAYER, exposure);
        var genetics = new JsonGeneticsStore(saves.players());
        var genes = genetics.load(PLAYER);
        forget("genetics");
        genetics.save(PLAYER, genes);

        for (var each : old.entrySet()) {
            String now = saves.data().get(PLAYER, each.getKey()).orElse("{}");
            kept(
                    each.getKey(),
                    json(each.getValue().getAsString()).get("data"),
                    json(now).get("data"));
        }
        assertThat(problems).isEmpty();
    }

    private <T> void state(String key, Class<T> type) {
        var store = new JsonStateStore<T>(saves.players(), key, type, null);
        T read = store.load(PLAYER);
        assertThat(read).as(key).isNotNull();
        forget(key);
        store.save(PLAYER, read);
    }

    private void forget(String key) {
        saves.data().remove(PLAYER, "mod:helixcore:" + key);
    }

    @Test
    void groupsContractsAndCreaturesAreReadAndKept() throws Exception {
        Path groups = old("groups.json");
        var groupStore = new JsonGroupStore(save(groups, JsonGroupStore.FORMAT), groups, errors);
        var grouped = groupStore.load();
        Files.delete(groups);
        groupStore.save(grouped);
        kept("groups.json", groups);

        Path contracts = old("contracts.json");
        var contractStore = new JsonContractStore(save(contracts, JsonContractStore.FORMAT), contracts, errors);
        var agreed = contractStore.load();
        Files.delete(contracts);
        assertThat(contractStore.save(agreed)).isTrue();
        kept("contracts.json", contracts);

        List<String> creatures = List.of(
                "individuals/00000000-0000-0002-0000-00000000013c.json",
                "individuals/00000000-0000-0002-0000-000000000159.json",
                "individuals/00000000-0000-0002-0000-000000000177.json");
        for (String name : creatures) {
            old(name);
        }
        var creatureStore = new JsonIndividualStore(
                file -> save(file, JsonIndividualStore.FORMAT), folder.resolve("individuals"), errors);
        var read = creatureStore.load();
        // The one that ended is not listed, but its gear is still owed: it is read by its id.
        assertThat(read).hasSize(2);
        UUID over = UUID.fromString("00000000-0000-0002-0000-000000000159");
        assertThat(creatureStore.ended(over)).isTrue();
        for (String name : creatures) {
            Files.delete(folder.resolve(name));
        }
        read.forEach(one -> assertThat(creatureStore.save(one)).isTrue());
        // An ended record is only written again when gear moves.
        Files.writeString(folder.resolve(creatures.get(1)), resource("data/" + creatures.get(1)));
        var item = new net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored("demo:new", "demo:data");
        assertThat(creatureStore.moveGear(over, 99, item, true)).isTrue();
        for (String name : creatures) {
            kept(name, folder.resolve(name));
        }
        assertThat(problems).isEmpty();
    }

    @Test
    void campsAndTheLandAroundThemAreReadAndKept() throws Exception {
        String camp = "tribes/00000000-0000-0002-0000-000000000193.json";
        Path file = old(camp);
        var camps = new JsonCampStore(
                each -> save(each, JsonCampStore.FORMAT), folder.resolve("tribes"), errors, InstantSource.system());
        var read = camps.load();
        assertThat(read).hasSize(1);
        Files.delete(file);
        assertThat(camps.save(read.get(0))).isTrue();
        // Loading treats a camp as just restarted: its recent trees are owed again, and their age starts over.
        JsonObject before = json(resource("data/" + camp)).getAsJsonObject("data");
        for (JsonElement tree : before.getAsJsonArray("recent")) {
            before.getAsJsonArray("debts").add(tree);
        }
        before.add("recent", new com.google.gson.JsonArray());
        for (JsonElement tree : before.getAsJsonArray("debts")) {
            tree.getAsJsonObject().addProperty("age", 0);
        }
        kept(camp, before, json(Files.readString(file)).get("data"));

        Path cells = old("tribe-cells.json");
        var cellStore = new JsonCellStore(save(cells, JsonCellStore.FORMAT), errors);
        var decided = cellStore.load().orElseThrow();
        Files.delete(cells);
        assertThat(cellStore.save(decided)).isTrue();
        kept("tribe-cells.json", cells);
        assertThat(problems).isEmpty();
    }

    @Test
    void theOtherFilesAreReadAndKept() throws Exception {
        Path maximums = old("attribute-maximums.json");
        var maximumStore = new JsonMaximumStore(save(maximums, SavedJson.FORMAT), maximums, errors);
        var most = maximumStore.load();
        Files.delete(maximums);
        maximumStore.save(most);
        kept("attribute-maximums.json", maximums);

        Path homes = old("homes.json");
        var homeStore = new JsonHomeStore(save(homes, SavedJson.FORMAT), homes, errors);
        var housed = homeStore.load();
        Files.delete(homes);
        homeStore.save(housed);
        kept("homes.json", homes);

        Path rivals = old("rivals.json");
        var rivalStore = new JsonRivalStore(save(rivals, SavedJson.FORMAT), rivals, errors);
        var met = rivalStore.load();
        var owed = rivalStore.owed();
        Files.delete(rivals);
        rivalStore.save(met, owed);
        kept("rivals.json", rivals);

        Path bonds = old("bonds.json");
        var bondStore = new JsonBondStore(save(bonds, SavedJson.FORMAT), bonds, errors);
        var bound = bondStore.load();
        Files.delete(bonds);
        bondStore.save(bound);
        kept("bonds.json", bonds);

        Path forgotten = old("forgotten-by-creatures.json");
        var forgottenStore = new FileForgottenStore(save(forgotten, SavedJson.FORMAT), forgotten, errors);
        var lost = forgottenStore.load();
        Files.delete(forgotten);
        forgottenStore.save(lost);
        kept("forgotten-by-creatures.json", forgotten);

        Path flags = old("flags.txt");
        var flagStore = new FileFlagStore(save(flags, FileFlagStore.FORMAT), flags, errors);
        var set = flagStore.load();
        Files.delete(flags);
        flagStore.save(set);
        kept("flags.txt", flags);

        Path uniques = old("uniques.tsv");
        var uniqueStore = new FileUniqueStore(save(uniques, FileUniqueStore.FORMAT), uniques, errors);
        var holders = uniqueStore.load();
        Files.delete(uniques);
        uniqueStore.save(holders);
        kept("uniques.tsv", uniques);

        Path constructs = old("constructs.tsv");
        var constructStore = new JsonConstructStore(save(constructs, JsonConstructStore.FORMAT), constructs, errors);
        var built = constructStore.load();
        Files.delete(constructs);
        constructStore.save(built);
        kept("constructs.tsv", constructs);

        Path lineage = old("lineage.json");
        var genetics = new JsonGeneticsStore(saves.players(), save(lineage, SavedJson.FORMAT), lineage, errors);
        PlayerId sire = PlayerId.of(new UUID(2, 0xb4));
        assertThat(genetics.sired(sire, List::of)).contains(PLAYER);
        // The index is only written when it changes: a second child of the same sire makes it write.
        var child = PlayerId.of(new UUID(1, 2));
        saves.data().put(PLAYER, "mod:helixcore:genetics", saved("genetics"));
        genetics.save(child, genetics.load(PLAYER));
        kept("lineage.json", lineage);
        assertThat(problems).isEmpty();
    }

    @Test
    void whatAnAdminSetIsReadAndKept() throws Exception {
        Path areas = old("areas.json");
        var settings = (SettingsApi) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {SettingsApi.class},
                (proxy, method, args) -> Result.success(Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {Setting.class}, (handle, call, none) -> 0)));
        var areaService = new AreaService(save(areas, SavedJson.FORMAT), areas, errors, settings);
        writeAgain(areaService, "admins", areas);
        kept("areas.json", areas);

        Path ages = old("age-overrides.json");
        var aging = new AgingService(
                net.ofatech.helixcore.application.TestTables.fresh(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                save(ages, SavedJson.FORMAT),
                ages,
                errors);
        writeAgain(aging, "overrides", ages);
        kept("age-overrides.json", ages);
        assertThat(problems).isEmpty();
    }

    private static void writeAgain(Object service, String field, Path file) throws Exception {
        var values = service.getClass().getDeclaredField(field);
        values.setAccessible(true);
        var keep = service.getClass().getDeclaredMethod("keep", java.util.Map.class);
        keep.setAccessible(true);
        Files.delete(file);
        keep.invoke(service, values.get(service));
    }

    private Save save(Path file, SaveFormat format) {
        return saves.file(file, format);
    }

    private static String resource(String name) throws Exception {
        try (var in = UpgradeFrom010Test.class.getResourceAsStream("/upgrade010/" + name)) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private static String saved(String key) throws Exception {
        return json(resource("player.json")).get("mod:helixcore:" + key).getAsString();
    }

    private Path old(String name) throws Exception {
        String text = resource("data/" + name);
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        return file;
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static void kept(String name, Path now) throws Exception {
        kept(
                name,
                json(resource("data/" + name)).get("data"),
                json(Files.readString(now)).get("data"));
    }

    private static void kept(String at, JsonElement old, JsonElement now) {
        assertThat(now).as(at).isNotNull();
        if (old.isJsonObject()) {
            for (var each : old.getAsJsonObject().entrySet()) {
                kept(
                        at + "." + each.getKey(),
                        each.getValue(),
                        now.getAsJsonObject().get(each.getKey()));
            }
        } else if (old.isJsonArray()) {
            for (JsonElement each : old.getAsJsonArray()) {
                assertThat(now.getAsJsonArray().asList()).as(at).anySatisfy(one -> kept(at, each, one));
            }
        } else if (old.isJsonPrimitive() && old.getAsJsonPrimitive().isNumber()) {
            assertThat(now.getAsBigDecimal()).as(at).isEqualByComparingTo(old.getAsBigDecimal());
        } else {
            assertThat(now).as(at).isEqualTo(old);
        }
    }
}
