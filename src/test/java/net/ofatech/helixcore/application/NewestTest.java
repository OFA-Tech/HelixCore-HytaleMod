package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class NewestTest {

    private static int next(AtomicInteger reads) {
        if (reads.get() > 100) {
            throw new AssertionError("it never ends");
        }
        return reads.incrementAndGet();
    }

    @Test
    void readsThatNeverAgreeEndAndAreLoggedOnce() {
        AtomicInteger reads = new AtomicInteger();
        List<Integer> given = new ArrayList<>();
        List<String> logged = new ArrayList<>();
        Newest.log(logged::add);
        try {
            Newest.give(() -> next(reads), given::add);
            assertThat(given).hasSizeLessThan(20).endsWith(reads.get());
            Newest.give(() -> next(reads), given::add);
        } finally {
            Newest.log(line -> {});
        }

        assertThat(logged).hasSize(1);
    }
}
