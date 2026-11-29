package net.ofatech.helixcore.domain.model.combo;

import java.time.Instant;

/**
 * Something a player did, remembered for combos.
 *
 * @param input what the player did, usually an ability's id
 * @param at when
 */
public record InputRecord(String input, Instant at) {}
