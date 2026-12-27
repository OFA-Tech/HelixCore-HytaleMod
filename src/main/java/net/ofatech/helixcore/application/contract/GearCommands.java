package net.ofatech.helixcore.application.contract;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.summon.NameCommands;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.ports.IndividualStore;

/** What the hx-gear-* commands do: list, give, take and collect creature gear. */
public final class GearCommands {

    private final NameCommands names;
    private final GearMoves gear;
    private final IndividualStore individuals;
    private final Clock clock;
    private final BiConsumer<PlayerId, String> later;
    // The gear list each player was last shown for a creature by /hx-gear-list, so take-by-number names an item.
    private final Map<PlayerId, Map<UUID, List<Stored>>> shown = new java.util.concurrent.ConcurrentHashMap<>();
    // The gear list each player last saw on a hub card for a creature, kept separate from the command's list so a
    // redraw cannot change what an already shown button means.
    private final Map<PlayerId, Map<UUID, List<Stored>>> shownHub = new java.util.concurrent.ConcurrentHashMap<>();
    // What each player last saw as collectable waiting gear, kept for 10 seconds so that redrawing the page does not
    // read the files again. Dropped after that player's collect finishes and when the player leaves.
    private final Map<PlayerId, CachedCollectable> collectableCache = new java.util.concurrent.ConcurrentHashMap<>();

    private record CachedCollectable(List<Waiting> cards, Instant refreshedAt) {}

    public GearCommands(
            NameCommands names,
            GearMoves gear,
            IndividualStore individuals,
            Clock clock,
            BiConsumer<PlayerId, String> later) {
        this.names = names;
        this.gear = gear;
        this.individuals = individuals;
        this.clock = clock;
        this.later = later;
    }

    /** Whether gear may be given on this server. */
    public boolean gearOn() {
        return gear.gearOn();
    }

    /** Drops what is remembered for a player who left. */
    public void forget(PlayerId player) {
        shown.remove(player);
        shownHub.remove(player);
        collectableCache.remove(player);
    }

    /** Lists what a creature keeps as gear, and remembers it so take-by-number names an item. */
    public String list(PlayerId player, String name) {
        return names.with(player, name, found -> {
            // Members see a group's creature by name, but its gear is only for who may keep gear on it.
            Result<List<Stored>> kept = gear.gear(player, found.id());
            if (!kept.isSuccess()) {
                return Refusals.said(player, kept.error());
            }
            List<Stored> items = kept.value();
            shown.computeIfAbsent(player, p -> new java.util.concurrent.ConcurrentHashMap<>())
                    .put(found.id(), items);
            String shown = names.shown(player, found);
            if (items.isEmpty()) {
                return Refusals.said(
                        player,
                        Text.key("helixcore.gear.list_empty", "{name} keeps no gear.")
                                .with("name", shown));
            }
            return Refusals.said(
                    player,
                    Text.key("helixcore.gear.list", "{name} keeps: {items}.")
                            .with("name", shown, "items", String.join(", ", itemIds(items))));
        });
    }

    /** The items a creature keeps as gear. The caller shows it only to who may act on the creature. */
    public Result<List<Stored>> gear(UUID creatureId) {
        return gear.gear(creatureId);
    }

    /** The ended creatures whose waiting gear this player may collect, by id. */
    public Set<UUID> collectable(PlayerId player) {
        return gear.collectable(player);
    }

    /** The ended creatures whose waiting gear this player may collect, with the name each reads as. */
    public List<Waiting> collectableCards(PlayerId player) {
        Instant now = clock.instant();
        CachedCollectable cached = collectableCache.get(player);
        if (cached != null && now.isBefore(cached.refreshedAt().plusSeconds(10))) {
            return cached.cards();
        }
        List<Waiting> cards = collectableCardsFresh(player);
        collectableCache.put(player, new CachedCollectable(cards, now));
        return cards;
    }

    private List<Waiting> collectableCardsFresh(PlayerId player) {
        Set<UUID> waiting = gear.collectable(player);
        List<Waiting> cards = new ArrayList<>();
        for (UUID id : waiting) {
            Optional<Individual> found = individuals.find(id);
            if (found.isEmpty()) {
                continue;
            }
            cards.add(new Waiting(id, names.shown(player, found.get())));
        }
        return cards;
    }

