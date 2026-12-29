package net.ofatech.helixcore;

import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleBiFunction;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.Link;
import net.ofatech.controlcore.api.PlayersApi;
import net.ofatech.controlcore.api.SavesApi;
import net.ofatech.controlcore.domain.event.ChangeRecorded;
import net.ofatech.controlcore.domain.event.PlayerEnteredWorld;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.hud.HudElement;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.model.keys.GameAction;
import net.ofatech.controlcore.domain.model.keys.Key;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.keys.KeyBinds;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.api.ActionsApi;
import net.ofatech.helixcore.api.AfflictionsApi;
import net.ofatech.helixcore.api.AreasApi;
import net.ofatech.helixcore.api.ChoicesApi;
import net.ofatech.helixcore.api.ContractsApi;
import net.ofatech.helixcore.api.CreaturesApi;
import net.ofatech.helixcore.api.EnergiesApi;
import net.ofatech.helixcore.api.FactionsApi;
import net.ofatech.helixcore.api.FormsApi;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.api.GroupsApi;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.api.ItemsApi;
import net.ofatech.helixcore.api.KindsApi;
import net.ofatech.helixcore.api.LevelsApi;
import net.ofatech.helixcore.api.MetersApi;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.helixcore.api.PacksApi;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.api.ProgressApi;
import net.ofatech.helixcore.api.ShopApi;
import net.ofatech.helixcore.api.SignalsApi;
import net.ofatech.helixcore.api.StandingsApi;
import net.ofatech.helixcore.api.SummonsApi;
import net.ofatech.helixcore.api.WeaponsApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.Tables;
import net.ofatech.helixcore.application.ability.AbilitiesBuiltIns;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.ability.DiscoveryService;
import net.ofatech.helixcore.application.ability.FlightPowers;
import net.ofatech.helixcore.application.action.ActionService;
import net.ofatech.helixcore.application.action.ConstructService;
import net.ofatech.helixcore.application.action.RiteService;
import net.ofatech.helixcore.application.contract.ContractAdmin;
import net.ofatech.helixcore.application.contract.ContractCommands;
import net.ofatech.helixcore.application.contract.ContractNews;
import net.ofatech.helixcore.application.contract.ContractService;
import net.ofatech.helixcore.application.contract.ContractSettings;
import net.ofatech.helixcore.application.contract.ContractWords;
import net.ofatech.helixcore.application.contract.CreatureDeeds;
import net.ofatech.helixcore.application.contract.GearCommands;
import net.ofatech.helixcore.application.contract.GearMoves;
import net.ofatech.helixcore.application.contract.ItemTransfers;
import net.ofatech.helixcore.application.creature.AreaService;
import net.ofatech.helixcore.application.creature.CreatureGearPowers;
import net.ofatech.helixcore.application.creature.CreatureMemoryService;
import net.ofatech.helixcore.application.creature.CreatureService;
import net.ofatech.helixcore.application.creature.EncounterCommands;
import net.ofatech.helixcore.application.creature.EncounterService;
import net.ofatech.helixcore.application.creature.HunterVisits;
import net.ofatech.helixcore.application.duel.DuelService;
import net.ofatech.helixcore.application.genetics.GeneticsService;
import net.ofatech.helixcore.application.group.BondService;
import net.ofatech.helixcore.application.group.CreatureHarm;
import net.ofatech.helixcore.application.group.DiplomacyCommands;
import net.ofatech.helixcore.application.group.FactionCommands;
import net.ofatech.helixcore.application.group.GroupService;
import net.ofatech.helixcore.application.group.GroupSettings;
import net.ofatech.helixcore.application.group.RelationNews;
import net.ofatech.helixcore.application.hud.HubPages;
import net.ofatech.helixcore.application.hud.HubSession;
import net.ofatech.helixcore.application.hud.HubTabs;
import net.ofatech.helixcore.application.hud.HudLooks;
import net.ofatech.helixcore.application.hud.NoticeService;
import net.ofatech.helixcore.application.hud.PlayerTabs;
import net.ofatech.helixcore.application.hud.SlotHudService;
import net.ofatech.helixcore.application.hud.TreeSession;
import net.ofatech.helixcore.application.hud.WheelSession;
import net.ofatech.helixcore.application.item.EquipmentService;
import net.ofatech.helixcore.application.item.WeaponService;
import net.ofatech.helixcore.application.kind.KindsService;
import net.ofatech.helixcore.application.need.AfflictionService;
import net.ofatech.helixcore.application.need.AgingService;
import net.ofatech.helixcore.application.need.NeedService;
import net.ofatech.helixcore.application.need.WeaknessesBuiltIns;
import net.ofatech.helixcore.application.power.EnergyService;
import net.ofatech.helixcore.application.power.FormService;
import net.ofatech.helixcore.application.power.Frozen;
import net.ofatech.helixcore.application.power.MeterService;
import net.ofatech.helixcore.application.power.PowerService;
import net.ofatech.helixcore.application.power.UniqueService;
import net.ofatech.helixcore.application.progress.ChoiceService;
import net.ofatech.helixcore.application.progress.FlagService;
import net.ofatech.helixcore.application.progress.HomeService;
import net.ofatech.helixcore.application.progress.LevelService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.application.progress.QuestSettings;
import net.ofatech.helixcore.application.progress.ShopService;
import net.ofatech.helixcore.application.progress.SignalService;
import net.ofatech.helixcore.application.progress.StandingService;
import net.ofatech.helixcore.application.progress.TrainingService;
import net.ofatech.helixcore.application.progress.TravelService;
import net.ofatech.helixcore.application.rival.RivalCommands;
import net.ofatech.helixcore.application.rival.RivalService;
import net.ofatech.helixcore.application.rival.RivalSettings;
import net.ofatech.helixcore.application.runtime.HelixCommands;
import net.ofatech.helixcore.application.runtime.Versions;
import net.ofatech.helixcore.application.summon.Bodies;
import net.ofatech.helixcore.application.summon.SummonService;
import net.ofatech.helixcore.application.summon.SummonSettings;
import net.ofatech.helixcore.application.tribe.Builder;
import net.ofatech.helixcore.application.tribe.CampAdmin;
import net.ofatech.helixcore.application.tribe.CampDriver;
import net.ofatech.helixcore.application.tribe.CampLife;
import net.ofatech.helixcore.application.tribe.CampTrees;
import net.ofatech.helixcore.application.tribe.Founding;
import net.ofatech.helixcore.application.tribe.Ground;
import net.ofatech.helixcore.application.tribe.Lumber;
import net.ofatech.helixcore.application.tribe.SurveyedLand;
import net.ofatech.helixcore.application.tribe.Surveyor;
import net.ofatech.helixcore.application.tribe.TickBudget;
import net.ofatech.helixcore.application.tribe.TribeSettings;
import net.ofatech.helixcore.domain.model.ability.Discovery;
import net.ofatech.helixcore.domain.model.ability.PlayerAbilities;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.action.Blueprint;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.creature.EncounterReward;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.group.Faction;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.model.hud.Theme;
import net.ofatech.helixcore.domain.model.individual.Individual;
import net.ofatech.helixcore.domain.model.item.AccessorySlot;
import net.ofatech.helixcore.domain.model.item.Weapon;
import net.ofatech.helixcore.domain.model.need.Affliction;
import net.ofatech.helixcore.domain.model.need.Aging;
import net.ofatech.helixcore.domain.model.power.FormSave;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.power.Trait;
import net.ofatech.helixcore.domain.model.progress.Choice;
import net.ofatech.helixcore.domain.model.progress.Leveling;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.Routine;
import net.ofatech.helixcore.domain.model.progress.SkillTree;
import net.ofatech.helixcore.domain.model.progress.Standing;
import net.ofatech.helixcore.domain.model.rival.RivalChoice;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.model.world.Waypoint;
import net.ofatech.helixcore.domain.ports.AbilityStore;
import net.ofatech.helixcore.domain.ports.Energy;
import net.ofatech.helixcore.domain.ports.ItemMover;
import net.ofatech.helixcore.domain.ports.RivalFacts;
import net.ofatech.helixcore.infrastructure.persistence.FileFlagStore;
import net.ofatech.helixcore.infrastructure.persistence.FileForgottenStore;
import net.ofatech.helixcore.infrastructure.persistence.FileUniqueStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonAbilityStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonBondStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonCampStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonCellStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonConstructStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonContractStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonGeneticsStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonGroupStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonHomeStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonIndividualStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonPacks;
import net.ofatech.helixcore.infrastructure.persistence.JsonRivalStore;
import net.ofatech.helixcore.infrastructure.persistence.JsonShippedRaces;
import net.ofatech.helixcore.infrastructure.persistence.JsonStateStore;
import net.ofatech.helixcore.infrastructure.persistence.NpcMemory;
import net.ofatech.helixcore.infrastructure.persistence.PlayerValues;
import net.ofatech.helixcore.infrastructure.persistence.SavedJson;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HxCommand;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleAccessories;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleActions;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleActors;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleAdopted;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleAppearance;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleBlocks;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleCamps;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleConstructs;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleCreatureMemory;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleDrill;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleEncounters;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleEnergy;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleFacts;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleHomes;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleHub;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleItemMoves;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleItems;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleLand;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleMovement;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleNotice;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytalePlayers;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleRacePicker;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleRivals;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleSlotHud;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleSummons;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleTraitEffects;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleTraitSystems;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleTravel;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleTree;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleWallClimb;
import net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleWheel;
import net.ofatech.helixcore.infrastructure.platforms.multiversaltale.MultiversalTaleLink;

/** Plugin entry point: builds the services by hand and connects them to ControlCore and Hytale. */
public final class Main extends JavaPlugin {

    private static final String CONTROLCORE_API = "2.19.0";
    private static final String FLIGHT_BREAKS_BLOCKS = "ofatech.helixcore.flight.break";
    private static final String CONSTRUCTS = "ofatech.helixcore.construct";
    private static final String ENCOUNTERS = "ofatech.helixcore.encounters";
    private static final String RIVALS = "ofatech.helixcore.rivals";

    // Closed when the server stops, so that MultiversalTale asks us nothing more.
    private net.ofatech.controlcore.domain.event.Subscription multiversalTale;
    private net.ofatech.controlcore.domain.event.Subscription scienceCore;

    // Kept so that the constructs still standing can be taken away when the server stops.
    private HytaleConstructs constructs;

