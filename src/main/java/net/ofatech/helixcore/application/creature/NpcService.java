package net.ofatech.helixcore.application.creature;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.NpcsApi;
import net.ofatech.helixcore.application.Addon;
import net.ofatech.helixcore.application.progress.SignalService.Details;
import net.ofatech.helixcore.domain.ports.NpcWorld;

/** Asks the code of other mods when a player uses an NPC, and fires the signals for it. */
public final class NpcService implements NpcsApi {

    /** Hears a signal, as {@code ProgressService.signal} does. */
    @FunctionalInterface
    public interface Signal {
        void fire(PlayerId player, String name, int amount, Details details);
    }

    /** What a player holds right now. */
    public interface Hand {

        Optional<String> item();

        int count();

        boolean plain();

        /** Takes all of them or none. */
        boolean take(int count);
    }

    // Compared by identity: one mod may register the same handler twice.
    private static final class Listening {
        private final int priority;
        private final String role;
        private final String hint;
        private final Handler handler;
        private final Addon addon;

        private Listening(int priority, String role, String hint, Handler handler, Addon addon) {
            this.priority = priority;
            this.role = role;
            this.hint = hint;
            this.handler = handler;
            this.addon = addon;
        }
    }

    private final class Using implements Use {
        private final PlayerId player;
        private final PlayerId npc;
        private final String role;
        private final Hand hand;
        private final Thread thread = Thread.currentThread();
        private volatile boolean open = true;

        private Using(PlayerId player, PlayerId npc, String role, Hand hand) {
            this.player = player;
            this.npc = npc;
            this.role = role;
            this.hand = hand;
        }

        // What was taken, by item: told once the handler has answered, so no reaction runs inside it.
        private String taken;
        private int gifts;

        @Override
        public PlayerId player() {
            return player;
        }

        @Override
        public PlayerId npc() {
            return npc;
        }

        @Override
        public String role() {
            return role;
        }

        @Override
        public Optional<String> item() {
            return hand.item();
        }

        @Override
        public int count() {
            return hand.count();
        }

        @Override
        public boolean plain() {
            return hand.plain();
        }

        @Override
        public boolean take(int count) {
            if (!open || Thread.currentThread() != thread || count < 1) {
                return false;
            }
            Optional<String> item = hand.item();
            if (item.isEmpty() || hand.count() < count || !hand.take(count)) {
                return false;
            }
            taken = item.get();
            gifts += count;
            return true;
        }
    }

    private final NpcWorld world;
    private final Signal signal;
    private final BiConsumer<String, Throwable> errors;
    private final List<Listening> all = new CopyOnWriteArrayList<>();

    public NpcService(NpcWorld world, Signal signal, BiConsumer<String, Throwable> errors) {
        this.world = world;
        this.signal = signal;
        this.errors = errors;
    }

    @Override
    public Subscription usable(String modId, int priority, String role, String hint, Handler handler) {
        Guard.notNull(modId, "modId");
        Guard.notNull(role, "role");
        Guard.notNull(hint, "hint");
        Guard.notNull(handler, "handler");
        Listening added = new Listening(
                priority, role, hint, handler, new Addon("the handler of " + modId + " for using " + role, errors));
        all.add(added);
        world.promptChanged(role);
        return () -> {
            if (all.remove(added)) {
                world.promptChanged(role);
            }
        };
    }

    // The highest priority first, and among equals the one registered first.
    private List<Listening> of(String role) {
        return all.stream()
                .filter(one -> one.role.equalsIgnoreCase(role))
                .sorted(Comparator.comparingInt((Listening one) -> one.priority).reversed())
                .toList();
    }

    /**
     * @return what the prompt of NPCs of this role says; empty if nobody wants one
     */
    public Optional<String> hint(String role) {
        return of(role).stream().findFirst().map(one -> one.hint);
    }

    /**
     * A player uses an NPC, and nobody has stopped it. Call it on the thread of the world.
     *
     * @return whether a mod dealt with it, so the game must not answer too
     */
    public boolean use(PlayerId player, PlayerId npc, String role, Hand hand) {
        Optional<String> held = hand.item();
        for (Listening one : of(role)) {
            Using using = new Using(player, npc, role, hand);
            boolean dealt = one.addon.ask(() -> one.handler.used(using)).orElse(false);
            using.open = false;
            if (using.gifts > 0) {
                fire(player, "give", using.taken, using.gifts, details(npc, role, using.taken));
            }
            if (dealt) {
                fire(player, "use", role, 1, details(npc, role, held.orElse(null)));
                return true;
            }
        }
        return false;
    }

    /** The game went on with a use that no mod dealt with. */
    public void passed(PlayerId player, PlayerId npc, String role, Optional<String> item) {
        fire(player, "use", role, 1, details(npc, role, item.orElse(null)));
    }

    @Override
    public void talked(PlayerId player, PlayerId npc) {
        world.role(player, npc, role -> fire(player, "talk", role, 1, details(npc, role, null)));
    }

    private static Details details(PlayerId npc, String role, String item) {
        return new Details(npc, role, null, null, item);
    }

    // As "kill" has it: once by itself and once with the id.
    private void fire(PlayerId player, String name, String id, int amount, Details details) {
        signal.fire(player, name, amount, details);
        signal.fire(player, name + ":" + id, amount, details);
    }

    /** What becomes of the use prompt of an NPC. */
    public enum Prompt {
        LEAVE,
        SHOW,
        TAKE
    }

    /**
     * @param ownHandling whether the NPC's role deals with the use itself, and so with its prompt
     * @param hinted whether a registration wants a prompt on this role
     * @param ours whether the prompt it has now is one HelixCore put there
     */
    public static Prompt prompting(boolean ownHandling, boolean hinted, boolean ours) {
        if (ownHandling) {
            return Prompt.LEAVE;
        }
        return hinted ? Prompt.SHOW : ours ? Prompt.TAKE : Prompt.LEAVE;
    }
}
