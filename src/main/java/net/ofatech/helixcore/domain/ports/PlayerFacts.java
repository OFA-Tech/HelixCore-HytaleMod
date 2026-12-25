package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/** What conditions ask about a player in the world. A player who is not in a world answers the quiet default. */
public interface PlayerFacts {

    /**
     * @param player the player
     * @return whether it is day and the sky above them is open; {@code false} if unknown
     */
    boolean inSunlight(PlayerId player);

    /**
     * @param player the player
     * @return their health as a part of their maximum, from 0 to 1; 1 if unknown
     */
    double healthFraction(PlayerId player);

    /**
     * @param player the player
     * @return whether it is night where they are; {@code false} if unknown
     */
    boolean night(PlayerId player);

    /**
     * @param player the player
     * @return like {@link #night}, but empty while the world cannot tell
     */
    default java.util.Optional<Boolean> knownNight(PlayerId player) {
        return java.util.Optional.of(night(player));
    }

    /**
     * @param player the player
     * @param state one of {@code airborne}, {@code sneaking}, {@code sprinting}, {@code swimming},
     *     {@code flying}, {@code gliding}, {@code climbing}, {@code sliding}, {@code falling}, {@code sleeping},
     *     {@code sitting}, {@code riding} or {@code rolling}
     * @return whether they are moving that way now; {@code false} if unknown
     */
    default boolean moving(PlayerId player, String state) {
        return false;
    }

    /** What {@code airborne} means: off the ground, out of any fluid and not climbing. */
    static boolean airborne(boolean onGround, boolean inFluid, boolean climbing) {
        return !onGround && !inFluid && !climbing;
    }

    /**
     * @param player the player
     * @return what the home they stand in is to them: {@code outside}, {@code own}, {@code guest} or
     *     {@code uninvited}; {@code outside} if unknown
     */
    default String home(PlayerId player) {
        return "outside";
    }

    /**
     * @return one of the player's ages in days; zero if unknown
     */
    default long age(PlayerId player, String agingId) {
        return 0;
    }

    /**
     * @return how many of an item the player carries; zero if unknown
     */
    default int items(PlayerId player, String itemId) {
        return 0;
    }

    /**
     * @return whether a flag of the whole server is set; {@code false} if unknown
     */
    default boolean flag(String name) {
        return false;
    }

    /**
     * @param kind the id of a condition of an addon
     * @param values what the pack wrote for it
     * @return whether it holds for the player; empty if nobody can say, because its mod is missing or failed
     */
    default java.util.Optional<Boolean> is(
            PlayerId player, String kind, net.ofatech.helixcore.domain.model.kind.Values values) {
        return java.util.Optional.empty();
    }

    /** The farthest {@link #blockNear} looks, in blocks; a larger radius is cut to this. */
    int FARTHEST_BLOCK = 8;

    /**
     * @param player the player
     * @param blockId the id of a kind of block, as the game names it; upper and lower case are the same
     * @param radius how far to look in every direction, in blocks, up to {@link #FARTHEST_BLOCK}
     * @return whether a block of that kind is that near; {@code false} if unknown
     */
    default boolean blockNear(PlayerId player, String blockId, int radius) {
        return false;
    }

    /**
     * @param player the player
     * @param itemId the id of an item, as the game names it; upper and lower case are the same
     * @param radius how far to look, in blocks
     * @return whether the player, or another player that near in the same world, carries that item in their
     *     hotbar or their bag; {@code false} if unknown
     */
    default boolean itemNear(PlayerId player, String itemId, double radius) {
        return false;
    }

    /**
     * @param player the player
     * @return the day of the world they are in, counted from its beginning; 0 if unknown
     */
    default long day(PlayerId player) {
        return 0;
    }

    /**
     * @param player the player
     * @return the phase of the game's own moon where they are, as the game numbers it; -1 if unknown
     */
    default int moonPhase(PlayerId player) {
        return 0;
    }

    /**
     * @param player the player
     * @return the id of the world-generation zone they stand in; {@code -1} if unknown or the world has no zones
     */
    default int zone(PlayerId player) {
        return -1;
    }

    /**
     * @return the id of the weather where the player is, as the game names it, such as {@code Zone1_Rain};
     *     empty if unknown
     */
    default String weather(PlayerId player) {
        return "";
    }

    /**
     * @return the season where the player is, by the server's calendar, in lower case; empty with no calendar
     */
    default String season(PlayerId player) {
        return "";
    }
}
