package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.BestiaryApi;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.api.PacksApi;
import net.ofatech.helixcore.api.TribesApi.People;
import net.ofatech.helixcore.api.kit.ScriptedAbility;
import net.ofatech.helixcore.application.kind.KindsService;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Charge;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.ability.Discovery;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Reaction;
import net.ofatech.helixcore.domain.model.action.Rite;
import net.ofatech.helixcore.domain.model.combo.Combo;
import net.ofatech.helixcore.domain.model.combo.ComboStep;
import net.ofatech.helixcore.domain.model.creature.Area;
import net.ofatech.helixcore.domain.model.creature.Creature;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.creature.EncounterScale;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.group.Bond;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;
import net.ofatech.helixcore.domain.model.item.ItemPower;
import net.ofatech.helixcore.domain.model.item.Weapon;
import net.ofatech.helixcore.domain.model.kind.Values;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.need.Air;
import net.ofatech.helixcore.domain.model.need.Breath;
import net.ofatech.helixcore.domain.model.need.Cycle;
import net.ofatech.helixcore.domain.model.need.Need;
import net.ofatech.helixcore.domain.model.need.Stronger;
import net.ofatech.helixcore.domain.model.need.Weakness;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Form;
import net.ofatech.helixcore.domain.model.power.Meter;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.model.power.Unique;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Drill;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.Routine;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.model.rival.RivalKind;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.model.tribe.HutDesign;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;
import net.ofatech.helixcore.domain.model.tribe.TribeRank;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.model.world.Resident;
import net.ofatech.helixcore.domain.model.world.Waypoint;

/** Reads data packs: turns JSON into the same registrations a mod makes in code. Format: wiki/Data-Packs.md. */
public final class JsonPacks implements PacksApi {

    // One mod id for all packs, so a pack still replaces what an earlier one registered.
    private static final String PACKS = "packs";

    private final HelixCoreApi api;
    // The cycles packs registered, by id, for the "phase" condition; a cycle may be in an earlier pack.
    private final Map<String, Cycle> cycles = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * @param api where the pack's content is registered
     */
    public JsonPacks(HelixCoreApi api) {
        this.api = api;
    }

    private volatile java.util.function.BiConsumer<String, String> scrolls = (item, ability) -> {};
    private volatile java.util.function.Consumer<Discovery> discoveries = discovery -> {};
    private volatile java.util.function.Consumer<net.ofatech.helixcore.domain.model.world.Calendar> calendars =
            calendar -> {};
    private volatile java.util.function.Consumer<Area> areas = area -> {};

    /**
     * @param areas takes an area a pack gives a world; the last pack to name a world wins
     */
    public void areas(java.util.function.Consumer<Area> areas) {
        this.areas = areas;
    }

    private volatile java.util.function.Consumer<net.ofatech.helixcore.domain.model.offer.Offer> chooseOffers =
            offer -> {};

    /**
     * @param chooseOffers takes a "choose one" offer of a pack; {@code offers} is the shop's key
     */
    public void chooseOffers(java.util.function.Consumer<net.ofatech.helixcore.domain.model.offer.Offer> chooseOffers) {
        this.chooseOffers = chooseOffers;
    }

    /**
     * @param calendars takes the server's calendar; the last pack that has one decides
     */
    public void calendars(java.util.function.Consumer<net.ofatech.helixcore.domain.model.world.Calendar> calendars) {
        this.calendars = calendars;
    }

    private volatile java.util.function.Consumer<Object> spellParts = part -> {};

    /**
     * @param spellParts registers an element or a shape of the spells players compose
     */
    public void spellParts(java.util.function.Consumer<Object> spellParts) {
        this.spellParts = spellParts;
    }

    // Both guarded by this. The uses by pack and place, until started(...) says every mod is there.
    private final Map<String, List<PackKinds.Use>> unchecked = new LinkedHashMap<>();
    private KindCheck kindCheck;
    private static final Pattern RATED = Pattern.compile("helixcore:danger-(?:immune|resistant|weak)-(.+)");
    private final Map<String, List<String>> dangers = new LinkedHashMap<>();

    /** Says what is wrong with an entry that uses a kind of an addon. */
    @FunctionalInterface
    public interface KindCheck {

        Optional<String> problem(KindsService.Type type, String kind, Values values);
    }

    /**
     * Every mod is there now: looks at the kinds that the packs loaded so far use, and from here on at those of each
     * pack as it is loaded. At load time an unknown kind says nothing, since its mod registers it later.
     *
     * @return one line per entry whose kind is missing or finds something wrong
     */
    public synchronized List<String> started(KindCheck check) {
        kindCheck = check;
        List<String> problems = new ArrayList<>();
        unchecked.forEach((place, uses) -> check(place, uses, problems));
        unchecked.clear();
        return problems;
    }

    private void check(String place, List<PackKinds.Use> uses, List<String> problems) {
        for (PackKinds.Use use : uses) {
            kindCheck
                    .problem(use.type(), use.kind(), use.values())
                    .ifPresent(problem -> problems.add(place + ": " + problem));
        }
    }

    // Looks at the kinds of an entry that was read, or keeps them until every mod is there.
    private synchronized void uses(String place, JsonObject entry, List<String> problems) {
        List<String> named = new ArrayList<>(dangersIn(entry));
        // Only here is "danger" ours: another mod's kind may use the key for something else.
        if (place.contains(": stronger[")) {
            named.add(text(entry, "danger"));
        }
        if (!named.isEmpty()) {
            dangers.put(place, named);
        }
        List<PackKinds.Use> uses = PackKinds.in(entry);
        if (kindCheck != null) {
            check(place, uses, problems);
        } else if (!uses.isEmpty()) {
            unchecked.put(place, uses);
        }
    }

    private static Map<String, Double> scales(JsonObject o) {
        Map<String, Double> scales = new HashMap<>();
        if (o.has("scales")) {
            o.getAsJsonObject("scales")
                    .entrySet()
                    .forEach(
                            scale -> scales.put(scale.getKey(), scale.getValue().getAsDouble()));
        }
        return scales;
    }

    /**
     * @param discoveries registers a pool of abilities that are discovered by fighting
     */
    public void discoveries(java.util.function.Consumer<Discovery> discoveries) {
        this.discoveries = discoveries;
    }

    private volatile java.util.function.Consumer<String> raceResets = item -> {};

    /** @param raceResets makes an item one that sends whoever uses it back to the race page */
    public void raceResets(java.util.function.Consumer<String> raceResets) {
        this.raceResets = raceResets;
    }

    /**
     * @param scrolls makes an item a scroll of an ability
     */
    public void scrolls(java.util.function.BiConsumer<String, String> scrolls) {
        this.scrolls = scrolls;
    }

    /**
     * Loads every {@code .json} file of a folder, in name order. A file that cannot be read is a problem of that
     * file only.
     *
     * @param folder the folder; made when it is not there
     * @return the problems of each file, by file name
     * @throws IOException when the folder itself cannot be made or listed
     */
    public Map<String, List<String>> loadFolder(Path folder) throws IOException {
        Files.createDirectories(folder);
        Map<String, List<String>> problems = new LinkedHashMap<>();
        load(folder, "", java.util.Comparator.naturalOrder(), problems);
        return problems;
    }

    /**
     * Loads the {@code HelixCore/packs/*.json} files that other mods carry. Mods go by name, then files by name, so
     * the order never depends on which mod the server loaded first.
     *
     * @param roots where each mod's files are, by mod name; inside a jar or zip as well
     * @return the problems of each file, by mod name and file name
     */
    public Map<String, List<String>> loadMods(Map<String, Path> roots) {
        Map<String, List<String>> problems = new LinkedHashMap<>();
        new java.util.TreeMap<>(roots).forEach((mod, root) -> {
            Path folder = root.resolve("HelixCore").resolve("packs");
            if (!Files.isDirectory(folder)) {
                return;
            }
            try {
                load(
                        folder,
                        mod + "/",
                        java.util.Comparator.comparing(
                                path -> path.getFileName().toString()),
                        problems);
            } catch (IOException | java.io.UncheckedIOException e) {
                problems.put(mod, List.of(mod + ": its packs could not be listed (" + e + ")"));
            }
        });
        return problems;
    }

    private void load(Path folder, String prefix, java.util.Comparator<Path> order, Map<String, List<String>> problems)
            throws IOException {
        List<Path> files;
        try (var found = Files.list(folder)) {
            files = found.filter(path -> path.toString().endsWith(".json"))
                    .sorted(order)
                    .toList();
        }
        for (Path file : files) {
            String name = prefix + file.getFileName();
            try {
                problems.put(name, load(name, Files.readString(file)));
            } catch (IOException e) {
                problems.put(name, List.of(name + ": could not be read (" + e + ")"));
            }
        }
    }