    // Tells other mods of group changes. Its own thread, so a slow listener holds nothing else up.
    // One write of groups.json or rivals.json at a time, off the game's threads.
    private final java.util.concurrent.ExecutorService groupSaves =
            java.util.concurrent.Executors.newSingleThreadExecutor(
                    Thread.ofPlatform().daemon().name("helixcore-groups-save").factory());
    private net.ofatech.helixcore.application.group.GroupService groupsAtStop;
    private RivalService rivalsAtStop;
    private BondService bondsAtStop;
    private final net.ofatech.helixcore.application.Irreversible irreversible =
            new net.ofatech.helixcore.application.Irreversible(
                    new net.ofatech.helixcore.application.Confirmations(java.time.Clock.systemUTC()),
                    HytalePlayers::words,
                    player -> groupsAtStop == null ? "" : groupsAtStop.selectedId(player));
    private SummonService summonsAtStop;
    // The model a camp member's race gives; the camps are set up apart from the bodies that wear it.
    private volatile java.util.function.ToDoubleFunction<java.util.UUID> raceHealth = member -> 0;
    private volatile java.util.function.Function<java.util.UUID, java.util.Optional<String>> raceBody =
            member -> java.util.Optional.empty();
    // The group that befriended a camp; the camps are set up after the rules that ask.
    private volatile java.util.function.Function<java.util.UUID, java.util.Optional<String>> campTies =
            camp -> java.util.Optional.empty();
    private net.ofatech.helixcore.application.creature.BestiaryService bestiaryAtStop;
    private final java.util.concurrent.ExecutorService news = java.util.concurrent.Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("helixcore-news").factory());
    private Runnable stopUndo = () -> {};

    // Hub presses that save a file or wait for a world, one thread each, so no player waits for another.
    private final java.util.concurrent.ExecutorService hubWork =
            java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();

    // Tells the listeners of other mods of signals. Apart from the news, which our own work also runs on.
    private final java.util.concurrent.ExecutorService listeners =
            java.util.concurrent.Executors.newSingleThreadExecutor(
                    Thread.ofPlatform().daemon().name("helixcore-signals").factory());

    // ControlCore's scheduler runs nothing faster than once a second; trails and drills need more often than that.
    private final java.util.concurrent.ScheduledExecutorService fast =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(work -> {
                Thread thread = new Thread(work, "HelixCore-fast");
                thread.setDaemon(true);
                return thread;
            });

    // A repeating task that throws is never run again, so every one is caught and logged.
    private Runnable guarded(String name, Runnable work) {
        return () -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                getLogger().at(java.util.logging.Level.WARNING).withCause(e).log("The " + name + " tick failed");
            }
        };
    }

    // Founding on new land and the camps' pass.
    private void tribeCamps(
            ControlCoreApi controlCore,
            HomeService homes,
            SummonService summons,
            Clock clock,
            BiConsumer<String, Throwable> errors,
            net.ofatech.helixcore.domain.ports.Places places,
            NoticeService notices,
            GeneticsService genetics,
            PowerService powers) {
        TribeSettings rules = new TribeSettings(controlCore.settings());
        SavesApi saves = controlCore.saves();
        JsonCampStore campFiles = new JsonCampStore(
                file -> saves.file("helixcore", file, JsonCampStore.FORMAT),
                getDataDirectory().resolve("tribes"),
                errors,
                clock);
        // Read now, so that a tie protects from the first hit.
        campFiles.load();
        campTies = campFiles::tiedTo;
        net.ofatech.helixcore.application.tribe.CampNews camps =
                new net.ofatech.helixcore.application.tribe.CampNews(campFiles, listeners, errors);
        Ground ground = new Ground(
                controlCore.blockChanges(),
                controlCore.claims(),
                at -> homes.near(at.world(), at.x(), at.y(), at.z(), Ground.MARGIN),
                HytaleBlocks::id);
        net.ofatech.helixcore.application.tribe.CampRules mods =
                new net.ofatech.helixcore.application.tribe.CampRules(errors);
        Lumber lumber = new Lumber(camps, ground, rules, mods);
        Builder builder = new Builder(camps, ground, rules, mods);
        TickBudget budget = new TickBudget();
        net.ofatech.helixcore.application.tribe.CampKinds kinds =
                new net.ofatech.helixcore.application.tribe.CampKinds();
        net.ofatech.helixcore.application.tribe.CampLooks looks = new net.ofatech.helixcore.application.tribe.CampLooks(
                HytaleCamps::hasRole,
                HytaleCamps::prefab,
                HytaleCamps::hut,
                errors,
                () -> com.hypixel.hytale.server.core.HytaleServer.get().isBooted());
        looks.aptitudes(race -> genetics.gifts(race, java.util.Map.of()), powers::combined);
        kinds.peoples(genetics::race, genetics::races, rules::peoples);
        looks.people(race -> genetics.race(race).isPresent());
        raceHealth = member -> camps.load().stream()
                .filter(camp -> camp.members().stream().anyMatch(one -> one.id().equals(member)))
                .findFirst()
                .map(camp -> looks.health(camp.race()))
                .orElse(0.0);
        raceBody = member -> camps.load().stream()
                .filter(camp -> camp.members().stream().anyMatch(one -> one.id().equals(member)))
                .findFirst()
                .flatMap(camp -> genetics.gifts(camp.race(), java.util.Map.of()).gives().stream()
                        .filter(net.ofatech.helixcore.domain.model.power.Contribution.Look.class::isInstance)
                        .map(net.ofatech.helixcore.domain.model.power.Contribution.Look.class::cast)
                        .filter(look -> look.feature().equals("model"))
                        .map(net.ofatech.helixcore.domain.model.power.Contribution.Look::value)
                        .reduce((first, last) -> last));
        CampTrees trees = new CampTrees(
                HytaleBlocks::block,
                HytaleLand::top,
                kinds::trees,
                at -> !ground.offLimits(at),
                ground::claimsUnreadable,
                looks,
                () -> rules.get().radius(),
                budget);
        Surveyor surveyor = new Surveyor(
                HytaleBlocks::block,
                HytaleLand::top,
                net.ofatech.helixcore.domain.model.tribe.TreeKind.standard(),
                at -> !ground.offLimits(at),
                ground::claimsUnreadable,
                () -> rules.get().radius(),
                () -> rules.get().trees(),
                budget);
        Founding founding = new Founding(
                new JsonCellStore(
                        saves.file("helixcore", getDataDirectory().resolve("tribe-cells.json"), JsonCellStore.FORMAT),
                        errors),
                camps,
                new SurveyedLand(surveyor, ground, HytaleLand::spawns),
                summons,
                rules,
                clock,
                errors,
                mods,
                kinds,
                looks);
        getEventRegistry()
                .registerGlobal(
                        com.hypixel.hytale.server.core.universe.world.events.ChunkPreLoadProcessEvent.class,
                        event -> HytaleLand.generated(founding, event));
        var nativePlaces = new net.ofatech.helixcore.application.tribe.NativePlaces() {
            @Override
            public java.util.List<String> of(String world) {
                return worldPlaces.of(world);
            }

            @Override
            public boolean knows(String name) {
                return worldPlaces.knows(name) || HytaleCamps.hasWorld(name);
            }
        };
        founding.peoples(
                (tribe, world) -> tribe.foundsIn(nativePlaces, world, rules.villages()),
                rules::peoplesPerWorld,
                HytaleLand::seed);
        var lostTribes = new net.ofatech.helixcore.application.tribe.LostTribes(
                new net.ofatech.helixcore.infrastructure.persistence.JsonLostStore(
                        saves.file(
                                "helixcore",
                                getDataDirectory().resolve("tribes-lost.json"),
                                net.ofatech.helixcore.infrastructure.persistence.JsonLostStore.FORMAT),
                        errors));
        var owedTribes = new net.ofatech.helixcore.application.tribe.OwedTribes(
                kinds,
                camps,
                rules,
                rules::villages,
                nativePlaces,
                world -> HytaleCamps.players(world).stream()
                        .map(player -> new net.ofatech.controlcore.domain.model.block.BlockSpot(
                                world, (int) player.x(), (int) player.y(), (int) player.z()))
                        .toList(),
                founding::owe,
                new java.util.SplittableRandom(),
                line -> getLogger().at(Level.INFO).log(line),
                lostTribes);
        CampAdmin campAdmin = new CampAdmin(camps, summons, lumber, builder);
        campAdmin.remember(lostTribes);
        CampDriver driver = new CampDriver(
                camps,
                summons,
                new CampLife(camps, kinds, lumber, rules),
                campAdmin,
                lumber,
                builder,
                trees,
                kinds,
                looks,
                ground,
                rules,
                errors);
        getEntityStoreRegistry().registerSystem(HytaleCamps.struck(driver::struck, errors));
        var villages =
                new net.ofatech.helixcore.application.tribe.Villages(camps, rules, rules::villages, kinds::villageRace);
        getEntityStoreRegistry().registerSystem(HytaleCamps.markers(villages::marker, errors));
        var campWar = new net.ofatech.helixcore.application.tribe.CampWar(
                camps, kinds, summons, groupsAtStop::atWarWith, rules::warriorsFight, rules, mods, driver::attackers);
        getEntityStoreRegistry()
                .registerSystem(HytaleCamps.pass(
                        (world, elapsed) -> {
                            // Another mod may still be giving its races a look, and a body would be swapped twice.
                            if (!com.hypixel.hytale.server.core.HytaleServer.get()
                                    .isBooted()) {
                                return;
                            }
                            budget.tick(world);
                            driver.tick(
                                    world,
                                    elapsed,
                                    camp -> HytaleLand.top(
                                                    world,
                                                    camp.centre().x(),
                                                    camp.centre().z())
                                            .isPresent(),
                                    // The design's budget for one camp in a second, and ControlCore's for one tick.
                                    16);
                            campWar.tick(
                                    world,
                                    elapsed,
                                    camp -> HytaleLand.top(
                                                    world,
                                                    camp.centre().x(),
                                                    camp.centre().z())
                                            .isPresent(),
                                    () -> HytaleCamps.pvp(world),
                                    () -> HytaleCamps.players(world));
                            surveyor.tick(world);
                            HytaleFacts.mainDay(lostTribes::today);
                            owedTribes.tick(world, elapsed);
                            founding.attempt(world);
                        },
                        errors));
        getEntityStoreRegistry()
                .registerSystem(HytaleCamps.placed(
                        (at, block) -> {
                            founding.placed(at);
                            driver.placed(at, block);
                        },
                        errors));
        var ties = new net.ofatech.helixcore.application.tribe.CampTies(
                driver::change,
                camps,
                groupsAtStop,
                new HytaleItems(errors),
                summons::room,
                rules::campsPerGroup,
                mods,
                clock,
                errors);
        ties.raids(new net.ofatech.helixcore.application.tribe.CampTies.Raids(
                rules::warriorsFight,
                groupsAtStop::atWarWith,
                places::where,
                campWar::guards,
                campWar::works,
                (player, camp) -> {
                    // For admins only: it names a camp, and a player is not told where an enemy's is.
                    var kept = controlCore
                            .history()
                            .record(
                                    "OFATech:HelixCore",
                                    java.util.Optional.of(player),
                                    "camp:" + camp.id(),
                                    Text.key("helixcore.tribe.raid_history", "A camp was raided"),
                                    "",
                                    "",
                                    true);
                    if (!kept.isSuccess()) {
                        getLogger()
                                .atWarning()
                                .log(
                                        "History did not keep a raid: %s",
                                        kept.error().code());
                    }
                }));
        summons.campMembers(group -> campFiles.tiedMembers(group, kinds::has));
        driver.groupRoom(group -> summons.room(group, 1));
        driver.towns(camp -> rules.towns() && mods.mayBecomeTown(camp));
        controlCore.scheduler().every(Duration.ofSeconds(5), guarded("camp ties", ties::sweep));
        command(
                "hx-tribe-befriend",
                "Your selected group befriends the camp you stand in, for 20 berries",
                null,
                java.util.List.of(),
                (player, args) -> Refusals.said(player, ties.befriend(player, places.where(player))));
        command(
                "hx-tribe-part",
                "Your selected group parts from a camp it befriended",
                null,
                java.util.List.of(),
                (player, args) -> Refusals.said(player, ties.part(player, places.where(player))));
        campScreen = new net.ofatech.helixcore.application.tribe.CampCommands(driver, campAdmin, camps, kinds);
        tribes = new net.ofatech.helixcore.application.tribe.Tribes(
                kinds, camps, driver, campAdmin, founding, mods, looks, ties);
        campCommands(
                campScreen,
                founding,
                places,
                (admin, said) -> notices.post(
                        admin, Refusals.said(admin, Text.key("helixcore.tribe.found_title", "Camp")), said));
        campCard = controlCore
                .hub()
                .home()
                .register(
                        "helixcore",
                        0,
                        net.ofatech.helixcore.application.tribe.CampHomeCard.of(campScreen, ties, places));
        tradeCard = controlCore
                .hub()
                .home()
                .register(
                        "helixcore",
                        0,
                        net.ofatech.helixcore.application.tribe.CampHomeCard.trade(campScreen, ties, places));
        raidCard = controlCore
                .hub()
                .home()
                .register(
                        "helixcore",
                        0,
                        net.ofatech.helixcore.application.tribe.CampHomeCard.raid(campScreen, ties, places));
    }

    public Main(@Nonnull JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        ControlCoreApi controlCore = ControlCoreApi.get();
        // Checked before anything touches the newer API, so an old ControlCore gives one clear line, not a crash.
        if (!Versions.atLeast(controlCore.apiVersion(), CONTROLCORE_API)) {
            getLogger()
                    .at(Level.SEVERE)
                    .log("HelixCore is off: it needs ControlCore API " + CONTROLCORE_API
                            + " (ControlCore 0.29.0 or later), this server has " + controlCore.apiVersion() + ".");
            return;
        }
        controlCore.settings().setModName("helixcore", "HelixCore");
        Clock clock = Clock.systemUTC();
        HudLooks hudLooks = new HudLooks(controlCore.themes());
        java.util.function.Function<PlayerId, Theme> lookOf = hudLooks::of;
        AtomicReference<NoticeService> noticesLater = new AtomicReference<>();
        SavesApi saves = controlCore.saves();
        Tables tables = controlCore.clashes()::table;
        PlayerValues data =
                new PlayerValues((player, key) -> saves.player(player, "helixcore", key, SavedJson.FORMAT), player -> {
                    NoticeService shown = noticesLater.get();
                    if (shown != null) {
                        shown.post(
                                player,
                                Refusals.said(player, Text.key("helixcore.command.not_saved_title", "Not being saved")),
                                Refusals.said(
                                        player,
                                        Text.key(
                                                "helixcore.command.not_saved",
                                                "Your progress is not being kept. Tell an admin.")));
                    }
                });
        BiConsumer<String, Throwable> errors = (message, error) ->
                getLogger().at(Level.WARNING).withCause(error).log(message);
        data.onUnsaved(errors);
        // The level range of a world: packs give one while they load, an admin sets or removes one with a command.
        AreaService areas = new AreaService(
                saved(saves, "areas.json", SavedJson.FORMAT),
                getDataDirectory().resolve("areas.json"),
                errors,
                controlCore.settings());
        HunterVisits hunters = new HunterVisits(new JsonStateStore<>(data, "hunter-visit", Long.class, Long.MIN_VALUE));
        command(
                "hx-area",
                "Sets the level range of a world",
                HelixCommands.ADMIN,
                java.util.List.of("world", "lowest", "highest"),
                (player, args) -> {
                    int lowest;
                    int highest;
                    try {
                        lowest = Integer.parseInt(args.get(1));
                        highest = Integer.parseInt(args.get(2));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.amount_whole", "The amount must be a whole number."));
                    }
                    return Refusals.said(
                            player,
                            areas.setAreaMessage(
                                    args.get(0),
                                    lowest,
                                    highest,
                                    world ->
                                            com.hypixel.hytale.server.core.universe.Universe.get()
                                                    .getWorlds()
                                                    .values()
                                                    .stream()
                                                    .anyMatch(loaded ->
                                                            loaded.getName().equals(world))));
                });
        command(
                "hx-area-remove",
                "Removes the admin's level range of a world",
                HelixCommands.ADMIN,
                java.util.List.of("world"),
                (player, args) -> {
                    var done = areas.removeArea(args.get(0));
                    return done.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key(
                                                    "helixcore.command.area_removed",
                                                    "{world} has no level range again; a pack's one, if there is one, applies.")
                                            .with("world", args.get(0)))
                            : Refusals.said(player, done.error());
                });
        data.onUnread((player, what) -> {
            getLogger().at(Level.WARNING).log("Player " + player.value() + ": " + what);
            NoticeService shown = noticesLater.get();
            if (shown != null) {
                shown.post(
                        player,
                        Refusals.said(player, Text.key("helixcore.command.unread_title", "Saved data unreadable")),
                        Refusals.said(
                                player,
                                Text.key(
                                        "helixcore.command.unread",
                                        "Part of your saved progress could not be read. Tell an admin.")));
            }
        });

        // Energies ask the powers who has what, and the powers are built from the abilities that spend energies.
        AtomicReference<PowerService> powersLater = new AtomicReference<>();
        // NPCs hold powers too. What they hold stays in memory: it must never reach the players' saved data.
        HytaleActors actors = new HytaleActors();
        java.util.function.Predicate<PlayerId> npc = holder -> actors.isNpc(holder.value());
        NpcMemory<Resource.State> energyStore = new NpcMemory<>(
                new JsonStateStore<>(data, "energies", Resource.State.class, Resource.State.EMPTY),
                npc,
                Resource.State.EMPTY);
        HytaleEnergy gameEnergy =
                new HytaleEnergy(line -> getLogger().at(Level.WARNING).log(line));
        gameEnergyForget = gameEnergy::forget;
        EnergyService energies = new EnergyService(
                tables,
                gameEnergy,
                energyStore,
                (player, resource) -> powersLater.get().energies(player).contains(resource),
                (player, resource) -> powersLater.get().deniedEnergies(player).contains(resource),
                clock);
        AbilityStore playerAbilities = new JsonAbilityStore(data);
        Map<PlayerId, PlayerAbilities> npcAbilities = new java.util.concurrent.ConcurrentHashMap<>();
        AbilityStore abilityStore = new AbilityStore() {
            @Override
            public PlayerAbilities load(PlayerId holder) {
                return npc.test(holder) || npcAbilities.containsKey(holder)
                        ? npcAbilities.getOrDefault(holder, PlayerAbilities.EMPTY)
                        : playerAbilities.load(holder);
            }

            @Override
            public void save(PlayerId holder, PlayerAbilities value) {
                if (npc.test(holder) || npcAbilities.containsKey(holder)) {
                    npcAbilities.put(holder, value);
                } else {
                    playerAbilities.save(holder, value);
                }
            }
        };
        // An NPC pays nothing for its abilities: it has no Mana bar and no energies of its own.
        Energy abilityEnergy = new Energy() {
            @Override
            public double available(PlayerId holder, String resource) {
                return npc.test(holder) ? Double.MAX_VALUE : energies.available(holder, resource);
            }

            @Override
            public boolean spend(PlayerId holder, String resource, double amount) {
                return npc.test(holder) || energies.spend(holder, resource, amount);
            }
        };
        AbilityService abilities = new AbilityService(tables, abilityStore, abilityEnergy, clock);
        abilities.log(line -> getLogger().at(Level.WARNING).log(line));
        // What gives a player their movement back, set once the flight exists.
        var thawed = new AtomicReference<java.util.function.Consumer<UUID>>(player -> {});
        var caught = new AtomicReference<java.util.function.Consumer<UUID>>(player -> {});
        Frozen frozen = new Frozen(
                () -> controlCore.players().list(PlayersApi.Filter.FROZEN, "").stream()
                        .map(player -> player.id().value())
                        .toList(),
                player -> thawed.get().accept(player),
                player -> caught.get().accept(player));
        PowerService powers = new PowerService(
                tables,
                abilities,
                new HytaleTraitEffects(errors, actors::ref, frozen::holds, controlCore.playerMovement()));
        // Whom a creature's deeds count for; set once summons, records and groups exist.
        var owners = new AtomicReference<
                java.util.function.BiFunction<
                        com.hypixel.hytale.component.Ref<
                                com.hypixel.hytale.server.core.universe.world.storage.EntityStore>,
                        com.hypixel.hytale.component.Store<
                                com.hypixel.hytale.server.core.universe.world.storage.EntityStore>,
                        UUID>>((body, store) -> null);
        java.util.function.BiFunction<
                        com.hypixel.hytale.component.Ref<
                                com.hypixel.hytale.server.core.universe.world.storage.EntityStore>,
                        com.hypixel.hytale.component.Store<
                                com.hypixel.hytale.server.core.universe.world.storage.EntityStore>,
                        UUID>
                creatureOwner = (body, store) -> owners.get().apply(body, store);
        HytaleCreatureMemory creatureMemory = new HytaleCreatureMemory(getEntityStoreRegistry(), errors);
        getEntityStoreRegistry().registerSystem(actors.fights());
        // Named summons are made further down; what their bodies learn goes to their records too.
        AtomicReference<SummonService> recordsLater = new AtomicReference<>();
        CreatureMemoryService memories = new CreatureMemoryService(
                clock,
                actors,
                actors,
                new FileForgottenStore(
                        saved(saves, "forgotten-by-creatures.json", SavedJson.FORMAT),
                        getDataDirectory().resolve("forgotten-by-creatures.json"),
                        errors),
                (creature, memory) -> {
                    creatureMemory.save(actors.ref(creature.value()), memory);
                    if (recordsLater.get() != null) {
                        recordsLater.get().remembers(creature.value(), memory);
                    }
                });
        getEntityStoreRegistry()
                .registerSystem(actors.hits(
                        (creature, player, part) -> memories.hurt(PlayerId.of(creature), PlayerId.of(player), part),
                        (creature, player) -> memories.attacked(PlayerId.of(creature), PlayerId.of(player)),
                        creatureOwner));
        memories.announce(news, errors);
        getEntityStoreRegistry()
                .registerSystem(creatureMemory.attitudes(
                        (creature, player) -> memories.view(PlayerId.of(creature), PlayerId.of(player))));
        powersLater.set(powers);
        stopUndo = powers.lasting(actors::inWorld, errors);
        KindsService kinds = new KindsService(tables, actors::inWorld, errors);
        powers.kinds(kinds);
        HytaleAppearance appearance = new HytaleAppearance(errors);
        powers.onChange(player -> appearance.apply(player, powers.looks(player)));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HytaleTraitEffects.MAX_HEALTH, Trait.Stacking.ADD, 0));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HytaleTraitEffects.MAX_MANA, Trait.Stacking.ADD, 0));
        powers.register(
                "helixcore", Entries.BUILT_IN, new Trait(HytaleTraitEffects.MAX_STAMINA, Trait.Stacking.ADD, 0));
        powers.register(
                "helixcore", Entries.BUILT_IN, new Trait(HytaleTraitEffects.MOVE_SPEED, Trait.Stacking.MULTIPLY, 1));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HytaleTraitEffects.FLIGHT, Trait.Stacking.MAX, 0));
        powers.register(
                "helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.FALL_IMMUNITY, Trait.Stacking.MAX, 0));
        powers.register(
                "helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.WATER_BREATHING, Trait.Stacking.MAX, 0));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.STRENGTH, Trait.Stacking.ADD, 0));
        powers.register(
                "helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.SECOND_CHANCE, Trait.Stacking.MAX, 0));
        powers.register(
                "helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.MINING_HASTE, Trait.Stacking.ADD, 0));
        powers.register(
                "helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.DARK_VISION, Trait.Stacking.MAX, 0));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.WALL_CLIMB, Trait.Stacking.MAX, 0));
        powers.register(
                "helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.INVULNERABLE, Trait.Stacking.MAX, 0));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(TrainingService.GAIN, Trait.Stacking.MULTIPLY, 1));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.SILENCED, Trait.Stacking.MAX, 0));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.GUARD, Trait.Stacking.MAX, 0));
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HytaleTraitSystems.PIERCE, Trait.Stacking.MAX, 0));
        HytaleMovement movement = new HytaleMovement(
                player -> controlCore.permissions().has(player, FLIGHT_BREAKS_BLOCKS),
                controlCore.blockChanges(),
                powers::reapply,
                controlCore.playerMovement()::refresh,
                errors,
                frozen::holds);
        getEntityStoreRegistry().registerSystem(movement.system());
        caught.set(player -> movement.letGo(PlayerId.of(player)));
        thawed.set(player -> {
            powers.reapply(PlayerId.of(player));
            movement.thaw(PlayerId.of(player));
        });
        // Not read here, so that nothing in the list can stop the plugin from starting. Subscribed before the joins
        // that apply traits, and it covers whoever was frozen before a restart.
        controlCore.events().subscribe(PlayerJoined.class, joined -> frozen.read());
        // A freeze or unfreeze is recorded as a player change, whoever made it.
        controlCore.events().subscribe(ChangeRecorded.class, recorded -> {
            if (recorded.change().kind() == ChangeRecord.Kind.PLAYER) {
                frozen.read();
            }
        });
        // Powered flight is its own source of fall immunity, so a flight kit needs no trait to be safe.
        ToDoubleBiFunction<UUID, String> trait =
                (uuid, id) -> id.equals(HytaleTraitSystems.FALL_IMMUNITY) && movement.isFlying(uuid)
                        ? 1
                        : powers.trait(PlayerId.of(uuid), id);
        HytaleTraitSystems.Taken taken = new HytaleTraitSystems.Taken(trait, actors::idOf);
        getEntityStoreRegistry().registerSystem(taken);
        HytaleTraitSystems.Dealt dealt = new HytaleTraitSystems.Dealt(
                trait, actors::idOf, holder -> powers.speciesTags(PlayerId.of(holder)), creatureOwner);
        getEntityStoreRegistry().registerSystem(dealt);
        AtomicReference<NeedService> needsLater = new AtomicReference<>();
        getEntityStoreRegistry().registerSystem(new HytaleTraitSystems.Breathing(trait, uuid -> {
            NeedService needs = needsLater.get();
            return needs != null && needs.choking(PlayerId.of(uuid));
        }));
        getEntityStoreRegistry().registerSystem(new HytaleTraitSystems.Mining(trait));
        getEntityStoreRegistry().registerSystem(new HytaleTraitSystems.DarkVision(trait));
        getEntityStoreRegistry()
                .registerSystem(new HytaleWallClimb(
                        trait,
                        uuid -> movement.isFlying(uuid)
                                || powers.trait(PlayerId.of(uuid), HytaleTraitEffects.FLIGHT) > 0,
                        frozen::holds));
        HytaleFacts facts = new HytaleFacts();
        facts.kinds(kinds);
        GeneticsService genetics = new GeneticsService(
                tables,
                new JsonGeneticsStore(
                        data,
                        saved(saves, "lineage.json", SavedJson.FORMAT),
                        getDataDirectory().resolve("lineage.json"),
                        errors),
                powers,
                facts,
                new SecureRandom(),
                clock);
        genetics.everyone(() -> controlCore.players().list(PlayersApi.Filter.ALL, "").stream()
                .map(PlayersApi.Player::id)
                .toList());
        java.util.function.Supplier<java.util.Map<PlayerId, String>> playerNames =
                () -> controlCore.players().list(PlayersApi.Filter.ALL, "").stream()
                        .collect(java.util.stream.Collectors.toMap(
                                PlayersApi.Player::id, PlayersApi.Player::name, (one, same) -> one));
        var geneSettings = new net.ofatech.helixcore.application.genetics.GeneChangeSettings(controlCore.settings());
        var geneChanges = new net.ofatech.helixcore.application.genetics.GeneChanges(
                genetics,
                new net.ofatech.helixcore.infrastructure.persistence.JsonGeneExposureStore(data),
                geneSettings.on(),
                geneSettings.chance(),
                new SecureRandom()::nextDouble,
                clock,
                new net.ofatech.helixcore.application.genetics.GeneNews(
                        controlCore.notifications(),
                        controlCore.history(),
                        genetics::visibleGenes,
                        player -> nameOrId(player.value()),
                        why -> getLogger().atWarning().log("%s", why)));
        var geneSickness = new net.ofatech.helixcore.application.genetics.GeneSickness(geneChanges);
        getEntityStoreRegistry()
                .registerSystem(new net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleGeneSickness(
                        geneSickness::second));
        getEntityStoreRegistry()
                .registerSystem(
                        new net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleGeneDeaths(geneChanges::died));
        controlCore
                .events()
                .subscribe(
                        PlayerLeft.class, left -> geneChanges.left(left.player().id()));
        // Subscribed before anything gives a player back what they had, so that none of it counts as a change of
        // species; three seconds is far longer than a join takes and far shorter than picking a race.
        controlCore.events().subscribe(PlayerJoined.class, joined -> {
            PlayerId arrived = joined.player().id();
            genetics.arriving(arrived, true);
            fast.schedule(
                    guarded("arrival", () -> genetics.arriving(arrived, false)),
                    3,
                    java.util.concurrent.TimeUnit.SECONDS);
        });
        var progressLater = new AtomicReference<ProgressService>();
        var bestiary = new net.ofatech.helixcore.application.creature.BestiaryService(
                tables,
                new JsonStateStore<>(
                        data,
                        "bestiary",
                        net.ofatech.helixcore.application.creature.BestiaryService.State.class,
                        net.ofatech.helixcore.application.creature.BestiaryService.State.EMPTY),
                (player, name) -> progressLater.get().signal(player, name, 1),
                errors);
        net.ofatech.helixcore.application.creature.BestiaryBuiltIns.register(bestiary);
        bestiaryAtStop = bestiary;
        var bestiaryGuide = new net.ofatech.helixcore.application.creature.ControlCoreBestiaryGuide(
                controlCore.guide(), bestiary, errors);
        ProgressService progress = new ProgressService(
                tables,
                new JsonStateStore<>(data, "skills", SkillTree.State.class, SkillTree.State.EMPTY),
                new JsonStateStore<>(data, "quests", Quest.State.class, Quest.State.EMPTY),
                new JsonStateStore<>(data, "routines", Routine.State.class, Routine.State.EMPTY),
                powers,
                clock);
        progress.log(line -> getLogger().at(Level.WARNING).log(line));
        progress.saveable(data::keeps);
        progress.resetAt(new QuestSettings(controlCore.settings()));
        progress.inventory(new HytaleItems(errors));
        SignalService signals = new SignalService(listeners, System::nanoTime, errors);
        progress.teller(signals::tell);
        // What a hit did is known only at the end. Quests heard of it before resistances, except for harm that
        // nobody did, which only this knows.
        getEntityStoreRegistry()
                .registerSystem(new net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleSignals.Blows(
                        (player, signal, details) -> {
                            if (signal.equals("harmed")) {
                                progress.signal(player, signal, 1, details);
                            } else {
                                signals.tell(player, signal, 1, details);
                            }
                        },
                        signals::listens,
                        errors));
        LevelService levels = new LevelService(
                tables,
                new JsonStateStore<>(data, "levels", Leveling.State.class, Leveling.State.EMPTY),
                powers,
                progress);
        levels.maximums(new net.ofatech.helixcore.infrastructure.persistence.JsonMaximumStore(
                saved(saves, "attribute-maximums.json", SavedJson.FORMAT),
                getDataDirectory().resolve("attribute-maximums.json"),
                errors));
        progress.onExperience(levels::onSignal);
        ChoiceService choices = new ChoiceService(
                tables,
                new JsonStateStore<>(data, "choices", Choice.State.class, Choice.State.EMPTY),
                powers,
                (player, signal) -> progress.signal(player, signal, 1));
        StandingService standings = new StandingService(
                tables, new JsonStateStore<>(data, "standings", Standing.State.class, Standing.State.EMPTY));
        progress.onSignal(standings::onSignal);
        standings.onChange((player, standing, by) -> HytaleFacts.reputation(player, standing, by, errors));
        // Who a player is, for the skill tree nodes that need a level, a karma, a class, a trait or a mastery.
        AtomicReference<FlagService> flagsLater = new AtomicReference<>();
        AtomicReference<AgingService> agingLater = new AtomicReference<>();
        AtomicReference<DiscoveryService> discoveriesLater = new AtomicReference<>();
        AtomicReference<net.ofatech.helixcore.application.ability.CustomSpellService> spellsLater =
                new AtomicReference<>();
        progress.requirements(player -> new Requirement.Facts() {
            @Override
            public int level() {
                return levels.of(player).level();
            }

            @Override
            public double standing(String standingId) {
                return standings.of(player, standingId);
            }

            @Override
            public double trait(String traitId) {
                return powers.trait(player, traitId);
            }

            @Override
            public boolean chosen(String choiceId) {
                return choices.of(player).active().containsValue(choiceId);
            }

            @Override
            public double mastery(String abilityId) {
                return abilities.of(player).instance(abilityId).mastery();
            }

            @Override
            public double energy(String energyId) {
                return energies.available(player, energyId);
            }

            @Override
            public boolean flag(String name) {
                return flagsLater.get() != null && flagsLater.get().has(name);
            }

            @Override
            public java.util.Optional<String> unmet(Requirement.Custom need) {
                return kinds.unmet(player, need);
            }

            @Override
            public long age(String agingId) {
                return agingLater.get() == null ? 0 : agingLater.get().age(player, agingId);
            }

            @Override
            public java.util.Optional<Boolean> holds(
                    net.ofatech.helixcore.domain.model.genetics.GeneTrigger.Condition condition) {
                return condition.ask(player, facts);
            }

            @Override
            public boolean owns(String treeId, String nodeId) {
                return progress.tree(treeId)
                        .map(tree -> tree.rank(progress.skills(player), nodeId) > 0)
                        .orElse(false);
            }
        });
        progress.wallet(energies);
        abilities.onSignal((player, signal) -> progress.signal(player, signal, 1));
        FormService forms =
                new FormService(tables, powers, (player, signal) -> progress.signal(player, signal, 1), clock);
        forms.learnFrom(abilities);
        forms.onSwitch(abilities::loadout);
        NpcMemory<FormSave> formStore =
                new NpcMemory<>(new JsonStateStore<>(data, "form", FormSave.class, FormSave.NONE), npc, FormSave.NONE);
        forms.keeping(formStore, facts, errors);
        EquipmentService equipment = new EquipmentService(
                tables,
                new HytaleItems(errors),
                new JsonStateStore<>(data, "accessories", AccessorySlot.State.class, AccessorySlot.State.EMPTY),
                powers);
        equipment.log(line -> getLogger().at(Level.WARNING).log(line));
        net.ofatech.helixcore.application.Newest.log(
                line -> getLogger().at(Level.WARNING).log(line));
        equipment.upgrades(
                new JsonStateStore<>(
                        data,
                        "upgrades",
                        net.ofatech.helixcore.domain.model.item.ItemUpgrade.State.class,
                        net.ofatech.helixcore.domain.model.item.ItemUpgrade.State.EMPTY),
                energies);
        HytaleActions actionWorld = new HytaleActions(errors, actors);
        getEntityStoreRegistry().registerSystem(actionWorld.system());
        AtomicReference<CreatureService> creaturesLater = new AtomicReference<>();
        Bodies<com.hypixel.hytale.component.Ref<com.hypixel.hytale.server.core.universe.world.storage.EntityStore>>
                summonBodies = new Bodies<>(clock::millis, com.hypixel.hytale.component.Ref::isValid);
        HytaleSummons summonWorld = new HytaleSummons(getEntityStoreRegistry(), summonBodies, errors);
        getEntityStoreRegistry().registerSystem(actors.tracker(creatureMemory, summonWorld));
        getEntityStoreRegistry().registerSystem(summonWorld.bodies());
        SummonService summons = new SummonService(
                tables,
                summonWorld,
                new JsonStateStore<>(data, "summons", Summon.State.class, Summon.State.EMPTY),
                (player, signal) -> progress.signal(player, signal, 1),
                clock);
        summons.log(line -> getLogger().at(Level.INFO).log("%s", line));
        nameCommands = new net.ofatech.helixcore.application.summon.NameCommands(
                summons,
                HytalePlayers::words,
                line -> getLogger().at(Level.INFO).log("%s", line),
                clock);
        JsonIndividualStore creatureRecords = new JsonIndividualStore(
                file -> saves.file("helixcore", file, JsonIndividualStore.FORMAT),
                getDataDirectory().resolve("individuals"),
                errors);
        SummonSettings creatureLimits = new SummonSettings(controlCore.settings());
        summons.records(creatureRecords, creatureLimits::perPlayer, creatureLimits::perServer, news, errors);
        summonBodies.broken(creatureRecords.broken()::containsKey);
        // After the others, one of which may cancel the removal.
        getEventRegistry()
                .registerGlobal(
                        com.hypixel.hytale.event.EventPriority.LAST,
                        com.hypixel.hytale.server.core.universe.world.events.RemoveWorldEvent.class,
                        event -> {
                            if (!event.isCancelled()) {
                                summonBodies.closed(event.getWorld().getName());
                            }
                        });
        summons.keepOn(groupSaves);
        summonsAtStop = summons;
        recordsLater.set(summons);
        memories.onForget(summons::forgotten);
        progress.onSignal((player, signal, amount) -> summons.onSignal(player, signal));
        command(
                "hx-partners",
                "Tells the partners you have out to assist, be passive, or come back (recall)",
                null,
                java.util.List.of("order"),
                (player, args) -> {
                    try {
                        summons.order(player, Summon.Order.valueOf(args.get(0).toUpperCase(java.util.Locale.ROOT)));
                        return Refusals.said(
                                player, Text.key("helixcore.command.partners_heard", "Your partners heard you."));
                    } catch (IllegalArgumentException e) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.orders", "The orders are assist, passive and recall."));
                    }
                });
        AtomicReference<UniqueService> uniquesLater = new AtomicReference<>();
        AtomicReference<ContractService> contractsLater = new AtomicReference<>();
        java.util.function.BiPredicate<PlayerId, UUID> hunterRewards = (player, body) -> hunters.rewards(
                body,
                () -> levels.of(player).level(),
                visit -> areas.area(visit.world()).map(area -> area.highest()).orElse(visit.highest()),
                () -> areas.hunterLevelMargin().get());
        HytaleSummons.Kills kills = new HytaleSummons.Kills(
                (killer, victim, what, details) -> {
                    PlayerId player = PlayerId.of(killer);
                    if (victim != null && uniquesLater.get() != null) {
                        uniquesLater.get().onKill(player, PlayerId.of(victim));
                    }
                    if (victim != null && what.equals("player") && contractsLater.get() != null) {
                        contractsLater.get().killed(player, PlayerId.of(victim));
                    }
                    boolean experience = hunterRewards.test(player, victim);
                    progress.signal(player, "kill", 1, details, experience);
                    if (!what.isEmpty()) {
                        progress.signal(player, "kill:" + what, 1, details, experience);
                    }
                    // Worth experience by the level of what died, for creatures that have one.
                    if (victim != null) {
                        memories.killed(player, PlayerId.of(victim));
                        bestiary.defeated(player, what);
                        creaturesLater
                                .get()
                                .level(PlayerId.of(victim))
                                .ifPresent(level -> progress.signal(player, "kill-level", level, details, experience));
                    }
                },
                (dead, details) -> {
                    NeedService needs = needsLater.get();
                    if (needs != null) {
                        needs.endExposure(PlayerId.of(dead));
                    }
                    abilities.dropCharges(PlayerId.of(dead));
                    progress.signal(PlayerId.of(dead), "death", 1, details);
                },
                errors);
        getEntityStoreRegistry().registerSystem(kills);
        var stays = new net.ofatech.helixcore.application.power.FrozenStays(
                frozen::holds,
                player -> HytalePlayers.say(
                        player,
                        HytalePlayers.words(
                                player, net.ofatech.helixcore.application.power.FrozenStays.FROZEN.message())),
                clock);
        actionWorld.frozen(frozen::holds);
        abilities.beforeUse((player, ability) ->
                stays.holdsBack(player, ability).map(refusal -> Refusals.said(player, refusal.message())));
        ActionService actions = new ActionService(
                stays.actions(actionWorld), powers, energies, forms, progress, levels, choices, summons, errors, clock);
        var builtInPowers = AbilitiesBuiltIns.register(abilities, actions, facts);
        var offers = new net.ofatech.helixcore.application.offer.OfferService(
                tables,
                new JsonStateStore<>(
                        data,
                        "offers",
                        net.ofatech.helixcore.domain.model.offer.Offer.State.class,
                        net.ofatech.helixcore.domain.model.offer.Offer.State.EMPTY),
                abilities,
                actions::run,
                (player, signal) -> progress.signal(player, signal, 1),
                HytalePlayers::dead,
                net.ofatech.helixcore.application.offer.OfferSettings.register(controlCore.settings())::get,
                new java.util.Random());
        net.ofatech.helixcore.application.offer.OfferBuiltIns.register(offers, builtInPowers);
        actions.offers(offers::give);
        var offerCommands = new net.ofatech.helixcore.application.offer.OfferCommands(offers, HytalePlayers::byName);
        register(new HxCommand(
                        "hx-offer",
                        "Shows your open choice, takes an option or refuses it",
                        null,
                        java.util.List.of(),
                        java.util.List.of("pick", "refuse"),
                        (player, args) -> offerCommands.run(player, args.get(0), args.get(1)))
                .on(hubWork));
        register(new HxCommand(
                        "hx-offer-give",
                        "Gives a player a choice to make",
                        HelixCommands.ADMIN,
                        java.util.List.of("player", "offer"),
                        (admin, args) -> offerCommands.give(admin, args.get(0), args.get(1)))
                .on(hubWork));
        net.ofatech.helixcore.application.ability.AbilityGroupSettings.register(controlCore.settings(), abilities);
        register(new HxCommand(
                "hx-ability-groups",
                "Lists the ability groups, and turns one off or on for the whole server",
                HelixCommands.ADMIN,
                java.util.List.of(),
                java.util.List.of("off", "on"),
                (admin, args) -> net.ofatech.helixcore.application.ability.AbilityGroupCommands.run(
                        admin, abilities, args.get(0), args.get(1))));
        progress.onPenalty(actions::run);
        progressLater.set(progress);
        actions.conditions(facts);
        actions.summoning(hubWork);
        actions.purchases(
                (player, why, givenBack) -> {
                    var paid = givenBack
                            ? net.ofatech.controlcore.domain.model.text.Text.key(
                                    "helixcore.refusal.paid_back", "What you paid was given back.")
                            : net.ofatech.controlcore.domain.model.text.Text.key(
                                    "helixcore.refusal.paid_kept",
                                    "You got part of what you paid for, so the price stays.");
                    HytalePlayers.say(
                            player,
                            (why == null ? "" : HytalePlayers.words(player, why.message()) + " ")
                                    + HytalePlayers.words(player, paid));
                },
                summons::sendAway);
        controlCore
                .events()
                .subscribe(
                        PlayerJoined.class,
                        joined -> actions.restore(joined.player().id()));
        controlCore
                .events()
                .subscribe(
                        PlayerJoined.class,
                        joined -> abilities.switchOffGroups(joined.player().id()));
        actions.present(holder -> npc.test(holder)
                || com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(holder.value()) != null);
        java.util.function.Predicate<PlayerId> isOnline =
                player -> com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(player.value()) != null;
        EncounterService encounters = new EncounterService(
                tables,
                new JsonStateStore<>(
                        data, "encounter-rewards", EncounterReward.State.class, EncounterReward.State.EMPTY),
                isOnline,
                (player, signal) -> progress.signal(player, signal, 1),
                (player, prize) -> actions.run(player, prize),
                clock,
                errors);
        encounters.announce(news);
        HytaleEncounters encounterWorld = new HytaleEncounters(encounters, creatureOwner, errors);
        encounters.world(encounterWorld);
        encounterWorld.registerActions();
        getEntityStoreRegistry()
                .registerSystem(encounterWorld.scaling(
                        getEntityStoreRegistry(),
                        id -> actors.isNpc(id),
                        (id, gives) -> powers.set(PlayerId.of(id), "encounter-scale", gives)));
        actors.onGrown(encounterWorld::grow);
        getEntityStoreRegistry().registerSystem(encounterWorld.tracker());
        getEntityStoreRegistry().registerSystem(encounterWorld.fights());
        AgingService aging = new AgingService(
                tables,
                new JsonStateStore<>(data, "aging", Aging.State.class, Aging.State.EMPTY),
                powers,
                facts,
                new HytaleItems(errors),
                actions::run,
                (player, signal) -> progress.signal(player, signal, 1),
                (player, title, body) -> noticesLater.get().post(player, title, body),
                saved(saves, "age-overrides.json", SavedJson.FORMAT),
                getDataDirectory().resolve("age-overrides.json"),
                errors);
        agingLater.set(aging);
        facts.ages(aging::age);
        actions.onAge((player, age) -> aging.add(player, age.agingId(), age.days()));
        actions.onReroll((player, gene) -> {
            var rolled = genetics.reroll(player, gene);
            noticesLater
                    .get()
                    .post(
                            player,
                            Refusals.said(player, Text.key("helixcore.command.reroll", "Reroll")),
                            rolled.isSuccess()
                                    ? Refusals.said(
                                            player,
                                            Text.key(
                                                            "helixcore.command.rerolled",
                                                            "Your {gene} is now {first} / {second}.")
                                                    .with(
                                                            "gene",
                                                            gene,
                                                            "first",
                                                            rolled.value()
                                                                    .pairs()
                                                                    .get(gene)
                                                                    .first(),
                                                            "second",
                                                            rolled.value()
                                                                    .pairs()
                                                                    .get(gene)
                                                                    .second()))
                                    : Refusals.said(player, rolled.error()));
        });
        controlCore
                .events()
                .subscribe(PlayerLeft.class, left -> aging.forget(left.player().id()));
        command(
                "hx-age",
                "Tells you how old each thing about you is",
                null,
                java.util.List.of(),
                (player, args) -> aging.current(player).isEmpty()
                        ? Refusals.said(player, Text.key("helixcore.command.no_ages", "Nothing about you is ageing."))
                        : aging.current(player).entrySet().stream()
                                .map(entry -> entry.getKey() + ": " + entry.getValue())
                                .collect(java.util.stream.Collectors.joining("; ")));
        command(
                "hx-age-add",
                "Makes one of your ages older or younger by a number of days",
                HelixCommands.ADMIN,
                java.util.List.of("age", "days"),
                (player, args) -> {
                    try {
                        aging.add(player, args.get(0), Long.parseLong(args.get(1)));
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.age_now", "{age} is now {days} day(s) old.")
                                        .with("age", args.get(0), "days", aging.age(player, args.get(0))));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.contract_days", "The days must be a whole number."));
                    }
                });
        command(
                "hx-age-year",
                "Sets how long a year is in an age that grows per year",
                HelixCommands.ADMIN,
                java.util.List.of("age", "days"),
                (player, args) -> {
                    if (args.get(0) == null || args.get(0).isBlank()) {
                        return Refusals.said(player, Text.key("helixcore.refusal.age_bad_age", "Enter an age."));
                    }
                    if ("default".equalsIgnoreCase(args.get(1))) {
                        var done = aging.clearYearDays(args.get(0));
                        return done.isSuccess()
                                ? Refusals.said(
                                        player,
                                        Text.key(
                                                        "helixcore.command.age_year_cleared",
                                                        "The year length of {age} is back to what its pack says.")
                                                .with("age", args.get(0)))
                                : Refusals.said(player, done.error());
                    }
                    long days;
                    try {
                        days = Long.parseLong(args.get(1));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.refusal.age_bad_days_number", "The days must be a whole number."));
                    }
                    var done = aging.setYearDays(args.get(0), days);
                    return done.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.age_year_set", "A year of {age} is now {days} day(s).")
                                            .with("age", args.get(0), "days", days))
                            : Refusals.said(player, done.error());
                });
        command(
                "hx-age-gain",
                "Sets what a trait gains per whole year and its cap",
                HelixCommands.ADMIN,
                java.util.List.of("age", "trait", "gain", "cap"),
                (player, args) -> {
                    if (args.get(0) == null || args.get(0).isBlank()) {
                        return Refusals.said(player, Text.key("helixcore.refusal.age_bad_age", "Enter an age."));
                    }
                    if (args.get(1) == null || args.get(1).isBlank()) {
                        return Refusals.said(player, Text.key("helixcore.refusal.age_bad_trait", "Enter a trait."));
                    }
                    String capText = args.get(3);
                    if ("default".equalsIgnoreCase(capText)) {
                        var done = aging.clearYearGain(args.get(0), args.get(1));
                        return done.isSuccess()
                                ? Refusals.said(
                                        player,
                                        Text.key(
                                                        "helixcore.command.age_gain_cleared",
                                                        "The gain of {trait} for {age} is back to what its pack says.")
                                                .with("age", args.get(0), "trait", args.get(1)))
                                : Refusals.said(player, done.error());
                    }
                    double gain;
                    try {
                        gain = Double.parseDouble(args.get(2));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player, Text.key("helixcore.refusal.age_bad_gain", "The gain must be a number."));
                    }
                    double cap;
                    try {
                        cap = Double.parseDouble(capText);
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key(
                                        "helixcore.refusal.age_bad_cap",
                                        "The cap must be 0 or more, or 0 or less for a gain below 0."));
                    }
                    var done = aging.setYearGain(args.get(0), args.get(1), gain, cap);
                    return done.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key(
                                                    "helixcore.command.age_gain_set",
                                                    "{trait} for {age} now gains {gain} per year, capped at {cap}.")
                                            .with("age", args.get(0), "trait", args.get(1), "gain", gain, "cap", cap))
                            : Refusals.said(player, done.error());
                });
        HytaleItems carried = new HytaleItems(errors);
        abilities.inventory(carried);
        facts.items(carried::count);
        actions.onTakeItem((player, take) -> carried.take(player, take.itemId(), take.quantity()));
        command("hx-read", "Reads the scroll you are holding", null, java.util.List.of(), (player, args) -> {
            var reset = genetics.useReset(player);
            if (reset.isPresent()) {
                return reset.get().isSuccess()
                        ? Refusals.said(player, Text.key("helixcore.command.opening_races", "Opening the race picker"))
                        : Refusals.said(player, reset.get().error());
            }
            var read = abilities.read(player);
            return read.isSuccess()
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.command.you_read", "You read {name}.")
                                    .with(
                                            "name",
                                            Refusals.said(player, read.value().nameText())))
                    : Refusals.said(player, read.error());
        });
        controlCore
                .keymaps()
                .register(KeyAction.of("helixcore", "read")
                        .displayName("Read scroll")
                        .describedAs("Reads the scroll you are holding; /hx-read does the same.")
                        .onPress(player -> {
                            if (genetics.useReset(player).isPresent()) {
                                return;
                            }
                            var read = abilities.read(player);
                            if (read.isSuccess()) {
                                controlCore
                                        .notifications()
                                        .toast(
                                                player,
                                                Refusals.said(player, Text.key("helixcore.command.scroll", "Scroll")),
                                                Refusals.said(
                                                        player, read.value().nameText()),
                                                ToastLevel.INFO,
                                                2);
                            }
                        }));
        actions.later((delay, work) -> fast.schedule(
                guarded("delayed action", work), delay.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS));
        FlagService flags = new FlagService(new FileFlagStore(
                saved(saves, "flags.txt", FileFlagStore.FORMAT),
                getDataDirectory().resolve("flags.txt"),
                errors));
        facts.flags(flags::has);
        flags.game(HytaleFacts::gameFlag, (name, on) -> HytaleFacts.gameFlag(name, on, errors));
        flagsLater.set(flags);
        encounters.beatenFlag(name -> flags.set(name, true));
        actions.onFlag((player, flag) -> flags.set(flag.name(), flag.on()));
        // A flag raised is news for everyone online: quests can count it.
        flags.onRaised(name -> com.hypixel.hytale.server.core.universe.Universe.get()
                .getPlayers()
                .forEach(online -> progress.signal(PlayerId.of(online.getUuid()), "flag:" + name, 1)));
        command(
                "hx-flags",
                "Lists the flags of the server that are set",
                null,
                java.util.List.of(),
                (player, args) -> flags.all().isEmpty()
                        ? Refusals.said(player, Text.key("helixcore.command.no_flags", "No flags are set."))
                        : String.join(", ", flags.all()));
        command(
                "hx-flag",
                "Sets or clears a flag of the server: /hx-flag <name> <on|off>",
                HelixCommands.ADMIN,
                java.util.List.of("name", "state"),
                (player, args) -> flags.set(args.get(0), !args.get(1).equalsIgnoreCase("off"))
                        ? Refusals.said(player, Text.key("helixcore.command.done", "Done."))
                        : Refusals.said(player, Text.key("helixcore.command.nothing_changed", "Nothing changed.")));
        getEventRegistry()
                .<String, com.hypixel.hytale.server.core.event.events.player.PlayerChatEvent>registerAsyncGlobal(
                        com.hypixel.hytale.event.EventPriority.LAST,
                        com.hypixel.hytale.server.core.event.events.player.PlayerChatEvent.class,
                        future -> future.thenApply(event -> {
                            // A spell spoken aloud: the words stay in chat, and the ability is used.
                            try {
                                if (!event.isCancelled() && event.getSender() != null) {
                                    abilities.say(PlayerId.of(event.getSender().getUuid()), event.getContent());
                                }
                            } catch (RuntimeException e) {
                                errors.accept("An incantation failed", e);
                            }
                            return event;
                        }));
        actions.onStanding((player, standing) -> standings.add(player, standing.standingId(), standing.amount()));
        actionWorld.statuses((holder, status) -> actions.status(PlayerId.of(holder), status));
        AtomicReference<AfflictionService> afflictionsLater = new AtomicReference<>();
        actions.onReaction(actionWorld::reaction);
        actions.onUpgrade(player -> noticesLater
                .get()
                .post(
                        player,
                        Refusals.said(player, Text.key("helixcore.command.upgrade", "Upgrade")),
                        equipment.upgrade(player)));
        taken.onHurt(holder -> actions.hurt(PlayerId.of(holder)));
        actions.onCastBroken(player -> noticesLater
                .get()
                .post(
                        player,
                        Refusals.said(player, Text.key("helixcore.command.cast_broken_title", "Cast broken")),
                        Refusals.said(
                                player, Text.key("helixcore.command.cast_broken", "You were hit while casting."))));
        abilities.traits(powers::trait);
        actionWorld.reaching(
                holder -> powers.trait(PlayerId.of(holder), HytaleTraitSystems.WARDED) > 0,
                (holder, affliction) -> afflictionsLater.get().afflict(PlayerId.of(holder), affliction),
                (player, reaction) -> {
                    actions.run(PlayerId.of(player), reaction.then());
                    progress.signal(PlayerId.of(player), "reaction:" + reaction.id(), 1);
                });
        actionWorld.counters(
                holder -> actions.dispel(PlayerId.of(holder)),
                (copier, from, time) -> actions.copy(PlayerId.of(copier), PlayerId.of(from), time)
                        .ifPresent(ability -> noticesLater
                                .get()
                                .post(
                                        PlayerId.of(copier),
                                        Refusals.said(
                                                PlayerId.of(copier),
                                                Text.key("helixcore.command.copied_title", "Copied")),
                                        Refusals.said(
                                                PlayerId.of(copier),
                                                Text.key(
                                                                "helixcore.command.copied",
                                                                "You hold {ability} for {seconds} s.")
                                                        .with(
                                                                "ability",
                                                                abilities
                                                                        .find(ability)
                                                                        .map(found -> Refusals.said(
                                                                                PlayerId.of(copier), found.nameText()))
                                                                        .orElse(ability),
                                                                "seconds",
                                                                time.toSeconds())))));
        abilities.beforeUse((player, ability) -> powers.trait(player, HytaleTraitSystems.SILENCED) > 0
                ? java.util.Optional.of(
                        Refusals.said(player, Text.key("helixcore.command.silenced", "You are silenced.")))
                : java.util.Optional.empty());
        constructs = new HytaleConstructs(
                clock,
                errors,
                new JsonConstructStore(
                        saved(saves, "constructs.tsv", JsonConstructStore.FORMAT),
                        getDataDirectory().resolve("constructs.tsv"),
                        errors),
                controlCore.blockChanges());
        ConstructService designs = new ConstructService(
                new JsonStateStore<>(data, "constructs", Blueprint.State.class, Blueprint.State.EMPTY), constructs);
        actions.onConstruct(new net.ofatech.helixcore.application.action.WorldActions(
                player -> controlCore.permissions().has(player, CONSTRUCTS),
                stays.movement(movement),
                constructs::build,
                (player, design) -> {
                    var built = designs.summon(player, design.blockId(), design.lasts());
                    if (!built.isSuccess()) {
                        controlCore
                                .notifications()
                                .toast(
                                        player,
                                        "Construct",
                                        Refusals.said(player, built.error()),
                                        ToastLevel.WARNING,
                                        3);
                    }
                }));
        fast.scheduleAtFixedRate(
                guarded(
                        "trails",
                        () -> powers.trailing()
                                .forEach((player, effects) ->
                                        effects.forEach(effect -> movement.particles(player, effect)))),
                250,
                250,
                java.util.concurrent.TimeUnit.MILLISECONDS);
        progress.onSignal((player, signal, amount) -> actions.onSignal(player, signal));
        levels.choices((player, choice) -> choices.of(player).active().containsValue(choice));
        CreatureService creatures =
                new CreatureService(tables, powers, abilities, actors, new java.util.Random(), clock, holder -> {
                    abilities.forget(holder);
                    genetics.forget(holder);
                    powers.forget(holder);
                    forms.forget(holder);
                    formStore.forget(holder);
                    actions.drop(holder);
                    actionWorld.forget(holder);
                    npcAbilities.remove(holder);
                    energies.forget(holder);
                    energyStore.forget(holder);
                });
        creaturesLater.set(creatures);
        creatures.areas(areas::area);
        actors.bind(
                creatures::known,
                (id, role, saved, world, wild) -> {
                    // A record that already keeps them is the truth; otherwise it takes what its body has.
                    Individual.Lived kept = recordsLater.get().lived(id);
                    Individual.Lived given = creatures.appeared(
                            PlayerId.of(id), role, kept == null ? saved : kept, world, wild && kept == null);
                    recordsLater.get().lives(id, given);
                    creatures
                            .memory(role)
                            .ifPresent(rules -> memories.appeared(PlayerId.of(id), role, rules, given.memory()));
                    return given;
                },
                id -> {
                    recordsLater.get().bodyLeft(id);
                    memories.left(PlayerId.of(id));
                    creatures.left(PlayerId.of(id));
                });
        GroupService groups = new GroupService(
                tables,
                new JsonGroupStore(
                        saved(saves, "groups.json", JsonGroupStore.FORMAT),
                        getDataDirectory().resolve("groups.json"),
                        errors),
                powers,
                actors,
                clock);
        groups.announce(news, errors);
        groups.writeOn(groupSaves, java.time.Duration.ofSeconds(5));
        groupsAtStop = groups;
        groups.tellWaiting((player, why) -> {
            controlCore
                    .notifications()
                    .toast(
                            player,
                            Refusals.said(player, Text.key("helixcore.command.no_main_title", "No main group")),
                            why,
                            ToastLevel.WARNING,
                            10);
            controlCore.notifications().message(player, why);
        });
        groups.words(HytalePlayers::words);
        groups.tellRefused((player, why) -> controlCore
                .notifications()
                .toast(
                        player,
                        Refusals.said(player, Text.key("helixcore.command.not_joined", "Not joined")),
                        why,
                        ToastLevel.WARNING,
                        10));
        RelationNews relationNews = new RelationNews(
                groups,
                (player, title, text) -> controlCore.notifications().toast(player, title, text, ToastLevel.INFO, 10));
        groups.onRelation(relationNews::changed);
        groups.limits(new GroupSettings(controlCore.settings(), groups::refresh));
        groups.wars(new net.ofatech.helixcore.application.group.WarSettings(controlCore.settings()));
        groups.follow(progress);
        FlightPowers flightPowers = new FlightPowers(
                player -> movement.isFlying(player.value()),
                player -> powers.trait(player, HytaleTraitEffects.FLIGHT),
                abilities,
                energies::canPay,
                id -> forms.registered().stream()
                        .filter(form -> form.id().equals(id))
                        .findFirst(),
                HytaleTraitEffects.FLIGHT);
        actionWorld.companions(id -> groups.companions(PlayerId.of(id)));
        actionWorld.regards((creature, player, change) ->
                memories.change(PlayerId.of(creature), PlayerId.of(player), change.familiarity(), change.regard()));
        java.util.function.BiFunction<PlayerId, String, String> infoCard =
                net.ofatech.helixcore.application.hud.InfoCard.of(
                        HytalePlayers::byName, genetics, levels, groups, standings, standings::registered);
        command(
                "hx-lineage",
                "Tells who sired you and whom you sired",
                null,
                java.util.List.of(),
                (player, args) -> lineage(player, player, genetics, playerNames));
        command(
                "hx-lineage-of",
                "Tells who sired a player and whom they sired",
                HelixCommands.ADMIN,
                java.util.List.of("player"),
                (admin, args) -> {
                    PlayerId whose = net.ofatech.helixcore.application.PlayerArguments.byNameOrId(
                            args.get(0),
                            name -> HytalePlayers.byName(name)
                                    .or(() -> net.ofatech.helixcore.application.PlayerArguments.known(
                                            name, playerNames.get())));
                    return whose == null ? nobody(admin, args.get(0)) : lineage(admin, whose, genetics, playerNames);
                });
        command(
                "hx-info",
                "Tells what a player online is: race, level, group and standings",
                null,
                java.util.List.of("player"),
                (player, args) -> infoCard.apply(player, args.get(0)));
        CreatureHarm<
                        com.hypixel.hytale.component.Ref<
                                com.hypixel.hytale.server.core.universe.world.storage.EntityStore>>
                creatureHarm = new CreatureHarm<>(
                        ref -> summonBodies.of(ref).map(Bodies.Live::owner),
                        summons::findByBody,
                        groups,
                        body -> summons.member(body).flatMap(of -> campTies.apply(of.camp())));
        getEntityStoreRegistry().registerSystem(actors.protection(creatureHarm));
        getEntityStoreRegistry()
                .registerSystem(summonWorld.assist(
                        (owner, other) -> groups.protectedFrom(PlayerId.of(owner), PlayerId.of(other))));
        java.util.function.BiFunction<
                        com.hypixel.hytale.component.Ref<
                                com.hypixel.hytale.server.core.universe.world.storage.EntityStore>,
                        com.hypixel.hytale.component.Store<
                                com.hypixel.hytale.server.core.universe.world.storage.EntityStore>,
                        UUID>
                striker = (body, store) -> {
                    var id = store.getComponent(
                            body, com.hypixel.hytale.server.core.entity.UUIDComponent.getComponentType());
                    return creatureHarm
                            .answers(null, body, id == null ? null : id.getUuid())
                            .orElse(null);
                };
        owners.set(striker);
        controlCore.scheduler().every(Duration.ofSeconds(5), groups::tick);
        // Telekinesis does not lift those a hit would not hurt: members of the holder's own group and its allies.
        movement.spare((holder, target) ->
                frozen.holds(target) || groups.protectedFrom(PlayerId.of(holder), PlayerId.of(target)));
        ShopService shop =
                new ShopService(tables, energies, actions::run, (player, signal) -> progress.signal(player, signal, 1));
        shop.log(line -> getLogger().at(Level.WARNING).log(line));
        shop.requirements(progress::facts);
        shop.saveable(data::keeps);

        HytaleNotice noticeHud = new HytaleNotice(lookOf, errors);
        NoticeService notices = new NoticeService(noticeHud, clock);

        noticesLater.set(notices);
        progress.onClaimedAtReset((player, quest) -> notices.post(
                player,
                Refusals.said(player, Text.key("helixcore.quest.claimed_title", "Quest reward")),
                Refusals.said(
                        player,
                        Text.key(
                                        "helixcore.quest.claimed_at_reset",
                                        "{name} was finished when it started over, so its reward was claimed for you.")
                                .with("name", quest.name()))));
        memories.onGrudge((player, role) -> notices.post(
                player,
                Refusals.said(player, Text.key("helixcore.command.grudge_title", "Grudge")),
                Refusals.said(
                        player,
                        Text.key("helixcore.command.grudge", "This {creature} remembers you.")
                                .with("creature", role.replace('_', ' ')))));
        command(
                "hx-creatures-forget",
                "Makes every creature forget a player, by name if online or by player id",
                HelixCommands.ADMIN,
                java.util.List.of("player"),
                (player, args) -> {
                    PlayerId forgotten = byNameOrId(args.get(0));
                    if (forgotten == null) {
                        return nobody(player, args.get(0));
                    }
                    Text said = memories.forget(forgotten)
                            ? Text.key("helixcore.command.creatures_forget", "Every creature forgets {name}.")
                            : Text.key(
                                    "helixcore.command.creatures_forget_partly",
                                    "Not everything about {name} could be forgotten. The server log may say why.");
                    return Refusals.said(player, said.with("name", args.get(0)));
                });
        EncounterCommands encounterCommands =
                new EncounterCommands(encounters, new HytaleTravel(errors), HytalePlayers::say);
        command(
                "hx-encounters",
                "Lists the encounters you can start and the ones that run",
                ENCOUNTERS,
                java.util.List.of(),
                (admin, args) -> encounterCommands.list(admin));
        command(
                "hx-encounter-start",
                "Starts an encounter where you stand",
                ENCOUNTERS,
                java.util.List.of("encounter"),
                (admin, args) -> encounterCommands.start(admin, args.get(0)));
        command(
                "hx-encounter-stop",
                "Stops an encounter by its number in /hx-encounters",
                ENCOUNTERS,
                java.util.List.of("number"),
                (admin, args) -> encounterCommands.stop(admin, args.get(0)));

        forms.upkeep(energies, (player, title, body) -> notices.post(player, title, body));
        progress.onSignal((player, signal, amount) -> notice(signal, player, levels, progress, choices, summons)
                .ifPresent(text -> notices.post(player, text[0], text[1])));

        NeedService needs = new NeedService(tables, energies, powers, facts, actions::run, notices::post);
        needsLater.set(needs);
        WeaknessesBuiltIns.register(needs);
        multiversalTale = controlCore
                .links()
                .register(new Link(
                        "helixcore:multiversaltale",
                        Text.of("MultiversalTale"),
                        Text.of(
                                "Emergency calls in space reach group members, players who can fly are not stranded, and"
                                        + " races and powers count against its dangers."),
                        java.util.List.of(new Link.Needs("OFATech:MultiversalTale", "")),
                        link -> {
                            MultiversalTaleLink.start(link, groups::companions, flightPowers::canFly);
                            MultiversalTaleLink.seasons(
                                    link,
                                    season -> skySeason = season,
                                    () -> getLogger()
                                            .at(Level.WARNING)
                                            .log(
                                                    "This MultiversalTale has no seasons to tell. Update MultiversalTale."),
                                    e -> getLogger()
                                            .at(Level.WARNING)
                                            .withCause(e)
                                            .log("MultiversalTale could not tell the season; this is logged once"));
                            MultiversalTaleLink.places(
                                    link,
                                    places -> worldPlaces = places,
                                    () -> getLogger()
                                            .at(Level.WARNING)
                                            .log("This MultiversalTale cannot tell where worlds are. Update"
                                                    + " MultiversalTale."),
                                    e -> getLogger()
                                            .at(Level.WARNING)
                                            .withCause(e)
                                            .log(
                                                    "MultiversalTale could not tell where a world is; this is logged once"));
                            MultiversalTaleLink.dangers(
                                    link,
                                    needs,
                                    () -> getLogger()
                                            .at(Level.WARNING)
                                            .log(
                                                    "This MultiversalTale has no danger ratings, so races and powers do not count"
                                                            + " against its dangers. Update MultiversalTale."));
                        }));
        scienceCore = controlCore
                .links()
                .register(new Link(
                        "helixcore:sciencecore",
                        Text.of("ScienceCore"),
                        Text.of("Races change the radiation a body takes, and groups count where an admin lets only"
                                + " some sources hurt."),
                        java.util.List.of(new Link.Needs("OFATech:ScienceCore", "")),
                        link -> {
                            try {
                                net.ofatech.helixcore.infrastructure.platforms.sciencecore.ScienceCoreLink.start(
                                        link, needs, groups, needs::earth, geneSickness);
                            } catch (LinkageError e) {
                                getLogger()
                                        .at(Level.WARNING)
                                        .log("This ScienceCore has no race or group answers for radiation. Update"
                                                + " ScienceCore.");
                            }
                        }));
        MeterService meters = new MeterService(tables, energies, powers, actions::run, notices::post, clock);
        progress.onSignal(meters::onSignal);
        WeaponService weapons = new WeaponService(
                tables,
                new JsonStateStore<>(data, "weapons", Weapon.State.class, Weapon.State.EMPTY),
                powers,
                new HytaleItems(errors)::held,
                energies,
                progress::facts,
                notices::post);
        weapons.log(line -> getLogger().at(Level.WARNING).log(line));
        progress.onExperience(weapons::onSignal);
        actions.onWeapon((player, action) -> {
            if (action instanceof Action.Evolve evolve) {
                weapons.evolve(player, evolve.weaponId());
            } else if (action instanceof Action.Release release) {
                var out = weapons.release(player, release.weaponId());
                if (!out.isSuccess()) {
                    controlCore
                            .notifications()
                            .toast(
                                    player,
                                    Refusals.said(player, Text.key("helixcore.command.weapon", "Weapon")),
                                    Refusals.said(player, out.error()),
                                    ToastLevel.WARNING,
                                    3);
                }
            } else if (action instanceof Action.Seal seal) {
                weapons.seal(player, seal.weaponId());
            }
        });
        // Every hit between holders is a signal, for meters such as rage: "hit" for the one who lands it and
        // "hurt" for a player who takes it. Other mods hear of it from HytaleSignals.Blows, with the damage done.
        dealt.onHit((attacker, hurt) -> {
            if (com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(attacker) != null) {
                progress.count(PlayerId.of(attacker), "hit", 1);
            }
            if (hurt != null
                    && com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(hurt) != null) {
                progress.count(PlayerId.of(hurt), "hurt", 1);
            }
        });
        AfflictionService afflictions = new AfflictionService(
                tables,
                new JsonStateStore<>(data, "afflictions", Affliction.State.class, Affliction.State.EMPTY),
                powers,
                actions::run,
                notices::post,
                clock);
        afflictionsLater.set(afflictions);
        actions.onAffliction((player, action) -> {
            if (action instanceof Action.Afflict afflict) {
                afflictions.afflict(player, afflict.afflictionId());
            } else if (action instanceof Action.Cure cure) {
                afflictions.cure(player, cure.afflictionId());
            }
        });

        HytaleSlotHud slotHud = new HytaleSlotHud(lookOf, errors);
        looksFollowed = hudLooks.follow(
                controlCore.events(),
                () -> com.hypixel.hytale.server.core.universe.Universe.get().getPlayers().stream()
                        .map(online -> PlayerId.of(online.getUuid()))
                        .toList(),
                player -> {
                    slotHud.restyle(player);
                    noticeHud.restyle(player);
                });
        SlotHudService hud = new SlotHudService(
                abilities, slotHud, (player, slot) -> slotKeys(controlCore, player, slot), energies::bars, clock);
        abilities.onChange(hud::refresh);
        // Registered with ControlCore so players turn it on and off with their other HUDs.
        controlCore
                .huds()
                .register(HudElement.of("helixcore", "slots")
                        .displayName("Ability slots")
                        .describedAs("Your six ability slots with their keys, cooldowns and mastery.")
                        .onShow(hud::show)
                        .onHide(hud::hide));
        // Each on its own: one that fails must not stop the others that second.
        java.util.Map<String, Runnable> ticks = new java.util.LinkedHashMap<>();
        offers.teller((player, line) -> {
            notices.post(player, Refusals.said(player, Text.key("helixcore.offer.title", "A choice")), line);
            HytalePlayers.say(player, line);
        });
        ticks.put("hud", hud::tick);
        ticks.put("notices", notices::tick);
        ticks.put("constructs", constructs::tick);
        // Each player's share runs on their own world thread: there, asking where they stand or what they hold
        // is a plain read, where from this thread every question would wait for the world to answer.
        BiConsumer<PlayerId, Runnable> onWorld = (player, work) -> {
            try {
                facts.onWorld(player, () -> {
                    try {
                        work.run();
                    } catch (RuntimeException e) {
                        errors.accept("A tick failed for " + player.value(), e);
                    }
                });
            } catch (RuntimeException e) {
                // Their world is closing and takes no more work; the others still get their turn.
            }
        };
        ticks.put("needs", () -> needs.tick(onWorld));
        ticks.put("afflictions", afflictions::tick);
        ticks.put("meters", meters::tick);
        ticks.put("weapons", () -> weapons.tick(onWorld));
        ticks.put("genetics", genetics::tick);
        ticks.put("forms", forms::tick);
        ticks.put("kept forms", () -> forms.askAgain(onWorld));
        ticks.put("form upkeep", () -> forms.pay(onWorld));
        ticks.put("actions", actions::tick);
        ticks.put("offers", offers::tick);
        ticks.put("progress", progress::tick);
        ticks.put("creatures", creatures::tick);
        ticks.put(
                "creature memory",
                () -> memories.tick(com.hypixel.hytale.server.core.universe.Universe.get().getPlayers().stream()
                        .map(online -> PlayerId.of(online.getUuid()))
                        .toList()));
        ticks.put("partners", () -> summons.tick(onWorld));
        summons.sight(new net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleSight(errors));
        summons.callWait(creatureLimits::callWait);
        summonWorld.stances(summons.stances());
        ticks.put(
                "orders",
                new net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleStances(summons.stances(), errors)
                        ::tick);
        ticks.put(
                "sight",
                () -> summons.watch(com.hypixel.hytale.server.core.universe.Universe.get().getPlayers().stream()
                        .map(online -> PlayerId.of(online.getUuid()))
                        .toList()));
        ticks.put("creature records", summons::keep);
        ticks.put("bestiary", bestiary::keep);
        ticks.put("equipment", equipment::tick);
        // The game says when an inventory changes, so a ring put on works at once; the tick above stays until
        // that has been seen in a running game.
        var npcWorld = new net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleNpcs(actors, errors);
        var npcs = new net.ofatech.helixcore.application.creature.NpcService(
                npcWorld,
                (player, name, amount, details) -> {
                    progress.signal(player, name, amount, details);
                    if (name.startsWith("use:")) {
                        bestiary.met(player, name.substring("use:".length()));
                    }
                },
                errors);
        npcWorld.bind(npcs);
        npcWorld.systems().forEach(getEntityStoreRegistry()::registerSystem);
        getEntityStoreRegistry().registerSystem(npcWorld.hurting(bestiary::met));
        for (var heard : new net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleSignals(
                        (player, name, amount) -> progress.signal(player, name, amount), errors)
                .systems(player -> fast.execute(guarded("equipment", () -> equipment.refresh(player))))) {
            getEntityStoreRegistry().registerSystem(heard);
        }
        controlCore
                .scheduler()
                .every(
                        Duration.ofSeconds(1),
                        () -> ticks.forEach((name, tick) -> {
                            try {
                                tick.run();
                            } catch (RuntimeException e) {
                                errors.accept("The " + name + " tick failed", e);
                            }
                        }));

        // Sources keep their own state and give it again when the player comes back.
        controlCore.events().subscribe(PlayerJoined.class, joined -> {
            bestiaryGuide.joined(joined.player().id());
            forms.joined(joined.player().id());
            genetics.load(joined.player().id());
            progress.load(joined.player().id());
            equipment.refresh(joined.player().id());
            levels.load(joined.player().id());
            needs.load(joined.player().id());
            afflictions.load(joined.player().id());
            meters.load(joined.player().id());
            weapons.load(joined.player().id());
            choices.load(joined.player().id());
            groups.load(joined.player().id());
            summons.joined(joined.player().id());
            relationNews.joined(joined.player().id());
            // Last: what a choice may hold depends on the abilities loaded above.
            offers.joined(joined.player().id());
        });
        // The game puts movement settings back when a player enters a world, so traits are applied again.
        controlCore.events().subscribe(PlayerEnteredWorld.class, entered -> {
            needs.endExposure(entered.player().id());
            powers.reapply(entered.player().id());
            appearance.apply(
                    entered.player().id(), powers.looks(entered.player().id()));
            // Asked in the world: a kept form may only hold there, as at night.
            facts.onWorld(
                    entered.player().id(), () -> forms.entered(entered.player().id()));
        });
        controlCore.events().subscribe(PlayerLeft.class, left -> {
            PlayerId player = left.player().id();
            // Each by itself: a step that fails must not keep the later ones from running.
            java.util.stream.Stream.<Runnable>of(
                            () -> hud.hide(player),
                            // Before anything is forgotten: ending the form puts the player's own slots back and saves
                            // them, and a
                            // kept form is saved first.
                            () -> forms.suspend(player),
                            () -> offers.left(player),
                            // Before the powers are forgotten, as it takes back what partners gave.
                            () -> summons.forget(player),
                            () -> nameCommands.forget(player),
                            () -> gearCommands.forget(player),
                            () -> movement.forget(player),
                            () -> appearance.forget(player),
                            () -> energies.forget(player),
                            () -> gameEnergyForget.accept(player),
                            () -> genetics.forget(player),
                            () -> progress.forget(player),
                            () -> forms.forget(player),
                            () -> equipment.forget(player),
                            () -> actions.forget(player),
                            () -> actionWorld.forget(player),
                            () -> levels.forget(player),
                            () -> choices.forget(player),
                            () -> standings.forget(player),
                            () -> designs.forget(player),
                            () -> groups.forget(player),
                            () -> notices.forget(player),
                            () -> needs.forget(player),
                            () -> afflictions.forget(player),
                            () -> meters.forget(player),
                            () -> weapons.forget(player),
                            () -> discoveriesLater.get().forget(player),
                            // Last: a power given late by one above must not find these already emptied.
                            () -> abilities.forget(player),
                            () -> powers.forget(player),
                            () -> data.forget(player))
                    .forEach(step ->
                            guarded("leaving of " + player.value(), step).run());
        });

        for (int number = 1; number <= AbilitiesApi.SLOTS; number++) {
            int slot = number;
            // No default keys: the keys the server can see are all used by the game, so players choose their own.
            controlCore
                    .keymaps()
                    .register(KeyAction.of("helixcore", "slot-" + slot)
                            .displayName("Ability slot " + slot)
                            .describedAs("Uses the ability you put in slot " + slot + " with /hx-slot.")
                            .onPress(player -> abilities.pressSlot(player, slot).onFailure(error -> {
                                // A cooldown is refused silently: telling it on every press would be noise.
                                if (!"Ability.OnCooldown".equals(error.code())) {
                                    controlCore
                                            .notifications()
                                            .toast(
                                                    player,
                                                    Refusals.said(
                                                            player,
                                                            Text.key(
                                                                            "helixcore.command.ability_slot",
                                                                            "Ability slot {slot}")
                                                                    .with("slot", slot)),
                                                    Refusals.said(player, error),
                                                    ToastLevel.WARNING,
                                                    2);
                                }
                            }))
                            // Short enough for combos, long enough to drop a key's accidental double report.
                            .repeatCooldown(Duration.ofMillis(50)));
        }
        AtomicReference<BiConsumer<PlayerId, String>> openTree = new AtomicReference<>((player, tree) -> {});
        HytaleWheel wheel = new HytaleWheel(
                player -> new WheelSession(
                        player,
                        abilities,
                        clock,
                        ability -> progress.trees().stream()
                                .filter(tree -> tree.ability().equals(ability))
                                .map(net.ofatech.helixcore.domain.model.progress.SkillTree::id)
                                .findFirst()
                                .orElse("")),
                lookOf,
                (player, tree) -> openTree.get().accept(player, tree),
                errors);
        controlCore
                .keymaps()
                .register(KeyAction.of("helixcore", "wheel")
                        .displayName("Skill wheel")
                        .describedAs("Opens the wheel of all your powers; /hx-wheel does the same.")
                        .onPress(wheel::open));
        register(new HxCommand(
                "hx-wheel", "Opens the wheel of all your powers", null, java.util.List.of(), (player, args) -> {
                    wheel.open(player);
                    return Refusals.said(
                            player, Text.key("helixcore.command.opening_wheel", "Opening the skill wheel"));
                }));
        HytaleRacePicker picker = new HytaleRacePicker(
                (player, done) -> genetics.pick(player, done.raceIds(), done.choices()), lookOf, errors);
        picker.mixing(genetics::mixing);
        var resetTwice = new net.ofatech.helixcore.application.Confirmations(java.time.Clock.systemUTC());
        HytaleItems resetItems = new HytaleItems(errors);
        genetics.resets(
                resetItems::held,
                (player, item) -> resetItems.take(player, item, 1),
                (player, pay) -> picker.openReset(
                        player,
                        genetics.races(),
                        done -> genetics.repick(player, done.raceIds(), done.choices(), pay),
                        resetTwice));
        picker.showing(player -> (race, picked) -> net.ofatech.helixcore.application.hud.RacePick.preview(
                genetics.gifts(race, picked),
                powers::combined,
                id -> abilities
                        .find(id)
                        .map(found -> Refusals.said(player, found.nameText()))
                        .orElseGet(() -> HubTabs.label(id))));
        picker.colouredBy((gene, allele) ->
                net.ofatech.helixcore.application.hud.RacePick.colourOf(genetics.gives(gene, allele)));
        // A species gives its own gifts; what a player is can change whenever what they have does.
        powers.onChange(
                player -> genetics.speciesSignal(player).ifPresent(signal -> progress.signal(player, signal, 1)));
        // A character with no DNA is asked for a race when they enter a world, and can ask again with a command.
        genetics.register("helixcore", Entries.BUILT_IN, Race.TRORK_GENE);
        Race.SHIPPED.forEach(race -> genetics.register("helixcore", Entries.BUILT_IN, race));
        Instant racesShipped = JsonShippedRaces.since(
                saved(saves, "shipped-races.json", JsonShippedRaces.FORMAT), Instant.now(), errors);
        controlCore.events().subscribe(PlayerEnteredWorld.class, entered -> {
            PlayerId player = entered.player().id();
            boolean newPlayer = controlCore
                    .sessions()
                    .find(player)
                    .map(session -> !session.firstJoin().isBefore(racesShipped))
                    .orElse(false);
            if (HubTabs.asksForRace(genetics, genetics.races(), player, newPlayer)) {
                picker.open(player, genetics.races());
            }
        });
        net.ofatech.helixcore.application.genetics.Heritage.register(progress, kinds, genetics);
        register(new HxCommand(
                "hx-human",
                "Switches between your race's form and a human-like one",
                null,
                java.util.List.of(),
                (player, args) -> net.ofatech.helixcore.application.genetics.Heritage.swap(genetics, player)));
        register(new HxCommand(
                "hx-race-pick", "Picks the race of a new character", null, java.util.List.of(), (player, args) -> {
                    if (!genetics.of(player).unpicked()) {
                        return Refusals.said(
                                player, Text.key("helixcore.command.has_dna", "Your character already has its DNA."));
                    }
                    picker.open(player, genetics.races());
                    return Refusals.said(
                            player, Text.key("helixcore.command.opening_races", "Opening the race picker"));
                }));
        systemCommands(levels, choices, shop);
        command("hx-group", "Shows your groups", null, java.util.List.of(), (player, args) -> {
            String selected = groups.selectedId(player);
            String all = groups.all(player).stream()
                    .map(group -> Refusals.said(
                                    player,
                                    Text.key(
                                                    "helixcore.command.group_line",
                                                    "{name}: level {level}, {xp} experience, {members} member(s)")
                                            .with(
                                                    "name",
                                                    group.name(),
                                                    "level",
                                                    groups.level(group),
                                                    "xp",
                                                    group.xp(),
                                                    "members",
                                                    group.members().size()))
                            + (group.owner().equals(player.value())
                                    ? "; "
                                            + Refusals.said(
                                                    player, Text.key("helixcore.command.you_own", "you are the owner"))
                                    : "")
                            + (group.mains().containsKey(player.value())
                                    ? "; "
                                            + Refusals.said(
                                                    player, Text.key("helixcore.command.your_main", "your main group"))
                                    : "")
                            + (group.id().equals(selected)
                                    ? "; " + Refusals.said(player, Text.key("helixcore.command.selected", "selected"))
                                    : ""))
                    .collect(java.util.stream.Collectors.joining(" | "));
            return all.isEmpty()
                    ? Refusals.said(player, Text.key("helixcore.command.no_group", "You are in no group."))
                    : all;
        });
        command(
                "hx-group-select",
                "Chooses which of your groups your group commands act on",
                null,
                java.util.List.of("group"),
                (player, args) -> groups.named(player, args.get(0))
                        .map(group -> groups.select(player, group.id()))
                        .map(done -> done.isSuccess()
                                ? Refusals.said(
                                        player,
                                        Text.key("helixcore.command.is_selected", "{name} is selected.")
                                                .with("name", done.value().name()))
                                : Refusals.said(player, done.error()))
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_in", "You are in no group called {group}.")
                                        .with("group", args.get(0)))));
        DiplomacyCommands diplomacy = new DiplomacyCommands(groups, HytalePlayers::pvp, clock);
        Refusals.words(HytalePlayers::words);
        diplomacy.words(HytalePlayers::words);
        FactionCommands factions = new FactionCommands(groups, diplomacy, HytalePlayers::words, clock);
        factionCommands(factions);
        command(
                "hx-group-main",
                "Makes one of your groups your main one, once a day",
                null,
                java.util.List.of("group"),
                (player, args) -> factions.main(player, args.get(0)));
        command(
                "hx-group-main-for",
                "Makes one of a player's groups their main one, at any time",
                HelixCommands.ADMIN,
                java.util.List.of("player", "group"),
                (admin, args) -> HytalePlayers.byName(args.get(0))
                        .map(player -> groups.named(player, args.get(1))
                                .map(group -> groups.mainByAdmin(player, group.id()))
                                .map(done -> done.isSuccess()
                                        ? Refusals.said(
                                                admin,
                                                Text.key(
                                                                "helixcore.command.main_of",
                                                                "{group} is the main group of {name} now.")
                                                        .with(
                                                                "group",
                                                                done.value().name(),
                                                                "name",
                                                                args.get(0)))
                                        : Refusals.said(admin, done.error()))
                                .orElseGet(() -> Refusals.said(
                                        admin,
                                        Text.key(
                                                        "helixcore.command.no_group_called",
                                                        "{name} is in no group called {group}.")
                                                .with("name", args.get(0), "group", args.get(1)))))
                        .orElseGet(() -> Refusals.said(
                                admin,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        command("hx-group-create", "Founds a group", null, java.util.List.of("name"), (player, args) -> {
            var made = groups.create(player, args.get(0));
            return made.isSuccess()
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.command.you_founded", "You founded {name}.")
                                    .with("name", made.value().name()))
                    : Refusals.said(player, made.error());
        });
        command(
                "hx-group-invite",
                "Invites a player into your group",
                null,
                java.util.List.of("player"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(invited -> {
                            var sent = groups.invite(player, groups.selectedId(player), invited);
                            if (sent.isSuccess()) {
                                controlCore
                                        .notifications()
                                        .toast(
                                                invited,
                                                Refusals.said(
                                                        invited,
                                                        Text.key("helixcore.command.invitation", "Group invitation")),
                                                Refusals.said(
                                                        invited,
                                                        Text.key(
                                                                        "helixcore.command.invited_to",
                                                                        "You were invited to {name}. Accept on the Group tab.")
                                                                .with(
                                                                        "name",
                                                                        sent.value()
                                                                                .name())),
                                                ToastLevel.INFO,
                                                6);
                            }
                            return sent.isSuccess()
                                    ? Refusals.said(
                                            player,
                                            Text.key("helixcore.command.you_invited", "Invited {name}.")
                                                    .with("name", args.get(0)))
                                    : Refusals.said(player, sent.error());
                        })
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        command("hx-group-accept", "Joins the group you were invited to", null, java.util.List.of(), (player, args) -> {
            var joined = groups.accept(player);
            return joined.isSuccess()
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.command.you_joined", "You joined {name}.")
                                    .with("name", joined.value().name()))
                    : Refusals.said(player, joined.error());
        });
        command(
                "hx-group-leave",
                "Leaves your group; asks first",
                null,
                java.util.List.of(),
                (player, args) -> diplomacy.leave(player));
        groupCommand(
                "hx-group-kick",
                "Removes a member from your group",
                (owner, other) -> groups.kick(owner, groups.selectedId(owner), other, Duration.ZERO));
        groupCommand(
                "hx-group-exile",
                "Removes a member and bars them for a week",
                (owner, other) -> groups.kick(owner, groups.selectedId(owner), other, Duration.ofDays(7)));
        groupCommand(
                "hx-group-transfer",
                "Hands your group to a member",
                (owner, other) -> groups.transfer(owner, groups.selectedId(owner), other));
        groupCommand(
                "hx-group-promote",
                "Moves a member one rank up",
                (owner, other) -> groups.promote(owner, groups.selectedId(owner), other, true));
        groupCommand(
                "hx-group-demote",
                "Moves a member one rank down",
                (owner, other) -> groups.promote(owner, groups.selectedId(owner), other, false));
        groupCommand("hx-group-request", "Asks to join a player's group", groups::request);
        groupCommand(
                "hx-group-approve",
                "Lets a player who asked join your group",
                (owner, other) -> groups.answer(owner, groups.selectedId(owner), other, true));
        diplomacyCommand(
                "hx-group-ally", "Offers an alliance to a player's main group, or accepts theirs", diplomacy::ally);
        diplomacyCommand(
                "hx-group-unally", "Ends an alliance with a player's main group; asks first", diplomacy::unally);
        diplomacyCommand(
                "hx-group-partner",
                "Offers a partnership to a player's main group, or accepts theirs",
                diplomacy::partner);
        diplomacyCommand("hx-group-rival", "Declares a player's main group a rival", diplomacy::rival);
        diplomacyCommand(
                "hx-group-neutral",
                "Ends what your group is to a player's main group, or takes an offer back; asks first",
                diplomacy::neutral);
        diplomacyCommand("hx-group-war", "Declares war on a player's main group; asks first", diplomacy::war);
        diplomacyCommand(
                "hx-group-peace", "Offers peace to a player's main group, or accepts theirs", diplomacy::peace);
        command(
                "hx-group-why",
                "Tells which rule decides whether you and a player can hurt each other",
                null,
                java.util.List.of("player"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(other -> diplomacy.why(player, other, args.get(0)))
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        command(
                "hx-wars",
                "Lists every war between groups",
                HelixCommands.ADMIN,
                java.util.List.of(),
                (admin, args) -> diplomacy.wars(admin));
        command(
                "hx-war-end",
                "Ends a war by its number in /hx-wars",
                HelixCommands.ADMIN,
                java.util.List.of("number"),
                (admin, args) -> diplomacy.endWar(admin, args.get(0)));
        command(
                "hx-group-open",
                "Lets players ask to join your group: on or off",
                null,
                java.util.List.of("state"),
                (player, args) -> {
                    var changed = groups.open(
                            player, groups.selectedId(player), args.get(0).equals("on"));
                    return changed.isSuccess()
                            ? (changed.value().open()
                                    ? Refusals.said(
                                            player,
                                            Text.key("helixcore.command.takes_requests", "{name} takes requests.")
                                                    .with(
                                                            "name",
                                                            changed.value().name()))
                                    : Refusals.said(
                                            player,
                                            Text.key("helixcore.command.no_requests", "{name} takes no requests.")
                                                    .with(
                                                            "name",
                                                            changed.value().name())))
                            : Refusals.said(player, changed.error());
                });
        command(
                "hx-group-disband",
                "Ends your group; asks first",
                null,
                java.util.List.of(),
                (player, args) -> diplomacy.disband(player));
        command("hx-summons", "Shows the summons you own", null, java.util.List.of(), (player, args) -> {
            Map<String, Integer> owned = summons.owned(player);
            return owned.isEmpty()
                    ? Refusals.said(player, Text.key("helixcore.command.no_summons", "You own no summons."))
                    : Refusals.said(
                            player,
                            Text.key("helixcore.command.your_summons", "Your summons: {list}")
                                    .with("list", owned));
        });
        slowCommand(
                "hx-summon",
                "Calls one of your summons; 'none' sends them away",
                null,
                java.util.List.of("summon"),
                (player, args) -> {
                    if (args.get(0).equals("none")) {
                        summons.dismiss(player);
                        return Refusals.said(
                                player, Text.key("helixcore.command.summons_gone", "Your summons are gone."));
                    }
                    var called = summons.call(player, args.get(0));
                    return called.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.at_your_side", "{name} is at your side.")
                                            .with("name", called.value().name()))
                            : Refusals.said(player, called.error());
                });
        slowCommand(
                "hx-capture",
                "Captures a summon from what you killed last",
                null,
                java.util.List.of(),
                (player, args) -> {
                    var captured = summons.captureRecent(player);
                    return captured.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.arise", "Arise: {name}.")
                                            .with("name", captured.value().name()))
                            : Refusals.said(player, captured.error());
                });
        slowCommand(
                "hx-summon-give",
                "Gives you a summon",
                HelixCommands.ADMIN,
                java.util.List.of("summon"),
                (player, args) -> {
                    var given = summons.give(player, args.get(0));
                    return given.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.you_own_summon", "You now own a {name}.")
                                            .with("name", given.value().name()))
                            : Refusals.said(player, given.error());
                });
        HytaleItems held = new HytaleItems(errors);
        register(new HxCommand(
                "hx-fit",
                "Lets the item in your hand go in a kind of accessory slot, until the server restarts",
                HelixCommands.ADMIN,
                java.util.List.of("slot"),
                (player, args) -> held.held(player)
                        .map(item -> {
                            equipment.fit(item, args.get(0));
                            return Refusals.said(
                                    player,
                                    Text.key("helixcore.command.now_fits", "{item} now fits the slot {slot}.")
                                            .with("item", item, "slot", args.get(0)));
                        })
                        .orElseGet(() -> Refusals.said(
                                player, Text.key("helixcore.command.hold_first", "Hold the item first.")))));
        // The same moves as the page, for when its item slots misbehave: the held item goes in or comes out.
        register(new HxCommand(
                "hx-equip",
                "Puts the item in your hand in an accessory slot, for example: ring 1",
                null,
                java.util.List.of("slot", "number"),
                (player, args) -> accessory(player, args, (slot, index) -> equipment.equip(player, slot, index))));
        register(new HxCommand(
                "hx-unequip",
                "Gives back the item in an accessory slot, for example: ring 1",
                null,
                java.util.List.of("slot", "number"),
                (player, args) ->
                        accessory(player, args, (slot, index) -> equipment.unequip(player, slot + "#" + index))));
        HytaleAccessories accessories = new HytaleAccessories(equipment, lookOf, errors);
        controlCore
                .keymaps()
                .register(KeyAction.of("helixcore", "accessories")
                        .displayName("Accessories")
                        .describedAs("Opens your accessory slots; /hx-accessories does the same.")
                        .onPress(accessories::open));
        register(new HxCommand(
                "hx-accessories", "Opens your accessory slots", null, java.util.List.of(), (player, args) -> {
                    accessories.open(player);
                    return Refusals.said(
                            player, Text.key("helixcore.command.opening_accessories", "Opening your accessories"));
                }));
        UniqueService uniques = new UniqueService(
                tables,
                new FileUniqueStore(
                        saved(saves, "uniques.tsv", FileUniqueStore.FORMAT),
                        getDataDirectory().resolve("uniques.tsv"),
                        errors),
                powers,
                (player, title, body) -> notices.post(player, title, body));
        uniquesLater.set(uniques);
        actions.onCustom(kinds::run);
        actions.onUnique((player, action) -> {
            if (action instanceof Action.Claim claim) {
                var claimed = uniques.claim(player, claim.uniqueId());
                if (!claimed.isSuccess()) {
                    controlCore
                            .notifications()
                            .toast(player, "Power", Refusals.said(player, claimed.error()), ToastLevel.WARNING, 3);
                }
            } else if (action instanceof Action.Renounce renounce) {
                uniques.release(player, renounce.uniqueId());
            }
        });
        controlCore
                .events()
                .subscribe(
                        PlayerJoined.class,
                        joined -> uniques.load(joined.player().id()));
        command(
                "hx-uniques",
                "Lists the one-holder powers and who holds each",
                null,
                java.util.List.of(),
                (player, args) -> uniques.registered().isEmpty()
                        ? Refusals.said(
                                player, Text.key("helixcore.command.no_uniques", "There are no one-holder powers."))
                        : uniques.registered().stream()
                                .map(unique -> unique.name() + ": "
                                        + (uniques.holders(unique.id()).isEmpty()
                                                ? Refusals.said(player, Text.key("helixcore.command.nobody", "nobody"))
                                                : uniques.holders(unique.id()).stream()
                                                        .map(holder -> nameOf(holder.value()))
                                                        .collect(java.util.stream.Collectors.joining(" + "))))
                                .collect(java.util.stream.Collectors.joining(", ")));
        command(
                "hx-unique-claim",
                "Makes you the holder of a one-holder power",
                HelixCommands.ADMIN,
                java.util.List.of("power"),
                (player, args) -> {
                    var claimed = uniques.claim(player, args.get(0));
                    return claimed.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.is_yours", "{name} is yours.")
                                            .with("name", claimed.value().name()))
                            : Refusals.said(player, claimed.error());
                });
        register(new HxCommand(
                "hx-bestiary",
                "Opens the bestiary in the Guide, at an entry if you name one",
                null,
                java.util.List.of(),
                java.util.List.of("entry"),
                (player, args) -> bestiaryGuide.open(player, args.get(0))));
        command(
                "hx-bestiary-grant",
                "Unlocks a bestiary entry, or all of them, for a player",
                HelixCommands.ADMIN,
                java.util.List.of("player", "entry", "state"),
                (admin, args) -> {
                    PlayerId whose = byNameOrId(args.get(0));
                    return whose == null
                            ? nobody(admin, args.get(0))
                            : bestiary.granted(admin, whose, args.get(0), args.get(1), args.get(2));
                });
        command(
                "hx-bestiary-reset",
                "Locks a bestiary entry, or all of them, for a player again",
                HelixCommands.ADMIN,
                java.util.List.of("player", "entry"),
                (admin, args) -> {
                    PlayerId whose = byNameOrId(args.get(0));
                    return whose == null
                            ? nobody(admin, args.get(0))
                            : bestiary.forgotten(admin, whose, args.get(0), args.get(1));
                });
        command(
                "hx-choice-clear",
                "Takes away a player's saved choice in one group of options",
                HelixCommands.ADMIN,
                java.util.List.of("player", "option-group"),
                (admin, args) -> {
                    PlayerId whose = byNameOrId(args.get(0));
                    if (whose == null) {
                        return Refusals.said(
                                admin,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)));
                    }
                    if (!choices.of(whose).active().containsKey(args.get(1))) {
                        return Refusals.said(
                                admin,
                                Text.key("helixcore.command.no_choice", "{name} has no choice in {group}.")
                                        .with("name", args.get(0), "group", args.get(1)));
                    }
                    choices.clear(whose, args.get(1));
                    return Refusals.said(
                            admin,
                            Text.key("helixcore.command.choice_cleared", "{name} has no choice in {group} now.")
                                    .with("name", args.get(0), "group", args.get(1)));
                });
        command(
                "hx-gene-restore",
                "Puts back the genes radiation changed on a player",
                HelixCommands.ADMIN,
                java.util.List.of("player"),
                (admin, args) -> {
                    PlayerId whose = byNameOrId(args.get(0));
                    if (whose == null) {
                        return Refusals.said(
                                admin,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)));
                    }
                    var restored = genetics.restore(whose);
                    return restored.isSuccess()
                            ? Refusals.said(
                                    admin,
                                    Text.key("helixcore.command.genes_restored", "Restored for {name}: {genes}.")
                                            .with("name", args.get(0), "genes", String.join(", ", restored.value())))
                            : Refusals.said(admin, restored.error());
                });
        command(
                "hx-unique-release",
                "Takes a one-holder power from whoever holds it",
                HelixCommands.ADMIN,
                java.util.List.of("power"),
                (player, args) -> uniques.release(args.get(0))
                        ? Refusals.said(player, Text.key("helixcore.command.released", "Released."))
                        : Refusals.said(
                                player,
                                Text.key("helixcore.command.nobody_holds", "Nobody holds {power}.")
                                        .with("power", args.get(0))));
        DuelService duels = new DuelService(
                (player, signal) -> progress.signal(player, signal, 1),
                (player, body) -> notices.post(
                        player,
                        HytalePlayers.words(player, Text.key("helixcore.duel.title", "Duel")),
                        HytalePlayers.words(player, body)),
                clock);
        ContractService contracts = new ContractService(
                tables,
                new JsonContractStore(
                        saved(saves, "contracts.json", JsonContractStore.FORMAT),
                        getDataDirectory().resolve("contracts.json"),
                        errors),
                groups,
                clock,
                (one, other) -> duels.opponent(one).filter(other::equals).isPresent());
        groups.warBar(contracts::warBarred);
        groups.joinBar(contracts::joinBarred);
        contracts.announce(news, errors);
        contracts.countsOn(Thread::startVirtualThread);
        ContractSettings contractSettings = new ContractSettings(controlCore.settings());
        contracts.rules(contractSettings);
        contractsLater.set(contracts);
        summons.contracts(contracts);
        groups.openGearMove(groupId -> contracts.moves().stream()
                .filter(move -> move.creature() != null)
                .map(ItemMove::creature)
                .distinct()
                .anyMatch(creature -> creatureRecords
                        .find(creature)
                        .map(Individual::group)
                        .filter(groupId::equals)
                        .isPresent()));
        groups.creatureRecords(creatureRecords);
        groups.contractsReadable(contracts::readInFull);
        groups.cleanUpEndedLeaders();
        ContractWords contractWords = new ContractWords(contracts, groups);
        diplomacy.warCost(contractWords::brokenByWar);
        diplomacy.stakes(
                (player, groupId) -> HubTabs.disbanding(player, groups, contracts, contractWords, groupId),
                (player, group) -> {
                    String costs = HubTabs.leaving(groups, player, group);
                    return costs.isEmpty() ? "" : " " + costs;
                });
        ContractCommands contractCommands = new ContractCommands(
                contracts,
                groups,
                diplomacy,
                contractWords,
                HytaleItemMoves::exists,
                (player, text) -> controlCore.notifications().message(player, text),
                clock);
        ContractNews contractNews = new ContractNews(contracts, groups, contractWords, (player, title, text) -> {
            if (com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(player.value()) != null) {
                controlCore.notifications().toast(player, title, text, ToastLevel.INFO, 10);
            }
        });
        contracts.onChange(contractNews::changed);
        // After the groups heard of it, so they know the player.
        controlCore
                .events()
                .subscribe(
                        PlayerJoined.class,
                        joined -> contractNews.joined(joined.player().id()));
        contractCommand(
                "hx-contract-peace",
                "Offers a player's main group a contract not to fight each other",
                java.util.List.of("player", "days"),
                java.util.List.of("deposit", "theirs", "group"),
                (player, args) -> withPlayer(
                        player,
                        args.get(0),
                        other -> contractCommands.peace(
                                player, other, args.get(0), args.get(1), args.get(2), args.get(3), args.get(4))));
        contractCommand(
                "hx-contract-delivery",
                "Asks a player's main group to bring items for a payment, each written ITEM:COUNT",
                java.util.List.of("player", "goods", "payment", "days"),
                java.util.List.of("deposit", "group"),
                (player, args) -> withPlayer(
                        player,
                        args.get(0),
                        other -> contractCommands.delivery(
                                player,
                                other,
                                args.get(0),
                                args.get(1),
                                args.get(2),
                                args.get(3),
                                args.get(4),
                                args.get(5))));
        contractCommand(
                "hx-contract-fighters",
                "Hires a player's main group to defeat members of another player's main group",
                java.util.List.of("player", "target", "count", "payment", "days"),
                java.util.List.of("deposit", "group"),
                (player, args) -> withPlayer(
                        player,
                        args.get(0),
                        other -> withPlayer(
                                player,
                                args.get(1),
                                target -> contractCommands.fighters(
                                        player,
                                        other,
                                        args.get(0),
                                        target,
                                        args.get(1),
                                        args.get(2),
                                        args.get(3),
                                        args.get(4),
                                        args.get(5),
                                        args.get(6)))));
        java.util.List<String> number = java.util.List.of("number");
        command(
                "hx-contracts",
                "Lists the contracts of your group, each with a number",
                null,
                java.util.List.of(),
                (player, args) -> contractCommands.list(player));
        command(
                "hx-contract-sign",
                "Shows a contract by its number in /hx-contracts; again within 30 seconds signs it",
                null,
                number,
                (player, args) -> contractCommands.sign(player, args.get(0)));
        command(
                "hx-contract-withdraw",
                "Takes back or turns down an offered contract by its number",
                null,
                number,
                (player, args) -> contractCommands.withdraw(player, args.get(0)));
        command(
                "hx-contract-cancel",
                "Asks to cancel a signed contract by its number, or agrees to it",
                null,
                number,
                (player, args) -> contractCommands.cancel(player, args.get(0)));
        command(
                "hx-contract-handin",
                "Hands in the stack in your hand for a contract, by its number",
                null,
                number,
                (player, args) -> contractCommands.handIn(player, args.get(0)));
        command(
                "hx-contract-collect",
                "Gives you the items that wait for your group and for you",
                null,
                java.util.List.of(),
                (player, args) -> contractCommands.collect(player));
        // A war can break a contract, so do not wait for the next tick.
        Runnable contractTick = guarded("contracts", contracts::tick);
        groups.onRelation(change -> contractTick.run());
        // So a group that ends right after a handover gives its items to the new lead.
        groups.onHandOver(contractTick);
        controlCore.scheduler().every(Duration.ofSeconds(5), contractTick);
        ItemMover itemMoves = new HytaleItemMoves(getEntityStoreRegistry(), errors);
        ItemTransfers transfers = new ItemTransfers(
                contracts,
                itemMoves,
                // Each write of the contracts waits for the disk, which no world may do.
                Thread::startVirtualThread,
                errors);
        contracts.movesWith(transfers);
        CreatureGearPowers gearPowers = new CreatureGearPowers(
                equipment,
                powers,
                errors,
                id -> contracts.givingGear(
                        id, creatureRecords.find(id).map(Individual::gear).orElse(List.of())),
                contractSettings::gear);
        summons.gearPowers(gearPowers);
        actors.onRecordBody(gearPowers::bodyAppeared, gearPowers::bodyLeft);
        contractSettings.onGearChanged(on -> gearPowers.settingChanged());
        GearMoves gearMoves = new GearMoves(
                contracts,
                transfers,
                itemMoves,
                creatureRecords,
                groups,
                Thread::startVirtualThread,
                errors,
                item -> equipment.givesSomethingToACreature(item.itemId()),
                summons::recordIsBeingChanged,
                gearPowers);
        summons.gearMoves(gearMoves);
        gearCommands = new GearCommands(
                nameCommands,
                gearMoves,
                creatureRecords,
                clock,
                (player, text) -> controlCore.notifications().message(player, text));
        ContractAdmin contractAdmin = new ContractAdmin(
                contracts,
                contractWords,
                Main::nameOrId,
                line -> getLogger().at(Level.WARNING).log(line),
                clock);
        contractAdmin.logUnfinished();
        command(
                "hx-contracts-all",
                "Lists every open contract between groups with a number",
                HelixCommands.ADMIN,
                java.util.List.of(),
                (admin, args) -> contractAdmin.contracts(admin));
        command(
                "hx-contract-end",
                "Cancels a contract by its number in /hx-contracts-all",
                HelixCommands.ADMIN,
                java.util.List.of("number"),
                (admin, args) -> contractAdmin.end(admin, args.get(0)));
        command(
                "hx-item-moves",
                "Lists the item moves of contracts that are not finished",
                HelixCommands.ADMIN,
                java.util.List.of(),
                (admin, args) -> contractAdmin.moves(admin));
        command(
                "hx-item-settle",
                "Settles an item move by its number in /hx-item-moves: moved or not-moved",
                HelixCommands.ADMIN,
                java.util.List.of("number", "answer"),
                (admin, args) -> contractAdmin.settle(admin, args.get(0), args.get(1)));
        controlCore.scheduler().every(Duration.ofSeconds(30), guarded("item moves", transfers::tick));
        controlCore
                .events()
                .subscribe(
                        PlayerEnteredWorld.class,
                        entered -> transfers.joined(entered.player().id()));
        controlCore
                .events()
                .subscribe(
                        PlayerLeft.class, left -> transfers.left(left.player().id()));
        CreatureDeeds deeds = new CreatureDeeds(contracts, duels);
        taken.blows(deeds::struck, striker);
        kills.byCreature((body, victim) -> deeds.killed(striker.apply(body, body.getStore()), victim));
        ticks.put("duels", duels::tick);
        controlCore
                .events()
                .subscribe(PlayerLeft.class, left -> duels.forget(left.player().id()));
        command(
                "hx-duel",
                "Challenges a player to a duel; nobody dies of one",
                null,
                java.util.List.of("player"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(other -> {
                            var sent = duels.challenge(player, other);
                            return sent.isSuccess()
                                    ? Refusals.said(
                                            player, Text.key("helixcore.command.challenge_sent", "Challenge sent."))
                                    : Refusals.said(player, sent.error());
                        })
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        command(
                "hx-duel-accept",
                "Accepts the duel you were challenged to",
                null,
                java.util.List.of(),
                (player, args) -> {
                    var begun = duels.accept(player);
                    return begun.isSuccess()
                            ? Refusals.said(player, Text.key("helixcore.command.duel_begins", "The duel begins."))
                            : Refusals.said(player, begun.error());
                });
        command(
                "hx-duel-yield",
                "Gives up the duel you are in",
                null,
                java.util.List.of(),
                (player, args) -> duels.giveUp(player)
                        ? Refusals.said(player, Text.key("helixcore.command.you_yield", "You yield."))
                        : Refusals.said(player, Text.key("helixcore.command.no_duel", "You are not in a duel.")));
        HytaleTravel places = new HytaleTravel(errors);
        powers.register("helixcore", Entries.BUILT_IN, new Trait(HomeService.NEEDS_INVITATION, Trait.Stacking.MAX, 0));
        HytaleHomes rooms = new HytaleHomes(
                creatureMemory,
                errors,
                (player, line) ->
                        notices.post(player, Refusals.said(player, Text.key("helixcore.command.home", "Home")), line));
        HomeService homes = new HomeService(
                tables,
                new JsonHomeStore(
                        saved(saves, "homes.json", SavedJson.FORMAT),
                        getDataDirectory().resolve("homes.json"),
                        errors),
                stays.places(places),
                rooms.rooms(),
                powers,
                (player, signal) -> progress.signal(player, signal, 1),
                (player, title, body) -> notices.post(player, title, body),
                flags::has,
                clock);
        homes.townsfolk(summons::townsperson);
        homes.townsfolkRecords(summons::townspersonRecord);
        homes.townspeopleLeft(summons::unhoused);
        RivalSettings rivalsOn = new RivalSettings(controlCore.settings());
        RivalService rivals = new RivalService(
                tables,
                new JsonRivalStore(
                        saved(saves, "rivals.json", SavedJson.FORMAT),
                        getDataDirectory().resolve("rivals.json"),
                        errors),
                new JsonStateStore<>(data, "rivals", RivalChoice.class, RivalChoice.EMPTY),
                new RivalFacts() {
                    @Override
                    public int level(PlayerId player) {
                        return levels.of(player).level();
                    }

                    @Override
                    public boolean dueling(PlayerId player) {
                        return duels.opponent(player).isPresent();
                    }

                    @Override
                    public boolean online(PlayerId player) {
                        return isOnline.test(player);
                    }

                    @Override
                    public boolean fighting(PlayerId player) {
                        return controlCore.sessions().inCombat(player);
                    }

                    @Override
                    public boolean member(UUID creature) {
                        return summons.isMember(creature);
                    }

                    @Override
                    public boolean nearHome(PlayerId player) {
                        return places.where(player)
                                .filter(spot -> homes.of(player).stream().anyMatch(home -> home.near(spot, 32)))
                                .isPresent();
                    }
                },
                // Later, because a blow is heard while the world's systems run.
                // Asked on the player's world thread.
                RivalService.paidBy(
                        encounters,
                        (player, line) -> notices.post(
                                player,
                                HytalePlayers.words(player, Text.key("helixcore.rival.title", "Rival")),
                                HytalePlayers.words(player, line))),
                rivalsOn,
                (player, line) -> notices.post(
                        player,
                        HytalePlayers.words(player, Text.key("helixcore.rival.title", "Rival")),
                        HytalePlayers.words(player, line)),
                errors,
                new java.util.Random(),
                clock);
        HytaleRivals rivalWorld = new HytaleRivals(
                getEntityStoreRegistry(),
                rivals,
                creatures::level,
                actors::ref,
                encounterWorld::casts,
                creatureOwner,
                summonWorld,
                controlCore.claims(),
                hunters,
                hunterRewards,
                frozen::holds,
                errors);
        rivals.world(rivalWorld);
        rivals.writeOn(groupSaves, java.time.Duration.ofSeconds(5), news);
        rivalsAtStop = rivals;
        rivals.follow(memories);
        HytaleAdopted adopted = new HytaleAdopted(
                summonWorld,
                creatureMemory,
                summons,
                encounters::isRunning,
                errors,
                actors,
                line -> getLogger().at(Level.INFO).log("%s", line));
        ticks.put("riders", adopted::riders);
        var people = new net.ofatech.helixcore.infrastructure.platforms.hytale.HytalePeople(
                getEntityStoreRegistry(),
                summonWorld,
                member -> raceBody.apply(member),
                member -> raceHealth.applyAsDouble(member),
                line -> getLogger().at(Level.INFO).log("%s", line),
                errors);
        getEntityStoreRegistry().registerSystem(people);
        getEntityStoreRegistry().registerSystem(people.waker());
        summons.players(
                body -> com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(body) != null);
        summons.wild(
                adopted,
                body -> homes.isResident(body)
                        || rivals.isBody(body)
                        || hunters.visit(body).isPresent());
        summons.trust(creatureLimits::rideTrust, role -> creatures.memory(role).isPresent(), (body, rider) -> {
            PlayerId creature = PlayerId.of(body);
            return memories.knows(creature)
                    ? java.util.Optional.of(new net.ofatech.helixcore.application.summon.SummonService.Feeling(
                            memories.of(creature, rider).familiarity(),
                            memories.view(creature, rider)
                                    == net.ofatech.helixcore.domain.model.creature.CreatureMemory.View.HOSTILE))
                    : java.util.Optional.empty();
        });
        summons.offers(
                (player, giver) -> controlCore.messages().ignored(player).contains(giver),
                (to, giver, creature) -> notices.post(
                        to,
                        HytalePlayers.words(to, Text.key("helixcore.creature.title", "Creatures")),
                        nameCommands.offeredNotice(to, nameOrId(giver.value()), creature)));
        summons.revival(
                carried::count,
                (player, cost) -> carried.take(player, cost.itemId(), cost.count()),
                creatureLimits::reviveWait,
                creatureLimits::reviveCost);
        summons.groups(
                groups,
                creatureLimits::perGroup,
                (leader, by, creature) -> notices.post(
                        leader,
                        HytalePlayers.words(leader, Text.key("helixcore.creature.title", "Creatures")),
                        nameCommands.releasedNotice(leader, nameOrId(by.value()), creature)));
        getEntityStoreRegistry().registerSystem(adopted.bodies());
        getEntityStoreRegistry().registerSystem(adopted.deaths());
        RivalCommands rivalCommands = new RivalCommands(rivals, Main::nameOrId);
        rivalCommands.words(HytalePlayers::words);
        command(
                "hx-rivals",
                "Lists every rival with a number",
                RIVALS,
                java.util.List.of(),
                (admin, args) -> rivalCommands.list(admin));
        command(
                "hx-rival-send",
                "Sends a rival to its player now, by its number in /hx-rivals",
                RIVALS,
                java.util.List.of("number"),
                (admin, args) -> rivalCommands.send(admin, args.get(0)));
        command(
                "hx-rival-end",
                "Ends a rival for good, by its number in /hx-rivals",
                RIVALS,
                java.util.List.of("number"),
                (admin, args) -> rivalCommands.end(admin, args.get(0)));
        command(
                "hx-rivals-forget",
                "Ends every rival of a player, by name if online or by player id",
                RIVALS,
                java.util.List.of("player"),
                (admin, args) -> {
                    PlayerId forgotten = byNameOrId(args.get(0));
                    return forgotten == null ? nobody(admin, args.get(0)) : rivalCommands.forget(admin, forgotten);
                });
        rivals.announce(news);
        rivalWorld.systems().forEach(getEntityStoreRegistry()::registerSystem);
        getEventRegistry().register(com.hypixel.hytale.server.npc.AllNPCsLoadedEvent.class, loaded -> {
            encounterWorld.readCast();
            rivals.warnAbout(rivalWorld::risky);
        });
        creatures.ownLevels(creature -> {
            var hunting = hunters.visit(creature.value());
            if (hunting.isPresent()) {
                return java.util.OptionalInt.of(hunting.get().level());
            }
            var kept = summons.level(creature.value());
            return kept.isPresent() ? kept : rivals.level(creature.value());
        });
        nameCommands.players(owner -> {
            String online = nameOf(owner);
            // ControlCore remembers the name an offline player last used.
            return controlCore.players().list(PlayersApi.Filter.OFFLINE, owner.toString()).stream()
                    .findFirst()
                    .map(PlayersApi.Player::name)
                    .orElse(online);
        });
        nameCommands.present(
                player -> com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(player.value()) != null);
        actionWorld.healed((healer, healed) -> {
            encounters.healed(PlayerId.of(healer), PlayerId.of(healed));
            rivals.healed(PlayerId.of(healer), PlayerId.of(healed));
        });
        ticks.put("rivals", () -> rivals.tick(onWorld));
        java.util.concurrent.atomic.AtomicLong lastHunterRoll =
                new java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE);
        ticks.put("hunters", () -> {
            var now = clock.instant();
            long minute = Math.floorDiv(now.getEpochSecond(), 60);
            boolean roll = lastHunterRoll.getAndSet(minute) != minute;
            for (var online :
                    com.hypixel.hytale.server.core.universe.Universe.get().getPlayers()) {
                PlayerId player = PlayerId.of(online.getUuid());
                if (roll || hunters.watching(player)) {
                    onWorld.accept(
                            player,
                            () -> rivalWorld.hunt(
                                    player,
                                    areas,
                                    who -> levels.of(who).level(),
                                    creatures::known,
                                    roll,
                                    clock.instant()));
                }
            }
        });
        controlCore.events().subscribe(PlayerLeft.class, left -> {
            rivals.left(left.player().id());
            rivalWorld.hunterLeft(left.player().id());
        });
        controlCore.events().subscribe(PlayerEnteredWorld.class, entered -> {
            rivals.left(entered.player().id());
            rivalWorld.hunterLeft(entered.player().id());
        });
        facts.homes(player -> homes.standing(player).name().toLowerCase(java.util.Locale.ROOT));
        HytaleHomes.Listener homeBlocks = new HytaleHomes.Listener() {
            // What each player was last told about each bed, so that sleeping in it says nothing new.
            private final java.util.Map<String, String> told = new java.util.concurrent.ConcurrentHashMap<>();

            @Override
            public String settled(PlayerId player, String world, int x, int y, int z) {
                var made = homes.settle(player, world, x, y, z);
                String line = made.isSuccess()
                        ? Refusals.said(
                                player,
                                Text.key(
                                                "helixcore.command.home_made",
                                                "This house is your home: {rooms} room(s), {beds} bed(s), {blocks} blocks of space.")
                                        .with(
                                                "rooms",
                                                made.value().rooms(),
                                                "beds",
                                                made.value().beds(),
                                                "blocks",
                                                made.value().cells().size()))
                        : Refusals.said(player, made.error());
                String before = told.put(player.value() + "|" + world + "|" + x + "|" + y + "|" + z, line);
                return line.equals(before) ? "" : line;
            }

            @Override
            public java.util.Optional<String> breaking(
                    PlayerId player,
                    String world,
                    int x,
                    int y,
                    int z,
                    java.util.function.BooleanSupplier cancelled,
                    java.util.concurrent.Executor after) {
                return homes.breaking(player, world, x, y, z, cancelled, after);
            }
        };
        getEntityStoreRegistry().registerSystem(rooms.placed(id -> homes.rules().isBed(id), homeBlocks));
        getEntityStoreRegistry().registerSystem(rooms.used(id -> homes.rules().isBed(id), homeBlocks));
        getEntityStoreRegistry().registerSystem(rooms.broken(id -> homes.rules().isBed(id), homeBlocks));
        getEntityStoreRegistry().registerSystem(rooms.deaths(homes::died));
        tribeCamps(controlCore, homes, summons, clock, errors, places, notices, genetics, powers);
        // Each player's threshold is watched on their own world thread, where asking where they stand is free.
        ticks.put(
                "aging",
                () -> com.hypixel.hytale.server.core.universe.Universe.get()
                        .getPlayers()
                        .forEach(online -> {
                            PlayerId player = PlayerId.of(online.getUuid());
                            onWorld.accept(player, () -> aging.tick(player));
                        }));
        ticks.put(
                "homes",
                () -> com.hypixel.hytale.server.core.universe.Universe.get()
                        .getPlayers()
                        .forEach(online -> {
                            PlayerId player = PlayerId.of(online.getUuid());
                            onWorld.accept(player, () -> homes.watch(player));
                        }));
        controlCore
                .events()
                .subscribe(PlayerLeft.class, left -> homes.forget(left.player().id()));
        command(
                "hx-home-invite",
                "Invites a player into your homes",
                null,
                java.util.List.of("player"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(guest -> {
                            if (!homes.invite(player, guest, true)) {
                                return Refusals.said(
                                        player, Text.key("helixcore.command.no_home", "You have no home."));
                            }
                            notices.post(
                                    guest,
                                    Refusals.said(guest, Text.key("helixcore.command.invitation_title", "Invitation")),
                                    Refusals.said(
                                            guest,
                                            Text.key("helixcore.command.invites_you_in", "{name} invites you in.")
                                                    .with("name", nameOf(player.value()))));
                            return Refusals.said(
                                    player,
                                    Text.key("helixcore.command.may_come_in", "{name} may come in.")
                                            .with("name", args.get(0)));
                        })
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        command(
                "hx-home-uninvite",
                "Takes back a player's invitation into your homes",
                null,
                java.util.List.of("player"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(guest -> homes.invite(player, guest, false)
                                ? Refusals.said(
                                        player,
                                        Text.key("helixcore.command.no_longer_invited", "{name} is no longer invited.")
                                                .with("name", args.get(0)))
                                : Refusals.said(player, Text.key("helixcore.command.no_home", "You have no home.")))
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        command(
                "hx-home",
                "Tells you about your homes and where you stand",
                null,
                java.util.List.of(),
                (player, args) -> {
                    String mine = homes.of(player).isEmpty()
                            ? (homes.rules().beds().isEmpty()
                                    ? Refusals.said(
                                            player,
                                            Text.key(
                                                    "helixcore.command.homes_off_here",
                                                    "Homes are off on this server."))
                                    : Refusals.said(
                                            player,
                                            Text.key(
                                                    "helixcore.command.make_a_home",
                                                    "You have no home. Place a bed in a closed room with a door and a light to make one.")))
                            : Refusals.said(
                                    player,
                                    Text.key("helixcore.command.home_list", "{count} home(s): {list}.")
                                            .with(
                                                    "count",
                                                    homes.of(player).size(),
                                                    "list",
                                                    homes.of(player).stream()
                                                            .map(home -> Refusals.said(
                                                                    player,
                                                                    Text.key(
                                                                                    "helixcore.command.home_line",
                                                                                    "at {x} {y} {z} with {rooms} room(s), {beds} bed(s) and {residents} townsperson(s)")
                                                                            .with(
                                                                                    "x",
                                                                                    home.x(),
                                                                                    "y",
                                                                                    home.y(),
                                                                                    "z",
                                                                                    home.z(),
                                                                                    "rooms",
                                                                                    home.rooms(),
                                                                                    "beds",
                                                                                    home.beds(),
                                                                                    "residents",
                                                                                    home.residents()
                                                                                            .size())))
                                                            .collect(java.util.stream.Collectors.joining("; "))));
                    return mine
                            + " "
                            + switch (homes.standing(player)) {
                                case OUTSIDE ->
                                    Refusals.said(
                                            player,
                                            Text.key("helixcore.command.here_outside", "Here you are: outside."));
                                case OWN ->
                                    Refusals.said(
                                            player,
                                            Text.key("helixcore.command.here_own", "Here you are: in your own home."));
                                case GUEST ->
                                    Refusals.said(
                                            player, Text.key("helixcore.command.here_guest", "Here you are: a guest."));
                                case UNINVITED ->
                                    Refusals.said(
                                            player,
                                            Text.key("helixcore.command.here_uninvited", "Here you are: uninvited."));
                            };
                });
        command(
                "hx-home-beds",
                "Sets which blocks make a home, by a word of their id: /hx-home-beds <word, or none>",
                HelixCommands.ADMIN,
                java.util.List.of("word"),
                (player, args) -> {
                    boolean off = args.get(0).equalsIgnoreCase("none");
                    homes.rules(homes.rules().withBeds(off ? java.util.List.of() : java.util.List.of(args.get(0))));
                    return off
                            ? Refusals.said(player, Text.key("helixcore.command.homes_off", "Homes are off."))
                            : Refusals.said(
                                    player,
                                    Text.key(
                                                    "helixcore.command.beds_set",
                                                    "A block with {word} in its id now makes the closed room around it a home.")
                                            .with("word", args.get(0)));
                });
        TravelService travel = new TravelService(
                tables,
                new JsonStateStore<>(data, "travel", Waypoint.State.class, Waypoint.State.EMPTY),
                stays.traveller(places),
                energies,
                (player, signal) -> progress.signal(player, signal, 1),
                (player, title, body) -> notices.post(player, title, body));
        travel.saveable(data::keeps);
        travel.log(line -> getLogger().at(Level.WARNING).log(line));
        // A warp of the game (a teleporter somebody set down) is a place of its maker: theirs, their group's and
        // their guests'. shortcut: the maker must be online for the others, since the game keeps only a name.
        travel.owned(places::warps, (owner, player) -> {
            var asking = com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(player.value());
            if (asking != null && owner.equalsIgnoreCase(asking.getUsername())
                    || owner.equalsIgnoreCase(player.value().toString())) {
                return true;
            }
            return HytalePlayers.byName(owner)
                    .map(maker -> groups.companions(player).contains(maker.value())
                            || homes.of(maker).stream()
                                    .anyMatch(home -> home.guests().contains(player.value())))
                    .orElse(false);
        });
        actions.onTravel((player, action) -> {
            if (action instanceof Action.Discover discover) {
                travel.discover(player, discover.waypointId());
            } else if (action instanceof Action.Travel journey) {
                var went = travel.travel(player, journey.waypointId());
                if (!went.isSuccess()
                        && (!net.ofatech.helixcore.application.power.FrozenStays.FROZEN.equals(went.error())
                                || stays.newsTo(player))) {
                    controlCore
                            .notifications()
                            .toast(player, "Travel", Refusals.said(player, went.error()), ToastLevel.WARNING, 3);
                }
            }
        });
        command("hx-travel", "Travels to a place you have found", null, java.util.List.of("place"), (player, args) -> {
            var went = travel.travel(player, args.get(0));
            return went.isSuccess()
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.command.on_your_way", "On your way to {name}.")
                                    .with("name", went.value().name()))
                    : Refusals.said(player, went.error());
        });
        command("hx-places", "Lists the places you can travel to", null, java.util.List.of(), (player, args) -> {
            String found = travel.registered().stream()
                    .filter(place -> travel.found(player, place))
                    .map(place -> place.name() + " (" + place.id() + ")")
                    .collect(java.util.stream.Collectors.joining(", "));
            return found.isEmpty()
                    ? Refusals.said(
                            player, Text.key("helixcore.command.nowhere", "You have found nowhere to travel to."))
                    : found;
        });
        command(
                "hx-discover",
                "Marks a place as found by you",
                HelixCommands.ADMIN,
                java.util.List.of("place"),
                (player, args) -> travel.discover(player, args.get(0))
                        ? Refusals.said(player, Text.key("helixcore.command.found", "Found."))
                        : Refusals.said(
                                player, Text.key("helixcore.command.no_such_place", "No such place, or you know it.")));
        HytaleTravel whereabouts = new HytaleTravel(errors);
        java.util.concurrent.atomic.AtomicReference<BondService> bondsLater =
                new java.util.concurrent.atomic.AtomicReference<>();
        BondService bonds = new BondService(
                tables,
                new JsonBondStore(
                        saved(saves, "bonds.json", SavedJson.FORMAT),
                        getDataDirectory().resolve("bonds.json"),
                        errors),
                powers,
                // Near: both in the game, in one world, and within the radius the kind of bond asks; asking
                // about oneself asks only whether one is in the game.
                (player, other) -> {
                    var here = whereabouts.where(player);
                    var there = whereabouts.where(other);
                    if (here.isEmpty() || there.isEmpty()) {
                        return false;
                    }
                    if (player.equals(other)) {
                        return true;
                    }
                    double radius = bondsLater.get() == null
                            ? 0
                            : bondsLater.get().of(player).stream()
                                    .filter(bond -> bond.of(other.value()))
                                    .mapToDouble(bond -> bondsLater.get().kinds().stream()
                                            .filter(kind -> kind.id().equals(bond.kind()))
                                            .mapToDouble(net.ofatech.helixcore.domain.model.group.Bond.Kind::radius)
                                            .findFirst()
                                            .orElse(0))
                                    .max()
                                    .orElse(0);
                    if (radius <= 0) {
                        return true;
                    }
                    var a = here.get();
                    var b = there.get();
                    return a.world().equals(b.world())
                            && Math.sqrt(Math.pow(a.x() - b.x(), 2)
                                            + Math.pow(a.y() - b.y(), 2)
                                            + Math.pow(a.z() - b.z(), 2))
                                    <= radius;
                },
                (player, signal) -> progress.signal(player, signal, 1),
                (player, title, body) -> notices.post(player, title, body),
                clock);
        bondsLater.set(bonds);
        bonds.distance((player, other) -> {
            var here = whereabouts.where(player);
            var there = whereabouts.where(other);
            if (here.isEmpty() || there.isEmpty()) {
                return Double.NaN;
            }
            var a = here.get();
            var b = there.get();
            return !a.world().equals(b.world())
                    ? Double.POSITIVE_INFINITY
                    : Math.sqrt(Math.pow(a.x() - b.x(), 2) + Math.pow(a.y() - b.y(), 2) + Math.pow(a.z() - b.z(), 2));
        });
        bonds.writeOn(groupSaves, java.time.Duration.ofSeconds(5));
        bondsAtStop = bonds;
        ticks.put(
                "bonds",
                () -> com.hypixel.hytale.server.core.universe.Universe.get()
                        .getPlayers()
                        .forEach(online -> bonds.tick(PlayerId.of(online.getUuid()))));
        controlCore
                .events()
                .subscribe(PlayerLeft.class, left -> bonds.forget(left.player().id()));
        command(
                "hx-bond",
                "Offers a player a bond: /hx-bond <player> <kind>",
                null,
                java.util.List.of("player", "kind"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(other -> {
                            var offered = bonds.offer(player, other, args.get(1));
                            return offered.isSuccess()
                                    ? Refusals.said(player, Text.key("helixcore.command.bond_offered", "Offered."))
                                    : Refusals.said(player, offered.error());
                        })
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        command("hx-bond-accept", "Accepts the bond you were offered", null, java.util.List.of(), (player, args) -> {
            var made = bonds.accept(player);
            return made.isSuccess()
                    ? Refusals.said(player, Text.key("helixcore.command.bond_made", "The bond is made."))
                    : Refusals.said(player, made.error());
        });
        command(
                "hx-bond-break",
                "Ends a bond: /hx-bond-break <player> <kind>",
                null,
                java.util.List.of("player", "kind"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(other -> bonds.end(player, other, args.get(1))
                                ? Refusals.said(
                                        player, Text.key("helixcore.command.bond_broken", "The bond is broken."))
                                : Refusals.said(
                                        player, Text.key("helixcore.command.no_bond", "You share no such bond.")))
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
        command("hx-bonds", "Lists your bonds and how old each is", null, java.util.List.of(), (player, args) -> {
            String mine = bonds.of(player).stream()
                    .map(bond -> Refusals.said(
                            player,
                            Text.key("helixcore.command.bond_line", "{kind} with {name}, {days} day(s)")
                                    .with(
                                            "kind",
                                            bond.kind(),
                                            "name",
                                            nameOf(bond.other(player.value())),
                                            "days",
                                            bond.ageDays(clock.instant().getEpochSecond()))))
                    .collect(java.util.stream.Collectors.joining("; "));
            return mine.isEmpty()
                    ? Refusals.said(player, Text.key("helixcore.command.no_bonds", "You have no bonds."))
                    : mine;
        });
        command(
                "hx-bond-age",
                "Makes a bond older or younger: /hx-bond-age <player> <kind> <days>",
                HelixCommands.ADMIN,
                java.util.List.of("player", "kind", "days"),
                (player, args) -> {
                    try {
                        return HytalePlayers.byName(args.get(0))
                                .map(other -> bonds.grow(player, other, args.get(1), Long.parseLong(args.get(2)))
                                        ? Refusals.said(player, Text.key("helixcore.command.done", "Done."))
                                        : Refusals.said(
                                                player,
                                                Text.key("helixcore.command.no_bond", "You share no such bond.")))
                                .orElseGet(() -> Refusals.said(
                                        player,
                                        Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                                .with("name", args.get(0))));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.contract_days", "The days must be a whole number."));
                    }
                });
        RiteService rites = new RiteService(
                tables,
                new HytaleItems(errors),
                facts,
                actions::run,
                (player, signal) -> progress.signal(player, signal, 1),
                clock);
        rites.log(line -> getLogger().at(Level.WARNING).log(line));
        actionWorld.rites((player, block, blocks) -> {
            String told = rites.use(PlayerId.of(player), block, blocks);
            if (!told.isEmpty()) {
                notices.post(
                        PlayerId.of(player),
                        Refusals.said(PlayerId.of(player), Text.key("helixcore.command.rite", "Rite")),
                        told);
            }
        });
        getEntityStoreRegistry()
                .registerSystem(
                        rooms.rites(rites::centre, (player, block) -> blocks -> rites.use(player, block, blocks)));
        DiscoveryService discoveries = new DiscoveryService(
                new JsonStateStore<>(data, "discovered", Discovery.State.class, Discovery.State.EMPTY),
                powers,
                abilities::owns,
                facts,
                (player, id) -> abilities
                        .find(id)
                        .map(found -> Refusals.said(player, found.nameText()))
                        .orElse(id),
                (player, signal) -> progress.signal(player, signal, 1),
                (player, title, body) -> notices.post(player, title, body),
                new java.util.Random());
        discoveriesLater.set(discoveries);
        progress.onSignal((player, signal, amount) -> discoveries.onSignal(player, signal));
        controlCore
                .events()
                .subscribe(
                        PlayerJoined.class,
                        joined -> discoveries.load(joined.player().id()));
        var spells = new net.ofatech.helixcore.application.ability.CustomSpellService(
                new JsonStateStore<>(
                        data,
                        "spell",
                        net.ofatech.helixcore.domain.model.ability.CustomSpell.State.class,
                        net.ofatech.helixcore.domain.model.ability.CustomSpell.State.EMPTY),
                powers,
                energies,
                actions,
                clock);
        spellsLater.set(spells);
        abilities.register(
                "helixcore",
                Entries.BUILT_IN,
                new net.ofatech.helixcore.domain.model.ability.Ability(
                        net.ofatech.helixcore.domain.model.ability.CustomSpell.ABILITY,
                        net.ofatech.helixcore.domain.model.ability.Activation.PRESS) {
                    @Override
                    public String displayName() {
                        return "My Spell";
                    }

                    @Override
                    public String description() {
                        return "The spell you composed with /hx-spell.";
                    }

                    @Override
                    public void onUse(PlayerId player, net.ofatech.helixcore.domain.model.ability.AbilityUse use) {
                        String refused = spells.cast(player);
                        if (!refused.isEmpty()) {
                            notices.post(
                                    player,
                                    Refusals.said(player, Text.key("helixcore.command.my_spell", "My Spell")),
                                    refused);
                        }
                    }
                });
        controlCore
                .events()
                .subscribe(
                        PlayerJoined.class,
                        joined -> spells.load(joined.player().id()));
        controlCore
                .events()
                .subscribe(PlayerLeft.class, left -> spells.forget(left.player().id()));
        command(
                "hx-spell",
                "Composes your own spell: /hx-spell <element> <shape> <strength>",
                null,
                java.util.List.of("element", "shape", "strength"),
                (player, args) -> {
                    try {
                        return spells.compose(player, args.get(0), args.get(1), Integer.parseInt(args.get(2)));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.strength_number", "The strength is a whole number."));
                    }
                });
        command(
                "hx-spell-parts",
                "Lists the spell parts you have learnt",
                null,
                java.util.List.of(),
                (player, args) -> {
                    var known = spells.known(player);
                    return known.isEmpty()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.no_spell_parts", "You have learnt no spell parts."))
                            : String.join(", ", known);
                });
        abilities.beforeUse(
                (player, ability) -> ability.id().equals(net.ofatech.helixcore.domain.model.ability.CustomSpell.ABILITY)
                        ? java.util.Optional.of(spells.refusal(player)).filter(reason -> !reason.isEmpty())
                        : java.util.Optional.empty());
        HytaleDrill drillPage = new HytaleDrill(lookOf, errors);
        TrainingService training = new TrainingService(tables, energies, powers, progress::signal);
        training.onOpen(drillPage::open);
        controlCore
                .events()
                .subscribe(
                        PlayerLeft.class, left -> drillPage.forget(left.player().id()));
        actions.onTraining(training::open);
        // Ten times a second, so the marker of a timing drill moves cell by cell; idle while no drill is open.
        fast.scheduleAtFixedRate(
                guarded("drills", drillPage::tick), 100, 100, java.util.concurrent.TimeUnit.MILLISECONDS);
        command(
                "hx-train",
                "Opens a training drill",
                null,
                java.util.List.of("drill"),
                (player, args) -> training.open(player, args.get(0))
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.command.opening", "Opening {name}")
                                        .with("name", args.get(0)))
                        : Refusals.said(
                                player,
                                Text.key("helixcore.command.no_drill", "There is no drill {name}.")
                                        .with("name", args.get(0))));
        net.ofatech.helixcore.application.tracking.Tracker tracker =
                new net.ofatech.helixcore.application.tracking.Tracker(
                        new net.ofatech.helixcore.application.tracking.Goals(
                                progress,
                                contractWords,
                                groups::selectedId,
                                (player, groupId) -> groups.all(player).stream()
                                        .anyMatch(one -> one.id().equals(groupId))),
                        new net.ofatech.helixcore.application.tracking.ControlCoreGoalBox(
                                controlCore.hub().tracking()),
                        new JsonStateStore<>(
                                data,
                                "tracked",
                                net.ofatech.helixcore.application.tracking.TrackedGoal.class,
                                net.ofatech.helixcore.application.tracking.TrackedGoal.NONE),
                        errors);
        fast.scheduleAtFixedRate(
                guarded(
                        "tracking",
                        () -> tracker.tick(com.hypixel.hytale.server.core.universe.Universe.get().getPlayers().stream()
                                .map(one -> PlayerId.of(one.getUuid()))
                                .toList())),
                1,
                1,
                java.util.concurrent.TimeUnit.SECONDS);
        fast.scheduleAtFixedRate(
                guarded("bestiary guide", bestiaryGuide::refresh), 1, 1, java.util.concurrent.TimeUnit.SECONDS);
        command(
                "hx-track",
                "Keeps a quest or a contract of yours on the screen",
                null,
                java.util.List.of("goal"),
                (player, args) -> tracker.command(player, args.get(0)));
        AtomicReference<HytaleTree> treeLater = new AtomicReference<>();
        namedSummonCommands(nameCommands, groups);
        net.ofatech.helixcore.application.hud.CommandScreen.Choices picks =
                (player, command, argument) -> switch (argument) {
                    case "player", "to", "mother", "father" -> HytalePlayers.online();
                    case "ability" ->
                        net.ofatech.helixcore.application.runtime.HelixCommands.abilityPicks(
                                abilities, player, command);
                    case "summon" ->
                        summons.registered().stream().map(one -> one.id()).toList();
                    case "tree" ->
                        progress.trees().stream().map(one -> one.id()).toList();
                    case "goal" -> tracker.names(player);
                    case "quest" ->
                        progress.registeredQuests().stream()
                                .map(one -> one.id())
                                .toList();
                    case "race" ->
                        genetics.races().stream().map(one -> one.id()).toList();
                    case "entry" ->
                        java.util.stream.Stream.concat(
                                        java.util.stream.Stream.of("all"), bestiary.entries().keySet().stream())
                                .toList();
                    case "state" -> java.util.List.of("seen", "defeated");
                    case "energy" ->
                        energies.registered().stream().map(one -> one.id()).toList();
                    case "standing" ->
                        standings.registered().stream().map(one -> one.id()).toList();
                    case "attribute" ->
                        levels.attributes().stream().map(one -> one.id()).toList();
                    case "form" ->
                        forms.registered().stream().map(one -> one.id()).toList();
                    case "encounter" -> encounters.installed();
                    case "offer" ->
                        command.equals("hx-offer-give")
                                ? offers.registered().stream()
                                        .map(one -> one.id())
                                        .toList()
                                : shop.offers().stream().map(one -> one.id()).toList();
                    case "drill" ->
                        training.drills().stream().map(one -> one.id()).toList();
                    case "place" ->
                        travel.registered().stream().map(one -> one.id()).toList();
                    case "weapon" ->
                        weapons.registered().stream().map(one -> one.id()).toList();
                    case "power" ->
                        uniques.registered().stream().map(one -> one.id()).toList();
                    case "kind" -> bonds.kinds().stream().map(one -> one.id()).toList();
                    case "option-group" ->
                        choices.registered().stream()
                                .map(one -> one.group())
                                .distinct()
                                .toList();
                    case "group" -> groups.all(player).stream().map(Group::name).toList();
                    case "faction" ->
                        groups.factions().all().stream().map(Faction::name).toList();
                    case "look" -> java.util.List.of("grimoire", "bloodmoon", "azure");
                    default -> java.util.List.of();
                };
        java.util.function.Supplier<HubSession.Tab> infoTab = () -> HubTabs.info(
                HytalePlayers::online, who -> movement.lookedAt(who, 16).map(other -> nameOf(other.value())), infoCard);
        // A hub page is asked again on every click, so each player keeps the tab that remembers their pick.
        PlayerTabs infoTabs = new PlayerTabs(infoTab);
        PlayerTabs spellTabs = new PlayerTabs(() -> HubTabs.spell(spells));
        java.util.function.BiFunction<PlayerId, String, String> abilityName = (viewer, id) -> abilities
                .find(id)
                .map(found -> Refusals.said(viewer, found.nameText()))
                .orElse(id);
        java.util.function.BiConsumer<String, PlayerId> openPage = (page, player) -> {
            if (page.equals("wheel")) {
                wheel.open(player);
            } else if (page.startsWith("drill|")) {
                training.open(player, page.substring(6));
            } else if (page.startsWith("tree|")) {
                treeLater.get().open(player, page.substring(5));
            } else if (page.equals("races")) {
                if (genetics.of(player).unpicked()) {
                    picker.open(player, genetics.races());
                }
            } else {
                accessories.open(player);
            }
        };
        HubSession.Tab character = HubTabs.character(
                levels,
                choices,
                genetics,
                energies,
                standings,
                afflictions,
                needs,
                aging,
                viewer -> net.ofatech.helixcore.application.genetics.LineageText.of(
                        viewer, viewer, genetics, playerNames, 8));
        java.util.function.Predicate<PlayerId> mayEnd =
                admin -> controlCore.permissions().has(admin, RIVALS);
        HubPages.all(
                        infoTabs::of,
                        character,
                        HubTabs.skills(progress, abilityName),
                        HubTabs.abilities(abilities),
                        HubTabs.traits(powers),
                        HubTabs.races(genetics, genetics::races),
                        HubTabs.quests(progress, tracker),
                        HubTabs.shop(shop, energies),
                        HubTabs.constructs(designs),
                        HubTabs.weapons(weapons, progress),
                        HubTabs.training(training),
                        HubTabs.travel(travel),
                        HubTabs.bonds(bonds, Main::nameOf),
                        spellTabs::of,
                        HubTabs.forms(forms, abilities, clock),
                        HubTabs.rivals(rivals),
                        player -> rivalsOn.getAsBoolean(),
                        HubTabs.rivalAdmin(rivals, rivalCommands, mayEnd),
                        mayEnd,
                        openPage,
                        data::keeps)
                .forEach(page -> hubPages.add(controlCore.hub().pages().register("helixcore", 0, page)));
        HytaleHub hub = new HytaleHub(
                player -> {
                    java.util.function.Predicate<PlayerId> mayRun =
                            admin -> controlCore.permissions().has(admin, ENCOUNTERS);
                    java.util.List<HubSession.Tab> tabs = new java.util.ArrayList<>(java.util.List.of(
                            character,
                            HubTabs.skills(progress, abilityName),
                            HubTabs.abilities(abilities),
                            HubTabs.traits(powers),
                            HubTabs.races(genetics, genetics::races),
                            HubTabs.quests(progress, tracker),
                            HubTabs.shop(shop, energies),
                            HubTabs.groupCreatures(
                                    HubTabs.trackedContracts(
                                            HubTabs.group(
                                                    groups,
                                                    contracts,
                                                    contractWords,
                                                    contractCommands,
                                                    factions,
                                                    Main::nameOf),
                                            tracker),
                                    summons,
                                    nameCommands,
                                    gearCommands,
                                    groups),
                            HubTabs.giving(
                                    HubTabs.summons(summons, nameCommands, gearCommands),
                                    summons,
                                    nameCommands,
                                    groups,
                                    Main::nameOf,
                                    Main::byNameOrId),
                            HubTabs.constructs(designs),
                            HubTabs.weapons(weapons, progress),
                            HubTabs.training(training),
                            HubTabs.travel(travel),
                            HubTabs.bonds(bonds, Main::nameOf),
                            HubTabs.spell(spells),
                            infoTab.get(),
                            net.ofatech.helixcore.application.hud.CommandScreen.tab(
                                    () -> screened,
                                    (who, right) -> controlCore.permissions().has(who, right),
                                    picks)));
                    if (mayRun.test(player)) {
                        tabs.add(HubTabs.encounters(encounters, encounterCommands, mayRun));
                    }
                    if (rivalsOn.getAsBoolean()) {
                        tabs.add(HubTabs.rivals(rivals));
                    }
                    if (mayEnd.test(player)) {
                        tabs.add(HubTabs.rivalAdmin(rivals, rivalCommands, mayEnd));
                    }
                    java.util.function.Predicate<PlayerId> isAdmin =
                            admin -> controlCore.permissions().has(admin, HelixCommands.ADMIN);
                    if (isAdmin.test(player)) {
                        tabs.add(HubTabs.camps(
                                HubTabs.namedAdmin(
                                        HubTabs.groupAdmin(
                                                groups,
                                                diplomacy,
                                                contracts,
                                                contractAdmin,
                                                summons,
                                                factions,
                                                Main::nameOrId,
                                                isAdmin),
                                        nameCommands,
                                        summons,
                                        Main::nameOrId,
                                        Main::byNameOrId,
                                        isAdmin),
                                campScreen,
                                isAdmin));
                    }
                    return new HubSession(player, tabs).keeping(data::keeps);
                },
                lookOf,
                openPage,
                errors,
                hubWork);
        controlCore.events().subscribe(PlayerLeft.class, left -> {
            infoTabs.forget(left.player().id());
            spellTabs.forget(left.player().id());
        });
        treeLater.set(new HytaleTree(
                (player, treeId) -> progress.tree(treeId).map(tree -> new TreeSession(player, tree, progress)),
                lookOf,
                hub::open,
                errors));
        openTree.set(treeLater.get()::open);
        controlCore
                .keymaps()
                .register(KeyAction.of("helixcore", "hub")
                        .displayName("Character")
                        .describedAs("Opens your character: level, skills, quests, shop, group and summons;"
                                + " /hx-hub does the same.")
                        .defaultKeys(Key.ALT, GameAction.ABILITY_4)
                        .onPress(hub::open));
        irreversible.onlyWhen(
                "hx-construct-save",
                (player, args) -> designs.of(player).find(args.get(0)).isPresent());
        command(
                "hx-construct-save",
                "Saves the shape of what is built in front of you as a construct",
                null,
                java.util.List.of("name", "size"),
                (player, args) -> {
                    int size;
                    try {
                        size = Integer.parseInt(args.get(1));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key(
                                                "helixcore.command.size_number",
                                                "The size must be a whole number from 1 to {largest}.")
                                        .with("largest", Blueprint.LARGEST));
                    }
                    var saved = designs.save(player, args.get(0), size);
                    return saved.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key(
                                                    "helixcore.command.construct_saved",
                                                    "Saved {name}: {blocks} blocks. It is your chosen construct.")
                                            .with(
                                                    "name",
                                                    saved.value().name(),
                                                    "blocks",
                                                    saved.value().cells().size()))
                            : Refusals.said(player, saved.error());
                });
        command(
                "hx-construct-choose",
                "Chooses the construct your construct power builds",
                null,
                java.util.List.of("name"),
                (player, args) -> {
                    var chosen = designs.choose(player, args.get(0));
                    return chosen.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.construct_now", "Your construct is now {name}.")
                                            .with("name", chosen.value().name()))
                            : Refusals.said(player, chosen.error());
                });
        command(
                "hx-construct-delete",
                "Deletes one of your saved constructs",
                null,
                java.util.List.of("name"),
                (player, args) -> {
                    var deleted = designs.delete(player, args.get(0));
                    return deleted.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.deleted", "Deleted {name}.")
                                            .with("name", deleted.value().name()))
                            : Refusals.said(player, deleted.error());
                });
        // Commands for trying things out: each sets something that play would otherwise have to earn.
        String admin = HelixCommands.ADMIN;
        command(
                "hx-standing",
                "Moves one of your standings",
                admin,
                java.util.List.of("standing", "amount"),
                (player, args) -> {
                    try {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.is_now", "{name} is now {value}")
                                        .with("name", args.get(0), "value", (long)
                                                standings.add(player, args.get(0), Double.parseDouble(args.get(1)))));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player, Text.key("helixcore.command.amount_number", "The amount must be a number."));
                    }
                });
        command(
                "hx-energy",
                "Adds to one of your energies",
                admin,
                java.util.List.of("energy", "amount"),
                (player, args) -> {
                    try {
                        energies.add(player, args.get(0), Double.parseDouble(args.get(1)));
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.is_now", "{name} is now {value}")
                                        .with("name", args.get(0), "value", (long)
                                                energies.available(player, args.get(0))));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player, Text.key("helixcore.command.amount_number", "The amount must be a number."));
                    }
                });
        command(
                "hx-afflict",
                "Gives you an affliction",
                admin,
                java.util.List.of("affliction"),
                (player, args) -> afflictions.afflict(player, args.get(0))
                        ? Refusals.said(
                                player,
                                Text.key("helixcore.command.caught", "You caught {name}.")
                                        .with("name", args.get(0)))
                        : Refusals.said(
                                player,
                                Text.key(
                                        "helixcore.command.cannot_afflict",
                                        "No such affliction, or you already have it.")));
        command(
                "hx-cure",
                "Cures one of your afflictions",
                admin,
                java.util.List.of("affliction"),
                (player, args) -> afflictions.cure(player, args.get(0))
                        ? Refusals.said(player, Text.key("helixcore.command.cured", "Cured."))
                        : Refusals.said(
                                player,
                                Text.key("helixcore.command.do_not_have", "You do not have {name}.")
                                        .with("name", args.get(0))));
        command(
                "hx-weapon-xp",
                "Gives one of your weapons experience",
                admin,
                java.util.List.of("weapon", "amount"),
                (player, args) -> {
                    try {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.weapon_has", "{name} has {xp} experience.")
                                        .with(
                                                "name",
                                                args.get(0),
                                                "xp",
                                                weapons.grow(player, args.get(0), Long.parseLong(args.get(1)))));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.amount_whole", "The amount must be a whole number."));
                    }
                });
        command(
                "hx-reveal",
                "Shows you a hidden node of a skill tree",
                admin,
                java.util.List.of("tree", "node"),
                (player, args) -> {
                    progress.reveal(player, args.get(0), args.get(1));
                    return Refusals.said(
                            player, Text.key("helixcore.command.revealed", "Revealed, if there is such a node."));
                });
        command(
                "hx-respec",
                "Takes back the nodes of a skill tree and returns your points",
                admin,
                java.util.List.of("tree"),
                (player, args) -> Refusals.said(
                        player,
                        Text.key("helixcore.command.points_returned", "{points} skill point(s) returned.")
                                .with("points", progress.respec(player, args.get(0)))));
        command("hx-refresh", "Ends your cooldowns and daily limits", admin, java.util.List.of(), (player, args) -> {
            abilities.refresh(player);
            return Refusals.said(player, Text.key("helixcore.command.abilities_ready", "Your abilities are ready."));
        });
        slowCommand(
                "hx-theme",
                "Deprecated: sets the server's default look: grimoire, bloodmoon or azure",
                admin,
                java.util.List.of("look"),
                (player, args) -> {
                    var set = hudLooks.serverDefault(player, args.get(0));
                    if (set.isEmpty()) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.looks", "The looks are grimoire, bloodmoon and azure."));
                    }
                    if (set.get().isFailure()) {
                        return Refusals.said(player, set.get().error());
                    }
                    return Refusals.said(
                            player,
                            Text.key(
                                            "helixcore.command.look_default",
                                            "The server's default look is now {look}. Players who chose their own keep it.")
                                    .with("look", args.get(0)));
                });
        command("hx-hub", "Opens your character page", null, java.util.List.of(), (player, args) -> {
            hub.open(player);
            return Refusals.said(player, Text.key("helixcore.command.opening_character", "Opening your character"));
        });
        register(new HxCommand(
                "hx-form",
                "Puts you in a form; 'none' ends it",
                HelixCommands.ADMIN,
                java.util.List.of("form"),
                (player, args) -> {
                    if (args.get(0).equals("none")) {
                        forms.leave(player);
                        return Refusals.said(player, Text.key("helixcore.command.yourself", "You are yourself again."));
                    }
                    var entered = forms.enter(player, args.get(0));
                    return entered.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.in_form", "You are now in the form {name}.")
                                            .with("name", entered.value().name()))
                            : Refusals.said(player, entered.error());
                }));
        new HelixCommands(abilities, powers, energies, genetics, progress, HytalePlayers::byName)
                .register((name, description, permission, arguments, handler) -> register(new HxCommand(
                        name, description, permission, arguments, irreversible.guard(name, handler)::apply)));

        AtomicReference<PacksApi> packsLater = new AtomicReference<>();
        var calendar = new net.ofatech.helixcore.application.world.CalendarService();
        HelixCoreApi api = new HelixCoreApi() {
            @Override
            public net.ofatech.helixcore.api.ConstructsApi constructs() {
                return designs;
            }

            @Override
            public net.ofatech.helixcore.api.TrackingApi tracking() {
                return tracker;
            }

            @Override
            public net.ofatech.helixcore.api.CalendarApi calendar() {
                return calendar;
            }

            @Override
            public FormsApi forms() {
                return forms;
            }

            @Override
            public ItemsApi items() {
                return equipment;
            }

            @Override
            public ActionsApi actions() {
                return actions;
            }

            @Override
            public CreaturesApi creatures() {
                return creatures;
            }

            @Override
            public net.ofatech.helixcore.api.MemoryApi memory() {
                return memories;
            }

            @Override
            public net.ofatech.helixcore.api.EncountersApi encounters() {
                return encounters;
            }

            @Override
            public net.ofatech.helixcore.api.RivalsApi rivals() {
                return rivals;
            }

            @Override
            public net.ofatech.helixcore.api.TribesApi tribes() {
                return tribes;
            }

            @Override
            public GroupsApi groups() {
                return groups;
            }

            @Override
            public FactionsApi factions() {
                return groups.factions();
            }

            @Override
            public ContractsApi contracts() {
                return contracts;
            }

            @Override
            public SummonsApi summons() {
                return summons;
            }

            @Override
            public net.ofatech.helixcore.api.SpellsApi spells() {
                return spellsLater.get();
            }

            @Override
            public net.ofatech.helixcore.api.IndividualsApi individuals() {
                return summons;
            }

            @Override
            public LevelsApi levels() {
                return levels;
            }

            @Override
            public AreasApi areas() {
                return areas;
            }

            @Override
            public ChoicesApi choices() {
                return choices;
            }

            @Override
            public net.ofatech.helixcore.api.OffersApi offers() {
                return offers;
            }

            @Override
            public StandingsApi standings() {
                return standings;
            }

            @Override
            public net.ofatech.helixcore.api.TrainingApi training() {
                return training;
            }

            @Override
            public net.ofatech.helixcore.api.UniquesApi uniques() {
                return uniques;
            }

            @Override
            public net.ofatech.helixcore.api.FlagsApi flags() {
                return flags;
            }

            @Override
            public net.ofatech.helixcore.api.DuelsApi duels() {
                return duels;
            }

            @Override
            public net.ofatech.helixcore.api.TravelApi travel() {
                return travel;
            }

            @Override
            public net.ofatech.helixcore.api.HomesApi homes() {
                return homes;
            }

            @Override
            public net.ofatech.helixcore.api.AgingApi aging() {
                return aging;
            }

            @Override
            public net.ofatech.helixcore.api.BondsApi bonds() {
                return bonds;
            }

            @Override
            public net.ofatech.helixcore.api.RitesApi rites() {
                return rites;
            }

            @Override
            public MetersApi meters() {
                return meters;
            }

            @Override
            public WeaponsApi weapons() {
                return weapons;
            }

            @Override
            public AfflictionsApi afflictions() {
                return afflictions;
            }

            @Override
            public NeedsApi needs() {
                return needs;
            }

            @Override
            public ShopApi shop() {
                return shop;
            }

            @Override
            public void theme(Theme next) {
                hudLooks.fallback(next);
            }

            @Override
            public PacksApi packs() {
                return packsLater.get();
            }

            @Override
            public AbilitiesApi abilities() {
                return abilities;
            }

            @Override
            public KindsApi kinds() {
                return kinds;
            }

            @Override
            public net.ofatech.helixcore.api.NpcsApi npcs() {
                return npcs;
            }

            @Override
            public net.ofatech.helixcore.api.BestiaryApi bestiary() {
                return bestiary;
            }

            @Override
            public SignalsApi signals() {
                return signals;
            }

            @Override
            public PowersApi powers() {
                return powers;
            }

            @Override
            public EnergiesApi energies() {
                return energies;
            }

            @Override
            public GeneticsApi genetics() {
                return genetics;
            }

            @Override
            public net.ofatech.helixcore.api.AppearanceApi appearance() {
                return genetics;
            }

            @Override
            public ProgressApi progress() {
                return progress;
            }

            @Override
            public MovementApi movement() {
                return stays.movement(movement);
            }
        };
        JsonPacks packs = new JsonPacks(api);
        packs.chooseOffers(offer -> offers.register("packs", 0, offer));
        packs.areas(areas::packArea);
        packs.scrolls(abilities::scroll);
        packs.raceResets(genetics::raceResetItem);
        packs.discoveries(discovery -> discoveriesLater.get().register(discovery));
        packs.calendars(calendar::use);
        facts.seasons(world -> calendar.season(world, () -> {
            var there = com.hypixel.hytale.server.core.universe.Universe.get().getWorld(world);
            return there == null ? "" : skySeason.apply(there.getName());
        }));
        // A date of the calendar holds its flag while it lasts.
        ticks.put("calendar", () -> {
            if (!calendar.kept()) {
                return;
            }
            HytaleFacts.mainDay(calendar::today);
            if (flagsLater.get() != null) {
                calendar.flags().forEach((flag, on) -> flagsLater.get().set(flag, on));
            }
        });
        command("hx-date", "Tells the date by the server's calendar", null, java.util.List.of(), (player, args) -> {
            if (!calendar.kept()) {
                return Refusals.said(
                        player,
                        Text.key("helixcore.command.day_only", "Day {day}. This server keeps no calendar.")
                                .with("day", facts.day(player)));
            }
            return calendar.date(player.value())
                    .map(date -> Refusals.said(
                            player,
                            Text.key("helixcore.command.date", "Year {year}, day {day}, {season}.")
                                    .with("year", date.year(), "day", date.dayOfYear(), "season", date.season())))
                    .orElseGet(() -> Refusals.said(
                            player,
                            Text.key(
                                    "helixcore.command.no_date", "The date is not known yet. Try again in a moment.")));
        });
        packs.spellParts(part -> {
            if (part instanceof net.ofatech.helixcore.domain.model.ability.CustomSpell.Element element) {
                spellsLater.get().register(element);
            } else if (part instanceof net.ofatech.helixcore.domain.model.ability.CustomSpell.Shape shape) {
                spellsLater.get().register(shape);
            }
        });
        packsLater.set(packs);
        HelixCoreApi.Holder.publish(api);
        loadPacks(packs);
        checkQuests = progress::questProblems;
        checkKinds =
                () -> summons.kindProblems(net.ofatech.helixcore.infrastructure.platforms.hytale.HytaleCamps::hasRole);
        checkPacks = () -> {
            java.util.List<String> problems = new java.util.ArrayList<>(packs.started(kinds::problem));
            // MultiversalTale's table of dangers; empty without it, and then nothing can be said about an id.
            java.util.Set<String> dangers =
                    new java.util.HashSet<>(tables.table("multiversaltale:dangers", Text.of("Dangers"))
                            .all()
                            .keySet());
            if (!dangers.isEmpty()) {
                java.util.List.of("pressure", "air", "cold", "heat", "radiation")
                        .forEach(ours -> dangers.add("multiversaltale:" + ours));
                java.util.List.of("gamma", "cosmic").forEach(kind -> dangers.add("sciencecore:" + kind));
                problems.addAll(packs.unknownDangers(dangers));
            }
            return problems;
        };
    }

    /** Called once every mod has been set up, so the kinds of addons are known. */
    @Override
    protected void start() {
        checkPacks.get().forEach(problem -> getLogger().at(Level.WARNING).log("Data pack " + problem));
        // Here, once every mod has registered its quests.
        checkQuests.get().forEach(problem -> getLogger().at(Level.WARNING).log(problem));
        checkKinds.get().forEach(problem -> getLogger().at(Level.WARNING).log(problem));
    }

    private java.util.function.Supplier<java.util.List<String>> checkKinds = java.util.List::of;

    private java.util.function.Supplier<java.util.List<String>> checkPacks = java.util.List::of;

    private java.util.function.Supplier<java.util.List<String>> checkQuests = java.util.List::of;

    // MultiversalTale's season of a world, by name; for a server with no calendar of its own.
    private volatile net.ofatech.helixcore.application.tribe.NativePlaces worldPlaces =
            new net.ofatech.helixcore.application.tribe.NativePlaces() {
                @Override
                public java.util.List<String> of(String world) {
                    return java.util.List.of();
                }

                @Override
                public boolean knows(String name) {
                    return false;
                }
            };
    private volatile java.util.function.Function<String, String> skySeason = world -> "";

    @Override
    protected void shutdown() {
        if (campCard != null) {
            campCard.close();
        }
        if (raidCard != null) {
            raidCard.close();
        }
        if (tradeCard != null) {
            tradeCard.close();
        }
        if (looksFollowed != null) {
            looksFollowed.close();
        }
        hubPages.forEach(net.ofatech.controlcore.domain.event.Subscription::close);
        fast.shutdownNow();
        // Presses already being saved are finished while the saves still work.
        hubWork.shutdown();
        try {
            hubWork.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // Before the news stops, and while ControlCore's saves still work.
        if (rivalsAtStop != null && !rivalsAtStop.flush(java.time.Duration.ofSeconds(10))) {
            getLogger()
                    .at(Level.SEVERE)
                    .log("Could not save the rivals before the server stopped; their last changes are lost");
        }
        if (bestiaryAtStop != null && !bestiaryAtStop.flush()) {
            getLogger()
                    .at(Level.SEVERE)
                    .log("Could not save the bestiary before the server stopped; its last changes are lost");
        }
        if (bondsAtStop != null && !bondsAtStop.flush(java.time.Duration.ofSeconds(10))) {
            getLogger()
                    .at(Level.SEVERE)
                    .log("Could not save the bonds before the server stopped; their last changes are lost");
        }
        if (summonsAtStop != null && !summonsAtStop.flush(java.time.Duration.ofSeconds(10))) {
            getLogger()
                    .at(Level.SEVERE)
                    .log("Could not save the named creatures before the server stopped; their last changes are lost");
        }
        if (groupsAtStop != null && !groupsAtStop.flush(java.time.Duration.ofSeconds(10))) {
            getLogger()
                    .at(Level.SEVERE)
                    .log("Could not save the groups before the server stopped; their last changes are lost");
        }
        news.shutdownNow();
        stopUndo.run();
        listeners.shutdownNow();
        if (multiversalTale != null) {
            multiversalTale.close();
        }
        if (scienceCore != null) {
            scienceCore.close();
        }
        if (constructs != null) {
            constructs.clear();
        }
        HelixCoreApi.Holder.publish(null);
    }

    // Other mods' packs, then the .json files of our own packs folder, so the server's owner has the last word. A
    // wrong entry is logged and the rest still loads.
    private void loadPacks(JsonPacks packs) {
        java.nio.file.Path folder = getDataDirectory().resolve("packs");
        // The asset module, which we depend on, has registered every enabled mod's files by now.
        java.util.Map<String, java.nio.file.Path> mods = new java.util.HashMap<>();
        com.hypixel.hytale.server.core.asset.AssetModule.get()
                .getAssetPacks()
                .forEach(pack -> mods.put(pack.getName(), pack.getRoot()));
        packs.loadMods(mods).forEach(this::loadedPack);
        try {
            packs.loadFolder(folder).forEach(this::loadedPack);
        } catch (java.io.IOException e) {
            getLogger().at(Level.WARNING).withCause(e).log("Could not read the data packs in " + folder);
        }
    }

    private void loadedPack(String name, java.util.List<String> problems) {
        problems.forEach(problem -> getLogger().at(Level.WARNING).log("Data pack " + problem));
        getLogger().at(Level.INFO).log("Loaded data pack " + name + " with " + problems.size() + " problem(s)");
    }

    // The name of a player for a member list; one who is offline has no name the server can ask for.
    private static String nameOf(UUID player) {
        var online = com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(player);
        return online == null ? "Offline member" : online.getUsername();
    }

    // For admins, who can look an id up.
    private static String nameOrId(UUID player) {
        var online = com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(player);
        return online == null ? player.toString() : online.getUsername();
    }

    // What a signal is worth telling the player in a notice: a title and a body, or nothing.
    private static java.util.Optional<String[]> notice(
            String signal,
            PlayerId player,
            LevelService levels,
            ProgressService progress,
            ChoiceService choices,
            SummonService summons) {
        String id = signal.substring(signal.indexOf(':') + 1);
        if (signal.equals("level-up")) {
            return java.util.Optional.of(new String[] {
                Refusals.said(player, Text.key("helixcore.command.level_up", "Level up")),
                Refusals.said(
                        player,
                        Text.key("helixcore.command.you_are_level_now", "You are now level {level}.")
                                .with("level", levels.of(player).level()))
            });
        }
        if (signal.startsWith("quest:") || signal.startsWith("quest-failed:")) {
            String title = signal.startsWith("quest:")
                    ? Refusals.said(player, Text.key("helixcore.command.quest_complete", "Quest complete"))
                    : Refusals.said(player, Text.key("helixcore.command.quest_failed_title", "Quest failed"));
            return progress.registeredQuests().stream()
                    .filter(quest -> quest.id().equals(id))
                    .findFirst()
                    .map(quest -> new String[] {title, quest.name()});
        }
        if (signal.startsWith("unlock:")) {
            return choices.registered().stream()
                    .filter(choice -> choice.id().equals(id))
                    .findFirst()
                    .map(choice -> new String[] {
                        Refusals.said(player, Text.key("helixcore.command.unlocked_title", "Unlocked")), choice.name()
                    });
        }
        if (signal.startsWith("capture:")) {
            return summons.registered().stream()
                    .filter(summon -> summon.id().equals(id))
                    .findFirst()
                    .map(summon -> new String[] {
                        Refusals.said(player, Text.key("helixcore.command.captured_title", "Captured")), summon.name()
                    });
        }
        return java.util.Optional.empty();
    }

    // Level, attributes, classes and titles, and the shop, as chat commands.
    private java.util.function.Consumer<PlayerId> gameEnergyForget = player -> {};

    private void systemCommands(LevelService levels, ChoiceService choices, ShopService shop) {
        java.util.List<String> none = java.util.List.of();
        command("hx-level", "Shows your level, rank and attributes", null, none, (player, args) -> {
            Leveling.State state = levels.of(player);
            StringBuilder line = new StringBuilder(Refusals.said(
                    player,
                    Text.key("helixcore.command.level_line", "Level {level} ({xp}/{next} xp)")
                            .with(
                                    "level",
                                    state.level(),
                                    "xp",
                                    state.xp(),
                                    "next",
                                    levels.leveling().xpToNext(state.level()))));
            levels.rank(player)
                    .ifPresent(rank -> line.append(", ")
                            .append(Refusals.said(
                                    player,
                                    Text.key("helixcore.command.rank", "rank {name}")
                                            .with("name", rank.name()))));
            line.append(" | ")
                    .append(Refusals.said(
                            player,
                            Text.key("helixcore.command.attribute_points", "attribute points: {points}")
                                    .with("points", state.points())));
            levels.attributes()
                    .forEach(attribute -> line.append(" | ")
                            .append(attribute.name())
                            .append(' ')
                            .append(state.attributes().getOrDefault(attribute.id(), 0)));
            return line.toString();
        });
        command(
                "hx-attr",
                "Puts attribute points in an attribute",
                null,
                java.util.List.of("attribute", "points"),
                (player, args) -> {
                    int points;
                    try {
                        points = Integer.parseInt(args.get(1));
                    } catch (NumberFormatException e) {
                        return Refusals.said(
                                player,
                                Text.key("helixcore.command.points_number", "The points must be a whole number."));
                    }
                    var spent = levels.spend(player, args.get(0), points);
                    return spent.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key(
                                                    "helixcore.command.attribute_now",
                                                    "{name} is now {value}; {points} points left.")
                                            .with(
                                                    "name",
                                                    args.get(0),
                                                    "value",
                                                    spent.value().attributes().get(args.get(0)),
                                                    "points",
                                                    spent.value().points()))
                            : Refusals.said(player, spent.error());
                });
        register(new HxCommand(
                        "hx-attribute-max",
                        "Sets what an attribute gives at its maximum",
                        HelixCommands.ADMIN,
                        java.util.List.of("attribute"),
                        java.util.List.of("trait", "value"),
                        (player, args) -> {
                            var done = levels.maximumCommand(args.get(0), args.get(1), args.get(2));
                            return done.isSuccess()
                                    ? done.value().stream()
                                            .map(line -> Refusals.said(player, line))
                                            .collect(java.util.stream.Collectors.joining(" | "))
                                    : Refusals.said(player, done.error());
                        })
                .on(hubWork));
        command("hx-xp", "Gives you experience", HelixCommands.ADMIN, java.util.List.of("amount"), (player, args) -> {
            try {
                return Refusals.said(
                        player,
                        Text.key("helixcore.command.you_are_level", "You are level {level}.")
                                .with(
                                        "level",
                                        levels.addXp(player, Long.parseLong(args.get(0)))
                                                .level()));
            } catch (NumberFormatException e) {
                return Refusals.said(
                        player, Text.key("helixcore.command.amount_whole", "The amount must be a whole number."));
            }
        });
        command("hx-choices", "Shows the classes, titles and other options", null, none, (player, args) -> {
            Choice.State state = choices.of(player);
            java.util.List<String> lines = new java.util.ArrayList<>();
            for (Choice choice : choices.registered()) {
                String mark = choice.id().equals(state.active().get(choice.group()))
                        ? Refusals.said(player, Text.key("helixcore.command.chosen", "chosen"))
                        : choice.open() || state.unlocked().contains(choice.id())
                                ? Refusals.said(player, Text.key("helixcore.command.available", "available"))
                                : Refusals.said(player, Text.key("helixcore.command.locked", "locked"));
                lines.add(choice.group() + ": " + choice.name() + " (" + choice.id() + ", " + mark + ")");
            }
            return lines.isEmpty()
                    ? Refusals.said(
                            player, Text.key("helixcore.command.nothing_to_choose", "There is nothing to choose."))
                    : String.join(" | ", lines);
        });
        command(
                "hx-choose",
                "Makes an option your class, title or other choice",
                null,
                java.util.List.of("option"),
                (player, args) -> {
                    var chosen = choices.choose(player, args.get(0));
                    return chosen.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.you_are_now", "You are now {name}.")
                                            .with("name", chosen.value().name()))
                            : Refusals.said(player, chosen.error());
                });
        command(
                "hx-unlock",
                "Unlocks an option for you",
                HelixCommands.ADMIN,
                java.util.List.of("option"),
                (player, args) -> {
                    var unlocked = choices.unlock(player, args.get(0));
                    return unlocked.isSuccess()
                            ? Refusals.said(
                                    player,
                                    Text.key("helixcore.command.unlocked", "Unlocked {name}.")
                                            .with("name", unlocked.value().name()))
                            : Refusals.said(player, unlocked.error());
                });
        command("hx-shop", "Shows what the shop sells", null, none, (player, args) -> {
            java.util.List<String> lines = new java.util.ArrayList<>();
            shop.offers()
                    .forEach(offer -> lines.add(offer.name() + " (" + offer.id() + "): "
                            + (long) offer.price().amount() + " "
                            + offer.price().resource()));
            return lines.isEmpty()
                    ? Refusals.said(player, Text.key("helixcore.command.empty_shop", "The shop sells nothing."))
                    : String.join(" | ", lines);
        });
        command("hx-shop-buy", "Buys something from the shop", null, java.util.List.of("offer"), (player, args) -> {
            var bought = shop.buy(player, args.get(0));
            return bought.isSuccess()
                    ? Refusals.said(
                            player,
                            Text.key("helixcore.command.you_bought", "Bought {name}.")
                                    .with("name", bought.value().name()))
                    : Refusals.said(player, bought.error());
        });
    }

    private final java.util.List<net.ofatech.helixcore.application.hud.CommandScreen.Command> screened =
            new java.util.ArrayList<>();

    private void register(HxCommand command) {
        getCommandRegistry().registerCommand(command);
        screened.add(command.screen());
    }

    private void command(
            String name,
            String description,
            String permission,
            java.util.List<String> arguments,
            java.util.function.BiFunction<PlayerId, java.util.List<String>, String> handler) {
        register(new HxCommand(name, description, permission, arguments, irreversible.guard(name, handler)::apply));
    }

    private static String lineage(
            PlayerId reader,
            PlayerId whose,
            GeneticsService genetics,
            java.util.function.Supplier<java.util.Map<PlayerId, String>> names) {
        String line = net.ofatech.helixcore.application.genetics.LineageText.of(
                reader, whose, genetics, names, Integer.MAX_VALUE);
        return line.isEmpty()
                ? Refusals.said(reader, Text.key("helixcore.lineage.none", "No sire, and no one sired."))
                : line;
    }

    private static PlayerId byNameOrId(String player) {
        return net.ofatech.helixcore.application.PlayerArguments.byNameOrId(player, HytalePlayers::byName);
    }

    private static String nobody(PlayerId reader, String player) {
        return Refusals.said(
                reader,
                Text.key(
                                "helixcore.command.nobody_online",
                                "There is no player {name} online. For someone who is offline, give their player id.")
                        .with("name", player));
    }

    // A group command that names another online player.
    private void groupCommand(
            String name,
            String description,
            java.util.function.BiFunction<PlayerId, PlayerId, net.ofatech.controlcore.domain.result.Result<Group>>
                    action) {
        command(
                name,
                description,
                null,
                java.util.List.of("player"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(other -> {
                            var done = action.apply(player, other);
                            return done.isSuccess()
                                    ? Refusals.said(
                                            player,
                                            Text.key("helixcore.command.done_for", "Done: {name}.")
                                                    .with("name", done.value().name()))
                                    : Refusals.said(player, done.error());
                        })
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0)))));
    }

    // Names another online player, and can name one of their groups with --group.
    private void diplomacyCommand(String name, String description, Diplomacy action) {
        register(new HxCommand(
                name,
                description,
                null,
                java.util.List.of("player"),
                java.util.List.of("group"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(other -> action.run(player, other, args.get(0), args.get(1)))
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0))))));
    }

    // A summon that has a name is meant by that name, or by an id when two share it.
    private void namedSummonCommands(net.ofatech.helixcore.application.summon.NameCommands names, GroupService groups) {
        slowCommand(
                "hx-named",
                "Lists your named summons",
                null,
                java.util.List.of(),
                (player, args) -> names.list(player));
        slowCommand(
                "hx-summon-name",
                "Gives one of your unnamed summons of a kind a name",
                null,
                java.util.List.of("summon", "name"),
                (player, args) -> names.name(player, args.get(0), args.get(1)));
        slowCommand(
                "hx-named-call",
                "Calls a named summon to your side",
                null,
                java.util.List.of("name"),
                (player, args) -> names.call(player, args.get(0)));
        slowCommand(
                "hx-named-away",
                "Sends a named summon away",
                null,
                java.util.List.of("name"),
                (player, args) -> names.away(player, args.get(0)));
        slowCommand(
                "hx-named-order",
                "Tells a creature that is out to follow, stay, wander or protect; 'none' takes it back",
                null,
                java.util.List.of("name", "order"),
                (player, args) -> names.order(player, args.get(0), args.get(1)));
        slowCommand(
                "hx-named-rename",
                "Gives a named summon another name",
                null,
                java.util.List.of("name", "new-name"),
                (player, args) -> names.rename(player, args.get(0), args.get(1)));
        slowCommand(
                "hx-named-release",
                "Gives up a named summon's name and record; asks first",
                null,
                java.util.List.of("name"),
                (player, args) -> names.release(player, args.get(0)));
        slowCommand(
                "hx-named-give",
                "Offers an adopted creature to a player; asks first",
                null,
                java.util.List.of("name", "player"),
                (player, args) -> {
                    PlayerId to = byNameOrId(args.get(1));
                    return to == null
                            ? nobody(player, args.get(1))
                            : names.give(
                                    player,
                                    args.get(0),
                                    net.ofatech.helixcore.api.IndividualsApi.Recipient.player(to),
                                    nameOrId(to.value()));
                });
        slowCommand(
                "hx-named-revive",
                "Brings a dead creature back for its price; asks first",
                null,
                java.util.List.of("name"),
                (player, args) -> names.revive(player, args.get(0)));
        slowCommand(
                "hx-adopted-revive",
                "Brings any dead creature back at once and for nothing",
                HelixCommands.ADMIN,
                java.util.List.of("name"),
                (admin, args) -> names.adminRevive(admin, args.get(0)));
        slowCommand(
                "hx-named-give-group",
                "Offers an adopted creature to a group you are in; asks first",
                null,
                java.util.List.of("name", "group"),
                (player, args) -> names.giveGroup(player, args.get(0), args.get(1), groups.all(player)));
        slowCommand(
                "hx-named-accept",
                "Accepts the creature a player offers",
                null,
                java.util.List.of("player"),
                (player, args) -> {
                    PlayerId giver = byNameOrId(args.get(0));
                    return giver == null ? nobody(player, args.get(0)) : names.accept(player, giver);
                });
        slowCommand(
                "hx-adopted-give",
                "Gives a creature no player owns to a player, a group or nobody; asks first",
                HelixCommands.ADMIN,
                java.util.List.of("name", "to"),
                (admin, args) -> {
                    PlayerId to = byNameOrId(args.get(1));
                    return names.handOver(
                            admin, args.get(0), args.get(1), to, to == null ? "" : nameOrId(to.value()), groups.all());
                });
        slowCommand(
                "hx-gear-list",
                "Lists what a creature keeps as gear",
                null,
                java.util.List.of("name"),
                (player, args) -> gearCommands.list(player, args.get(0)));
        slowCommand(
                "hx-gear-give",
                "Gives the item in your hand to a creature you may keep gear on; waits for your world",
                null,
                java.util.List.of("name"),
                (player, args) -> gearCommands.give(player, args.get(0)));
        slowCommand(
                "hx-gear-take",
                "Takes one item back from a creature's gear, by its number in /hx-gear-list",
                null,
                java.util.List.of("name", "number"),
                (player, args) -> gearCommands.take(player, args.get(0), args.get(1)));
        register(new HxCommand(
                        "hx-gear-collect",
                        "Lists the ended creatures whose waiting gear you may collect, or collects one of them",
                        null,
                        java.util.List.of(),
                        java.util.List.of("creature"),
                        (player, args) -> gearCommands.collect(player, args.get(0)))
                .gated((player, work) -> nameCommands.once(player, work))
                .on(hubWork));
        slowCommand(
                "hx-summon-name-reset",
                "Takes a summon's name away",
                HelixCommands.ADMIN,
                java.util.List.of("player", "name"),
                (admin, args) -> {
                    PlayerId owner = byNameOrId(args.get(0));
                    return owner == null ? nobody(admin, args.get(0)) : names.reset(admin, owner, args.get(1));
                });
        slowCommand(
                "hx-adopt",
                "Adopts the creature you look at for a player, or nobody; asks first",
                HelixCommands.ADMIN,
                java.util.List.of("owner"),
                (admin, args) -> {
                    if (args.get(0).equalsIgnoreCase("nobody")) {
                        return names.adopt(admin, "", null);
                    }
                    PlayerId owner = byNameOrId(args.get(0));
                    return owner == null
                            ? nobody(admin, args.get(0))
                            : names.adopt(admin, nameOrId(owner.value()), owner);
                });
        slowCommand(
                "hx-absent-creatures",
                "Lists the creatures of players who are not online",
                HelixCommands.ADMIN,
                java.util.List.of(),
                (admin, args) -> names.absentList(admin));
        slowCommand(
                "hx-absent-release",
                "Releases the creature of a player who is not online; asks first",
                HelixCommands.ADMIN,
                java.util.List.of("owner", "name"),
                (admin, args) -> names.releaseAbsent(admin, args.get(0), args.get(1)));
        slowCommand(
                "hx-adopted",
                "Lists the adopted creatures that nobody owns",
                HelixCommands.ADMIN,
                java.util.List.of(),
                (admin, args) -> names.adoptedList(admin));
        slowCommand(
                "hx-adopted-release",
                "Releases an adopted creature that nobody owns; asks first",
                HelixCommands.ADMIN,
                java.util.List.of("name"),
                (admin, args) -> names.releaseUnowned(admin, args.get(0)));
    }

    private net.ofatech.helixcore.application.summon.NameCommands nameCommands;
    private GearCommands gearCommands;

    private void slowCommand(
            String name,
            String description,
            String permission,
            java.util.List<String> arguments,
            java.util.function.BiFunction<PlayerId, java.util.List<String>, String> handler) {
        register(new HxCommand(name, description, permission, arguments, handler::apply)
                .gated((player, work) -> nameCommands.once(player, work))
                .on(hubWork));
    }

    private net.ofatech.helixcore.application.tribe.CampCommands campScreen;
    private net.ofatech.helixcore.api.TribesApi tribes;

    private net.ofatech.controlcore.domain.event.Subscription campCard;
    private net.ofatech.controlcore.domain.event.Subscription tradeCard;
    private net.ofatech.controlcore.domain.event.Subscription raidCard;
    private net.ofatech.controlcore.domain.event.Subscription looksFollowed;
    private final java.util.List<net.ofatech.controlcore.domain.event.Subscription> hubPages =
            new java.util.ArrayList<>();

    private void campCommands(
            net.ofatech.helixcore.application.tribe.CampCommands tribes,
            net.ofatech.helixcore.application.tribe.Founding founding,
            net.ofatech.helixcore.domain.ports.Places places,
            java.util.function.BiConsumer<PlayerId, String> later) {
        tribes.words(HytalePlayers::words);
        register(new HxCommand(
                "hx-tribe-found",
                "Founds a tribe camp where you stand",
                HelixCommands.ADMIN,
                java.util.List.of(),
                java.util.List.of("kind"),
                (admin, args) -> tribes.found(admin, args.get(0), places.where(admin), founding, later)));
        command(
                "hx-tribe-list",
                "Lists every tribe camp and its members with numbers",
                HelixCommands.ADMIN,
                java.util.List.of(),
                (admin, args) -> tribes.list(admin));
        command(
                "hx-tribe-stop",
                "Stops a camp, by its number in /hx-tribe-list",
                HelixCommands.ADMIN,
                java.util.List.of("number"),
                (admin, args) -> tribes.stop(admin, args.get(0)));
        command(
                "hx-tribe-start",
                "Lets a stopped camp go on, by its number in /hx-tribe-list",
                HelixCommands.ADMIN,
                java.util.List.of("number"),
                (admin, args) -> tribes.start(admin, args.get(0)));
        irreversible.asks("hx-tribe-remove", (admin, args) -> tribes.removalWarning(admin, args.get(0)));
        command(
                "hx-tribe-remove",
                "Removes a camp for good, by its number in /hx-tribe-list",
                HelixCommands.ADMIN,
                java.util.List.of("number"),
                (admin, args) -> tribes.remove(admin, args.get(0)));
        command(
                "hx-tribe-untie",
                "Ends a camp's tie to a group, by its number in /hx-tribe-list",
                HelixCommands.ADMIN,
                java.util.List.of("number"),
                (admin, args) -> tribes.untie(admin, args.get(0)));
        command(
                "hx-tribe-rank",
                "Sets the rank of a camp's member, by their numbers in /hx-tribe-list",
                HelixCommands.ADMIN,
                java.util.List.of("camp", "member", "rank"),
                (admin, args) -> tribes.rank(admin, args.get(0), args.get(1), args.get(2)));
    }

    private void factionCommands(FactionCommands factions) {
        command(
                "hx-faction",
                "Shows the faction of your selected group and the offers to it",
                null,
                java.util.List.of(),
                (player, args) -> factions.show(player));
        register(new HxCommand(
                "hx-faction-invite",
                "Asks a player's main group to join your faction, or to found one with you",
                null,
                java.util.List.of("player", "name"),
                java.util.List.of("group"),
                (player, args) -> HytalePlayers.byName(args.get(0))
                        .map(other -> factions.invite(player, other, args.get(0), args.get(2), args.get(1)))
                        .orElseGet(() -> Refusals.said(
                                player,
                                Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                        .with("name", args.get(0))))));
        diplomacyCommand(
                "hx-faction-accept", "Accepts the faction offer of a player's group; asks first", factions::accept);
        command(
                "hx-faction-leave",
                "Takes your selected group out of its faction; asks first",
                null,
                java.util.List.of(),
                (player, args) -> factions.leave(player));
        command(
                "hx-faction-remove",
                "Removes a group from the faction your group leads",
                null,
                java.util.List.of("group"),
                (player, args) -> factions.remove(player, args.get(0)));
        command(
                "hx-faction-lead",
                "Hands the lead of your faction to another of its groups",
                null,
                java.util.List.of("group"),
                (player, args) -> factions.lead(player, args.get(0)));
        command(
                "hx-faction-end",
                "Ends a faction; says which wars end and asks first",
                HelixCommands.ADMIN,
                java.util.List.of("faction"),
                (admin, args) -> factions.end(admin, args.get(0)));
        command(
                "hx-group-hide",
                "Hides that you are in a secret group",
                null,
                java.util.List.of("group"),
                (player, args) -> factions.hide(player, args.get(0), true));
        command(
                "hx-group-show",
                "Shows that you are in a secret group again",
                null,
                java.util.List.of("group"),
                (player, args) -> factions.hide(player, args.get(0), false));
    }

    // A contract command: --group names one of the other player's groups.
    private void contractCommand(
            String name,
            String description,
            java.util.List<String> arguments,
            java.util.List<String> options,
            java.util.function.BiFunction<PlayerId, java.util.List<String>, String> handler) {
        register(new HxCommand(name, description, null, arguments, options, handler));
    }

    private static String withPlayer(PlayerId reader, String name, java.util.function.Function<PlayerId, String> then) {
        return HytalePlayers.byName(name)
                .map(then)
                .orElseGet(() -> Refusals.said(
                        reader,
                        Text.key("helixcore.command.not_online", "There is no player {name} online.")
                                .with("name", name)));
    }

    private interface Diplomacy {
        String run(PlayerId player, PlayerId other, String otherName, String named);
    }

    private static String accessory(
            PlayerId player,
            java.util.List<String> args,
            java.util.function.BiFunction<String, Integer, net.ofatech.controlcore.domain.result.Result<String>> move) {
        int number;
        try {
            number = Integer.parseInt(args.get(1));
        } catch (NumberFormatException e) {
            return Refusals.said(
                    player,
                    Text.key(
                            "helixcore.command.slot_from_one",
                            "The slot number must be a whole number, starting at 1."));
        }
        var moved = move.apply(args.get(0), number - 1);
        return moved.isSuccess()
                ? Refusals.said(
                        player,
                        Text.key("helixcore.command.moved", "Moved {item}.").with("item", moved.value()))
                : Refusals.said(player, moved.error());
    }

    private static String slotKeys(ControlCoreApi controlCore, PlayerId player, int slot) {
        KeyBinds keys = controlCore.keymaps().keysFor(SettingId.of("helixcore:slot-" + slot), player);
        return keys.isEmpty()
                ? Refusals.said(
                        player,
                        Text.key("helixcore.command.slot_name", "Slot {slot}").with("slot", slot))
                : keys.toString();
    }

    private net.ofatech.controlcore.api.Save saved(
            SavesApi saves, String name, net.ofatech.controlcore.api.SaveFormat format) {
        return saves.file("helixcore", getDataDirectory().resolve(name), format);
    }
}
