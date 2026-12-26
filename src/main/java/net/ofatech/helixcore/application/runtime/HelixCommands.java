package net.ofatech.helixcore.application.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.genetics.GeneticsService;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;

/** Every {@code /hx-...} command: what it is called, who may run it and what it answers. */
public final class HelixCommands {

    /** The permission node of the commands that change a character. */
    public static final String ADMIN = "ofatech.helixcore.admin";

    /** Receives each command; the platform turns it into a real chat command. */
    @FunctionalInterface
    public interface Registrar {

        /**
         * @param name the command, without {@code /}
         * @param description shown in the command list
         * @param permission the node needed to run it, or {@code null} for everyone
         * @param arguments the required text arguments, in order
         * @param handler answers the player who ran it, given the argument values
         */
        void add(
                String name,
                String description,
                String permission,
                List<String> arguments,
                BiFunction<PlayerId, List<String>, String> handler);
    }

    private final AbilityService abilities;
    private final PowerService powers;
    private final EnergyService energies;
    private final GeneticsService genetics;
    private final ProgressService progress;
    private final Function<String, Optional<PlayerId>> online;

    public HelixCommands(
            AbilityService abilities,
            PowerService powers,
            EnergyService energies,
            GeneticsService genetics,
            ProgressService progress,
            Function<String, Optional<PlayerId>> online) {
        this.online = online;
        this.abilities = abilities;
        this.powers = powers;
        this.energies = energies;
        this.genetics = genetics;
        this.progress = progress;
    }

    /** The ids the command screen offers for an ability; grant and revoke keep the full list. */
    public static List<String> abilityPicks(AbilitiesApi abilities, PlayerId player, String command) {
        boolean all = command.equals("hx-grant") || command.equals("hx-revoke");
        return (all ? abilities.registered() : abilities.listed(player))
                .stream().map(Ability::id).toList();
    }

    public void register(Registrar commands) {
        commands.add("hx-abilities", "Lists abilities, yours and your slots", null, List.of(), (player, args) -> {
            PlayerAbilities mine = abilities.of(player);
            return Refusals.said(
                    player,
                    Text.key("helixcore.command.abilities", "Abilities: {all} | yours: {yours} | slots: {slots}")
                            .with(
                                    "all",
                                    abilities.listed(player).stream()
                                            .map(Ability::id)
                                            .toList(),
                                    "yours",
                                    mine.granted().stream().sorted().toList(),
                                    "slots",
                                    mine.slots()));
        });
        commands.add("hx-slot", "Puts one of your abilities in a slot", null, List.of("slot", "ability"), (p, args) -> {
            int slot;
            try {
                slot = Integer.parseInt(args.get(0));
            } catch (NumberFormatException e) {
                return Refusals.said(
                        p,
                        Text.key("helixcore.command.slot_number", "The slot must be a number from 1 to {most}.")
                                .with("most", AbilitiesApi.SLOTS));
            }
            return answer(
                    p,
                    abilities.setSlot(p, slot, args.get(1)),
                    Refusals.said(
                            p,
                            Text.key("helixcore.command.slot_holds", "Slot {slot} now holds {ability}")
                                    .with("slot", slot, "ability", args.get(1))));
        });
        commands.add(
                "hx-mode",
                "Switches one of your abilities to its next mode",
                null,
                List.of("ability"),
                (player, args) -> {
                    var mode = abilities.nextMode(player, args.get(0));
                    return mode.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.mode", "{ability} is now in the mode {mode}")
                                            .with("ability", args.get(0), "mode", mode.value()))
                            : Refusals.said(player, mode.error());
                });
        commands.add(
                "hx-grant",
                "Gives you an ability",
                ADMIN,
                List.of("ability"),
                (player, args) -> answer(
                        player,
                        abilities.grant(player, args.get(0)),
                        Refusals.said(
                                player,
                                Text.key("helixcore.command.granted", "You now have {ability}")
                                        .with("ability", args.get(0)))));
        commands.add("hx-revoke", "Takes an ability you were granted", ADMIN, List.of("ability"), (player, args) -> {
            abilities.revoke(player, args.get(0));
            return Refusals.said(
                    player,
                    Text.key("helixcore.command.revoked", "The grant of {ability} is gone")
                            .with("ability", args.get(0)));
        });
        commands.add(
                "hx-use",
                "Uses one of your abilities",
                ADMIN,
                List.of("ability"),
                (player, args) -> answer(
                        player,
                        abilities.use(player, args.get(0)),
                        Refusals.said(
                                player,
                                Text.key("helixcore.command.used", "Used {ability}")
                                        .with("ability", args.get(0)))));

