package net.ofatech.helixcore.application.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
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

    public void register(Registrar commands) {
        commands.add("hx-abilities", "Lists abilities, yours and your slots", null, List.of(), (player, args) -> {
            PlayerAbilities mine = abilities.of(player);
            return "Abilities: "
                    + abilities.registered().stream().map(Ability::id).toList() + " | yours: "
                    + mine.granted().stream().sorted().toList() + " | slots: " + mine.slots();
        });
        commands.add("hx-slot", "Puts one of your abilities in a slot", null, List.of("slot", "ability"), (p, args) -> {
            int slot;
            try {
                slot = Integer.parseInt(args.get(0));
            } catch (NumberFormatException e) {
                return "The slot must be a number from 1 to " + AbilitiesApi.SLOTS + ".";
            }
            return answer(p, abilities.setSlot(p, slot, args.get(1)), "Slot " + slot + " now holds " + args.get(1));
        });
        commands.add(
                "hx-mode",
                "Switches one of your abilities to its next mode",
                null,
                List.of("ability"),
                (player, args) -> {
                    var mode = abilities.nextMode(player, args.get(0));
                    return mode.isSuccess()
                            ? args.get(0) + " is now in the mode " + mode.value()
                            : Refusals.said(player, mode.error());
                });
        commands.add(
                "hx-grant",
                "Gives you an ability",
                ADMIN,
                List.of("ability"),
                (player, args) -> answer(player, abilities.grant(player, args.get(0)), "You now have " + args.get(0)));
        commands.add("hx-revoke", "Takes an ability you were granted", ADMIN, List.of("ability"), (player, args) -> {
            abilities.revoke(player, args.get(0));
            return "The grant of " + args.get(0) + " is gone";
        });
        commands.add(
                "hx-use",
                "Uses one of your abilities",
                ADMIN,
                List.of("ability"),
                (player, args) -> answer(player, abilities.use(player, args.get(0)), "Used " + args.get(0)));

        commands.add("hx-status", "Shows your species, traits and energies", null, List.of(), (player, args) -> {
            List<String> energy = new ArrayList<>();
            energies.registered().forEach(resource -> {
                if (powers.energies(player).contains(resource.id())) {
                    energy.add(resource.name() + " " + (int) energies.available(player, resource.id()) + "/"
                            + (int) resource.max());
                }
            });
            return "Species: " + genetics.species(player).map(Species::name).orElse("none") + " | traits: "
                    + powers.traits(player) + " | energies: " + energy + " | looks: " + powers.looks(player);
        });

        commands.add(
                "hx-races",
                "Lists the races",
                null,
                List.of(),
                (player, args) -> "Races: "
                        + genetics.races().stream().map(Race::id).sorted().toList());
        commands.add(
                "hx-race",
                "Starts your character over as a race",
                ADMIN,
                List.of("race"),
                (player, args) -> answer(
                        player,
                        genetics.assign(player, args.get(0), Map.of()),
                        "You are now of the race " + args.get(0)));
        commands.add("hx-genome", "Shows the genes you know you carry", null, List.of(), (player, args) -> {
            GeneticState state = genetics.of(player);
            List<String> lines = new ArrayList<>();
            for (String gene : genetics.visibleGenes(player)) {
                var pair = state.genome().pairs().get(gene);
                lines.add(gene + " " + pair.first() + "/" + pair.second() + " "
                        + genetics.expression(player, gene).map(Enum::name).orElse("UNKNOWN"));
            }
            return lines.isEmpty() ? "You know of no genes." : String.join(" | ", lines);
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
                        return "The state must be active, dormant or suppressed.";
                    }
                    return answer(
                            player, genetics.express(player, args.get(0), state), args.get(0) + " is now " + state);
                });
        commands.add("hx-gene-reveal", "Reveals a dormant gene you carry", ADMIN, List.of("gene"), (player, args) -> {
            genetics.reveal(player, args.get(0));
            return genetics.visibleGenes(player).contains(args.get(0))
                    ? "You now know of " + args.get(0)
                    : "You do not carry " + args.get(0);
        });
        commands.add(
                "hx-gene-mutate",
                "Rewrites one of your genes",
                ADMIN,
                List.of("gene", "first", "second"),
                (player, args) -> answer(
                        player,
                        genetics.mutate(player, args.get(0), args.get(1), args.get(2)),
                        args.get(0) + " is now " + args.get(1) + "/" + args.get(2)));

        commands.add(
                "hx-transmit",
                "Passes one of your genes to another player, as a bite does",
                ADMIN,
                List.of("player", "gene"),
                (player, args) -> online.apply(args.get(0))
                        .map(receiver -> {
                            if (!genetics.of(player).genome().pairs().containsKey(args.get(1))) {
                                return "You do not carry " + args.get(1);
                            }
                            genetics.transmit(player, receiver, List.of(args.get(1)));
                            return args.get(0) + " now carries " + args.get(1) + " from you";
                        })
                        .orElse("There is no player " + args.get(0) + " online."));
        commands.add(
                "hx-heir",
                "Gives you the DNA of a child of two players",
                ADMIN,
                List.of("mother", "father"),
                (player, args) -> {
                    Optional<PlayerId> mother = online.apply(args.get(0));
                    Optional<PlayerId> father = online.apply(args.get(1));
                    if (mother.isEmpty() || father.isEmpty()) {
                        return "Both parents must be online.";
                    }
                    genetics.adopt(player, genetics.heir(mother.get(), father.get()));
                    return "You now carry the DNA of a child of " + args.get(0) + " and " + args.get(1);
                });

        commands.add("hx-skills", "Shows your skill points and trees", null, List.of(), (player, args) -> {
            SkillTree.State state = progress.skills(player);
            List<String> lines = new ArrayList<>();
            for (SkillTree tree : progress.trees()) {
                List<String> nodes = new ArrayList<>();
                for (SkillTree.Node node : tree.nodes()) {
                    boolean bought = state.bought().contains(SkillTree.key(tree.id(), node.id()));
                    nodes.add(node.id() + (bought ? " (bought)" : " (" + node.cost() + ")"));
                }
                lines.add(tree.id() + ": " + nodes);
            }
            return "Skill points: " + state.points() + " | " + String.join(" | ", lines);
        });
        commands.add(
                "hx-buy",
                "Buys a node of a skill tree",
                null,
                List.of("tree", "node"),
                (player, args) ->
                        answer(player, progress.buy(player, args.get(0), args.get(1)), "Bought " + args.get(1)));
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
                        return "The value must be a number.";
                    }
                    powers.set(
                            player,
                            "helixcore:admin:" + args.get(0),
                            value == 0
                                    ? List.of()
                                    : List.of(new net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus(
                                            args.get(0), value)));
                    return args.get(0) + " is now " + powers.trait(player, args.get(0));
                });
        commands.add("hx-points", "Gives you skill points", ADMIN, List.of("points"), (player, args) -> {
            try {
                progress.addSkillPoints(player, Integer.parseInt(args.get(0)));
            } catch (NumberFormatException e) {
                return "The points must be a whole number.";
            }
            return "You have " + progress.skills(player).points() + " skill points";
        });

        commands.add("hx-quests", "Shows the quests and your progress", null, List.of(), (player, args) -> {
            Quest.State state = progress.quests(player);
            List<String> lines = new ArrayList<>();
            for (Quest quest : progress.registeredQuests()) {
                String status;
                if (state.claimed().contains(quest.id())) {
                    status = "claimed";
                } else if (!state.progress().containsKey(quest.id())) {
                    status = "not started";
                } else {
                    Map<String, Integer> counts = state.progress().get(quest.id());
                    List<String> tasks = new ArrayList<>();
                    quest.tasks()
                            .forEach(task -> tasks.add(
                                    task.signal() + " " + counts.getOrDefault(task.signal(), 0) + "/" + task.target()));
                    status = (quest.done(state) ? "done, claim it: " : "") + tasks;
                }
                lines.add(quest.id() + ": " + status);
            }
            return lines.isEmpty() ? "There are no quests." : String.join(" | ", lines);
        });
        commands.add(
                "hx-quest-start",
                "Starts a quest",
                null,
                List.of("quest"),
                (player, args) -> answer(player, progress.start(player, args.get(0)), "Started " + args.get(0)));
        commands.add(
                "hx-quest-claim",
                "Claims a finished quest",
                null,
                List.of("quest"),
                (player, args) -> answer(player, progress.claim(player, args.get(0)), "Claimed " + args.get(0)));
    }

    private static String answer(PlayerId player, Result<?> result, String success) {
        return result.isSuccess() ? success : Refusals.said(player, result.error());
    }
}
