package net.ofatech.helixcore.api;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.ofatech.helixcore.domain.model.hud.Theme;

/**
 * Entry point for other mods. Available once HelixCore finished {@code setup()}; declare {@code OFATech:HelixCore}
 * in your manifest {@code Dependencies} so it loads first.
 *
 * <p>When several mods register the same id, the higher priority is used, then the mod id that comes first in the
 * alphabet, whatever the loading order. A mod registering an id again replaces its own. Upper and lower case are the
 * same in an id.
 */
public interface HelixCoreApi {

    /** Version of this API contract (semantic versioning). */
    String VERSION = "0.1.0";

    /** Who registers something with a call that names no mod: all such calls count as one mod, so the last one is used. */
    String UNNAMED_MOD = "unnamed";

    /**
     * @return the running API
     * @throws IllegalStateException if HelixCore is not loaded or not set up yet
     */
    static HelixCoreApi get() {
        return find().orElseThrow(() -> new IllegalStateException("HelixCore is not set up yet"));
    }

    /**
     * @return the running API, or empty if HelixCore is not loaded or not set up yet
     */
    static Optional<HelixCoreApi> find() {
        return Optional.ofNullable(Holder.RUNNING.get());
    }

    /**
     * @return abilities and combos
     */
    AbilitiesApi abilities();

    /**
     * @return what sources give players: abilities, traits, species tags, energies and looks
     */
    PowersApi powers();

    /**
     * @return energies other than the game's Mana
     */
    EnergiesApi energies();

    /**
     * @return DNA, gene expression, species and races
     */
    GeneticsApi genetics();

    /**
     * @return the true and human-like forms of players whose race has its own body
     */
    AppearanceApi appearance();

    /**
     * @return skill trees, skill points, quests and signals
     */
    ProgressApi progress();

    /**
     * @return ropes, powered flight, effects and who a player looks at; what the ability kits are built from
     */
    MovementApi movement();

    /**
     * @return levels, experience, attributes and ranks
     */
    LevelsApi levels();

    /**
     * @return classes, jobs, titles: groups of options a player holds one of
     */
    ChoicesApi choices();

    /**
     * @return "choose one" offers: a player is shown a few options and takes one
     */
    OffersApi offers();

    /**
     * @return NPCs with powers, levels and tactics: bosses, ranked mobs
     */
    CreaturesApi creatures();

    /**
     * @return the level range of a whole world
     */
    AreasApi areas();

    /** What creatures remember about players. */
    MemoryApi memory();

    /** Who fought in Hytale's encounters, and what they are paid. */
    EncountersApi encounters();

    /** Creatures that killed a player and come back for them. */
    RivalsApi rivals();

    /** Camps of creatures that gather wood and build. */
    TribesApi tribes();

    /**
     * @return parties, guilds and clans whose members share perks
     */
    GroupsApi groups();

    /** Groups joined into factions. */
    FactionsApi factions();

    /** Contracts between two groups that the server judges by itself. */
    ContractsApi contracts();

    /**
     * @return creatures a player owns and calls to their side
     */
    SummonsApi summons();

    /**
     * @return creatures with a saved record of their own: named summons and adopted creatures
     */
    IndividualsApi individuals();

    /** @return the spells players compose for themselves */
    SpellsApi spells();

    /**
     * @return a shop paid with an energy used as a currency
     */
    ShopApi shop();

    /**
     * @return forms: shapes a player takes for a while
     */
    FormsApi forms();

    /**
     * @return items as a source of powers, and accessory slots
     */
    ItemsApi items();

    /**
     * @return running actions: what scripted abilities do
     */
    ActionsApi actions();

    /**
     * @return values a player's deeds move, such as karma
     */
    StandingsApi standings();

    /**
     * @return bars that fill from what a player does, such as rage
     */
    MetersApi meters();

    /**
     * @return powers only one player on the server can hold at a time
     */
    UniquesApi uniques();

    /**
     * @return flags of the whole server: the progress everyone shares
     */
    FlagsApi flags();

    /** The server's years and seasons, if a pack gives it a calendar. */
    CalendarApi calendar();

    /**
     * @return duels: fights two players agree to, which nobody dies of
     */
    DuelsApi duels();

    /**
     * @return places players find and travel between
     */
    TravelApi travel();

    /**
     * @return homes: places that belong to players, with a list of who has been invited in
     */
    HomesApi homes();

    /**
     * @return things that grow older: what a player is, what is bonded to them, and the items they keep
     */
    AgingApi aging();

    /**
     * @return ties between two players that deepen with age
     */
    BondsApi bonds();

    /**
     * @return rites: patterns of blocks that do something when their centre is used
     */
    RitesApi rites();

    /**
     * @return training minigames that pay an energy for the points scored
     */
    TrainingApi training();

    /**
     * @return weapons that grow with their wielder and are released into stronger states
     */
    WeaponsApi weapons();

    /**
     * @return things that worsen with time until cured, such as a venom
     */
    AfflictionsApi afflictions();

    /**
     * @return what a race needs to survive: food, water, air
     */
    NeedsApi needs();

    /**
     * @return kinds of actions, requirements, conditions and contributions your mod invents, for packs and code
     */
    KindsApi kinds();

    /**
     * @return using, giving to and talking to NPCs
     */
    NpcsApi npcs();

    /**
     * @return telling your code what happens to players
     */
    SignalsApi signals();

    BestiaryApi bestiary();

    /**
     * @return the shapes players save and build
     */
    ConstructsApi constructs();

    /**
     * @return the quest or contract a player keeps on their screen
     */
    TrackingApi tracking();

    /**
     * @return loading content written as JSON
     */
    PacksApi packs();

    /**
     * Sets the fallback look of HelixCore's own HUD and pages: one of the three that ship with HelixCore, or a folder
     * of a content mod's own asset pack. It applies to players whose ControlCore look is not Grimoire, Blood Moon or
     * Azure (such as Slate, ControlCore's default), saves nothing and leaves the server's default alone. A HUD takes
     * it at its next redraw, a page when next opened. The last call wins.
     *
     * @param theme the look
     */
    void theme(Theme theme);

    /** Where the running API is kept; only HelixCore itself publishes it. */
    final class Holder {

        static final AtomicReference<HelixCoreApi> RUNNING = new AtomicReference<>();

        private Holder() {}

        /**
         * @param api the running API, or {@code null} at shutdown
         */
        public static void publish(HelixCoreApi api) {
            RUNNING.set(api);
        }
    }
}
