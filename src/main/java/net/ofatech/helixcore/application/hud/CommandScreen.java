package net.ofatech.helixcore.application.hud;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;

/**
 * A hub tab with every command: pick a topic, then a command, fill in its arguments from lists or a field, and run it.
 * It runs the command's own handler through the command's own gate, so it answers and asks twice as the command does.
 */
public final class CommandScreen {

    /** A registered command, as the screen needs it. */
    public record Command(
            String name,
            String description,
            String permission,
            List<String> arguments,
            List<String> options,
            BiFunction<PlayerId, List<String>, String> handler,
            BiFunction<PlayerId, Supplier<String>, Supplier<String>> gate) {}

    /** What may be picked for one argument; empty when it can only be typed. */
    @FunctionalInterface
    public interface Choices {
        List<String> of(PlayerId player, String command, String argument);
    }

    private CommandScreen() {}

    /** @param allowed whether a player holds a permission node now; asked on every press */
    public static HubSession.Tab tab(
            Supplier<List<Command>> commands, BiPredicate<PlayerId, String> allowed, Choices choices) {
        return new Screen(commands, allowed, choices);
    }

    // One per open hub: a tab is made for each.
    private static final class Screen implements HubSession.Tab {

        private final Supplier<List<Command>> commands;
        private final BiPredicate<PlayerId, String> allowed;
        private final Choices choices;
        private String topic = "";
        private String open = "";
        private String[] values = {};
        private volatile String answer = "";

        Screen(Supplier<List<Command>> commands, BiPredicate<PlayerId, String> allowed, Choices choices) {
            this.commands = commands;
            this.allowed = allowed;
            this.choices = choices;
        }

        @Override
        public String id() {
            return "commands";
        }

        @Override
        public String name() {
            return id();
        }

        @Override
        public String name(PlayerId player) {
            return say(player, Text.key("helixcore.screen.tab", "Actions"));
        }

        private static String say(PlayerId player, Text text) {
            return Refusals.said(player, text);
        }

        private boolean may(PlayerId player, Command command) {
            return command.permission() == null || allowed.test(player, command.permission());
        }

        private Map<String, List<Command>> topics(PlayerId player) {
            Map<String, List<Command>> found = new TreeMap<>();
            commands.get().stream()
                    .filter(command -> may(player, command))
                    .sorted(Comparator.comparing(Command::name))
                    .forEach(command -> found.computeIfAbsent(topicOf(command.name()), key -> new ArrayList<>())
                            .add(command));
            return found;
        }

        private static String topicOf(String name) {
            String word = name.split("-")[1];
            if (word.endsWith("ies")) {
                return word.substring(0, word.length() - 3) + "y";
            }
            return word.endsWith("s") && !word.equals("status") ? word.substring(0, word.length() - 1) : word;
        }

        private Optional<Command> opened(PlayerId player) {
            return commands.get().stream()
                    .filter(command -> command.name().equals(open) && may(player, command))
                    .findFirst();
        }

        @Override
        public HubSession.Page page(PlayerId player) {
            List<HubSession.Card> cards = new ArrayList<>();
            Optional<Command> command = opened(player);
            Map<String, List<Command>> topics = topics(player);
            if (command.isPresent()) {
                cards.add(back(player));
                form(player, command.get(), cards);
            } else if (topics.containsKey(topic)) {
                cards.add(back(player));
                topics.get(topic)
                        .forEach(one -> cards.add(HubSession.Card.press(
                                HubSession.Suit.BLUE,
                                words(one.name().substring(3)),
                                "",
                                one.description(),
                                HubSession.Mark.PLAIN,
                                say(player, Text.key("helixcore.screen.choose", "Choose")),
                                "cmd-open|" + one.name())));
            } else {
                topics.forEach((name, held) -> cards.add(HubSession.Card.press(
                        HubSession.Suit.GOLD,
                        words(name),
                        String.valueOf(held.size()),
                        "",
                        HubSession.Mark.PLAIN,
                        say(player, Text.key("helixcore.screen.open", "Open")),
                        "cmd-topic|" + name)));
            }
            return new HubSession.Page(name(player), "", "", "", List.of(), cards);
        }

        private static String words(String name) {
            return Character.toUpperCase(name.charAt(0)) + name.substring(1).replace('-', ' ');
        }

        private static HubSession.Card back(PlayerId player) {
            return HubSession.Card.press(
                    HubSession.Suit.VIOLET,
                    say(player, Text.key("helixcore.screen.back", "Back")),
                    "",
                    "",
                    HubSession.Mark.PLAIN,
                    say(player, Text.key("helixcore.screen.back", "Back")),
                    "cmd-back");
        }

