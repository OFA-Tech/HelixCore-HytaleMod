package net.ofatech.helixcore.application.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.progress.Drill;

/**
 * One play of a {@link Drill}: the rules of the game and what its page shows. The page sends it the buttons
 * pressed and asks it the time; nothing here knows the game. Not thread safe: one page, one thread.
 */
public final class DrillSession {

    /** How many cells the track of the page has. */
    public static final int TRACK = Drill.LONGEST;

    /** How many keys a sequence is made of, and how many buttons the page has for them. */
    public static final int KEYS = 4;

    /** The button of a timing drill. */
    public static final String STRIKE = "strike";

    /** Prefix of the buttons of a sequence: {@code key|0} to {@code key|3}. */
    public static final String KEY = "key|";

    /** Plays the drill again once it is over. */
    public static final String AGAIN = "again";

    // A timing round nobody strikes in ends by itself after this many crossings.
    private static final int CROSSINGS = 4;

    // How long after a new round begins a press is still taken as meant for the one before.
    private static final long SETTLE_MILLIS = 250;

    /** What a cell of the track shows. */
    public enum Mark {
        /** Not a part of this round; drawn as nothing. */
        NONE,
        EMPTY,
        /** Next to the target of a timing round: a strike here is good. */
        GOOD,
        /** The target of a timing round, or a key already pressed. */
        PERFECT
    }

    /**
     * @param glyph the key to press, or empty
     * @param mark what the cell shows
     * @param marker whether the marker is over it: where a strike would land, or the key to press next
     */
    public record Cell(String glyph, Mark mark, boolean marker) {}

    /**
     * @param title the drill's name
     * @param status the round and the score
     * @param track always {@link #TRACK} cells
     * @param sequence whether to show the key buttons instead of the strike button
     * @param result how the last round went, or the final score
     * @param over whether the play has ended
     * @param timeLeft whole seconds left for this round of a sequence, rounded up
     * @param timeTotal the seconds a round of a sequence may take; zero when there is no clock to show
     */
    public record View(
            String title,
            String status,
            List<Cell> track,
            boolean sequence,
            String result,
            boolean over,
            int timeLeft,
            int timeTotal) {}

    private final PlayerId player;
    private final Drill drill;
    private final LongSupplier millis;
    private final Random random;
    private final IntFunction<String> done;

    private int round;
    private int score;
    private long started;
    private int target;
    private final List<Integer> keys = new ArrayList<>();
    private int pressed;
    private String result = "";
    private boolean over;

    /**
     * @param drill the drill to play
     * @param millis the time now, in milliseconds
     * @param random picks targets and keys
     * @param done called once with the points when the play ends; answers what was earned, to show
     */
    public DrillSession(PlayerId player, Drill drill, LongSupplier millis, Random random, IntFunction<String> done) {
        this.player = player;
        this.drill = drill;
        this.millis = millis;
        this.random = random;
        this.done = done;
        begin();
    }

    /**
     * Does what a button asks, then says what to show.
     *
     * @param action {@link #STRIKE}, {@code key|n} or {@link #AGAIN}
     */
    public View act(String action) {
        tick();
        boolean stray = !action.equals(AGAIN) && millis.getAsLong() - started < SETTLE_MILLIS && round > 0;
        if (stray) {
            // A double click, or a key pressed as the round turned over: it was meant for the round before.
            return view();
        }
        if (over) {
            if (action.equals(AGAIN)) {
                round = 0;
                score = 0;
                result = "";
                over = false;
                begin();
            }
        } else if (drill.kind() == Drill.Kind.TIMING && action.equals(STRIKE)) {
            int off = Math.abs(position() - target);
            end(
                    off == 0 ? 2 : off == 1 ? 1 : 0,
                    off == 0
                            ? Refusals.said(player, Text.key("helixcore.drill.perfect", "Perfect!"))
                            : off == 1
                                    ? Refusals.said(player, Text.key("helixcore.drill.good", "Good."))
                                    : Refusals.said(player, Text.key("helixcore.drill.missed", "Missed.")));
        } else if (drill.kind() == Drill.Kind.SEQUENCE && action.startsWith(KEY)) {
            if (!action.equals(KEY + keys.get(pressed))) {
                end(0, Refusals.said(player, Text.key("helixcore.drill.wrong", "Wrong key.")));
            } else if (++pressed == keys.size()) {
                boolean fast = millis.getAsLong() - started <= drill.time().toMillis() / 2;
                end(
                        fast ? 2 : 1,
                        fast
                                ? Refusals.said(player, Text.key("helixcore.drill.perfect", "Perfect!"))
                                : Refusals.said(player, Text.key("helixcore.drill.good", "Good.")));
            }
        }
        return view();
    }

