package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.Test;

class PlayerValuesTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, String> saved = new HashMap<>();
    private final List<PlayerId> refused = new ArrayList<>();
    private final List<PlayerId> unread = new ArrayList<>();
    private boolean copiesFail;
    private final java.util.Set<String> newer = new java.util.HashSet<>();
    private Save.State refusing = Save.State.NEWER;

    private final PlayerValues data = new PlayerValues(
            (player, key) -> new Save() {
                @Override
                public Optional<String> read() {
                    return Optional.ofNullable(saved.get(key));
                }

                @Override
                public Result<Void> write(String json) {
                    if (copiesFail && key.contains(".broken")) {
                        return Result.failure(Error.conflict("Save.Failed", "full"));
                    }
                    saved.put(key, json);
                    return Result.success(null);
                }

                @Override
                public Result<Void> flush() {
                    return Result.success(null);
                }

                @Override
                public State state() {
                    return newer.contains(key) ? refusing : State.CURRENT;
                }
            },
            refused::add);

    @Test
    void progressIsKeptOnlyWhileEveryValueTheModUsesCanBeSaved() {
        new JsonStateStore<>(data, "energies", String.class, "");
        new JsonAbilityStore(data);
        new JsonGeneticsStore(data);
        new JsonGeneExposureStore(data);
        assertThat(data.keeps(ANA)).isTrue();

        for (String key : List.of("energies", "abilities", "genetics", "gene-exposure")) {
            newer.add(key);
            assertThat(data.keeps(ANA)).as(key).isFalse();
            newer.clear();
        }

        for (Save.State state : List.of(Save.State.UPGRADE_FAILED, Save.State.UNREADABLE)) {
            refusing = state;
            newer.add("energies");
            assertThat(data.keeps(ANA)).as(state.name()).isFalse();
            newer.clear();
        }

        newer.add("travel");
        assertThat(data.keeps(ANA)).as("not used yet").isTrue();
        new JsonStateStore<>(data, "travel", String.class, "");
        assertThat(data.keeps(ANA)).as("a store made late").isFalse();
    }

    @Test
    void aValueThatCouldNotBeCopiedIsNotKept() {
        new JsonStateStore<>(data, "skills", String.class, "");
        saved.put("skills", "original");
        copiesFail = true;

        data.keepBroken(ANA, "skills", "original");

        assertThat(data.keeps(ANA)).isFalse();
    }

    @Test
    void theShopTravelAndBothHubsAskIt() throws java.io.IOException {
        String main = java.nio.file.Files.readString(
                        java.nio.file.Path.of("src/main/java/net/ofatech/helixcore/Main.java"))
                .replaceAll("\\s+", "");
        assertThat(main)
                .contains("shop.saveable(data::keeps);")
                .contains("travel.saveable(data::keeps);")
                .contains("openPage,data::keeps)")
                .contains(".keeping(data::keeps)");
    }

    @Test
    void anEarlierCopyIsNeverWrittenOverAndAnIdenticalOneIsKeptOnce() {
        data.keepBroken(ANA, "skills", "first");
        data.keepBroken(ANA, "skills", "second");
        data.keepBroken(ANA, "skills", "first");
        data.keepBroken(ANA, "skills", "second");

        assertThat(saved).containsOnly(Map.entry("skills.broken", "first"), Map.entry("skills.broken-2", "second"));
    }

    @Test
    void withoutACopyTheValueIsNotSavedOver() {
        data.onUnread((player, what) -> unread.add(player));
        saved.put("skills", "original");
        copiesFail = true;

        data.keepBroken(ANA, "skills", "original");

        assertThat(data.put(ANA, "skills", () -> "new")).isFalse();
        assertThat(data.put(ANA, "skills", () -> "newer")).isFalse();
        assertThat(saved.get("skills")).isEqualTo("original");
        assertThat(data.put(ANA, "energies", () -> "fine"))
                .as("only that value")
                .isTrue();
        assertThat(refused).containsExactly(ANA);
        assertThat(unread).containsExactly(ANA);

        // The next look finds room for the copy.
        copiesFail = false;
        data.keepBroken(ANA, "skills", "original");
        assertThat(data.put(ANA, "skills", () -> "new")).isTrue();
    }

    @Test
    void whenEveryCopyNameIsTakenTheyAreToldAndTheValueIsKept() {
        data.onUnread((player, what) -> unread.add(player));
        saved.put("skills", "original");
        for (int number = 1; number <= 100; number++) {
            saved.put("skills.broken" + (number == 1 ? "" : "-" + number), "old " + number);
        }

        data.keepBroken(ANA, "skills", "original");
        data.keepBroken(ANA, "skills", "original");

        assertThat(unread).containsExactly(ANA);
        assertThat(data.put(ANA, "skills", () -> "new")).isFalse();
        assertThat(saved.get("skills")).isEqualTo("original");
    }

    @Test
    void afterLeavingAndComingBackTheyAreToldAgainAndTheValueIsStillKept() {
        saved.put("skills", "original");
        copiesFail = true;
        data.keepBroken(ANA, "skills", "original");
        data.put(ANA, "skills", () -> "new");

        data.forget(ANA);

        assertThat(data.put(ANA, "skills", () -> "a save that was still on its way"))
                .isFalse();
        assertThat(saved.get("skills")).isEqualTo("original");
        assertThat(refused).containsExactly(ANA, ANA);
    }
}
