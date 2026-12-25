package net.ofatech.helixcore.domain.model.item;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.progress.Requirement;

/**
 * A weapon that grows with its wielder and has states it is released into: a blade that is sealed, then
 * released, then released again. Each stage is a moveset of its own: what the wielder has while the weapon is
 * in it.
 *
 * <p>Two things are separate. A stage is <em>unlocked</em> for good, once the weapon has the experience and the
 * wielder is what the stage needs. An unlocked stage is <em>released</em> for a while, in a fight, and the weapon
 * goes back to its first stage when it is sealed, put away, or its upkeep can no longer be paid.
 *
 * @param id unique id, for example {@code mymod:zangetsu}
 * @param name the name players see
 * @param itemId the id of the game item that is the weapon; the wielder must hold it. Empty for a weapon that
 *     is part of the body and always at hand
 * @param xpFrom how much experience the weapon gains each time a signal fires for its wielder, such as
 *     {@code kill} or {@code hit}
 * @param stages the stages, the first being the weapon as it is found; at least one
 */
public record Weapon(String id, String name, String itemId, Map<String, Long> xpFrom, List<Stage> stages) {

    /**
     * One state of the weapon.
     *
     * @param name the name players see, such as {@code Shikai}
     * @param xp the weapon experience it takes to unlock it
     * @param needs what the wielder must be to unlock it: a level, a trait, a karma, a node, a mastery
     * @param gives what the wielder has while the weapon is in this stage: its abilities, traits, looks, trail
     * @param upkeep what holding the weapon in this stage costs every second; without it the stage lasts until
     *     the weapon is sealed
     * @param notice what the wielder is told when they unlock it; empty for nothing
     */
    public record Stage(
            String name,
            long xp,
            List<Requirement> needs,
            List<Contribution> gives,
            Optional<Cost> upkeep,
            String notice) {

        public Stage {
            Guard.notBlank(name, "name");
            Guard.notNull(upkeep, "upkeep");
            Guard.notNull(notice, "notice");
            needs = List.copyOf(Guard.notNull(needs, "needs"));
            gives = List.copyOf(Guard.notNull(gives, "gives"));
        }
    }

    /**
     * What is saved about one player's weapons.
     *
     * @param xp the experience of each weapon, by weapon id
     * @param unlocked the number of the highest stage unlocked of each weapon, from 0
     */
    public record State(Map<String, Long> xp, Map<String, Integer> unlocked) {

        public static final State EMPTY = new State(Map.of(), Map.of());

        public State {
            xp = xp == null ? Map.of() : Map.copyOf(xp);
            unlocked = unlocked == null ? Map.of() : Map.copyOf(unlocked);
        }

        public long xp(String weaponId) {
            return xp.getOrDefault(weaponId, 0L);
        }

        public int unlocked(String weaponId) {
            return unlocked.getOrDefault(weaponId, 0);
        }

        public State withXp(String weaponId, long value) {
            Map<String, Long> next = new HashMap<>(xp);
            next.put(weaponId, value);
            return new State(next, unlocked);
        }

        public State withUnlocked(String weaponId, int stage) {
            Map<String, Integer> next = new HashMap<>(unlocked);
            next.put(weaponId, stage);
            return new State(xp, next);
        }
    }

    public Weapon {
        Guard.notBlank(id, "id");
        Guard.notBlank(name, "name");
        Guard.notNull(itemId, "itemId");
        xpFrom = Map.copyOf(Guard.notNull(xpFrom, "xpFrom"));
        stages = List.copyOf(Guard.notNull(stages, "stages"));
        if (stages.isEmpty()) {
            throw new DomainException("The weapon " + id + " needs at least one stage");
        }
    }

    /**
     * @param state a player's weapons
     * @param facts the player
     * @return why the next stage cannot be unlocked yet; empty if it can, or if there is no next stage
     */
    public Optional<String> blocked(State state, Requirement.Facts facts) {
        return unready(state, facts).map(Text::fallbackText);
    }

    /**
     * @return {@link #blocked} with its language key
     */
    public Optional<Text> unready(State state, Requirement.Facts facts) {
        int next = state.unlocked(id) + 1;
        if (next >= stages.size()) {
            return Optional.empty();
        }
        Stage stage = stages.get(next);
        if (state.xp(id) < stage.xp()) {
            return Optional.of(
                    Text.key("helixcore.requirement.weapon_xp", "{name} needs {xp} experience; it has {have}")
                            .with("name", name, "xp", stage.xp(), "have", state.xp(id)));
        }
        return stage.needs().stream()
                .map(need -> need.unmet(facts).map(need::why))
                .flatMap(Optional::stream)
                .findFirst();
    }
}
