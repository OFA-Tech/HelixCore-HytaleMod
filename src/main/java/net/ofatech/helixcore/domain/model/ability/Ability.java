package net.ofatech.helixcore.domain.model.ability;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.combo.ComboMatch;

/**
 * Something a player does with a key: one registered object per ability, shared by every player. What differs per
 * player lives in an {@link AbilityInstance}. Subclass it and override what the ability needs; whether a use is
 * allowed is decided by {@link AbilityRules}.
 */
public abstract class Ability {

    private final String id;
    private final Activation activation;

    /**
     * @param id unique id, {@code modId:name}, for example {@code demo:fireball}
     * @param activation how a key press uses the ability
     */
    protected Ability(String id, Activation activation) {
        this.id = Guard.notBlank(id, "id");
        this.activation = Guard.notNull(activation, "activation");
    }

    public final String id() {
        return id;
    }

    public final Activation activation() {
        return activation;
    }

    /**
     * The name players see.
     *
     * @return by default the id's name part in title case: {@code demo:fire-bolt} is "Fire Bolt"
     */
    public String displayName() {
        return titleCase(id.substring(id.indexOf(':') + 1));
    }

    /** The name players see, with its translation key; by default fixed text made from the display name. */
    public Text nameText() {
        return Text.of(displayName());
    }

    /**
     * Whether a use moves the player who made it, as a hook or a dash does. A frozen player is refused such a
     * use before anything is spent. An ability that does not say so is used as any other.
     *
     * @return by default false
     */
    public boolean movesUser() {
        return false;
    }

    /**
     * Items each use takes from the player, next to its energy cost: reagents, ammunition, an offering.
     * Switching a toggle off costs nothing.
     *
     * @return the items; by default none
     */
    public java.util.List<ItemCost> items() {
        return java.util.List.of();
    }

    /**
     * Words that use the ability when its owner says them in chat: a spell spoken aloud, a system call.
     * Capitals, punctuation and extra spaces do not matter.
     *
     * @return the words, or empty for an ability that is not spoken
     */
    public String incantation() {
        return "";
    }

    /**
     * @return a sentence or two about what the ability does, shown on the skill wheel; by default nothing
     */
    public String description() {
        return "";
    }

    /** What the ability does, with its translation key; by default fixed text made from the description. */
    public Text descriptionText() {
        return Text.of(description());
    }

    /**
     * The picture of the ability in the HUD and the skill wheel.
     *
     * @return the name of one of HelixCore's icons, such as {@code fang} or {@code bolt}, or the path of your own
     *     square image relative to {@code Common/UI/Custom/}, such as {@code Pages/MyMod/Icons/storm.png}; by
     *     default none, and the name is written instead
     */
    public String icon() {
        return "";
    }

    /**
     * Where the skill wheel lists the ability: its inner ring.
     *
     * @return by default the id's mod part in title case: {@code demo:fire-bolt} is under "Demo"
     */
    public String category() {
        return titleCase(id.contains(":") ? id.substring(0, id.indexOf(':')) : "Other");
    }

    /**
     * A sub-list within the category, shown as the wheel's middle ring when a category has more than one.
     *
     * @return by default none
     */
    public String group() {
        return "";
    }

    /**
     * @return the ids of the forms using this ability can put its user in; a player who owns it has learned them
     */
    public java.util.List<String> entersForm() {
        return java.util.List.of();
    }

    private static String titleCase(String text) {
        StringBuilder name = new StringBuilder();
        for (String word : text.split("[-_. ]+")) {
            if (!word.isEmpty()) {
                name.append(name.isEmpty() ? "" : " ")
                        .append(Character.toUpperCase(word.charAt(0)))
                        .append(word.substring(1));
            }
        }
        return name.toString();
    }

    /**
     * How the ability is charged, for one whose activation is {@link Activation#CHARGE}. In {@code onUse} the
     * use says how long it was charged and which tier it reached.
     *
     * @return the charge; by default one tier reached at once, which makes the two presses a wind-up
     */
    public Charge charge() {
        return Charge.reaching(0);
    }

    /**
     * The variants of the ability a player switches between, such as {@code Bolt} and {@code Chain}. The first
     * is the one a player starts with.
     *
     * @return the names of the modes; none by default
     */
    public List<String> modes() {
        return List.of();
    }

    /**
     * @param instance a player's state of this ability
     * @return the mode the player has it in: the one they chose, or the first; empty if it has no modes
     */
    public final String mode(AbilityInstance instance) {
        List<String> all = modes();
        return all.contains(instance.mode()) ? instance.mode() : all.isEmpty() ? "" : all.get(0);
    }

    /**
     * How often a player may use the ability in one day of the server's clock.
     *
     * @return the limit; zero, the default, for no limit
     */
    public int dailyUses() {
        return 0;
    }

    /**
     * How long the ability cannot be used again: after a press, or after a toggle turns off.
     *
     * @param instance the player's state, for abilities that cool down faster with mastery
     * @return the cooldown; none by default
     */
    public Duration cooldown(AbilityInstance instance) {
        return Duration.ZERO;
    }

    /**
     * What a press, or turning a toggle on, spends.
     *
     * @return the cost; nothing by default
     */
    public Optional<Cost> cost() {
        return Optional.empty();
    }

    /**
     * The highest mastery a player can reach; each use adds one.
     *
     * @return the maximum; zero (no mastery) by default
     */
    public double maxMastery() {
        return 0;
    }

    /**
     * Runs after an allowed use, with the cost already spent. Called on a background thread: move world work to
     * the world's thread.
     *
     * @param player who used the ability
     * @param use what the press did and the player's new state
     */
    public void onUse(PlayerId player, AbilityUse use) {}

    /**
     * Runs when a combo whose result is this ability is completed, after the last step's own {@link #onUse}.
     *
     * @param player who completed the combo
     * @param match the combo, and whether its timing was perfect
     */
    public void onCombo(PlayerId player, ComboMatch match) {}
}
