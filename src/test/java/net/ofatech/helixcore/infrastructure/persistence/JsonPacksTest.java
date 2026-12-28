package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Action.Target;
import net.ofatech.helixcore.domain.model.combo.Combo;
import net.ofatech.helixcore.domain.model.creature.Creature;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;
import net.ofatech.helixcore.domain.model.item.ItemPower;
import net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant;
import net.ofatech.helixcore.domain.model.power.Contribution.EnergyAccess;
import net.ofatech.helixcore.domain.model.power.Contribution.Look;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import org.junit.jupiter.api.Test;

class JsonPacksTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    /** Every argument list given to a register, fit or run call, in order. */
    private final List<List<Object>> calls = new ArrayList<>();

    private final JsonPacks packs = new JsonPacks(recorder(HelixCoreApi.class));

    // A stand-in for the whole API: asking it for a part gives another stand-in, and every other call is kept.
    @SuppressWarnings("unchecked")
    private <T> T recorder(Class<T> type) {
        return (T) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getReturnType().isInterface() && args == null) {
                return recorder(method.getReturnType());
            }
            calls.add(List.of(args));
            if (method.getReturnType() == java.util.Optional.class) {
                var stacking = "helixcore:move-speed".equals(args[0])
                        ? net.ofatech.helixcore.domain.model.power.Trait.Stacking.MULTIPLY
                        : net.ofatech.helixcore.domain.model.power.Trait.Stacking.ADD;
                return java.util.Optional.of(
                        new net.ofatech.helixcore.domain.model.power.Trait(String.valueOf(args[0]), stacking, 0));
            }
            return null;
        });
    }

    private <T> T only(Class<T> type) {
        List<T> found = calls.stream()
                .flatMap(List::stream)
                .filter(type::isInstance)
                .map(type::cast)
                .toList();
        assertThat(found).as(type.getSimpleName()).hasSize(1);
        return found.get(0);
    }

    @Test
    void aPackSaysHowManyCanHoldAPower() {
        assertThat(packs.load("uniques.json", """
                {"uniques": [{"id": "demo:seat", "name": "Seat", "gives": [], "holders": 3}]}""")).isEmpty();

        assertThat(only(net.ofatech.helixcore.domain.model.power.Unique.class).holders())
                .isEqualTo(3);
    }

    @Test
    void aPackWritesASpeciesWithWhatItGivesRemovesAndScales() {
        assertThat(packs.load("species.json", """
                {"species": [{"id": "demo:elf", "name": "Elf", "tags": ["elf", "fey"],
                  "gives": [{"ability": "demo:sight"}], "removes": ["demo:clumsy"],
                  "scales": {"move-speed": 1.5}}]}""")).isEmpty();

        var elf = only(net.ofatech.helixcore.domain.model.genetics.Species.class);
        assertThat(elf.name()).isEqualTo("Elf");
        assertThat(elf.tags()).containsExactlyInAnyOrder("elf", "fey");
        assertThat(elf.gives()).hasSize(1);
        assertThat(elf.removes()).containsExactly("demo:clumsy");
        assertThat(elf.scales()).containsExactly(Map.entry("move-speed", 1.5));
    }

    @Test
    void aPackWritesAgesAndAgeingItems() {
        assertThat(packs.load("ages.json", """
                {"aging": [{"id": "demo:life", "name": "Life", "playedDay": 60, "keeps": false,
                  "stages": [{"name": "Young", "after": 0}, {"name": "Old", "after": 30, "notice": "Grey"}],
                  "grows": [{"trait": "strength", "perDay": 0.1, "most": 3}]}],
                 "itemAging": [{"item": "Milk", "becomes": "Cheese", "days": 4}]}""")).isEmpty();

        var life = only(net.ofatech.helixcore.domain.model.need.Aging.class);
        assertThat(life.playedDay()).contains(Duration.ofSeconds(60));
        assertThat(life.keeps()).isFalse();
        assertThat(life.stages())
                .extracting(stage -> stage.name() + " " + stage.after() + " " + stage.notice())
                .containsExactly("Young 0 ", "Old 30 Grey");
        assertThat(life.grows())
                .containsExactly(new net.ofatech.helixcore.domain.model.need.Aging.Growth("strength", 0.1, 0, 3));
        assertThat(only(net.ofatech.helixcore.domain.model.need.Aging.OfItem.class))
                .isEqualTo(new net.ofatech.helixcore.domain.model.need.Aging.OfItem("Milk", "Cheese", 4));
    }

    @Test
    void aPackWritesYearDaysAndPerYear() {
        assertThat(packs.load("ages.json", """
                {"aging": [{"id": "demo:life", "name": "Life", "yearDays": 365, "keeps": false,
                  "stages": [{"name": "Young", "after": 0}],
                  "grows": [{"trait": "strength", "perDay": 0.1, "perYear": 1, "most": 10}]}]}""")).isEmpty();

        var life = only(net.ofatech.helixcore.domain.model.need.Aging.class);
        assertThat(life.yearDays()).hasValue(Duration.ofDays(365));
        assertThat(life.grows())
                .containsExactly(new net.ofatech.helixcore.domain.model.need.Aging.Growth("strength", 0.1, 1, 10));
    }

    @Test
    void aYearBelowOneDayIsRefusedWhenThePackLoads() {
        assertThat(packs.load("bad.json", """
                {"aging": [{"id": "demo:life", "name": "Life", "yearDays": 0, "grows": []}]}""")).singleElement().asString().contains("yearDays", "one or more");
    }

    @Test
    void aCinematicWithNoSuchShotIsRefusedWhenThePackLoads() {
        String pack = """
                {"abilities": [{"id": "demo:cut", "name": "Cut", "onUse": [
                  {"do": "cinematic", "shot": "%s", "time": 2}]}]}
                """;

        assertThat(packs.load("good.json", pack.formatted("orbit"))).isEmpty();
        assertThat(packs.load("typo.json", pack.formatted("orbt")))
                .singleElement()
                .asString()
                .contains("orbt", "orbit, front or above");
    }

    @Test
    void aValueBelowZeroOnAMultipliedTraitIsRefusedWhenThePackLoads() {
        String pack = """
                {"species": [{"id": "demo:sick", "name": "Sick", "tags": ["sick"], "gives": [
                  {"trait": "%s", "value": %s}]}]}
                """;

        assertThat(packs.load("root.json", pack.formatted("helixcore:move-speed", "0")))
                .isEmpty();
        assertThat(packs.load("weak.json", pack.formatted("helixcore:strength", "-0.3")))
                .isEmpty();
        assertThat(packs.load("sick.json", pack.formatted("helixcore:move-speed", "-0.3")))
                .singleElement()
                .asString()
                .contains("helixcore:move-speed", "-0.3");
    }

    @Test
    void aPackNamesTheInstanceEffectDamageAndShakeActions() {
        assertThat(packs.load("actions.json", """
                {"reactions": [{"when": "demo:go", "do": [
                  {"do": "enterInstance", "instance": "demo:realm"},
                  {"do": "leaveInstance"},
                  {"do": "effect", "target": "around", "range": 4, "effect": "Lucky", "time": 5},
                  {"do": "damage", "target": "around", "range": 2, "amount": 3},
                  {"do": "shake", "effect": "Quake", "intensity": 2}]}]}""")).isEmpty();

        assertThat(only(List.class).toArray())
                .containsExactly(
                        new Action.EnterInstance("demo:realm"),
                        new Action.LeaveInstance(),
                        new Action.Effect(Target.AROUND, 4, "Lucky", Duration.ofSeconds(5)),
                        new Action.Damage(Target.AROUND, 2, 3),
                        new Action.Shake(Target.SELF, 0, "Quake", 2));
    }

    @Test
    void aPackGivesAWorldALevelRange() {
        var given = new java.util.ArrayList<net.ofatech.helixcore.domain.model.creature.Area>();
        packs.areas(given::add);

        assertThat(packs.load("areas.json", """
                {"areas": [{"world":"den","lowest":50,"highest":60,"hunters":["Wolf","Bear"]},
                           {"world":"plain","lowest":10,"highest":20}]}""")).isEmpty();
        assertThat(packs.load("bad.json", "{\"areas\": [{\"world\": \"den\", \"lowest\": 60, \"highest\": 50}]}"))
                .singleElement()
                .asString()
                .contains("den");
        assertThat(given)
                .containsExactly(
                        new net.ofatech.helixcore.domain.model.creature.Area("den", 50, 60, List.of("Wolf", "Bear")),
                        new net.ofatech.helixcore.domain.model.creature.Area("plain", 10, 20));
    }

    @Test
    void aPackTargetsTheCreaturesAroundAndAnUnknownTargetIsReported() {
        assertThat(packs.load("creatures.json", """
                {"reactions": [{"when": "demo:go", "do": [
                  {"do": "damage", "target": "creatures-around", "range": 2, "amount": 3}]}]}""")).isEmpty();
        assertThat(only(List.class).toArray()).containsExactly(new Action.Damage(Target.CREATURES_AROUND, 2, 3));

        assertThat(packs.load("wrong.json", """
                {"reactions": [{"when": "demo:go", "do": [
                  {"do": "damage", "target": "monsters-around", "range": 2, "amount": 3}]}]}""")).singleElement().asString().contains("MONSTERS_AROUND");
    }

    @Test
    void aPackWritesALevelMilestone() {
        assertThat(packs.load("miles.json", """
                {"milestones": [{"id": "demo:ten", "minLevel": 10, "choice": "demo:mage",
                  "gives": [{"ability": "demo:sight"}]}]}""")).isEmpty();

        var milestone = only(net.ofatech.helixcore.domain.model.progress.Leveling.Milestone.class);
        assertThat(milestone.minLevel()).isEqualTo(10);
        assertThat(milestone.choice()).contains("demo:mage");
        assertThat(milestone.gives()).hasSize(1);
    }

    @Test
    void theTestPackThatShipsInTheRepositoryLoadsWithoutAProblem() throws java.io.IOException {
        String json = java.nio.file.Files.readString(java.nio.file.Path.of("packs", "helix-test.json"));

        assertThat(packs.load("helix-test.json", json)).isEmpty();
        assertThat(calls).as("it registers something of every kind").hasSizeGreaterThan(40);
    }

    @Test
    void aCreatureRemembersOnlyWhenItsPackSaysSo() {
        assertThat(packs.load("plain.json", "{\"creatures\": [{\"role\": \"Wolf\"}]}"))
                .isEmpty();
        assertThat(only(Creature.class).memory()).isEmpty();

        calls.clear();
        assertThat(packs.load("default.json", "{\"creatures\": [{\"role\": \"Wolf\", \"memory\": {}}]}"))
                .isEmpty();
        assertThat(only(Creature.class).memory()).contains(CreatureMemory.Rules.DEFAULT);

        calls.clear();
        assertThat(packs.load("own.json", """
                {"creatures": [{"role": "Wolf", "memory": {"players": 4, "friendly": true, "regardDays": 0.5,
                  "familiarityDays": 2, "hostileAt": -0.6, "friendlyAt": 0.7, "learns": {"killRegard": 0.9}}}]}""")).isEmpty();
        assertThat(only(Creature.class).memory())
                .contains(new CreatureMemory.Rules(
                        4,
                        true,
                        Duration.ofHours(12),
                        Duration.ofDays(2),
                        -0.6,
                        0.7,
                        new CreatureMemory.Learning(0.1, 0.05, 0.1, 0.9, 16, 0.02, 12)));
    }

    @Test
    void anNpcOfAPackTakesOnlyAPlainItemItNames() {
        assertThat(packs.load("gifts.json", """
                {"npcs": [{"role": "Baker", "hint": "Give bread", "takes": ["Food_Bread"]}]}""")).isEmpty();
        net.ofatech.helixcore.api.NpcsApi.Handler handler = only(net.ofatech.helixcore.api.NpcsApi.Handler.class);

        assertThat(handler.used(holding("food_bread", true))).isTrue();
        assertThat(taken).isEqualTo(1);
        assertThat(handler.used(holding("Food_Bread", false)))
                .as("named or empowered")
                .isFalse();
        assertThat(handler.used(holding("Weapon_Sword", true))).isFalse();
        assertThat(handler.used(holding(null, false))).isFalse();
        assertThat(taken).isEqualTo(1);

        assertThat(packs.load("nothing.json", "{\"npcs\": [{\"role\": \"Baker\", \"hint\": \"Hi\"}]}"))
                .singleElement()
                .asString()
                .contains("takes");
    }

    private int taken;

    private net.ofatech.helixcore.api.NpcsApi.Use holding(String item, boolean plain) {
        return new net.ofatech.helixcore.api.NpcsApi.Use() {
            @Override
            public PlayerId player() {
                return ANA;
            }

            @Override
            public PlayerId npc() {
                return ANA;
            }

            @Override
            public String role() {
                return "Baker";
            }

            @Override
            public Optional<String> item() {
                return Optional.ofNullable(item);
            }

            @Override
            public int count() {
                return item == null ? 0 : 2;
            }

            @Override
            public boolean plain() {
                return plain;
            }

            @Override
            public boolean take(int count) {
                taken += count;
                return true;
            }
        };
    }

    @Test
    void aPackAddsABestiaryEntryWithItsParts() {
        assertThat(packs.load("beasts.json", """
                {"bestiary": [{"id": "mypack:wyrm", "name": "Wyrm", "roles": ["My_Dragon"],
                  "seen": [{"heading": "Habits"}, {"text": "Sleeps."}],
                  "defeated": [{"fact": "Weak to", "value": "Ice"}]}]}""")).isEmpty();
        var entry = only(net.ofatech.helixcore.api.BestiaryApi.Entry.class);
        assertThat(entry.id()).isEqualTo("mypack:wyrm");
        assertThat(entry.roles()).containsExactly("My_Dragon");
        assertThat(entry.seen()).extracting(part -> part.kind().name()).containsExactly("HEADING", "PARAGRAPH");
        assertThat(entry.defeated()).extracting(part -> part.kind().name()).containsExactly("FACT");
    }

    @Test
    void aPackNamesRivalsAndExcludesRoles() {
        assertThat(packs.load("rivals.json", """
                {"neverRivals": ["My_Dragon", "My_Horse"],
                 "creatures": [{"role": "Wolf", "rival": {"chance": 0.5, "escapes": 1, "names": ["Grak"],
                   "scars": {"Fire": {"title": "the Burned", "slot": "Face", "attachment": "Burn"},
                             "Ice": {"title": "the Cold"}},
                   "actions": [{"do": "xp", "amount": 50}]}}]}""")).isEmpty();
        assertThat(calls).contains(List.of("My_Dragon"), List.of("My_Horse"));
        assertThat(only(RivalKind.class))
                .isEqualTo(new RivalKind(
                        0.5,
                        1,
                        List.of("Grak"),
                        Map.of("Fire", "the Burned", "Ice", "the Cold"),
                        Map.of("Fire", new RivalKind.Art("Face", "Burn")),
                        List.of(new Action.Xp(50))));

        calls.clear();
        assertThat(packs.load("usual.json", """
                {"creatures": [{"role": "Wolf", "rival": {"names": ["Grak"]}}]}""")).isEmpty();
        assertThat(only(RivalKind.class))
                .isEqualTo(new RivalKind(0.25, 2, List.of("Grak"), Map.of(), Map.of(), List.of()));

        assertThat(packs.load("nameless.json", "{\"creatures\": [{\"role\": \"Wolf\", \"rival\": {}}]}"))
                .singleElement()
                .asString()
                .startsWith("nameless.json: creatures[0]");
    }

    @Test
    void anEncounterRewardWaitsTwentyHoursUnlessItsPackSaysOtherwise() {
        assertThat(packs.load("den.json", """
                {"encounterRewards": [{"id": "mypack:den", "actions": [{"do": "xp", "amount": 50}]}]}""")).isEmpty();
        assertThat(only(EncounterReward.class))
                .isEqualTo(new EncounterReward("mypack:den", List.of(new Action.Xp(50)), Duration.ofHours(20)));

        calls.clear();
        assertThat(packs.load("daily.json", """
                {"encounterRewards": [{"actions": []}, {"id": "mypack:den", "waitHours": 0.5}]}"""))
                .singleElement()
                .asString()
                .startsWith("daily.json: encounterRewards[0]");
        assertThat(only(EncounterReward.class).cooldown()).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    void anActionCanChangeWhatCreaturesThink() {
        assertThat(packs.load("feed.json", """
                {"reactions": [{"when": "fed", "do": [
                  {"do": "regard", "target": "looked-at", "range": 6, "amount": 0.2, "familiarity": 0.1}]}]}""")).isEmpty();
        assertThat(calls.toString()).contains(new Action.Regard(Target.LOOKED_AT, 6, 0.1, 0.2).toString());
    }

    @Test
    void aFileThatCannotBeReadIsNamedAndThePacksAfterItStillLoad(@org.junit.jupiter.api.io.TempDir Path folder)
            throws java.io.IOException {
        Files.writeString(folder.resolve("a.json"), "{\"slots\": [{\"id\": \"ring\", \"name\": \"Ring\"}]}");
        Files.write(folder.resolve("b.json"), new byte[] {'{', (byte) 0xC3, '}'});
        Files.createDirectory(folder.resolve("c.json"));
        Files.writeString(folder.resolve("d.json"), "{ not json");
        Files.writeString(folder.resolve("e.json"), "{\"slots\": [{\"id\": \"belt\", \"name\": \"Belt\"}]}");
        Files.writeString(folder.resolve("notes.txt"), "not a pack");

        Map<String, List<String>> problems = packs.loadFolder(folder);

        assertThat(problems).containsOnlyKeys("a.json", "b.json", "c.json", "d.json", "e.json");
        assertThat(problems.get("a.json")).isEmpty();
        assertThat(problems.get("b.json")).singleElement().asString().startsWith("b.json: could not be read");
        assertThat(problems.get("c.json")).singleElement().asString().startsWith("c.json: could not be read");
        assertThat(problems.get("d.json")).singleElement().asString().startsWith("d.json: not a JSON object");
        assertThat(problems.get("e.json")).isEmpty();
        assertThat(calls)
                .containsExactly(
                        List.of("packs", 0, new AccessorySlot("ring", "Ring", 1)),
                        List.of("packs", 0, new AccessorySlot("belt", "Belt", 1)));
    }

    private static String slot(String id) {
        return "{\"slots\": [{\"id\": \"" + id + "\", \"name\": \"N\"}]}";
    }

    private static void write(Path root, String file, String json) throws java.io.IOException {
        Path folder = Files.createDirectories(root.resolve("HelixCore").resolve("packs"));
        Files.writeString(folder.resolve(file), json);
    }

    @Test
    void otherModsPacksLoadByModAndFileNameAndABadOneStopsNothing(@org.junit.jupiter.api.io.TempDir Path mods)
            throws java.io.IOException {
        write(mods.resolve("z"), "b.json", slot("third"));
        write(mods.resolve("z"), "a.json", "{ not json");
        write(mods.resolve("y"), "Z.json", slot("first"));
        write(mods.resolve("y"), "a.json", slot("second"));
        Files.createDirectories(mods.resolve("none"));
        Map<String, Path> roots = new java.util.LinkedHashMap<>();
        roots.put("g:Zed", mods.resolve("z"));
        roots.put("g:Empty", mods.resolve("none"));
        roots.put("g:Alpha", mods.resolve("y"));

        Map<String, List<String>> problems = packs.loadMods(roots);

        assertThat(problems.keySet())
                .containsExactly("g:Alpha/Z.json", "g:Alpha/a.json", "g:Zed/a.json", "g:Zed/b.json");
        assertThat(problems.get("g:Zed/a.json")).singleElement().asString().startsWith("g:Zed/a.json: not a JSON");
        assertThat(calls)
                .extracting(call -> ((AccessorySlot) call.get(2)).id())
                .containsExactly("first", "second", "third");
        assertThat(mods.resolve("none").resolve("HelixCore")).doesNotExist();
    }

    @Test
    void aPackInsideAJarIsReadTheSameWay(@org.junit.jupiter.api.io.TempDir Path mods) throws java.io.IOException {
        try (var jar = java.nio.file.FileSystems.newFileSystem(mods.resolve("mod.jar"), Map.of("create", "true"))) {
            write(jar.getPath("/"), "a.json", slot("ring"));

            assertThat(packs.loadMods(Map.of("g:Jar", jar.getPath("/")))).containsOnlyKeys("g:Jar/a.json");
        }
        assertThat(only(AccessorySlot.class).id()).isEqualTo("ring");
    }

    @Test
    void aGroupTypeSaysWhatItsRanksMayDoAndWhetherItGoesToWar() {
        List<String> problems = packs.load("types.json", """
                {"groupTypes": [
                    {"id": "a", "name": "A", "ranks": ["cub", "alpha"], "permissions": {"kick": "betta"}},
                    {"id": "b", "name": "B", "ranks": ["cub", "alpha"], "permissions": {"fly": "cub"}},
                    {"id": "c", "name": "C", "ranks": ["cub", "alpha"], "war": true, "permissions": {"invite": "cub"}},
                    {"id": "d", "name": "D", "ranks": ["alpha"], "friendlyFire": true}]}""");

        assertThat(problems).hasSize(2);
        assertThat(problems.get(0)).startsWith("types.json: groupTypes[0]").contains("betta");
        assertThat(problems.get(1)).startsWith("types.json: groupTypes[1]").contains("fly");
        var types = calls.stream()
                .map(call -> (net.ofatech.helixcore.domain.model.group.Group.Type) call.getLast())
                .toList();
        assertThat(types).extracting(type -> type.id()).containsExactly("c", "d");
        assertThat(types).extracting(type -> type.war()).containsExactly(true, false);
        assertThat(types).extracting(type -> type.friendlyFire()).containsExactly(false, true);
        assertThat(types.get(0).permissions())
                .containsExactly(Map.entry(net.ofatech.helixcore.domain.model.group.Group.Permission.INVITE, "cub"));
        assertThat(types.get(1).permissions()).isEmpty();
    }

    @Test
    void aGroupTypeSaysHowManyOfItsGroupsAPlayerCanBeIn() {
        assertThat(packs.load("types.json", """
                {"groupTypes": [{"id": "pack", "name": "Pack", "ranks": ["alpha"]},
                                {"id": "guild", "name": "Guild", "ranks": ["master"], "perPlayer": 3}]}""")).isEmpty();

        assertThat(calls)
                .extracting(call -> ((net.ofatech.helixcore.domain.model.group.Group.Type) call.getLast()).perPlayer())
                .containsExactly(1, 3);
    }

    @Test
    void aGroupTypeSaysWhetherItsMembersMayHide() {
        assertThat(packs.load("types.json", """
                {"groupTypes": [{"id": "pack", "name": "Pack", "ranks": ["alpha"]},
                                {"id": "coven", "name": "Coven", "ranks": ["elder"], "secret": true}]}""")).isEmpty();

        assertThat(calls)
                .extracting(call -> ((net.ofatech.helixcore.domain.model.group.Group.Type) call.getLast()).secret())
                .containsExactly(false, true);
    }

    @Test
    void anIfActionReadsItsConditionAndBothBranches() {
        assertThat(packs.load("if.json", """
                {"reactions": [{"when": "hit", "do": [
                  {"do": "if", "when": "not:airborne",
                   "then": [{"do": "xp", "amount": 1}],
                   "else": [{"do": "xp", "amount": 2}, {"do": "xp", "amount": 3}]}]}]}
                """)).isEmpty();

        Action.If branch = (Action.If) calls.stream()
                .flatMap(List::stream)
                .filter(List.class::isInstance)
                .flatMap(list -> ((List<?>) list).stream())
                .filter(Action.If.class::isInstance)
                .findFirst()
                .orElseThrow();
        assertThat(branch.then()).hasSize(1);
        assertThat(branch.otherwise()).hasSize(2);
        assertThat(branch.when().holds(ANA, new net.ofatech.helixcore.domain.ports.PlayerFacts() {
                    @Override
                    public boolean inSunlight(PlayerId player) {
                        return false;
                    }

                    @Override
                    public double healthFraction(PlayerId player) {
                        return 1;
                    }

                    @Override
                    public boolean night(PlayerId player) {
                        return false;
                    }
                }))
                .as("not airborne, as far as anyone knows")
                .isTrue();
    }

    @Test
    void aPackRegistersWhatCodeWould() {
        List<String> problems = packs.load("demo.json", """
                {
                  "energies": [{"id": "blood", "name": "Blood", "max": 20}],
                  "abilities": [{
                    "id": "demo:shockwave", "name": "Shockwave", "category": "Storm",
                    "cooldown": 8, "cost": {"energy": "mana", "amount": 30}, "maxMastery": 5,
                    "onUse": [
                      {"do": "damage", "target": "around", "range": 5, "amount": 8},
                      {"do": "push", "target": "around", "range": 5, "speed": 12},
                      {"do": "bonus", "trait": "demo:speed", "value": 1.5, "time": 4}
                    ],
                    "onPerfectCombo": [{"do": "enterForm", "form": "demo:wolf"}]
                  }],
                  "combos": [{"id": "demo:finisher", "result": "demo:shockwave", "steps": [
                    {"ability": "demo:jab", "within": 0.6},
                    {"ability": "demo:kick", "within": 0.6, "perfect": [0.25, 0.45]}
                  ]}],
                  "genes": [{"id": "demo:wolf", "dormant": true, "alleles": [
                    {"id": "wolf", "dominance": 1, "gives": [{"species": "werewolf"}, {"energy": "blood"}]},
                    {"id": "none"}
                  ]}],
                  "races": [{"id": "demo:lupine", "name": "Lupine", "genes": {
                    "demo:wolf": {"fixed": ["wolf", "none"]},
                    "demo:eyes": {"chosen": ["amber", "grey"]},
                    "demo:blood": {"rolled": {"a": 3, "o": 1}}
                  }}],
                  "trees": [{"id": "demo:pack", "name": "Pack", "nodes": [
                    {"id": "howl", "name": "Howl", "cost": 2, "gives": [{"ability": "demo:howl"}]},
                    {"id": "alpha", "name": "Alpha", "requires": ["howl"], "gives": [{"trait": "demo:speed", "value": 1.2}]}
                  ]}],
                  "quests": [{"id": "demo:hunt", "name": "Hunt", "skillPoints": 2,
                    "tasks": [{"signal": "ability:demo:howl", "target": 3}]}],
                  "forms": [{"id": "demo:wolf", "name": "Wolf", "lasts": 30, "cooldown": 60,
                    "gives": [{"look": "model", "value": "Wolf"}]}],
                  "slots": [{"id": "ring", "name": "Ring", "count": 2}],
                  "items": [{"item": "demo:power_ring", "slot": "ring", "gives": [{"ability": "demo:construct"}]}]
                }
                """);

        assertThat(problems).isEmpty();
        assertThat(only(Resource.class)).isEqualTo(new Resource("blood", "Blood", 20, 0));

        ScriptedAbility ability = only(ScriptedAbility.class);
        assertThat(ability.id()).isEqualTo("demo:shockwave");
        assertThat(ability.activation()).isEqualTo(Activation.PRESS);
        assertThat(ability.displayName()).isEqualTo("Shockwave");
        assertThat(ability.category()).isEqualTo("Storm");
        assertThat(ability.cooldown(AbilityInstance.FRESH)).isEqualTo(Duration.ofSeconds(8));
        assertThat(ability.cost()).contains(new Cost("mana", 30));
        assertThat(ability.maxMastery()).isEqualTo(5);
        calls.clear();
        ability.onUse(ANA, new AbilityUse(AbilityInstance.FRESH, AbilityUse.Kind.PRESSED, Optional.empty()));
        assertThat(calls)
                // A scripted ability casts: its school is its category, and with no cast time it is at once.
                .containsExactly(List.of(
                        ANA,
                        "Storm",
                        Duration.ZERO,
                        List.of(
                                new Action.Damage(Target.AROUND, 5, 8),
                                new Action.Push(Target.AROUND, 5, 12),
                                new Action.Bonus("demo:speed", 1.5, Duration.ofSeconds(4)))));
    }

    @Test
    void radiationMayChangeOnlyAGeneWhoseAuthorSaysSo() {
        assertThat(packs.load("demo.json", """
                {"genes": [{"id": "demo:plain", "alleles": [{"id": "a"}]},
                           {"id": "demo:open", "radiation": true, "alleles": [{"id": "a"}]}]}
                """)).isEmpty();

        assertThat(calls.stream()
                        .flatMap(List::stream)
                        .filter(Gene.class::isInstance)
                        .map(Gene.class::cast)
                        .filter(Gene::radiation)
                        .map(Gene::id))
                .containsExactly("demo:open");
        assertThat(Gene.of("g", new Gene.Allele("a", 0, List.of())).radiation()).isFalse();
        var open = Gene.of("g", new Gene.Allele("a", 0, List.of())).openToRadiation();
        assertThat(open.asCodominant().radiation() && open.startingDormant().radiation())
                .isTrue();
    }

    @Test
    void theRestOfAPackReadsAsItsModel() {
        packs.load("demo.json", """
                {
                  "combos": [{"id": "demo:finisher", "result": "demo:shockwave", "steps": [
                    {"ability": "demo:jab", "within": 0.6},
                    {"ability": "demo:kick", "within": 0.6, "perfect": [0.25, 0.45]}
                  ]}],
                  "genes": [{"id": "demo:wolf", "dormant": true, "alleles": [
                    {"id": "wolf", "dominance": 1, "gives": [{"species": "werewolf"}, {"energy": "blood"}]},
                    {"id": "none"}
                  ]}],
                  "races": [{"id": "demo:lupine", "name": "Lupine", "genes": {
                    "demo:wolf": {"fixed": ["wolf", "none"]},
                    "demo:eyes": {"chosen": ["amber", "grey"]},
                    "demo:blood": {"rolled": {"a": 3, "o": 1}}
                  }}],
                  "trees": [{"id": "demo:pack", "name": "Pack", "nodes": [
                    {"id": "howl", "name": "Howl", "cost": 2, "gives": [{"ability": "demo:howl"}]},
                    {"id": "alpha", "name": "Alpha", "requires": ["howl"], "gives": [{"trait": "demo:speed", "value": 1.2}]}
                  ]}],
                  "quests": [{"id": "demo:hunt", "name": "Hunt", "skillPoints": 2, "requires": ["demo:first"],
                    "tasks": [{"signal": "ability:demo:howl", "target": 3}]}],
                  "forms": [{"id": "demo:wolf", "name": "Wolf", "lasts": 30, "cooldown": 60,
                    "gives": [{"look": "model", "value": "Wolf"}]}],
                  "slots": [{"id": "ring", "name": "Ring", "count": 2}],
                  "items": [{"item": "demo:power_ring", "slot": "ring", "gives": [{"ability": "demo:construct"}]}]
                }
                """);

        Combo combo = only(Combo.class);
        assertThat(combo.result()).isEqualTo("demo:shockwave");
        assertThat(combo.steps().get(1).maxGap()).isEqualTo(Duration.ofMillis(600));
        assertThat(combo.steps().get(1).perfect()).isPresent();
        assertThat(combo.steps().get(0).perfect()).isEmpty();

        Gene gene = only(Gene.class);
        assertThat(gene.initial()).isEqualTo(Gene.Expression.DORMANT);
        assertThat(gene.alleles().get(0).gives())
                .containsExactly(
                        new net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag("werewolf"),
                        new EnergyAccess("blood"));
        assertThat(gene.alleles().get(1).dominance()).isZero();

        assertThat(only(Race.class).loci())
                .containsOnly(
                        Map.entry("demo:wolf", new Race.Fixed("wolf", "none")),
                        Map.entry("demo:eyes", new Race.Chosen(List.of("amber", "grey"))),
                        Map.entry("demo:blood", new Race.Rolled(Map.of("a", 3, "o", 1))));

        SkillTree tree = only(SkillTree.class);
        assertThat(tree.nodes().get(0))
                .isEqualTo(new SkillTree.Node("howl", "Howl", 2, Set.of(), List.of(new AbilityGrant("demo:howl"))));
        assertThat(tree.nodes().get(1))
                .isEqualTo(new SkillTree.Node(
                        "alpha", "Alpha", 1, Set.of("howl"), List.of(new TraitBonus("demo:speed", 1.2))));

        assertThat(only(Quest.class))
                .isEqualTo(new Quest(
                        "demo:hunt",
                        "Hunt",
                        List.of(new Quest.Task("ability:demo:howl", 3)),
                        2,
                        List.of(),
                        List.of("demo:first")));
        assertThat(only(Form.class))
                .isEqualTo(new Form(
                        "demo:wolf",
                        "Wolf",
                        List.of(new Look("model", "Wolf")),
                        Optional.of(Duration.ofSeconds(30)),
                        Duration.ofSeconds(60)));
        assertThat(only(AccessorySlot.class)).isEqualTo(new AccessorySlot("ring", "Ring", 2));
        assertThat(only(ItemPower.class))
                .isEqualTo(new ItemPower(
                        "demo:power_ring", ItemPower.Where.ACCESSORY, List.of(new AbilityGrant("demo:construct"))));
        assertThat(calls).contains(List.of("demo:power_ring", "ring"));
    }

    @Test
    void aPackSaysWhatADangerGivesAndAnUnknownDangerIsOnlyWarnedAbout() {
        assertThat(packs.load("sun.json", """
                {"stronger": [
                  {"trait": "sun:born", "danger": "multiversaltale:radiation",
                   "gives": [{"trait": "helixcore:strength", "value": 0.5}]},
                  {"trait": "sun:born", "danger": "later:acid", "gives": [{"ability": "sun:fly"}]}],
                 "genes": [{"id": "sun:blood", "alleles": [{"id": "a", "gives":
                   [{"trait": "helixcore:danger-weak-later:fog", "value": 1}]}]}],
                 "abilities": [{"id": "sun:other", "onUse": [{"do": "mod:alarm", "danger": "high"}]}]}"""))
                .containsExactly("sun.json: stronger[1]: stronger gives only trait bonuses");
        assertThat(only(net.ofatech.helixcore.domain.model.need.Stronger.class))
                .isEqualTo(new net.ofatech.helixcore.domain.model.need.Stronger(
                        "sun:born", "multiversaltale:radiation", List.of(new TraitBonus("helixcore:strength", 0.5))));

        assertThat(packs.unknownDangers(Set.of("multiversaltale:radiation")))
                .containsExactly("sun.json: genes[0]: unknown danger later:fog");
        assertThat(packs.unknownDangers(Set.of("multiversaltale:radiation", "later:fog")))
                .isEmpty();
    }

    @Test
    void aWrongEntryIsReportedWithWhereItIsAndTheRestStillLoads() {
        List<String> problems = packs.load("bad.json", """
                {
                  "energies": [{"id": "rage", "name": "Rage"}, {"id": "chi", "name": "Chi", "max": 50, "perSecond": 1}],
                  "abilities": [{"id": "demo:x", "onUse": [{"do": "explode"}]}],
                  "forms": "wolf"
                }
                """);

        assertThat(problems)
                .containsExactly(
                        "bad.json: energies[0]: missing \"max\"",
                        "bad.json: abilities[0]: unknown action explode",
                        "bad.json: forms must be a list");
        assertThat(only(Resource.class)).isEqualTo(new Resource("chi", "Chi", 50, 1));
        assertThat(packs.load("worse.json", "[]")).hasSize(1);
    }

    @Test
    void aGroupPerkOfAPackKeepsEveryNumberItSays() {
        assertThat(packs.load("perks.json", """
                {"groupPerks": [{"id": "demo:pack", "name": "Pack", "type": "pack", "minLevel": 3,
                  "minOnline": 2, "minNearby": 1, "radius": 12.5, "minRank": "alpha", "nearbyCap": 4,
                  "minDays": 7, "gives": [{"trait": "speed", "value": 2}],
                  "perNearby": [{"trait": "power", "base": 1.5, "perPoint": 0.5}]}]}""")).isEmpty();

        var perk = only(net.ofatech.helixcore.domain.model.group.Group.Perk.class);
        assertThat(perk.id()).isEqualTo("demo:pack");
        assertThat(perk.type()).contains("pack");
        assertThat(List.of(perk.minLevel(), perk.minOnline(), perk.minNearby(), perk.nearbyCap(), perk.minDays()))
                .containsExactly(3, 2, 1, 4, 7);
        assertThat(perk.radius()).isEqualTo(12.5);
        assertThat(perk.minRank()).isEqualTo("alpha");
        assertThat(perk.gives())
                .containsExactly(new net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus("speed", 2));
        assertThat(perk.perNearby())
                .containsExactly(
                        new net.ofatech.helixcore.domain.model.progress.Leveling.Attribute.Scaling("power", 1.5, 0.5));
    }

    @Test
    void aCycleOfAPackMakesAPhaseConditionThatHoldsOnItsDaysOnly() {
        assertThat(packs.load("moon.json", """
                {"cycles": [{"id": "my:moon", "name": "Moon", "days": 16,
                   "phases": [{"name": "Full", "from": 8, "to": 9}, {"name": "New", "from": 10, "to": 11}]}],
                 "needs": [{"energy": "blood", "drain": 1, "refill": 1, "when": "phase:my:moon,Full"}]}""")).isEmpty();
        GeneTrigger.Condition full =
                only(net.ofatech.helixcore.domain.model.need.Need.class).met();
        long[] day = {8};
        PlayerFacts facts = new Still() {
            @Override
            public long day(PlayerId player) {
                return day[0];
            }
        };

        assertThat(full.holds(ANA, facts)).isTrue();
        day[0] = 10;
        assertThat(full.holds(ANA, facts)).isFalse();
        day[0] = 24;
        assertThat(full.holds(ANA, facts)).as("the next round").isTrue();

        calls.clear();
        assertThat(packs.load("dark.json", """
                {"needs": [{"energy": "blood", "drain": 1, "refill": 1, "when": "not:phase:my:moon,Full"}]}""")).isEmpty();
        var notFull = only(net.ofatech.helixcore.domain.model.need.Need.class).met();
        assertThat(notFull.holds(ANA, facts)).isFalse();
        day[0] = 10;
        assertThat(notFull.holds(ANA, facts)).isTrue();
    }

    @Test
    void eachMovementWordOfAPackAsksAboutThatMovement() {
        for (String word : List.of(
                "airborne",
                "sneaking",
                "sprinting",
                "swimming",
                "flying",
                "gliding",
                "climbing",
                "sliding",
                "falling",
                "sleeping",
                "sitting",
                "riding",
                "rolling")) {
            calls.clear();
            assertThat(packs.load(word + ".json", """
                    {"reactions": [{"when": "hit", "do": [
                      {"do": "if", "when": "%s", "then": [{"do": "xp", "amount": 1}]}]}]}""".formatted(word))).isEmpty();
            List<String> asked = new ArrayList<>();
            branch().when().holds(ANA, new Still() {
                @Override
                public boolean moving(PlayerId player, String state) {
                    asked.add(state);
                    return true;
                }
            });
            assertThat(asked).containsExactly(word);
        }
        assertThat(packs.load("typo.json", """
                {"reactions": [{"when": "hit", "do": [
                  {"do": "if", "when": "swiming", "then": [{"do": "xp", "amount": 1}]}]}]}""").toString())
                .as("the refusal names every word")
                .contains(
                        "airborne",
                        "sneaking",
                        "sprinting",
                        "swimming",
                        "flying",
                        "gliding",
                        "climbing",
                        "sliding",
                        "falling",
                        "sleeping",
                        "sitting",
                        "riding",
                        "rolling");
    }

    @Test
    void airborneIsOffTheGroundOutOfFluidAndNotClimbing() {
        assertThat(PlayerFacts.airborne(false, false, false)).isTrue();
        assertThat(PlayerFacts.airborne(true, false, false)).isFalse();
        assertThat(PlayerFacts.airborne(false, true, false)).isFalse();
        assertThat(PlayerFacts.airborne(false, false, true)).isFalse();
    }

    @Test
    void aFormOfAPackCanDenyAnEnergyChangeALookAndLeaveATrail() {
        assertThat(packs.load("gives.json", """
                {"forms": [{"id": "my:beast", "name": "Beast", "gives": [
                  {"denyEnergy": "mana"}, {"look": "eyes", "value": "red"}, {"trail": "Smoke"}]}]}""")).isEmpty();

        assertThat(only(Form.class).gives())
                .containsExactly(
                        new net.ofatech.helixcore.domain.model.power.Contribution.EnergyDenied("mana"),
                        new Look("eyes", "red"),
                        new net.ofatech.helixcore.domain.model.power.Contribution.Trail("Smoke"));
    }

    @Test
    void anAbilityOfAPackKeepsItsDailyUses() {
        assertThat(packs.load("daily.json", """
                {"abilities": [{"id": "my:nova", "name": "Nova", "dailyUses": 3}]}""")).isEmpty();

        assertThat(only(net.ofatech.helixcore.domain.model.ability.Ability.class)
                        .dailyUses())
                .isEqualTo(3);
    }

    @Test
    void anAbilityOfAPackKeepsItsWordsAndItsCastTime() {
        assertThat(packs.load("cast.json", """
                {"abilities": [{"id": "my:nova", "name": "Nova", "incantation": "Ignis", "castTime": 1.5,
                  "onUse": [{"do": "xp", "amount": 1}]}]}""")).isEmpty();
        ScriptedAbility ability = only(ScriptedAbility.class);

        assertThat(ability.incantation()).isEqualTo("Ignis");
        calls.clear();
        ability.onUse(ANA, new AbilityUse(AbilityInstance.FRESH, AbilityUse.Kind.PRESSED, Optional.empty()));
        assertThat(calls.getFirst().get(2)).isEqualTo(Duration.ofMillis(1500));
    }

    @Test
    void anAbilityOfAPackSaysThatItMovesItsUser() {
        assertThat(packs.load("moves.json", """
                {"abilities": [{"id": "my:dash", "movesUser": true, "onUse": [{"do": "xp", "amount": 1}]}]}""")).isEmpty();

        assertThat(only(ScriptedAbility.class).movesUser()).isTrue();
    }

    @Test
    void aRaceOfAPackKeepsItsDescription() {
        assertThat(packs.load("elf.json", """
                {"races": [{"id": "my:elf", "name": "Elf", "description": "Tall and old.",
                  "genes": {"my:eyes": {"fixed": ["grey", "grey"]}}}]}""")).isEmpty();

        assertThat(only(Race.class).description()).isEqualTo("Tall and old.");
    }

    @Test
    void aTraitOfAPackStacksAsItSaysAndAddsByDefault() {
        assertThat(packs.load("traits.json", """
                {"traits": [{"id": "my:health"}, {"id": "my:speed", "stacking": "multiply", "base": 1},
                  {"id": "my:flight", "stacking": "max"}]}""")).isEmpty();

        assertThat(calls.stream()
                        .flatMap(List::stream)
                        .filter(net.ofatech.helixcore.domain.model.power.Trait.class::isInstance)
                        .map(net.ofatech.helixcore.domain.model.power.Trait.class::cast))
                .extracting(trait -> trait.id() + " " + trait.stacking() + " " + trait.base())
                .containsExactly("my:health ADD 0.0", "my:speed MULTIPLY 1.0", "my:flight MAX 0.0");
    }

    @Test
    void aMarkReactionOfAPackKeepsItsMarksDamageStatusAndActions() {
        assertThat(packs.load("steam.json", """
                {"markReactions": [{"id": "my:steam", "marks": ["wet", "fire"], "damage": 4,
                  "status": {"trait": "my:speed", "value": 0.5, "time": 3},
                  "do": [{"do": "xp", "amount": 1}]}]}""")).isEmpty();
        var reaction = only(net.ofatech.helixcore.domain.model.action.Reaction.class);

        assertThat(reaction.marks()).containsExactlyInAnyOrder("wet", "fire");
        assertThat(reaction.damage()).isEqualTo(4);
        assertThat(reaction.status()).contains(new Action.Bonus("my:speed", 0.5, Duration.ofSeconds(3)));
        assertThat(reaction.then()).hasSize(1);
    }

    @Test
    void aNodeOfAPackCanNeedMastery() {
        assertThat(packs.load("tree.json", """
                {"trees": [{"id": "my:fists", "name": "Fists", "nodes": [{"id": "master", "name": "Master",
                  "needs": [{"mastery": "my:jab", "min": 3, "label": "Jab mastery 3"}]}]}]}""")).isEmpty();

        assertThat(only(SkillTree.class).nodes().getFirst().needs())
                .containsExactly(new net.ofatech.helixcore.domain.model.progress.Requirement.Mastery(
                        "my:jab", 3, "Jab mastery 3"));
    }

    private Action.If branch() {
        return calls.stream()
                .flatMap(List::stream)
                .filter(List.class::isInstance)
                .flatMap(list -> ((List<?>) list).stream())
                .filter(Action.If.class::isInstance)
                .map(Action.If.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static class Still implements PlayerFacts {
        @Override
        public boolean inSunlight(PlayerId player) {
            return false;
        }

        @Override
        public double healthFraction(PlayerId player) {
            return 1;
        }

        @Override
        public boolean night(PlayerId player) {
            return false;
        }
    }

    @Test
    void aPackSaysHowManyBloodlinesAndRerollsAGene() {
        assertThat(packs.load("demo.json", """
                {"mixedRaces": 3,
                 "markReactions": [{"id": "demo:r", "marks": ["wet", "cold"],
                   "do": [{"do": "reroll", "gene": "demo:wolf"}]}]}
                """)).isEmpty();

        assertThat(calls).anySatisfy(args -> assertThat(args).containsExactly(3));
        assertThat(only(net.ofatech.helixcore.domain.model.action.Reaction.class)
                        .then())
                .containsExactly(new net.ofatech.helixcore.domain.model.action.Action.Reroll("demo:wolf"));
        assertThat(packs.load("demo.json", "{\"mixedRaces\": \"two\"}"))
                .containsExactly("demo.json: mixedRaces: must be a whole number");
    }

    @Test
    void aQuestAndAnOfferCanNeedAConditionOfPowers() {
        var problems = packs.load("when.json", """
                {"quests": [{"id": "demo:owl", "name": "Owl", "tasks": [{"signal": "demo:fed"}],
                    "needs": [{"when": "night", "label": "night"}]}],
                 "offers": [{"id": "demo:lamp", "name": "Lamp", "price": {"energy": "gold", "amount": 5},
                    "gives": [], "needs": [{"when": "night", "label": "night"}]}]}
                """);

        assertThat(problems).isEmpty();
        assertThat(only(net.ofatech.helixcore.domain.model.progress.Quest.class).needs())
                .allMatch(one -> one instanceof net.ofatech.helixcore.domain.model.progress.Requirement.When)
                .hasSize(1);
        assertThat(only(net.ofatech.helixcore.domain.model.progress.Offer.class).needs())
                .allMatch(one -> one instanceof net.ofatech.helixcore.domain.model.progress.Requirement.When)
                .hasSize(1);
    }

    @Test
    void aPackWritesAChooseOneOfferAndTheActionThatHandsItOut() {
        List<net.ofatech.helixcore.domain.model.offer.Offer> offers = new ArrayList<>();
        packs.chooseOffers(offers::add);

        assertThat(packs.load("offer.json", """
                {"chooseOffers": [
                   {"id": "demo:gift", "name": "A gift", "count": 2, "seconds": 45, "options": [
                     {"id": "demo:leap", "name": "Leap", "ability": "helixcore:leap"},
                     {"id": "demo:xp", "name": "Experience", "do": [{"do": "offer", "offer": "demo:plain"}]}]},
                   {"id": "demo:plain", "name": "Plain", "options": [
                     {"id": "demo:shove", "name": "Shove", "ability": "helixcore:shove"}]}]}""")).isEmpty();

        assertThat(offers).hasSize(2);
        var gift = offers.get(0);
        assertThat(gift.id()).isEqualTo("demo:gift");
        assertThat(gift.name().fallbackText()).isEqualTo("A gift");
        assertThat(gift.count()).isEqualTo(2);
        assertThat(gift.seconds()).isEqualTo(45);
        assertThat(gift.options().get(0).abilityId()).isEqualTo("helixcore:leap");
        assertThat(gift.options().get(0).actions()).isEmpty();
        assertThat(gift.options().get(1).abilityId()).isNull();
        assertThat(gift.options().get(1).actions()).containsExactly(new Action.Offer("demo:plain"));
        assertThat(offers.get(1).count()).isEqualTo(3);
        assertThat(offers.get(1).seconds()).isZero();
        assertThat(packs.load("bad.json", """
                {"chooseOffers": [{"id": "demo:empty", "name": "E", "options": [{"id": "demo:n", "name": "N"}]}]}""")).singleElement().asString().contains("chooseOffers[0]", "gives nothing");
    }

    @Test
    void homesThatAreNotAnObjectAreReported() {
        assertThat(packs.load("homes.json", "{\"homes\": [1]}"))
                .singleElement()
                .asString()
                .contains("homes");
    }

    @Test
    void anItemEntryThatIsRefusedChangesNoSlot() {
        assertThat(packs.load("items.json", """
                {"items": [{"item": "Ring", "slot": "ring", "where": "nowhere", "gives": []}]}""")).hasSize(1);

        assertThat(calls).noneMatch(call -> call.contains("ring"));
    }
}
