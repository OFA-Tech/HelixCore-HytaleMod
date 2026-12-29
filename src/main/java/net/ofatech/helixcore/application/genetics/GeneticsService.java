package net.ofatech.helixcore.application.genetics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.api.AppearanceApi;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Later;
import net.ofatech.helixcore.application.Newest;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.power.HitTraits;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.domain.model.genetics.BodyForm;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.Gene.Expression;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.genetics.GeneticState;
import net.ofatech.helixcore.domain.model.genetics.Genome;
import net.ofatech.helixcore.domain.model.genetics.Genomes;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.RaceGifts;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.ports.GeneticsStore;
import net.ofatech.helixcore.domain.ports.PlayerFacts;

public final class GeneticsService implements GeneticsApi, AppearanceApi {

    /** The name genetics uses as a source of powers. */
    public static final String SOURCE = "genes";

    private final GeneticsStore store;
    private final PowersApi powers;
    private final PlayerFacts facts;
    private final RandomGenerator random;
    private final Clock clock;
    private final Entries<Gene> genes;
    private final Entries<Species> species;
    // The species each online player was last given the gifts of.
    private final Map<PlayerId, String> settled = new ConcurrentHashMap<>();
    // Players who joined a moment ago and whose genes, items and statuses are still being given back.
    private final Set<PlayerId> arriving = ConcurrentHashMap.newKeySet();

    /**
     * @param player a player
     * @param arriving true from the moment they join until what they had is given back; the species they are
     *     found to be in that time is the one they left as, and is not signalled
     */
    public void arriving(PlayerId player, boolean arriving) {
        if (arriving) {
            this.arriving.add(player);
        } else {
            this.arriving.remove(player);
        }
    }

    private volatile Supplier<Collection<PlayerId>> everyone = List::of;

    /** @param everyone every player the server knows, for sires saved before they were listed */
    public void everyone(Supplier<Collection<PlayerId>> everyone) {
        this.everyone = everyone;
    }

    @Override
    public Optional<PlayerId> sire(PlayerId player) {
        // Not through of(): that would keep a player who is offline in memory.
        GeneticState loaded = states.get(Guard.notNull(player, "player"));
        return (loaded != null ? loaded : store.load(player)).sire().map(PlayerId::of);
    }

    @Override
    public List<PlayerId> sired(PlayerId player) {
        return store.sired(Guard.notNull(player, "player"), everyone).stream()
                .filter(child -> sire(child).filter(player::equals).isPresent())
                .sorted(java.util.Comparator.comparing(PlayerId::value))
                .toList();
    }

    private volatile int mixing = 1;
    private final Entries<Race> races;
    private final Map<PlayerId, GeneticState> states = new ConcurrentHashMap<>();
    private final Map<PlayerId, Map<String, Temporary>> temporary = new ConcurrentHashMap<>();
    private final List<GeneTrigger> triggers = new CopyOnWriteArrayList<>();
    /** What triggers currently hold each gene at, by player then gene id; rebuilt every tick, never saved. */
    private final Map<PlayerId, Map<String, Expression>> triggered = new ConcurrentHashMap<>();

    private static final Duration BETWEEN_SWITCHES = Duration.ofSeconds(30);
    private static final double HUMAN_SHARE = 0.9;
    private final Map<PlayerId, Instant> switched = new ConcurrentHashMap<>();
    private final Entries<Predicate<PlayerId>> openings;

    private record Temporary(Expression state, Instant until) {}

    public GeneticsService(
            Tables tables,
            GeneticsStore store,
            PowersApi powers,
            PlayerFacts facts,
            RandomGenerator random,
            Clock clock) {
        genes = new Entries<>(tables, "genes", "Genes");
        species = new Entries<>(tables, "species", "Species");
        races = new Entries<>(tables, "races", "Races");
        openings = new Entries<>(
                tables, "openings", Text.key("helixcore.table.openings", "Ways to open a human-like form"));
        this.facts = facts;
        this.store = store;
        this.powers = powers;
        this.random = random;
        this.clock = clock;
    }

    @Override
    public Subscription register(String modId, int priority, Gene gene) {
        return genes.put(modId, priority, Guard.notNull(gene, "gene").id(), gene);
    }

    @Override
    public Subscription register(String modId, int priority, Species kind) {
        return species.put(modId, priority, Guard.notNull(kind, "species").id(), kind);
    }

