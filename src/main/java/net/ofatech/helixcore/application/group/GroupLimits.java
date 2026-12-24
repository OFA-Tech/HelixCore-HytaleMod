package net.ofatech.helixcore.application.group;

import net.ofatech.helixcore.domain.model.group.Group;

/** What the server's admins allow about being in several groups. Read each time, so a change counts at once. */
public interface GroupLimits {

    GroupLimits DEFAULT = new GroupLimits() {
        @Override
        public int perType(Group.Type type) {
            return type.perPlayer();
        }

        @Override
        public int perPlayer() {
            return 5;
        }

        @Override
        public int otherBonusPercent() {
            return 0;
        }
    };

    /**
     * @param type a type of group
     * @return how many groups of the type a player can be in; 0 for no limit
     */
    int perType(Group.Type type);

    /**
     * @return how many groups a player can be in over all types; 0 for no limit
     */
    int perPlayer();

    /**
     * @return how much of the number bonuses of the groups that are not their main one a player gets, 0 to 100
     */
    int otherBonusPercent();

    /**
     * @param type a type of group that was registered, for limits kept per type
     */
    default void added(Group.Type type) {}
}
