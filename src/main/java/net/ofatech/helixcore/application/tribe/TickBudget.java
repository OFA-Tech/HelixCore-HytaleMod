package net.ofatech.helixcore.application.tribe;

import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/** The block reads and looks of one tick, shared by a world's tree search and founding survey. */
public final class TickBudget {

    public static final int READS = 512;
    public static final int LOOKS = 1024;

    public enum User {
        TREES,
        SURVEY
    }

    /** What one piece of work may still use. The worker counts it down. */
    static final class Grant {
        int reads;
        int looks;
    }

    private static final class World {
        private final int[] reads = new int[User.values().length];
        private final int[] looks = new int[User.values().length];
        private final boolean[] asked = new boolean[User.values().length];
        private final boolean[] askedBefore = new boolean[User.values().length];
    }

    private final Map<String, World> worlds = new HashMap<>();
    // What each open grant began with.
    private final Map<Grant, int[]> open = new IdentityHashMap<>();

    /** A new tick of the world. Call once, before either side does its work. */
    public synchronized void tick(String world) {
        World tick = worlds.computeIfAbsent(world, key -> new World());
        System.arraycopy(tick.asked, 0, tick.askedBefore, 0, tick.asked.length);
        Arrays.fill(tick.asked, false);
        Arrays.fill(tick.reads, 0);
        Arrays.fill(tick.looks, 0);
    }

    // Half is kept for the other side while it is asking too.
    synchronized Grant take(String world, User user) {
        World tick = worlds.get(world);
        Grant grant = new Grant();
        if (tick == null) {
            grant.reads = 0;
            grant.looks = 0;
        } else {
            tick.asked[user.ordinal()] = true;
            int other = 1 - user.ordinal();
            boolean wanted = tick.asked[other] || tick.askedBefore[other];
            grant.reads = left(READS, tick.reads[user.ordinal()], tick.reads[other], wanted);
            grant.looks = left(LOOKS, tick.looks[user.ordinal()], tick.looks[other], wanted);
        }
        open.put(grant, new int[] {grant.reads, grant.looks});
        return grant;
    }

    synchronized void spent(String world, User user, Grant grant) {
        int[] began = open.remove(grant);
        World tick = worlds.get(world);
        if (tick != null) {
            tick.reads[user.ordinal()] += began[0] - grant.reads;
            tick.looks[user.ordinal()] += began[1] - grant.looks;
        }
    }

    synchronized int open() {
        return open.size();
    }

    private static int left(int most, int mine, int theirs, boolean wanted) {
        return Math.max(0, most - mine - Math.max(theirs, wanted ? most / 2 : 0));
    }
}
