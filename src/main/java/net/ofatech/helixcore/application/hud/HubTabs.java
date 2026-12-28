package net.ofatech.helixcore.application.hud;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ContractsApi.UnfinishedMove;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.action.ConstructService;
import net.ofatech.helixcore.application.contract.ContractAdmin;
import net.ofatech.helixcore.application.contract.ContractCommands;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.contract.ContractWords;
import net.ofatech.helixcore.application.contract.GearCommands;
import net.ofatech.helixcore.application.genetics.Heritage;
import net.ofatech.helixcore.application.group.FactionCommands;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.hud.HubSession.Card;
import net.ofatech.helixcore.application.hud.HubSession.Mark;
import net.ofatech.helixcore.application.hud.HubSession.Page;
import net.ofatech.helixcore.application.hud.HubSession.Suit;
import net.ofatech.helixcore.application.hud.HubSession.Tab;
import net.ofatech.helixcore.application.item.WeaponService;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.application.progress.ChoiceService;
import net.ofatech.helixcore.application.progress.LevelService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.application.progress.ShopService;
import net.ofatech.helixcore.application.progress.StandingService;
import net.ofatech.helixcore.application.summon.NameCommands;
import net.ofatech.helixcore.application.summon.SummonService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Blueprint;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.group.Faction;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.group.Relation;
import net.ofatech.helixcore.domain.model.hud.BarView;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.item.Weapon;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Offer;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.summon.Summon;

/**
 * The hub's own tabs. Each one shows what the matching chat commands show and does what they do, so a player
 * needs no command to level up, buy a skill, claim a quest, shop, or leave a group.
 */
public final class HubTabs {

    private HubTabs() {}

    private static String say(PlayerId player, Text text) {
        return Refusals.said(player, text);
    }

    private record Simple(
            String id, Text title, Function<PlayerId, Page> pages, BiFunction<PlayerId, String, String> acts)
            implements Tab {

        @Override
        public String name() {
            return title.fallbackText();
        }

        @Override
        public String name(PlayerId player) {
            return say(player, title);
        }

        @Override
        public Page page(PlayerId player) {
            return pages.apply(player);
        }

        @Override
        public String act(PlayerId player, String action) {
            return acts.apply(player, action);
        }
    }

    static List<Card> attributeCards(LevelService levels, PlayerId player) {
        Leveling.State state = levels.of(player);
        List<Card> cards = new ArrayList<>();
        for (Leveling.Attribute attribute : levels.attributes()) {
            int value = state.attributes().getOrDefault(attribute.id(), 0);
            boolean full = value >= attribute.max();
            String corner = value + "/" + attribute.max();
            if (state.points() > 0 && !full) {
                cards.add(Card.press(
                        Suit.RED,
                        attribute.name(),
                        corner,
                        say(
                                player,
                                Text.key("helixcore.hub.points_to_spend", "{number} point(s) to spend")
                                        .with("number", state.points())),
                        Mark.LIVE,
                        "+1",
                        "attr|" + attribute.id()));
                int most = Math.min(state.points(), attribute.max() - value);
                if (most > 1) {
                    // Pressed twice: attribute points cannot be taken back.
                    cards.add(new Card(
                            Suit.RED,
                            attribute.name(),
                            corner,
                            say(
                                    player,
                                    Text.key("helixcore.hub.spend_at_once", "Spends {number} points on {name}.")
                                            .with("number", most, "name", attribute.name())),
                            Mark.PLAIN,
                            "",
                            "+" + most,
                            "attr|" + attribute.id() + "|" + most,
                            true));
                }
            } else {
                cards.add(Card.show(
                        Suit.RED,
                        attribute.name(),
                        corner,
                        "",
                        Mark.PLAIN,
                        full
                                ? say(player, Text.key("helixcore.hub.at_maximum", "At its maximum"))
                                : say(player, Text.key("helixcore.hub.no_points", "No points to spend"))));
            }
        }
        return cards;
    }

    /** Level, rank, attributes, standings such as karma, genes, and classes or titles. */
    public static Tab character(
            LevelService levels,
            ChoiceService choices,
            GeneticsApi genetics,
            EnergyService energies,
            StandingService standings,
            net.ofatech.helixcore.application.need.AfflictionService afflictions,
            net.ofatech.helixcore.application.need.NeedService needs,
            net.ofatech.helixcore.application.need.AgingService aging) {
        return character(levels, choices, genetics, energies, standings, afflictions, needs, aging, player -> "");
    }

    // A character of mixed heritage is saved as "race+race"; a race whose mod is gone is left out.
    private static Optional<String> raceNames(GeneticsApi genetics, PlayerId player) {
        return genetics.of(player)
                .race()
                .map(joined -> List.of(joined.split("\\+")).stream()
                        .flatMap(id -> genetics.races().stream()
                                .filter(race -> race.id().equals(id)))
                        .map(race -> say(player, race.nameText()))
                        .collect(java.util.stream.Collectors.joining(", ")))
                .filter(names -> !names.isEmpty());
    }

    /** @param lineage what the lineage card says for a player; empty for no card */
    public static Tab character(
            LevelService levels,
            ChoiceService choices,
            GeneticsApi genetics,
            EnergyService energies,
            StandingService standings,
            net.ofatech.helixcore.application.need.AfflictionService afflictions,
            net.ofatech.helixcore.application.need.NeedService needs,
            net.ofatech.helixcore.application.need.AgingService aging,
            java.util.function.Function<PlayerId, String> lineage) {
        return new Simple(
                "character",
                Text.key("helixcore.hub.tab_character", "Character"),
                player -> {
                    Leveling.State state = levels.of(player);
                    Choice.State chosen = choices.of(player);
                    List<String> subtitle = new ArrayList<>();
                    levels.rank(player)
                            .ifPresent(rank -> subtitle.add(say(
                                    player,
                                    Text.key("helixcore.hub.rank", "Rank {name}")
                                            .with("name", rank.name()))));
                    choices.registered().stream()
                            .filter(choice -> choice.id().equals(chosen.active().get(choice.group())))
                            .forEach(choice -> subtitle.add(choice.name()));
                    long toNext = levels.leveling().xpToNext(state.level());
                    List<BarView> bars = new ArrayList<>();
                    bars.add(new BarView(
                            say(player, Text.key("helixcore.hub.experience", "Experience")), state.xp(), toNext));
                    bars.addAll(energies.bars(player));

                    List<Card> cards = new ArrayList<>(attributeCards(levels, player));
                    aging.current(player)
                            .forEach((name, age) -> cards.add(Card.show(
                                    Suit.GOLD,
                                    name,
                                    "",
                                    say(player, Text.key("helixcore.hub.grows", "It grows with you.")),
                                    Mark.PLAIN,
                                    age)));
                    if (needs.choking(player)) {
                        cards.add(Card.show(
                                Suit.RED,
                                say(player, Text.key("helixcore.hub.air", "Air")),
                                "",
                                say(player, Text.key("helixcore.hub.cannot_breathe", "You cannot breathe here.")),
                                Mark.LIVE,
                                say(player, Text.key("helixcore.hub.choking", "Choking"))));
                    }
                    needs.weaknessesOf(player)
                            .forEach((name, exposed) -> cards.add(Card.show(
                                    Suit.RED,
                                    name,
                                    "",
                                    say(player, Text.key("helixcore.hub.weakness", "A weakness of what you are.")),
                                    exposed ? Mark.LIVE : Mark.PLAIN,
                                    exposed
                                            ? say(player, Text.key("helixcore.hub.exposed_now", "Exposed now"))
                                            : say(player, Text.key("helixcore.hub.not_exposed", "Not exposed")))));
                    afflictions
                            .current(player)
                            .forEach((name, stage) -> cards.add(Card.show(
                                    Suit.VIOLET,
                                    name,
                                    "",
                                    say(player, Text.key("helixcore.hub.suffer", "You suffer from this.")),
                                    Mark.LIVE,
                                    stage)));
                    String line = lineage.apply(player);
                    if (!line.isEmpty()) {
                        cards.add(Card.show(
                                Suit.VIOLET,
                                say(player, Text.key("helixcore.hub.lineage", "Lineage")),
                                "",
                                line,
                                Mark.PLAIN,
                                ""));
                    }
                    for (Standing standing : standings.registered()) {
                        double value = standings.of(player, standing.id());
                        cards.add(Card.show(
                                Suit.GOLD,
                                standing.name(),
                                String.valueOf((long) value),
                                say(
                                        player,
                                        Text.key("helixcore.hub.from_to", "From {min} to {max}")
                                                .with("min", (long) standing.min(), "max", (long) standing.max())),
                                Mark.PLAIN,
                                standing.rank(value).map(Standing.Rank::name).orElse("")));
                    }
                    GeneticState dna = genetics.of(player);
                    for (String geneId :
                            genetics.visibleGenes(player).stream().sorted().toList()) {
                        Genome.Pair pair = dna.genome().pairs().get(geneId);
                        Expression expression =
                                genetics.expression(player, geneId).orElse(Expression.DORMANT);
                        boolean active = expression == Expression.ACTIVE;
                        cards.add(Card.show(
                                Suit.GREEN,
                                label(geneId),
                                say(player, Text.key("helixcore.hub.gene", "Gene")),
                                pair == null
                                        ? ""
                                        : say(
                                                player,
                                                Text.key("helixcore.hub.pair", "{first} and {second}")
                                                        .with(
                                                                "first",
                                                                label(pair.first()),
                                                                "second",
                                                                label(pair.second()))),
                                active ? Mark.LIVE : Mark.LOCKED,
                                active
                                        ? say(player, Text.key("helixcore.hub.active", "Active"))
                                        : expression == Expression.DORMANT
                                                ? say(player, Text.key("helixcore.hub.gene_dormant", "Dormant"))
                                                : say(
                                                        player,
                                                        Text.key("helixcore.hub.gene_suppressed", "Suppressed"))));
                    }
                    for (Choice choice : choices.registered()) {
                        String group = label(choice.group());
                        if (choice.id().equals(chosen.active().get(choice.group()))) {
                            cards.add(Card.show(
                                    Suit.VIOLET,
                                    choice.name(),
                                    group,
                                    "",
                                    Mark.DONE,
                                    say(player, Text.key("helixcore.hub.chosen", "Chosen"))));
                        } else if (choice.open() || chosen.unlocked().contains(choice.id())) {
                            cards.add(Card.press(
                                    Suit.VIOLET,
                                    choice.name(),
                                    group,
                                    "",
                                    Mark.LIVE,
                                    say(player, Text.key("helixcore.hub.choose", "Choose")),
                                    "choose|" + choice.id()));
                        } else {
                            cards.add(Card.show(
                                    Suit.VIOLET,
                                    choice.name(),
                                    group,
                                    "",
                                    Mark.LOCKED,
                                    say(player, Text.key("helixcore.hub.locked", "Locked"))));
                        }
                    }
                    return new Page(
                            genetics.species(player)
                                    .map(Species::name)
                                    .or(() -> raceNames(genetics, player))
                                    .orElseGet(() -> say(player, Text.key("helixcore.hub.no_species", "No species"))),
                            String.join(" - ", subtitle),
                            String.valueOf(state.level()),
                            say(
                                    player,
                                    Text.key("helixcore.hub.level_xp", "Level - {xp}/{next} xp")
                                            .with("xp", state.xp(), "next", toNext)),
                            bars,
                            cards);
                },
                (player, action) -> {
                    String[] parts = action.split("\\|", 3);
                    if (parts[0].equals("attr")) {
                        int amount = parts.length > 2 ? Integer.parseInt(parts[2]) : 1;
                        return said(
                                player,
                                levels.spend(player, parts[1], amount),
                                state -> say(
                                        player,
                                        amount == 1
                                                ? Text.key("helixcore.hub.point_spent", "One point spent.")
                                                : Text.key("helixcore.hub.points_spent", "{number} points spent.")
                                                        .with("number", amount)));
                    }
                    return said(
                            player,
                            choices.choose(player, parts[1]),
                            choice -> say(
                                    player,
                                    Text.key("helixcore.hub.you_are_now", "You are now {name}.")
                                            .with("name", choice.name())));
                });
    }