    /** One ended creature whose waiting gear a player may collect. */
    public record Waiting(UUID id, String name) {}

    /** Gives the item in the player's hand to the creature's record. Waits for the player's world. */
    public String give(PlayerId player, String name) {
        return names.with(player, name, found -> given(player, found));
    }

    private String given(PlayerId player, Individual one) {
        return soon(
                player,
                gear.giveHeld(player, one.id()),
                moved -> moved
                        ? Text.key("helixcore.gear.given", "{name} now keeps the item you were holding.")
                                .with("name", names.shown(player, one))
                        : Text.key("helixcore.gear.not_given", "Nothing moved. Hold the item and try again."));
    }

    private Text taken(PlayerId player, Individual one, Stored item, boolean moved) {
        Text text = moved
                ? Text.key("helixcore.gear.taken", "{name} gives back {item}.")
                : Text.key("helixcore.gear.not_taken", "{item} stays with {name}: your bag could not take it.");
        return text.with("name", names.shown(player, one), "item", item.itemId());
    }

    /** Gives the item in the player's hand to the creature looked up by id. Waits for the player's world. */
    public String giveById(PlayerId player, UUID creatureId) {
        if (creatureId == null) {
            return Refusals.said(
                    player, Text.key("helixcore.refusal.gear_unknown_creature", "There is no such creature."));
        }
        Optional<Individual> found = individuals.find(creatureId);
        if (found.isEmpty()) {
            return Refusals.said(
                    player, Text.key("helixcore.refusal.gear_unknown_creature", "There is no such creature."));
        }
        return given(player, found.get());
    }

    /** Takes one item back from the creature's record, by the item itself. Waits for the player's world. */
    public String takeByItem(PlayerId player, UUID creatureId, Stored item) {
        Optional<Individual> found = individuals.find(creatureId);
        if (found.isEmpty()) {
            return Refusals.said(
                    player, Text.key("helixcore.refusal.gear_unknown_creature", "There is no such creature."));
        }
        Individual one = found.get();
        return soon(player, gear.take(player, one.id(), item), moved -> taken(player, one, item, moved));
    }

    /** Remembers the gear list drawn on a hub card for a creature, so take-back buttons identify the item. */
    public void shownHub(PlayerId player, UUID creatureId, List<Stored> items) {
        shownHub.computeIfAbsent(player, p -> new java.util.concurrent.ConcurrentHashMap<>())
                .put(creatureId, List.copyOf(items));
    }

    /** The item shown at this number (1-based) on this creature's last hub-card list, or null when it was not shown
     *  or the list was redrawn since. */
    public Stored shownHubItem(PlayerId player, UUID creatureId, int number) {
        List<Stored> items = shownHub.getOrDefault(player, Map.of()).get(creatureId);
        if (items == null || number < 1 || number > items.size()) {
            return null;
        }
        return items.get(number - 1);
    }

    /** Takes one item back from the creature's record, by its place in the list the player was last shown. */
    public String take(PlayerId player, String name, String number) {
        return names.with(player, name, found -> {
            List<Stored> items = shown.getOrDefault(player, Map.of()).get(found.id());
            if (items == null) {
                return Refusals.said(
                        player,
                        Text.key(
                                "helixcore.gear.list_first",
                                "List the creature's gear first, then take an item by its number."));
            }
            int index;
            try {
                index = Integer.parseInt(number) - 1;
            } catch (NumberFormatException e) {
                return Refusals.said(
                        player,
                        Text.key("helixcore.gear.bad_number", "The number must be a whole number, starting at 1."));
            }
            if (index < 0 || index >= items.size()) {
                return Refusals.said(
                        player,
                        Text.key("helixcore.gear.no_such_item", "There is no item {number} on {name}.")
                                .with("number", number, "name", names.shown(player, found)));
            }
            Stored item = items.get(index);
            return soon(player, gear.take(player, found.id(), item), moved -> taken(player, found, item, moved));
        });
    }

