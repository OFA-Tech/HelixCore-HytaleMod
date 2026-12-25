package net.ofatech.helixcore.domain.model.genetics;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.ports.PlayerFacts;

/**
 * Switches a gene by itself while something is true about the character, without touching their DNA or their
 * saved expression: a wolf gene active at night, a sun sickness active in sunlight. Checked once a second.
 *
 * @param geneId the gene to switch, for the characters who carry it
 * @param state the gene's state while the condition holds; when it stops holding the gene is as it was
 * @param condition what must be true
 */
public record GeneTrigger(String geneId, Expression state, Condition condition) {

    /** Something that is true or not about a player right now. */
    @FunctionalInterface
    public interface Condition {

        boolean holds(PlayerId player, PlayerFacts facts);

        /**
         * @param kind the id of a condition of an addon, registered with {@code api.kinds()}
         * @param values what it is asked with
         */
        static Condition is(String kind, net.ofatech.helixcore.domain.model.kind.Values values) {
            return asking((player, facts) -> facts.is(player, kind, values));
        }

        /** A condition that may have no answer. */
        private static Condition asking(
                java.util.function.BiFunction<PlayerId, PlayerFacts, java.util.Optional<Boolean>> question) {
            return new Condition() {
                @Override
                public boolean holds(PlayerId player, PlayerFacts facts) {
                    return ask(player, facts).orElse(false);
                }

                @Override
                public java.util.Optional<Boolean> ask(PlayerId player, PlayerFacts facts) {
                    return question.apply(player, facts);
                }
            };
        }

        /**
         * @return whether it holds; empty if that depends on an addon that is missing or failed, and then it does
         *     not hold, and neither does its {@link #not()}
         */
        default java.util.Optional<Boolean> ask(PlayerId player, PlayerFacts facts) {
            return java.util.Optional.of(holds(player, facts));
        }

        static Condition inSunlight() {
            return (player, facts) -> facts.inSunlight(player);
        }

        /**
         * @param state how the player moves, as {@link PlayerFacts#moving} names it, such as {@code airborne}
         * @return true while they move that way
         */
        static Condition moving(String state) {
            return (player, facts) -> facts.moving(player, state);
        }

        /**
         * @param name a flag of the whole server
         * @return true while it is set
         */
        static Condition flag(String name) {
            return (player, facts) -> facts.flag(name);
        }

        /**
         * @param standing {@code own}, {@code guest}, {@code uninvited}, {@code outside}, or {@code any} for
         *     standing in any home at all
         * @return true while the home the player stands in is that to them
         */
        static Condition inHome(String standing) {
            return (player, facts) -> standing.equals("any")
                    ? !facts.home(player).equals("outside")
                    : facts.home(player).equals(standing);
        }

        /**
         * @param itemId the game's id of an item
         * @param count how many
         * @return true while the player carries at least that many
         */
        static Condition hasItem(String itemId, int count) {
            return (player, facts) -> facts.items(player, itemId) >= count;
        }

        /**
         * @param agingId one of the player's ages
         * @param days a number of days
         * @return true once that age has reached it
         */
        static Condition aged(String agingId, long days) {
            return (player, facts) -> facts.age(player, agingId) >= days;
        }

        /**
         * @param word a part of the id of a weather of the game, in any case: {@code rain} holds in
         *     {@code Zone1_Rain}
         */
        static Condition weather(String word) {
            String wanted = word.toLowerCase(java.util.Locale.ROOT);
            return (player, facts) ->
                    facts.weather(player).toLowerCase(java.util.Locale.ROOT).contains(wanted);
        }

        /**
         * @param name the name of a season of the server's calendar, in any case
         */
        static Condition season(String name) {
            return (player, facts) -> facts.season(player).equalsIgnoreCase(name);
        }

        /** {@link #season}, with no answer while there is no season to go by, as before the day is known. */
        static Condition knownSeason(String name) {
            return asking((player, facts) -> {
                String season = facts.season(player);
                return season.isEmpty()
                        ? java.util.Optional.empty()
                        : java.util.Optional.of(season.equalsIgnoreCase(name));
            });
        }

        /** {@link #atNight}, without an answer while the world cannot tell. */
        static Condition knownNight() {
            return asking((player, facts) -> facts.knownNight(player));
        }

        static Condition atNight() {
            return (player, facts) -> facts.night(player);
        }

        /**
         * @param fraction a part of maximum health, from 0 to 1
         * @return true while the player's health is below it
         */
        static Condition healthBelow(double fraction) {
            return (player, facts) -> facts.healthFraction(player) < fraction;
        }

        /**
         * @param zones ids of world-generation zones; one area of the map can have several ids
         * @return true while the player stands in one of them
         */
        static Condition inZone(int... zones) {
            int[] ids = zones.clone();
            return (player, facts) -> {
                int zone = facts.zone(player);
                return zone >= 0 && java.util.Arrays.stream(ids).anyMatch(id -> id == zone);
            };
        }

        /**
         * Holds while a block of a kind is near, such as an ore that poisons one race.
         *
         * @param blockId the id of the kind of block, as the game names it
         * @param radius how far to look in every direction, in blocks; at most {@code PlayerFacts.FARTHEST_BLOCK}
         */
        static Condition nearBlock(String blockId, int radius) {
            return (player, facts) -> facts.blockNear(player, blockId, radius);
        }

        /**
         * Holds while the player, or another player nearby, carries an item: in the hand, the hotbar or the bag.
         *
         * @param itemId the id of the item, as the game names it
         * @param radius how far away the carrier may be, in blocks
         */
        static Condition nearItem(String itemId, double radius) {
            return (player, facts) -> facts.itemNear(player, itemId, radius);
        }

        /** {@link #moonPhase}, without an answer while the world cannot tell. */
        static Condition knownMoonPhase(int... phases) {
            Condition known = moonPhase(phases);
            return asking((player, facts) -> facts.moonPhase(player) < 0
                    ? java.util.Optional.empty()
                    : java.util.Optional.of(known.holds(player, facts)));
        }

        /** Holds while the game's own moon is in one of these phases, as the game numbers them. */
        static Condition moonPhase(int... phases) {
            int[] wanted = phases.clone();
            return (player, facts) -> {
                int phase = facts.moonPhase(player);
                return java.util.Arrays.stream(wanted).anyMatch(one -> one == phase);
            };
        }

        default Condition and(Condition other) {
            return asking((player, facts) -> {
                java.util.Optional<Boolean> first = ask(player, facts);
                if (first.isPresent() && !first.get()) {
                    return first;
                }
                java.util.Optional<Boolean> second = other.ask(player, facts);
                return first.isPresent() || second.isPresent() && !second.get() ? second : first;
            });
        }

        default Condition or(Condition other) {
            return asking((player, facts) -> {
                java.util.Optional<Boolean> first = ask(player, facts);
                if (first.isPresent() && first.get()) {
                    return first;
                }
                java.util.Optional<Boolean> second = other.ask(player, facts);
                return first.isPresent() || second.isPresent() && second.get() ? second : first;
            });
        }

        default Condition not() {
            return asking((player, facts) -> ask(player, facts).map(held -> !held));
        }
    }

    public GeneTrigger {
        Guard.notBlank(geneId, "geneId");
        Guard.notNull(state, "state");
        Guard.notNull(condition, "condition");
    }
}
