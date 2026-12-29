package net.ofatech.helixcore.infrastructure.platforms.multiversaltale;

import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.helixcore.application.tribe.NativePlaces;
import net.ofatech.multiversaltale.api.CanMove;
import net.ofatech.multiversaltale.api.GroupSource;

/** What HelixCore tells MultiversalTale. The only class that names its types: touch it only from the link's start. */
public final class MultiversalTaleLink {

    private MultiversalTaleLink() {}

    /**
     * @param members the players a player's emergency call goes to
     * @param canFly whether a player can still move by themselves; asked on their world's thread
     */
    public static void start(LinkContext link, Function<PlayerId, Set<UUID>> members, Predicate<PlayerId> canFly) {
        link.offer(
                GroupSource.class,
                0,
                player -> members.apply(PlayerId.of(player.value())).stream()
                        .map(net.ofatech.multiversaltale.domain.model.PlayerId::new)
                        .collect(Collectors.toSet()));
        link.offer(CanMove.class, 0, player -> canFly.test(PlayerId.of(player.value())));
    }

    /**
     * Takes MultiversalTale's season of a world, by the world's name.
     *
     * @param use takes what to ask; it answers empty once the link stops
     * @param older told once when this MultiversalTale has no seasons to ask for
     */
    public static void seasons(
            LinkContext link, Consumer<Function<String, String>> use, Runnable older, Consumer<Throwable> failed) {
        MultiversalTaleSeasonLink.start(link, use, older, failed);
    }

    /** Takes where MultiversalTale says worlds are; it answers nothing once the link stops. */
    public static void places(
            LinkContext link, Consumer<NativePlaces> use, Runnable older, Consumer<Throwable> failed) {
        MultiversalTalePlaceLink.start(link, use, older, failed);
    }

    /**
     * Offers the danger ratings, where this MultiversalTale knows them.
     *
     * @param older told once when it does not
     */
    public static void dangers(LinkContext link, NeedsApi needs, Runnable older) {
        try {
            MultiversalTaleDangerLink.start(link, needs);
        } catch (LinkageError e) {
            older.run();
        }
    }
}