    @Override
    public List<String> load(String name, String json) {
        List<String> problems = new ArrayList<>();
        JsonObject pack;
        try {
            pack = JsonParser.parseString(json).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return List.of(name + ": not a JSON object (" + e.getMessage() + ")");
        }
        // Slots before items, energies and traits before what uses them; the rest is looked up by id when used.
        each(pack, "tribes", name, problems, this::tribe);
        each(pack, "campRaces", name, problems, o -> campRace(o, name));
        each(
                pack,
                "energies",
                name,
                problems,
                o -> api.energies()
                        .register(
                                PACKS,
                                0,
                                new Resource(
                                        text(o, "id"),
                                        text(o, "name"),
                                        number(o, "max"),
                                        number(o, "perSecond", 0),
                                        flag(o, "startsEmpty"))));
        if (pack.has("leveling")) {
            try {
                JsonObject o = pack.getAsJsonObject("leveling");
                api.levels()
                        .configure(new Leveling(
                                (int) number(o, "maxLevel", Leveling.DEFAULT.maxLevel()),
                                (long) number(o, "baseXp", Leveling.DEFAULT.baseXp()),
                                number(o, "growth", Leveling.DEFAULT.growth()),
                                (int) number(o, "attributePoints", Leveling.DEFAULT.attributePoints()),
                                (int) number(o, "skillPoints", Leveling.DEFAULT.skillPoints())));
                if (o.has("xp")) {
                    o.getAsJsonObject("xp")
                            .entrySet()
                            .forEach(reward -> api.levels()
                                    .reward(reward.getKey(), reward.getValue().getAsLong()));
                }
            } catch (RuntimeException e) {
                problems.add(name + ": leveling: " + e.getMessage());
            }
        }
        each(pack, "attributes", name, problems, o -> {
            List<Leveling.Attribute.Scaling> scales = new ArrayList<>();
            for (JsonElement element : array(o, "scales")) {
                JsonObject scale = element.getAsJsonObject();
                scales.add(new Leveling.Attribute.Scaling(
                        text(scale, "trait"), number(scale, "base", 0), number(scale, "perPoint")));
            }
            api.levels()
                    .register(
                            PACKS,
                            0,
                            new Leveling.Attribute(text(o, "id"), text(o, "name"), (int) number(o, "max", 99), scales));
        });
        each(
                pack,
                "ranks",
                name,
                problems,
                o -> api.levels()
                        .register(
                                PACKS,
                                0,
                                new Leveling.Rank(
                                        text(o, "id"), text(o, "name"), (int) number(o, "minLevel", 1), gives(o))));
        each(
                pack,
                "milestones",
                name,
                problems,
                o -> api.levels()
                        .register(
                                PACKS,
                                0,
                                new Leveling.Milestone(
                                        text(o, "id"),
                                        (int) number(o, "minLevel", 1),
                                        o.has("choice") ? Optional.of(text(o, "choice")) : Optional.empty(),
                                        gives(o))));
        each(pack, "reactions", name, problems, o -> api.actions().on(text(o, "when"), actions(o, "do")));
        each(
                pack,
                "choices",
                name,
                problems,
                o -> api.choices()
                        .register(
                                PACKS,
                                0,
                                new Choice(
                                        text(o, "group"), text(o, "id"), text(o, "name"), flag(o, "open"), gives(o))));
        each(
                pack,
                "groupTypes",
                name,
                problems,
                o -> api.groups()
                        .register(
                                PACKS,
                                0,
                                new Group.Type(
                                        text(o, "id"),
                                        text(o, "name"),
                                        (int) number(o, "maxMembers", 0),
                                        texts(o, "ranks"),
                                        flag(o, "friendlyFire"),
                                        !o.has("alliesProtected") || flag(o, "alliesProtected"),
                                        (int) number(o, "absentDays", 0),
                                        (int) number(o, "perPlayer", 1),
                                        flag(o, "war"),
                                        permissions(o),
                                        flag(o, "secret"))));
        each(
                pack,
                "groupPerks",
                name,
                problems,
                o -> api.groups()
                        .register(
                                PACKS,
                                0,
                                new Group.Perk(
                                        text(o, "id"),
                                        text(o, "name"),
                                        o.has("type") ? Optional.of(text(o, "type")) : Optional.empty(),
                                        (int) number(o, "minLevel", 1),
                                        (int) number(o, "minOnline", 0),
                                        (int) number(o, "minNearby", 0),
                                        number(o, "radius", 0),
                                        text(o, "minRank", ""),
                                        gives(o),
                                        scalings(o, "perNearby"),
                                        (int) number(o, "nearbyCap", 0),
                                        (int) number(o, "minDays", 0))));
        if (pack.has("groups")) {
            try {
                JsonObject o = pack.getAsJsonObject("groups");
                if (o.has("xp")) {
                    o.getAsJsonObject("xp")
                            .entrySet()
                            .forEach(reward -> api.groups()
                                    .reward(reward.getKey(), reward.getValue().getAsLong()));
                }
                if (o.has("share")) {
                    o.getAsJsonObject("share")
                            .entrySet()
                            .forEach(shared -> api.groups()
                                    .share(shared.getKey(), shared.getValue().getAsDouble()));
                }
                if (o.has("loners")) {
                    JsonObject loners = new JsonObject();
                    loners.add("gives", o.get("loners"));
                    api.groups().loners(gives(loners));
                }
            } catch (RuntimeException e) {
                problems.add(name + ": groups: " + e.getMessage());
            }
        }
        try {
            // Before the creatures, so that one excluded in the same pack gives no warning.
            texts(pack, "neverRivals").forEach(role -> api.rivals().exclude(role));
        } catch (RuntimeException e) {
            problems.add(name + ": neverRivals: " + e.getMessage());
        }
        each(pack, "npcs", name, problems, o -> {
            List<String> takes = texts(o, "takes");
            if (takes.isEmpty()) {
                throw new DomainException("\"takes\" names no item");
            }
            // Only a plain item: the player pressed a key, which is not saying they give away a named one.
            api.npcs()
                    .usable(
                            PACKS,
                            0,
                            text(o, "role"),
                            text(o, "hint"),
                            use -> use.item()
                                            .filter(held -> takes.stream().anyMatch(held::equalsIgnoreCase))
                                            .isPresent()
                                    && use.plain()
                                    && use.take(1));
        });
        each(pack, "creatures", name, problems, o -> {
            // Read first, so that a mistake in it leaves out the whole entry like any other mistake.
            Optional<RivalKind> rival =
                    o.has("rival") ? Optional.of(rival(o.getAsJsonObject("rival"))) : Optional.empty();
            List<Creature.Tactic> tactics = new ArrayList<>();
            for (JsonElement element : array(o, "tactics")) {
                JsonObject tactic = element.getAsJsonObject();
                tactics.add(new Creature.Tactic(
                        text(tactic, "ability"), seconds(tactic, "every"), number(tactic, "healthBelow", 1)));
            }
            int minLevel = (int) number(o, "minLevel", 1);
            api.creatures()
                    .register(
                            PACKS,
                            0,
                            new Creature(
                                    text(o, "role"),
                                    minLevel,
                                    (int) number(o, "maxLevel", minLevel),
                                    gives(o),
                                    scalings(o, "perLevel"),
                                    tactics,
                                    o.has("memory")
                                            ? Optional.of(memory(o.getAsJsonObject("memory")))
                                            : Optional.empty()));
            rival.ifPresent(kind -> api.rivals().register(PACKS, 0, text(o, "role"), kind));
        });
        each(pack, "areas", name, problems, o -> {
            int lowest = (int) number(o, "lowest", 1);
            areas.accept(new Area(text(o, "world"), lowest, (int) number(o, "highest", lowest), texts(o, "hunters")));
        });
        each(
                pack,
                "encounterRewards",
                name,
                problems,
                o -> api.encounters()
                        .reward(
                                PACKS,
                                0,
                                new EncounterReward(
                                        text(o, "id"),
                                        actions(o, "actions"),
                                        o.has("waitHours")
                                                ? millis(number(o, "waitHours") * 3600)
                                                : EncounterReward.DEFAULT_COOLDOWN)));
        each(pack, "summons", name, problems, o -> {
            Optional<Cost> upkeep = Optional.empty();
            if (o.has("upkeep")) {
                JsonObject cost = o.getAsJsonObject("upkeep");
                upkeep = Optional.of(new Cost(text(cost, "energy"), number(cost, "amount")));
            }
            api.summons()
                    .register(
                            PACKS,
                            0,
                            new Summon(
                                    text(o, "id"),
                                    text(o, "name"),
                                    text(o, "role"),
                                    o.has("capturedFrom") ? Optional.of(text(o, "capturedFrom")) : Optional.empty(),
                                    (int) number(o, "max", 1),
                                    new Summon.Bond(
                                            gives(o), upkeep, number(o, "leash", 0), number(o, "sharesDamage", 0))));
        });
        each(pack, "routines", name, problems, o -> api.progress().register(PACKS, 0, routine(o)));
        each(pack, "offers", name, problems, o -> {
            JsonObject price = o.getAsJsonObject("price");
            api.shop()
                    .register(
                            PACKS,
                            0,
                            new Offer(
                                    text(o, "id"),
                                    text(o, "name"),
                                    new Cost(text(price, "energy"), number(price, "amount")),
                                    actions(o, "gives"),
                                    needs(o)));
        });
        each(
                pack,
                "traits",
                name,
                problems,
                o -> api.powers()
                        .register(
                                PACKS,
                                0,
                                new Trait(
                                        text(o, "id"),
                                        Trait.Stacking.valueOf(
                                                text(o, "stacking", "add").toUpperCase(Locale.ROOT)),
                                        number(o, "base", 0))));
        each(pack, "abilities", name, problems, o -> api.abilities().register(PACKS, 0, ability(o)));
        each(pack, "cycles", name, problems, o -> {
            List<Cycle.Phase> phases = new ArrayList<>();
            for (JsonElement element : array(o, "phases")) {
                JsonObject phase = element.getAsJsonObject();
                phases.add(
                        new Cycle.Phase(text(phase, "name"), (int) number(phase, "from"), (int) number(phase, "to")));
            }
            cycles.put(text(o, "id"), new Cycle(text(o, "id"), text(o, "name"), (int) number(o, "days"), phases));
        });
        each(pack, "afflictions", name, problems, o -> {
            List<Affliction.Stage> stages = new ArrayList<>();
            for (JsonElement element : array(o, "stages")) {
                JsonObject stage = element.getAsJsonObject();
                stages.add(new Affliction.Stage(
                        text(stage, "name"),
                        seconds(stage, "after"),
                        text(stage, "warning", ""),
                        gives(stage),
                        actions(stage, "onEnter"),
                        stage.has("ends") && stage.get("ends").getAsBoolean()));
            }
            api.afflictions().register(PACKS, 0, new Affliction(text(o, "id"), text(o, "name"), stages));
        });
        each(pack, "needs", name, problems, o -> api.needs().register(PACKS, 0, need(o)));
        each(
                pack,
                "weaknesses",
                name,
                problems,
                o -> api.needs()
                        .register(
                                PACKS,
                                0,
                                new Weakness(
                                        text(o, "id"),
                                        Text.of(text(o, "name")),
                                        when(o, this::condition),
                                        Text.of(text(o, "warning", "")),
                                        actions(o, "whileExposed"),
                                        gives(o))));
        each(pack, "stronger", name, problems, o -> api.needs().register(PACKS, 0, stronger(o)));
        each(
                pack,
                "breathing",
                name,
                problems,
                o -> api.needs()
                        .register(
                                PACKS,
                                0,
                                new Breath(
                                        text(o, "id"),
                                        text(o, "gas"),
                                        number(o, "least", 0),
                                        number(o, "most", 1),
                                        text(o, "warning", ""))));
        each(pack, "air", name, problems, o -> {
            Map<String, Double> gases = new HashMap<>();
            o.getAsJsonObject("gases")
                    .entrySet()
                    .forEach(gas -> gases.put(gas.getKey(), gas.getValue().getAsDouble()));
            api.needs().air((int) number(o, "zone"), new Air(gases));
        });
        each(pack, "combos", name, problems, o -> api.abilities().register(PACKS, 0, combo(o)));
        each(pack, "genes", name, problems, o -> api.genetics().register(PACKS, 0, gene(o)));
        each(
                pack,
                "triggers",
                name,
                problems,
                o -> api.genetics()
                        .register(new GeneTrigger(
                                text(o, "gene"),
                                Gene.Expression.valueOf(
                                        text(o, "state", "active").toUpperCase(Locale.ROOT)),
                                when(o, this::condition))));
        each(
                pack,
                "species",
                name,
                problems,
                o -> api.genetics()
                        .register(
                                PACKS,
                                0,
                                new Species(
                                        text(o, "id"),
                                        text(o, "name"),
                                        new LinkedHashSet<>(texts(o, "tags")),
                                        gives(o),
                                        texts(o, "removes"),
                                        scales(o))));
        each(pack, "races", name, problems, o -> api.genetics().register(PACKS, 0, race(o)));
        each(pack, "meters", name, problems, o -> {
            Map<String, Double> gains = new HashMap<>();
            if (o.has("gains")) {
                o.getAsJsonObject("gains")
                        .entrySet()
                        .forEach(
                                gain -> gains.put(gain.getKey(), gain.getValue().getAsDouble()));
            }
            List<Meter.Threshold> thresholds = new ArrayList<>();
            for (JsonElement element : array(o, "thresholds")) {
                JsonObject threshold = element.getAsJsonObject();
                thresholds.add(new Meter.Threshold(
                        number(threshold, "at"),
                        text(threshold, "notice", ""),
                        actions(threshold, "onReach"),
                        gives(threshold)));
            }
            api.meters()
                    .register(
                            PACKS,
                            0,
                            new Meter(
                                    text(o, "energy"),
                                    gains,
                                    number(o, "decay", 0),
                                    seconds(o, "decayAfter"),
                                    thresholds));
        });
        each(
                pack,
                "uniques",
                name,
                problems,
                o -> api.uniques()
                        .register(
                                PACKS,
                                0,
                                new Unique(
                                        text(o, "id"),
                                        text(o, "name"),
                                        gives(o),
                                        o.has("takenByKill")
                                                && o.get("takenByKill").getAsBoolean(),
                                        (int) number(o, "holders", 1))));
        if (pack.has("homes")) {
            try {
                JsonObject o = pack.getAsJsonObject("homes");
                List<HomeRules.Need> needs = new ArrayList<>();
                for (JsonElement element : array(o, "needs")) {
                    JsonObject need = element.getAsJsonObject();
                    needs.add(new HomeRules.Need(
                            text(need, "name"), texts(need, "blocks"), (int) number(need, "count", 1)));
                }
                HomeRules usual = HomeRules.DEFAULT;
                api.homes()
                        .rules(new HomeRules(
                                o.has("beds") ? texts(o, "beds") : usual.beds(),
                                o.has("doors") ? texts(o, "doors") : usual.doors(),
                                (int) number(o, "smallest", usual.smallest()),
                                (int) number(o, "largest", usual.largest()),
                                (int) number(o, "rooms", usual.rooms()),
                                o.has("needs") ? needs : usual.needs()));
            } catch (RuntimeException e) {
                problems.add(name + ": homes: " + e.getMessage());
            }
        }
        each(
                pack,
                "residents",
                name,
                problems,
                o -> api.homes()
                        .register(
                                PACKS,
                                0,
                                new Resident(text(o, "id"), text(o, "name"), text(o, "role"), text(o, "flag", ""))));
        if (pack.has("mixedRaces")) {
            try {
                api.genetics().mixing(pack.get("mixedRaces").getAsInt());
            } catch (RuntimeException e) {
                problems.add(name + ": mixedRaces: must be a whole number");
            }
        }
        each(
                pack,
                "discoveries",
                name,
                problems,
                o -> discoveries.accept(new Discovery(
                        text(o, "id"),
                        text(o, "name"),
                        texts(o, "pool"),
                        number(o, "chance", 0.05),
                        number(o, "desperate", 2),
                        number(o, "novice", 2),
                        (int) number(o, "noviceBelow", 3))));
        if (pack.has("calendar")) {
            try {
                JsonObject o = pack.getAsJsonObject("calendar");
                List<net.ofatech.helixcore.domain.model.world.Calendar.Season> seasons = new ArrayList<>();
                for (JsonElement element : array(o, "seasons")) {
                    JsonObject season = element.getAsJsonObject();
                    seasons.add(new net.ofatech.helixcore.domain.model.world.Calendar.Season(
                            text(season, "name"), (int) number(season, "days", 1)));
                }
                List<net.ofatech.helixcore.domain.model.world.Calendar.Event> events = new ArrayList<>();
                for (JsonElement element : array(o, "events")) {
                    JsonObject event = element.getAsJsonObject();
                    int from = (int) number(event, "from", 1);
                    events.add(new net.ofatech.helixcore.domain.model.world.Calendar.Event(
                            text(event, "flag"), from, (int) number(event, "to", from)));
                }
                calendars.accept(new net.ofatech.helixcore.domain.model.world.Calendar(seasons, events));
            } catch (RuntimeException e) {
                problems.add(name + ": calendar: " + e.getMessage());
            }
        }
        each(
                pack,
                "spellElements",
                name,
                problems,
                o -> spellParts.accept(new net.ofatech.helixcore.domain.model.ability.CustomSpell.Element(
                        text(o, "id"),
                        text(o, "name"),
                        text(o, "energy"),
                        number(o, "cost", 1),
                        number(o, "damage", 0),
                        text(o, "mark", ""),
                        o.has("status")
                                ? Optional.of(new Action.Bonus(
                                        text(o.getAsJsonObject("status"), "trait"),
                                        number(o.getAsJsonObject("status"), "value", 1),
                                        seconds(o.getAsJsonObject("status"), "time")))
                                : Optional.empty())));
        each(
                pack,
                "spellShapes",
                name,
                problems,
                o -> spellParts.accept(new net.ofatech.helixcore.domain.model.ability.CustomSpell.Shape(
                        text(o, "id"),
                        text(o, "name"),
                        Action.Target.valueOf(
                                text(o, "target", "looked_at").replace('-', '_').toUpperCase(java.util.Locale.ROOT)),
                        number(o, "range", 10),
                        number(o, "costTimes", 1),
                        o.has("cooldown") ? seconds(o, "cooldown") : Duration.ofSeconds(1))));
        each(
                pack,
                "markReactions",
                name,
                problems,
                o -> api.actions()
                        .react(new Reaction(
                                text(o, "id"),
                                texts(o, "marks"),
                                number(o, "damage", 0),
                                o.has("status")
                                        ? Optional.of(new Action.Bonus(
                                                text(o.getAsJsonObject("status"), "trait"),
                                                number(o.getAsJsonObject("status"), "value", 1),
                                                seconds(o.getAsJsonObject("status"), "time")))
                                        : Optional.empty(),
                                actions(o, "do"))));
        each(pack, "rites", name, problems, o -> {
            List<Rite.Ring> rings = new ArrayList<>();
            for (JsonElement element : array(o, "rings")) {
                JsonObject ring = element.getAsJsonObject();
                rings.add(new Rite.Ring(
                        text(ring, "block"), (int) number(ring, "radius", 1), (int) number(ring, "least", 1)));
            }
            List<Rite.Point> points = new ArrayList<>();
            for (JsonElement element : array(o, "points")) {
                JsonObject point = element.getAsJsonObject();
                points.add(new Rite.Point(
                        (int) number(point, "x", 0),
                        (int) number(point, "y", 0),
                        (int) number(point, "z", 0),
                        text(point, "block")));
            }
            api.rites()
                    .register(
                            PACKS,
                            0,
                            new Rite(
                                    text(o, "id"),
                                    text(o, "name"),
                                    text(o, "centre"),
                                    rings,
                                    points,
                                    itemCosts(o),
                                    o.has("when") ? Optional.of(when(o, this::condition)) : Optional.empty(),
                                    o.has("cooldown") ? seconds(o, "cooldown") : Duration.ZERO,
                                    actions(o, "do")));
        });
        each(pack, "bonds", name, problems, o -> {
            List<Bond.Stage> stages = new ArrayList<>();
            for (JsonElement element : array(o, "stages")) {
                JsonObject stage = element.getAsJsonObject();
                stages.add(new Bond.Stage(
                        text(stage, "name"),
                        (long) number(stage, "after", 0),
                        text(stage, "notice", ""),
                        gives(stage)));
            }
            api.bonds()
                    .register(
                            PACKS,
                            0,
                            new Bond.Kind(
                                    text(o, "id"),
                                    text(o, "name"),
                                    (int) number(o, "most", 1),
                                    number(o, "radius", 0),
                                    stages));
        });
        each(pack, "aging", name, problems, o -> {
            List<Aging.Stage> stages = new ArrayList<>();
            for (JsonElement element : array(o, "stages")) {
                JsonObject stage = element.getAsJsonObject();
                stages.add(new Aging.Stage(
                        text(stage, "name"),
                        (long) number(stage, "after", 0),
                        text(stage, "notice", ""),
                        gives(stage),
                        actions(stage, "onEnter")));
            }
            List<Aging.Growth> grows = new ArrayList<>();
            for (JsonElement element : array(o, "grows")) {
                JsonObject growth = element.getAsJsonObject();
                grows.add(new Aging.Growth(
                        text(growth, "trait"),
                        number(growth, "perDay"),
                        number(growth, "perYear", 0),
                        number(growth, "most")));
            }
            Optional<Duration> yearDays = Optional.empty();
            if (o.has("yearDays")) {
                double days = number(o, "yearDays");
                if (!Double.isFinite(days) || days < 1) {
                    throw new DomainException(text(o, "id") + "'s yearDays is " + days + " days, not one or more");
                }
                yearDays = Optional.of(Duration.ofDays((long) days));
            }
            api.aging()
                    .register(
                            PACKS,
                            0,
                            new Aging(
                                    text(o, "id"),
                                    text(o, "name"),
                                    o.has("playedDay") ? Optional.of(seconds(o, "playedDay")) : Optional.empty(),
                                    !o.has("keeps") || o.get("keeps").getAsBoolean(),
                                    yearDays,
                                    stages,
                                    grows));
        });
        each(
                pack,
                "itemAging",
                name,
                problems,
                o -> api.aging().register(PACKS, 0, new Aging.OfItem(text(o, "item"), text(o, "becomes"), (int)
                        number(o, "days", 1))));
        each(pack, "scrolls", name, problems, o -> scrolls.accept(text(o, "item"), text(o, "ability")));
        each(pack, "raceResets", name, problems, o -> raceResets.accept(text(o, "item")));
        each(pack, "waypoints", name, problems, o -> {
            Optional<Cost> fee = Optional.empty();
            if (o.has("fee")) {
                JsonObject cost = o.getAsJsonObject("fee");
                fee = Optional.of(new Cost(text(cost, "energy"), number(cost, "amount")));
            }
            api.travel()
                    .register(
                            PACKS,
                            0,
                            new Waypoint(
                                    text(o, "id"),
                                    text(o, "name"),
                                    text(o, "world", ""),
                                    number(o, "x"),
                                    number(o, "y"),
                                    number(o, "z"),
                                    fee,
                                    o.has("known") && o.get("known").getAsBoolean()));
        });
        each(pack, "drills", name, problems, o -> {
            JsonObject pays = o.has("pays") ? o.getAsJsonObject("pays") : new JsonObject();
            api.training()
                    .register(
                            PACKS,
                            0,
                            new Drill(
                                    text(o, "id"),
                                    text(o, "name"),
                                    Drill.Kind.valueOf(text(o, "kind", "timing").toUpperCase(Locale.ROOT)),
                                    (int) number(o, "rounds", 5),
                                    (int) number(o, "size", 3),
                                    seconds(o, "time"),
                                    text(pays, "energy", ""),
                                    number(pays, "amount", 0)));
        });
        each(pack, "weapons", name, problems, o -> {
            Map<String, Long> xpFrom = new HashMap<>();
            if (o.has("xpFrom")) {
                o.getAsJsonObject("xpFrom")
                        .entrySet()
                        .forEach(from ->
                                xpFrom.put(from.getKey(), from.getValue().getAsLong()));
            }
            List<Weapon.Stage> stages = new ArrayList<>();
            for (JsonElement element : array(o, "stages")) {
                JsonObject stage = element.getAsJsonObject();
                Optional<Cost> upkeep = Optional.empty();
                if (stage.has("upkeep")) {
                    JsonObject cost = stage.getAsJsonObject("upkeep");
                    upkeep = Optional.of(new Cost(text(cost, "energy"), number(cost, "amount")));
                }
                stages.add(new Weapon.Stage(
                        text(stage, "name"),
                        (long) number(stage, "xp", 0),
                        needs(stage),
                        gives(stage),
                        upkeep,
                        text(stage, "notice", "")));
            }
            api.weapons()
                    .register(
                            PACKS, 0, new Weapon(text(o, "id"), text(o, "name"), text(o, "item", ""), xpFrom, stages));
        });
        each(
                pack,
                "bestiary",
                name,
                problems,
                o -> api.bestiary()
                        .register(
                                PACKS,
                                0,
                                new BestiaryApi.Entry(
                                        text(o, "id"),
                                        Text.of(text(o, "name")),
                                        Text.of(o.has("group") ? text(o, "group") : ""),
                                        Text.of(o.has("hint") ? text(o, "hint") : ""),
                                        texts(o, "roles"),
                                        parts(o, "seen"),
                                        parts(o, "defeated"))));
        each(pack, "standings", name, problems, o -> {
            List<Standing.Rank> ranks = new ArrayList<>();
            for (JsonElement element : array(o, "ranks")) {
                JsonObject rank = element.getAsJsonObject();
                ranks.add(new Standing.Rank(text(rank, "name"), number(rank, "from"), number(rank, "to")));
            }
            api.standings()
                    .register(
                            PACKS,
                            0,
                            new Standing(
                                    text(o, "id"),
                                    text(o, "name"),
                                    number(o, "min", -100),
                                    number(o, "max", 100),
                                    ranks));
            if (o.has("rewards")) {
                o.getAsJsonObject("rewards")
                        .entrySet()
                        .forEach(reward -> api.standings()
                                .reward(
                                        reward.getKey(),
                                        text(o, "id"),
                                        reward.getValue().getAsDouble()));
            }
        });
        each(pack, "trees", name, problems, o -> {
            api.progress().register(PACKS, 0, tree(o));
            for (JsonElement element : array(o, "nodes")) {
                JsonObject node = element.getAsJsonObject();
                if (node.has("items")) {
                    api.progress().price(text(o, "id"), text(node, "id"), itemCosts(node));
                }
            }
        });
        each(pack, "quests", name, problems, o -> api.progress().register(PACKS, 0, quest(o)));
        each(pack, "forms", name, problems, o -> api.forms().register(PACKS, 0, form(o)));
        each(pack, "chooseOffers", name, problems, o -> chooseOffers.accept(chooseOffer(o)));
        each(
                pack,
                "encounterScales",
                name,
                problems,
                o -> api.encounters()
                        .scale(PACKS, 0, new EncounterScale(text(o, "encounter"), scalings(o, "perPlayer"), (int)
                                number(o, "most"))));
        each(
                pack,
                "slots",
                name,
                problems,
                o -> api.items().register(PACKS, 0, new AccessorySlot(text(o, "id"), text(o, "name"), (int)
                        number(o, "count", 1))));
        each(
                pack,
                "upgrades",
                name,
                problems,
                o -> api.items()
                        .register(
                                PACKS,
                                0,
                                new net.ofatech.helixcore.domain.model.item.ItemUpgrade(
                                        text(o, "item"),
                                        (int) number(o, "levels", 1),
                                        o.has("price")
                                                ? Optional.of(new Cost(
                                                        text(o.getAsJsonObject("price"), "energy"),
                                                        number(o.getAsJsonObject("price"), "amount")))
                                                : Optional.empty(),
                                        itemCosts(o),
                                        gives(o))));
        each(pack, "items", name, problems, o -> {
            // The whole entry is read before any of it is used, so a refused one changes nothing.
            ItemPower power = o.has("gives")
                    ? new ItemPower(
                            text(o, "item"),
                            ItemPower.Where.valueOf(text(o, "where", o.has("slot") ? "accessory" : "any")
                                    .toUpperCase(Locale.ROOT)),
                            gives(o))
                    : null;
            if (o.has("slot")) {
                api.items().fit(text(o, "item"), text(o, "slot"));
            }
            if (power != null) {
                api.items().register(power);
            }
        });
        return problems;
    }

