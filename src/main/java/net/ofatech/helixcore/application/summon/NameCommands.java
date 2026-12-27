package net.ofatech.helixcore.application.summon;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.IndividualsApi;
import net.ofatech.helixcore.application.hud.Droppable;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.CreatureSight;
import net.ofatech.helixcore.domain.ports.WildCreatures;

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

    private volatile Function<UUID, String> players = id -> id.toString().substring(0, SHORT_ID);

    /** How a player a creature has a tie to is named on screen. */
    public void players(Function<UUID, String> names) {
        players = names;
    }

    /** Who others are to this creature, one line each; empty when it has no tie. */
    public String ties(PlayerId viewer, Individual one) {
        return summons.ties(one.id()).stream()
                .map(tied -> {
                    Text kind = switch (tied.tie().kind()) {
                        case "parent" -> Text.key("helixcore.creature.tie_parent", "Parent");
                        case "child" -> Text.key("helixcore.creature.tie_child", "Child");
                        case "partner" -> Text.key("helixcore.creature.tie_partner", "Partner");
                        // A mod's own kind is shown as the mod wrote it.
                        default -> Text.of(tied.tie().kind());
                    };
                    UUID record = tied.tie().record();
                    String who = record == null
                            ? players.apply(tied.tie().player())
                            : summons.find(record)
                                    .map(other -> shown(viewer, other))
                                    .orElseGet(
                                            () -> say(viewer, Text.key("helixcore.creature.tie_unknown", "unknown")));
                    return say(viewer, kind) + ": " + who;
                })
                .collect(Collectors.joining(", "));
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

    /** The creatures near the admin, for the hub to offer. */
    public List<UUID> near(PlayerId admin) {
        return summons.near(admin, 16).stream().limit(10).toList();
    }

    /** For a player who left: what they are still waiting for no longer keeps them busy. */
    public void forget(PlayerId player) {
        running.remove(player);
        asked.remove(player);
    }

    public String list(PlayerId player) {
        List<Individual> mine = summons.reachable(player);
        List<String> parts = new ArrayList<>();
        mine.forEach(one -> parts.add(listed(player, one)));
        Map<String, Integer> owned = summons.owned(player);
        String unnamed = summons.registered().stream()
                .sorted(java.util.Comparator.comparing(Summon::id))
                .map(summon -> Map.entry(
                        summon.name(),
                        owned.getOrDefault(summon.id(), 0)
                                - (int) mine.stream()
                                        .filter(one -> summon.id().equals(one.summonId()))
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

    /** Health and place, or why there are none; empty for the moment before the first reading. */
    public String whereabouts(PlayerId player, Individual one) {
        var now = summons.whereabouts(one);
        return switch (now.state()) {
            case DEAD -> say(player, Text.key("helixcore.creature.where_dead", "Dead."));
            case AWAY -> say(player, Text.key("helixcore.creature.where_away", "Away."));
            case UNLOADED -> say(player, Text.key("helixcore.creature.where_unloaded", "In an unloaded area."));
            case HERE -> seen(player, now.sight());
        };
    }

    private String seen(PlayerId player, CreatureSight.Sight sight) {
        return sight == null
                ? ""
                : say(
                        player,
                        Text.key("helixcore.creature.where_here", "Health {health}/{max}. At {x}, {y}, {z} in {world}.")
                                .with("health", sight.health(), "max", sight.maxHealth())
                                .with("x", sight.x(), "y", sight.y(), "z", sight.z())
                                .with("world", sight.world()));
    }

    private String listed(PlayerId player, Individual one) {
        var now = summons.whereabouts(one);
        if (now.state() == IndividualsApi.Whereabouts.State.HERE && now.sight() != null) {
            return say(
                            player,
                            Text.key("helixcore.creature.listed_out", "{name} ({kind}), out.")
                                    .with("name", shown(player, one), "kind", kind(player, one)))
                    + " " + seen(player, now.sight());
        }
        Text line = one.diedAt() != null
                ? Text.key("helixcore.creature.listed_dead", "{name} ({kind}), dead.")
                : now.state() == IndividualsApi.Whereabouts.State.UNLOADED
                        ? Text.key("helixcore.creature.listed_unloaded", "{name} ({kind}), in an unloaded area.")
                        : now.state() == IndividualsApi.Whereabouts.State.HERE
                                ? Text.key("helixcore.creature.listed_out", "{name} ({kind}), out.")
                                : Text.key("helixcore.creature.listed_away", "{name} ({kind}), away.");
        return say(player, line.with("name", shown(player, one), "kind", kind(player, one)));
    }

    public String name(PlayerId player, String summonId, String name) {
        return answer(
                player,
                summons.name(player, summonId, name),
                made -> Text.key("helixcore.creature.named", "Your {kind} is called {name} now.")
                        .with("kind", kind(player, made), "name", made.name()));
    }

    public String call(PlayerId player, String which) {
        return with(player, which, found -> {
            String warning = loses(player, found, "helixcore-call");
            Supplier<String> call = () -> called(player, found);
            // A call replaces a body that is somewhere else; with none, or one here, there is nothing to lose.
            return warning == null || summons.isOut(found)
                    ? call.get()
                    : twice(player, "call " + found.id(), warning, call);
        });
    }

    /** For the hub, which has asked twice: calls it, though what its body elsewhere carries is lost. */
    public String callShown(PlayerId player, String which, String shown) {
        return with(player, which, found -> {
            String warning = lossWarning(player, found);
            return warning.equals(shown) ? called(player, found) : warning;
        });
    }

    private String called(PlayerId player, Individual found) {
        return answer(
                player,
                summons.call(player, found.id()),
                one -> Text.key("helixcore.creature.called", "{name} is at your side.")
                        .with("name", shown(player, one)));
    }

    public String away(PlayerId player, String which) {
        return with(player, which, found -> {
            String warning = loses(player, found, "helixcore-away");
            return warning == null
                    ? sent(player, found)
                    : twice(player, "away " + found.id(), warning, () -> sent(player, found));
        });
    }

    public String order(PlayerId player, String which, String typed) {
        var stance = java.util.Arrays.stream(net.ofatech.helixcore.domain.model.summon.Summon.Stance.values())
                .filter(one -> one.name().equalsIgnoreCase(typed))
                .findFirst();
        if (stance.isEmpty()) {
            return say(
                    player,
                    Text.key(
                            "helixcore.creature.order_unknown",
                            "The orders are follow, stay, wander, protect and none."));
        }
        return with(
                player,
                which,
                found -> answer(
                        player,
                        summons.order(player, found.id(), stance.get()),
                        one -> Text.key("helixcore.creature.ordered", "{name}: {order}.")
                                .with("name", shown(player, one))
                                .with("order", order(player, stance.get()))));
    }

    /** The word for an order in the player's language. */
    public String order(PlayerId player, net.ofatech.helixcore.domain.model.summon.Summon.Stance stance) {
        return say(
                player,
                switch (stance) {
                    case NONE -> Text.key("helixcore.creature.order_none", "no order");
                    case FOLLOW -> Text.key("helixcore.creature.order_follow", "follow");
                    case STAY -> Text.key("helixcore.creature.order_stay", "stay");
                    case WANDER -> Text.key("helixcore.creature.order_wander", "wander");
                    case PROTECT -> Text.key("helixcore.creature.order_protect", "protect");
                });
    }

    private String sent(PlayerId player, Individual found) {
        return answer(
                player,
                summons.sendAway(player, found.id()),
                one -> Text.key("helixcore.creature.sent", "{name} is sent away.")
                        .with("name", shown(player, one)));
    }

    // What sending it away or calling it anew takes from an adopted creature; null when nothing.
    private String loses(PlayerId player, Individual found, String ignored) {
        if (!found.isAdopted() || found.body() == null || found.diedAt() != null) {
            return null;
        }
        return say(
                player,
                Text.key(
                                "helixcore.creature.body_lost",
                                "{name} will come back as a new {kind}: what this one carries is lost.")
                        .with("name", shown(player, found), "kind", kind(player, found)));
    }

    /** For the hub, which has asked twice: sends it away. */
    public String awayShown(PlayerId player, String which, String shown) {
        return with(player, which, found -> {
            String warning = lossWarning(player, found);
            return warning.equals(shown) ? sent(player, found) : warning;
        });
    }

    /** What sending an adopted creature away loses; empty when nothing. */
    public String lossWarning(PlayerId player, Individual found) {
        String warning = loses(player, found, "");
        return warning == null ? "" : warning;
    }

    public String rename(PlayerId player, String which, String name) {
        return with(
                player,
                which,
                found -> answer(
                        player,
                        summons.rename(player, found.id(), name),
                        one -> Text.key("helixcore.creature.renamed", "{old} is called {name} now.")
                                .with("old", shown(player, found), "name", one.name())));
    }

    /** Releases on the second use, if it would still do what the first one said. */
    public String release(PlayerId player, String which) {
        return with(player, which, found -> {
            var held = summons.heldByKind(found);
            if (held.isPresent()) {
                return say(player, held.get().message());
            }
            String warning = warning(player, found);
            return twice(
                    player, "release " + found.id() + " " + warning, warning, () -> released(player, found, warning));
        });
    }

    /** What releasing it does, to be read before doing it. */
    public String warning(PlayerId player, Individual found) {
        Text said = !found.isAdopted()
                ? Text.key(
                        "helixcore.creature.release_warning",
                        "Releasing {name} deletes the name and its record for good. You keep the {kind}, without a name.")
                : summons.isOut(found)
                        ? Text.key(
                                "helixcore.creature.release_wild",
                                "Releasing {name} deletes its record for good. The {kind} stays in the world as a wild one, no longer yours.")
                        : Text.key(
                                "helixcore.creature.release_gone",
                                "Releasing {name} deletes its record for good. It is not here now, so its level and what it remembers are not given back, and a {kind} sent away does not come back.");
        String warning = say(player, said.with("name", shown(player, found), "kind", kind(player, found)));
        return !found.isAdopted() && summons.isOut(found)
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
                        .with("owner", owner, "kind", kind(asking, found), "name", shown(asking, found)));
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
                        .with("name", shown(player, one)));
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
                            .with("name", shown(admin, found), "kind", kind(admin, found)));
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
                        .with("name", shown(admin, found)));
    }

    /** What adopting this creature for this owner would do, or why it cannot be done. */
    public String preview(PlayerId admin, UUID body, String ownerName, PlayerId owner) {
        Result<WildCreatures.Wild> seen = summons.preview(body);
        if (!seen.isSuccess()) {
            return say(admin, seen.error().message());
        }
        WildCreatures.Wild found = seen.value();
        Text said = owner == null
                ? Text.key(
                        "helixcore.creature.adopt_nobody",
                        "Adopt the {kind} (level {level}, remembers {count}) for nobody? Nobody will own it: admins can only list and release it.")
                : Text.key(
                        "helixcore.creature.adopt_for",
                        "Adopt the {kind} (level {level}, remembers {count}) for {owner}?");
        return say(
                admin,
                said.with(
                        "kind",
                        role(admin, found.role()),
                        "level",
                        found.lived().level(),
                        "count",
                        found.lived().memory().rows().size(),
                        "owner",
                        owner == null ? "" : ownerName));
    }

    /**
     * For admins: the first use shows the creature looked at, the second adopts that very one. The caller checks
     * that {@code admin} is one.
     *
     * @param owner null for nobody
     */
    public String adopt(PlayerId admin, String ownerName, PlayerId owner) {
        String meant = "adopt " + (owner == null ? "nobody" : owner.value()) + " ";
        long now = clock.instant().getEpochSecond();
        Asked before = asked.remove(admin);
        UUID looked = summons.lookedAt(admin).orElse(null);
        if (before != null && before.what().startsWith(meant) && now <= before.until()) {
            String[] was = before.what().substring(meant.length()).split(" ", 2);
            UUID shown = UUID.fromString(was[0]);
            // Another one looked at, while the first is still there to be had: show that one instead.
            if (looked == null
                    || looked.equals(shown)
                    || !summons.preview(shown).isSuccess()) {
                String said = preview(admin, shown, ownerName, owner);
                if (said.equals(was[1])) {
                    return adopted(admin, shown, owner);
                }
                if (!summons.preview(shown).isSuccess()) {
                    return said;
                }
                looked = shown;
            }
        }
        if (looked == null) {
            return say(
                    admin,
                    Text.key("helixcore.creature.adopt_look", "Look at the creature to adopt, then use the command."));
        }
        String said = preview(admin, looked, ownerName, owner);
        if (!summons.preview(looked).isSuccess()) {
            return said;
        }
        asked.put(admin, new Asked(meant + looked + " " + said, now + CONFIRM_SECONDS));
        return said + " " + again(admin);
    }

    /** For the hub, which has asked twice: adopts if it would still do what was shown. */
    public String adoptShown(PlayerId admin, UUID body, String ownerName, PlayerId owner, String shown) {
        String said = preview(admin, body, ownerName, owner);
        return said.equals(shown) ? adopted(admin, body, owner) : said;
    }

    private String adopted(PlayerId admin, UUID body, PlayerId owner) {
        Result<Individual> done = summons.adopt(body, owner);
        if (done.isSuccess()) {
            log.accept("Admin " + admin.value() + " adopted creature "
                    + done.value().id() + " for " + (owner == null ? "nobody" : owner.value()));
        }
        return answer(
                admin,
                done,
                one -> Text.key("helixcore.creature.adopted", "{name} is adopted.")
                        .with("name", shown(admin, one)));
    }

    /** Revives a dead creature on the second use, if it would still cost what the first one said. */
    public String revive(PlayerId player, String which) {
        return with(player, which, found -> {
            String price = reviveLine(player, found);
            if (!revivable(found)) {
                return price;
            }
            return twice(player, "revive " + found.id() + " " + price, price, () -> revived(player, found));
        });
    }

    /** For the hub, which has asked twice. */
    public String reviveShown(PlayerId player, String which, String shown) {
        return with(player, which, found -> {
            String price = reviveLine(player, found);
            return price.equals(shown) && revivable(found) ? revived(player, found) : price;
        });
    }

    /** Whether it is dead and its wait is over. */
    public boolean revivable(Individual found) {
        var terms = summons.terms(found.id());
        return found.diedAt() != null
                && terms.isSuccess()
                && !clock.instant().isBefore(found.diedAt().plus(terms.value().delay()));
    }

    /** What reviving it takes now, or why it cannot be done yet. */
    public String reviveLine(PlayerId player, Individual found) {
        if (found.diedAt() == null) {
            return say(player, Text.key("helixcore.refusal.creature_not_dead", "It is not dead."));
        }
        var terms = summons.terms(found.id());
        if (!terms.isSuccess()) {
            return say(player, terms.error().message());
        }
        var left = java.time.Duration.between(
                clock.instant(), found.diedAt().plus(terms.value().delay()));
        if (left.isPositive()) {
            return say(
                    player,
                    Text.key("helixcore.creature.revive_wait", "{name} can be revived in {minutes} minutes.")
                            .with("name", shown(player, found), "minutes", (left.toSeconds() + 59) / 60));
        }
        var cost = terms.value().cost();
        return say(
                player,
                cost == null
                        ? Text.key("helixcore.creature.revive_free", "Reviving {name} costs nothing.")
                                .with("name", shown(player, found))
                        : Text.key("helixcore.creature.revive_price", "Reviving {name} takes {count} {item}.")
                                .with("name", shown(player, found), "count", cost.count(), "item", cost.itemId()));
    }

    private String revived(PlayerId player, Individual found) {
        return answer(
                player,
                summons.revive(player, found.id()),
                one -> Text.key("helixcore.creature.revived", "{name} is alive again.")
                        .with("name", shown(player, one)));
    }

    /** Every dead creature, for admins. */
    public List<Individual> dead() {
        return summons.all().stream()
                .filter(one -> one.diedAt() != null && one.camp() == null)
                .toList();
    }

    /** For admins: revives any dead creature at once and for nothing. */
    public String adminRevive(PlayerId admin, String which) {
        return among(admin, dead(), which, found -> {
            var done = summons.revive(found.id(), found.unowned() ? admin : null);
            if (done.isSuccess()) {
                log.accept("Admin " + admin.value() + " revived creature " + found.id());
            }
            return answer(
                    admin,
                    done,
                    one -> Text.key("helixcore.creature.revived", "{name} is alive again.")
                            .with("name", shown(admin, one)));
        });
    }

    /** For admins: the adopted creatures that nobody owns, which are the ones they can release. */
    public String adoptedList(PlayerId admin) {
        String all = summons.all().stream()
                .filter(one -> one.isAdopted() && one.unowned() && !one.isTownsperson())
                .map(one -> listed(admin, one))
                .collect(Collectors.joining(" "));
        return all.isEmpty()
                ? say(admin, Text.key("helixcore.creature.adopted_none", "No adopted creature is without an owner."))
                : all;
    }

    private volatile java.util.function.Predicate<PlayerId> present = player -> true;

    /** Whether a player is online: only an absent one's creatures can be released for them. */
    public void present(java.util.function.Predicate<PlayerId> online) {
        present = online;
    }

    public List<Individual> absent() {
        return summons.all().stream()
                .filter(one -> one.owner() != null && !present.test(PlayerId.of(one.owner())))
                .toList();
    }

    // A name of an offline player is looked up once, however many creatures they own.
    private Function<UUID, String> ownerNames() {
        Map<UUID, String> known = new java.util.HashMap<>();
        return owner -> known.computeIfAbsent(owner, players);
    }

    /** For admins: what players who are not online own. */
    public String absentList(PlayerId admin) {
        Function<UUID, String> named = ownerNames();
        String all = absent().stream()
                .map(one -> named.apply(one.owner()) + " (" + one.owner() + "): " + listed(admin, one))
                .collect(Collectors.joining(" "));
        return all.isEmpty()
                ? say(admin, Text.key("helixcore.creature.absent_none", "No absent player has a saved creature."))
                : all;
    }

    /** What releasing an absent player's creature does. */
    public String absentWarning(PlayerId admin, Individual found) {
        return say(
                admin,
                Text.key(
                                "helixcore.creature.release_absent",
                                "Releasing {owner}'s {kind} {name} deletes its record for good: its name, and what it remembers if it is not here now.")
                        .with(
                                "owner",
                                players.apply(found.owner()),
                                "kind",
                                kind(admin, found),
                                "name",
                                shown(admin, found)));
    }

    /** For admins: releases the creature of an absent player, named by their name or id, on the second use. */
    public String releaseAbsent(PlayerId admin, String owner, String which) {
        Function<UUID, String> named = ownerNames();
        List<Individual> theirs = summons.all().stream()
                .filter(one -> one.owner() != null
                        && (one.owner().toString().equals(owner)
                                || named.apply(one.owner()).equalsIgnoreCase(owner)))
                .toList();
        if (theirs.isEmpty()) {
            return say(
                    admin,
                    Text.key("helixcore.creature.absent_unknown", "There is no creature of a player called {name}.")
                            .with("name", owner));
        }
        return among(admin, theirs, which, found -> {
            if (present.test(PlayerId.of(found.owner()))) {
                return here(admin, found);
            }
            String warning = absentWarning(admin, found);
            return twice(admin, "absent " + found.id(), warning, () -> releasedFor(admin, found, warning));
        });
    }

    /** For the hub, which has asked twice. */
    public String releaseAbsentShown(PlayerId admin, UUID id, String shown) {
        return summons.find(id)
                .filter(one -> one.owner() != null)
                .map(found -> {
                    if (present.test(PlayerId.of(found.owner()))) {
                        return here(admin, found);
                    }
                    String warning = absentWarning(admin, found);
                    return warning.equals(shown) ? releasedFor(admin, found, shown) : warning;
                })
                .orElseGet(
                        () -> say(admin, Text.key("helixcore.refusal.creature_unknown", "You have no such creature.")));
    }

    private String here(PlayerId admin, Individual found) {
        return say(
                admin,
                Text.key("helixcore.creature.owner_here", "{owner} is here and can release it themselves.")
                        .with("owner", players.apply(found.owner())));
    }

    private String releasedFor(PlayerId admin, Individual found, String shown) {
        Result<Individual> done = summons.release(
                PlayerId.of(found.owner()),
                found.id(),
                now -> absentWarning(admin, now).equals(shown),
                true);
        if (done.isSuccess()) {
            log.accept("Admin " + admin.value() + " released creature " + found.id() + " of absent player "
                    + found.owner());
        } else if (done.error().code().equals(SummonService.CHANGED)) {
            return absentWarning(admin, summons.find(found.id()).orElse(found));
        }
        return answer(
                admin,
                done,
                one -> Text.key("helixcore.creature.released", "{name} is released.")
                        .with("name", shown(admin, one)));
    }

    public String releasedNotice(PlayerId leader, String by, Individual creature) {
        return say(
                leader,
                Text.key("helixcore.creature.released_by", "{player} released your group's {creature}.")
                        .with("player", by, "creature", shown(leader, creature)));
    }

    /** The first use says what giving does, the second offers it. */
    public String give(PlayerId giver, String which, IndividualsApi.Recipient to, String toName) {
        return with(giver, which, found -> {
            // These are refused whatever is pressed, so say so at once.
            if (!found.isAdopted() || found.diedAt() != null || found.group() != null) {
                return offered(giver, found, to, toName);
            }
            String warning = giftWarning(giver, found, to, toName);
            return twice(
                    giver,
                    "give " + found.id() + " " + to + " " + warning,
                    warning,
                    () -> offered(giver, found, to, toName));
        });
    }

    /** For the hub, which has asked twice. */
    public String giveShown(PlayerId giver, String which, IndividualsApi.Recipient to, String toName, String shown) {
        return with(giver, which, found -> {
            String warning = giftWarning(giver, found, to, toName);
            return warning.equals(shown) ? offered(giver, found, to, toName) : warning;
        });
    }

    /** What giving it does, to be read before doing it. */
    public String giftWarning(PlayerId giver, Individual found, IndividualsApi.Recipient to, String toName) {
        Text said = to.groupId() == null
                ? Text.key("helixcore.creature.give_warning", "Give {name} to the player {to}?")
                : Text.key(
                        "helixcore.creature.give_group_warning",
                        "Give {name} to the group {to}? It cannot be taken back: the group keeps it, even if you leave.");
        return say(giver, said.with("name", shown(giver, found), "to", toName));
    }

    private String offered(PlayerId giver, Individual found, IndividualsApi.Recipient to, String toName) {
        return answer(
                giver,
                summons.offer(giver, found.id(), to),
                one -> Text.key("helixcore.creature.offer_made", "You offered {name} to {to}. It waits 60 seconds.")
                        .with("name", shown(giver, one), "to", toName));
    }

    public String accept(PlayerId player, PlayerId giver) {
        return answer(
                player,
                summons.accept(player, giver),
                one -> one.group() == null
                        ? Text.key("helixcore.creature.accepted", "{name} is yours now.")
                                .with("name", shown(player, one))
                        : Text.key("helixcore.creature.accepted_group", "{name} belongs to your group now.")
                                .with("name", shown(player, one)));
    }

    /** Offers it to the one group of the giver's that {@code typed} means. */
    public String giveGroup(PlayerId giver, String which, String typed, List<Group> own) {
        List<Group> called = called(typed, own);
        if (called.isEmpty()) {
            return say(giver, Text.key("helixcore.refusal.creature_not_member", "You are not in that group."));
        }
        if (called.size() > 1) {
            return several(giver, typed, null, "", called);
        }
        Group into = called.get(0);
        return give(giver, which, IndividualsApi.Recipient.group(into.id()), into.name());
    }

    /**
     * For admins: hands over to whoever {@code typed} means, or says who it could mean.
     *
     * @param player the player it reads as, by name or id, or null
     */
    public String handOver(
            PlayerId admin,
            String which,
            String typed,
            @Nullable PlayerId player,
            String playerName,
            List<Group> groups) {
        if (typed.equalsIgnoreCase("nobody")) {
            return handOver(admin, which, IndividualsApi.Recipient.nobody(), typed);
        }
        List<Group> called = called(typed, groups);
        // Any UUID reads as a player, so a group's own id has to win.
        PlayerId meant = called.size() == 1 && called.get(0).id().equals(typed) ? null : player;
        if (meant != null && called.isEmpty()) {
            return handOver(admin, which, IndividualsApi.Recipient.player(meant), playerName);
        }
        if (meant == null && called.size() == 1) {
            Group into = called.get(0);
            return handOver(admin, which, IndividualsApi.Recipient.group(into.id()), into.name());
        }
        return called.isEmpty()
                ? say(
                        admin,
                        Text.key("helixcore.creature.no_recipient", "There is no player or group called {name}.")
                                .with("name", typed))
                : several(admin, typed, meant, playerName, called);
    }

    private static List<Group> called(String typed, List<Group> groups) {
        List<Group> byId = groups.stream().filter(one -> one.id().equals(typed)).toList();
        return byId.isEmpty()
                ? groups.stream().filter(one -> one.isCalled(typed)).toList()
                : byId;
    }

    private String several(
            PlayerId reader, String typed, @Nullable PlayerId player, String playerName, List<Group> groups) {
        List<String> found = new ArrayList<>();
        if (player != null) {
            found.add(say(
                    reader,
                    Text.key("helixcore.creature.which_player", "the player {name}, id {id}")
                            .with("name", playerName, "id", player.value().toString())));
        }
        groups.forEach(one -> found.add(say(
                reader,
                Text.key("helixcore.creature.which_group", "the group {name}, id {id}")
                        .with("name", one.name(), "id", one.id()))));
        return say(
                reader,
                Text.key(
                                "helixcore.creature.which_one",
                                "More than one is called {name}: {list}. Use the command again with one of these ids.")
                        .with("name", typed, "list", String.join("; ", found)));
    }

    /** For admins: hands over a creature that no player owns, on the second use. */
    public String handOver(PlayerId admin, String which, IndividualsApi.Recipient to, String toName) {
        List<Individual> movable = summons.all().stream()
                .filter(one -> one.isAdopted() && one.owner() == null && one.camp() == null)
                .toList();
        return among(admin, movable, which, found -> {
            Text asks = to.groupId() != null
                    ? Text.key("helixcore.creature.hand_group", "Give {name} to the group {to}?")
                    : to.player() != null
                            ? Text.key("helixcore.creature.give_warning", "Give {name} to the player {to}?")
                            : Text.key("helixcore.creature.hand_nobody", "Make {name} nobody's?");
            String warning = say(admin, asks.with("name", shown(admin, found), "to", toName));
            return twice(admin, "hand " + found.id() + " " + to, warning, () -> {
                Result<Individual> done = summons.give(found.id(), to);
                if (done.isSuccess()) {
                    log.accept("Admin " + admin.value() + " gave creature " + found.id() + " to " + toName);
                }
                return answer(
                        admin,
                        done,
                        one -> Text.key("helixcore.creature.handed", "{name} was given to {to}.")
                                .with("name", shown(admin, one), "to", toName));
            });
        });
    }

    public String offeredNotice(PlayerId to, String by, Individual creature) {
        return say(
                to,
                Text.key("helixcore.creature.offered", "{player} offers {creature}. Accept on the Summons tab.")
                        .with("player", by, "creature", shown(to, creature)));
    }

    /** For admins: what releasing an ownerless creature does. */
    public String unownedWarning(PlayerId admin, Individual found) {
        return say(
                admin,
                Text.key(
                                "helixcore.creature.release_unowned",
                                "Releasing {name} deletes its record for good. The {kind} stays wild if it is loaded; its level and memory are not given back if it is not.")
                        .with("name", shown(admin, found), "kind", kind(admin, found)));
    }

    /** For admins: releases an ownerless creature on the second use. */
    public String releaseUnowned(PlayerId admin, String which) {
        return with(admin, null, which, found -> {
            String warning = unownedWarning(admin, found);
            return twice(admin, "unowned " + found.id(), warning, () -> freed(admin, found));
        });
    }

    /** For the hub, which has asked twice. */
    public String releaseUnownedShown(PlayerId admin, String which, String shown) {
        return with(admin, null, which, found -> {
            String warning = unownedWarning(admin, found);
            return warning.equals(shown) ? freed(admin, found) : warning;
        });
    }

    private String freed(PlayerId admin, Individual found) {
        Result<Individual> done = summons.releaseUnowned(found.id());
        if (done.isSuccess()) {
            log.accept("Admin " + admin.value() + " released the ownerless creature " + found.id());
        }
        return answer(
                admin,
                done,
                one -> Text.key("helixcore.creature.released", "{name} is released.")
                        .with("name", shown(admin, one)));
    }

    private String again(PlayerId player) {
        return say(
                player,
                Text.key("helixcore.creature.again", "Use the command again within {seconds} seconds to do it.")
                        .with("seconds", CONFIRM_SECONDS));
    }

    // Does it if the same thing was asked a moment ago, else says what it will do.
    private String twice(PlayerId player, String what, String warning, Supplier<String> then) {
        long now = clock.instant().getEpochSecond();
        Asked before = asked.remove(player);
        if (before == null || !before.what().equals(what) || now > before.until()) {
            asked.put(player, new Asked(what, now + CONFIRM_SECONDS));
            return warning + " " + again(player);
        }
        return then.get();
    }

    // Their own, and those of their groups.
    public String with(PlayerId player, String which, Function<Individual, String> then) {
        return among(player, summons.reachable(player), which, then);
    }

    // The one creature of the owner that is meant, by name, id or the start of its id.
    private String with(PlayerId asking, PlayerId owner, String which, Function<Individual, String> then) {
        List<Individual> theirs = owner != null
                ? summons.of(owner)
                : summons.all().stream().filter(Individual::unowned).toList();
        return among(asking, theirs, which, then);
    }

    private String among(PlayerId asking, List<Individual> theirs, String which, Function<Individual, String> then) {
        String wanted = which.strip();
        List<Individual> found = meant(theirs, wanted);
        // As typed first: only when nothing is called that are single quotes taken as quoting.
        if (found.isEmpty() && wanted.length() > 2 && wanted.startsWith("'") && wanted.endsWith("'")) {
            found = meant(theirs, wanted.substring(1, wanted.length() - 1));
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

    private static List<Individual> meant(List<Individual> theirs, String wanted) {
        return theirs.stream()
                .filter(one -> wanted.equalsIgnoreCase(one.name())
                        // The label of one without a name ends in the start of its id.
                        || one.name() == null
                                && wanted.endsWith(" " + one.id().toString().substring(0, SHORT_ID))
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

    // What to call it: its name, else its kind; an adopted one without a name gets the start of its id too.
    public String shown(PlayerId player, Individual one) {
        if (one.name() != null) {
            return one.name();
        }
        return one.isAdopted()
                ? kind(player, one) + " " + one.id().toString().substring(0, SHORT_ID)
                : kind(player, one);
    }

    // The game's own name for a role, and the role's id where it has none.
    private String role(PlayerId player, String role) {
        return say(player, Text.key("server.npcRoles." + role + ".name", role));
    }

    public String kind(PlayerId player, Individual one) {
        var registered = summons.kindOf(one);
        if (registered.isPresent()) {
            return say(player, registered.get().name());
        }
        if (one.isAdopted()) {
            return role(player, one.role());
        }
        return summons.registered().stream()
                .filter(summon -> summon.id().equals(one.summonId()))
                .map(Summon::name)
                .findFirst()
                .orElse(one.summonId());
    }
}
