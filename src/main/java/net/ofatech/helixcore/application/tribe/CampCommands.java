package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TribeRank;
import net.ofatech.helixcore.domain.ports.CampStore;

/** What the tribe commands do, and what they answer. */
public final class CampCommands {

    private final CampDriver driver;
    private final CampAdmin admin;
    private final CampStore camps;
    private final Ranks ranks;
    private volatile BiFunction<PlayerId, Text, String> words = (player, text) -> text.fallbackText();
    // What each admin was last shown, in the order of the numbers: a number keeps its meaning when a camp changes.
    private final Map<PlayerId, List<Shown>> shown = new ConcurrentHashMap<>();

    private record Shown(UUID camp, List<UUID> members) {}

    public CampCommands(CampDriver driver, CampAdmin admin, CampStore camps, Ranks ranks) {
        this.driver = driver;
        this.admin = admin;
        this.camps = camps;
        this.ranks = ranks;
    }

    public void words(BiFunction<PlayerId, Text, String> translator) {
        words = translator;
    }

    /** Lists every camp and its members with numbers. */
    public String list(PlayerId by) {
        if (!camps.readable()) {
            return say(by, Text.key("helixcore.tribe.unreadable", "The camps cannot be read; see the server log."));
        }
        List<Camp> all = camps.load();
        shown.put(
                by,
                all.stream()
                        .map(camp -> new Shown(
                                camp.id(),
                                camp.members().stream().map(Member::id).toList()))
                        .toList());
        if (all.isEmpty()) {
            return say(by, Text.key("helixcore.tribe.none", "There are no camps."));
        }
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            Camp camp = all.get(i);
            Text state = switch (camp.state()) {
                case FOUNDING -> Text.key("helixcore.tribe.state_founding", "being founded");
                case RUNNING -> Text.key("helixcore.tribe.state_running", "running");
                case STOPPED -> Text.key("helixcore.tribe.state_stopped", "stopped");
                case REMOVING -> Text.key("helixcore.tribe.state_removing", "being removed");
            };
            StringBuilder members = new StringBuilder();
            for (int m = 0; m < camp.members().size(); m++) {
                members.append(m == 0 ? "" : ", ")
                        .append(m + 1)
                        .append(' ')
                        .append(rankName(by, camp.members().get(m).rank()));
            }
            list.append(i == 0 ? "" : "\n")
                    .append(say(
                            by,
                            Text.key(
                                            "helixcore.tribe.row",
                                            "{number}. Camp at {x}, {y}, {z} in {world}: {state}. {members}")
                                    .with(
                                            "number", i + 1,
                                            "x", camp.centre().x(),
                                            "y", camp.centre().y(),
                                            "z", camp.centre().z(),
                                            "world", camp.centre().world(),
                                            "state", say(by, state),
                                            "members", members.toString())));
        }
        return list.toString();
    }

    public String stop(PlayerId by, String number) {
        return numbered(
                by,
                number,
                camp -> camp.state() != Camp.State.RUNNING
                        ? Text.key("helixcore.tribe.not_running", "The camp is stopped or going already.")
                        : saved(admin.stop(camp), Text.key("helixcore.tribe.stopped", "The camp is stopped.")));
    }

    public String start(PlayerId by, String number) {
        return numbered(
                by,
                number,
                camp -> camp.state() != Camp.State.STOPPED
                        ? Text.key("helixcore.tribe.not_stopped", "The camp is not stopped.")
                        : saved(admin.start(camp), Text.key("helixcore.tribe.started", "The camp goes on.")));
    }

    public String remove(PlayerId by, String number) {
        return numbered(
                by,
                number,
                camp -> camp.state() == Camp.State.REMOVING
                        ? Text.key("helixcore.tribe.removing_already", "The camp is being removed already.")
                        : saved(
                                admin.remove(camp),
                                Text.key("helixcore.tribe.removing", "The camp is being removed.")));
    }

    /** Setting a chief moves the old one down. */
    public String rank(PlayerId by, String number, String member, String rank) {
        Optional<TribeRank> wanted = ranks.ranks().stream()
                .filter(r -> r.id().equalsIgnoreCase(rank))
                .findFirst();
        List<Shown> listed = shown.getOrDefault(by, List.of());
        return numbered(
                by,
                number,
                camp -> {
                    List<UUID> members = listed.get(index(number)).members();
                    int at = index(member);
                    if (at < 0 || at >= members.size()) {
                        return Text.key("helixcore.tribe.no_member", "That camp has no member with that number.");
                    }
                    UUID chosen = members.get(at);
                    if (camp.members().stream().noneMatch(m -> m.id().equals(chosen))) {
                        return Text.key("helixcore.tribe.member_gone", "That member is gone; list the camps again.");
                    }
                    if (wanted.isEmpty()) {
                        return Text.key("helixcore.tribe.no_rank", "There is no rank {name}. Ranks: {ranks}.")
                                .with(
                                        "name",
                                        rank,
                                        "ranks",
                                        ranks.ranks().stream()
                                                .map(TribeRank::id)
                                                .collect(Collectors.joining(", ")));
                    }
                    Camp next = camp.settled(
                            ranks.set(camp.members(), chosen, wanted.get().id()), camp.plants());
                    return saved(
                            camps.save(next) ? Optional.of(next) : Optional.empty(),
                            Text.key("helixcore.tribe.ranked", "That member is now {rank}.")
                                    .with("rank", say(by, wanted.get().name())));
                },
                listed);
    }

    private String numbered(PlayerId by, String number, Function<Camp, Text> action) {
        return numbered(by, number, action, shown.getOrDefault(by, List.of()));
    }

    private String numbered(PlayerId by, String number, Function<Camp, Text> action, List<Shown> listed) {
        int at = index(number);
        if (at < 0 || at >= listed.size()) {
            return say(by, Text.key("helixcore.tribe.no_number", "No camp has that number; list the camps again."));
        }
        return say(
                by,
                driver.change(listed.get(at).camp(), action)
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

    private String rankName(PlayerId by, String id) {
        return ranks.ranks().stream()
                .filter(rank -> rank.id().equals(id))
                .findFirst()
                .map(rank -> say(by, rank.name()))
                .orElse(id);
    }

    private String say(PlayerId by, Text text) {
        return words.apply(by, text);
    }
}
