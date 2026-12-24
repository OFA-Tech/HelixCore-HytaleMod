package net.ofatech.helixcore.application.creature;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.EncountersApi;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.creature.EncounterScale;
import net.ofatech.helixcore.domain.model.world.Home;

/** Encounters in a world made of a list. */
public final class FakeEncounters implements EncountersApi {

    public final List<Running> runs = new ArrayList<>();
    /** Set it to a new future to make the world answer only when that completes. */
    public CompletableFuture<Void> world = CompletableFuture.completedFuture(null);

    @Override
    public List<String> installed() {
        return List.of("Arena", "Den");
    }

    @Override
    public CompletableFuture<Optional<UUID>> start(String encounter, Home.Spot at) {
        return world.thenApply(ready -> begin(encounter, at));
    }

    private Optional<UUID> begin(String encounter, Home.Spot at) {
        if (!installed().contains(encounter)) {
            return Optional.empty();
        }
        UUID run = new UUID(1, runs.size() + 1);
        runs.add(new Running(run, encounter, at));
        return Optional.of(run);
    }

    @Override
    public CompletableFuture<Boolean> stop(UUID run) {
        return world.thenApply(ready -> runs.removeIf(running -> running.run().equals(run)));
    }

    @Override
    public List<Running> running() {
        return List.copyOf(runs);
    }

    @Override
    public Set<PlayerId> fighters(UUID run) {
        return Set.of();
    }

    @Override
    public void onStart(Consumer<Running> listener) {}

    @Override
    public void onEnd(Consumer<Running> listener) {}

    @Override
    public void onReward(Consumer<Paid> listener) {}

    @Override
    public void onBeaten(Consumer<Beaten> listener) {}

    @Override
    public void onPhase(Consumer<Phase> listener) {}

    @Override
    public CompletableFuture<Boolean> setPhase(UUID run, String state) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Subscription scale(String modId, int priority, EncounterScale scale) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Subscription reward(String modId, int priority, EncounterReward reward) {
        throw new UnsupportedOperationException();
    }
}
