package net.ofatech.helixcore.domain.model.action;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A construct a player designed: the shape of something they built, without its materials. A power rebuilds the
 * shape out of its own block, so a blueprint of a diamond statue conjures a statue of hard light, never diamonds.
 *
 * @param name the name the player gave it
 * @param cells where its blocks are, each counted from the player who summons it
 */
public record Blueprint(String name, List<Cell> cells) {

    /** How many blueprints one player can keep. */
    public static final int MOST_SAVED = 8;

    /** How many blocks one blueprint can have. */
    public static final int MOST_CELLS = 512;

    /** The largest cube a blueprint is taken from, in blocks along each side. */
    public static final int LARGEST = 9;

    /**
     * One block of a blueprint, by the way the player faces, so the shape turns with them.
     *
     * @param ahead blocks in front of the player
     * @param up blocks above the player's feet
     * @param right blocks to the player's right; negative is left
     */
    public record Cell(int ahead, int up, int right) {

        /**
         * @param forwardX the way the player faces along x: -1, 0 or 1
         * @param forwardZ the way the player faces along z: -1, 0 or 1; one of the two is zero
         * @return the block as x, y and z counted from the block the player's feet are in
         */
        public int[] placed(int forwardX, int forwardZ) {
            // To the player's right, a quarter turn from forward.
            return new int[] {ahead * forwardX - right * forwardZ, up, ahead * forwardZ + right * forwardX};
        }
    }

    /**
     * What is saved about one player's constructs.
     *
     * @param saved the blueprints, oldest first
     * @param chosen the name of the one their construct power builds; empty if none
     */
    public record State(List<Blueprint> saved, String chosen) {

        public static final State EMPTY = new State(List.of(), "");

        public State {
            saved = saved == null ? List.of() : List.copyOf(saved);
            chosen = chosen == null ? "" : chosen;
        }

        public Optional<Blueprint> find(String name) {
            return saved.stream()
                    .filter(one -> one.name().equalsIgnoreCase(name))
                    .findFirst();
        }

        /** Adds a blueprint, in place of one with the same name. */
        public State with(Blueprint blueprint) {
            List<Blueprint> next = new ArrayList<>(saved);
            next.removeIf(one -> one.name().equalsIgnoreCase(blueprint.name()));
            next.add(blueprint);
            return new State(next, chosen);
        }

        public State without(String name) {
            List<Blueprint> next = new ArrayList<>(saved);
            next.removeIf(one -> one.name().equalsIgnoreCase(name));
            return new State(next, chosen.equalsIgnoreCase(name) ? "" : chosen);
        }

        public State choosing(String name) {
            return new State(saved, name);
        }
    }

    public Blueprint {
        Guard.notBlank(name, "name");
        cells = List.copyOf(Guard.notNull(cells, "cells"));
    }
}
