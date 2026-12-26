package net.ofatech.helixcore.application.progress;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.ChoicesApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Departures;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.ports.StateStore;

public final class ChoiceService implements ChoicesApi {

    private static final String SOURCE = "choice:";

    private final StateStore<Choice.State> store;
    private final PowersApi powers;
    private final BiConsumer<PlayerId, String> signal;
    private final Entries<Choice> choices;
    private final Map<PlayerId, Choice.State> states = new ConcurrentHashMap<>();
    private final Departures departures = new Departures();

    /**
     * @param store where choices are saved
     * @param powers where the chosen options give what they give
     * @param signal receives {@code unlock:<id>} and {@code choice:<id>}
     */
    public ChoiceService(
            Tables tables, StateStore<Choice.State> store, PowersApi powers, BiConsumer<PlayerId, String> signal) {
        choices = new Entries<>(tables, "choices", "Classes and other choices");
        this.store = store;
        this.powers = powers;
        this.signal = signal;
    }

    @Override
    public Subscription register(String modId, int priority, Choice choice) {
        return choices.put(modId, priority, Guard.notNull(choice, "choice").id(), choice);
    }

    @Override
    public Collection<Choice> registered() {
        return List.copyOf(choices.values());
    }

    @Override
    public Result<Choice> unlock(PlayerId player, String choiceId) {
        Result<Choice> known = known(choiceId);
        boolean first = false;
        synchronized (this) {
            if (known.isSuccess() && !of(player).unlocked().contains(choiceId)) {
                save(player, of(player).withUnlocked(choiceId));
                first = true;
            }
        }
        if (first) {
            signal.accept(player, "unlock:" + choiceId);
        }
        return known;
    }

    @Override
    public Result<Choice> choose(PlayerId player, String choiceId) {
        Result<Choice> known = known(choiceId);
        if (!known.isSuccess()) {
            return known;
        }
        Choice choice = known.value();
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!choice.open() && !of(player).unlocked().contains(choice.id())) {
                    return Result.failure(Error.forbidden(
                            "Choice.Locked",
                            Text.key("helixcore.refusal.choice_locked", "You have not unlocked {name} yet.")
                                    .with("name", choice.name())));
                }
                save(player, of(player).withActive(choice.group(), choice.id()));
                give(player, choice.group());
            }
        }
        signal.accept(player, "choice:" + choice.id());
        return known;
    }

    @Override
    public void clear(PlayerId player, String group) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (of(player).active().containsKey(group)) {
                    save(player, of(player).withActive(group, null));
                    give(player, group);
                }
            }
        }
    }

    @Override
    public Choice.State of(PlayerId player) {
        return states.computeIfAbsent(Guard.notNull(player, "player"), store::load);
    }

    /** Gives a player who joined what their chosen options give. */
    public void load(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                of(player).active().forEach((group, id) -> {
                    give(player, group);
                });
            }
        }
    }

    /** Drops what is kept in memory for a player who left. */
    public void forget(PlayerId player) {
        states.remove(player);
        departures.left(player);
    }

    private Result<Choice> known(String choiceId) {
        Choice choice = choiceId == null ? null : choices.get(choiceId);
        return choice != null
                ? Result.success(choice)
                : Result.failure(Error.notFound(
                        "Choice.Unknown",
                        Text.key("helixcore.refusal.choice_unknown", "There is no option {name}.")
                                .with("name", choiceId)));
    }

    private void save(PlayerId player, Choice.State next) {
        states.put(player, next);
        store.save(player, next);
    }

    private void give(PlayerId player, String group) {
        var here = departures.stillHere(player);
        Later.run(() -> Newest.give(
                () -> {
                    if (!here.getAsBoolean()) {
                        return null; // they left
                    }
                    String active = of(player).active().get(group);
                    Choice choice = active == null ? null : choices.get(active);
                    return choice == null ? List.<Contribution>of() : choice.gives();
                },
                gives -> powers.set(player, SOURCE + group, gives),
                List.<Contribution>of()));
    }
}
