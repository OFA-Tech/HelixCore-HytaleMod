package net.ofatech.helixcore.application.action;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.RitesApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.LostRefund;
import net.ofatech.helixcore.application.Purchase;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.ability.ItemCost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Rite;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.ports.PlayerFacts;
import net.ofatech.helixcore.domain.ports.PlayerItems;

/** The rites there are, and working one. */
public final class RiteService implements RitesApi {

    private final Entries<Rite> rites;
    private final PlayerItems items;
    private final PlayerFacts facts;
    private final BiConsumer<PlayerId, List<Action>> actions;
    private final BiConsumer<PlayerId, String> signal;
    private final Clock clock;
    // "player|rite" -> the millisecond it can be worked again
    private final Map<String, Long> ready = new ConcurrentHashMap<>();
    private volatile java.util.function.Consumer<String> log = line -> {};

    /** @param log where offerings that could not be given back are written */
    public void log(java.util.function.Consumer<String> log) {
        this.log = log;
    }

    public RiteService(
            Tables tables,
            PlayerItems items,
            PlayerFacts facts,
            BiConsumer<PlayerId, List<Action>> actions,
            BiConsumer<PlayerId, String> signal,
            Clock clock) {
        rites = new Entries<>(tables, "rites", "Rites");
        this.items = items;
        this.facts = facts;
        this.actions = actions;
        this.signal = signal;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Rite rite) {
        return rites.put(modId, priority, rite.id(), rite);
    }

    /**
     * @return whether using a block of that id can work a rite at all
     */
    public boolean centre(String blockId) {
        return rites.values().stream().anyMatch(rite -> HomeRules.named(blockId, List.of(rite.centre())));
    }

    /**
     * A player used a block that is the centre of some rite: the first rite whose pattern is drawn there is
     * worked, if the player can pay for it.
     *
     * @param blockId the block used
     * @param blocks the blocks around it
     * @return one line to tell the player; empty if the block is no rite's centre
     */
    public String use(PlayerId player, String blockId, Rite.Blocks blocks) {
        List<Rite> here = new ArrayList<>();
        for (Rite rite : rites.values()) {
            if (HomeRules.named(blockId, List.of(rite.centre()))) {
                here.add(rite);
            }
        }
        if (here.isEmpty()) {
            return "";
        }
        Rite nearest = null;
        List<String> lacking = null;
        for (Rite rite : here) {
            List<String> missing = rite.missing(blocks);
            if (missing.isEmpty()) {
                return work(player, rite);
            }
            if (lacking == null || missing.size() < lacking.size()) {
                nearest = rite;
                lacking = missing;
            }
        }
        return Refusals.said(
                player,
                Text.key("helixcore.answer.rite_needs", "{name} still needs {list}.")
                        .with("name", nearest.name(), "list", String.join(", ", lacking)));
    }

    private String work(PlayerId player, Rite rite) {
        String key = player.value() + "|" + rite.id();
        long now = clock.millis();
        Long again = ready.get(key);
        if (again != null && now < again) {
            return Refusals.said(
                    player,
                    Text.key("helixcore.answer.rite_again", "{name} can be worked again in {seconds} s.")
                            .with("name", rite.name(), "seconds", Math.max(1, (again - now) / 1000)));
        }
        if (rite.when().isPresent() && !rite.when().get().holds(player, facts)) {
            return Refusals.said(
                    player,
                    Text.key("helixcore.answer.rite_not_now", "{name} cannot be worked now.")
                            .with("name", rite.name()));
        }
        for (ItemCost offering : rite.offerings()) {
            if (items.count(player, offering.itemId()) < offering.count()) {
                return Refusals.said(
                        player,
                        Text.key("helixcore.answer.rite_asks", "{name} asks for {count} {item}.")
                                .with("name", rite.name(), "count", offering.count(), "item", offering.itemId()));
            }
        }
        if (!rite.offerings().isEmpty() && !items.takeAll(player, rite.offerings())) {
            ItemCost first = rite.offerings().getFirst();
            return Refusals.said(
                    player,
                    Text.key("helixcore.answer.rite_asks", "{name} asks for {count} {item}.")
                            .with("name", rite.name(), "count", first.count(), "item", first.itemId()));
        }
        Long rests = rite.cooldown().isZero() ? null : now + rite.cooldown().toMillis();
        if (rests != null) {
            ready.put(key, rests);
        }
        Purchase.during(
                () -> {
                    if (rests != null) {
                        ready.remove(key, rests);
                    }
                    LostRefund.giveBack(items, player, rite.offerings(), "the rite " + rite.id(), log);
                },
                () -> signal.accept(player, "rite:" + rite.id()),
                () -> actions.accept(player, rite.actions()));
        return Refusals.said(
                player,
                Text.key("helixcore.answer.you_work", "You work {name}.").with("name", rite.name()));
    }
}
