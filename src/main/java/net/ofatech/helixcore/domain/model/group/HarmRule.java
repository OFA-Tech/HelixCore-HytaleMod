package net.ofatech.helixcore.domain.model.group;

/** What decides whether one player can hurt another. The first that fits does, in this order. */
public enum HarmRule {
    /** Their main groups are at war and the warning is over, so no group protects them. */
    WAR,
    /** They share a group whose type has no friendly fire, so they cannot. */
    SHARED_GROUP,
    /** Their main groups are in one faction and neither type has friendly fire. */
    SHARED_FACTION,
    /** Their main groups are allied and both types protect allies, so they cannot. */
    ALLIED,
    /** Groups have no say: the server and the world decide. */
    SERVER_RULES
}
