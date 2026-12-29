package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.FoundingAnswer;
import net.ofatech.helixcore.domain.model.tribe.Growth;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TribeRank;
import net.ofatech.helixcore.domain.model.world.Home;
import net.ofatech.helixcore.domain.ports.CampStore;

/** What the tribe commands do, and what they answer. */
public final class CampCommands {

    private final CampDriver driver;
    private final CampAdmin admin;
    private final CampStore camps;
    private final CampKinds kinds;
    private volatile BiFunction<PlayerId, Text, String> words = (player, text) -> text.fallbackText();
    // What each admin was last shown, in the order of the numbers: a number keeps its meaning when a camp changes.
    private final Map<PlayerId, List<Shown>> shown = new ConcurrentHashMap<>();

    private record Shown(UUID camp, List<UUID> members) {}

    public CampCommands(CampDriver driver, CampAdmin admin, CampStore camps, CampKinds kinds) {
        this.driver = driver;
        this.admin = admin;
        this.camps = camps;
        this.kinds = kinds;
    }

    public void words(BiFunction<PlayerId, Text, String> translator) {
        words = translator;
    }

    /** A camp as an admin reads it. */
    public record Row(
            UUID camp,
            Camp.State state,
            int x,
            int y,
            int z,
            String line,
            List<Seat> members,
            String removal,
            boolean village) {}

    /** A member of a camp, by the name of its rank. */
    public record Seat(UUID id, String rank) {}

    /** What the Home page says of a camp. */
    public record Here(String title, String body) {}

    private static final int HERE = 16;

    /** The camp a player at this spot stands in, if any. */
    public Optional<Here> here(PlayerId player, String world, double x, double z) {
        return at(world, x, z).map(camp -> here(player, camp));
    }

    Optional<Camp> at(String world, double x, double z) {
        return camps.load().stream()
                .filter(camp -> camp.state() == Camp.State.RUNNING || camp.state() == Camp.State.STOPPED)
                .filter(camp -> !camp.village() && stands(camp, world, x, z))
                .findFirst();
    }

    static boolean stands(Camp camp, String world, double x, double z) {
        return camp.centre().world().equals(world)
                && Math.abs(x - camp.centre().x()) <= HERE
                && Math.abs(z - camp.centre().z()) <= HERE;
    }

    /** Asks for a camp of a kind where the admin stands; how it went is told later. */
    public String found(
            PlayerId admin,
            String kind,
            Optional<Home.Spot> at,
            Founding founding,
            BiConsumer<PlayerId, String> later) {
        String asked = kind.isBlank() ? CampKinds.TRORK : kind.strip();
        if (!kinds.has(asked)) {
            return say(
                    admin,
                    Text.key("helixcore.tribe.found_kind", "There is no kind of camp {kind}.")
                            .with("kind", asked));
        }
        if (at.isEmpty()) {
            return say(admin, Text.key("helixcore.tribe.found_nowhere", "You are in no world."));
        }
        Home.Spot spot = at.get();
        boolean taken = founding.foundNear(
                asked, spot.world(), (int) Math.floor(spot.x()), (int) Math.floor(spot.z()), (result, settled) -> {
                    later.accept(
                            admin,
                            say(
                                    admin,
                                    result == FoundingAnswer.FOUNDED && !asked.equals(CampKinds.TRORK)
                                            ? Text.key("helixcore.tribe.found_done_other", "A camp now stands there.")
                                            : said(result)));
                    if (settled != null) {
                        later.accept(
                                admin,
                                say(
                                        admin,
                                        Text.key("helixcore.tribe.found_at", "It is at {x} {y} {z}.")
                                                .with("x", settled.x())
                                                .with("y", settled.y())
                                                .with("z", settled.z())));
                    }
                });
        return say(
                admin,
                taken
                        ? Text.key("helixcore.tribe.found_looking", "Looking at the land here. The answer will follow.")
                        : Text.key(
                                "helixcore.tribe.found_busy",
                                "The last place asked for in this world is still being looked at."));
    }

