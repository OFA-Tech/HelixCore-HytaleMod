package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;

/** For what leaves a service: powers, signals, notices and other mods' code must be called with no lock held. */
public final class Locks {

    private Locks() {}

    /** The monitors our services took on the current thread, whatever object they are on. */
    public static List<String> held() {
        return Arrays.stream(ManagementFactory.getThreadMXBean()
                        .getThreadInfo(new long[] {Thread.currentThread().threadId()}, true, false)[0]
                        .getLockedMonitors())
                .map(monitor -> monitor.getLockedStackFrame().getClassName() + " on " + monitor.getClassName())
                .filter(name -> name.startsWith("net.ofatech.helixcore.application."))
                .toList();
    }

    /** Adds what is wrong to the list, so that a caller that swallows errors cannot hide it. */
    public static void note(List<String> broken, String what) {
        List<String> held = held();
        if (!held.isEmpty()) {
            broken.add(what + " under " + held);
        }
    }

    public static void assertNone(List<String> broken) {
        assertThat(broken).isEmpty();
    }
}