    /**
     * Skill points and every tree, each opening as its own map of nodes.
     *
     * @param abilityName the name of an ability, for the trees that upgrade one
     */
    public static Tab skills(ProgressService progress, BiFunction<PlayerId, String, String> abilityName) {
        return new Simple(
                "skills",
                Text.key("helixcore.hub.tab_skills", "Skills"),
                player -> {
                    SkillTree.State state = progress.skills(player);
                    List<Card> cards = new ArrayList<>();
                    var who = progress.facts(player);
                    for (SkillTree tree : progress.trees()) {
                        int bought = 0;
                        int all = 0;
                        for (SkillTree.Node node : tree.nodes()) {
                            if (!Heritage.listed(tree, state, node, who)) {
                                continue;
                            }
                            bought += tree.rank(state, node.id());
                            all += node.ranks();
                        }
                        if (all == 0) {
                            continue;
                        }
                        cards.add(Card.press(
                                Suit.BLUE,
                                Heritage.words(player, tree.name()),
                                bought + "/" + all,
                                tree.ability().isEmpty()
                                        ? ""
                                        : say(
                                                player,
                                                Text.key("helixcore.hub.upgrades", "Upgrades {name}")
                                                        .with("name", abilityName.apply(player, tree.ability()))),
                                bought == all && all > 0 ? Mark.DONE : Mark.PLAIN,
                                say(player, Text.key("helixcore.hub.open", "Open")),
                                "open|tree|" + tree.id()));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.skills", "Skills")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_trees", "No skill trees are registered."))
                                    : "",
                            String.valueOf(state.points()),
                            say(player, Text.key("helixcore.hub.skill_points", "Skill points")),
                            List.of(),
                            cards);
                },
                (player, action) -> "");
    }

    /** Every registered ability, which of them are the player's, and the slot each one is in. */
    public static Tab abilities(AbilityService abilities) {
        return new Simple(
                "abilities",
                Text.key("helixcore.hub.tab_abilities", "Abilities"),
                player -> {
                    PlayerAbilities mine = abilities.of(player);
                    List<Card> cards = new ArrayList<>();
                    for (Ability ability : abilities.listed(player)) {
                        boolean owned = mine.granted().contains(ability.id());
                        String slot = mine.slots().entrySet().stream()
                                .filter(entry -> entry.getValue().equals(ability.id()))
                                .map(entry -> say(
                                        player,
                                        Text.key("helixcore.hub.in_slot", "Slot {number}")
                                                .with("number", entry.getKey())))
                                .collect(Collectors.joining(", "));
                        cards.add(Card.show(
                                Suit.BLUE,
                                Refusals.said(player, ability.nameText()),
                                slot,
                                "",
                                owned ? Mark.DONE : Mark.LOCKED,
                                owned
                                        ? say(player, Text.key("helixcore.hub.yours", "Yours"))
                                        : say(player, Text.key("helixcore.hub.not_yours", "Not yours"))));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.tab_abilities", "Abilities")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_abilities", "There are no abilities."))
                                    : "",
                            String.valueOf(mine.granted().size()),
                            say(player, Text.key("helixcore.hub.yours", "Yours")),
                            List.of(),
                            cards);
                },
                (player, action) -> "");
    }

    /** The traits and looks the player has now. */
    public static Tab traits(PowersApi powers) {
        return new Simple(
                "traits",
                Text.key("helixcore.hub.tab_traits", "Traits"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    powers.traits(player).entrySet().stream()
                            .sorted(Map.Entry.comparingByKey())
                            .forEach(trait -> cards.add(Card.show(
                                    Suit.GREEN,
                                    label(trait.getKey()),
                                    BigDecimal.valueOf(trait.getValue())
                                            .stripTrailingZeros()
                                            .toPlainString(),
                                    say(player, Text.key("helixcore.hub.trait", "Trait")),
                                    Mark.PLAIN,
                                    "")));
                    powers.looks(player).entrySet().stream()
                            .sorted(Map.Entry.comparingByKey())
                            .forEach(look -> cards.add(Card.show(
                                    Suit.VIOLET,
                                    label(look.getKey()),
                                    "",
                                    say(player, Text.key("helixcore.hub.look", "Look")),
                                    Mark.PLAIN,
                                    label(look.getValue()))));
                    return new Page(
                            say(player, Text.key("helixcore.hub.tab_traits", "Traits")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_traits", "You have no traits or looks."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> "");
    }

    /** The forms a player has learned. No buttons: changing form waits for the late answer of HX-839 step 3. */
    public static Tab forms(
            net.ofatech.helixcore.application.power.FormService forms,
            net.ofatech.helixcore.application.ability.AbilityService abilities,
            java.time.Clock clock) {
        return new Simple(
                "forms",
                Text.key("helixcore.hub.tab_forms", "Forms"),
                player -> {
                    Optional<String> worn = forms.current(player).map(form -> form.id());
                    List<Card> cards = new ArrayList<>();
                    for (var learned : forms.learned(player)) {
                        var form = learned.form();
                        boolean now = worn.filter(form.id()::equals).isPresent();
                        List<String> lines = new ArrayList<>();
                        if (!form.gives().isEmpty()) {
                            lines.add(say(
                                    player,
                                    Text.key("helixcore.hub.form_gives", "Gives: {what}.")
                                            .with(
                                                    "what",
                                                    form.gives().stream()
                                                            .map(HubTabs::gift)
                                                            .collect(java.util.stream.Collectors.joining(", ")))));
                        }
                        lines.add(say(
                                player,
                                form.lasts()
                                        .map(time -> Text.key("helixcore.hub.form_lasts", "Lasts {seconds} s.")
                                                .with("seconds", time.toSeconds()))
                                        .orElseGet(() -> Text.key(
                                                "helixcore.hub.form_until_left", "Lasts until you leave it."))));
                        form.upkeep()
                                .ifPresent(cost -> lines.add(say(
                                        player,
                                        Text.key("helixcore.hub.form_upkeep", "Costs {amount} {energy} every second.")
                                                .with(
                                                        "amount",
                                                        plain(cost.amount()),
                                                        "energy",
                                                        label(cost.resource())))));
                        lines.add(formState(player, forms, abilities, clock, learned));
                        cards.add(Card.show(
                                Suit.VIOLET,
                                form.name(),
                                "",
                                String.join(" ", lines),
                                now ? Mark.LIVE : Mark.PLAIN,
                                now ? say(player, Text.key("helixcore.hub.form_now", "Your form now")) : ""));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.tab_forms", "Forms")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_forms", "You have learned no forms."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> "");
    }

    // Why its ability would not work now, or how long the ability and the form still cool down.
    private static String formState(
            PlayerId player,
            net.ofatech.helixcore.application.power.FormService forms,
            net.ofatech.helixcore.application.ability.AbilityService abilities,
            java.time.Clock clock,
            net.ofatech.helixcore.api.FormsApi.Learned learned) {
        Optional<String> locked = abilities.locked(player, learned.abilityId());
        if (locked.isPresent()) {
            return locked.get();
        }
        java.time.Instant now = clock.instant();
        java.time.Instant free =
                abilities.of(player).instance(learned.abilityId()).cooldownUntil();
        long ability = free.isAfter(now) ? java.time.Duration.between(now, free).toMillis() : 0;
        long form = forms.cooling(player, learned.form().id())
                .map(java.time.Duration::toMillis)
                .orElse(0L);
        long seconds = (Math.max(ability, form) + 999) / 1000;
        return say(
                player,
                seconds > 0
                        ? Text.key("helixcore.hub.form_ready_in", "Ready in {seconds} s.")
                                .with("seconds", seconds)
                        : Text.key("helixcore.hub.form_ready", "Ready"));
    }

    private static String plain(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static String gift(net.ofatech.helixcore.domain.model.power.Contribution given) {
        return switch (given) {
            case net.ofatech.helixcore.domain.model.power.Contribution.AbilityGrant grant -> label(grant.abilityId());
            case net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus bonus ->
                label(bonus.traitId()) + (bonus.value() < 0 ? " " : " +") + plain(bonus.value());
            case net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag tag -> label(tag.tag());
            case net.ofatech.helixcore.domain.model.power.Contribution.EnergyAccess access -> label(access.resource());
            case net.ofatech.helixcore.domain.model.power.Contribution.EnergyDenied denied ->
                "-" + label(denied.resource());
            case net.ofatech.helixcore.domain.model.power.Contribution.Look look ->
                label(look.feature()) + ": " + label(look.value());
            case net.ofatech.helixcore.domain.model.power.Contribution.Trail trail -> label(trail.effectId());
            case net.ofatech.helixcore.domain.model.power.Contribution.Custom custom -> label(custom.kind());
        };
    }

    /** Whether a character entering a world is asked for a race: no DNA yet, and there is one to pick. */
    public static boolean asksForRace(GeneticsApi genetics, List<Race> races, PlayerId player, boolean newPlayer) {
        // Someone from before the shipped races is asked only when a pack or mod has one, as before them.
        return genetics.of(player).unpicked()
                && races.stream().anyMatch(race -> newPlayer || !Race.SHIPPED.contains(race));
    }

    /** Every race, and the way back to the picker for a character with no DNA. */
    public static Tab races(GeneticsApi genetics, Supplier<List<Race>> races) {
        return new Simple(
                "races",
                Text.key("helixcore.hub.tab_races", "Races"),
                player -> {
                    boolean unpicked = genetics.of(player).unpicked();
                    List<Card> cards = new ArrayList<>();
                    for (Race race : races.get()) {
                        cards.add(
                                unpicked
                                        ? Card.press(
                                                Suit.GOLD,
                                                say(player, race.nameText()),
                                                "",
                                                race.description(),
                                                Mark.LIVE,
                                                say(player, Text.key("helixcore.hub.open_picker", "Open picker")),
                                                HubSession.OPEN_RACES)
                                        : Card.show(
                                                Suit.GOLD,
                                                say(player, race.nameText()),
                                                "",
                                                race.description(),
                                                Mark.PLAIN,
                                                ""));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.tab_races", "Races")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_races", "There are no races."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> "");
    }

    /** Every quest with its tasks, to start or to claim. */
    public static Tab quests(ProgressService progress) {
        return quests(progress, null);
    }

    /** With a button on each quest under way that puts it on the screen. */
    public static Tab quests(ProgressService progress, net.ofatech.helixcore.application.tracking.Tracker tracker) {
        return new Simple(
                "quests",
                Text.key("helixcore.hub.tab_quests", "Quests"),
                player -> {
                    Quest.State state = progress.quests(player);
                    List<Card> cards = new ArrayList<>();
                    int ready = 0;
                    for (Quest quest : progress.registeredQuests()) {
                        String corner = quest.skillPoints() > 0 ? "+" + quest.skillPoints() : "";
                        Map<String, Integer> counts = state.progress().get(quest.id());
                        List<String> tasks = new ArrayList<>();
                        quest.tasks()
                                .forEach(task -> tasks.add(label(task.signal()) + " "
                                        + (counts == null
                                                ? 0
                                                : Math.min(task.target(), counts.getOrDefault(task.signal(), 0)))
                                        + "/" + task.target()));
                        String body = String.join(", ", tasks);
                        if (state.claimed().contains(quest.id())) {
                            cards.add(Card.show(
                                    Suit.GOLD,
                                    quest.name(),
                                    corner,
                                    body,
                                    Mark.DONE,
                                    say(player, Text.key("helixcore.hub.claimed", "Claimed"))));
                        } else if (progress.missing(player, quest).isPresent()) {
                            cards.add(Card.show(
                                    Suit.GOLD,
                                    quest.name(),
                                    corner,
                                    body + ". "
                                            + say(
                                                    player,
                                                    progress.missing(player, quest)
                                                            .get()),
                                    Mark.LOCKED,
                                    say(player, Text.key("helixcore.hub.locked", "Locked"))));
                        } else if (counts == null) {
                            cards.add(Card.press(
                                    Suit.GOLD,
                                    quest.name(),
                                    corner,
                                    body,
                                    Mark.PLAIN,
                                    say(player, Text.key("helixcore.hub.start", "Start")),
                                    "quest-start|" + quest.id()));
                        } else if (quest.done(state)) {
                            ready++;
                            cards.add(Card.press(
                                    Suit.GOLD,
                                    quest.name(),
                                    corner,
                                    body,
                                    Mark.LIVE,
                                    say(player, Text.key("helixcore.hub.claim", "Claim")),
                                    "quest-claim|" + quest.id()));
                        } else if (tracker == null) {
                            cards.add(Card.show(
                                    Suit.GOLD,
                                    quest.name(),
                                    corner,
                                    body,
                                    Mark.PLAIN,
                                    say(player, Text.key("helixcore.hub.in_progress", "In progress"))));
                        } else {
                            String goal = net.ofatech.helixcore.application.tracking.Goals.QUEST + quest.id();
                            boolean on = tracker.tracking(player)
                                    .filter(goal::equals)
                                    .isPresent();
                            cards.add(new Card(
                                    Suit.GOLD,
                                    quest.name(),
                                    corner,
                                    body,
                                    Mark.PLAIN,
                                    on
                                            ? say(player, Text.key("helixcore.goal.on_screen", "On your screen"))
                                            : say(player, Text.key("helixcore.hub.in_progress", "In progress")),
                                    on ? "" : say(player, Text.key("helixcore.goal.button", "Track")),
                                    on ? "" : "track|" + goal,
                                    false));
                        }
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.quests", "Quests")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_quests", "There are no quests."))
                                    : "",
                            String.valueOf(ready),
                            say(player, Text.key("helixcore.hub.to_claim", "To claim")),
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    String[] parts = action.split("\\|", 2);
                    if (parts[0].equals("track")) {
                        return tracker.press(player, parts[1]);
                    }
                    return parts[0].equals("quest-start")
                            ? said(
                                    player,
                                    progress.start(player, parts[1]),
                                    quest -> say(
                                            player,
                                            Text.key("helixcore.hub.quest_started", "Started {name}.")
                                                    .with("name", quest.name())))
                            : said(
                                    player,
                                    progress.claim(player, parts[1]),
                                    quest -> say(
                                            player,
                                            Text.key("helixcore.hub.quest_claimed", "Claimed {name}.")
                                                    .with("name", quest.name())));
                });
    }

    /** What the shop sells and whether the player can pay. */
    public static Tab shop(ShopService shop, EnergyService energies) {
        return new Simple(
                "shop",
                Text.key("helixcore.hub.tab_shop", "Shop"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    for (Offer offer : shop.offers()) {
                        String currency = energies.registered().stream()
                                .filter(resource ->
                                        resource.id().equals(offer.price().resource()))
                                .map(resource -> resource.name())
                                .findFirst()
                                .orElse(label(offer.price().resource()));
                        String corner = (long) offer.price().amount() + " " + currency;
                        var unmet = shop.missing(player, offer);
                        if (unmet.isPresent()) {
                            cards.add(Card.show(
                                    Suit.RED, offer.name(), corner, "", Mark.LOCKED, say(player, unmet.get())));
                        } else if (energies.available(player, offer.price().resource())
                                >= offer.price().amount()) {
                            cards.add(Card.press(
                                    Suit.RED,
                                    offer.name(),
                                    corner,
                                    "",
                                    Mark.LIVE,
                                    say(player, Text.key("helixcore.hub.buy", "Buy")),
                                    "shop|" + offer.id()));
                        } else {
                            cards.add(Card.show(
                                    Suit.RED,
                                    offer.name(),
                                    corner,
                                    "",
                                    Mark.LOCKED,
                                    say(
                                            player,
                                            Text.key("helixcore.hub.not_enough", "Not enough {currency}")
                                                    .with("currency", currency))));
                        }
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.shop", "Shop")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.shop_empty", "The shop sells nothing."))
                                    : "",
                            "",
                            "",
                            energies.bars(player),
                            cards);
                },
                (player, action) -> said(
                        player,
                        shop.buy(player, action.split("\\|", 2)[1]),
                        offer -> say(
                                player,
                                Text.key("helixcore.hub.bought", "Bought {name}.")
                                        .with("name", offer.name()))));
    }

    /**
     * The player's groups, invitations and requests; then the selected group: members, perks, and leaving or
     * disbanding it.
     *
     * @param names the name of a player, online or not
     */
    public static Tab group(
            GroupService groups,
            ContractService contracts,
            ContractWords words,
            ContractCommands deals,
            FactionCommands factions,
            Function<UUID, String> names) {
        Tab tab = new Simple(
                "group",
                Text.key("helixcore.hub.tab_group", "Group"),
                player -> {
                    Optional<Group> mine = groups.selected(player);
                    List<Card> cards = new ArrayList<>();
                    if (!contracts.kept()) {
                        cards.add(Card.show(
                                Suit.RED,
                                say(
                                        player,
                                        Text.key("helixcore.hub.contracts_unsaved", "Contracts are not being saved")),
                                "",
                                say(player, Text.key("helixcore.hub.tell_admin", "Tell an admin.")),
                                Mark.LOCKED,
                                ""));
                    }
                    cards.addAll(membershipCards(groups, names, player));
                    cards.addAll(secretCards(factions, player));
                    int waiting = words.waiting(player, groups.selectedId(player));
                    if (waiting > 0) {
                        cards.add(Card.press(
                                Suit.GOLD,
                                say(player, Text.key("helixcore.hub.to_collect", "Items to collect")),
                                String.valueOf(waiting),
                                say(
                                        player,
                                        Text.key(
                                                "helixcore.hub.collect_stacks",
                                                "Stacks from contracts that are over.")),
                                Mark.LIVE,
                                say(player, Text.key("helixcore.hub.collect", "Collect")),
                                "contract-collect|own"));
                    }
                    if (mine.isEmpty()) {
                        return new Page(
                                say(player, Text.key("helixcore.hub.no_group", "No group")),
                                say(
                                        player,
                                        Text.key(
                                                "helixcore.hub.no_group_hint",
                                                "Found one (Actions tab, Group, Group create), or accept an invitation on this tab.")),
                                "",
                                "",
                                List.of(),
                                cards);
                    }
                    Group group = mine.get();
                    int level = groups.level(group);
                    boolean owner = group.owner().equals(player.value());
                    cards.addAll(factionCards(groups, factions, player, group.id()));
                    cards.addAll(relationCards(groups, names, player, group.id()));
                    cards.addAll(contractCards(
                            player, words, group.id(), groups.may(player, group.id(), Group.Permission.CONTRACTS)));
                    group.ranks().entrySet().stream()
                            .sorted(Map.Entry.comparingByKey())
                            .forEach(member -> cards.add(Card.show(
                                    Suit.BLUE,
                                    names.apply(member.getKey()),
                                    label(member.getValue()),
                                    "",
                                    member.getKey().equals(group.owner()) ? Mark.LIVE : Mark.PLAIN,
                                    member.getKey().equals(group.owner())
                                            ? say(player, Text.key("helixcore.hub.owner", "Owner"))
                                            : say(player, Text.key("helixcore.hub.member", "Member")))));
                    for (Group.Perk perk : groups.perks()) {
                        boolean reached = level >= perk.minLevel();
                        cards.add(Card.show(
                                Suit.GREEN,
                                perk.name(),
                                say(
                                        player,
                                        Text.key("helixcore.hub.perk_level", "Lv {level}")
                                                .with("level", perk.minLevel())),
                                "",
                                reached ? Mark.DONE : Mark.LOCKED,
                                reached
                                        ? say(player, Text.key("helixcore.hub.unlocked", "Unlocked"))
                                        : say(
                                                player,
                                                Text.key("helixcore.hub.group_level_needed", "Group level {level}")
                                                        .with("level", perk.minLevel()))));
                    }
                    String going = owner
                            ? disbanding(player, groups, contracts, words, group.id())
                            : leaving(groups, player, group);
                    cards.add(new Card(
                            Suit.RED,
                            owner
                                    ? say(
                                            player,
                                            Text.key("helixcore.hub.disband_named", "Disband {name}")
                                                    .with("name", group.name()))
                                    : say(
                                            player,
                                            Text.key("helixcore.hub.leave_named", "Leave {name}")
                                                    .with("name", group.name())),
                            "",
                            (owner
                                            ? say(
                                                    player,
                                                    Text.key(
                                                            "helixcore.hub.ends_for_all",
                                                            "Ends the group for every member."))
                                            : "")
                                    + going,
                            Mark.PLAIN,
                            "",
                            owner
                                    ? say(player, Text.key("helixcore.hub.disband", "Disband"))
                                    : say(player, Text.key("helixcore.hub.leave", "Leave")),
                            (owner ? "group-disband|" : "group-leave|") + group.id(),
                            true,
                            going));
                    return new Page(
                            group.name(),
                            say(
                                    player,
                                    Text.key("helixcore.hub.members_open", "{number} member(s) - {how}")
                                            .with(
                                                    "number",
                                                    group.ranks().size(),
                                                    "how",
                                                    (group.open()
                                                            ? say(
                                                                    player,
                                                                    Text.key(
                                                                            "helixcore.hub.open_to_join",
                                                                            "open to join"))
                                                            : say(
                                                                    player,
                                                                    Text.key(
                                                                            "helixcore.hub.by_invitation",
                                                                            "by invitation"))))),
                            String.valueOf(level),
                            say(
                                    player,
                                    Text.key("helixcore.hub.group_level_xp", "Group level - {xp} xp")
                                            .with("xp", group.xp())),
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    String[] parts = action.split("\\|");
                    String id = parts[1];
                    if (parts[0].startsWith("relation-")) {
                        return relationAct(groups, factions, player, parts);
                    }
                    switch (parts[0]) {
                        case "contract-collect":
                            return deals.collect(player);
                        case "contract-handin":
                            return deals.handIn(player, id, parts[2]);
                        case "contract-sign":
                            return deals.sign(player, id, parts[2]);
                        case "contract-withdraw":
                            return deals.withdraw(player, id, parts[2]);
                        case "contract-cancel":
                            return deals.cancel(player, id, parts[2]);
                        default:
                            break;
                    }
                    return switch (parts[0]) {
                        case "faction-join" -> factions.join(player, id, parts[2]);
                        case "faction-leave" -> factions.quit(player, id);
                        case "group-hide", "group-show" ->
                            groups.find(id)
                                    .map(one -> factions.hide(player, one, parts[0].equals("group-hide")))
                                    .orElse("");
                        case "group-select" ->
                            told(
                                    factions,
                                    player,
                                    groups.select(player, id),
                                    group -> say(
                                            player,
                                            Text.key("helixcore.hub.selected", "{name} is selected.")
                                                    .with("name", group.name())));
                        case "group-main" ->
                            told(
                                    factions,
                                    player,
                                    groups.main(player, id),
                                    group -> say(
                                            player,
                                            Text.key("helixcore.hub.now_main", "{name} is your main group now.")
                                                    .with("name", group.name())));
                        case "group-accept" ->
                            told(
                                    factions,
                                    player,
                                    groups.accept(player, id),
                                    group -> say(
                                            player,
                                            Text.key("helixcore.hub.joined", "You joined {name}.")
                                                    .with("name", group.name())));
                        case "group-approve", "group-refuse" -> {
                            UUID asked = UUID.fromString(parts[2]);
                            boolean approve = parts[0].equals("group-approve");
                            yield told(
                                    factions,
                                    player,
                                    groups.answer(player, id, PlayerId.of(asked), approve),
                                    group -> approve
                                            // Not "joined": the same answer has to do when the player cannot.
                                            ? say(
                                                    player,
                                                    Text.key(
                                                                    "helixcore.hub.approved",
                                                                    "{player} was approved for {group}.")
                                                            .with("player", names.apply(asked), "group", group.name()))
                                            : say(
                                                    player,
                                                    Text.key(
                                                                    "helixcore.hub.refused",
                                                                    "{player} was refused by {group}.")
                                                            .with(
                                                                    "player",
                                                                    names.apply(asked),
                                                                    "group",
                                                                    group.name())));
                        }
                        case "group-leave" ->
                            told(
                                    factions,
                                    player,
                                    groups.leave(player, id),
                                    group -> say(
                                            player,
                                            Text.key("helixcore.hub.left", "You left {name}.")
                                                    .with("name", group.name())));
                        case "group-disband" ->
                            told(
                                    factions,
                                    player,
                                    groups.disband(player, id),
                                    group -> say(
                                            player,
                                            Text.key("helixcore.hub.no_more", "{name} is no more.")
                                                    .with("name", group.name())));
                        default -> "";
                    };
                });
        return new Tab() {
            @Override
            public String id() {
                return tab.id();
            }

            @Override
            public String name() {
                return tab.name();
            }

            @Override
            public String name(PlayerId player) {
                return tab.name(player);
            }

            @Override
            public Page page(PlayerId player) {
                return tab.page(player);
            }

            @Override
            public String act(PlayerId player, String action) {
                return tab.act(player, action);
            }

            @Override
            public String confirmed(PlayerId player, String action, String stakes) {
                String[] parts = action.split("\\|");
                // Checked once more where nothing can change in between.
                return parts[0].equals("faction-join")
                        ? factions.join(
                                player,
                                parts[1],
                                parts[2],
                                stakes,
                                " "
                                        + say(
                                                player,
                                                Text.key(
                                                                "helixcore.hub.press_join",
                                                                "Press Join again within {seconds} seconds to do it.")
                                                        .with("seconds", FactionCommands.CONFIRM_SECONDS)))
                        : act(player, action);
            }
        };
    }

    /** A card for each running contract on the group tab, to put it on the screen. */
    public static Tab trackedContracts(Tab group, net.ofatech.helixcore.application.tracking.Tracker tracker) {
        return new Slowly(
                group,
                player -> {
                    List<Card> cards = new ArrayList<>();
                    for (var goal : tracker.goals().of(player)) {
                        if (!goal.id().startsWith(net.ofatech.helixcore.application.tracking.Goals.CONTRACT)) {
                            continue;
                        }
                        boolean on = tracker.tracking(player)
                                .filter(goal.id()::equals)
                                .isPresent();
                        cards.add(new Card(
                                Suit.VIOLET,
                                goal.title(),
                                "",
                                goal.line(),
                                Mark.PLAIN,
                                on ? say(player, Text.key("helixcore.goal.on_screen", "On your screen")) : "",
                                on ? "" : say(player, Text.key("helixcore.goal.button", "Track")),
                                on ? "" : goal.action(),
                                false));
                    }
                    return cards;
                },
                (player, action, stakes, text) -> action.startsWith("track|")
                        ? Optional.of(new HubSession.Slow(
                                say(player, Text.key("helixcore.creature.meanwhile", "One moment.")),
                                () -> tracker.press(player, action.substring(6))))
                        : Optional.empty());
    }

    // One card per contract, and one to get out of it.
    private static List<Card> contractCards(PlayerId player, ContractWords words, String mine, boolean signs) {
        List<Card> cards = new ArrayList<>();
        for (Contract contract : words.shown(mine)) {
            Contract.Side side = contract.sideOf(mine).orElseThrow();
            boolean offered = contract.state() == Contract.State.OFFERED;
            boolean owes = signs
                    && contract.open()
                    && ContractWords.owed(contract, side).isPresent();
            boolean signable = signs && ContractWords.signable(contract, side);
            String target = "|" + mine + "|" + contract.id();
            cards.add(new Card(
                    Suit.VIOLET,
                    words.title(player, contract, mine),
                    "",
                    words.terms(player, contract) + (signable ? ContractWords.risks(player, contract) : ""),
                    contract.open() ? offered ? Mark.PLAIN : Mark.LIVE : Mark.LOCKED,
                    words.status(player, contract),
                    owes
                            ? say(player, Text.key("helixcore.hub.hand_in", "Hand in"))
                            : signable ? say(player, Text.key("helixcore.hub.sign", "Sign")) : "",
                    owes ? "contract-handin" + target : signable ? "contract-sign" + target : "",
                    owes || signable,
                    owes
                            ? say(
                                    player,
                                    Text.key("helixcore.hub.hand_in_stakes", "What you hold is handed in for good."))
                            : ContractWords.stakes(contract)));
            if (!signs || !contract.open() || contract.cancelAgreed().contains(side)) {
                continue;
            }
            String other = words.other(contract, mine);
            boolean ours = side == contract.offer().offeredBy();
            cards.add(new Card(
                    Suit.RED,
                    !offered
                            ? say(
                                    player,
                                    Text.key("helixcore.hub.cancel_with", "Cancel the contract with {name}")
                                            .with("name", other))
                            : ours
                                    ? say(
                                            player,
                                            Text.key("helixcore.hub.take_back_offer", "Take back the offer to {name}")
                                                    .with("name", other))
                                    : say(
                                            player,
                                            Text.key("helixcore.hub.turn_down_offer", "Turn down the offer of {name}")
                                                    .with("name", other)),
                    "",
                    offered
                            ? say(player, Text.key("helixcore.hub.goes_back", "What was handed in goes back."))
                            : contract.cancelAgreed().contains(side.other())
                                    ? say(
                                            player,
                                            Text.key(
                                                            "helixcore.hub.other_wants",
                                                            "{name} wants that already: this ends it now.")
                                                    .with("name", other))
                                    : say(
                                            player,
                                            Text.key("helixcore.hub.both_must", "It ends once both groups want that.")),
                    Mark.PLAIN,
                    "",
                    !offered
                            ? say(player, Text.key("helixcore.hub.cancel", "Cancel"))
                            : ours
                                    ? say(player, Text.key("helixcore.hub.take_back", "Take back"))
                                    : say(player, Text.key("helixcore.hub.turn_down", "Turn down")),
                    (offered ? "contract-withdraw" : "contract-cancel") + target,
                    true,
                    ContractWords.stakes(contract)));
        }
        return cards;
    }

    // What ends with the group, so that a second press confirms only what was shown.
    public static String disbanding(
            PlayerId player, GroupService groups, ContractService contracts, ContractWords words, String groupId) {
        String side = groups.sideId(groupId);
        List<String> ends = new ArrayList<>();
        groups.factions()
                .of(groupId)
                .ifPresentOrElse(
                        faction -> ends.add(say(
                                player,
                                Text.key("helixcore.hub.place_in", "its place in {name}")
                                        .with("name", faction.name()))),
                        () -> groups.relations(groupId).forEach(relation -> {
                            String name = groups.sideName(relation.other(side));
                            ends.add(
                                    switch (relation.kind()) {
                                        case PARTNER ->
                                            say(
                                                    player,
                                                    Text.key("helixcore.hub.ends_partner", "partner with {name}")
                                                            .with("name", name));
                                        case ALLY ->
                                            say(
                                                    player,
                                                    Text.key("helixcore.hub.ends_ally", "ally with {name}")
                                                            .with("name", name));
                                        case RIVAL ->
                                            say(
                                                    player,
                                                    Text.key("helixcore.hub.ends_rival", "rival with {name}")
                                                            .with("name", name));
                                        case WAR ->
                                            say(
                                                    player,
                                                    Text.key("helixcore.hub.ends_war", "war with {name}")
                                                            .with("name", name));
                                    });
                        }));
        contracts.all().stream()
                .filter(contract -> contract.open() && contract.sideOf(groupId).isPresent())
                .forEach(contract -> ends.add(
                        contract.state() == Contract.State.SIGNED
                                ? say(
                                        player,
                                        Text.key("helixcore.hub.ends_signed", "{title} (signed)")
                                                .with("title", words.title(player, contract, groupId)))
                                : say(
                                        player,
                                        Text.key("helixcore.hub.ends_offered", "{title} (offered)")
                                                .with("title", words.title(player, contract, groupId)))));
        return ends.isEmpty()
                ? ""
                : " "
                        + say(
                                player,
                                Text.key("helixcore.hub.also_ends", "Also ends: {list}.")
                                        .with("list", ends.stream().sorted().collect(Collectors.joining(", "))));
    }

    public static String leaving(GroupService groups, PlayerId player, Group group) {
        boolean waits = group.mains().containsKey(player.value())
                && groups.all(player).stream()
                        .anyMatch(one -> groups.wars().stream().anyMatch(war -> war.has(groups.sideId(one.id()))));
        return waits
                ? say(
                        player,
                        Text.key("helixcore.hub.no_new_main", "You get no other main group until the war is over."))
                : "";
    }

    // What the group is to others, the offers it has, and what it shares with partners.
    private static List<Card> relationCards(
            GroupService groups, Function<UUID, String> names, PlayerId player, String mine) {
        List<Card> cards = new ArrayList<>();
        boolean manages = groups.may(player, mine, Group.Permission.RELATIONS);
        for (Relation relation : groups.relations(mine)) {
            String side = relation.other(groups.sideId(mine));
            // Buttons name a group; any group of the other side stands for it.
            Optional<Group> other = groups.groupsOf(side).stream().findFirst();
            if (other.isEmpty()) {
                continue;
            }
            String name = groups.sideName(side);
            String target = "|" + mine + "|" + other.get().id();
            boolean war = relation.kind() == Relation.Kind.WAR;
            long hours = groups.hoursUntil(relation.fightsFrom());
            String state = switch (relation.kind()) {
                case PARTNER -> say(player, Text.key("helixcore.hub.partner", "Partner"));
                case ALLY -> say(player, Text.key("helixcore.hub.ally", "Ally"));
                case RIVAL -> say(player, Text.key("helixcore.hub.rival", "Rival"));
                case WAR ->
                    hours == 0
                            ? say(player, Text.key("helixcore.hub.at_war", "At war"))
                            : say(
                                    player,
                                    Text.key("helixcore.hub.war_in", "War in {hours} h")
                                            .with("hours", hours));
            };
            // Only the side that declared a rivalry can end it.
            boolean presses = manages
                    && (relation.kind() != Relation.Kind.RIVAL || relation.by().equals(groups.sideId(mine)));
            cards.add(new Card(
                    war ? Suit.RED : Suit.GREEN,
                    name,
                    "",
                    !presses
                            ? ""
                            : switch (relation.kind()) {
                                case PARTNER ->
                                    say(
                                            player,
                                            Text.key(
                                                    "helixcore.hub.ending_partner",
                                                    "Ending it stops everything you share with each other."));
                                case ALLY ->
                                    say(
                                            player,
                                            Text.key(
                                                    "helixcore.hub.ending_ally",
                                                    "Ending it takes away the protection allies give each other."));
                                default -> "";
                            },
                    war ? Mark.LIVE : Mark.PLAIN,
                    state,
                    !presses
                            ? ""
                            : war
                                    ? say(player, Text.key("helixcore.hub.offer_peace", "Offer peace"))
                                    : say(player, Text.key("helixcore.hub.end", "End")),
                    !presses ? "" : (war ? "relation-peace" : "relation-end") + target,
                    presses,
                    // Which relationship, and whose: either can change between the two presses.
                    relation.id() + "|" + relation.kind() + "|" + groups.sideId(mine)));
            if (manages && relation.kind() == Relation.Kind.PARTNER) {
                for (Relation.Benefit benefit : Relation.Benefit.values()) {
                    boolean ticked = relation.benefits()
                            .getOrDefault(groups.sideId(mine), Set.of())
                            .contains(benefit);
                    cards.add(new Card(
                            Suit.GREEN,
                            benefit == Relation.Benefit.ONLINE
                                    ? say(
                                            player,
                                            Text.key("helixcore.hub.show_online", "Show {name} who is online")
                                                    .with("name", name))
                                    : say(
                                            player,
                                            Text.key("helixcore.hub.share_signals", "Share signals with {name}")
                                                    .with("name", name)),
                            "",
                            say(player, Text.key("helixcore.hub.both_share", "Counts once both groups share it.")),
                            ticked ? Mark.DONE : Mark.PLAIN,
                            ticked ? say(player, Text.key("helixcore.hub.shared", "Shared")) : "",
                            ticked
                                    ? say(player, Text.key("helixcore.hub.stop", "Stop"))
                                    : say(player, Text.key("helixcore.hub.share", "Share")),
                            "relation-share" + target + "|" + benefit,
                            false));
                }
            }
        }
        Set<UUID> online = groups.partnersOnline(player, mine);
        if (!online.isEmpty()) {
            cards.add(Card.show(
                    Suit.GREEN,
                    say(player, Text.key("helixcore.hub.partners_online", "Online at your partners")),
                    String.valueOf(online.size()),
                    online.stream().map(names).sorted().collect(Collectors.joining(", ")),
                    Mark.PLAIN,
                    ""));
        }
        for (Relation.Offer offer : groups.offers(player, mine)) {
            Optional<Group> from = groups.groupsOf(offer.from()).stream().findFirst();
            if (from.isEmpty()) {
                continue;
            }
            String from_ = groups.sideName(offer.from());
            String what = switch (offer.kind()) {
                case PARTNER ->
                    say(
                            player,
                            Text.key("helixcore.hub.partnership_by", "Partnership offered by {name}")
                                    .with("name", from_));
                case ALLY ->
                    say(
                            player,
                            Text.key("helixcore.hub.alliance_by", "Alliance offered by {name}")
                                    .with("name", from_));
                case RIVAL, WAR ->
                    say(
                            player,
                            Text.key("helixcore.hub.peace_by", "Peace offered by {name}")
                                    .with("name", from_));
            };
            cards.add(Card.press(
                    Suit.VIOLET,
                    what,
                    "",
                    "",
                    Mark.LIVE,
                    say(player, Text.key("helixcore.hub.accept", "Accept")),
                    "relation-accept|" + mine + "|" + from.get().id() + "|" + offer.kind()));
        }
        return cards;
    }

    private static String relationAct(GroupService groups, FactionCommands factions, PlayerId player, String[] parts) {
        String mine = parts[1];
        String other = parts[2];
        String name = groups.sideName(groups.sideId(other));
        return switch (parts[0]) {
            case "relation-end" ->
                told(
                        factions,
                        player,
                        groups.end(player, mine, other),
                        ended -> say(
                                player,
                                Text.key("helixcore.hub.neutral_now", "{name} and you are neutral now.")
                                        .with("name", name)));
            case "relation-share" -> {
                Relation.Benefit benefit = Relation.Benefit.valueOf(parts[3]);
                Set<Relation.Benefit> ticked = new HashSet<>();
                groups.between(mine, other)
                        .ifPresent(relation ->
                                ticked.addAll(relation.benefits().getOrDefault(groups.sideId(mine), Set.of())));
                boolean stops = ticked.remove(benefit);
                if (!stops) {
                    ticked.add(benefit);
                }
                yield told(
                        factions,
                        player,
                        groups.benefits(player, mine, other, ticked),
                        shared -> stops
                                ? say(
                                        player,
                                        Text.key("helixcore.hub.no_longer_shared", "No longer shared with {name}.")
                                                .with("name", name))
                                : say(
                                        player,
                                        Text.key("helixcore.hub.shared_with", "Shared with {name}.")
                                                .with("name", name)));
            }
            default -> {
                Relation.Kind kind =
                        parts[0].equals("relation-peace") ? Relation.Kind.WAR : Relation.Kind.valueOf(parts[3]);
                String now = switch (kind) {
                    case PARTNER ->
                        say(
                                player,
                                Text.key("helixcore.hub.now_partners", "{name} and you are partners now.")
                                        .with("name", name));
                    case ALLY ->
                        say(
                                player,
                                Text.key("helixcore.hub.now_allies", "{name} and you are allies now.")
                                        .with("name", name));
                    case RIVAL, WAR ->
                        say(
                                player,
                                Text.key("helixcore.hub.now_peace", "{name} and you are at peace now.")
                                        .with("name", name));
                };
                String asked = switch (kind) {
                    case PARTNER ->
                        say(
                                player,
                                Text.key("helixcore.hub.asked_partners", "Offered to be partners to {name}.")
                                        .with("name", name));
                    case ALLY ->
                        say(
                                player,
                                Text.key("helixcore.hub.asked_allies", "Offered to be allies to {name}.")
                                        .with("name", name));
                    case RIVAL ->
                        say(
                                player,
                                Text.key("helixcore.hub.asked_at_peace", "Offered to be at peace to {name}.")
                                        .with("name", name));
                    case WAR ->
                        say(
                                player,
                                Text.key("helixcore.hub.asked_peace", "Offered peace to {name}.")
                                        .with("name", name));
                };
                yield told(
                        factions,
                        player,
                        kind == Relation.Kind.WAR
                                ? groups.peace(player, mine, other)
                                : groups.offer(player, mine, other, kind),
                        offer -> offer.accepted() ? now : asked);
            }
        };
    }

    // One card per group the player is in, per invitation to them and per answer to who asks to join.
    private static List<Card> membershipCards(GroupService groups, Function<UUID, String> names, PlayerId player) {
        List<Card> cards = new ArrayList<>();
        if (!groups.kept()) {
            cards.add(Card.show(
                    Suit.RED,
                    say(player, Text.key("helixcore.hub.groups_unsaved", "Groups are not being saved")),
                    "",
                    say(player, Text.key("helixcore.hub.tell_admin", "Tell an admin.")),
                    Mark.LOCKED,
                    ""));
        }
        groups.waitingText(player)
                .ifPresent(why -> cards.add(Card.show(
                        Suit.RED,
                        say(player, Text.key("helixcore.hub.no_main", "You have no main group")),
                        "",
                        why,
                        Mark.LOCKED,
                        say(player, Text.key("helixcore.hub.paused", "Paused")))));
        String selected = groups.selectedId(player);
        for (Group group : groups.all(player)) {
            boolean main = group.mains().containsKey(player.value());
            boolean shown = group.id().equals(selected);
            // Pressed twice, as it shows everybody a membership the player hid.
            boolean shows = shown && !main && group.hidden().contains(player.value());
            cards.add(new Card(
                    Suit.GOLD,
                    group.name(),
                    say(
                            player,
                            Text.key("helixcore.hub.perk_level", "Lv {level}").with("level", groups.level(group))),
                    shows ? FactionCommands.showing(player, group) : "",
                    shown ? Mark.LIVE : Mark.PLAIN,
                    main
                            ? shown
                                    ? say(player, Text.key("helixcore.hub.main_selected", "Main group, selected"))
                                    : say(player, Text.key("helixcore.hub.main_group", "Main group"))
                            : shown ? say(player, Text.key("helixcore.hub.selected_note", "Selected")) : "",
                    !shown
                            ? say(player, Text.key("helixcore.hub.select", "Select"))
                            : main ? "" : say(player, Text.key("helixcore.hub.make_main", "Make main")),
                    !shown ? "group-select|" + group.id() : main ? "" : "group-main|" + group.id(),
                    shows));
        }
        for (Group group : groups.invitations(player)) {
            cards.add(Card.press(
                    Suit.VIOLET,
                    say(
                            player,
                            Text.key("helixcore.hub.invitation_to", "Invitation to {name}")
                                    .with("name", group.name())),
                    "",
                    say(
                            player,
                            Text.key("helixcore.hub.member_count", "{number} member(s)")
                                    .with(
                                            "number",
                                            group.members().stream()
                                                    .filter(member -> group.shows(member, player.value()))
                                                    .count())),
                    Mark.LIVE,
                    say(player, Text.key("helixcore.hub.accept", "Accept")),
                    "group-accept|" + group.id()));
        }
        for (PlayerId asked : groups.requests(player, selected)) {
            String name = names.apply(asked.value());
            String target = "|" + selected + "|" + asked.value();
            cards.add(Card.press(
                    Suit.VIOLET,
                    say(
                            player,
                            Text.key("helixcore.hub.approve_named", "Approve {name}")
                                    .with("name", name)),
                    "",
                    say(player, Text.key("helixcore.hub.asks_to_join", "Asks to join.")),
                    Mark.LIVE,
                    say(player, Text.key("helixcore.hub.approve", "Approve")),
                    "group-approve" + target));
            cards.add(Card.press(
                    Suit.VIOLET,
                    say(
                            player,
                            Text.key("helixcore.hub.refuse_named", "Refuse {name}")
                                    .with("name", name)),
                    "",
                    say(player, Text.key("helixcore.hub.asks_to_join", "Asks to join.")),
                    Mark.LIVE,
                    say(player, Text.key("helixcore.hub.refuse", "Refuse")),
                    "group-refuse" + target));
        }
        return cards;
    }

    // One card per group of a secret kind that the player can hide being in, or does.
    private static List<Card> secretCards(FactionCommands factions, PlayerId player) {
        return factions.hideable(player).stream()
                .map(group -> {
                    boolean hidden = group.hidden().contains(player.value());
                    return new Card(
                            Suit.VIOLET,
                            say(
                                    player,
                                    Text.key("helixcore.hub.membership_of", "Membership of {name}")
                                            .with("name", group.name())),
                            "",
                            hidden
                                    ? say(
                                            player,
                                            Text.key("helixcore.hub.nobody_sees", "Nobody outside it can see it."))
                                    : say(player, Text.key("helixcore.hub.everybody_sees", "Everybody can see it.")),
                            Mark.PLAIN,
                            hidden ? say(player, Text.key("helixcore.hub.secret_member", "Secret member")) : "",
                            hidden
                                    ? say(player, Text.key("helixcore.hub.show", "Show"))
                                    : say(player, Text.key("helixcore.hub.hide", "Hide")),
                            (hidden ? "group-show|" : "group-hide|") + group.id(),
                            hidden);
                })
                .toList();
    }

    // The selected group's faction, and the offers to it. Groups only, never who is in them.
    private static List<Card> factionCards(
            GroupService groups, FactionCommands factions, PlayerId player, String groupId) {
        List<Card> cards = new ArrayList<>();
        boolean decides = groups.may(player, groupId, Group.Permission.RELATIONS);
        boolean leaves = factions.mayLeave(player, groupId);
        groups.factions()
                .of(groupId)
                .ifPresent(faction -> cards.add(new Card(
                        Suit.GOLD,
                        say(
                                player,
                                Text.key("helixcore.hub.faction_named", "Faction: {name}")
                                        .with("name", faction.name())),
                        "",
                        say(
                                        player,
                                        Text.key("helixcore.hub.it_is", "It is {about}.")
                                                .with("about", factions.about(player, faction)))
                                + (decides ? " " + factions.leaving(player, groupId) : ""),
                        Mark.LIVE,
                        "",
                        decides ? say(player, Text.key("helixcore.hub.leave_faction", "Leave faction")) : "",
                        decides ? "faction-leave|" + groupId : "",
                        leaves,
                        factions.leaving(player, groupId))));
        for (Faction.Invite invite : groups.factions().invites(player, groupId)) {
            cards.add(new Card(
                    Suit.VIOLET,
                    say(
                            player,
                            Text.key("helixcore.hub.offer_named", "Offer: {name}")
                                    .with("name", invite.name())),
                    "",
                    factions.joining(player, groupId, invite.from()),
                    Mark.LIVE,
                    "",
                    say(player, Text.key("helixcore.hub.join", "Join")),
                    "faction-join|" + groupId + "|" + invite.from(),
                    factions.mayJoin(groupId, invite.from()),
                    factions.joining(player, groupId, invite.from())));
        }
        return cards;
    }

    /** The selected group's creatures on the Group tab. Holders act on them; other members see them. */
    public static Tab groupCreatures(
            Tab group,
            SummonService summons,
            net.ofatech.helixcore.application.summon.NameCommands names,
            GearCommands gear,
            GroupService groups) {
        return new Slowly(
                group,
                player -> {
                    List<Card> cards = new ArrayList<>();
                    groups.selected(player).ifPresent(mine -> {
                        if (!summons.ofGroup(mine.id()).isEmpty()) {
                            cards.addAll(unsavedCreatures(player, names, summons));
                        }
                        boolean holder = groups.may(player, mine.id(), Group.Permission.CREATURES);
                        for (var one : summons.ofGroup(mine.id())) {
                            if (holder) {
                                creatureCards(player, names, summons, gear, one, cards);
                            } else {
                                cards.add(Card.show(
                                        Suit.VIOLET,
                                        names.shown(player, one),
                                        "",
                                        names.kind(player, one),
                                        summons.isOut(one) ? Mark.LIVE : Mark.PLAIN,
                                        ""));
                            }
                        }
                    });
                    return cards;
                },
                (player, action, stakes, text) -> {
                    String[] asked = action.split("\\|", 2);
                    Supplier<String> work = switch (asked[0]) {
                        case "named-rename" -> () -> names.rename(player, asked[1], text);
                        case "named-call" -> () -> names.call(player, asked[1]);
                        case "named-order" ->
                            () -> names.order(player, asked[1].split("\\|")[0], asked[1].split("\\|")[1]);
                        case "named-away" -> () -> names.away(player, asked[1]);
                        case "named-away-lost" -> () -> names.awayShown(player, asked[1], stakes);
                        case "named-call-lost" -> () -> names.callShown(player, asked[1], stakes);
                        case "named-release" -> () -> names.releaseShown(player, asked[1], stakes);
                        case "named-revive" -> () -> names.reviveShown(player, asked[1], stakes);
                        case "gear-give" -> () -> gear.giveById(player, idOf(asked[1]));
                        case "gear-take" -> takeShown(player, asked[1], gear, names);
                        case "gear-collect" -> () -> gear.collect(player, asked[1]);
                        default -> null;
                    };
                    return Optional.ofNullable(work).map(found -> slowly(player, names, names.once(player, found)));
                });
    }

    /** Giving an adopted creature away, and accepting one, on the Summons tab. */
    public static Tab giving(
            Tab summonsTab,
            SummonService summons,
            net.ofatech.helixcore.application.summon.NameCommands names,
            GroupService groups,
            Function<UUID, String> players,
            Function<String, PlayerId> byName) {
        String[] to = {""}; // of this hub page: whom the next gift is for
        return new Slowly(
                summonsTab,
                player -> giftCards(player, summons, names, groups, players, byName, to[0]),
                (player, action, stakes, text) -> {
                    String[] asked = action.split("\\|", 2);
                    Supplier<String> work = switch (asked[0]) {
                        case "give-to" ->
                            () -> {
                                String typed = text.strip();
                                if (!typed.isEmpty() && byName.apply(typed) == null) {
                                    return names.say(
                                            player,
                                            Text.key("helixcore.creature.adopt_no_player", "There is no player {name}.")
                                                    .with("name", typed));
                                }
                                to[0] = typed;
                                return "";
                            };
                        case "give" ->
                            () -> {
                                PlayerId whom = byName.apply(to[0]);
                                return whom == null
                                        ? names.say(
                                                player,
                                                Text.key(
                                                                "helixcore.creature.adopt_no_player",
                                                                "There is no player {name}.")
                                                        .with("name", to[0]))
                                        : names.giveShown(
                                                player,
                                                asked[1],
                                                net.ofatech.helixcore.api.IndividualsApi.Recipient.player(whom),
                                                to[0],
                                                stakes);
                            };
                        case "give-group" ->
                            () -> {
                                // The action names the group, so a changed selection cannot move the gift.
                                String[] ids = asked[1].split("\\|", 2);
                                return groups.find(ids[1])
                                        .map(into -> names.giveShown(
                                                player,
                                                ids[0],
                                                net.ofatech.helixcore.api.IndividualsApi.Recipient.group(into.id()),
                                                into.name(),
                                                stakes))
                                        .orElseGet(() -> names.say(
                                                player,
                                                Text.key(
                                                        "helixcore.refusal.creature_not_member",
                                                        "You are not in that group.")));
                            };
                        case "gift-accept" -> () -> names.accept(player, PlayerId.of(UUID.fromString(asked[1])));
                        default -> null;
                    };
                    return Optional.ofNullable(work).map(found -> slowly(player, names, names.once(player, found)));
                });
    }

    private static List<Card> giftCards(
            PlayerId player,
            SummonService summons,
            net.ofatech.helixcore.application.summon.NameCommands names,
            GroupService groups,
            Function<UUID, String> players,
            Function<String, PlayerId> byName,
            String to) {
        List<Card> cards = new ArrayList<>();
        summons.offersTo(player)
                .forEach(offer -> cards.add(Card.press(
                        Suit.GOLD,
                        names.shown(player, offer.creature()),
                        "",
                        names.offeredNotice(player, players.apply(offer.giver().value()), offer.creature()),
                        Mark.LIVE,
                        names.say(player, Text.key("helixcore.creature.button_accept", "Accept")),
                        "gift-accept|" + offer.giver().value())));
        var mine = summons.of(player).stream()
                .filter(one -> one.isAdopted() && one.diedAt() == null)
                .toList();
        if (mine.isEmpty()) {
            return cards;
        }
        cards.add(Card.typed(
                Suit.GOLD,
                names.say(player, Text.key("helixcore.creature.give_title", "Give a creature away")),
                "",
                to.isEmpty()
                        ? names.say(player, Text.key("helixcore.creature.give_choose", "Type the player it is for."))
                        : names.say(
                                player,
                                Text.key("helixcore.creature.adopt_for_name", "For {owner}.")
                                        .with("owner", to)),
                Mark.PLAIN,
                names.say(player, Text.key("helixcore.creature.button_choose", "Choose")),
                "give-to"));
        PlayerId whom = to.isEmpty() ? null : byName.apply(to);
        var group = groups.selected(player);
        for (var one : mine) {
            if (whom != null) {
                cards.add(gift(
                        names.shown(player, one),
                        names.giftWarning(
                                player, one, net.ofatech.helixcore.api.IndividualsApi.Recipient.player(whom), to),
                        names.say(player, Text.key("helixcore.creature.button_give", "Give")),
                        "give|" + one.id()));
            }
            group.ifPresent(into -> cards.add(gift(
                    names.shown(player, one),
                    names.giftWarning(
                            player,
                            one,
                            net.ofatech.helixcore.api.IndividualsApi.Recipient.group(into.id()),
                            into.name()),
                    names.say(player, Text.key("helixcore.creature.button_give_group", "Give to group")),
                    "give-group|" + one.id() + "|" + into.id())));
        }
        return cards;
    }

    private static Card gift(String title, String warning, String button, String action) {
        return new Card(Suit.RED, title, "", warning, Mark.PLAIN, "", button, action, true, warning);
    }

    /** The names on top of the admin tab, each to take away. */
    public static Tab namedAdmin(
            Tab admin,
            net.ofatech.helixcore.application.summon.NameCommands names,
            SummonService summons,
            Function<UUID, String> players,
            Function<String, PlayerId> byName,
            java.util.function.Predicate<PlayerId> allowed) {
        String[] search = {""}; // of this hub page: a tab is made for each one
        String[] owner = {""}; // for whom the next adoption is; empty for nobody
        // What "look around" found, each with what adopting it would do.
        List<Map.Entry<UUID, String>> near = new java.util.concurrent.CopyOnWriteArrayList<>();
        return new Slowly(
                admin,
                player -> {
                    if (!allowed.test(player)) {
                        return List.of();
                    }
                    List<Card> cards = new ArrayList<>(unsavedCreatures(player, names, summons));
                    cards.addAll(nameCards(player, names, summons, players, search[0]));
                    cards.addAll(absentCards(player, names, summons, players));
                    for (var one : names.dead()) {
                        var gone = summons.withoutKind(one);
                        if (gone.isPresent()) {
                            cards.add(Card.show(
                                    Suit.GOLD,
                                    names.shown(player, one),
                                    "",
                                    names.say(player, gone.get().message()),
                                    Mark.LOCKED,
                                    ""));
                            continue;
                        }
                        cards.add(Card.press(
                                Suit.GOLD,
                                names.shown(player, one),
                                "",
                                names.kind(player, one),
                                Mark.PLAIN,
                                names.say(player, Text.key("helixcore.creature.button_revive", "Revive")),
                                "admin-revive|" + one.id()));
                    }
                    cards.addAll(adoptCards(player, names, summons, owner[0], near));
                    return cards;
                },
                (player, action, stakes, text) -> {
                    String[] asked = action.split("\\|", 2);
                    Supplier<String> work = switch (asked[0]) {
                        case "named-search" ->
                            () -> {
                                search[0] = text.strip();
                                return "";
                            };
                        case "adopt-owner" ->
                            () -> {
                                String typed = text.strip();
                                if (!typed.isEmpty() && byName.apply(typed) == null) {
                                    return names.say(
                                            player,
                                            Text.key("helixcore.creature.adopt_no_player", "There is no player {name}.")
                                                    .with("name", typed));
                                }
                                owner[0] = typed;
                                near.clear();
                                return "";
                            };
                        case "adopt-look" ->
                            () -> {
                                near.clear();
                                PlayerId whom = owner[0].isEmpty() ? null : byName.apply(owner[0]);
                                names.near(player)
                                        .forEach(body ->
                                                near.add(Map.entry(body, names.preview(player, body, owner[0], whom))));
                                return "";
                            };
                        case "adopt" ->
                            () -> {
                                PlayerId whom = owner[0].isEmpty() ? null : byName.apply(owner[0]);
                                if (!owner[0].isEmpty() && whom == null) {
                                    return names.say(
                                            player,
                                            Text.key("helixcore.creature.adopt_no_player", "There is no player {name}.")
                                                    .with("name", owner[0]));
                                }
                                String said =
                                        names.adoptShown(player, UUID.fromString(asked[1]), owner[0], whom, stakes);
                                near.removeIf(found -> found.getKey().toString().equals(asked[1]));
                                return said;
                            };
                        case "named-reset" ->
                            () -> summons.all().stream()
                                    .filter(one -> one.id().toString().equals(asked[1]) && one.owner() != null)
                                    .findFirst()
                                    .map(found -> names.reset(player, PlayerId.of(found.owner()), asked[1], stakes))
                                    .orElseGet(() -> names.say(
                                            player,
                                            Text.key(
                                                    "helixcore.refusal.creature_unknown",
                                                    "You have no such creature.")));
                        case "unowned-release" -> () -> names.releaseUnownedShown(player, asked[1], stakes);
                        case "admin-revive" -> () -> names.adminRevive(player, asked[1]);
                        case "absent-release" ->
                            () -> names.releaseAbsentShown(player, UUID.fromString(asked[1]), stakes);
                        default -> null;
                    };
                    if (work == null) {
                        return Optional.empty();
                    }
                    Supplier<String> mine = work;
                    // Asked again where the work runs: rights may have changed since the press.
                    Supplier<String> checked = () -> allowed.test(player)
                            ? mine.get()
                            : names.say(player, Text.key("helixcore.refusal.not_allowed", "You may not do that."));
                    return Optional.of(slowly(player, names, names.once(player, checked)));
                });
    }

    private static List<Card> adoptCards(
            PlayerId admin,
            net.ofatech.helixcore.application.summon.NameCommands names,
            SummonService summons,
            String owner,
            List<Map.Entry<UUID, String>> near) {
        List<Card> cards = new ArrayList<>();
        cards.add(Card.typed(
                Suit.GOLD,
                names.say(admin, Text.key("helixcore.creature.adopt_title", "Adopt a creature")),
                "",
                owner.isEmpty()
                        ? names.say(
                                admin,
                                Text.key(
                                        "helixcore.creature.adopt_for_nobody",
                                        "For nobody: admins can only list and release it. Type a player to change that."))
                        : names.say(
                                admin,
                                Text.key("helixcore.creature.adopt_for_name", "For {owner}.")
                                        .with("owner", owner)),
                Mark.PLAIN,
                names.say(admin, Text.key("helixcore.creature.button_owner", "Set owner")),
                "adopt-owner"));
        cards.add(Card.press(
                Suit.GOLD,
                names.say(admin, Text.key("helixcore.creature.adopt_near", "Creatures near you")),
                "",
                "",
                Mark.PLAIN,
                names.say(admin, Text.key("helixcore.creature.button_look", "Look around")),
                "adopt-look"));
        near.forEach(found -> cards.add(new Card(
                Suit.GOLD,
                names.say(admin, Text.key("helixcore.creature.adopt_title", "Adopt a creature")),
                "",
                found.getValue(),
                Mark.PLAIN,
                "",
                names.say(admin, Text.key("helixcore.creature.button_adopt", "Adopt")),
                "adopt|" + found.getKey(),
                true,
                found.getValue())));
        summons.all().stream()
                .filter(one -> one.unowned() && !one.isTownsperson())
                .limit(NAMES_SHOWN)
                .forEach(one -> {
                    String warning = names.unownedWarning(admin, one);
                    cards.add(new Card(
                            Suit.RED,
                            names.shown(admin, one),
                            "",
                            warning,
                            Mark.PLAIN,
                            "",
                            names.say(admin, Text.key("helixcore.creature.button_release", "Release")),
                            "unowned-release|" + one.id(),
                            true,
                            warning));
                });
        return cards;
    }

    private static List<Card> absentCards(
            PlayerId admin,
            net.ofatech.helixcore.application.summon.NameCommands names,
            SummonService summons,
            Function<UUID, String> players) {
        return names.absent().stream()
                .limit(NAMES_SHOWN)
                .map(one -> {
                    String warning = names.absentWarning(admin, one);
                    return new Card(
                            Suit.RED,
                            names.whose(admin, players.apply(one.owner()), one),
                            "",
                            warning,
                            Mark.PLAIN,
                            "",
                            names.say(admin, Text.key("helixcore.creature.button_release", "Release")),
                            "absent-release|" + one.id(),
                            true,
                            warning);
                })
                .toList();
    }

    private static List<Card> nameCards(
            PlayerId admin,
            net.ofatech.helixcore.application.summon.NameCommands names,
            SummonService summons,
            Function<UUID, String> players,
            String search) {
        String wanted = search.toLowerCase(java.util.Locale.ROOT);
        var found = summons.all().stream()
                // The ownerless have their own cards.
                .filter(one -> one.name() != null && one.owner() != null)
                .filter(one -> wanted.isEmpty()
                        || one.name().toLowerCase(java.util.Locale.ROOT).contains(wanted)
                        || players.apply(one.owner())
                                .toLowerCase(java.util.Locale.ROOT)
                                .contains(wanted))
                .sorted(java.util.Comparator.comparing(net.ofatech.helixcore.domain.model.individual.Individual::name))
                .toList();
        if (found.isEmpty() && wanted.isEmpty()) {
            return List.of();
        }
        List<Card> cards = new ArrayList<>();
        cards.add(Card.typed(
                Suit.VIOLET,
                names.say(admin, Text.key("helixcore.creature.search_title", "Named summons")),
                String.valueOf(found.size()),
                wanted.isEmpty()
                        ? ""
                        : names.say(
                                admin,
                                Text.key("helixcore.creature.search_for", "Matching {search}")
                                        .with("search", search)),
                Mark.PLAIN,
                names.say(admin, Text.key("helixcore.creature.button_search", "Search")),
                "named-search"));
        found.stream()
                .limit(NAMES_SHOWN)
                .map(one -> {
                    String ties = names.ties(admin, one);
                    String body =
                            names.whose(admin, players.apply(one.owner()), one) + (ties.isEmpty() ? "" : " " + ties);
                    return new Card(
                            Suit.VIOLET,
                            one.name(),
                            "",
                            body,
                            Mark.PLAIN,
                            "",
                            names.say(admin, Text.key("helixcore.creature.button_reset", "Reset name")),
                            "named-reset|" + one.id(),
                            true,
                            body);
                })
                .forEach(cards::add);
        if (found.size() > NAMES_SHOWN) {
            cards.add(Card.show(
                    Suit.VIOLET,
                    "",
                    "",
                    names.say(
                            admin,
                            Text.key("helixcore.creature.more", "{count} more are not shown. Search by player or name.")
                                    .with("count", found.size() - NAMES_SHOWN)),
                    Mark.PLAIN,
                    ""));
        }
        return cards;
    }

    private static final int NAMES_SHOWN = 20;

    private static HubSession.Slow slowly(
            PlayerId player, net.ofatech.helixcore.application.summon.NameCommands names, Supplier<String> work) {
        try {
            return new HubSession.Slow(
                    names.say(player, Text.key("helixcore.creature.meanwhile", "One moment.")), work);
        } catch (Throwable unsaid) {
            Droppable.drop(work);
            throw unsaid;
        }
    }

    private interface Presses {
        Optional<HubSession.Slow> of(PlayerId player, String action, String stakes, String text);
    }

    // A tab with more cards on top, whose presses run off the page's thread.
    private record Slowly(Tab tab, Function<PlayerId, List<Card>> more, Presses presses) implements Tab {

        @Override
        public String id() {
            return tab.id();
        }

        @Override
        public String name() {
            return tab.name();
        }

        @Override
        public String name(PlayerId player) {
            return tab.name(player);
        }

        @Override
        public Page page(PlayerId player) {
            Page page = tab.page(player);
            List<Card> cards = new ArrayList<>(more.apply(player));
            cards.addAll(page.cards());
            return new Page(page.title(), page.subtitle(), page.numeral(), page.numeralLabel(), page.bars(), cards);
        }

        @Override
        public String act(PlayerId player, String action) {
            return tab.act(player, action);
        }

        @Override
        public String confirmed(PlayerId player, String action, String stakes) {
            return tab.confirmed(player, action, stakes);
        }

        @Override
        public Optional<HubSession.Slow> slow(PlayerId player, String action, String stakes, String text) {
            Optional<HubSession.Slow> mine = presses.of(player, action, stakes, text);
            return mine.isPresent() ? mine : tab.slow(player, action, stakes, text);
        }
    }

    /** Every tribe camp, on top of the admins' tab: stop, start, remove, and set a member's rank. */
    public static Tab camps(
            Tab admin,
            net.ofatech.helixcore.application.tribe.CampCommands camps,
            java.util.function.Predicate<PlayerId> allowed) {
        return new Slowly(
                admin,
                player -> allowed.test(player) ? campCards(player, camps) : List.of(),
                (player, action, stakes, text) -> {
                    String[] asked = action.split("\\|", 3);
                    if (!asked[0].startsWith("camp-") || !allowed.test(player)) {
                        return Optional.empty();
                    }
                    UUID camp = UUID.fromString(asked[1]);
                    Supplier<String> work = switch (asked[0]) {
                        case "camp-stop" -> () -> camps.stop(player, camp);
                        case "camp-start" -> () -> camps.start(player, camp);
                        case "camp-remove" -> () -> camps.remove(player, camp);
                        default -> () -> camps.rank(player, camp, UUID.fromString(asked[2]), text.strip());
                    };
                    return Optional.of(new HubSession.Slow(
                            say(player, Text.key("helixcore.hub.one_moment", "One moment.")), work));
                });
    }

    private static List<Card> campCards(PlayerId player, net.ofatech.helixcore.application.tribe.CampCommands camps) {
        var nothing = camps.nothing(player);
        if (nothing.isPresent()) {
            return List.of(Card.show(
                    Suit.GREEN,
                    say(player, Text.key("helixcore.hub.camps", "Camps")),
                    "",
                    nothing.get(),
                    Mark.PLAIN,
                    ""));
        }
        List<Card> cards = new ArrayList<>();
        for (var row : camps.rows(player)) {
            String title = say(
                    player,
                    Text.key("helixcore.hub.camp_at", "Camp at {x}, {y}, {z}")
                            .with("x", row.x(), "y", row.y(), "z", row.z()));
            boolean stopped = row.state() == net.ofatech.helixcore.domain.model.tribe.Camp.State.STOPPED;
            if (row.village()
                    || !stopped && row.state() != net.ofatech.helixcore.domain.model.tribe.Camp.State.RUNNING) {
                cards.add(Card.show(Suit.GREEN, title, "", row.line(), Mark.PLAIN, ""));
                continue;
            }
            cards.add(Card.press(
                    Suit.GREEN,
                    title,
                    "",
                    row.line(),
                    stopped ? Mark.LOCKED : Mark.LIVE,
                    say(
                            player,
                            stopped
                                    ? Text.key("helixcore.hub.camp_start", "Start")
                                    : Text.key("helixcore.hub.camp_stop", "Stop")),
                    (stopped ? "camp-start|" : "camp-stop|") + row.camp()));
            for (int i = 0; i < row.members().size(); i++) {
                var member = row.members().get(i);
                cards.add(Card.typed(
                        Suit.GREEN,
                        say(
                                player,
                                Text.key("helixcore.hub.camp_member", "Member {number}: {rank}")
                                        .with("number", i + 1, "rank", member.rank())),
                        "",
                        title,
                        Mark.PLAIN,
                        say(player, Text.key("helixcore.hub.camp_rank", "Set rank")),
                        "camp-rank|" + row.camp() + "|" + member.id()));
            }
            cards.add(adminCard(
                    say(
                            player,
                            Text.key("helixcore.hub.camp_remove", "Remove camp at {x}, {y}, {z}")
                                    .with("x", row.x(), "y", row.y(), "z", row.z())),
                    "",
                    row.removal(),
                    say(player, Text.key("helixcore.hub.camp_remove_button", "Remove")),
                    "camp-remove|" + row.camp()));
        }
        return cards;
    }

    /** The summons the player owns, to call, name or send away. */
    public static Tab summons(
            SummonService summons, net.ofatech.helixcore.application.summon.NameCommands names, GearCommands gear) {
        Tab kinds = new Simple(
                "summons",
                Text.key("helixcore.hub.tab_summons", "Summons"),
                player -> {
                    Map<String, Integer> owned = summons.owned(player);
                    List<Card> cards = new ArrayList<>();
                    int total = 0;
                    for (Summon summon : summons.registered()) {
                        int count = owned.getOrDefault(summon.id(), 0);
                        if (count > 0) {
                            total += count;
                            cards.add(Card.press(
                                    Suit.VIOLET,
                                    summon.name(),
                                    "x" + count,
                                    label(summon.role()),
                                    Mark.LIVE,
                                    say(player, Text.key("helixcore.hub.call", "Call")),
                                    "summon|" + summon.id()));
                        }
                    }
                    if (total > 0) {
                        cards.add(Card.press(
                                Suit.VIOLET,
                                say(player, Text.key("helixcore.hub.send_away_all", "Send them away")),
                                "",
                                "",
                                Mark.PLAIN,
                                say(player, Text.key("helixcore.hub.dismiss", "Dismiss")),
                                "summon-none"));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.summons", "Summons")),
                            total == 0 ? say(player, Text.key("helixcore.hub.no_summons", "You own no summons.")) : "",
                            String.valueOf(total),
                            say(player, Text.key("helixcore.hub.owned", "Owned")),
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    if (action.equals("summon-none")) {
                        summons.dismiss(player);
                        return say(player, Text.key("helixcore.hub.summons_gone", "Your summons are gone."));
                    }
                    return said(
                            player,
                            summons.call(player, action.split("\\|", 2)[1]),
                            summon -> say(
                                    player,
                                    Text.key("helixcore.hub.summon_here", "{name} is at your side.")
                                            .with("name", summon.name())));
                });
        return new Slowly(kinds, player -> ownCards(player, names, summons, gear), (player, action, stakes, text) -> {
            String[] asked = action.split("\\|", 2);
            Supplier<String> work = switch (asked[0]) {
                // Calling or dismissing a kind reaches its named ones too.
                case "summon", "summon-none" -> () -> kinds.act(player, action);
                case "named-name" -> () -> names.name(player, asked[1], text);
                case "named-rename" -> () -> names.rename(player, asked[1], text);
                case "named-call" -> () -> names.call(player, asked[1]);
                case "named-away" -> () -> names.away(player, asked[1]);
                case "named-away-lost" -> () -> names.awayShown(player, asked[1], stakes);
                case "named-call-lost" -> () -> names.callShown(player, asked[1], stakes);
                case "named-release" -> () -> names.releaseShown(player, asked[1], stakes);
                case "named-revive" -> () -> names.reviveShown(player, asked[1], stakes);
                case "gear-give" -> () -> gear.giveById(player, idOf(asked[1]));
                case "gear-take" -> takeShown(player, asked[1], gear, names);
                case "gear-collect" -> () -> gear.collect(player, asked[1]);
                default -> null;
            };
            return Optional.ofNullable(work).map(found -> slowly(player, names, names.once(player, found)));
        });
    }

    // Each named summon to call or send away, rename and release, and one card to name an unnamed one of each kind.
    private static List<Card> ownCards(
            PlayerId player,
            net.ofatech.helixcore.application.summon.NameCommands names,
            SummonService summons,
            GearCommands gear) {
        List<Card> cards = new ArrayList<>(unsavedCreatures(player, names, summons));
        List<net.ofatech.helixcore.domain.model.individual.Individual> mine = summons.of(player);
        mine.forEach(one -> creatureCards(player, names, summons, gear, one, cards));
        cards.addAll(waitingCards(player, names, gear));
        Map<String, Integer> owned = summons.owned(player);
        summons.registered().stream()
                .filter(summon -> owned.getOrDefault(summon.id(), 0)
                        > mine.stream()
                                .filter(one -> summon.id().equals(one.summonId()))
                                .count())
                .forEach(summon -> cards.add(Card.typed(
                        Suit.GOLD,
                        summon.name(),
                        "",
                        "",
                        Mark.PLAIN,
                        names.say(player, Text.key("helixcore.creature.button_name", "Name")),
                        "named-name|" + summon.id())));
        return cards;
    }

    private static List<Card> unsavedCreatures(
            PlayerId player, net.ofatech.helixcore.application.summon.NameCommands names, SummonService summons) {
        return summons.saved()
                ? List.of()
                : List.of(Card.show(
                        Suit.RED,
                        names.say(player, Text.key("helixcore.hub.creatures_unsaved", "Creatures are not being saved")),
                        "",
                        names.say(player, Text.key("helixcore.hub.tell_admin", "Tell an admin.")),
                        Mark.LOCKED,
                        ""));
    }

    // One card per ended creature whose waiting gear this player may collect, with a Collect button by id.
    private static List<Card> waitingCards(PlayerId player, NameCommands names, GearCommands gear) {
        List<Card> cards = new ArrayList<>();
        for (GearCommands.Waiting waiting : gear.collectableCards(player)) {
            cards.add(Card.press(
                    Suit.VIOLET,
                    waiting.name(),
                    "",
                    names.say(player, Text.key("helixcore.hub.gear_collect_waiting", "Waiting gear to collect.")),
                    Mark.PLAIN,
                    names.say(player, Text.key("helixcore.hub.gear_collect", "Collect")),
                    "gear-collect|" + waiting.id()));
        }
        return cards;
    }

    // What can be done with one creature: call or send it away, rename and release.
    private static void creatureCards(
            PlayerId player,
            net.ofatech.helixcore.application.summon.NameCommands names,
            SummonService summons,
            GearCommands gear,
            net.ofatech.helixcore.domain.model.individual.Individual one,
            List<Card> cards) {
        boolean out = summons.isOut(one);
        String title = names.shown(player, one);
        String where = names.whereabouts(player, one);
        String ties = names.ties(player, one);
        if (!ties.isEmpty()) {
            cards.add(Card.show(Suit.VIOLET, title, "", ties, Mark.PLAIN, ""));
        }
        String lost = names.lossWarning(player, one);
        if (!lost.isEmpty()) {
            cards.add(new Card(
                    Suit.VIOLET,
                    title,
                    "",
                    (lost + " " + where).strip(),
                    out ? Mark.LIVE : Mark.PLAIN,
                    "",
                    names.say(
                            player,
                            out
                                    ? Text.key("helixcore.creature.button_away", "Send away")
                                    : Text.key("helixcore.creature.button_call", "Call")),
                    (out ? "named-away-lost|" : "named-call-lost|") + one.id(),
                    true,
                    lost));
        } else if (one.diedAt() == null) {
            cards.add(Card.press(
                    Suit.VIOLET,
                    title,
                    "",
                    (names.kind(player, one) + " " + where).strip(),
                    out ? Mark.LIVE : Mark.PLAIN,
                    names.say(
                            player,
                            out
                                    ? Text.key("helixcore.creature.button_away", "Send away")
                                    : Text.key("helixcore.creature.button_call", "Call")),
                    (out ? "named-away|" : "named-call|") + one.id()));
        } else if (names.revivable(one)) {
            String price = names.reviveLine(player, one);
            cards.add(new Card(
                    Suit.GOLD,
                    title,
                    "",
                    (where + " " + price).strip(),
                    Mark.PLAIN,
                    "",
                    names.say(player, Text.key("helixcore.creature.button_revive", "Revive")),
                    "named-revive|" + one.id(),
                    true,
                    price));
        } else {
            cards.add(Card.show(
                    Suit.VIOLET, title, "", (where + " " + names.reviveLine(player, one)).strip(), Mark.LOCKED, ""));
        }
        if (out && one.diedAt() == null) {
            var now = summons.stance(one.id());
            var next = net.ofatech.helixcore.application.summon.Stances.next(now, one.isAdopted());
            cards.add(Card.press(
                    Suit.VIOLET,
                    title,
                    "",
                    names.say(
                            player,
                            Text.key("helixcore.creature.order_now", "Order: {order}")
                                    .with("order", names.order(player, now))),
                    Mark.PLAIN,
                    names.say(
                            player,
                            Text.key("helixcore.creature.button_order", "Tell: {order}")
                                    .with("order", names.order(player, next))),
                    "named-order|" + one.id() + "|" + next.name()));
        }
        cards.add(Card.typed(
                Suit.VIOLET,
                title,
                "",
                "",
                Mark.PLAIN,
                names.say(player, Text.key("helixcore.creature.button_rename", "Rename")),
                "named-rename|" + one.id()));
        // Give and take gear: checked again on every click; identify the item, not just its position.
        Result<List<Stored>> kept = gear.gear(one.id());
        if (kept.isSuccess() && !kept.value().isEmpty()) {
            cards.add(Card.show(
                    Suit.VIOLET,
                    title,
                    "",
                    names.say(
                            player,
                            Text.key("helixcore.hub.gear_keeps", "Keeps: {items}.")
                                    .with("items", String.join(", ", itemIds(kept.value())))),
                    Mark.PLAIN,
                    ""));
            // Remember what was drawn for this player and creature, so a take-back button names the item, not its
            // position, and a redrawn page cannot make it act on a different item.
            gear.shownHub(player, one.id(), kept.value());
            int number = 1;
            for (Stored item : kept.value()) {
                cards.add(Card.press(
                        Suit.VIOLET,
                        title,
                        "",
                        names.say(
                                player,
                                Text.key("helixcore.hub.gear_take_tip", "Takes {item} back into your bag.")
                                        .with("item", item.itemId())),
                        Mark.PLAIN,
                        names.say(
                                player,
                                Text.key("helixcore.hub.gear_take", "Take {item} back")
                                        .with("item", item.itemId())),
                        "gear-take|" + one.id() + "|" + number++ + "|" + item.itemId()));
            }
        }
        if (gear.gearOn()) {
            cards.add(Card.press(
                    Suit.VIOLET,
                    title,
                    "",
                    names.say(player, Text.key("helixcore.hub.gear_give_tip", "Gives the item in your hand.")),
                    Mark.PLAIN,
                    names.say(player, Text.key("helixcore.hub.gear_give", "Give held item")),
                    "gear-give|" + one.id()));
        }
        var held = summons.heldByKind(one);
        if (held.isPresent()) {
            cards.add(
                    Card.show(Suit.RED, title, "", names.say(player, held.get().message()), Mark.LOCKED, ""));
            return;
        }
        String warning = names.warning(player, one);
        cards.add(new Card(
                Suit.RED,
                title,
                "",
                warning,
                Mark.PLAIN,
                "",
                names.say(player, Text.key("helixcore.creature.button_release", "Release")),
                "named-release|" + one.id(),
                true,
                warning));
    }

    private static List<String> itemIds(List<Stored> items) {
        List<String> ids = new ArrayList<>();
        int number = 1;
        for (Stored item : items) {
            ids.add(number++ + ". " + item.itemId());
        }
        return ids;
    }

    private static UUID idOf(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Supplier<String> takeShown(PlayerId player, String text, GearCommands gear, NameCommands names) {
        String[] parts = text.split("\\|", 3);
        if (parts.length != 3) {
            return () -> names.say(
                    player, Text.key("helixcore.refusal.gear_not_held", "The creature does not have that item."));
        }
        UUID creatureId = idOf(parts[0]);
        if (creatureId == null) {
            return () -> names.say(
                    player, Text.key("helixcore.refusal.gear_not_held", "The creature does not have that item."));
        }
        int number;
        try {
            number = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return () -> names.say(
                    player, Text.key("helixcore.refusal.gear_not_held", "The creature does not have that item."));
        }
        String itemId = parts[2];
        Stored item = gear.shownHubItem(player, creatureId, number);
        if (item == null || !item.itemId().equals(itemId)) {
            // The page was redrawn or the item changed since the button was drawn: refuse, never act on a different
            // item.
            return () -> names.say(
                    player, Text.key("helixcore.refusal.gear_not_held", "The creature does not have that item."));
        }
        return () -> gear.takeByItem(player, creatureId, item);
    }

    /**
     * The encounters that can be started and the ones that run, for admins.
     *
     * @param allowed who may use it; asked again on every click
     */
    public static Tab encounters(
            net.ofatech.helixcore.api.EncountersApi encounters,
            net.ofatech.helixcore.application.creature.EncounterCommands commands,
            java.util.function.Predicate<PlayerId> allowed) {
        return new Simple(
                "encounters",
                Text.key("helixcore.hub.tab_encounters", "Encounters"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    if (allowed.test(player)) {
                        for (var run : encounters.running()) {
                            cards.add(new Card(
                                    Suit.RED,
                                    run.encounter(),
                                    say(
                                            player,
                                            Text.key("helixcore.hub.fought", "{number} fought")
                                                    .with(
                                                            "number",
                                                            encounters
                                                                    .fighters(run.run())
                                                                    .size())),
                                    say(
                                            player,
                                            Text.key("helixcore.hub.in_place", "In {place}")
                                                    .with(
                                                            "place",
                                                            net.ofatech.helixcore.application.creature.EncounterCommands
                                                                    .place(player, run))),
                                    Mark.LIVE,
                                    say(player, Text.key("helixcore.hub.running", "Running")),
                                    say(player, Text.key("helixcore.hub.stop", "Stop")),
                                    "stop|" + run.run(),
                                    true));
                        }
                        for (String id : encounters.installed()) {
                            cards.add(Card.press(
                                    Suit.GOLD,
                                    id,
                                    "",
                                    say(player, Text.key("helixcore.hub.starts_here", "Starts where you stand")),
                                    Mark.PLAIN,
                                    say(player, Text.key("helixcore.hub.start_here", "Start here")),
                                    "start|" + id));
                        }
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.encounters", "Encounters")),
                            cards.isEmpty()
                                    ? say(
                                            player,
                                            Text.key("helixcore.hub.no_encounter", "There is no encounter to start."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    if (!allowed.test(player)) {
                        return say(player, Text.key("helixcore.hub.may_not", "You may not do that."));
                    }
                    if (action.startsWith("start|")) {
                        return commands.start(player, action.substring(6));
                    }
                    return encounters.running().stream()
                            .filter(run -> action.equals("stop|" + run.run()))
                            .findFirst()
                            .map(run -> commands.stop(player, run))
                            .orElse(say(player, Text.key("helixcore.hub.not_running", "That is no longer running.")));
                });
    }

    /** A player's own rivals, and whether any may hunt them. */
    public static Tab rivals(net.ofatech.helixcore.api.RivalsApi rivals) {
        return new Simple(
                "rivals",
                Text.key("helixcore.hub.tab_rivals", "Rivals"),
                player -> {
                    boolean refused = rivals.refused(player);
                    List<Card> cards = new ArrayList<>();
                    cards.add(new Card(
                            Suit.GOLD,
                            say(player, Text.key("helixcore.hub.rivals_may", "Rivals may hunt me")),
                            "",
                            say(
                                    player,
                                    Text.key(
                                            "helixcore.hub.rivals_off",
                                            "Off means no new rivals, and those you have wait.")),
                            refused ? Mark.PLAIN : Mark.LIVE,
                            refused
                                    ? say(player, Text.key("helixcore.hub.off", "Off"))
                                    : say(player, Text.key("helixcore.hub.on", "On")),
                            refused
                                    ? say(player, Text.key("helixcore.hub.switch_on", "Switch on"))
                                    : say(player, Text.key("helixcore.hub.switch_off", "Switch off")),
                            refused ? "allow" : "refuse",
                            false));
                    var theirs = rivals.of(player);
                    for (Rival rival : theirs) {
                        String scars = rival.scars().isEmpty()
                                ? ""
                                : " "
                                        + say(
                                                player,
                                                Text.key("helixcore.hub.scars", "Scars: {list}.")
                                                        .with("list", String.join(", ", rival.scars())));
                        cards.add(Card.show(
                                Suit.RED,
                                rivals.title(rival),
                                say(
                                        player,
                                        Text.key("helixcore.hub.level_short", "Lv {level}")
                                                .with("level", rival.level())),
                                say(
                                                player,
                                                Text.key(
                                                                "helixcore.hub.rival_record",
                                                                "{role}. Beat you again: {wins}. Escaped you: {escapes}.{scars}")
                                                        .with(
                                                                "role",
                                                                label(rival.role()),
                                                                "wins",
                                                                rival.wins(),
                                                                "escapes",
                                                                rival.escapes(),
                                                                "scars",
                                                                scars))
                                        + " "
                                        + say(
                                                player,
                                                rival.sent()
                                                        ? Text.key("helixcore.hub.why_sent", "It was set on you.")
                                                        : Text.key(
                                                                "helixcore.hub.why_killed",
                                                                "It killed you and remembers it.")),
                                rival.state() instanceof Rival.State.Away ? Mark.PLAIN : Mark.LIVE,
                                switch (rival.state()) {
                                    case Rival.State.Away away -> say(player, Text.key("helixcore.hub.away", "Away"));
                                    case Rival.State.Coming coming ->
                                        say(player, Text.key("helixcore.hub.coming", "On its way"));
                                    case Rival.State.Out out ->
                                        say(player, Text.key("helixcore.hub.hunting", "Hunting you now"));
                                    case Rival.State.Ended ended ->
                                        say(player, Text.key("helixcore.hub.ended", "Gone for good"));
                                }));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.rivals", "Rivals")),
                            theirs.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.nothing_hunts", "Nothing hunts you."))
                                    : say(
                                            player,
                                            Text.key("helixcore.hub.rivals_remember", "Creatures that hunt you.")),
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    boolean refuse = action.equals("refuse");
                    if (!refuse && !action.equals("allow")) {
                        return "";
                    }
                    rivals.refuse(player, refuse);
                    return refuse
                            ? say(
                                    player,
                                    Text.key(
                                            "helixcore.hub.refused_now",
                                            "No rival will hunt you. Those you have wait."))
                            : say(player, Text.key("helixcore.hub.allowed_now", "Rivals may hunt you again."));
                });
    }

    /**
     * Every rival there is, for admins.
     *
     * @param allowed who may use it; asked again on every click
     */
    public static Tab rivalAdmin(
            net.ofatech.helixcore.api.RivalsApi rivals,
            net.ofatech.helixcore.application.rival.RivalCommands commands,
            java.util.function.Predicate<PlayerId> allowed) {
        return new Simple(
                "rival-admin",
                Text.key("helixcore.hub.tab_all_rivals", "All rivals"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    Map<PlayerId, String> hunted = new java.util.LinkedHashMap<>();
                    for (Rival rival : allowed.test(player) ? rivals.all() : List.<Rival>of()) {
                        String name = rivals.title(rival);
                        String level = say(
                                player,
                                Text.key("helixcore.hub.level_short", "Lv {level}")
                                        .with("level", rival.level()));
                        String hunts = say(
                                player,
                                Text.key("helixcore.hub.hunts", "Hunts {name}").with("name", commands.player(rival)));
                        hunted.put(rival.player(), commands.player(rival));
                        cards.add(
                                rival.state() instanceof Rival.State.Away
                                        ? Card.press(
                                                Suit.GOLD,
                                                name,
                                                level,
                                                hunts,
                                                Mark.PLAIN,
                                                say(player, Text.key("helixcore.hub.send_now", "Send now")),
                                                "send|" + rival.id())
                                        : Card.show(
                                                Suit.GOLD,
                                                name,
                                                level,
                                                hunts,
                                                Mark.LIVE,
                                                say(
                                                        player,
                                                        Text.key("helixcore.hub.way_or_out", "On its way or out"))));
                        cards.add(new Card(
                                Suit.RED,
                                say(
                                        player,
                                        Text.key("helixcore.hub.end_named", "End {name}")
                                                .with("name", name)),
                                level,
                                say(
                                        player,
                                        Text.key(
                                                        "helixcore.hub.story_over",
                                                        "{hunts}. Its story is over and nobody is paid.")
                                                .with("hunts", hunts)),
                                Mark.PLAIN,
                                "",
                                say(player, Text.key("helixcore.hub.end", "End")),
                                "end|" + rival.id(),
                                true,
                                rival.player().value().toString()));
                    }
                    hunted.forEach((who, name) -> cards.add(new Card(
                            Suit.RED,
                            say(
                                    player,
                                    Text.key("helixcore.hub.forget_named", "Forget {name}")
                                            .with("name", name)),
                            "",
                            say(player, Text.key("helixcore.hub.ends_rivals", "Ends all their rivals.")),
                            Mark.PLAIN,
                            "",
                            say(player, Text.key("helixcore.hub.forget", "Forget")),
                            "forget|" + who.value(),
                            true,
                            cards.stream()
                                    .filter(card -> card.body()
                                            .startsWith(say(
                                                    player,
                                                    Text.key("helixcore.hub.hunts", "Hunts {name}")
                                                            .with("name", name))))
                                    .map(HubSession.Card::action)
                                    .collect(Collectors.joining(" ")))));
                    return new Page(
                            say(player, Text.key("helixcore.hub.all_rivals", "All rivals")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_rivals", "There are no rivals."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    if (!allowed.test(player)) {
                        return say(player, Text.key("helixcore.hub.may_not", "You may not do that."));
                    }
                    String[] asked = action.split("\\|", 2);
                    java.util.UUID id = java.util.UUID.fromString(asked[1]);
                    return switch (asked[0]) {
                        case "send" -> commands.send(player, id);
                        case "end" -> commands.end(player, id);
                        default -> commands.forget(player, PlayerId.of(id));
                    };
                });
    }

    /**
     * Every group, war, open contract and unfinished item move, for admins.
     *
     * @param names the name of a player, online or not
     * @param allowed who may use it; asked again on every click
     */
    public static Tab groupAdmin(
            GroupService groups,
            net.ofatech.helixcore.application.group.DiplomacyCommands diplomacy,
            ContractService contracts,
            net.ofatech.helixcore.application.contract.ContractAdmin admin,
            net.ofatech.helixcore.api.IndividualsApi creatures,
            FactionCommands factions,
            Function<UUID, String> names,
            java.util.function.Predicate<PlayerId> allowed) {
        return new Simple(
                "group-admin",
                Text.key("helixcore.hub.tab_all_groups", "All groups"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    if (!allowed.test(player)) {
                        return new Page(
                                say(player, Text.key("helixcore.hub.all_groups", "All groups")),
                                "",
                                "",
                                "",
                                List.of(),
                                cards);
                    }
                    String damaged = damagedSaves(player, groups.damaged(), admin.damaged(player), creatures.damaged());
                    if (!damaged.isEmpty()) {
                        cards.add(Card.show(
                                Suit.GOLD,
                                say(player, Text.key("helixcore.hub.damaged_entries", "Damaged entries")),
                                "",
                                damaged,
                                Mark.PLAIN,
                                ""));
                    }
                    // What needs an answer first.
                    for (UnfinishedMove one : contracts.unfinishedMoves()) {
                        String items = admin.items(player, one.move());
                        long number = one.move().number();
                        boolean unknown = one.seen() == ItemMove.Seen.UNKNOWN;
                        String body = admin.what(player, one) + (unknown ? " " + ContractAdmin.warning(player) : "");
                        if (unknown || one.seen() == ItemMove.Seen.MOVED) {
                            cards.add(adminCard(
                                    say(
                                            player,
                                            Text.key("helixcore.hub.moved_it", "It moved: {items}")
                                                    .with("items", items)),
                                    "",
                                    body,
                                    say(player, Text.key("helixcore.hub.settle", "Settle")),
                                    "moved|" + number,
                                    one.seen().name()));
                        }
                        if (unknown || one.seen() == ItemMove.Seen.NOT_MOVED) {
                            cards.add(adminCard(
                                    say(
                                            player,
                                            Text.key("helixcore.hub.did_not_move", "It did not move: {items}")
                                                    .with("items", items)),
                                    "",
                                    body,
                                    say(player, Text.key("helixcore.hub.settle", "Settle")),
                                    "not-moved|" + number,
                                    one.seen().name()));
                        }
                        if (one.seen() == ItemMove.Seen.RUNNING || one.seen() == ItemMove.Seen.UNSAVED) {
                            cards.add(Card.show(
                                    Suit.GOLD,
                                    items,
                                    "",
                                    body,
                                    Mark.LIVE,
                                    admin.stuck(one)
                                            ? say(player, Text.key("helixcore.hub.stuck", "Stuck"))
                                            : say(player, Text.key("helixcore.hub.coming", "On its way"))));
                        }
                    }
                    for (Relation war : groups.wars()) {
                        cards.add(adminCard(
                                diplomacy.sides(player, war),
                                say(player, Text.key("helixcore.hub.war", "War")),
                                say(
                                        player,
                                        Text.key(
                                                        "helixcore.hub.the_war",
                                                        "The war, {state}. Ending it makes them neutral.")
                                                .with("state", diplomacy.state(player, war))),
                                say(player, Text.key("helixcore.hub.end", "End")),
                                "war|" + war.id(),
                                diplomacy.sides(player, war)));
                    }
                    contracts.all().stream()
                            .filter(Contract::open)
                            .forEach(contract -> cards.add(adminCard(
                                    admin.kind(player, contract),
                                    say(player, Text.key("helixcore.hub.contract", "Contract")),
                                    admin.about(player, contract),
                                    say(player, Text.key("helixcore.hub.cancel", "Cancel")),
                                    "contract|" + contract.id(),
                                    ContractWords.stakes(contract))));
                    for (Faction faction : groups.factions().all()) {
                        cards.add(adminCard(
                                faction.name(),
                                say(player, Text.key("helixcore.hub.faction", "Faction")),
                                say(
                                        player,
                                        Text.key("helixcore.hub.faction_about", "It is {about}. Ending it: {ending}")
                                                .with(
                                                        "about",
                                                        factions.about(player, faction),
                                                        "ending",
                                                        factions.ending(player, faction))),
                                say(player, Text.key("helixcore.hub.end", "End")),
                                "faction|" + faction.id(),
                                factions.ending(player, faction)));
                    }
                    for (Group group : groups.all()) {
                        int size = group.members().size();
                        cards.add(Card.show(
                                Suit.GOLD,
                                group.name(),
                                "",
                                size == 1
                                        ? say(
                                                player,
                                                Text.key("helixcore.hub.led_by_one", "Led by {name}, 1 member.")
                                                        .with("name", names.apply(group.owner())))
                                        : say(
                                                player,
                                                Text.key("helixcore.hub.led_by", "Led by {name}, {number} members.")
                                                        .with("name", names.apply(group.owner()), "number", size)),
                                Mark.PLAIN,
                                ""));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.all_groups", "All groups")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_groups", "There are no groups."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    if (!allowed.test(player)) {
                        return say(player, Text.key("helixcore.hub.may_not", "You may not do that."));
                    }
                    String[] asked = action.split("\\|", 2);
                    return switch (asked[0]) {
                        case "moved" -> admin.settle(player, Long.parseLong(asked[1]), true);
                        case "not-moved" -> admin.settle(player, Long.parseLong(asked[1]), false);
                        case "war" ->
                            groups.wars().stream()
                                    .filter(war -> war.id().equals(asked[1]))
                                    .findFirst()
                                    .map(war -> diplomacy.endWar(player, war))
                                    .orElse(say(
                                            player, Text.key("helixcore.hub.war_over", "That war is over already.")));
                        case "contract" -> admin.cancel(player, asked[1]);
                        case "faction" ->
                            groups.factions().all().stream()
                                    .filter(faction -> faction.id().equals(asked[1]))
                                    .findFirst()
                                    .map(faction -> factions.end(player, faction))
                                    .orElse(say(
                                            player,
                                            Text.key("helixcore.hub.faction_over", "That faction has ended already.")));
                        default -> "";
                    };
                });
    }

    private static String damagedSaves(
            PlayerId player,
            net.ofatech.helixcore.api.GroupsApi.Damaged groups,
            String contracts,
            net.ofatech.helixcore.api.IndividualsApi.Damaged creatures) {
        List<String> lines = new ArrayList<>();
        if (!groups.setAside().isEmpty()) {
            lines.add(groups.setAside());
        }
        if (groups.groups() > 0) {
            lines.add(say(
                    player,
                    Text.key("helixcore.hub.unread_groups", "In groups.json, groups that could not be read: {number}.")
                            .with("number", groups.groups())));
        }
        if (groups.factions() > 0) {
            lines.add(say(
                    player,
                    Text.key("helixcore.hub.held_factions", "In groups.json, factions that are held back: {number}.")
                            .with("number", groups.factions())));
        }
        if (groups.waiting() > 0) {
            lines.add(say(
                    player,
                    Text.key(
                                    "helixcore.hub.unnamed_waits",
                                    "In groups.json, waits for a main group that name no player: {number}.")
                            .with("number", groups.waiting())));
        }
        if (groups.warsUnread()) {
            lines.add(say(
                    player,
                    Text.key(
                            "helixcore.hub.war_unread",
                            "A war in groups.json cannot be read, so no group can join a faction or declare war.")));
        }
        if (groups.endedGroupsWait()) {
            lines.add(say(
                    player,
                    Text.key(
                            "helixcore.hub.contracts_wait",
                            "Contracts of ended groups wait until groups.json is repaired.")));
        }
        if (!contracts.isEmpty()) {
            lines.add(contracts);
        }
        if (creatures.records() > 0) {
            lines.add(say(
                    player,
                    Text.key(
                                    "helixcore.hub.unread_creatures",
                                    "In the individuals folder, creature records that could not be read: {number}, of which without a readable owner: {unknown}. One whose kind cannot be read counts against every summon of its owner.")
                            .with("number", creatures.records(), "unknown", creatures.ownerUnknown())));
        }
        return String.join(" ", lines);
    }

    private static Card adminCard(String title, String corner, String body, String button, String action) {
        return adminCard(title, corner, body, button, action, "");
    }

    private static Card adminCard(
            String title, String corner, String body, String button, String action, String stakes) {
        return new Card(Suit.RED, title, corner, body, Mark.PLAIN, "", button, action, true, stakes);
    }

    /** The places a player has found, each to travel to, and the ones still to find. */
    public static Tab travel(net.ofatech.helixcore.application.progress.TravelService travel) {
        return new Simple(
                "travel",
                Text.key("helixcore.hub.tab_travel", "Travel"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    for (net.ofatech.helixcore.domain.model.world.Waypoint place : travel.registered()) {
                        String fee = place.fee()
                                .map(cost -> (long) cost.amount() + " " + cost.resource())
                                .orElse(say(player, Text.key("helixcore.hub.free", "Free")));
                        if (travel.found(player, place)) {
                            cards.add(Card.press(
                                    Suit.BLUE,
                                    place.name(),
                                    fee,
                                    "",
                                    Mark.PLAIN,
                                    say(player, Text.key("helixcore.hub.go", "Go")),
                                    "go|" + place.id()));
                        } else {
                            cards.add(Card.show(
                                    Suit.BLUE,
                                    place.name(),
                                    "",
                                    "",
                                    Mark.LOCKED,
                                    say(player, Text.key("helixcore.hub.not_found", "Not found yet"))));
                        }
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.travel", "Travel")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.nowhere", "There is nowhere to travel to."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    if (!action.startsWith("go|")) {
                        return "";
                    }
                    var went = travel.travel(player, action.substring(3));
                    return went.isSuccess()
                            ? say(
                                    player,
                                    Text.key("helixcore.hub.on_your_way", "On your way to {name}.")
                                            .with("name", went.value().name()))
                            : Refusals.said(player, went.error());
                });
    }

    /** The bonds a player has with others: who, what kind, how old, and a way to end each. */
    public static Tab bonds(net.ofatech.helixcore.application.group.BondService bonds, Function<UUID, String> names) {
        return new Simple(
                "bonds",
                Text.key("helixcore.hub.tab_bonds", "Bonds"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    for (net.ofatech.helixcore.domain.model.group.Bond bond : bonds.of(player)) {
                        UUID other = bond.first().equals(player.value()) ? bond.second() : bond.first();
                        var kind = bonds.kinds().stream()
                                .filter(known -> known.id().equals(bond.kind()))
                                .findFirst();
                        long days = bonds.age(player, PlayerId.of(other), bond.kind());
                        String stage = kind.map(known -> known.stages().stream()
                                        .filter(reached -> reached.after() <= days)
                                        .reduce((earlier, later) -> later)
                                        .map(reached -> reached.name())
                                        .orElse(""))
                                .orElse("");
                        cards.add(new Card(
                                Suit.BLUE,
                                names.apply(other),
                                say(
                                        player,
                                        Text.key("helixcore.hub.bond_line", "{kind}, {days} day(s)")
                                                .with(
                                                        "kind",
                                                        kind.map(known -> known.name())
                                                                .orElse(bond.kind()),
                                                        "days",
                                                        days)),
                                stage,
                                Mark.PLAIN,
                                "",
                                say(player, Text.key("helixcore.hub.end", "End")),
                                "end|" + other + "|" + bond.kind(),
                                true,
                                bond.kind()));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.bonds", "Bonds")),
                            cards.isEmpty()
                                    ? say(
                                            player,
                                            Text.key(
                                                    "helixcore.hub.no_bonds",
                                                    "You are bound to nobody. Offer a bond: Actions tab, Bond, Bond."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    String[] parts = action.split("\\|", 3);
                    if (parts.length != 3 || !parts[0].equals("end")) {
                        return "";
                    }
                    return bonds.end(player, PlayerId.of(UUID.fromString(parts[1])), parts[2])
                            ? say(player, Text.key("helixcore.hub.bond_ended", "The bond is ended."))
                            : say(player, Text.key("helixcore.hub.no_bond", "There is no such bond."));
                });
    }

    /** A player's card: the one looked at when the page opens, or one picked from those online. */
    public static Tab info(
            Supplier<List<String>> online,
            Function<PlayerId, Optional<String>> lookedAt,
            BiFunction<PlayerId, String, String> card) {
        AtomicReference<String> picked = new AtomicReference<>();
        return new Simple(
                "info",
                Text.key("helixcore.hub.tab_info", "Info card"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    Optional.ofNullable(picked.get())
                            .or(() -> lookedAt.apply(player))
                            .ifPresent(name -> cards.add(
                                    Card.show(Suit.GOLD, name, "", card.apply(player, name), Mark.PLAIN, "")));
                    for (String name : online.get()) {
                        cards.add(Card.press(
                                Suit.BLUE,
                                name,
                                "",
                                "",
                                Mark.PLAIN,
                                say(player, Text.key("helixcore.hub.look", "Look")),
                                "look|" + name));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.tab_info", "Info card")), "", "", "", List.of(), cards);
                },
                (player, action) -> {
                    if (action.startsWith("look|")) {
                        picked.set(action.substring(5));
                    }
                    return "";
                });
    }

    /** A spell of one's own: an element, a shape and a strength, picked from what the player has learnt. */
    public static Tab spell(net.ofatech.helixcore.api.SpellsApi spells) {
        AtomicReference<String> element = new AtomicReference<>("");
        AtomicReference<String> shape = new AtomicReference<>("");
        AtomicInteger strength = new AtomicInteger(1);
        return new Simple(
                "spell",
                Text.key("helixcore.hub.tab_spell", "Spell"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    for (var part : spells.elements(player)) {
                        cards.add(part(
                                player,
                                part.name(),
                                "element|" + part.id(),
                                part.id().equals(element.get())));
                    }
                    for (var part : spells.shapes(player)) {
                        cards.add(part(
                                player,
                                part.name(),
                                "shape|" + part.id(),
                                part.id().equals(shape.get())));
                    }
                    if (!cards.isEmpty()) {
                        String strengthLine = say(
                                player,
                                Text.key("helixcore.hub.spell_strength", "Strength {strength} of {most}")
                                        .with("strength", strength.get(), "most", spells.strongest(player)));
                        cards.add(press(player, strengthLine, Text.key("helixcore.hub.weaker", "Weaker"), "weaker"));
                        cards.add(press(
                                player, strengthLine, Text.key("helixcore.hub.stronger", "Stronger"), "stronger"));
                        cards.add(press(player, strengthLine, Text.key("helixcore.hub.compose", "Compose"), "compose"));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.tab_spell", "Spell")),
                            cards.isEmpty()
                                    ? say(
                                            player,
                                            Text.key(
                                                    "helixcore.command.no_spell_parts",
                                                    "You have learnt no spell parts."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    if (action.startsWith("element|")) {
                        element.set(action.substring(8));
                    } else if (action.startsWith("shape|")) {
                        shape.set(action.substring(6));
                    } else if (action.equals("stronger")) {
                        strength.set(Math.min(strength.get() + 1, spells.strongest(player)));
                    } else if (action.equals("weaker")) {
                        strength.set(Math.max(strength.get() - 1, 1));
                    } else if (action.equals("compose")) {
                        if (element.get().isEmpty() || shape.get().isEmpty()) {
                            return say(
                                    player,
                                    Text.key("helixcore.hub.spell_pick_first", "Choose an element and a shape first."));
                        }
                        return spells.compose(player, element.get(), shape.get(), strength.get());
                    }
                    return "";
                });
    }

    private static Card part(PlayerId player, String name, String action, boolean chosen) {
        return Card.press(
                Suit.VIOLET,
                name,
                "",
                "",
                chosen ? Mark.LIVE : Mark.PLAIN,
                say(player, Text.key("helixcore.screen.choose", "Choose")),
                action);
    }

    private static Card press(PlayerId player, String title, Text button, String action) {
        return Card.press(Suit.GOLD, title, "", "", Mark.PLAIN, say(player, button), action);
    }

    /** The training drills there are, each to play. */
    public static Tab training(net.ofatech.helixcore.application.progress.TrainingService training) {
        return new Simple(
                "training",
                Text.key("helixcore.hub.tab_training", "Training"),
                player -> {
                    List<Card> cards = new ArrayList<>();
                    for (net.ofatech.helixcore.domain.model.progress.Drill drill : training.drills()) {
                        boolean timing = drill.kind() == net.ofatech.helixcore.domain.model.progress.Drill.Kind.TIMING;
                        cards.add(Card.press(
                                Suit.GOLD,
                                drill.name(),
                                say(
                                        player,
                                        Text.key("helixcore.hub.rounds", "{number} rounds")
                                                .with("number", drill.rounds())),
                                timing
                                        ? say(
                                                player,
                                                Text.key(
                                                        "helixcore.hub.timing_drill",
                                                        "Strike when the marker is on the lit cell."))
                                        : say(
                                                player,
                                                Text.key(
                                                        "helixcore.hub.keys_drill",
                                                        "Press the keys in order before the time is up.")),
                                Mark.PLAIN,
                                say(player, Text.key("helixcore.hub.train", "Train")),
                                "open|drill|" + drill.id()));
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.training", "Training")),
                            cards.isEmpty()
                                    ? say(player, Text.key("helixcore.hub.no_drills", "No drills are registered."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> "");
    }

    /** The player's evolving weapons: their experience, the stage each is in, and unlocking the next one. */
    public static Tab weapons(WeaponService weapons, ProgressService progress) {
        return new Simple(
                "weapons",
                Text.key("helixcore.hub.tab_weapons", "Weapons"),
                player -> {
                    Weapon.State state = weapons.of(player);
                    List<Card> cards = new ArrayList<>();
                    for (Weapon weapon : weapons.registered()) {
                        int unlocked = state.unlocked(weapon.id());
                        boolean known = state.xp(weapon.id()) > 0 || unlocked > 0;
                        if (!known && !weapon.itemId().isEmpty()) {
                            // A weapon the player never wielded is none of their business.
                            continue;
                        }
                        String stage = weapon.stages()
                                .get(Math.min(unlocked, weapon.stages().size() - 1))
                                .name();
                        String body = say(
                                player,
                                Text.key("helixcore.hub.unlocked_up_to", "Unlocked up to {stage}; now in {now}")
                                        .with(
                                                "stage",
                                                stage,
                                                "now",
                                                weapon.stages()
                                                        .get(weapons.released(player, weapon.id()))
                                                        .name()));
                        String corner = Refusals.said(
                                player, Text.key("helixcore.tabs.xp", "{xp} xp").with("xp", state.xp(weapon.id())));
                        if (unlocked + 1 >= weapon.stages().size()) {
                            cards.add(Card.show(
                                    Suit.RED,
                                    weapon.name(),
                                    corner,
                                    body,
                                    Mark.DONE,
                                    say(player, Text.key("helixcore.hub.complete", "Complete"))));
                        } else {
                            Optional<String> blocked = weapon.unready(state, progress.facts(player))
                                    .map(why -> say(player, why));
                            if (blocked.isPresent()) {
                                cards.add(Card.show(Suit.RED, weapon.name(), corner, body, Mark.LOCKED, blocked.get()));
                            } else {
                                cards.add(Card.press(
                                        Suit.RED,
                                        weapon.name(),
                                        corner,
                                        body,
                                        Mark.LIVE,
                                        say(player, Text.key("helixcore.hub.evolve", "Evolve")),
                                        "weapon-evolve|" + weapon.id()));
                            }
                        }
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.weapons", "Weapons")),
                            cards.isEmpty()
                                    ? say(
                                            player,
                                            Text.key(
                                                    "helixcore.hub.no_weapons",
                                                    "You have wielded no weapon that grows."))
                                    : "",
                            "",
                            "",
                            List.of(),
                            cards);
                },
                (player, action) -> said(
                        player,
                        weapons.evolve(player, action.split("\\|", 2)[1]),
                        stage -> say(
                                player,
                                Text.key("helixcore.hub.weapon_unlocked", "Unlocked {name}.")
                                        .with("name", stage.name()))));
    }

    /** The constructs the player designed, to choose the one their construct power builds or to delete it. */
    public static Tab constructs(ConstructService designs) {
        return new Simple(
                "constructs",
                Text.key("helixcore.hub.tab_constructs", "Constructs"),
                player -> {
                    Blueprint.State state = designs.of(player);
                    List<Card> cards = new ArrayList<>();
                    for (Blueprint blueprint : state.saved()) {
                        String blocks = say(
                                player,
                                Text.key("helixcore.hub.blocks", "{number} blocks")
                                        .with("number", blueprint.cells().size()));
                        if (blueprint.name().equalsIgnoreCase(state.chosen())) {
                            // The chosen one can be deleted; any other is chosen first, so one button is enough.
                            cards.add(new Card(
                                    Suit.GREEN,
                                    blueprint.name(),
                                    blocks,
                                    say(
                                            player,
                                            Text.key(
                                                    "helixcore.hub.builds_this",
                                                    "Your construct power builds this one.")),
                                    Mark.DONE,
                                    "",
                                    say(player, Text.key("helixcore.hub.delete", "Delete")),
                                    "construct-delete|" + blueprint.name(),
                                    true,
                                    blueprint.cells().toString()));
                        } else {
                            cards.add(Card.press(
                                    Suit.GREEN,
                                    blueprint.name(),
                                    blocks,
                                    "",
                                    Mark.PLAIN,
                                    say(player, Text.key("helixcore.hub.choose", "Choose")),
                                    "construct-choose|" + blueprint.name()));
                        }
                    }
                    return new Page(
                            say(player, Text.key("helixcore.hub.constructs", "Constructs")),
                            say(
                                    player,
                                    Text.key(
                                            "helixcore.hub.construct_hint",
                                            "Build a shape, stand two blocks from it, and save it: Actions tab, Construct, Construct save.")),
                            String.valueOf(state.saved().size()),
                            say(
                                    player,
                                    Text.key("helixcore.hub.of_saved", "Of {number} saved")
                                            .with("number", Blueprint.MOST_SAVED)),
                            List.of(),
                            cards);
                },
                (player, action) -> {
                    String[] parts = action.split("\\|", 2);
                    return parts[0].equals("construct-delete")
                            ? said(
                                    player,
                                    designs.delete(player, parts[1]),
                                    gone -> say(
                                            player,
                                            Text.key("helixcore.hub.deleted", "Deleted {name}.")
                                                    .with("name", gone.name())))
                            : said(
                                    player,
                                    designs.choose(player, parts[1]),
                                    now -> say(
                                            player,
                                            Text.key("helixcore.hub.now_construct", "Your construct is now {name}.")
                                                    .with("name", now.name())));
                });
    }

    // A group's refusal, in the player's language.
    private static <T> String told(
            FactionCommands factions, PlayerId player, Result<T> result, Function<T, String> success) {
        return result.isSuccess() ? success.apply(result.value()) : factions.refused(player, result.error());
    }

    private static <T> String said(PlayerId player, Result<T> result, Function<T, String> success) {
        return result.isSuccess() ? success.apply(result.value()) : Refusals.said(player, result.error());
    }

    // "demo:lycanthropy" and "night-vision" read better as "Lycanthropy" and "Night vision".
    public static String label(String id) {
        String plain = id.substring(id.lastIndexOf(':') + 1).replace('-', ' ').replace('_', ' ');
        return plain.isEmpty() ? id : Character.toUpperCase(plain.charAt(0)) + plain.substring(1);
    }
}