    @Override
    public Subscription register(String modId, int priority, Race race) {
        return races.put(modId, priority, Guard.notNull(race, "race").id(), race);
    }

    @Override
    public void register(GeneTrigger trigger) {
        triggers.add(Guard.notNull(trigger, "trigger"));
    }

    public Optional<Race> race(String id) {
        return Optional.ofNullable(races.get(id));
    }

    @Override
    public List<Race> races() {
        return races.values().stream()
                .sorted((a, b) -> a.name().compareTo(b.name()))
                .toList();
    }

    /**
     * Lets a player pick their own race, once: only a character with no DNA yet may.
     *
     * @param player the player
     * @param raceId the race's id
     * @return one line to show the player
     */
    public String pick(PlayerId player, String raceId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return pick(player, raceId, Map.of());
            }
        }
    }

    /**
     * As {@link #pick(PlayerId, String)}, with the allele picked for each gene the race lets players choose.
     *
     * @return one line to show the player
     */
    public String pick(PlayerId player, String raceId, Map<String, String> choices) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (!of(player).unpicked()) {
                    return Refusals.said(
                            player, Text.key("helixcore.answer.has_dna", "Your character already has its DNA."));
                }
                Result<Genome> assigned = assign(player, raceId, choices);
                return assigned.isSuccess()
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.answer.of_race", "You are now of the race {name}.")
                                        .with(
                                                "name",
                                                Refusals.said(
                                                        player,
                                                        races.get(raceId).nameText())))
                        : Refusals.said(player, assigned.error());
            }
        }
    }

    @Override
    public Result<Genome> assign(PlayerId player, String raceId, Map<String, String> choices) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Race race = raceId == null ? null : races.get(raceId);
                if (race == null) {
                    return Result.failure(Error.notFound(
                            "Genetics.UnknownRace",
                            Text.key("helixcore.refusal.genetics_unknown_race", "There is no race {race}.")
                                    .with("race", raceId)));
                }
                return Genomes.roll(race, choices, random).onSuccess(genome -> {
                    temporary.remove(player);
                    change(
                            player,
                            new GeneticState(genome, Map.of(), Set.of(), Optional.empty(), Optional.of(race.id())));
                });
            }
        }
    }

    @Override
    public Result<Expression> express(PlayerId player, String geneId, Expression state) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return carried(player, geneId).map(gene -> {
                    change(player, of(player).withExpression(geneId, state));
                    return state;
                });
            }
        }
    }

    @Override
    public Result<Expression> expressFor(PlayerId player, String geneId, Expression state, Duration time) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                return carried(player, geneId).map(gene -> {
                    temporary
                            .computeIfAbsent(player, id -> new HashMap<>())
                            .put(geneId, new Temporary(state, clock.instant().plus(time)));
                    sync(player);
                    return state;
                });
            }
        }
    }

    @Override
    public void reveal(PlayerId player, String geneId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (of(player).genome().pairs().containsKey(geneId)) {
                    change(player, of(player).withRevealed(geneId));
                }
            }
        }
    }

    /**
     * Rolls one gene of a player again from the race they started as.
     *
     * @return the new genome, or why it could not be rolled
     */
    public Result<Genome> reroll(PlayerId player, String geneId) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Race race = of(player).race().map(races::get).orElse(null);
                Optional<Genome.Pair> pair = race == null ? Optional.empty() : Genomes.reroll(race, geneId, random);
                if (pair.isEmpty()) {
                    return Result.failure(Error.conflict(
                            "Genetics.NotRolled",
                            Text.key(
                                            "helixcore.refusal.genetics_not_rolled",
                                            "The gene {gene} is not one your race rolls.")
                                    .with("gene", geneId)));
                }
                Genome next = of(player).genome().with(geneId, pair.get());
                change(player, of(player).withGenome(next));
                return Result.success(next);
            }
        }
    }

    @Override
    public Result<Genome> mutate(PlayerId player, String geneId, String first, String second) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Gene gene = geneId == null ? null : genes.get(geneId);
                if (gene == null) {
                    return Result.failure(Error.notFound(
                            "Genetics.UnknownGene",
                            Text.key("helixcore.refusal.genetics_unknown_gene", "There is no gene {gene}.")
                                    .with("gene", geneId)));
                }
                for (String allele : new String[] {first, second}) {
                    if (allele == null || gene.allele(allele).isEmpty()) {
                        return Result.failure(Error.notFound(
                                "Genetics.UnknownAllele",
                                Text.key(
                                                "helixcore.refusal.genetics_unknown_allele",
                                                "Gene {gene} has no allele {allele}.")
                                        .with("gene", geneId, "allele", allele)));
                    }
                }
                Genome next = of(player).genome().with(geneId, new Genome.Pair(first, second));
                change(player, of(player).withGenome(next));
                return Result.success(next);
            }
        }
    }

    /** One gene as radiation changed it. */
    public record GeneChanged(String gene, Genome.Pair before, Genome.Pair after) {}

    /** Whether the player carries a gene whose author lets radiation change it, with another allele to change to. */
    public synchronized boolean open(PlayerId player) {
        return !changes(player).isEmpty();
    }

    /** Turns one allele of one such gene into another one, and keeps the gene's first pair for the cure. */
    public Optional<GeneChanged> irradiate(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                List<List<GeneChanged>> genesOpen = changes(player);
                if (genesOpen.isEmpty()) {
                    return Optional.empty();
                }
                List<GeneChanged> ways = genesOpen.get(random.nextInt(genesOpen.size()));
                GeneChanged made = ways.get(random.nextInt(ways.size()));
                GeneticState state = of(player);
                Map<String, Genome.Pair> originals = new HashMap<>(state.originals());
                originals.putIfAbsent(made.gene(), made.before());
                change(
                        player,
                        state.withGenome(state.genome().with(made.gene(), made.after()))
                                .withOriginals(originals));
                return Optional.of(made);
            }
        }
    }

    // Every change radiation could make, gene by gene.
    private List<List<GeneChanged>> changes(PlayerId player) {
        List<List<GeneChanged>> found = new ArrayList<>();
        new TreeMap<>(of(player).genome().pairs()).forEach((id, pair) -> {
            Gene gene = genes.get(id);
            if (gene == null || !gene.radiation()) {
                return;
            }
            List<GeneChanged> ways = new ArrayList<>();
            for (Gene.Allele other : gene.alleles()) {
                if (!other.id().equals(pair.first())) {
                    ways.add(new GeneChanged(id, pair, new Genome.Pair(other.id(), pair.second())));
                }
                if (!other.id().equals(pair.second())) {
                    ways.add(new GeneChanged(id, pair, new Genome.Pair(pair.first(), other.id())));
                }
            }
            if (gene.alleles().size() > 1) {
                found.add(ways);
            }
        });
        return found;
    }

    @Override
    public Result<List<String>> restore(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                GeneticState state = of(player);
                Genome genome = state.genome();
                Map<String, Genome.Pair> left = new HashMap<>(state.originals());
                List<String> restored = new ArrayList<>();
                for (var entry : new TreeMap<>(state.originals()).entrySet()) {
                    // A gene whose mod is missing is kept for later; one the player no longer carries is not put back.
                    Gene gene = genes.get(entry.getKey());
                    if (gene == null) {
                        continue;
                    }
                    left.remove(entry.getKey());
                    if (genome.pairs().containsKey(entry.getKey())) {
                        genome = genome.with(entry.getKey(), entry.getValue());
                        restored.add(entry.getKey());
                    }
                }
                if (!left.equals(state.originals())) {
                    change(player, state.withGenome(genome).withOriginals(left));
                }
                if (restored.isEmpty()) {
                    return Result.failure(Error.conflict(
                            "Genetics.NothingToRestore",
                            Text.key(
                                    "helixcore.refusal.genetics_nothing_to_restore",
                                    "There is no changed gene to restore.")));
                }
                return Result.success(restored);
            }
        }
    }

    @Override
    public Genome transmit(PlayerId giver, PlayerId receiver, Collection<String> geneIds) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                Genome next = Genomes.transmit(of(giver).genome(), of(receiver).genome(), geneIds, random);
                change(receiver, of(receiver).withGenome(next).withSire(giver.value()));
                return next;
            }
        }
    }

    @Override
    public synchronized Genome heir(PlayerId mother, PlayerId father) {
        return Genomes.heir(of(mother).genome(), of(father).genome(), random);
    }

    @Override
    public void adopt(PlayerId player, Genome genome) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                temporary.remove(player);
                change(
                        player,
                        new GeneticState(
                                Guard.notNull(genome, "genome"),
                                Map.of(),
                                Set.of(),
                                Optional.empty(),
                                Optional.empty()));
            }
        }
    }

    @Override
    public GeneticState of(PlayerId player) {
        return states.computeIfAbsent(Guard.notNull(player, "player"), store::load);
    }

    @Override
    public synchronized Optional<Expression> expression(PlayerId player, String geneId) {
        Gene gene = genes.get(geneId);
        if (gene == null || !of(player).genome().pairs().containsKey(geneId)) {
            return Optional.empty();
        }
        return Optional.of(current(player).getOrDefault(geneId, gene.initial()));
    }

    @Override
    public Optional<Species> species(PlayerId player) {
        return Species.of(powers.speciesTags(player), species.values());
    }

    @Override
    public Result<Genome> assignMixed(PlayerId player, List<String> raceIds, Map<String, String> choices) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                List<Race> parents = new java.util.ArrayList<>();
                for (String raceId : raceIds) {
                    Race race = raceId == null ? null : races.get(raceId);
                    if (race == null) {
                        return Result.failure(Error.notFound(
                                "Genetics.UnknownRace",
                                Text.key("helixcore.refusal.genetics_unknown_race", "There is no race {race}.")
                                        .with("race", raceId)));
                    }
                    parents.add(race);
                }
                return Genomes.mixed(parents, choices, random).onSuccess(genome -> {
                    temporary.remove(player);
                    // Kept as every race it came from, joined, so that what a character started as can still be told.
                    change(
                            player,
                            new GeneticState(
                                    genome,
                                    Map.of(),
                                    Set.of(),
                                    Optional.empty(),
                                    Optional.of(String.join("+", raceIds))));
                });
            }
        }
    }

    private final Set<String> resetItems = ConcurrentHashMap.newKeySet();
    private volatile java.util.function.Function<PlayerId, Optional<String>> inHand = player -> Optional.empty();
    private volatile java.util.function.BiPredicate<PlayerId, String> takeItem = (player, item) -> false;
    private volatile java.util.function.BiConsumer<PlayerId, java.util.function.BooleanSupplier> resetPage =
            (player, pay) -> {};

    /** @param itemId an item that sends whoever uses it back to the race page */
    public void raceResetItem(String itemId) {
        resetItems.add(itemId.toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * @param held the item in a player's hand
     * @param take takes one of an item from a player, or answers false
     * @param page shows a player the race page; what it is given is paid when a new race is confirmed
     */
    public void resets(
            java.util.function.Function<PlayerId, Optional<String>> held,
            java.util.function.BiPredicate<PlayerId, String> take,
            java.util.function.BiConsumer<PlayerId, java.util.function.BooleanSupplier> page) {
        inHand = held;
        takeItem = take;
        resetPage = page;
    }

    /**
     * @return empty when the player holds no race reset item, else whether the page was opened
     */
    public Optional<Result<Void>> useReset(PlayerId player) {
        return inHand.apply(player)
                .filter(item -> resetItems.contains(item.toLowerCase(java.util.Locale.ROOT)))
                .map(item -> openReset(player, () -> takeItem.test(player, item)));
    }

    @Override
    public Result<Void> offerReset(PlayerId player) {
        return openReset(player, () -> true);
    }

    private Result<Void> openReset(PlayerId player, java.util.function.BooleanSupplier pay) {
        if (!hasDna(player)) {
            return Result.failure(noDna());
        }
        resetPage.accept(player, pay);
        return Result.success(null);
    }

    private synchronized boolean hasDna(PlayerId player) {
        return !of(player).unpicked();
    }

    private static Error noDna() {
        return Error.conflict(
                "Genetics.NoDna",
                Text.key("helixcore.refusal.genetics_no_dna", "Your character has no race yet, so nothing changed."));
    }

    /**
     * Replaces a character's race and genes in one step, keeping who their sire is.
     *
     * @param pay takes what the reset costs; asked once, only when the new DNA could be made
     * @return the new DNA, or why nothing changed
     */
    public Result<Genome> reset(
            PlayerId player,
            List<String> raceIds,
            Map<String, String> choices,
            java.util.function.BooleanSupplier pay) {
        if (!hasDna(player)) {
            return Result.failure(noDna());
        }
        Result<Genome> rolled = roll(raceIds, choices);
        if (!rolled.isSuccess()) {
            return rolled;
        }
        // Outside the lock: taking an item waits for the player's world.
        if (!pay.getAsBoolean()) {
            return Result.failure(Error.conflict(
                    "Genetics.ResetItemGone",
                    Text.key(
                            "helixcore.refusal.genetics_reset_item_gone",
                            "You no longer have the item, so nothing changed.")));
        }
        try (var _ = Later.hold()) {
            synchronized (this) {
                temporary.remove(player);
                change(
                        player,
                        new GeneticState(
                                rolled.value(),
                                Map.of(),
                                Set.of(),
                                of(player).sire(),
                                Optional.of(String.join("+", raceIds))));
                return rolled;
            }
        }
    }

    private synchronized Result<Genome> roll(List<String> raceIds, Map<String, String> choices) {
        List<Race> parents = new java.util.ArrayList<>();
        for (String raceId : raceIds) {
            Race race = raceId == null ? null : races.get(raceId);
            if (race == null) {
                return Result.failure(Error.notFound(
                        "Genetics.UnknownRace",
                        Text.key("helixcore.refusal.genetics_unknown_race", "There is no race {race}.")
                                .with("race", raceId)));
            }
            parents.add(race);
        }
        return parents.size() == 1
                ? Genomes.roll(parents.getFirst(), choices, random)
                : Genomes.mixed(parents, choices, random);
    }

    /**
     * {@link #reset}, answering with one line to show the player.
     */
    public String repick(
            PlayerId player,
            List<String> raceIds,
            Map<String, String> choices,
            java.util.function.BooleanSupplier pay) {
        Result<Genome> done = reset(player, raceIds, choices, pay);
        if (!done.isSuccess()) {
            return Refusals.said(player, done.error());
        }
        String names = raceIds.stream()
                .map(id -> Refusals.said(player, races.get(id).nameText()))
                .collect(java.util.stream.Collectors.joining(", "));
        return Refusals.said(
                player,
                raceIds.size() == 1
                        ? Text.key("helixcore.answer.of_race", "You are now of the race {name}.")
                                .with("name", names)
                        : Text.key("helixcore.answer.blood_of", "Your blood is of {names}.")
                                .with("names", names));
    }

    /**
     * As {@link #pick(PlayerId, String, Map)}, for a character of one race or of several.
     *
     * @return one line to show the player
     */
    public String pick(PlayerId player, List<String> raceIds, Map<String, String> choices) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                if (raceIds.size() == 1) {
                    return pick(player, raceIds.get(0), choices);
                }
                if (!of(player).unpicked()) {
                    return Refusals.said(
                            player, Text.key("helixcore.answer.has_dna", "Your character already has its DNA."));
                }
                Result<Genome> assigned = assignMixed(player, raceIds, choices);
                return assigned.isSuccess()
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.answer.blood_of", "Your blood is of {names}.")
                                        .with(
                                                "names",
                                                raceIds.stream()
                                                        .map(id -> Refusals.said(
                                                                player,
                                                                races.get(id).nameText()))
                                                        .collect(java.util.stream.Collectors.joining(", "))))
                        : Refusals.said(player, assigned.error());
            }
        }
    }

    @Override
    public RaceGifts gifts(String raceId, Map<String, String> choices) {
        Race race = races().stream()
                .filter(one -> one.id().equals(raceId))
                .findFirst()
                .orElse(null);
        if (race == null) {
            return new RaceGifts(java.util.List.of(), false);
        }
        Map<String, Genome.Pair> sure = new java.util.HashMap<>();
        boolean chance = false;
        // Species tags an open gene may still bring.
        Set<String> open = new java.util.HashSet<>();
        for (var locus : race.loci().entrySet()) {
            String only = null;
            switch (locus.getValue()) {
                case Race.Fixed fixed -> sure.put(locus.getKey(), new Genome.Pair(fixed.first(), fixed.second()));
                case Race.Chosen chosen -> {
                    String picked =
                            chosen.options().size() == 1 ? chosen.options().get(0) : choices.get(locus.getKey());
                    only = picked != null && chosen.options().contains(picked) ? picked : null;
                }
                case Race.Rolled rolled -> {
                    Gene gene = genes.get(locus.getKey());
                    if (rolled.weights().size() == 1) {
                        only = rolled.weights().keySet().iterator().next();
                    } else {
                        chance |= gene != null && gene.initial() == Gene.Expression.ACTIVE;
                    }
                }
            }
            if (only != null) {
                sure.put(locus.getKey(), new Genome.Pair(only, only));
            } else if (!(locus.getValue() instanceof Race.Fixed)) {
                Gene gene = genes.get(locus.getKey());
                if (gene != null && gene.initial() == Gene.Expression.ACTIVE) {
                    var alleles = locus.getValue() instanceof Race.Chosen chosen
                            ? chosen.options()
                            : ((Race.Rolled) locus.getValue()).weights().keySet();
                    alleles.forEach(allele -> open.addAll(tags(gives(locus.getKey(), allele))));
                }
            }
        }
        // With nothing switched by hand, only the genes that start active show.
        return withSpecies(
                new Genome(sure).phenotype(Map.of(), id -> Optional.ofNullable(genes.get(id))), open, chance);
    }

    // Adds what the sure species give, as settle does, and drops what a species still open could take or change.
    private RaceGifts withSpecies(
            java.util.List<net.ofatech.helixcore.domain.model.power.Contribution> fromGenes,
            Set<String> open,
            boolean chance) {
        Set<String> tags = tags(fromGenes);
        Optional<Species> now = Species.of(tags, species.values());
        // A species may give the tag of another.
        while (now.isPresent() && tags.addAll(tags(now.get().gives()))) {
            now = Species.of(tags, species.values());
        }
        var gives = new java.util.ArrayList<>(fromGenes);
        now.ifPresent(kind -> gives.addAll(kind.gives()));
        Set<String> removed = new java.util.HashSet<>(now.map(Species::removes).orElse(java.util.List.of()));
        Set<String> possible = new java.util.HashSet<>(tags);
        possible.addAll(open);
        java.util.List<Species> maybe = new java.util.ArrayList<>();
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Species kind : species.values()) {
                if (possible.containsAll(kind.tags()) && !tags.containsAll(kind.tags()) && !maybe.contains(kind)) {
                    maybe.add(kind);
                    possible.addAll(tags(kind.gives()));
                    grew = true;
                }
            }
        }
        Set<String> rescaled = new java.util.HashSet<>();
        for (Species kind : maybe) {
            removed.addAll(kind.removes());
            kind.scales().forEach((trait, factor) -> {
                if (factor != 1) {
                    rescaled.add(trait);
                }
            });
        }
        // As in play, a species never removes a species tag.
        gives.removeIf(given -> !(given instanceof net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag)
                        && removed.contains(PowerService.idOf(given))
                || given instanceof net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus bonus
                        && (rescaled.contains(bonus.traitId()) || rescaled.contains("*")));
        return new RaceGifts(gives, chance, now.map(Species::scales).orElse(Map.of()));
    }

    private static Set<String> tags(java.util.List<net.ofatech.helixcore.domain.model.power.Contribution> given) {
        Set<String> tags = new java.util.HashSet<>();
        for (var one : given) {
            if (one instanceof net.ofatech.helixcore.domain.model.power.Contribution.SpeciesTag tag) {
                tags.add(tag.tag());
            }
        }
        return tags;
    }

    /** @return what an allele of a gene gives; empty for a gene or allele that is not registered */
    public java.util.List<net.ofatech.helixcore.domain.model.power.Contribution> gives(String geneId, String alleleId) {
        Gene gene = genes.get(geneId);
        return gene == null
                ? java.util.List.of()
                : gene.allele(alleleId).map(Gene.Allele::gives).orElse(java.util.List.of());
    }

    @Override
    public void mixing(int most) {
        mixing = Math.max(1, most);
    }

    /**
     * @return how many races one new character can be of on the race page
     */
    public int mixing() {
        return mixing;
    }

    /**
     * Gives a player what their species gives and removes what it removes, until they are of another. Called whenever
     * what a player has changes, since that is when their species can.
     *
     * @return the id of the species they became, if it changed; empty if it is the one they were
     */
    public Optional<String> settle(PlayerId player) {
        Optional<Species> now = species(player);
        String id = now.map(Species::id).orElse("");
        String before = settled.put(player, id);
        if (id.equals(before == null ? "" : before)) {
            return Optional.empty();
        }
        // While they arrive, what they are is put together piece by piece: none of it is a change.
        boolean returning = arriving.contains(player);
        // Setting it changes what the player has, which calls back here: by then it is settled, and stops.
        powers.suppress(
                player,
                "species",
                now.map(species -> Set.copyOf(species.removes())).orElse(Set.of()));
        powers.scale(player, "species", now.map(Species::scales).orElse(Map.of()));
        powers.set(player, "species", now.map(Species::gives).orElse(List.of()));
        return returning ? Optional.empty() : Optional.of(id);
    }

    /** Settles what the player is, and gives the signal to fire if they just became a species. */
    public Optional<String> speciesSignal(PlayerId player) {
        return settle(player).filter(id -> !id.isEmpty()).map(id -> "species:" + id);
    }

    @Override
    public synchronized Set<String> visibleGenes(PlayerId player) {
        Set<String> visible = new TreeSet<>(of(player).revealed());
        for (String geneId : of(player).genome().pairs().keySet()) {
            expression(player, geneId)
                    .filter(state -> state != Expression.DORMANT)
                    .ifPresent(state -> visible.add(geneId));
        }
        return visible;
    }

    /** Gives a player who joined what their DNA gives them. */
    public void load(PlayerId player) {
        try (var _ = Later.hold()) {
            synchronized (this) {
                sync(player);
            }
        }
    }

    /** Ends temporary expressions whose time is up and checks the triggers; called every second. */
    public void tick() {
        Instant now = clock.instant();
        Map<PlayerId, Set<String>> carried = new HashMap<>();
        try (var _ = Later.hold()) {
            synchronized (this) {
                for (PlayerId player : states.keySet()) {
                    carried.put(player, Set.copyOf(of(player).genome().pairs().keySet()));
                }
            }
        }
        // Asked outside the lock: a condition may wait for the player's world, which may want this lock.
        Map<PlayerId, Map<String, Expression>> holding = new HashMap<>();
        // What a condition of an addon throws is thrown on once everybody's genes are set.
        try (var _ = Later.hold()) {
            carried.forEach((player, genes) -> {
                Map<String, Expression> held = new HashMap<>();
                for (GeneTrigger trigger : triggers) {
                    Later.guarded(() -> {
                        if (genes.contains(trigger.geneId())
                                && trigger.condition().holds(player, facts)) {
                            held.put(trigger.geneId(), trigger.state());
                        }
                    });
                }
                holding.put(player, held);
            });
            synchronized (this) {
                holding.forEach((player, held) -> {
                    // Not one who left while the conditions were asked.
                    if (states.containsKey(player) && !held.equals(triggered.getOrDefault(player, Map.of()))) {
                        triggered.put(player, held);
                        sync(player);
                    }
                });
                temporary.forEach((player, byGene) -> {
                    if (byGene.values().removeIf(entry -> !now.isBefore(entry.until()))) {
                        sync(player);
                    }
                });
            }
        }
    }

    /** Drops what is kept in memory for a player who left, temporary expressions included. */
    public synchronized void forget(PlayerId player) {
        settled.remove(player);
        states.remove(player);
        temporary.remove(player);
        triggered.remove(player);
    }

    private Result<Gene> carried(PlayerId player, String geneId) {
        Gene gene = geneId == null ? null : genes.get(geneId);
        return gene != null && of(player).genome().pairs().containsKey(geneId)
                ? Result.success(gene)
                : Result.failure(Error.notFound(
                        "Genetics.NotCarried",
                        Text.key(
                                        "helixcore.refusal.genetics_not_carried",
                                        "This character does not carry the gene {gene}.")
                                .with("gene", geneId)));
    }

    private Map<String, Expression> current(PlayerId player) {
        Map<String, Expression> current = new HashMap<>(of(player).expression());
        // A trigger outranks the saved state; something timed (a potion, a rite) outranks a trigger.
        current.putAll(triggered.getOrDefault(player, Map.of()));
        temporary.getOrDefault(player, Map.of()).forEach((geneId, entry) -> current.put(geneId, entry.state()));
        return current;
    }

    private void change(PlayerId player, GeneticState next) {
        states.put(player, next);
        store.save(player, next);
        sync(player);
    }

    private void sync(PlayerId player) {
        of(player);
        Later.run(() -> Newest.give(() -> gives(player), gives -> powers.set(player, SOURCE, gives)));
    }

    // Nothing for a player who left meanwhile.
    private synchronized List<Contribution> gives(PlayerId player) {
        if (!states.containsKey(player)) {
            return List.of();
        }
        GeneticState state = of(player);
        List<Contribution> all = state.genome().phenotype(current(player), id -> Optional.ofNullable(genes.get(id)));
        return state.human() ? asHuman(state, all) : all;
    }

    @Override
    public BodyForm form(PlayerId player) {
        return of(player).human() ? BodyForm.HUMAN : BodyForm.TRUE;
    }

    @Override
    public Result<BodyForm> switchForm(PlayerId player, BodyForm to) {
        Guard.notNull(to, "to");
        boolean human = to == BodyForm.HUMAN;
        // Another mod's rule is asked outside the lock: it may read what is saved about the player.
        Optional<String> race = of(player).race();
        boolean allowed = !human || opened(race, player);
        try (var _ = Later.hold()) {
            synchronized (this) {
                GeneticState state = of(player);
                if (state.human() == human) {
                    return Result.success(to);
                }
                if (human && !hasBody(state)) {
                    return Result.failure(Error.conflict(
                            "Appearance.NoHumanForm",
                            Text.key(
                                    "helixcore.refusal.appearance_no_human_form",
                                    "Your race has no human-like form.")));
                }
                if (!allowed || human && !state.race().equals(race)) {
                    return Result.failure(Error.conflict(
                            "Appearance.NotOpened",
                            Text.key(
                                    "helixcore.refusal.appearance_not_opened",
                                    "You have not unlocked the human-like form.")));
                }
                Instant now = clock.instant();
                Instant ready = switched.getOrDefault(player, Instant.MIN);
                if (now.isBefore(ready)) {
                    long seconds = Duration.between(now, ready).plusMillis(999).toSeconds();
                    return Result.failure(Error.conflict(
                            "Appearance.TooSoon",
                            Text.key(
                                            "helixcore.refusal.appearance_too_soon",
                                            "You can switch forms again in {seconds} s.")
                                    .with("seconds", seconds)));
                }
                switched.put(player, now.plus(BETWEEN_SWITCHES));
                change(player, state.withHuman(human));
                return Result.success(to);
            }
        }
    }

    private boolean opened(Optional<String> race, PlayerId player) {
        return race.map(openings::get).map(rule -> rule.test(player)).orElse(false);
    }

    /**
     * Ask before taking something back from a player. What comes back returns them to the true form, with no
     * wait, if that took the human-like form away. A rule that was not met before changes nothing.
     */
    public Runnable keepUnlocked(PlayerId player) {
        GeneticState before = of(player);
        if (!before.human() || !opened(before.race(), player)) {
            return () -> {};
        }
        return () -> {
            if (opened(before.race(), player)) {
                return;
            }
            try (var _ = Later.hold()) {
                synchronized (this) {
                    GeneticState state = of(player);
                    if (state.human()) {
                        change(player, state.withHuman(false));
                    }
                }
            }
        };
    }

    @Override
    public Subscription opening(String modId, int priority, String raceId, Predicate<PlayerId> rule) {
        return openings.put(modId, priority, Guard.notBlank(raceId, "raceId"), Guard.notNull(rule, "rule"));
    }

    // A race has a human-like form only when its own genes give it another body.
    private boolean hasBody(GeneticState state) {
        return raceGives(state).stream().anyMatch(GeneticsService::isBody);
    }

    private static boolean isBody(Contribution given) {
        return given instanceof Contribution.Look look && look.feature().equals("model");
    }

    private List<Contribution> raceGives(GeneticState state) {
        Race race = state.race().map(races::get).orElse(null);
        if (race == null) {
            return List.of();
        }
        Map<String, Genome.Pair> own = new HashMap<>(state.genome().pairs());
        own.keySet().retainAll(race.loci().keySet());
        return new Genome(own).phenotype(Map.of(), id -> Optional.ofNullable(genes.get(id)));
    }

    // No body of the race, and its bonuses 10% lower; what counts against the player stays whole.
    private List<Contribution> asHuman(GeneticState state, List<Contribution> all) {
        List<Contribution> gives = new ArrayList<>(all);
        for (Contribution one : raceGives(state)) {
            int at = gives.indexOf(one);
            if (at < 0) {
                continue;
            }
            if (isBody(one)) {
                gives.remove(at);
            } else if (one instanceof Contribution.TraitBonus bonus) {
                powers.find(bonus.traitId())
                        .filter(trait -> helps(trait, bonus.value()))
                        .ifPresent(trait -> trait.share(bonus.value(), HUMAN_SHARE)
                                .ifPresent(value -> gives.set(at, new Contribution.TraitBonus(trait.id(), value))));
            }
        }
        return gives;
    }

    private static boolean helps(Trait trait, double value) {
        double none = trait.stacking() == Trait.Stacking.MULTIPLY ? 1 : 0;
        boolean weakness =
                trait.id().startsWith(HitTraits.WEAKNESS_TO) || trait.id().startsWith(HitTraits.WEAKNESS_ITEM);
        return weakness ? value < none : value > none;
    }
}
