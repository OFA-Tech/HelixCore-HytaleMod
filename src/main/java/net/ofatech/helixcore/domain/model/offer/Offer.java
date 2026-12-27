package net.ofatech.helixcore.domain.model.offer;

import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.action.Action;

/**
 * A "choose one" offer: a player is shown some of these options and takes one.
 *
 * @param id {@code yourmod:name}
 * @param name what the player is shown
 * @param count how many options are drawn
 * @param seconds how long the player has, counted only while online; {@code 0} takes the server's setting
 * @param options every option that can be drawn
 */
public record Offer(String id, Text name, int count, int seconds, List<Option> options) {

    /**
     * @param id unique within the offer; saved, so keep it stable
     * @param name what the player is shown
     * @param abilityId the ability it grants, or {@code null}
     * @param actions what else it does; may be empty when there is an ability
     */
    public record Option(String id, Text name, String abilityId, List<Action> actions) {

        public Option {
            Guard.notBlank(id, "id");
            Guard.notNull(name, "name");
            actions = List.copyOf(Guard.notNull(actions, "actions"));
            if (abilityId == null && actions.isEmpty()) {
                throw new IllegalArgumentException("The option " + id + " gives nothing");
            }
        }
    }

    /**
     * What is saved for one player.
     *
     * @param number the last offering's number; only goes up, so an old button never fits a new offer
     * @param offerId the open offer, or {@code null}
     * @param options the drawn option ids
     * @param secondsLeft the time left
     * @param picked an ability-only option that was picked and is still being granted, or {@code null}
     */
    public record State(int number, String offerId, List<String> options, int secondsLeft, String picked) {

        public static final State EMPTY = new State(0, null, List.of(), 0, null);

        public State {
            // Gson leaves missing fields null.
            options = options == null ? List.of() : List.copyOf(options);
        }

        public boolean open() {
            return offerId != null;
        }

        public State closed() {
            return new State(number, null, List.of(), 0, null);
        }

        public State picking(String optionId) {
            return new State(number, offerId, options, secondsLeft, optionId);
        }

        public State withSecondsLeft(int left) {
            return new State(number, offerId, options, left, picked);
        }
    }

    public Offer {
        Guard.notBlank(id, "id");
        Guard.notNull(name, "name");
        options = List.copyOf(Guard.notNull(options, "options"));
        if (count < 1 || seconds < 0) {
            throw new IllegalArgumentException("The offer " + id + " needs a count of 1 or more and no negative time");
        }
        if (options.stream().map(Option::id).distinct().count() != options.size()) {
            throw new IllegalArgumentException("The offer " + id + " has two options with one id");
        }
    }
}