        private void form(PlayerId player, Command command, List<HubSession.Card> cards) {
            cards.add(HubSession.Card.press(
                    HubSession.Suit.GOLD,
                    words(command.name().substring(3)),
                    "",
                    command.description(),
                    HubSession.Mark.LIVE,
                    say(player, Text.key("helixcore.screen.run", "Run")),
                    "cmd-run"));
            if (!answer.isEmpty()) {
                answer.lines()
                        .forEach(line -> cards.add(
                                HubSession.Card.show(HubSession.Suit.GREEN, "", "", line, HubSession.Mark.PLAIN, "")));
            }
            List<String> names = new ArrayList<>(command.arguments());
            names.addAll(command.options());
            for (int index = 0; index < names.size(); index++) {
                String argument = names.get(index);
                boolean optional = index >= command.arguments().size();
                cards.add(HubSession.Card.typed(
                        HubSession.Suit.BLUE,
                        words(argument),
                        optional ? say(player, Text.key("helixcore.screen.optional", "Optional")) : "",
                        values[index],
                        HubSession.Mark.PLAIN,
                        say(player, Text.key("helixcore.screen.set", "Set")),
                        "cmd-set|" + index));
                if (values[index].isEmpty()) {
                    for (String choice : choices.of(player, command.name(), argument)) {
                        cards.add(HubSession.Card.press(
                                HubSession.Suit.GREEN,
                                choice,
                                "",
                                words(argument),
                                HubSession.Mark.PLAIN,
                                say(player, Text.key("helixcore.screen.pick", "Pick")),
                                "cmd-pick|" + index + "|" + choice));
                    }
                }
            }
        }

        @Override
        public String act(PlayerId player, String action) {
            String[] asked = action.split("\\|", 3);
            switch (asked[0]) {
                case "cmd-topic" -> topic = asked[1];
                case "cmd-open" -> {
                    open = asked[1];
                    answer = "";
                    values = opened(player)
                            .map(command -> new String
                                    [command.arguments().size()
                                            + command.options().size()])
                            .orElseGet(() -> new String[0]);
                    Arrays.fill(values, "");
                }
                case "cmd-pick" -> values[Integer.parseInt(asked[1])] = asked[2];
                case "cmd-back" -> {
                    if (open.isEmpty()) {
                        topic = "";
                    }
                    open = "";
                }
                default -> {}
            }
            return "";
        }

        @Override
        public Optional<HubSession.Slow> slow(PlayerId player, String action, String stakes, String text) {
            if (action.startsWith("cmd-set|")) {
                values[Integer.parseInt(action.substring(8))] = text == null ? "" : text.strip();
                return Optional.empty();
            }
            if (!action.equals("cmd-run")) {
                return Optional.empty();
            }
            Command command = opened(player).orElse(null);
            if (command == null) {
                return Optional.empty();
            }
            for (int index = 0; index < command.arguments().size(); index++) {
                if (values[index].isEmpty()) {
                    return Optional.empty();
                }
            }
            List<String> given = List.of(values);
            // Asked again where the work runs: rights may have changed since the press.
            Supplier<String> work = () -> {
                if (!may(player, command)) {
                    return say(player, Text.key("helixcore.refusal.not_allowed", "You may not do that."));
                }
                String said = command.handler().apply(player, given);
                answer = said == null ? "" : said;
                return said;
            };
            // Said first: what the gate hands out must be run or dropped.
            String meanwhile = say(player, Text.key("helixcore.creature.meanwhile", "One moment."));
            Supplier<String> run =
                    command.gate() == null ? work : command.gate().apply(player, work);
            return Optional.of(new HubSession.Slow(meanwhile, run));
        }

        @Override
        public String confirmed(PlayerId player, String action, String stakes) {
            if (!action.equals("cmd-run")) {
                return act(player, action);
            }
            // Only a run that could not start comes here.
            Command command = opened(player).orElse(null);
            if (command == null) {
                return say(player, Text.key("helixcore.refusal.not_allowed", "You may not do that."));
            }
            for (int index = 0; index < command.arguments().size(); index++) {
                if (values[index].isEmpty()) {
                    return say(
                            player,
                            Text.key("helixcore.screen.missing", "Fill in {name} first.")
                                    .with("name", command.arguments().get(index)));
                }
            }
            return "";
        }
    }
}