    private static Text said(FoundingAnswer result) {
        return switch (result) {
            case FOUNDED -> Text.key("helixcore.tribe.found_done", "A Trork camp now stands there.");
            case PROGRESS_STOPPED ->
                Text.key("helixcore.tribe.found_stopped", "Tribe progress is stopped on this server.");
            case WORLD -> Text.key("helixcore.tribe.found_world", "Camps are not allowed in this world.");
            case SPAWN -> Text.key("helixcore.tribe.found_spawn", "Too close to the world spawn.");
            case LIMIT -> Text.key("helixcore.tribe.found_limit", "The server already has as many camps as it allows.");
            case NEAR_CAMP -> Text.key("helixcore.tribe.found_near", "Another camp is too close.");
            case WATER -> Text.key("helixcore.tribe.found_water", "There is water where the huts would go.");
            case SOIL -> Text.key("helixcore.tribe.found_soil", "The ground for the huts is not all natural soil.");
            case FLAT -> Text.key("helixcore.tribe.found_flat", "The ground for the huts is not flat.");
            case TREES -> Text.key("helixcore.tribe.found_trees", "Not enough trees nearby.");
            case CLAIM -> Text.key("helixcore.tribe.found_claim", "A claim or a home is too close.");
            case CREATURES ->
                Text.key("helixcore.tribe.found_creatures", "The server has no room for that many creatures.");
            case REFUSED -> Text.key("helixcore.tribe.found_refused", "Another mod does not allow a camp here.");
            case CHECK_FAILED ->
                Text.key("helixcore.tribe.found_check_failed", "Another mod's check failed. The server log says more.");
            case KIND_GONE -> Text.key("helixcore.tribe.dormant", "That camp's mod is not loaded.");
            case UNREADABLE ->
                Text.key("helixcore.tribe.found_unreadable", "The land or claims around could not be read. Try again.");
            case NOT_SAVED ->
                Text.key("helixcore.tribe.found_not_saved", "The camp could not be saved. The server log says more.");
        };
    }

    /** For a card let through just before the camp ended or the player left. */
    Here left(PlayerId player) {
        return new Here(
                say(player, Text.key("helixcore.tribe.here_gone_title", "Camp")),
                say(player, Text.key("helixcore.tribe.here_gone", "You are no longer in a camp.")));
    }

    Here here(PlayerId player, Camp camp) {
        List<Seat> seats = row(player, camp).members();
        String store = camp.store().isEmpty()
                ? say(player, Text.key("helixcore.tribe.store_empty", "empty"))
                : camp.store().entrySet().stream()
                        .map(item -> item.getValue() + " " + item.getKey().replace('_', ' '))
                        .sorted()
                        .collect(Collectors.joining(", "));
        String body = say(
                player,
                Text.key("helixcore.tribe.here", "Members: {members}. Store: {store}. Huts: {huts} built.")
                        .with(
                                "members",
                                        IntStream.range(0, seats.size())
                                                .mapToObj(m -> (m + 1) + " "
                                                        + seats.get(m).rank())
                                                .collect(Collectors.joining(", ")),
                                "store", store,
                                "huts",
                                        camp.huts().stream()
                                                .filter(Hut::finished)
                                                .count()));
        for (Hut hut : camp.huts()) {
            if (!hut.finished()) {
                body += " "
                        + say(
                                player,
                                Text.key("helixcore.tribe.here_building", "Building: layer {layer} of {layers}.")
                                        .with("layer", hut.done() + 1, "layers", hut.layers()));
            }
        }
        double knowledge = camp.growth().knowledge();
        var next = driver.looks().designs(camp.race()).stream()
                .filter(design -> design.knowledge() > knowledge)
                .findFirst();
        // A camp that has learnt nothing and never will is told nothing about it.
        if (knowledge >= 1 || next.isPresent()) {
            body += " "
                    + say(
                            player,
                            Text.key("helixcore.tribe.here_knowledge", "Knowledge: {knowledge}.")
                                    .with("knowledge", (long) knowledge));
        }
        if (next.isPresent()) {
            body += " "
                    + say(
                            player,
                            Text.key("helixcore.tribe.here_next", "A bigger hut at {knowledge}.")
                                    .with("knowledge", (long)
                                            Math.ceil(next.get().knowledge())));
        }
        if (knowledge >= 1 || next.isPresent()) {
            body += " " + learnt(player, camp);
        }
        Optional<Member> forager = driver.forager(camp.id());
        if (forager.isPresent()) {
            body += " "
                    + say(
                            player,
                            Text.key("helixcore.tribe.here_forager", "Forager: {forager}.")
                                    .with(
                                            "forager",
                                            rankName(
                                                    player,
                                                    camp.kind(),
                                                    forager.get().rank())));
        }
        return new Here(
                say(
                        player,
                        Text.key("helixcore.tribe.here_title", "{kind} camp")
                                .with("kind", kindName(player, camp.kind()))),
                body);
    }

