package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.time.WorldTimeResource;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.HashMap;
import java.util.Map;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.creature.ActorRules;
import net.ofatech.helixcore.application.world.FactRules;
import net.ofatech.helixcore.domain.ports.PlayerFacts;

/** Reads what conditions ask from the game. The sunlight check follows AbilityAPI (CC0). */
public final class HytaleFacts implements PlayerFacts {

    @Override
    public boolean inSunlight(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    WorldTimeResource time = store.getResource(WorldTimeResource.getResourceType());
                    TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
                    if (time == null || transform == null || FactRules.night(time.getSunlightFactor())) {
                        return false;
                    }
                    var position = transform.getPosition();
                    int x = (int) Math.floor(position.x);
                    int y = (int) Math.floor(position.y);
                    int z = (int) Math.floor(position.z);
                    ChunkStore chunks = world.getChunkStore();
                    Ref<ChunkStore> section = chunks.getChunkSectionReferenceAtBlock(x, y, z);
                    if (section == null || !section.isValid()) {
                        return false;
                    }
                    BlockSection blocks = chunks.getStore().getComponent(section, BlockSection.getComponentType());
                    return blocks != null
                            && FactRules.inSunlight(
                                    time.getSunlightFactor(),
                                    blocks.getGlobalLight().getSkyLight(x, y, z));
                },
                false);
    }

    private volatile net.ofatech.helixcore.application.kind.KindsService kinds;

    /**
     * @param kinds answers the conditions of addons
     */
    public void kinds(net.ofatech.helixcore.application.kind.KindsService kinds) {
        this.kinds = kinds;
    }

    @Override
    public java.util.Optional<Boolean> is(
            PlayerId player, String kind, net.ofatech.helixcore.domain.model.kind.Values values) {
        return kinds == null ? java.util.Optional.empty() : kinds.holds(player, kind, values);
    }

    private volatile java.util.function.Predicate<String> flags = name -> false;

    private volatile java.util.function.Function<java.util.UUID, String> seasons = world -> "";

    /**
     * @param seasons tells the season of a world; empty where there is none
     */
    public void seasons(java.util.function.Function<java.util.UUID, String> seasons) {
        this.seasons = seasons;
    }

    /** Tells the day of the main world, on that world's thread; nothing happens while it is not running. */
    public static void mainDay(java.util.function.LongConsumer day) {
        var main = com.hypixel.hytale.server.core.universe.Universe.get().getDefaultWorld();
        if (main == null || !main.isAlive()) {
            return;
        }
        main.execute(() -> {
            WorldTimeResource time = main.getEntityStore().getStore().getResource(WorldTimeResource.getResourceType());
            if (time != null) {
                day.accept(day(time));
            }
        });
    }

    private static long day(WorldTimeResource time) {
        return FactRules.day(
                time.getGameTime().getEpochSecond(),
                WorldTimeResource.ZERO_YEAR.getEpochSecond(),
                WorldTimeResource.SECONDS_PER_DAY);
    }

    @Override
    public String season(PlayerId player) {
        PlayerRef playerRef =
                com.hypixel.hytale.server.core.universe.Universe.get().getPlayer(player.value());
        return playerRef == null ? "" : seasons.apply(playerRef.getWorldUuid()).toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * @param flags tells whether a flag of the whole server is set
     */
    public void flags(java.util.function.Predicate<String> flags) {
        this.flags = flags;
    }

    private volatile java.util.function.Function<PlayerId, String> homes = player -> "outside";

    /**
     * @param homes tells what the home a player stands in is to them
     */
    public void homes(java.util.function.Function<PlayerId, String> homes) {
        this.homes = homes;
    }

    @Override
    public String home(PlayerId player) {
        return homes.apply(player);
    }

    private volatile java.util.function.ToIntBiFunction<PlayerId, String> carried = (player, item) -> 0;

    /**
     * @param carried tells how many of an item a player carries
     */
    public void items(java.util.function.ToIntBiFunction<PlayerId, String> carried) {
        this.carried = carried;
    }

    @Override
    public int items(PlayerId player, String itemId) {
        return carried.applyAsInt(player, itemId);
    }

    private volatile java.util.function.ToLongBiFunction<PlayerId, String> ages = (player, aging) -> 0;

    /**
     * @param ages tells one of a player's ages in days
     */
    public void ages(java.util.function.ToLongBiFunction<PlayerId, String> ages) {
        this.ages = ages;
    }

    @Override
    public long age(PlayerId player, String agingId) {
        return ages.applyAsLong(player, agingId);
    }

    @Override
    public boolean flag(String name) {
        return flags.test(name);
    }

    /**
     * Runs work on the thread of the world a player is in, where asking about them costs no wait. Does nothing
     * for a player who is not in a world.
     */
    public void onWorld(PlayerId player, Runnable work) {
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            work.run();
            return null;
        });
    }

    @Override
    public boolean moving(PlayerId player, String state) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    var component = store.getComponent(
                            entity,
                            com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent.getComponentType());
                    var states = component == null ? null : component.getMovementStates();
                    if (states == null) {
                        return false;
                    }
                    return switch (state) {
                        case "airborne" -> PlayerFacts.airborne(states.onGround, states.inFluid, states.climbing);
                        case "sneaking" -> states.crouching;
                        case "sprinting" -> states.sprinting;
                        case "swimming" -> states.inFluid;
                        case "flying" -> states.flying;
                        case "gliding" -> states.gliding;
                        case "climbing" -> states.climbing;
                        case "sliding" -> states.sliding;
                        case "falling" -> states.falling;
                        case "sleeping" -> states.sleeping;
                        case "sitting" -> states.sitting;
                        case "riding" -> states.mounting;
                        case "rolling" -> states.rolling;
                        default -> false;
                    };
                },
                false);
    }

    @Override
    public double healthFraction(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    EntityStatMap stats = store.getComponent(entity, EntityStatMap.getComponentType());
                    EntityStatValue health = stats == null ? null : stats.get(DefaultEntityStatTypes.getHealth());
                    return health == null ? 1.0 : ActorRules.healthFraction(health.get(), health.getMax());
                },
                1.0);
    }

    @Override
    public int zone(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
                    if (transform == null
                            || !(world.getChunkStore().getGenerator()
                                    instanceof com.hypixel.hytale.builtin.worldgen.chunk.ChunkGenerator generator)) {
                        return -1;
                    }
                    var position = transform.getPosition();
                    var result = generator.getZoneBiomeResultAt(
                            (int) world.getWorldConfig().getSeed(), (int) Math.floor(position.x), (int)
                                    Math.floor(position.z));
                    return result == null
                                    || result.getZoneResult() == null
                                    || result.getZoneResult().getZone() == null
                            ? -1
                            : result.getZoneResult().getZone().id();
                },
                -1);
    }

    @Override
    public boolean blockNear(PlayerId player, String blockId, int radius) {
        int reach = Math.max(0, Math.min(FARTHEST_BLOCK, radius));
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
                    if (transform == null) {
                        return false;
                    }
                    var position = transform.getPosition();
                    int centreX = (int) Math.floor(position.x);
                    int centreY = (int) Math.floor(position.y);
                    int centreZ = (int) Math.floor(position.z);
                    ChunkStore chunks = world.getChunkStore();
                    // Most blocks around a player are a handful of kinds, so each kind is looked up once.
                    Map<Integer, Boolean> kinds = new HashMap<>();
                    for (int x = centreX - reach; x <= centreX + reach; x++) {
                        for (int y = centreY - reach; y <= centreY + reach; y++) {
                            for (int z = centreZ - reach; z <= centreZ + reach; z++) {
                                Ref<ChunkStore> section = chunks.getChunkSectionReferenceAtBlock(x, y, z);
                                BlockSection blocks = section == null || !section.isValid()
                                        ? null
                                        : chunks.getStore().getComponent(section, BlockSection.getComponentType());
                                int block = blocks == null ? BlockType.EMPTY_ID : blocks.get(x, y, z);
                                if (block != BlockType.EMPTY_ID
                                        && kinds.computeIfAbsent(block, index -> {
                                            BlockType type =
                                                    BlockType.getAssetMap().getAsset(index);
                                            return type != null && blockId.equalsIgnoreCase(type.getId());
                                        })) {
                                    return true;
                                }
                            }
                        }
                    }
                    return false;
                },
                false);
    }

    @Override
    public boolean itemNear(PlayerId player, String itemId, double radius) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    TransformComponent here = store.getComponent(entity, TransformComponent.getComponentType());
                    if (here == null) {
                        return false;
                    }
                    for (PlayerRef other : world.getPlayerRefs()) {
                        Ref<EntityStore> carrier = other.getReference();
                        if (carrier == null || !carrier.isValid() || carrier.getStore() != store) {
                            continue;
                        }
                        TransformComponent there = store.getComponent(carrier, TransformComponent.getComponentType());
                        if (there != null
                                && there.getPosition().distance(here.getPosition()) <= radius
                                && (carries(
                                                store.getComponent(
                                                        carrier, InventoryComponent.Hotbar.getComponentType()),
                                                itemId)
                                        || carries(
                                                store.getComponent(
                                                        carrier, InventoryComponent.Storage.getComponentType()),
                                                itemId))) {
                            return true;
                        }
                    }
                    return false;
                },
                false);
    }

    private static boolean carries(InventoryComponent part, String itemId) {
        return part != null
                && part.getInventory() != null
                && part.getInventory()
                                .countItemStacks(stack ->
                                        !ItemStack.isEmpty(stack) && itemId.equalsIgnoreCase(stack.getItemId()))
                        > 0;
    }

    @Override
    public long day(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    WorldTimeResource time = store.getResource(WorldTimeResource.getResourceType());
                    return time == null ? 0L : day(time);
                },
                0L);
    }

    @Override
    public String weather(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    var tracker = store.getComponent(
                            entity, com.hypixel.hytale.builtin.weather.components.WeatherTracker.getComponentType());
                    var weather = tracker == null
                            ? null
                            : com.hypixel.hytale.server.core.asset.type.weather.config.Weather.getAssetMap()
                                    .getAsset(tracker.getWeatherIndex());
                    return weather == null || weather.getId() == null ? "" : weather.getId();
                },
                "");
    }

    /** @return whether the game has a flag of that name above zero */
    public static boolean gameFlag(String name) {
        try {
            var flags = com.hypixel.hytale.builtin.gameflags.GameFlagsResource.get();
            return flags != null && flags.getLevel(name) > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Sets or clears a flag of the game, so its creatures and blocks can read ours. */
    public static void gameFlag(String name, boolean on, java.util.function.BiConsumer<String, Throwable> errors) {
        try {
            var flags = com.hypixel.hytale.builtin.gameflags.GameFlagsResource.get();
            if (flags != null) {
                flags.set(name, on ? 1 : 0);
            }
        } catch (RuntimeException e) {
            errors.accept("Could not tell the game about the flag " + name, e);
        }
    }

    /**
     * Moves the game's reputation with a group by as much as a standing of ours moved, when the standing's id
     * is the id of one of the game's reputation groups. The game counts in whole numbers.
     */
    public static void reputation(
            PlayerId player, String standingId, double by, java.util.function.BiConsumer<String, Throwable> errors) {
        int whole = FactRules.reputation(by);
        if (whole == 0
                || com.hypixel.hytale.builtin.adventure.reputation.assets.ReputationGroup.getAssetMap()
                                .getAsset(standingId)
                        == null) {
            return;
        }
        HytalePlayers.tell(player, (playerRef, entity, store, world) -> {
            try {
                var body = store.getComponent(
                        entity, com.hypixel.hytale.server.core.entity.entities.Player.getComponentType());
                if (body != null) {
                    com.hypixel.hytale.builtin.adventure.reputation.ReputationPlugin.get()
                            .changeReputation(body, standingId, whole, store);
                }
            } catch (RuntimeException e) {
                errors.accept("Could not move the reputation " + standingId, e);
            }
            return null;
        });
    }

    @Override
    public int moonPhase(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    WorldTimeResource time = store.getResource(WorldTimeResource.getResourceType());
                    return time == null ? -1 : time.getMoonPhase();
                },
                -1);
    }

    @Override
    public boolean night(PlayerId player) {
        return knownNight(player).orElse(false);
    }

    @Override
    public java.util.Optional<Boolean> knownNight(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    WorldTimeResource time = store.getResource(WorldTimeResource.getResourceType());
                    return java.util.Optional.ofNullable(time).map(sky -> FactRules.night(sky.getSunlightFactor()));
                },
                java.util.Optional.empty());
    }
}
