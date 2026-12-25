package net.ofatech.helixcore.application.summon;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.hud.Droppable;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.summon.Summon;

/**
 * What the commands and the hub do with named summons, answering in the player's language. A creature is found by
 * its name or by its id, only among the player's own. Its calls save files and may wait for a world, so none of them
 * belongs on a world thread.
 */
public final class NameCommands {

    public static final long CONFIRM_SECONDS = 30;
    private static final int SHORT_ID = 8;

    private record Asked(String what, long until) {}

    private final SummonService summons;
    private final BiFunction<PlayerId, Text, String> words;
    private final Consumer<String> log;
    private final Clock clock;
    private final Map<PlayerId, Asked> asked = new ConcurrentHashMap<>();
    private final Map<PlayerId, Object> running = new ConcurrentHashMap<>();

    /**
     * @param words says a text in a player's language
     * @param log records what an admin changed
     */
    public NameCommands(
            SummonService summons, BiFunction<PlayerId, Text, String> words, Consumer<String> log, Clock clock) {
        this.summons = summons;
        this.words = words;
        this.log = log;
        this.clock = clock;
    }

    /**
     * One press at a time for each player. Marked now, on the thread of the press, so a second one made before the
     * first has run is told it is busy; the mark goes however the work ends.
     */
    public Supplier<String> once(PlayerId player, Supplier<String> work) {
        Object mine = new Object();
        if (running.putIfAbsent(player, mine) != null) {
            return () -> say(player, Text.key("helixcore.refusal.summon_busy", "Your summons are busy. Try again."));
        }
        return new Droppable() {
            @Override
            public String get() {
                try {
                    return work.get();
                } finally {
                    dropped();
                }
            }

            @Override
            public void dropped() {
                running.remove(player, mine);
            }
        };
    }

    /** For a player who left: what they are still waiting for no longer keeps them busy. */
    public void forget(PlayerId player) {
        running.remove(player);
        asked.remove(player);
    }

    public String list(PlayerId player) {
        List<Individual> mine = summons.of(player);
        List<String> parts = new ArrayList<>();
        mine.forEach(one -> parts.add(say(
                player,
                (summons.isOut(one)
                                ? Text.key("helixcore.creature.listed_out", "{name} ({kind}), out.")
                                : Text.key("helixcore.creature.listed_away", "{name} ({kind}), away."))
                        .with("name", shown(one), "kind", kind(one)))));
        Map<String, Integer> owned = summons.owned(player);
        String unnamed = summons.registered().stream()
                .sorted(java.util.Comparator.comparing(Summon::id))
                .map(summon -> Map.entry(
                        summon.name(),
                        owned.getOrDefault(summon.id(), 0)
                                - (int) mine.stream()
                                        .filter(one -> one.summonId().equals(summon.id()))
                                        .count()))
                .filter(left -> left.getValue() > 0)
                .map(left -> left.getValue() + " " + left.getKey())
                .collect(Collectors.joining(", "));
        if (!unnamed.isEmpty()) {
            parts.add(say(
                    player,
                    Text.key("helixcore.creature.unnamed", "Without a name: {list}.")
                            .with("list", unnamed)));
        }
        return parts.isEmpty()
                ? say(player, Text.key("helixcore.creature.none", "You own no summons."))
                : String.join(" ", parts);
    }

    public String name(PlayerId player, String summonId, String name) {
        return answer(
                player,
                summons.name(player, summonId, name),
                made -> Text.key("helixcore.creature.named", "Your {kind} is called {name} now.")
                        .with("kind", kind(made), "name", made.name()));
    }

    public String call(PlayerId player, String which) {
        return with(
                player,
                which,
                found -> answer(
                        player,
                        summons.call(player, found.id()),
                        one -> Text.key("helixcore.creature.called", "{name} is at your side.")
                                .with("name", shown(one))));
    }

    public String away(PlayerId player, String which) {
        return with(
                player,
                which,
                found -> answer(
                        player,
                        summons.sendAway(player, found.id()),
                        one -> Text.key("helixcore.creature.sent", "{name} is sent away.")
                                .with("name", shown(one))));
    }

    public String rename(PlayerId player, String which, String name) {
        return with(
                player,
                which,
                found -> answer(
                        player,
                        summons.rename(player, found.id(), name),
                        one -> Text.key("helixcore.creature.renamed", "{old} is called {name} now.")
                                .with("old", shown(found), "name", one.name())));
    }

    /** Releases on the second use, if it would still do what the first one said. */
    public String release(PlayerId player, String which) {
        return with(player, which, found -> {
            String warning = warning(player, found);
            return twice(
                    player, "release " + found.id() + " " + warning, warning, () -> released(player, found, warning));
        });
    }

    /** What releasing it does, to be read before doing it. */
    public String warning(PlayerId player, Individual found) {
        String warning = say(
                player,
                Text.key(
                                "helixcore.creature.release_warning",
                                "Releasing {name} deletes the name and its record for good. You keep the {kind}, without a name.")
                        .with("name", shown(found), "kind", kind(found)));
        return summons.isOut(found)
                ? warning + " " + say(player, Text.key("helixcore.creature.body_goes", "Its body goes."))
                : warning;
    }

    /** For the hub, which has asked twice: releases if it would still do what was shown. */
    public String releaseShown(PlayerId player, String which, String shown) {
        return with(player, which, found -> {
            String warning = warning(player, found);
            return warning.equals(shown) ? released(player, found, shown) : warning;
        });
    }