        commands.add("hx-status", "Shows your species, traits and energies", null, List.of(), (player, args) -> {
            List<String> energy = new ArrayList<>();
            energies.registered().forEach(resource -> {
                if (powers.energies(player).contains(resource.id())) {
                    energy.add(resource.name() + " " + (int) energies.available(player, resource.id()) + "/"
                            + (int) resource.max());
                }
            });
            return Refusals.said(
                    player,
                    Text.key(
                                    "helixcore.command.status",
                                    "Species: {species} | traits: {traits} | energies: {energies} | looks: {looks}")
                            .with(
                                    "species",
                                    genetics.species(player)
                                            .map(Species::name)
                                            .orElseGet(() ->
                                                    Refusals.said(player, Text.key("helixcore.command.none", "none"))),
                                    "traits",
                                    powers.traits(player),
                                    "energies",
                                    energy,
                                    "looks",
                                    powers.looks(player)));
        });

        commands.add(
                "hx-races",
                "Lists the races",
                null,
                List.of(),
                (player, args) -> Refusals.said(
                        player,
                        Text.key("helixcore.command.races", "Races: {list}")
                                .with(
                                        "list",
                                        genetics.races().stream()
                                                .map(Race::id)
                                                .sorted()
                                                .toList())));
        commands.add(
                "hx-race",
                "Starts your character over as a race",
                ADMIN,
                List.of("race"),
                (player, args) -> answer(
                        player,
                        genetics.assign(player, args.get(0), Map.of()),
                        Refusals.said(
                                player,
                                Text.key("helixcore.command.race_now", "You are now of the race {race}")
                                        .with("race", args.get(0)))));
        commands.add("hx-genome", "Shows the genes you know you carry", null, List.of(), (player, args) -> {
            GeneticState state = genetics.of(player);
            List<String> lines = new ArrayList<>();
            for (String gene : genetics.visibleGenes(player)) {
                var pair = state.genome().pairs().get(gene);
                lines.add(gene + " " + pair.first() + "/" + pair.second() + " "
                        + genetics.expression(player, gene).map(Enum::name).orElse("UNKNOWN"));
            }
            return lines.isEmpty()
                    ? Refusals.said(player, Text.key("helixcore.command.no_genes", "You know of no genes."))
                    : String.join(" | ", lines);
        });
        commands.add(
                "hx-gene-express",
                "Switches one of your genes: active, dormant or suppressed",
                ADMIN,
                List.of("gene", "state"),
                (player, args) -> {
                    Expression state;
                    try {
                        state = Expression.valueOf(args.get(1).toUpperCase(java.util.Locale.ROOT));
                    } catch (IllegalArgumentException e) {
                        return Refusals.said(
                                player,
                                Text.key(
                                        "helixcore.command.gene_states",
                                        "The state must be active, dormant or suppressed."));
                    }
                    return answer(
                            player,
                            genetics.express(player, args.get(0), state),
                            Refusals.said(
                                    player,
                                    Text.key("helixcore.command.gene_state", "{gene} is now {state}")
                                            .with("gene", args.get(0), "state", state)));
                });
        commands.add("hx-gene-reveal", "Reveals a dormant gene you carry", ADMIN, List.of("gene"), (player, args) -> {
            genetics.reveal(player, args.get(0));
            return genetics.visibleGenes(player).contains(args.get(0))
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.command.gene_known", "You now know of {gene}")
                                    .with("gene", args.get(0)))
                    : Refusals.said(
                            player,
                            Text.key("helixcore.command.not_carried", "You do not carry {gene}")
                                    .with("gene", args.get(0)));
        });
        commands.add(
                "hx-gene-mutate",
                "Rewrites one of your genes",
                ADMIN,
                List.of("gene", "first", "second"),
                (player, args) -> answer(
                        player,
                        genetics.mutate(player, args.get(0), args.get(1), args.get(2)),
                        Refusals.said(
                                player,
                                Text.key("helixcore.command.gene_rewritten", "{gene} is now {first}/{second}")
                                        .with("gene", args.get(0), "first", args.get(1), "second", args.get(2)))));

        commands.add(
                "hx-transmit",
                "Passes one of your genes to another player, as a bite does",
                ADMIN,
                List.of("player", "gene"),
                (player, args) -> online.apply(args.get(0))
                        .map(receiver -> {
                            if (!genetics.of(player).genome().pairs().containsKey(args.get(1))) {
                                return Refusals.said(
                                        player,
                                        Text.key("helixcore.command.not_carried", "You do not carry {gene}")
                                                .with("gene", args.get(1)));
                            }
                            genetics.transmit(player, receiver, List.of(args.get(1)));
                            return Refusals.said(
                                    player,
                                    Text.key("helixcore.command.passed_on", "{name} now carries {gene} from you")
                                            .with("name", args.get(0), "gene", args.get(1)));
                        })
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        commands.add(
                "hx-heir",
                "Gives you the DNA of a child of two players",
                ADMIN,
                List.of("mother", "father"),
                (player, args) -> {
                    Optional<PlayerId> mother = online.apply(args.get(0));
                    Optional<PlayerId> father = online.apply(args.get(1));
                    if (mother.isEmpty() || father.isEmpty()) {
                        return Refusals.said(
                                player, Text.key("helixcore.command.parents_online", "Both parents must be online."));
                    }
                    genetics.adopt(player, genetics.heir(mother.get(), father.get()));
                    return Refusals.said(
                            player,
                            Text.key(
                                            "helixcore.command.heir",
                                            "You now carry the DNA of a child of {mother} and {father}")
                                    .with("mother", args.get(0), "father", args.get(1)));
                });

        commands.add("hx-skills", "Shows your skill points and trees", null, List.of(), (player, args) -> {
            SkillTree.State state = progress.skills(player);
            List<String> lines = new ArrayList<>();
            for (SkillTree tree : progress.trees()) {
                List<String> nodes = new ArrayList<>();
                for (SkillTree.Node node : tree.nodes()) {
                    boolean bought = state.bought().contains(SkillTree.key(tree.id(), node.id()));
                    nodes.add(node.id()
                            + (bought
                                    ? " (" + Refusals.said(player, Text.key("helixcore.command.bought_mark", "bought"))
                                            + ")"
                                    : " (" + node.cost() + ")"));
                }
                lines.add(tree.id() + ": " + nodes);
            }
            return Refusals.said(
                    player,
                    Text.key("helixcore.command.skill_points", "Skill points: {points} | {trees}")
                            .with("points", state.points(), "trees", String.join(" | ", lines)));
        });
        commands.add(
                "hx-buy",
                "Buys a node of a skill tree",
                null,
                List.of("tree", "node"),
                (player, args) -> answer(
                        player,
                        progress.buy(player, args.get(0), args.get(1)),
                        Refusals.said(
                                player,
                                Text.key("helixcore.command.bought", "Bought {node}")
                                        .with("node", args.get(1)))));
        commands.add(
                "hx-trait",
                "Gives you a trait bonus until you leave; 0 takes it away",
                ADMIN,
                List.of("trait", "value"),
                (player, args) -> {
                    double value;
                    try {
                        value = Double.parseDouble(args.get(1));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player, Text.key("helixcore.command.value_number", "The value must be a number."));
                    }
                    powers.set(
                            player,
                            "helixcore:admin:" + args.get(0),
                            value == 0
                                    ? List.of()
                                    : List.of(new net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus(
                                            args.get(0), value)));
                    return Refusals.said(
                            player,
                            Text.key("helixcore.command.trait_now", "{trait} is now {value}")
                                    .with("trait", args.get(0), "value", powers.trait(player, args.get(0))));
                });
        commands.add("hx-points", "Gives you skill points", ADMIN, List.of("points"), (player, args) -> {
            try {
                progress.addSkillPoints(player, Integer.parseInt(args.get(0)));
            } catch (NumberFormatException e) {
                return Refusals.said(
                        player, Text.key("helixcore.command.points_number", "The points must be a whole number."));
            }
            return Refusals.said(
                    player,
                    Text.key("helixcore.command.you_have_points", "You have {points} skill points")
                            .with("points", progress.skills(player).points()));
        });

        commands.add("hx-quests", "Shows the quests and your progress", null, List.of(), (player, args) -> {
            Quest.State state = progress.quests(player);
            List<String> lines = new ArrayList<>();
            for (Quest quest : progress.registeredQuests()) {
                String status;
                if (state.claimed().contains(quest.id())) {
                    status = Refusals.said(player, Text.key("helixcore.command.quest_claimed", "claimed"));
                } else if (!state.progress().containsKey(quest.id())) {
                    status = Refusals.said(player, Text.key("helixcore.command.quest_new", "not started"));
                } else {
                    Map<String, Integer> counts = state.progress().get(quest.id());
                    List<String> tasks = new ArrayList<>();
                    quest.tasks()
                            .forEach(task -> tasks.add(
                                    task.signal() + " " + counts.getOrDefault(task.signal(), 0) + "/" + task.target()));
                    status = (quest.done(state)
                                    ? Refusals.said(player, Text.key("helixcore.command.quest_done", "done, claim it:"))
                                            + " "
                                    : "")
                            + tasks;
                }
                lines.add(quest.id() + ": " + status);
            }
            return lines.isEmpty()
                    ? Refusals.said(player, Text.key("helixcore.command.no_quests", "There are no quests."))
                    : String.join(" | ", lines);
        });
        commands.add(
                "hx-quest-start",
                "Starts a quest",
                null,
                List.of("quest"),
                (player, args) -> answer(
                        player,
                        progress.start(player, args.get(0)),
                        Refusals.said(
                                player,
                                Text.key("helixcore.command.quest_started", "Started {quest}")
                                        .with("quest", args.get(0)))));
        commands.add(
                "hx-quest-claim",
                "Claims a finished quest",
                null,
                List.of("quest"),
                (player, args) -> answer(
                        player,
                        progress.claim(player, args.get(0)),
                        Refusals.said(
                                player,
                                Text.key("helixcore.command.quest_taken", "Claimed {quest}")
                                        .with("quest", args.get(0)))));
    }

    private static String answer(PlayerId player, Result<?> result, String success) {
        return result.isSuccess() ? success : Refusals.said(player, result.error());
    }
}
