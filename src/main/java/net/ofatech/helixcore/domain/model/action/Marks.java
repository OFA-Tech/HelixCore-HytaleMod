package net.ofatech.helixcore.domain.model.action;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The marks holders have put on targets: stacks that one move builds and another spends. A mark belongs to the
 * one who placed it, so two fighters marking the same target do not feed each other, and it fades after a time.
 * Not thread safe: the caller keeps it to one thread or guards it.
 *
 * @param <T> what stands for a target, such as an entity of the game
 */
public final class Marks<T> {

    private record Stack(int count, long until) {}

    // owner -> mark id -> target -> stack
    private final Map<String, Map<String, Map<T, Stack>>> all = new HashMap<>();

    /**
     * Adds stacks of a mark to a target, and starts its time again.
     *
     * @param owner who places it
     * @param markId the kind of mark
     * @param target who is marked
     * @param stacks how many to add
     * @param max the most the target can carry
     * @param now the time, in milliseconds
     * @param lastsMillis how long the mark stays from now
     * @return how many stacks the target carries afterwards
     */
    public int add(String owner, String markId, T target, int stacks, int max, long now, long lastsMillis) {
        Map<T, Stack> marked =
                all.computeIfAbsent(owner, key -> new HashMap<>()).computeIfAbsent(markId, key -> new HashMap<>());
        Stack before = marked.get(target);
        int had = before == null || before.until() <= now ? 0 : before.count();
        int next = Math.max(0, Math.min(Math.max(1, max), had + stacks));
        marked.put(target, new Stack(next, now + lastsMillis));
        return next;
    }

    /**
     * @return how many stacks of the owner's mark the target carries now
     */
    public int count(String owner, String markId, T target, long now) {
        Stack stack =
                all.getOrDefault(owner, Map.of()).getOrDefault(markId, Map.of()).get(target);
        return stack == null || stack.until() <= now ? 0 : stack.count();
    }

    /**
     * Takes every stack of the owner's mark off a target.
     *
     * @return how many there were
     */
    public int take(String owner, String markId, T target, long now) {
        int had = count(owner, markId, target, now);
        Map<T, Stack> marked = all.getOrDefault(owner, Map.of()).get(markId);
        if (marked != null) {
            marked.remove(target);
        }
        return had;
    }

    /** Drops every mark an owner placed, for one who left. */
    public void forget(String owner) {
        all.remove(owner);
    }

    /**
     * Drops the marks that faded and those on targets that are gone, so the book does not grow for ever.
     *
     * @param gone whether a target no longer exists
     */
    public void purge(long now, Predicate<T> gone) {
        all.values()
                .forEach(byMark -> byMark.values()
                        .forEach(marked -> marked.entrySet()
                                .removeIf(entry -> entry.getValue().until() <= now || gone.test(entry.getKey()))));
        all.values().forEach(byMark -> byMark.values().removeIf(Map::isEmpty));
        all.values().removeIf(Map::isEmpty);
    }

    /**
     * Takes every mark off a target, whoever placed it.
     *
     * @return how many stacks it carried
     */
    public int clear(T target) {
        int cleared = 0;
        for (Map<String, Map<T, Stack>> byMark : all.values()) {
            for (Map<T, Stack> byTarget : byMark.values()) {
                Stack stack = byTarget.remove(target);
                cleared += stack == null ? 0 : stack.count();
            }
        }
        return cleared;
    }

    /**
     * @return whether a target carries a kind of mark from anyone, at that time
     */
    public boolean carries(String markId, T target, long now) {
        for (Map<String, Map<T, Stack>> byMark : all.values()) {
            Stack stack = byMark.getOrDefault(markId, Map.of()).get(target);
            if (stack != null && stack.count() > 0 && now < stack.until()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Spends a kind of mark on a target, whoever placed it.
     *
     * @return how many stacks it carried
     */
    public int spend(String markId, T target) {
        int spent = 0;
        for (Map<String, Map<T, Stack>> byMark : all.values()) {
            Map<T, Stack> byTarget = byMark.get(markId);
            Stack stack = byTarget == null ? null : byTarget.remove(target);
            spent += stack == null ? 0 : stack.count();
        }
        return spent;
    }

    /**
     * The first reaction whose marks are all on a target; its marks are spent.
     *
     * @param reactions the reactions there are, in the order they are tried
     * @return the reaction that happened, if one did
     */
    public java.util.Optional<Reaction> react(java.util.List<Reaction> reactions, T target, long now) {
        for (Reaction reaction : reactions) {
            if (reaction.marks().stream().allMatch(markId -> carries(markId, target, now))) {
                reaction.marks().forEach(markId -> spend(markId, target));
                return java.util.Optional.of(reaction);
            }
        }
        return java.util.Optional.empty();
    }
}