    private ScriptedAbility ability(JsonObject o) {
        ScriptedAbility.Spec spec = new ScriptedAbility.Spec(
                        text(o, "id"),
                        Activation.valueOf(text(o, "activation", "press").toUpperCase(Locale.ROOT)))
                .name(text(o, "name", ""))
                .category(text(o, "category", ""))
                .group(text(o, "group", ""))
                .icon(text(o, "icon", ""))
                .description(text(o, "description", ""))
                .incantation(text(o, "incantation", ""))
                .items(itemCosts(o))
                .modes(texts(o, "modes"))
                .charge(o.has("charge") ? charge(o.getAsJsonObject("charge")) : Charge.reaching(0))
                .onCharge(actions(o, "onCharge"))
                .onTiers(tiers(o))
                .dailyUses((int) number(o, "dailyUses", 0))
                .maxMastery(number(o, "maxMastery", 0))
                .castTime(o.has("castTime") ? seconds(o, "castTime") : Duration.ZERO)
                .movesUser(o.has("movesUser") && o.get("movesUser").getAsBoolean())
                .onUse(actions(o, "onUse"))
                .onOff(actions(o, "onOff"))
                .onCombo(actions(o, "onCombo"))
                .onPerfectCombo(actions(o, "onPerfectCombo"));
        if (o.has("cooldown")) {
            spec.cooldown(seconds(o, "cooldown"));
        }
        if (o.has("cost")) {
            JsonObject cost = o.getAsJsonObject("cost");
            spec.cost(new Cost(text(cost, "energy"), number(cost, "amount")));
        }
        return new ScriptedAbility(api.actions(), spec);
    }

