package net.ofatech.helixcore.api;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.rival.Rival;
import net.ofatech.helixcore.domain.model.rival.RivalKind;

/**
 * Creatures that killed a player and come back for them. Get it with {@link HelixCoreApi#rivals()}.
 *
 * <p>Nothing here makes or sends a rival while an admin has rivals switched off, or for a player who wants none.
 */
public interface RivalsApi {

    /** What happened to a rival. */
    enum What {
        MADE,
        /** Its player was warned. */
        COMING,
        ARRIVED,
        /** It survived a killing blow. */
        ESCAPED,
        /** It killed its player again. */
        WON,
        /** Its story is over: beaten for good, ended, forgotten, or it gave up. */
        ENDED
    }

    /**
     * @param rival how it is after the change
     */
    record Change(Rival rival, What what) {}

    /**
     * Lets a kind of creature become rivals. The body of one that does is taken out of the world after its kill, so
     * never name a boss or a pet.
     *
     * @param modId your mod's id
     * @param priority the higher one wins when two mods name the same role
     * @param role the game's NPC role; it must also be a creature of {@link CreaturesApi}
     */
    Subscription register(String modId, int priority, String role, RivalKind kind);

    /**
     * Keeps a role from becoming a rival, whoever registered it; rivals it already has stay away.
     *
     * @return closing it allows the role again
     */
    Subscription exclude(String role);

    List<Rival> all();

    List<Rival> of(PlayerId player);

    /**
     * @return its name with the title of its newest scar
     */
    String title(Rival rival);

    /**
     * Makes a creature a player's rival without the roll. Every other rule holds: its kind must allow it, and the
     * player needs the level and room for one more. The creature is taken out of the world, but only once the rival
     * is on disk: while the disk refuses, no rival is made and the creature stays.
     *
     * @param creature {@code PlayerId.of(itsEntityId)}
     * @return whether it became one; answered later, once that is saved, so do not wait for it on a world thread
     */
    CompletableFuture<Boolean> make(PlayerId creature, PlayerId player);

    /**
     * Sends a rival now, without its wait and the roll. Its player is still warned, and it still stays away if that
     * is a bad moment when it would arrive. Its body appears only once its visit is on disk; if that cannot be
     * written it stays away and its player is told.
     *
     * @return whether it is on its way
     */
    boolean send(UUID rival);

    /**
     * Ends a rival's story, paying nobody; its body leaves at once.
     *
     * @return whether there was one and its end is saved
     */
    boolean end(UUID rival);

    /** Ends every rival of a player. */
    void forget(PlayerId player);

    /**
     * @return whether the player wants no rivals
     */
    boolean refused(PlayerId player);

    /**
     * @param refused whether the player wants no rivals; those they have wait until they do
     */
    void refuse(PlayerId player, boolean refused);

    /**
     * @param listener told of each change after it happened, in order, on a thread that is not a world's
     */
    void onChange(Consumer<Change> listener);
}
