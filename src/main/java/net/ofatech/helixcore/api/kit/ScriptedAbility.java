package net.ofatech.helixcore.api.kit;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Charge;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.combo.ComboMatch;

/**
 * An ability made of actions instead of code: a fireball is a projectile and a sound, a shockwave is damage and a
 * push around the player. Data packs make these; code can too.
 *
 * <pre>{@code
 * abilities.register(new ScriptedAbility(api.actions(), new ScriptedAbility.Spec("mymod:shockwave", Activation.PRESS)
 *         .cooldown(Duration.ofSeconds(8))
 *         .cost(new Cost("mana", 30))
 *         .onUse(List.of(new Action.Damage(Target.AROUND, 5, 8), new Action.Push(Target.AROUND, 5, 12)))));
 * }</pre>
 */
public final class ScriptedAbility extends Ability {

    /** Everything a scripted ability is: its numbers, its names and what it does. */
    public static final class Spec {

        private final String id;
        private final Activation activation;
        private Text name = Text.of("");
        private String category = "";
        private String group = "";
        private String icon = "";
        private Text description = Text.of("");
        private String incantation = "";
        private java.util.List<net.ofatech.helixcore.domain.model.ability.ItemCost> items = java.util.List.of();
        private List<String> modes = List.of();
        private int dailyUses;
        private Duration cooldown = Duration.ZERO;
        private Optional<Cost> cost = Optional.empty();
        private double maxMastery;
        private Duration castTime = Duration.ZERO;
        private boolean movesUser;
        private List<Action> onUse = List.of();
        private List<Action> onOff = List.of();
        private Charge charge = Charge.reaching(0);
        private List<Action> onCharge = List.of();
        private List<List<Action>> onTiers = List.of();
        private List<Action> onCombo = List.of();
        private List<Action> onPerfectCombo = List.of();

        public Spec(String id, Activation activation) {
            this.id = id;
            this.activation = activation;
        }

        /** The name players see; by default made from the id. */
        public Spec name(String value) {
            name = Text.of(Guard.notNull(value, "name"));
            return this;
        }

        /** The name players see, with its translation key; a pack that replaces this id shows its own text. */
        public Spec name(Text value) {
            name = Guard.notNull(value, "name");
            return this;
        }

        /** Where the skill wheel lists it; by default made from the id. */
        public Spec category(String value) {
            category = Guard.notNull(value, "category");
            return this;
        }

        /** Items each use takes from the player; by default none. */
        public Spec items(java.util.List<net.ofatech.helixcore.domain.model.ability.ItemCost> value) {
            items = java.util.List.copyOf(value);
            return this;
        }

        /** Words that use it when its owner says them in chat; by default none. */
        public Spec incantation(String value) {
            incantation = value;
            return this;
        }

        /** A sentence or two about what it does, shown on the skill wheel; by default nothing. */
        public Spec description(String value) {
            description = Text.of(value);
            return this;
        }

        /** A sentence or two about what it does, with its translation key. */
        public Spec description(Text value) {
            description = Guard.notNull(value, "description");
            return this;
        }

        /** Its picture, as {@link Ability#icon()} describes; by default none. */
        public Spec icon(String value) {
            icon = Guard.notNull(value, "icon");
            return this;
        }

        /** The variants a player switches between, as {@link Ability#modes()} describes; by default none. */
        public Spec modes(List<String> value) {
            modes = List.copyOf(Guard.notNull(value, "modes"));
            return this;
        }

        /** How often it may be used in a day; zero, the default, for no limit. */
        public Spec dailyUses(int value) {
            dailyUses = value;
            return this;
        }

        public Spec group(String value) {
            group = Guard.notNull(value, "group");
            return this;
        }

        /** Whether it moves its user, as {@link Ability#movesUser()} describes; by default not. */
        public Spec movesUser(boolean value) {
            movesUser = value;
            return this;
        }

        /**
         * @param value how long the ability takes to cast; being hurt in that time breaks it, and what it cost
         *     is not given back. See {@link ActionsApi#cast}
         */
        public Spec castTime(Duration value) {
            castTime = Guard.notNull(value, "castTime");
            return this;
        }

        public Spec cooldown(Duration value) {
            cooldown = Guard.notNull(value, "cooldown");
            return this;
        }

        public Spec cost(Cost value) {
            cost = Optional.of(value);
            return this;
        }

        public Spec maxMastery(double value) {
            maxMastery = value;
            return this;
        }

        /** What a press, or turning the toggle on, does. */
        public Spec onUse(List<Action> actions) {
            onUse = List.copyOf(actions);
            return this;
        }

