package net.ofatech.helixcore.application;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;

/** The commands that cannot be undone: each says what it would do, and does it on the same use again. */
public final class Irreversible {

    private record Stakes(Text says, List<String> arguments) {}

    private static final Map<String, Stakes> STAKES = Map.ofEntries(
            Map.entry(
                    "hx-group-kick",
                    new Stakes(
                            Text.key("helixcore.sure.group_kick", "{name} is put out of the group."), List.of("name"))),
            Map.entry(
                    "hx-group-exile",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.group_exile",
                                    "{name} is put out of the group and barred for a week."),
                            List.of("name"))),
            Map.entry(
                    "hx-group-transfer",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.group_transfer",
                                    "Your group goes to {name} and you stop leading it."),
                            List.of("name"))),
            Map.entry(
                    "hx-faction-remove",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.faction_remove",
                                    "{name} is put out of the faction, with what it got from it."),
                            List.of("name"))),
            Map.entry(
                    "hx-faction-lead",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.faction_lead",
                                    "The lead of the faction goes to {name} and only that group can give it back."),
                            List.of("name"))),
            Map.entry(
                    "hx-unique-release",
                    new Stakes(
                            Text.key("helixcore.sure.unique_release", "Whoever holds {name} loses it."),
                            List.of("name"))),
            Map.entry(
                    "hx-contract-withdraw",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.contract_withdraw",
                                    "The offered contract {name} is gone and what was put up goes back."),
                            List.of("name"))),
            Map.entry(
                    "hx-contract-cancel",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.contract_cancel",
                                    "Contract {name} is cancelled once both sides have asked."),
                            List.of("name"))),
            Map.entry(
                    "hx-contract-end",
                    new Stakes(
                            Text.key("helixcore.sure.contract_end", "Contract {name} is cancelled for both sides."),
                            List.of("name"))),
            Map.entry(
                    "hx-item-settle",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.item_settle",
                                    "Item move {name} is settled as {answer} and cannot be settled again."),
                            List.of("name", "answer"))),
            Map.entry(
                    "hx-war-end",
                    new Stakes(
                            Text.key("helixcore.sure.war_end", "War {name} ends and its sides become neutral."),
                            List.of("name"))),
            Map.entry(
                    "hx-rival-end",
                    new Stakes(
                            Text.key("helixcore.sure.rival_end", "Rival {name} is gone for good and nobody is paid."),
                            List.of("name"))),
            Map.entry(
                    "hx-rivals-forget",
                    new Stakes(
                            Text.key("helixcore.sure.rivals_forget", "Every rival of {name} is gone for good."),
                            List.of("name"))),
            Map.entry(
                    "hx-tribe-remove",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.tribe_remove",
                                    "Camp {name} is removed for good with its members and store. Its huts stay."),
                            List.of("name"))),
            Map.entry(
                    "hx-creatures-forget",
                    new Stakes(
                            Text.key("helixcore.sure.creatures_forget", "Every creature forgets {name} for good."),
                            List.of("name"))),
            Map.entry(
                    "hx-bond-break",
                    new Stakes(
                            Text.key("helixcore.sure.bond_break", "Your {kind} bond with {name} ends, with its stage."),
                            List.of("name", "kind"))),
            Map.entry(
                    "hx-construct-delete",
                    new Stakes(
                            Text.key("helixcore.sure.construct_delete", "The saved construct {name} is deleted."),
                            List.of("name"))),
            Map.entry(
                    "hx-respec",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.respec",
                                    "Every node of the tree {name} is taken back, with what it gave. Skill points return; prices paid in energy or items do not."),
                            List.of("name"))),
            Map.entry(
                    "hx-bestiary-reset",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.bestiary_reset",
                                    "{name} forgets the bestiary entry {entry} and has to find it again."),
                            List.of("name", "entry"))),
            Map.entry(
                    "hx-choice-clear",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.choice_clear",
                                    "{name} loses the choice made in {group}, with what it gives."),
                            List.of("name", "group"))),
            Map.entry(
                    "hx-race",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.race",
                                    "You start over as {name}: the genes you have now are gone."),
                            List.of("name"))),
            Map.entry(
                    "hx-heir",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.heir",
                                    "Your genes are replaced by those of a child of {mother} and {father}."),
                            List.of("mother", "father"))),
            Map.entry(
                    "hx-transmit",
                    new Stakes(
                            Text.key("helixcore.sure.transmit", "{name} gets your gene {gene}, over what they carry."),
                            List.of("name", "gene"))),
            Map.entry(
                    "hx-encounter-stop",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.encounter_stop",
                                    "Encounter {name} stops and its creatures are removed."),
                            List.of("name"))),
            Map.entry(
                    "hx-group-show",
                    new Stakes(
                            Text.key("helixcore.sure.group_show", "Everybody will see that you are in {name}."),
                            List.of("name"))),
            Map.entry(
                    "hx-contract-handin",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.contract_handin",
                                    "The stack in your hand is handed in to contract {name}."),
                            List.of("name"))),
            Map.entry(
                    "hx-construct-save",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.construct_overwrite",
                                    "The saved construct {name} is replaced by what is in front of you."),
                            List.of("name"))),
            Map.entry(
                    "hx-revoke",
                    new Stakes(
                            Text.key(
                                    "helixcore.sure.revoke",
                                    "The ability {name} is taken from you and leaves your slots."),
                            List.of("name"))));

    private final Confirmations confirmations;
    private final BiFunction<PlayerId, Text, String> words;
    private final Function<PlayerId, String> selected;

    /** @param selected the group the player has selected, as a command acts in it */
    public Irreversible(
            Confirmations confirmations,
            BiFunction<PlayerId, Text, String> words,
            Function<PlayerId, String> selected) {
        this.confirmations = confirmations;
        this.words = words;
        this.selected = selected;
    }

    private final Map<String, BiPredicate<PlayerId, List<String>>> onlyWhen = new HashMap<>();

    /** For a command that loses something only sometimes: it asks only when {@code loses} says so. */
    public void onlyWhen(String command, BiPredicate<PlayerId, List<String>> loses) {
        onlyWhen.put(command, loses);
    }

    private final Map<String, BiFunction<PlayerId, List<String>, Optional<Text>>> warnings = new HashMap<>();

    /** For a warning that names what would be lost. Empty: nothing would be, and the command answers at once. */
    public void asks(String command, BiFunction<PlayerId, List<String>, Optional<Text>> warning) {
        warnings.put(command, warning);
    }

    public static Set<String> commands() {
        return STAKES.keySet();
    }

    /** @return the handler itself, unless what the command does cannot be undone */
    public BiFunction<PlayerId, List<String>, String> guard(
            String command, BiFunction<PlayerId, List<String>, String> handler) {
        Stakes stakes = STAKES.get(command);
        if (stakes == null) {
            return handler;
        }
        return (player, args) -> {
            var loses = onlyWhen.get(command);
            var warning = warnings.get(command);
            Optional<Text> own = warning == null ? Optional.empty() : warning.apply(player, args);
            // A warning of its own is part of the key: the same words for something else ask again.
            if (loses != null && !loses.test(player, args)
                    || warning != null && own.isEmpty()
                    || confirmations.confirmed(
                            player,
                            command
                                    + args
                                    + selected.apply(player)
                                    + own.map(text -> words.apply(player, text)).orElse(""))) {
                return handler.apply(player, args);
            }
            Text says = own.orElse(stakes.says());
            for (int i = 0; own.isEmpty() && i < stakes.arguments().size(); i++) {
                says = says.with(stakes.arguments().get(i), args.get(i));
            }
            return words.apply(player, says) + " "
                    + words.apply(
                            player,
                            Text.key(
                                            "helixcore.creature.again",
                                            "Use the command again within {seconds} seconds to do it.")
                                    .with("seconds", Confirmations.SECONDS));
        };
    }
}
