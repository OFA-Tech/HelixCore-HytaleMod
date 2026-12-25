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
                    return State.CURRENT;
                }
            },
            refused::add);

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

        assertThat(data.put(ANA, "skills", "new")).isFalse();
        assertThat(data.put(ANA, "skills", "newer")).isFalse();
        assertThat(saved.get("skills")).isEqualTo("original");
        assertThat(data.put(ANA, "energies", "fine")).as("only that value").isTrue();
        assertThat(refused).containsExactly(ANA);
        assertThat(unread).containsExactly(ANA);

        // The next look finds room for the copy.
        copiesFail = false;
        data.keepBroken(ANA, "skills", "original");
        assertThat(data.put(ANA, "skills", "new")).isTrue();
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
        assertThat(data.put(ANA, "skills", "new")).isFalse();
        assertThat(saved.get("skills")).isEqualTo("original");
    }

    @Test
    void afterLeavingAndComingBackTheyAreToldAgainAndTheValueIsStillKept() {
        saved.put("skills", "original");
        copiesFail = true;
        data.keepBroken(ANA, "skills", "original");
        data.put(ANA, "skills", "new");

        data.forget(ANA);

        assertThat(data.put(ANA, "skills", "a save that was still on its way")).isFalse();
        assertThat(saved.get("skills")).isEqualTo("original");
        assertThat(refused).containsExactly(ANA, ANA);
    }
}