    /** Every camp, as this admin reads it. */
    public List<Row> rows(PlayerId by) {
        return camps.load().stream().map(camp -> row(by, camp)).toList();
    }

    /** Why there is nothing to list; empty if there is. */
    public Optional<String> nothing(PlayerId by) {
        if (!camps.readable()) {
            return Optional.of(
                    say(by, Text.key("helixcore.tribe.unreadable", "The camps cannot be read; see the server log.")));
        }
        return camps.load().isEmpty()
                ? Optional.of(say(by, Text.key("helixcore.tribe.none", "There are no camps.")))
                : Optional.empty();
    }

    /** Lists every camp and its members with numbers. */
    public String list(PlayerId by) {
        Optional<String> nothing = nothing(by);
        List<Row> rows = camps.readable() ? rows(by) : List.of();
        shown.put(
                by,
                rows.stream()
                        .map(row -> new Shown(
                                row.camp(), row.members().stream().map(Seat::id).toList()))
                        .toList());
        if (nothing.isPresent()) {
            return nothing.get();
        }
        return IntStream.range(0, rows.size())
                .mapToObj(i -> say(
                        by,
                        Text.key("helixcore.tribe.numbered", "{number}. Camp at {x}, {y}, {z} {camp}")
                                .with(
                                        "number", i + 1,
                                        "x", rows.get(i).x(),
                                        "y", rows.get(i).y(),
                                        "z", rows.get(i).z(),
                                        "camp", rows.get(i).line())))
                .collect(Collectors.joining("\n"));
    }

    private Row row(PlayerId by, Camp camp) {
        Text state = switch (camp.state()) {
            case FOUNDING -> Text.key("helixcore.tribe.state_founding", "being founded");
            case RUNNING -> Text.key("helixcore.tribe.state_running", "running");
            case STOPPED -> Text.key("helixcore.tribe.state_stopped", "stopped");
            case REMOVING -> Text.key("helixcore.tribe.state_removing", "being removed");
        };
        List<Seat> seats = camp.members().stream()
                .map(member -> new Seat(member.id(), rankName(by, camp.kind(), member.rank())))
                .toList();
        String line = say(
                by,
                camp.village()
                        ? Text.key("helixcore.tribe.line_village", "in {world}: a village of the game.")
                                .with("world", camp.centre().world())
                        : Text.key("helixcore.tribe.line", "in {world}: {state}. {members}")
                                .with(
                                        "world", camp.centre().world(),
                                        "state", say(by, state),
                                        "members",
                                                IntStream.range(0, seats.size())
                                                        .mapToObj(m -> (m + 1) + " "
                                                                + seats.get(m).rank())
                                                        .collect(Collectors.joining(", "))));
        return new Row(
                camp.id(),
                camp.state(),
                camp.centre().x(),
                camp.centre().y(),
                camp.centre().z(),
                line,
                seats,
                say(by, removal(by, camp)),
                camp.village());
    }

    public String stop(PlayerId by, String number) {
        return numbered(by, number, shownCamp -> stop(by, shownCamp.camp()));
    }

