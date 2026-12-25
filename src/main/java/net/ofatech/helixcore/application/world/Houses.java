package net.ofatech.helixcore.application.world;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.ofatech.helixcore.domain.model.world.HomeRules;
import net.ofatech.helixcore.domain.ports.Rooms;

/**
 * Houses and their townspeople, apart from the game that holds them.
 *
 * @param <W> what the game calls a world
 */
public final class Houses<W> implements Rooms {

    /** What is asked of the game. All of it but {@link #later} runs on the world's thread. */
    public interface Land<W> {

        /** @return the world, or null if it is not there */
        W world(String name);

        /** @return the number of an empty block */
        int air();

        int block(W world, int x, int y, int z);

        /** @return the id of a block, or null if the game does not name it */
        String id(int block);

        Optional<UUID> spawn(W world, String role, double x, double y, double z);

        boolean exists(W world, UUID entity);

        /** @return where an entity stands, or empty if it has no place */
        Optional<double[]> at(W world, UUID entity);

        void move(W world, UUID entity, double x, double y, double z);

        void later(W world, Runnable task);

        void remove(W world, UUID entity);
    }

    private final Land<W> land;
    private final BiConsumer<String, Throwable> errors;

    public Houses(Land<W> land, BiConsumer<String, Throwable> errors) {
        this.land = land;
        this.errors = errors;
    }

    @Override
    public HomeRules.Room look(String worldName, int x, int y, int z, HomeRules rules) {
        W world = land.world(worldName);
        if (world == null) {
            return new HomeRules.Room(new HashSet<>(), new HashMap<>(), false, 0, 0, 0);
        }
        return rules.walk(x, y, z, (bx, by, bz) -> {
            int block = land.block(world, bx, by, bz);
            if (block == land.air()) {
                return null;
            }
            String id = land.id(block);
            return id == null ? "" : id;
        });
    }

    @Override
    public Optional<UUID> settle(String worldName, int x, int y, int z, String role) {
        W world = land.world(worldName);
        if (world == null) {
            return Optional.empty();
        }
        try {
            return land.spawn(world, role, x + 0.5, y, z + 0.5);
        } catch (RuntimeException e) {
            errors.accept("Could not move a " + role + " into a home", e);
            return Optional.empty();
        }
    }

    @Override
    public boolean keep(String worldName, int x, int y, int z, UUID entity, int farthest) {
        W world = land.world(worldName);
        if (world == null) {
            return true;
        }
        try {
            if (!land.exists(world, entity)) {
                return false;
            }
            land.at(world, entity).ifPresent(at -> {
                if (Math.hypot(Math.hypot(at[0] - x - 0.5, at[1] - y), at[2] - z - 0.5) > farthest) {
                    land.move(world, entity, x + 0.5, y, z + 0.5);
                }
            });
            return true;
        } catch (RuntimeException e) {
            // Not knowing is not the same as gone: a second townsperson must never be spawned by mistake.
            errors.accept("Could not look for the townsperson of a home", e);
            return true;
        }
    }

    @Override
    public void dismiss(String worldName, UUID entity) {
        W world = land.world(worldName);
        if (world == null) {
            return;
        }
        land.later(world, () -> {
            try {
                land.remove(world, entity);
            } catch (RuntimeException e) {
                errors.accept("Could not send a townsperson away", e);
            }
        });
    }
}