    private static Combo combo(JsonObject o) {
        List<ComboStep> steps = new ArrayList<>();
        for (JsonElement element : array(o, "steps")) {
            JsonObject step = element.getAsJsonObject();
            ComboStep made = ComboStep.of(text(step, "ability"), seconds(step, "within"));
            if (step.has("perfect")) {
                JsonArray window = step.getAsJsonArray("perfect");
                made = made.perfectBetween(
                        millis(window.get(0).getAsDouble()),
                        millis(window.get(1).getAsDouble()));
            }
            steps.add(made);
        }
        return new Combo(text(o, "id"), steps, text(o, "result"));
    }

    private static Gene gene(JsonObject o) {
        List<Gene.Allele> alleles = new ArrayList<>();
        for (JsonElement element : array(o, "alleles")) {
            JsonObject allele = element.getAsJsonObject();
            alleles.add(new Gene.Allele(text(allele, "id"), (int) number(allele, "dominance", 0), gives(allele)));
        }
        return new Gene(
                text(o, "id"),
                alleles,
                flag(o, "codominant"),
                flag(o, "dormant") ? Gene.Expression.DORMANT : Gene.Expression.ACTIVE,
                flag(o, "radiation"));
    }

    private static Race race(JsonObject o) {
        Map<String, Race.Locus> loci = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : o.getAsJsonObject("genes").entrySet()) {
            JsonObject locus = entry.getValue().getAsJsonObject();
            if (locus.has("fixed")) {
                List<String> pair = texts(locus, "fixed");
                loci.put(entry.getKey(), new Race.Fixed(pair.get(0), pair.get(pair.size() - 1)));
            } else if (locus.has("rolled")) {
                Map<String, Integer> weights = new LinkedHashMap<>();
                locus.getAsJsonObject("rolled")
                        .entrySet()
                        .forEach(weight ->
                                weights.put(weight.getKey(), weight.getValue().getAsInt()));
                loci.put(entry.getKey(), new Race.Rolled(weights));
            } else if (locus.has("chosen")) {
                loci.put(entry.getKey(), new Race.Chosen(texts(locus, "chosen")));
            } else {
                throw new DomainException("gene " + entry.getKey() + " needs fixed, rolled or chosen");
            }
        }
        return new Race(text(o, "id"), text(o, "name"), loci, text(o, "description", ""));
    }

    private SkillTree tree(JsonObject o) {
        List<SkillTree.Node> nodes = new ArrayList<>();
        for (JsonElement element : array(o, "nodes")) {
            JsonObject node = element.getAsJsonObject();
            SkillTree.Node made = new SkillTree.Node(
                            text(node, "id"),
                            text(node, "name"),
                            (int) number(node, "cost", 1),
                            Set.copyOf(texts(node, "requires")),
                            gives(node))
                    .withDescription(text(node, "description", ""))
                    .withIcon(text(node, "icon", ""))
                    .at((int) number(node, "x", -1), (int) number(node, "y", -1))
                    .withRanks((int) number(node, "ranks", 1))
                    .withExcludes(Set.copyOf(texts(node, "excludes")))
                    .withNeeds(needs(node))
                    .withStats(texts(node, "stats"));
            if (node.has("price")) {
                JsonObject price = node.getAsJsonObject("price");
                made = made.withPrice(new Cost(text(price, "energy"), number(price, "amount")));
            }
            if (node.has("auto") && node.get("auto").getAsBoolean()) {
                made = made.asGate();
            }
            if (node.has("hidden") && node.get("hidden").getAsBoolean()) {
                made = made.asHidden();
            }
            nodes.add(made);
        }
        return new SkillTree(text(o, "id"), text(o, "name"), nodes, text(o, "ability", ""));
    }

    private List<Requirement> needs(JsonObject node) {
        List<Requirement> needs = new ArrayList<>();
        for (JsonElement element : array(node, "needs")) {
            JsonObject n = element.getAsJsonObject();
            if (n.has("when")) {
                needs.add(new Requirement.When(when(n, this::condition), text(n, "label")));
            } else if (n.has("kind")) {
                needs.add(new Requirement.Custom(
                        text(n, "kind"), PackKinds.values(n, "kind", "label"), text(n, "label")));
            } else if (n.has("level")) {
                needs.add(new Requirement.Level((int) number(n, "level")));
            } else if (n.has("standing")) {
                needs.add(new Requirement.InStanding(
                        text(n, "standing"),
                        number(n, "min", -Double.MAX_VALUE),
                        number(n, "max", Double.MAX_VALUE),
                        text(n, "label")));
            } else if (n.has("trait")) {
                needs.add(new Requirement.HasTrait(text(n, "trait"), number(n, "min", 1), text(n, "label")));
            } else if (n.has("choice")) {
                needs.add(new Requirement.Chosen(text(n, "choice"), text(n, "label")));
            } else if (n.has("node")) {
                needs.add(new Requirement.OwnsNode(text(n, "tree"), text(n, "node"), text(n, "label")));
            } else if (n.has("aged")) {
                needs.add(new Requirement.Aged(text(n, "aged"), (long) number(n, "days", 1), text(n, "label")));
            } else if (n.has("flag")) {
                needs.add(new Requirement.WorldFlag(text(n, "flag"), text(n, "label")));
            } else if (n.has("mastery")) {
                needs.add(new Requirement.Mastery(text(n, "mastery"), number(n, "min", 1), text(n, "label")));
            } else {
                throw new DomainException(
                        "a need must have when, level, standing, trait, choice, mastery, aged, flag or node");
            }
        }
        return needs;
    }

    private Quest quest(JsonObject o) {
        List<Quest.Task> tasks = new ArrayList<>();
        for (JsonElement element : array(o, "tasks")) {
            JsonObject task = element.getAsJsonObject();
            tasks.add(new Quest.Task(text(task, "signal"), (int) number(task, "target", 1)));
        }
        return new Quest(
                text(o, "id"),
                text(o, "name"),
                tasks,
                (int) number(o, "skillPoints", 0),
                gives(o),
                texts(o, "requires"),
                needs(o));
    }

    // No "when" is a need only consuming fills, such as food; with one, it fills where the condition holds.
    private static Charge charge(JsonObject o) {
        List<Charge.Tier> tiers = new ArrayList<>();
        for (JsonElement element : array(o, "tiers")) {
            JsonObject tier = element.getAsJsonObject();
            tiers.add(new Charge.Tier(number(tier, "after", 0), number(tier, "cost", 1)));
        }
        return new Charge(tiers, number(o, "fizzleBefore", 0), number(o, "cancelAfter", 0));
    }

    // "onTiers" is a list of action lists, one for each tier of the charge.
    private static List<List<Action>> tiers(JsonObject o) {
        List<List<Action>> tiers = new ArrayList<>();
        JsonArray lists = array(o, "onTiers");
        for (int index = 0; index < lists.size(); index++) {
            JsonObject holder = new JsonObject();
            holder.add("actions", lists.get(index));
            tiers.add(actions(holder, "actions"));
        }
        return tiers;
    }

    private Need need(JsonObject o) {
        Need need = o.has("when")
                ? new Need(
                        text(o, "energy"),
                        number(o, "drain", 0),
                        number(o, "refill", 0),
                        when(o, this::condition),
                        "",
                        List.of(),
                        List.of())
                : Need.consumed(text(o, "energy"), number(o, "drain", 0));
        return need.withWarning(text(o, "warning", ""))
                .withWhileEmpty(actions(o, "whileEmpty"))
                .withPenalties(gives(o));
    }

    private Form form(JsonObject o) {
        Form form = new Form(
                text(o, "id"),
                text(o, "name"),
                gives(o),
                o.has("lasts") ? Optional.of(seconds(o, "lasts")) : Optional.empty(),
                o.has("cooldown") ? seconds(o, "cooldown") : Duration.ZERO,
                o.has("upkeep")
                        ? Optional.of(new Cost(
                                text(o.getAsJsonObject("upkeep"), "energy"),
                                number(o.getAsJsonObject("upkeep"), "amount")))
                        : Optional.empty());
        // true, false, or a condition as in "when".
        if (!(o.get("keepOnLogout") instanceof com.google.gson.JsonPrimitive said && said.isBoolean())) {
            return o.has("keepOnLogout") ? form.keptOnLogout(when(o, "keepOnLogout", JsonPacks::whenJoining)) : form;
        }
        return said.getAsBoolean() ? form.keptOnLogout() : form;
    }

    // One condition or a list of which all must hold; each is a text, or an object for one of an addon with fields.
    private static GeneTrigger.Condition when(
            JsonObject o, java.util.function.Function<String, GeneTrigger.Condition> read) {
        return when(o, "when", read);
    }

    private static GeneTrigger.Condition when(
            JsonObject o, String key, java.util.function.Function<String, GeneTrigger.Condition> read) {
        if (!(o.get(key) instanceof JsonArray list)) {
            return one(o.get(key), o, key, read);
        }
        return list.asList().stream()
                .map(element -> one(element, o, key, read))
                .reduce(GeneTrigger.Condition::and)
                .orElseThrow(() -> new DomainException(key + " is an empty list"));
    }

    private static GeneTrigger.Condition one(
            JsonElement when,
            JsonObject o,
            String key,
            java.util.function.Function<String, GeneTrigger.Condition> read) {
        if (when instanceof JsonObject fields) {
            return GeneTrigger.Condition.is(text(fields, "is"), PackKinds.values(fields, "is"));
        }
        return read.apply(when == null ? text(o, key) : when.getAsString());
    }

    private GeneTrigger.Condition condition(String when) {
        if (when.startsWith("phase:")) {
            String[] of = when.substring(6).split(",", 2);
            Cycle cycle = cycles.get(of[0].trim());
            if (cycle == null) {
                throw new DomainException("there is no cycle " + of[0].trim());
            }
            return cycle.during(of[1].trim());
        }
        if (when.startsWith("not:phase:")) {
            return condition(when.substring(4)).not();
        }
        return plain(when);
    }

    // Only what can be told without looking around the player: the world may not be loaded when they join, and a
    // wrong "no" would lose the kept form.
    private static GeneTrigger.Condition whenJoining(String when) {
        if (when.startsWith("not:")) {
            return whenJoining(when.substring(4)).not();
        }
        String[] parts = when.split(":", 2);
        if (List.of("season", "moon", "flag", "is").contains(parts[0]) && (parts.length < 2 || parts[1].isBlank())) {
            throw new DomainException("keepOnLogout: " + parts[0] + " needs a value, as in " + parts[0] + ":<value>");
        }
        return switch (parts[0]) {
            case "season" -> GeneTrigger.Condition.knownSeason(parts[1].trim());
            case "night" -> GeneTrigger.Condition.knownNight();
            case "day" -> GeneTrigger.Condition.knownNight().not();
            case "moon" -> GeneTrigger.Condition.knownMoonPhase(phases(parts[1]));
            case "flag", "is" -> plain(when);
            default ->
                throw new DomainException("keepOnLogout cannot ask " + when
                        + ": it takes only moon:, night, day, season:, flag: and is:");
        };
    }

    private static int[] phases(String text) {
        try {
            return Arrays.stream(text.split(","))
                    .mapToInt(phase -> Integer.parseInt(phase.trim()))
                    .toArray();
        } catch (NumberFormatException e) {
            throw new DomainException("moon: takes phase numbers, such as moon:0,4, not " + text);
        }
    }

    // Every condition that needs nothing of this pack; the phases of its cycles are in condition().
    private static GeneTrigger.Condition plain(String when) {
        String[] parts = when.split(":", 2);
        return switch (parts[0]) {
            case "not" -> plain(parts[1]).not();
            case "is" -> GeneTrigger.Condition.is(parts[1].trim(), Values.NONE);
            case "flag" -> GeneTrigger.Condition.flag(parts[1].trim());
            case "aged" -> {
                String[] of = parts[1].split(",", 2);
                yield GeneTrigger.Condition.aged(of[0].trim(), Long.parseLong(of[1].trim()));
            }
            case "has-item" -> {
                String[] of = parts[1].split(",", 2);
                yield GeneTrigger.Condition.hasItem(of[0].trim(), of.length > 1 ? Integer.parseInt(of[1].trim()) : 1);
            }
            case "home" -> GeneTrigger.Condition.inHome(parts[1].trim());
            case "airborne",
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
                    "rolling" -> GeneTrigger.Condition.moving(parts[0]);
            case "weather" -> GeneTrigger.Condition.weather(parts[1].trim());
            case "season" -> GeneTrigger.Condition.season(parts[1].trim());
            case "night" -> GeneTrigger.Condition.atNight();
            case "day" -> GeneTrigger.Condition.atNight().not();
            case "sunlight" -> GeneTrigger.Condition.inSunlight();
            case "health-below" -> GeneTrigger.Condition.healthBelow(Double.parseDouble(parts[1]));
            case "near-block" -> {
                String[] of = parts[1].split(",", 2);
                yield GeneTrigger.Condition.nearBlock(of[0].trim(), Integer.parseInt(of[1].trim()));
            }
            case "near-item" -> {
                String[] of = parts[1].split(",", 2);
                yield GeneTrigger.Condition.nearItem(of[0].trim(), Double.parseDouble(of[1].trim()));
            }
            case "moon" -> GeneTrigger.Condition.moonPhase(phases(parts[1]));
            case "zone" ->
                GeneTrigger.Condition.inZone(Arrays.stream(parts[1].split(","))
                        .mapToInt(id -> Integer.parseInt(id.trim()))
                        .toArray());
            default ->
                throw new DomainException(
                        "when must be not:<when>, is:<mod>:<condition>, aged:<id>,<days>, flag:<name>, has-item:<id>,<count>, home:<own, guest, uninvited, outside or any>, airborne, sneaking, sprinting, swimming, flying, gliding, climbing,"
                                + " sliding, falling, sleeping, sitting, riding, rolling, night, day, sunlight, health-below:<0 to 1>, zone:<ids>, moon:<phases>,"
                                + " phase:<cycle>,<name>, near-block:<id>,<radius> or"
                                + " near-item:<id>,<radius>, not " + when);
        };
    }

    private static Stronger stronger(JsonObject o) {
        List<Contribution.TraitBonus> gives = new ArrayList<>();
        for (Contribution given : gives(o)) {
            if (!(given instanceof Contribution.TraitBonus bonus)) {
                throw new DomainException("stronger gives only trait bonuses");
            }
            gives.add(bonus);
        }
        return new Stronger(text(o, "trait"), text(o, "danger"), gives);
    }

    /**
     * @param known the ids of the dangers there are
     * @return one warning per entry of the loaded packs that names another; a mod may still add it later
     */
    public synchronized List<String> unknownDangers(Set<String> known) {
        return dangers.entrySet().stream()
                .flatMap(entry -> entry.getValue().stream()
                        .filter(danger -> !known.contains(danger))
                        .map(danger -> entry.getKey() + ": unknown danger " + danger))
                .toList();
    }

    // The dangers an entry names: those it makes someone stronger in, and those its trait bonuses rate.
    private static List<String> dangersIn(JsonElement element) {
        List<String> found = new ArrayList<>();
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(one -> found.addAll(dangersIn(one)));
        } else if (element.isJsonObject()) {
            element.getAsJsonObject().asMap().forEach((key, value) -> {
                found.addAll(dangersIn(value));
            });
        } else if (element.isJsonPrimitive()) {
            Matcher rated = RATED.matcher(element.getAsString());
            if (rated.matches()) {
                found.add(rated.group(1));
            }
        }
        return found;
    }

    private static List<Contribution> gives(JsonObject o) {
        List<Contribution> gives = new ArrayList<>();
        for (JsonElement element : array(o, "gives")) {
            JsonObject g = element.getAsJsonObject();
            if (g.has("kind")) {
                gives.add(new Contribution.Custom(text(g, "kind"), PackKinds.values(g, "kind")));
            } else if (g.has("ability")) {
                gives.add(new Contribution.AbilityGrant(text(g, "ability")));
            } else if (g.has("trait")) {
                gives.add(new Contribution.TraitBonus(text(g, "trait"), number(g, "value")));
            } else if (g.has("species")) {
                gives.add(new Contribution.SpeciesTag(text(g, "species")));
            } else if (g.has("energy")) {
                gives.add(new Contribution.EnergyAccess(text(g, "energy")));
            } else if (g.has("denyEnergy")) {
                gives.add(new Contribution.EnergyDenied(text(g, "denyEnergy")));
            } else if (g.has("look")) {
                gives.add(new Contribution.Look(text(g, "look"), text(g, "value")));
            } else if (g.has("trail")) {
                gives.add(new Contribution.Trail(text(g, "trail")));
            } else {
                throw new DomainException(
                        "gives needs ability, trait, species, energy, denyEnergy, look or trail: " + g);
            }
        }
        return gives;
    }

    private static List<Leveling.Attribute.Scaling> scalings(JsonObject o, String key) {
        List<Leveling.Attribute.Scaling> scales = new ArrayList<>();
        for (JsonElement element : array(o, key)) {
            JsonObject scale = element.getAsJsonObject();
            scales.add(new Leveling.Attribute.Scaling(
                    text(scale, "trait"), number(scale, "base", 0), number(scale, "perPoint")));
        }
        return scales;
    }

    private static List<ItemCost> itemCosts(JsonObject o) {
        List<ItemCost> costs = new ArrayList<>();
        for (JsonElement element : array(o, "items")) {
            JsonObject cost = element.getAsJsonObject();
            costs.add(new ItemCost(text(cost, "item"), (int) number(cost, "count", 1)));
        }
        return costs;
    }

    private static List<Action> actions(JsonObject o, String key) {
        List<Action> actions = new ArrayList<>();
        for (JsonElement element : array(o, key)) {
            JsonObject a = element.getAsJsonObject();
            if (PackKinds.addon(text(a, "do"))) {
                actions.add(new Action.Custom(text(a, "do"), PackKinds.values(a, "do")));
                continue;
            }
            Action.Target target = Action.Target.valueOf(
                    text(a, "target", "self").replace('-', '_').toUpperCase(Locale.ROOT));
            double range = number(a, "range", 0);
            actions.add(
                    switch (text(a, "do")) {
                        case "damage" -> new Action.Damage(target, range, number(a, "amount"));
                        case "heal" -> new Action.Heal(target, range, number(a, "amount"));
                        case "regard" ->
                            new Action.Regard(target, range, number(a, "familiarity", 0), number(a, "amount", 0));
                        case "effect" -> new Action.Effect(target, range, text(a, "effect"), seconds(a, "time"));
                        case "launch" -> new Action.Launch(number(a, "forward", 0), number(a, "up", 0));
                        case "push" -> new Action.Push(target, range, number(a, "speed"));
                        case "projectile" -> new Action.Projectile(text(a, "id"));
                        case "particles" -> new Action.Particles(text(a, "id"));
                        case "sound" -> new Action.Sound(text(a, "id"));
                        case "animation" -> new Action.Animation(text(a, "id"));
                        case "energy" -> new Action.AddEnergy(text(a, "energy"), number(a, "amount"));
                        case "bonus" -> new Action.Bonus(text(a, "trait"), number(a, "value"), seconds(a, "time"));
                        case "enterForm" -> new Action.EnterForm(text(a, "form"));
                        case "leaveForm" -> new Action.LeaveForm();
                        case "summon" -> new Action.Summon(text(a, "summon"));
                        case "dismiss" -> new Action.Dismiss();
                        case "capture" -> new Action.Capture();
                        case "enterInstance" -> new Action.EnterInstance(text(a, "instance"));
                        case "leaveInstance" -> new Action.LeaveInstance();
                        case "giveItem" -> new Action.GiveItem(text(a, "item"), (int) number(a, "quantity", 1));
                        case "xp" -> new Action.Xp((long) number(a, "amount"));
                        case "standing" -> new Action.Standing(text(a, "id"), number(a, "amount"));
                        case "reveal" -> new Action.Reveal(text(a, "tree"), text(a, "node"));
                        case "construct" ->
                            new Action.Construct(
                                    Action.Shape.valueOf(text(a, "shape").toUpperCase(Locale.ROOT)),
                                    text(a, "block"),
                                    (int) number(a, "size", 3),
                                    seconds(a, "time"));
                        case "design" -> new Action.Design(text(a, "block"), seconds(a, "time"));
                        case "grab" -> new Action.Grab(number(a, "range", 20), number(a, "distance", 4));
                        case "hurl" -> new Action.Hurl(number(a, "speed", 0));
                        case "dispel" -> new Action.Dispel(target, range);
                        case "cinematic" ->
                            new Action.Cinematic(text(a, "shot"), number(a, "distance", 4), seconds(a, "time"));
                        case "link" -> new Action.Link(range, seconds(a, "time"));
                        case "curse" -> new Action.Curse(target, range, text(a, "affliction"));
                        case "copy" -> new Action.Copy(range, seconds(a, "time"));
                        case "status" ->
                            new Action.Status(
                                    target, range, text(a, "trait"), number(a, "value", 1), seconds(a, "time"));
                        case "mark" ->
                            new Action.Mark(
                                    target,
                                    range,
                                    text(a, "mark"),
                                    (int) number(a, "stacks", 1),
                                    (int) number(a, "max", 5),
                                    seconds(a, "time"));
                        case "burst" ->
                            new Action.Burst(
                                    target, range, text(a, "mark"), number(a, "amount", 0), number(a, "perStack", 0));
                        case "evolve" -> new Action.Evolve(text(a, "weapon"));
                        case "release" -> new Action.Release(text(a, "weapon"));
                        case "seal" -> new Action.Seal(text(a, "weapon"));
                        case "train" -> new Action.Train(text(a, "drill"));
                        case "shake" -> new Action.Shake(target, range, text(a, "effect"), number(a, "intensity", 1));
                        case "reroll" -> new Action.Reroll(text(a, "gene"));
                        case "upgrade" -> new Action.Upgrade();
                        case "rite" -> new Action.WorkRite(range);
                        case "age" -> new Action.Age(text(a, "id"), (long) number(a, "days", 1));
                        case "takeItem" -> new Action.TakeItem(text(a, "item"), (int) number(a, "quantity", 1));
                        case "discover" -> new Action.Discover(text(a, "waypoint"));
                        case "travel" -> new Action.Travel(text(a, "waypoint"));
                        case "repeat" ->
                            new Action.Repeat((int) number(a, "times", 2), seconds(a, "every"), actions(a, "actions"));
                        case "after" -> new Action.After(seconds(a, "delay"), actions(a, "actions"));
                        case "flag" ->
                            new Action.Flag(
                                    text(a, "name"), !a.has("on") || a.get("on").getAsBoolean());
                        case "order" ->
                            new Action.OrderPartners(
                                    Summon.Order.valueOf(text(a, "order").toUpperCase(Locale.ROOT)));
                        case "claim" -> new Action.Claim(text(a, "unique"));
                        case "renounce" -> new Action.Renounce(text(a, "unique"));
                        case "if" -> new Action.If(when(a, JsonPacks::plain), actions(a, "then"), actions(a, "else"));
                        case "respec" -> new Action.Respec(text(a, "tree"));
                        case "afflict" -> new Action.Afflict(text(a, "id"));
                        case "cure" -> new Action.Cure(text(a, "id"));
                        case "unlock" -> new Action.Unlock(text(a, "choice"));
                        case "offer" -> new Action.Offer(text(a, "offer"));
                        case "signal" -> new Action.Signal(text(a, "name"), (int) number(a, "amount", 1));
                        default -> throw new DomainException("unknown action " + text(a, "do"));
                    });
        }
        return actions;
    }

    // A factor below zero would turn the trait around: -0.3 is not "30 percent less", 0.7 is.
    private void refuseBelowZero(JsonElement element) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(this::refuseBelowZero);
        }
        if (!element.isJsonObject()) {
            return;
        }
        JsonObject o = element.getAsJsonObject();
        if (o.has("trait") && o.has("value") && number(o, "value") < 0) {
            boolean factor = api.powers()
                    .find(text(o, "trait"))
                    .filter(trait -> trait.stacking() == Trait.Stacking.MULTIPLY)
                    .isPresent();
            if (factor) {
                throw new net.ofatech.controlcore.domain.guard.DomainException(
                        text(o, "trait") + " is multiplied, so it cannot be " + o.get("value") + "; 0.7 is 30% less");
            }
        }
        o.entrySet().forEach(e -> refuseBelowZero(e.getValue()));
    }

    private static net.ofatech.helixcore.domain.model.offer.Offer chooseOffer(JsonObject o) {
        List<net.ofatech.helixcore.domain.model.offer.Offer.Option> options = new ArrayList<>();
        for (JsonElement element : array(o, "options")) {
            JsonObject option = element.getAsJsonObject();
            options.add(new net.ofatech.helixcore.domain.model.offer.Offer.Option(
                    text(option, "id"),
                    Text.of(text(option, "name")),
                    option.has("ability") ? text(option, "ability") : null,
                    actions(option, "do")));
        }
        return new net.ofatech.helixcore.domain.model.offer.Offer(
                text(o, "id"),
                Text.of(text(o, "name")),
                (int) number(o, "count", 3),
                (int) number(o, "seconds", 0),
                options);
    }

    // One wrong entry is reported with where it is and does not stop the rest.
    private void each(JsonObject pack, String key, String name, List<String> problems, Consumer<JsonObject> register) {
        JsonArray entries;
        try {
            entries = array(pack, key);
        } catch (RuntimeException e) {
            problems.add(name + ": " + key + " must be a list");
            return;
        }
        for (int index = 0; index < entries.size(); index++) {
            try {
                JsonObject entry = entries.get(index).getAsJsonObject();
                refuseBelowZero(entry);
                register.accept(entry);
                uses(name + ": " + key + "[" + index + "]", entry, problems);
            } catch (RuntimeException e) {
                problems.add(name + ": " + key + "[" + index + "]: " + e.getMessage());
            }
        }
    }

    // The kinds of camp packs added, so that a pack loaded again replaces its own. Guarded by this.
    private final Set<String> campKinds = new HashSet<>();

    private synchronized void tribe(JsonObject o) {
        String id = text(o, "id");
        List<TribeRank> ranks = new ArrayList<>();
        for (JsonElement element : array(o, "ranks")) {
            JsonObject rank = element.getAsJsonObject();
            ranks.add(new TribeRank(
                    text(rank, "id"),
                    Text.of(text(rank, "name")),
                    (int) number(rank, "holders", 0),
                    rights(rank),
                    (int) number(rank, "merit", 0),
                    millis(number(rank, "servedHours", 0) * 3600),
                    number(rank, "pace", 0)));
        }
        List<TreeKind> trees = new ArrayList<>();
        for (JsonElement element : array(o, "trees")) {
            JsonObject tree = element.getAsJsonObject();
            trees.add(new TreeKind(
                    text(tree, "sapling"), Set.copyOf(texts(tree, "woods")), Set.copyOf(texts(tree, "leaves"))));
        }
        Ranks checked = new Ranks(ranks);
        String race = text(o, "race", "trork");
        if (campKinds.contains(id)) {
            api.tribes().replace(id, checked, trees, race);
        } else {
            api.tribes().register(id, checked, trees, race);
            campKinds.add(id);
        }
        if (o.has("newLand") && o.get("newLand").getAsBoolean()) {
            api.tribes().newLand(id, true);
        }
    }

    private static Set<TribeRank.Right> rights(JsonObject rank) {
        Set<TribeRank.Right> rights = new LinkedHashSet<>();
        for (String right : texts(rank, "rights")) {
            try {
                rights.add(TribeRank.Right.valueOf(right.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new DomainException("unknown right \"" + right + "\"");
            }
        }
        return rights;
    }

    private static Map<Group.Permission, String> permissions(JsonObject type) {
        Map<Group.Permission, String> permissions = new EnumMap<>(Group.Permission.class);
        if (type.has("permissions")) {
            type.getAsJsonObject("permissions").entrySet().forEach(entry -> {
                Group.Permission permission = Arrays.stream(Group.Permission.values())
                        .filter(known -> known.name().equalsIgnoreCase(entry.getKey()))
                        .findFirst()
                        .orElseThrow(() -> new DomainException("unknown permission \"" + entry.getKey() + "\""));
                permissions.put(permission, entry.getValue().getAsString());
            });
        }
        return permissions;
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static List<BestiaryApi.Part> parts(JsonObject o, String key) {
        List<BestiaryApi.Part> parts = new ArrayList<>();
        for (JsonElement element : array(o, key)) {
            JsonObject part = element.getAsJsonObject();
            if (part.has("fact")) {
                parts.add(new BestiaryApi.Part(
                        BestiaryApi.Part.Kind.FACT, Text.of(text(part, "fact")), Text.of(text(part, "value"))));
            } else if (part.has("heading")) {
                parts.add(new BestiaryApi.Part(BestiaryApi.Part.Kind.HEADING, Text.of(text(part, "heading")), null));
            } else {
                parts.add(new BestiaryApi.Part(BestiaryApi.Part.Kind.PARAGRAPH, Text.of(text(part, "text")), null));
            }
        }
        return parts;
    }

    private static CreatureMemory.Rules memory(JsonObject o) {
        CreatureMemory.Rules normal = CreatureMemory.Rules.DEFAULT;
        CreatureMemory.Learning usual = normal.learning();
        JsonObject learns = o.has("learns") ? o.getAsJsonObject("learns") : new JsonObject();
        return new CreatureMemory.Rules(
                (int) number(o, "players", normal.players()),
                o.has("friendly") ? flag(o, "friendly") : normal.friendly(),
                days(o, "regardDays", normal.regardHalf()),
                days(o, "familiarityDays", normal.familiarityHalf()),
                number(o, "hostileAt", normal.hostileAt()),
                number(o, "friendlyAt", normal.friendlyAt()),
                new CreatureMemory.Learning(
                        number(learns, "hurtFamiliarity", usual.hurtFamiliarity()),
                        number(learns, "hurtRegard", usual.hurtRegard()),
                        number(learns, "killFamiliarity", usual.killFamiliarity()),
                        number(learns, "killRegard", usual.killRegard()),
                        number(learns, "killRadius", usual.killRadius()),
                        number(learns, "nearFamiliarity", usual.nearFamiliarity()),
                        number(learns, "nearRadius", usual.nearRadius())));
    }

    private static RivalKind rival(JsonObject o) {
        Map<String, String> titles = new HashMap<>();
        Map<String, RivalKind.Art> art = new HashMap<>();
        if (o.has("scars")) {
            o.getAsJsonObject("scars").entrySet().forEach(entry -> {
                JsonObject scar = entry.getValue().getAsJsonObject();
                if (scar.has("title")) {
                    titles.put(entry.getKey(), text(scar, "title"));
                }
                if (scar.has("slot") || scar.has("attachment")) {
                    art.put(entry.getKey(), new RivalKind.Art(text(scar, "slot"), text(scar, "attachment")));
                }
            });
        }
        return new RivalKind(
                number(o, "chance", 0.25),
                (int) number(o, "escapes", 2),
                texts(o, "names"),
                titles,
                art,
                actions(o, "actions"));
    }

    private static Duration days(JsonObject o, String key, Duration otherwise) {
        return o.has(key)
                ? Duration.ofMillis((long) (number(o, key) * Duration.ofDays(1).toMillis()))
                : otherwise;
    }

    private static String text(JsonObject o, String key) {
        if (!o.has(key)) {
            throw new DomainException("missing \"" + key + "\"");
        }
        return o.get(key).getAsString();
    }

    private static String text(JsonObject o, String key, String otherwise) {
        return o.has(key) ? o.get(key).getAsString() : otherwise;
    }

    private static List<String> texts(JsonObject o, String key) {
        List<String> texts = new ArrayList<>();
        array(o, key).forEach(element -> texts.add(element.getAsString()));
        return texts;
    }

    private void campRace(JsonObject o, String from) {
        String id = text(o, "id");
        // Read whole before anything is registered, so a wrong hut leaves the race as it was.
        List<HutDesign> huts = new ArrayList<>();
        for (JsonElement entry : array(o, "huts")) {
            JsonObject hut = entry.getAsJsonObject();
            huts.add(new HutDesign(text(hut, "prefab"), number(hut, "knowledge"), (int) number(hut, "beds")));
        }
        List<String> home = new ArrayList<>();
        for (JsonElement name : array(o, "home")) {
            home.add(name.getAsString());
        }
        boolean counterpart = !o.has("counterpart") || o.get("counterpart").getAsBoolean();
        String villages = text(o, "villages", "");
        boolean newLand = !o.has("newLand") || o.get("newLand").getAsBoolean();
        api.tribes().registerLook(id, text(o, "body", null), text(o, "hut", null), from);
        if (o.has("home") || o.has("counterpart") || o.has("villages") || o.has("newLand")) {
            api.tribes().registerPeople(id, new People(counterpart, home, villages, newLand));
        }
        if (o.has("learningSpeed")) {
            api.tribes().registerHuts(id, number(o, "learningSpeed"), huts, from);
        } else if (!huts.isEmpty()) {
            api.tribes().registerHuts(id, huts, from);
        }
    }

    private static double number(JsonObject o, String key) {
        if (!o.has(key)) {
            throw new DomainException("missing \"" + key + "\"");
        }
        return o.get(key).getAsDouble();
    }

    private static double number(JsonObject o, String key, double otherwise) {
        return o.has(key) ? o.get(key).getAsDouble() : otherwise;
    }

    private static boolean flag(JsonObject o, String key) {
        return o.has(key) && o.get(key).getAsBoolean();
    }

    private static Routine routine(JsonObject o) {
        String quest = text(o, "quest");
        if (Stream.of("every", "reset", "repeatAfter").filter(o::has).count() != 1) {
            throw new DomainException(quest + " needs exactly one of \"every\", \"reset\" or \"repeatAfter\"");
        }
        if (o.has("every")) {
            return new Routine(quest, seconds(o, "every"), actions(o, "penalty"));
        }
        if (o.has("repeatAfter")) {
            return new Routine(quest, seconds(o, "repeatAfter"), actions(o, "penalty"), Routine.Kind.REPEATABLE);
        }
        return switch (text(o, "reset")) {
            case "daily" -> Routine.daily(quest, actions(o, "penalty"));
            case "weekly" -> Routine.weekly(quest, actions(o, "penalty"));
            default -> throw new DomainException(quest + ": \"reset\" is \"daily\" or \"weekly\"");
        };
    }

    private static Duration seconds(JsonObject o, String key) {
        return millis(number(o, key));
    }

    private static Duration millis(double seconds) {
        return Duration.ofMillis(Math.round(seconds * 1000));
    }
}
