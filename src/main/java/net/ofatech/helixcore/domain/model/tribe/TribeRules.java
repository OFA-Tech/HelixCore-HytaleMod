package net.ofatech.helixcore.domain.model.tribe;

import java.util.Set;

/**
 * The settings for tribes. A lower limit stops new things and removes nothing.
 *
 * @param progress false stops every camp; a camp stopped on its own stays stopped either way
 * @param apart least distance between camps, and the width of a cell
 * @param spawnGap least distance from a world's spawn point
 * @param members how many a camp starts with
 * @param trees how many a cell needs for a camp
 * @param radius how far a camp looks for trees
 * @param banked fellings of work time an unloaded camp can save up
 * @param replaceHours running hours between replacements of a lost hut
 */
public record TribeRules(
        boolean progress,
        boolean newCamps,
        Set<String> worlds,
        int campLimit,
        int apart,
        int spawnGap,
        int members,
        int memberLimit,
        int hutLimit,
        int trees,
        int radius,
        int banked,
        int replaceHours,
        int villageMembers,
        int villageHuts,
        int townMembers,
        int townHuts) {

    public static final String MEMBER_ROLE = "Trork_Unarmed";

    public static final int CLAIM_MARGIN = 32;

    public TribeRules {
        worlds = Set.copyOf(worlds);
    }

    public TribeRules(
            boolean progress,
            boolean newCamps,
            Set<String> worlds,
            int campLimit,
            int apart,
            int spawnGap,
            int members,
            int memberLimit,
            int hutLimit,
            int trees,
            int radius,
            int banked,
            int replaceHours) {
        this(
                progress,
                newCamps,
                worlds,
                campLimit,
                apart,
                spawnGap,
                members,
                memberLimit,
                hutLimit,
                trees,
                radius,
                banked,
                replaceHours,
                16,
                4,
                24,
                6);
    }

    public int hutsFor(Camp camp) {
        // A town is never allowed less than a village.
        if (camp.growth().town()) {
            return Math.max(townHuts, villageHuts);
        }
        return camp.growth().village() ? villageHuts : hutLimit;
    }

    public int membersFor(Camp camp) {
        if (camp.growth().town()) {
            return Math.max(townMembers, villageMembers);
        }
        return camp.growth().village() ? villageMembers : memberLimit;
    }

    public static TribeRules standard() {
        return new TribeRules(true, true, Set.of("default"), 30, 200, 64, 4, 8, 2, 3, 48, 5, 6);
    }

    /** Whether this camp may go on: gather, build and rise. */
    public boolean runs(Camp camp) {
        return progress && camp.state() == Camp.State.RUNNING;
    }

    /** Instances are refused whatever the list says. */
    public boolean allows(String world) {
        return worlds.contains(world) && !world.startsWith("instance-");
    }

    public TribeRules withProgress(boolean next) {
        return new TribeRules(
                next,
                newCamps,
                worlds,
                campLimit,
                apart,
                spawnGap,
                members,
                memberLimit,
                hutLimit,
                trees,
                radius,
                banked,
                replaceHours,
                villageMembers,
                villageHuts,
                townMembers,
                townHuts);
    }

    public TribeRules withNewCamps(boolean next) {
        return new TribeRules(
                progress,
                next,
                worlds,
                campLimit,
                apart,
                spawnGap,
                members,
                memberLimit,
                hutLimit,
                trees,
                radius,
                banked,
                replaceHours,
                villageMembers,
                villageHuts,
                townMembers,
                townHuts);
    }

    public TribeRules withWorlds(Set<String> next) {
        return new TribeRules(
                progress,
                newCamps,
                next,
                campLimit,
                apart,
                spawnGap,
                members,
                memberLimit,
                hutLimit,
                trees,
                radius,
                banked,
                replaceHours,
                villageMembers,
                villageHuts,
                townMembers,
                townHuts);
    }

    public TribeRules withCampLimit(int next) {
        return new TribeRules(
                progress,
                newCamps,
                worlds,
                next,
                apart,
                spawnGap,
                members,
                memberLimit,
                hutLimit,
                trees,
                radius,
                banked,
                replaceHours,
                villageMembers,
                villageHuts,
                townMembers,
                townHuts);
    }

    public TribeRules withSpawnGap(int next) {
        return new TribeRules(
                progress,
                newCamps,
                worlds,
                campLimit,
                apart,
                next,
                members,
                memberLimit,
                hutLimit,
                trees,
                radius,
                banked,
                replaceHours,
                villageMembers,
                villageHuts,
                townMembers,
                townHuts);
    }

    public TribeRules withMemberLimit(int next) {
        return new TribeRules(
                progress,
                newCamps,
                worlds,
                campLimit,
                apart,
                spawnGap,
                members,
                next,
                hutLimit,
                trees,
                radius,
                banked,
                replaceHours,
                villageMembers,
                villageHuts,
                townMembers,
                townHuts);
    }

    public TribeRules withHutLimit(int next) {
        return new TribeRules(
                progress,
                newCamps,
                worlds,
                campLimit,
                apart,
                spawnGap,
                members,
                memberLimit,
                next,
                trees,
                radius,
                banked,
                replaceHours,
                villageMembers,
                villageHuts,
                townMembers,
                townHuts);
    }

    public TribeRules withBanked(int next) {
        return new TribeRules(
                progress,
                newCamps,
                worlds,
                campLimit,
                apart,
                spawnGap,
                members,
                memberLimit,
                hutLimit,
                trees,
                radius,
                next,
                replaceHours,
                villageMembers,
                villageHuts,
                townMembers,
                townHuts);
    }
}
