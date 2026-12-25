package net.ofatech.helixcore.domain.model.individual;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.helixcore.domain.model.creature.CreatureMemory;

/**
 * The saved record of one creature. The record is the creature; a body is only its picture and can be made again.
 *
 * @param name null when it has none, such as after an admin reset it
 * @param body the id of the last body made for it, null if it could not be spawned; it does not say whether one is
 *     out now
 */
public record Individual(UUID id, UUID owner, String summonId, String name, UUID body, Lived lived) {

    /**
     * The level and memory the record keeps for its creature. Null until a body first had them; from then on the
     * record is the truth and a body is given them.
     *
     * @param level 0 for none
     */
    public record Lived(int level, CreatureMemory memory) {

        public Lived {
            Guard.notNull(memory, "memory");
        }
    }

    public Individual(UUID id, UUID owner, String summonId, String name, UUID body) {
        this(id, owner, summonId, name, body, null);
    }

    public static final int LONGEST_NAME = 32;

    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{M}\\p{N} '.\\-]+");

    // Drawn as nothing although Unicode counts them as letters or marks: fillers, joiners and variation selectors.
    private static final Pattern UNSEEN = Pattern.compile(
            "[\\x{034F}\\x{115F}\\x{1160}\\x{17B4}\\x{17B5}\\x{180B}-\\x{180F}\\x{3164}\\x{FE00}-\\x{FE0F}"
                    + "\\x{FFA0}\\x{E0100}-\\x{E01EF}]");

    public Individual {
        Guard.notNull(id, "id");
        Guard.notNull(owner, "owner");
        Guard.notBlank(summonId, "summonId");
    }

    /**
     * The one check of a name, for screen, command and API.
     *
     * @return the name without outer spaces; empty when it is not allowed
     */
    public static Optional<String> clean(String name) {
        return Optional.ofNullable(name)
                .map(String::strip)
                .filter(found -> !found.isEmpty()
                        && found.length() <= LONGEST_NAME
                        && NAME.matcher(found).matches()
                        && !UNSEEN.matcher(found).find()
                        && found.codePoints().anyMatch(Character::isLetterOrDigit));
    }

    public Individual named(String next) {
        return new Individual(id, owner, summonId, next, body, lived);
    }

    public Individual calling(UUID next) {
        return new Individual(id, owner, summonId, name, next, lived);
    }

    public Individual living(Lived next) {
        return new Individual(id, owner, summonId, name, body, next);
    }
}
