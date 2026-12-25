package net.ofatech.helixcore.domain.model.action;

/**
 * One conjured block.
 *
 * @param name the block's type
 * @param until the millisecond (since 1970) it is due to go
 */
public record ConstructBlock(String world, int x, int y, int z, String name, long until) {}