    public String start(PlayerId by, String number) {
        return numbered(by, number, shownCamp -> start(by, shownCamp.camp()));
    }

    public String remove(PlayerId by, String number) {
        return numbered(by, number, shownCamp -> remove(by, shownCamp.camp()));
    }

    /** Ends a camp's tie to a group, whichever group that is. */
    public String untie(PlayerId by, String number) {
        return numbered(
                by,
                number,
                shownCamp -> changed(by, shownCamp.camp(), camp -> {
                    if (camp.tie() == null) {
                        return Text.key("helixcore.tribe.tie_not", "No group has befriended that camp.");
                    }
                    Camp next = camp.tied(null);
                    return saved(
                            camps.save(next) ? Optional.of(next) : Optional.empty(),
                            Text.key("helixcore.tribe.untied", "That camp has no group now."));
                }));
    }

    public String rank(PlayerId by, String number, String member, String rank) {
        return numbered(by, number, shownCamp -> {
            int at = index(member);
            return at < 0 || at >= shownCamp.members().size()
                    ? say(by, Text.key("helixcore.tribe.no_member", "That camp has no member with that number."))
                    : rank(by, shownCamp.camp(), shownCamp.members().get(at), rank);
        });
    }

    public String stop(PlayerId by, UUID id) {
        return changed(
                by,
                id,
                camp -> camp.village()
                        ? gamesOwn()
                        : camp.state() != Camp.State.RUNNING
                                ? Text.key("helixcore.tribe.not_running", "The camp is stopped or going already.")
                                : saved(admin.stop(camp), Text.key("helixcore.tribe.stopped", "The camp is stopped.")));
    }

    public String start(PlayerId by, UUID id) {
        return changed(
                by,
                id,
                camp -> camp.village()
                        ? gamesOwn()
                        : camp.state() != Camp.State.STOPPED
                                ? Text.key("helixcore.tribe.not_stopped", "The camp is not stopped.")
                                : saved(admin.start(camp), Text.key("helixcore.tribe.started", "The camp goes on.")));
    }

    public String remove(PlayerId by, UUID id) {
        return changed(
                by,
                id,
                camp -> camp.village()
                        ? gamesOwn()
                        : camp.state() == Camp.State.REMOVING
                                ? Text.key("helixcore.tribe.removing_already", "The camp is being removed already.")
                                : saved(
                                        admin.remove(camp),
                                        Text.key("helixcore.tribe.removing", "The camp is being removed.")));
    }

    /** Setting a chief moves the old one down. */
    public String rank(PlayerId by, UUID id, UUID member, String rank) {
        return changed(by, id, camp -> {
            if (!kinds.has(camp.kind())) {
                return Text.key("helixcore.tribe.dormant", "That camp's mod is not loaded.");
            }
            Ranks ranks = kinds.ranks(camp.kind());
            Optional<TribeRank> wanted = ranks.ranks().stream()
                    .filter(r -> r.id().equalsIgnoreCase(rank))
                    .findFirst();
            if (camp.members().stream().noneMatch(m -> m.id().equals(member))) {
                return Text.key("helixcore.tribe.member_gone", "That member is gone; list the camps again.");
            }
            if (wanted.isEmpty()) {
                return Text.key("helixcore.tribe.no_rank", "There is no rank {name}. Ranks: {ranks}.")
                        .with(
                                "name",
                                rank,
                                "ranks",
                                ranks.ranks().stream().map(TribeRank::id).collect(Collectors.joining(", ")));
            }
            Camp next =
                    camp.settled(ranks.set(camp.members(), member, wanted.get().id()), camp.plants());
            return saved(
                    camps.save(next) ? Optional.of(next) : Optional.empty(),
                    Text.key("helixcore.tribe.ranked", "That member is now {rank}.")
                            .with("rank", say(by, wanted.get().name())));
        });
    }