    /**
     * With no argument, lists the ended creatures whose waiting gear this player may collect. With a creature name,
     * collects that one's waiting gear.
     */
    public String collect(PlayerId player, String creature) {
        Set<UUID> waiting = gear.collectable(player);
        if (creature == null || creature.isBlank()) {
            if (waiting.isEmpty()) {
                return Refusals.said(
                        player,
                        Text.key("helixcore.gear.nothing_waiting", "There is nothing waiting to be collected."));
            }
            List<String> lines = new ArrayList<>();
            for (UUID id : waiting) {
                lines.add(label(player, id));
            }
            return Refusals.said(
                    player,
                    Text.key("helixcore.gear.waiting", "Waiting: {items}.").with("items", String.join(", ", lines)));
        }
        // Look the name or id up among the collectable creatures, so a disbanded group's last leader can collect.
        String wanted = creature.strip();
        List<Individual> found = new ArrayList<>();
        for (UUID id : waiting) {
            Optional<Individual> record = individuals.find(id);
            if (record.isEmpty()) {
                continue;
            }
            Individual one = record.get();
            if (matches(one, wanted)) {
                found.add(one);
            }
        }
        if (found.size() == 1) {
            Individual single = found.get(0);
            CompletableFuture<Result<Integer>> future = gear.collect(player, single.id())
                    .whenComplete((result, throwable) -> collectableCache.remove(player));
            return soon(player, future, count -> collected(player, single, count));
        }
        if (found.size() > 1) {
            return Refusals.said(
                    player,
                    Text.key(
                                    "helixcore.creature.shared_name",
                                    "More than one is called {name}. Use an id instead: {ids}.")
                            .with("name", wanted, "ids", ids(found)));
        }
        // Nothing matches among what this player may collect: say nothing about the creature.
        return Refusals.said(
                player, Text.key("helixcore.gear.nothing_waiting", "There is nothing waiting to be collected."));
    }

    private Text collected(PlayerId player, Individual one, int count) {
        // The record is gone once its last item is collected.
        int left = individuals.find(one.id()).map(now -> now.gear().size()).orElse(0);
        Text text = left == 0
                ? Text.key("helixcore.gear.collected", "Items collected from {name}: {count}.")
                : Text.key(
                        "helixcore.gear.collected_some",
                        "Items collected from {name}: {count}. {left} still waiting: your bag could not take them.");
        return text.with("name", names.shown(player, one), "count", count, "left", left);
    }

    private static boolean matches(Individual one, String wanted) {
        return wanted.equalsIgnoreCase(one.name())
                || one.name() == null
                        && wanted.endsWith(" " + one.id().toString().substring(0, 8))
                || wanted.length() >= 8 && one.id().toString().startsWith(wanted.toLowerCase(java.util.Locale.ROOT));
    }

    private static String ids(List<Individual> found) {
        return found.stream()
                .map(one -> one.id().toString().substring(0, 8))
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private String label(PlayerId player, UUID id) {
        Optional<Individual> found = individuals.find(id);
        return found.map(one -> {
                    String shown = names.shown(player, one);
                    if (shown.endsWith(" " + one.id().toString().substring(0, 8))) {
                        return shown;
                    }
                    return shown + " " + one.id().toString().substring(0, 8);
                })
                .orElse(id.toString().substring(0, 8));
    }

    private <T> String soon(
            PlayerId player, CompletableFuture<Result<T>> done, java.util.function.Function<T, Text> success) {
        CompletableFuture<String> safe = done.thenApply(result -> {
                    if (result.isSuccess()) {
                        return Refusals.said(player, success.apply(result.value()));
                    }
                    return Refusals.said(player, result.error());
                })
                .exceptionally(problem -> Refusals.said(
                        player,
                        Text.key(
                                "helixcore.refusal.gear_failed",
                                "That did not work. Look at your creatures before you try it again.")));
        if (safe.isDone()) {
            return safe.join();
        }
        safe.thenAccept(text -> later.accept(player, text));
        return Refusals.said(
                player, Text.key("helixcore.command.on_its_way", "It is on its way. The answer follows in chat."));
    }

    private static List<String> itemIds(List<Stored> items) {
        List<String> ids = new ArrayList<>();
        int number = 1;
        for (Stored item : items) {
            ids.add(number++ + ". " + item.itemId());
        }
        return ids;
    }
}
