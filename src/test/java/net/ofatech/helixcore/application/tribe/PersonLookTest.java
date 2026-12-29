package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PersonLookTest {

    private final AtomicInteger told = new AtomicInteger();
    private final PersonLook looks = new PersonLook(told::incrementAndGet);

    private static List<String> parts(String face) {
        List<String> parts = new ArrayList<>(Collections.nCopies(PersonLook.PARTS, (String) null));
        parts.set(0, "Default.01");
        parts.set(2, face);
        parts.set(PersonLook.PARTS - 1, "Cape.Blue");
        return parts;
    }

    private PersonLook.Restored<List<String>> restore(String saved) {
        return looks.restore(saved, Optional::of, () -> parts("Face_New"));
    }

    @Test
    void theSavedLookComesBackAsItWas() {
        var made = looks.restore(null, Optional::of, () -> parts("Face_Old"));
        var loaded = restore(made.save());

        assertThat(loaded.skin()).isEqualTo(parts("Face_Old"));
        assertThat(loaded.save()).isNull();
        assertThat(told).hasValue(0);
    }

    @Test
    void aLookThatCannotBeReadIsMadeAgainAndSaidOnce() {
        for (String broken : Arrays.asList("", "1;Face", "9" + ";".repeat(PersonLook.PARTS))) {
            var loaded = restore(broken);

            assertThat(loaded.skin()).isEqualTo(parts("Face_New"));
            assertThat(restore(loaded.save()).save()).isNull();
        }
        assertThat(told).hasValue(1);
    }

    @Test
    void aLookTheGameNoLongerHasIsMadeAgain() {
        String old = PersonLook.write(parts("Face_Gone"));

        var loaded = looks.<List<String>>restore(
                old, parts -> Optional.of(parts).filter(p -> !"Face_Gone".equals(p.get(2))), () -> parts("Face_New"));

        assertThat(loaded.skin()).isEqualTo(parts("Face_New"));
        assertThat(loaded.save()).isEqualTo(PersonLook.write(parts("Face_New")));
        assertThat(told).hasValue(1);
    }
}