    /** What removing the camp shown under this number would delete; empty if there is none to remove. */
    public Optional<Text> removalWarning(PlayerId by, String number) {
        List<Shown> listed = shown.getOrDefault(by, List.of());
        int at = index(number);
        if (at < 0 || at >= listed.size()) {
            return Optional.empty();
        }
        UUID id = listed.get(at).camp();
        return camps.load().stream()
                .filter(camp -> camp.id().equals(id))
                .filter(camp -> camp.state() == Camp.State.RUNNING || camp.state() == Camp.State.STOPPED)
                .filter(camp -> !camp.village())
                .findFirst()
                .map(camp -> removal(by, camp));
    }

    private static Text gamesOwn() {
        return Text.key(
                "helixcore.tribe.village_games",
                "That village is the game's own. The setting 'Native villages are camps' decides whether such villages are recorded.");
    }

    private Text removal(PlayerId by, Camp camp) {
        return Text.key(
                        "helixcore.tribe.remove_warning",
                        "Remove the {kind} camp at {x} {y} {z}? Its members ({n}), what they remember and its store are deleted for good. Its huts stay as blocks.")
                .with(
                        "kind", kindName(by, camp.kind()),
                        "x", camp.centre().x(),
                        "y", camp.centre().y(),
                        "z", camp.centre().z(),
                        "n", camp.members().size());
    }

    String kindName(PlayerId by, String kind) {
        return kinds.named(kind).map(race -> say(by, race.nameText())).orElseGet(() -> name(kind));
    }

    private static String name(String kind) {
        String id = kind.substring(kind.lastIndexOf(':') + 1);
        return Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }

    private String numbered(PlayerId by, String number, Function<Shown, String> action) {
        List<Shown> listed = shown.getOrDefault(by, List.of());
        int at = index(number);
        return at < 0 || at >= listed.size()
                ? say(by, Text.key("helixcore.tribe.no_number", "No camp has that number; list the camps again."))
                : action.apply(listed.get(at));
    }

    private String changed(PlayerId by, UUID id, Function<Camp, Text> action) {
        return say(
                by,
                driver.change(id, action)
                        .orElseGet(() -> Text.key("helixcore.tribe.gone", "That camp is not there to change.")));
    }

    private static int index(String number) {
        try {
            return Integer.parseInt(number) - 1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Text saved(Optional<Camp> camp, Text done) {
        return camp.isPresent() ? done : Text.key("helixcore.tribe.unsaved", "That could not be saved; try again.");
    }

    private String rankName(PlayerId by, String kind, String id) {
        return kinds.ranks(kind).ranks().stream()
                .filter(rank -> rank.id().equals(id))
                .findFirst()
                .map(rank -> say(by, rank.name()))
                .orElse(id);
    }

    private String learnt(PlayerId player, Camp camp) {
        Growth growth = camp.growth();
        if (growth.knowledge() < Growth.KNOWS_STORES) {
            return say(
                    player,
                    Text.key(
                                    "helixcore.tribe.here_stores_at",
                                    "At {knowledge} knowledge a new member costs {berries} berries.")
                            .with("knowledge", Growth.KNOWS_STORES, "berries", Growth.FOOD_FOR_MEMBER_STORED));
        }
        String stores = say(
                player,
                Text.key("helixcore.tribe.here_stores", "A new member costs {berries} berries.")
                        .with("berries", Growth.FOOD_FOR_MEMBER_STORED));
        // A pack's ranks may have no rank that could take the extra warrior.
        Ranks ranks = growth.town() ? kinds.ranks(camp.kind()).town() : kinds.ranks(camp.kind());
        if (ranks.drilled().equals(ranks)) {
            return stores;
        }
        Text drill = growth.drilled()
                ? Text.key("helixcore.tribe.here_drilled", "It has one more warrior place.")
                : Text.key("helixcore.tribe.here_drill_at", "At {knowledge}, one more warrior.")
                        .with("knowledge", Growth.KNOWS_DRILL);
        return stores + " " + say(player, drill);
    }

    String say(PlayerId by, Text text) {
        return words.apply(by, text);
    }
}
