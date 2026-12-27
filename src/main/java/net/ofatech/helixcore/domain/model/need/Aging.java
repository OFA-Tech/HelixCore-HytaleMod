package net.ofatech.helixcore.domain.model.need;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * Something about a player that grows older: how long they have been a vampire, how long a symbiote has been
 * bonded to them, how long they have held a throne. It runs while the player has the trait named by its id
 * above zero, so whatever gives that trait (a gene, a partner's bond, a held power) is what ages.
 *
 * <p>Age is counted in days: days of the world since it began, or, with {@code playedDay}, days of that length
 * spent in the game with it. As it grows it passes stages, each with what it gives, and traits can grow with
 * every day.
 *
 * @param id unique id, and the id of the trait that makes it run, such as {@code mymod:vampire-age}
 * @param name what players see
 * @param playedDay how much time in the game with it counts as one day; empty to count the days of the world,
 *     which go on while the player is away
 * @param keeps whether the age is kept while the trait is gone and goes on when it returns; else it starts
 *     over
 * @param yearDays how many of this age's own days make one year; empty when it has no years
 * @param stages what it is at each age, youngest first
 * @param grows traits that grow with each day and each whole year
 */
public record Aging(
        String id,
        String name,
        Optional<Duration> playedDay,
        boolean keeps,
        Optional<Duration> yearDays,
        List<Stage> stages,
        List<Growth> grows) {

    /**
     * What an age is from some day on.
     *
     * @param name what players see, such as {@code Elder}
     * @param after the age in days it begins at
     * @param notice what the player is told on reaching it; empty for nothing
     * @param gives what they carry while in it
     * @param onEnter what happens once, when they reach it
     */
    public record Stage(String name, long after, String notice, List<Contribution> gives, List<Action> onEnter) {

        public Stage {
            Guard.notBlank(name, "name");
            Guard.notNull(notice, "notice");
            gives = List.copyOf(gives);
            onEnter = List.copyOf(onEnter);
            if (after < 0) {
                throw new DomainException("The stage " + name + " cannot begin before day 0");
            }
        }
    }

    /**
     * A trait that grows with age.
     *
     * @param traitId the trait
     * @param perDay what each day adds
     * @param perYear what each whole year adds, signed like {@code perDay}
     * @param most the most it ever adds, or, below zero, the most it ever takes away
     */
    public record Growth(String traitId, double perDay, double perYear, double most) {

        /** A trait that grows by the day only. */
        public Growth(String traitId, double perDay, double most) {
            this(traitId, perDay, 0, most);
        }

        public Growth {
            Guard.notBlank(traitId, "traitId");
            if (!Double.isFinite(perDay) || !Double.isFinite(perYear) || !Double.isFinite(most)) {
                throw new DomainException(traitId + " grows by numbers, not by " + perDay + " per day, " + perYear
                        + " per year and " + most + " at most");
            }
        }
    }

    /**
     * What is saved about one player's ages.
     *
     * @param since the day of the world each age began, by aging id; for the ones that count the world's days
     * @param seconds the time spent in the game with each, by aging id; for the ones that count played days
     * @param added days given or taken by actions, by aging id
     * @param reached the last stage each one entered, so that reaching a stage happens once and not again on
     *     every return to the game
     */
    public record State(
            Map<String, Long> since, Map<String, Long> seconds, Map<String, Long> added, Map<String, Integer> reached) {

        public static final State EMPTY = new State(Map.of(), Map.of(), Map.of(), Map.of());

        public State {
            // Gson leaves a missing field null.
            since = since == null ? Map.of() : Map.copyOf(since);
            seconds = seconds == null ? Map.of() : Map.copyOf(seconds);
            added = added == null ? Map.of() : Map.copyOf(added);
            reached = reached == null ? Map.of() : Map.copyOf(reached);
        }

        public boolean began(String agingId) {
            return since.containsKey(agingId) || seconds.containsKey(agingId);
        }

        public State began(String agingId, long today) {
            return new State(with(since, agingId, today), with(seconds, agingId, 0L), added, reached);
        }

        public State played(String agingId, long more) {
            return new State(since, with(seconds, agingId, seconds.getOrDefault(agingId, 0L) + more), added, reached);
        }

        public State added(String agingId, long days) {
            return new State(since, seconds, with(added, agingId, added.getOrDefault(agingId, 0L) + days), reached);
        }

        public State reached(String agingId, int stage) {
            return new State(since, seconds, added, with(reached, agingId, stage));
        }

        public State without(String agingId) {
            return new State(
                    without(since, agingId),
                    without(seconds, agingId),
                    without(added, agingId),
                    without(reached, agingId));
        }

        private static <V> Map<String, V> with(Map<String, V> map, String key, V value) {
            Map<String, V> next = new HashMap<>(map);
            next.put(key, value);
            return next;
        }

        private static <V> Map<String, V> without(Map<String, V> map, String key) {
            Map<String, V> next = new HashMap<>(map);
            next.remove(key);
            return next;
        }
    }

    /** An age without years. */
    public Aging(
            String id,
            String name,
            Optional<Duration> playedDay,
            boolean keeps,
            List<Stage> stages,
            List<Growth> grows) {
        this(id, name, playedDay, keeps, Optional.empty(), stages, grows);
    }

    public Aging {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notNull(playedDay, "playedDay");
        stages = List.copyOf(stages);
        grows = List.copyOf(grows);
        if (playedDay.isPresent() && playedDay.get().toSeconds() < 1) {
            throw new DomainException("A played day of " + id + " lasts a second at least");
        }
        if (yearDays.isPresent() && yearDays.get().toDays() < 1) {
            throw new DomainException("A year of " + id + " lasts a day at least");
        }
    }

    /**
     * @param today the day of the world now
     * @return the age in days; zero for one that has not begun, and never less
     */
    public long age(State state, long today) {
        if (!state.began(id)) {
            return 0;
        }
        long days = playedDay.isPresent()
                ? state.seconds().getOrDefault(id, 0L) / playedDay.get().toSeconds()
                : today - state.since().getOrDefault(id, today);
        return Math.max(0, days + state.added().getOrDefault(id, 0L));
    }

    /**
     * @return which stage an age is in, by its place in the list; -1 while it is younger than the first
     */
    public int stageAt(long age) {
        int found = -1;
        for (int index = 0; index < stages.size(); index++) {
            if (age >= stages.get(index).after()) {
                found = index;
            }
        }
        return found;
    }

    /**
     * @return everything a player of that age carries from it: what its stage gives, and what has grown
     */
    public List<Contribution> gives(long age) {
        List<Contribution> all = new ArrayList<>();
        int stage = stageAt(age);
        if (stage >= 0) {
            all.addAll(stages.get(stage).gives());
        }
        long daysPerYear = yearDays().map(Duration::toDays).orElse(0L);
        long wholeYears = daysPerYear > 0 ? age / daysPerYear : 0L;
        for (Growth growth : grows) {
            // Whole years only: what each whole year adds, on top of what each day adds.
            double grown = growth.perDay() * age + growth.perYear() * wholeYears;
            // A growth that takes away is capped the same way, by how far it may go.
            double capped = growth.most() >= 0 ? Math.min(growth.most(), grown) : Math.max(growth.most(), grown);
            if (capped != 0) {
                all.add(new Contribution.TraitBonus(growth.traitId(), capped));
            }
        }
        return all;
    }

    /**
     * An item that turns into another after enough days: wine that matures, cheese that ripens, meat that
     * spoils. The days are counted from when a player first carried it, and go on while it lies in a chest.
     *
     * @param item the game's id of the item that ages
     * @param becomes the game's id of what it turns into
     * @param days how many days of the world it takes
     */
    public record OfItem(String item, String becomes, int days) {

        public OfItem {
            Guard.notBlank(item, "item");
            Guard.notBlank(becomes, "becomes");
            if (days < 1) {
                throw new DomainException(item + " needs at least a day to age");
            }
        }
    }
}