        /** How it is charged, for an ability whose activation is {@code CHARGE}. */
        public Spec charge(Charge value) {
            charge = Guard.notNull(value, "charge");
            return this;
        }

        /** What the first press of a charged ability does, while it gathers: a glow, a sound. */
        public Spec onCharge(List<Action> actions) {
            onCharge = List.copyOf(actions);
            return this;
        }

        /**
         * What releasing a charged ability does at each tier, the weakest first. A tier beyond the list does
         * what the last one does; with no list at all, releasing does what {@link #onUse} says.
         */
        public Spec onTiers(List<List<Action>> actions) {
            onTiers = actions.stream().map(List::copyOf).toList();
            return this;
        }

        /** What turning the toggle off does. */
        public Spec onOff(List<Action> actions) {
            onOff = List.copyOf(actions);
            return this;
        }

        /** What completing a combo whose result is this ability does. */
        public Spec onCombo(List<Action> actions) {
            onCombo = List.copyOf(actions);
            return this;
        }

        /** What a combo with perfect timing does on top of {@link #onCombo}. */
        public Spec onPerfectCombo(List<Action> actions) {
            onPerfectCombo = List.copyOf(actions);
            return this;
        }
    }

    private final ActionsApi actions;
    private final Spec spec;

    public ScriptedAbility(ActionsApi actions, Spec spec) {
        super(spec.id, spec.activation);
        this.actions = Guard.notNull(actions, "actions");
        this.spec = spec;
    }

    @Override
    public Text nameText() {
        String fallback = spec.name.fallbackText();
        return fallback.isEmpty() ? Text.of(super.displayName()) : spec.name;
    }

    @Override
    public String displayName() {
        return nameText().fallbackText();
    }

    @Override
    public String category() {
        return spec.category.isEmpty() ? super.category() : spec.category;
    }

    @Override
    public String group() {
        return spec.group;
    }

    @Override
    public Text descriptionText() {
        return spec.description;
    }

    @Override
    public String description() {
        return spec.description.fallbackText();
    }

    @Override
    public String incantation() {
        return spec.incantation;
    }

    @Override
    public java.util.List<net.ofatech.helixcore.domain.model.ability.ItemCost> items() {
        return spec.items;
    }

    @Override
    public String icon() {
        return spec.icon;
    }

    @Override
    public List<String> modes() {
        return spec.modes;
    }

    @Override
    public int dailyUses() {
        return spec.dailyUses;
    }

    @Override
    public boolean movesUser() {
        return spec.movesUser;
    }

    @Override
    public Duration cooldown(AbilityInstance instance) {
        return spec.cooldown;
    }

    @Override
    public Optional<Cost> cost() {
        return spec.cost;
    }

    @Override
    public double maxMastery() {
        return spec.maxMastery;
    }

    /**
     * @return what one use can do: one list of actions, or one for each tier of a charged ability
     */
    public List<List<Action>> uses() {
        return activation() == Activation.CHARGE && !spec.onTiers.isEmpty() ? spec.onTiers : List.of(spec.onUse);
    }

    @Override
    public List<String> entersForm() {
        return uses().stream().flatMap(ScriptedAbility::formsIn).distinct().toList();
    }

    private static Stream<String> formsIn(List<Action> actions) {
        return actions.stream().flatMap(action -> switch (action) {
            case Action.EnterForm enter -> Stream.of(enter.formId());
            case Action.If either -> Stream.concat(formsIn(either.then()), formsIn(either.otherwise()));
            case Action.Repeat repeat -> formsIn(repeat.actions());
            case Action.After after -> formsIn(after.actions());
            default -> Stream.empty();
        });
    }

    @Override
    public void onUse(PlayerId player, AbilityUse use) {
        if (use.kind() == AbilityUse.Kind.CHARGING) {
            actions.run(player, spec.onCharge);
        } else if (use.kind() == AbilityUse.Kind.RELEASED && !spec.onTiers.isEmpty()) {
            actions.cast(
                    player, category(), spec.castTime, spec.onTiers.get(Math.min(use.tier(), spec.onTiers.size() - 1)));
        } else if (use.kind() == AbilityUse.Kind.TOGGLED_OFF) {
            actions.run(player, spec.onOff);
        } else if (use.kind() == AbilityUse.Kind.TOGGLED_ON) {
            actions.run(player, spec.onUse);
        } else {
            actions.cast(player, category(), spec.castTime, spec.onUse);
        }
    }

    @Override
    public Charge charge() {
        return spec.charge;
    }

    @Override
    public void onCombo(PlayerId player, ComboMatch match) {
        actions.run(player, spec.onCombo);
        if (match.perfect()) {
            actions.run(player, spec.onPerfectCombo);
        }
    }
}
