package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.combo.Combo;

/**
 * Abilities and combos: mods register them, players are granted them, put them in slots and use them with keys. Get
 * it with {@link HelixCoreApi#abilities()}.
 *
 * <pre>{@code
 * AbilitiesApi abilities = HelixCoreApi.get().abilities();
 * abilities.register(new Fireball());
 * abilities.grant(playerId, "mymod:fireball");
 * }</pre>
 */
public interface AbilitiesApi {

    /** How many ability slots a player has; slots are numbered from 1. */
    int SLOTS = 6;

    /**
     * Registers an ability; registering the same id again replaces it and keeps players' state.
     *
     * @param ability the ability
     */
    default void register(Ability ability) {
        register(HelixCoreApi.UNNAMED_MOD, 0, ability);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param ability what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Ability ability);

    /**
     * @param abilityId an ability's id
     * @return the registered ability, or empty
     */
    Optional<Ability> find(String abilityId);

    /**
     * Registers a combo; registering the same id again replaces it. A player can do a combo when they own the
     * ability of every step. Its result must be a registered ability; it need not be owned.
     *
     * @param combo the combo
     */
    default void register(Combo combo) {
        register(HelixCoreApi.UNNAMED_MOD, 0, combo);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param combo what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Combo combo);

    /**
     * Lets a player use an ability.
     *
     * @param player the player
     * @param abilityId the ability's id
     * @return the ability, {@code Ability.Unknown}, or {@code Ability.Interrupted} when nothing changed because
     *     the player left and came back while it was made
     */
    Result<Ability> grant(PlayerId player, String abilityId);

    /**
     * Takes an ability from a player: it leaves their slots and, if it is a toggle that is on, turns off. Their
     * mastery is kept. Does nothing if they do not have it.
     *
     * @param player the player
     * @param abilityId the ability's id
     */
    void revoke(PlayerId player, String abilityId);

    /**
     * Uses an ability as if the player pressed its key.
     *
     * @param player the player
     * @param abilityId the ability's id
     * @return the use, or {@code Ability.Unknown}, {@code Ability.NotOwned}, {@code Ability.Refused},
     *     {@code Ability.OnCooldown}, {@code Ability.NotEnoughEnergy}, {@code Ability.MissingItems},
     *     {@code Ability.Busy} while their last ability is still being paid for, or {@code Ability.Interrupted}
     *     when the player left or lost the ability, or its mode or mastery changed, while it was on its way, or
     *     {@code Ability.Failed} when the ability could not say its own cost or other facts; nothing is paid
     */
    Result<AbilityUse> use(PlayerId player, String abilityId);

    /**
     * Lets a mod refuse uses: a silenced player, a no-magic area. Asked after the player is known to own the
     * ability and before anything is spent. Turning a toggle off is never asked: it is always allowed.
     *
     * @param check answers with the reason to show the player, or empty to let the use go on; the use fails with
     *     {@code Ability.Refused}
     */
    void beforeUse(BiFunction<PlayerId, Ability, Optional<String>> check);

    /**
     * Says why a player cannot use an ability right now for a reason other than its cooldown or its cost: a
     * {@link #beforeUse} check refuses it, or its daily limit is reached. Screens show it as a lock.
     *
     * @param player the player
     * @param abilityId the ability
     * @return the reason; empty if nothing locks it, or it is a toggle that is on (turning off is always allowed)
     */
    Optional<String> locked(PlayerId player, String abilityId);

    /**
     * The ability this player used last, whether or not they still have it. Kept only until they leave.
     */
    Optional<String> lastUsed(PlayerId player);

    /**
     * @return the combo the player is part of the way through and can still go on with, for a HUD to show
     */
    Optional<net.ofatech.helixcore.domain.model.combo.ComboMatcher.Progress> comboProgress(PlayerId player);

    /**
     * Switches a toggled ability off without running it: no {@code onUse}, no cooldown. For an ability whose
     * switching on came to nothing, such as a grab that caught nothing.
     */
    void switchOff(PlayerId player, String abilityId);

    /**
     * @param player the player
     * @param abilityId the ability
     * @return how long the player has been charging it; empty if they are not charging it now
     */
    Optional<Duration> charging(PlayerId player, String abilityId);

    /**
     * @param player the player
     * @param abilityId the ability
     * @return the mode the player has it in; empty if the ability has no modes
     */
    String mode(PlayerId player, String abilityId);

    /**
     * Switches an ability to its next mode, going round to the first after the last.
     *
     * @param player the player
     * @param abilityId the ability
     * @return the mode it is in now, or {@code Ability.Unknown}, {@code Ability.NotOwned} or
     *     {@code Ability.NoModes}
     */
    Result<String> nextMode(PlayerId player, String abilityId);

    /**
     * Puts an ability in one of a player's slots.
     *
     * @param player the player
     * @param slot the slot, from 1 to {@link #SLOTS}
     * @param abilityId the ability's id
     * @return the ability, or {@code Ability.NoSuchSlot}, {@code Ability.Unknown} or {@code Ability.NotOwned}
     */
    Result<Ability> setSlot(PlayerId player, int slot, String abilityId);

    /**
     * Uses the ability in a slot.
     *
     * @param player the player
     * @param slot the slot, from 1 to {@link #SLOTS}
     * @return the use, {@code Ability.EmptySlot}, or an error of {@link #use}
     */
    Result<AbilityUse> useSlot(PlayerId player, int slot);

    /**
     * @param player the player
     * @return the player's granted abilities, their state and their slots
     */
    PlayerAbilities of(PlayerId player);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * abilities a player does not own or has not discovered are in it.
     *
     * @return every registered ability, by id
     */
    List<Ability> registered();

    /**
     * What the screens and pickers show a player: {@link #registered()} without the ready-made powers HelixCore
     * ships that the player does not own.
     *
     * @return the abilities to show the player, by id
     */
    List<Ability> listed(PlayerId player);

    /**
     * Reads the scroll the player is holding, as {@code /hx-read} does: the scroll is used up and its ability
     * cast once.
     *
     * @return the ability, or why not, such as {@code Scrolls.None}
     */
    Result<Ability> read(PlayerId player);

    /**
     * Ends a player's cooldowns and daily limits, as {@code /hx-refresh} does. No right is asked for.
     */
    void refresh(PlayerId player);

    /**
     * A category of abilities, or one group inside it, as an admin switches it off.
     *
     * @param name {@code category} or {@code category/group}
     * @param abilityIds the abilities in it now; empty for a turned-off name that no mod registers now
     * @param off whether its abilities are turned off on this server
     */
    record AbilityGroup(String name, List<String> abilityIds, boolean off) {}

    /**
     * @return every category and group, and every turned-off name, sorted by name
     */
    List<AbilityGroup> groups();

    /**
     * Turns a category or group off for the whole server, or on again. Like the rest of this API it checks no
     * rights.
     *
     * @param name {@code category} or {@code category/group}, in any casing; a name no mod has yet is kept
     * @param off whether to turn it off
     * @return whether it was saved
     */
    Result<Void> setGroupOff(String name, boolean off);

    /**
     * @return whether the ability is in a turned-off category or group; {@code false} for one that is not registered
     */
    boolean isOff(String abilityId);
}