    /** Ends a round whose time ran out; the page calls it several times a second. */
    public void tick() {
        if (over) {
            return;
        }
        long elapsed = millis.getAsLong() - started;
        if (drill.kind() == Drill.Kind.TIMING && elapsed > drill.time().toMillis() * CROSSINGS) {
            end(0, Refusals.said(player, Text.key("helixcore.drill.missed", "Missed.")));
        } else if (drill.kind() == Drill.Kind.SEQUENCE && elapsed > drill.time().toMillis()) {
            end(0, Refusals.said(player, Text.key("helixcore.drill.slow", "Too slow.")));
        }
    }

    public View view() {
        List<Cell> track = new ArrayList<>(TRACK);
        if (drill.kind() == Drill.Kind.TIMING) {
            int at = over ? -1 : position();
            for (int cell = 0; cell < TRACK; cell++) {
                int off = Math.abs(cell - target);
                track.add(new Cell("", off == 0 ? Mark.PERFECT : off == 1 ? Mark.GOOD : Mark.EMPTY, cell == at));
            }
        } else {
            // Centred: a short row of keys sits in the middle of the track.
            int first = (TRACK - keys.size()) / 2;
            for (int cell = 0; cell < TRACK; cell++) {
                int key = cell - first;
                if (key < 0 || key >= keys.size()) {
                    track.add(new Cell("", Mark.NONE, false));
                } else if (key < pressed || over) {
                    track.add(new Cell("", Mark.PERFECT, false));
                } else {
                    track.add(new Cell(String.valueOf(keys.get(key) + 1), Mark.EMPTY, key == pressed));
                }
            }
        }
        String status = over
                ? Refusals.said(player, Text.key("helixcore.drill.finished", "Finished"))
                : Refusals.said(
                        player,
                        Text.key("helixcore.drill.status", "Round {round} of {rounds}   Score {score} of {most}")
                                .with(
                                        "round",
                                        round + 1,
                                        "rounds",
                                        drill.rounds(),
                                        "score",
                                        score,
                                        "most",
                                        drill.rounds() * 2));
        boolean clock = drill.kind() == Drill.Kind.SEQUENCE && !over;
        long left = Math.max(0, drill.time().toMillis() - (millis.getAsLong() - started));
        return new View(
                drill.name(),
                status,
                track,
                drill.kind() == Drill.Kind.SEQUENCE,
                result,
                over,
                clock ? (int) ((left + 999) / 1000) : 0,
                clock ? (int) Math.max(1, drill.time().toSeconds()) : 0);
    }

    // Where the marker is: it crosses the track in the drill's time, and turns round at each end.
    private int position() {
        long step = Math.max(1, drill.time().toMillis() / (TRACK - 1));
        int period = 2 * (TRACK - 1);
        int at = (int) ((millis.getAsLong() - started) / step % period);
        return at >= TRACK ? period - at : at;
    }

    private void begin() {
        started = millis.getAsLong();
        pressed = 0;
        keys.clear();
        if (drill.kind() == Drill.Kind.TIMING) {
            // Never the first cells: the marker starts there, and a strike at once would be a free point.
            target = 4 + random.nextInt(TRACK - 5);
        } else {
            for (int key = 0; key < drill.size() + round; key++) {
                keys.add(random.nextInt(KEYS));
            }
        }
    }

    private void end(int points, String how) {
        score += points;
        result = how;
        if (++round < drill.rounds()) {
            begin();
            return;
        }
        over = true;
        String earned = done.apply(score);
        result = how + " "
                + Refusals.said(
                        player,
                        Text.key("helixcore.drill.total", "{score} of {most} points.")
                                .with("score", score, "most", drill.rounds() * 2))
                + (earned.isEmpty() ? "" : " " + earned);
    }
}
