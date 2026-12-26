package net.ofatech.helixcore.api;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.RaceGifts;
import net.ofatech.helixcore.domain.model.genetics.Species;

/**
 * Genetics: DNA (two alleles per gene, saved), expression (which genes are on, changeable without touching DNA)
 * and what follows from them (powers, species, appearance; never saved). Get it with
 * {@link HelixCoreApi#genetics()}.
 */
public interface GeneticsApi {

    default void register(Gene gene) {
        register(HelixCoreApi.UNNAMED_MOD, 0, gene);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param gene what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Gene gene);

    default void register(Species species) {
        register(HelixCoreApi.UNNAMED_MOD, 0, species);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param species what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Species species);

    default void register(Race race) {
        register(HelixCoreApi.UNNAMED_MOD, 0, race);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param race what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Race race);

    /**
     * Registers a trigger: a gene switched by itself while a condition holds.
     *
     * @param trigger the trigger
     */
    void register(GeneTrigger trigger);

    /**
     * Starts a character over with a race's DNA: expression and discoveries are reset.
     *
     * @param player the player
     * @param raceId the race's id
     * @param choices the allele picked for each gene the race lets players choose, by gene id
     * @return the new DNA, or {@code Genetics.UnknownRace} / {@code Genetics.NotAnOption}
     */
    Result<Genome> assign(PlayerId player, String raceId, Map<String, String> choices);

    /**
     * Opens the race page for a player to start over: confirming a new race there replaces their race, genes and what
     * those gave; level, skills, creatures, groups and items stay. Nothing is taken and nothing changes until then.
     *
     * @param player the player, in the game
     * @return {@code Genetics.NoDna} for a character with no DNA yet
     */
    Result<Void> offerReset(PlayerId player);

    /**
     * Switches a gene the character carries on or off for good, without changing their DNA.
     *
     * @param player the player
     * @param geneId the gene's id
     * @param state the new state
     * @return the state, or {@code Genetics.NotCarried}
     */
    Result<Expression> express(PlayerId player, String geneId, Expression state);

    /**
     * Gives a player the DNA of a character of mixed heritage: a hybrid of two races, a tribrid of three. Each
     * race is rolled as a parent would be and the child takes an allele of each gene from each side.
     *
     * @param raceIds the races, in any order
     * @param choices the allele picked for each gene a race lets the player choose
     * @return the genome, or {@code Genetics.UnknownRace}
     */
    Result<Genome> assignMixed(PlayerId player, java.util.List<String> raceIds, Map<String, String> choices);

    /**
     * Says how many races one new character can be of on the race page: 1 for no mixing (the default), 2 for
     * hybrids, 3 for tribrids. It limits the page only; {@link #assignMixed} takes any number.
     */
    void mixing(int most);

    /**
     * Switches a gene for a while, as a full moon or a potion does; afterwards it is as it was before. Not saved:
     * it also ends when the player leaves.
     *
     * @param player the player
     * @param geneId the gene's id
     * @param state the state while it lasts
     * @param time how long it lasts
     * @return the state, or {@code Genetics.NotCarried}
     */
    Result<Expression> expressFor(PlayerId player, String geneId, Expression state, Duration time);

    /**
     * Lets the player know about a dormant gene they carry.
     *
     * @param player the player
     * @param geneId the gene's id
     */
    void reveal(PlayerId player, String geneId);

    /**
     * Rewrites one gene of a character's DNA, or gives them a gene they did not carry.
     *
     * @param player the player
     * @param geneId the gene's id
     * @param first one allele's id
     * @param second the other allele's id
     * @return the new DNA, or {@code Genetics.UnknownGene} / {@code Genetics.UnknownAllele}
     */
    Result<Genome> mutate(PlayerId player, String geneId, String first, String second);

    /**
     * Passes genes from one character to another, as a bite or a blood rite does, and records the giver as the
     * receiver's sire.
     *
     * @param giver whose alleles are passed on
     * @param receiver whose DNA changes
     * @param geneIds the genes to pass; ones the giver does not carry are skipped
     * @return the receiver's new DNA
     */
    Genome transmit(PlayerId giver, PlayerId receiver, Collection<String> geneIds);

    /**
     * Mixes two characters' DNA into a child's, one allele per gene from each. Nothing is changed or saved: give
     * the result to a character with {@link #adopt}.
     *
     * @param mother one parent
     * @param father the other parent
     * @return the child's DNA
     */
    Genome heir(PlayerId mother, PlayerId father);

    /**
     * Replaces a character's whole DNA, for example with an heir's; expression and discoveries are reset.
     *
     * @param player the player
     * @param genome the new DNA
     */
    void adopt(PlayerId player, Genome genome);

    /**
     * Cures what radiation changed: every changed gene gets the pair it had before its first change. Works whether
     * or not the setting that lets radiation change genes is on.
     *
     * @param player the player
     * @return the genes put back; a conflict if there is none
     */
    Result<List<String>> restore(PlayerId player);

    /**
     * @param player the player
     * @return the character's DNA, expression, discoveries, sire and race
     */
    GeneticState of(PlayerId player);

    /**
     * Works for a player who is offline. It asks no right: the calling mod decides who may see it.
     *
     * @param player the player
     * @return who last passed genes to this player, even if nothing else is known of them any more
     */
    Optional<PlayerId> sire(PlayerId player);

    /**
     * Works for players who are offline. It asks no right: the calling mod decides who may see it.
     *
     * @param player the player
     * @return everyone whose sire this player is, in no order that means anything
     */
    List<PlayerId> sired(PlayerId player);

    /**
     * @param player the player
     * @param geneId the gene's id
     * @return the gene's state right now, including a temporary one; empty if the character does not carry it or
     *     no mod registers it
     */
    Optional<Expression> expression(PlayerId player, String geneId);

    /**
     * @param player the player
     * @return what the character is right now, from the species tags of everything they have; empty if no species
     *     matches
     */
    Optional<Species> species(PlayerId player);

    /**
     * @param player the player
     * @return the genes the player may be shown: the carried ones that are not dormant, plus revealed ones
     */
    Set<String> visibleGenes(PlayerId player);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * races a player cannot pick are in it.
     *
     * @return every registered race, by name
     */
    List<Race> races();

    /**
     * What a race is sure to give, as the race picker shows it before the pick.
     *
     * @param choices the allele picked so far for each gene the race lets the player choose; one not picked yet is
     *     left out
     * @return nothing for a race that is not registered
     */
    RaceGifts gifts(String raceId, java.util.Map<String, String> choices);
}