    /** Whose it is and what it is called, such as "Ana's Wolf: Rex". */
    public String whose(PlayerId asking, String owner, Individual found) {
        return say(
                asking,
                Text.key("helixcore.creature.whose", "{owner}'s {kind}: {name}")
                        .with("owner", owner, "kind", kind(found), "name", shown(found)));
    }

    // The warning is asked again where the release happens: a rename may have come in between.
    private String released(PlayerId player, Individual found, String shown) {
        Result<Individual> done =
                summons.release(player, found.id(), now -> warning(player, now).equals(shown));
        if (!done.isSuccess() && done.error().code().equals(SummonService.CHANGED)) {
            return warning(player, summons.find(found.id()).orElse(found));
        }
        return answer(
                player,
                done,
                one -> Text.key("helixcore.creature.released", "{name} is released.")
                        .with("name", shown(one)));
    }

    /** For admins: takes a name away. The caller checks that {@code admin} is one, and that the admin saw the name. */
    public String reset(PlayerId admin, PlayerId owner, String which, String shown) {
        return with(
                admin,
                owner,
                which,
                found -> shown.endsWith(": " + found.name())
                        ? take(admin, found)
                        : say(
                                admin,
                                Text.key(
                                        "helixcore.creature.name_changed", "The name changed meanwhile. Look again.")));
    }

    /** As {@link #release}: for admins, takes the name away on the second use. */
    public String reset(PlayerId admin, PlayerId owner, String which) {
        return with(admin, owner, which, found -> {
            String warning = say(
                    admin,
                    Text.key(
                                    "helixcore.creature.reset_warning",
                                    "This takes the name {name} from that {kind} for good.")
                            .with("name", shown(found), "kind", kind(found)));
            return twice(admin, "reset " + found.id() + " " + found.name(), warning, () -> take(admin, found));
        });
    }

    private String take(PlayerId admin, Individual found) {
        Result<Individual> done = summons.takeName(found.id(), found.name());
        if (!done.isSuccess() && done.error().code().equals(SummonService.CHANGED)) {
            return say(admin, Text.key("helixcore.creature.name_changed", "The name changed meanwhile. Look again."));
        }
        if (done.isSuccess()) {
            log.accept("Admin " + admin.value() + " took the name " + found.name() + " from creature " + found.id()
                    + " of " + found.owner());
        }
        return answer(
                admin,
                done,
                one -> Text.key("helixcore.creature.name_taken", "The name {name} is taken away.")
                        .with("name", shown(found)));
    }

    // Does it if the same thing was asked a moment ago, else says what it will do.
    private String twice(PlayerId player, String what, String warning, Supplier<String> then) {
        long now = clock.instant().getEpochSecond();
        Asked before = asked.remove(player);
        if (before == null || !before.what().equals(what) || now > before.until()) {
            asked.put(player, new Asked(what, now + CONFIRM_SECONDS));
            return warning
                    + " "
                    + say(
                            player,
                            Text.key(
                                            "helixcore.creature.again",
                                            "Use the command again within {seconds} seconds to do it.")
                                    .with("seconds", CONFIRM_SECONDS));
        }
        return then.get();
    }

    private String with(PlayerId player, String which, Function<Individual, String> then) {
        return with(player, player, which, then);
    }

    // The one creature of the owner that is meant, by name, id or the start of its id.
    private String with(PlayerId asking, PlayerId owner, String which, Function<Individual, String> then) {
        String wanted = which.strip();
        List<Individual> found = meant(owner, wanted);
        // As typed first: only when nothing is called that are single quotes taken as quoting.
        if (found.isEmpty() && wanted.length() > 2 && wanted.startsWith("'") && wanted.endsWith("'")) {
            found = meant(owner, wanted.substring(1, wanted.length() - 1));
        }
        if (found.size() == 1) {
            return then.apply(found.get(0));
        }
        if (found.isEmpty()) {
            return say(asking, Text.key("helixcore.refusal.creature_unknown", "You have no such creature."));
        }
        return say(
                asking,
                Text.key("helixcore.creature.shared_name", "More than one is called {name}. Use an id instead: {ids}.")
                        .with(
                                "name",
                                wanted,
                                "ids",
                                found.stream()
                                        .map(one -> one.id().toString().substring(0, SHORT_ID))
                                        .collect(Collectors.joining(", "))));
    }

    private List<Individual> meant(PlayerId owner, String wanted) {
        return summons.of(owner).stream()
                .filter(one -> wanted.equalsIgnoreCase(one.name())
                        || wanted.length() >= SHORT_ID
                                && one.id().toString().startsWith(wanted.toLowerCase(java.util.Locale.ROOT)))
                .toList();
    }

    private <T> String answer(PlayerId player, Result<T> done, Function<T, Text> said) {
        return say(
                player,
                done.isSuccess() ? said.apply(done.value()) : done.error().message());
    }

    /** A text in the player's language. */
    public String say(PlayerId player, Text text) {
        return words.apply(player, text);
    }

    // What to call it: its name, or its kind once an admin has taken the name.
    public String shown(Individual one) {
        return one.name() == null ? kind(one) : one.name();
    }

    public String kind(Individual one) {
        return summons.registered().stream()
                .filter(summon -> summon.id().equals(one.summonId()))
                .map(Summon::name)
                .findFirst()
                .orElse(one.summonId());
    }
}
