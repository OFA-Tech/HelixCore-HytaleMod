package net.ofatech.helixcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.time.WorldTimeResource;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.ports.PlayerFacts;

/** Reads what conditions ask from the game. The sunlight check follows AbilityAPI (CC0). */
public final class HytaleFacts implements PlayerFacts {

    private static final double DAYLIGHT = 0.2;
    private static final int LIT = 10;

    @Override
    public boolean inSunlight(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    WorldTimeResource time = store.getResource(WorldTimeResource.getResourceType());
                    TransformComponent transform = store.getComponent(entity, TransformComponent.getComponentType());
                    if (time == null || transform == null || time.getSunlightFactor() < DAYLIGHT) {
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
                            && (int) (blocks.getGlobalLight().getSkyLight(x, y, z) * time.getSunlightFactor()) >= LIT;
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
                    return health == null || health.getMax() <= 0 ? 1.0 : (double) health.get() / health.getMax();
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
                                    instanceof com.hypixel.hytale.server.worldgen.chunk.ChunkGenerator generator)) {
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
    public long day(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    WorldTimeResource time = store.getResource(WorldTimeResource.getResourceType());
                    return time == null
                            ? 0L
                            : Math.floorDiv(
                                    time.getGameTime().getEpochSecond() - WorldTimeResource.ZERO_YEAR.getEpochSecond(),
                                    (long) WorldTimeResource.SECONDS_PER_DAY);
                },
                0L);
    }

    @Override
    public int moonPhase(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    WorldTimeResource time = store.getResource(WorldTimeResource.getResourceType());
                    return time == null ? 0 : time.getMoonPhase();
                },
                0);
    }

    @Override
    public boolean night(PlayerId player) {
        return HytalePlayers.ask(
                player,
                (playerRef, entity, store, world) -> {
                    WorldTimeResource time = store.getResource(WorldTimeResource.getResourceType());
                    return time != null && time.getSunlightFactor() < DAYLIGHT;
                },
                false);
    }
}
