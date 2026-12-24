package net.ofatech.helixcore.application.group;

/** What the server's admins allow about war. Read each time, so a change counts at once. */
public interface WarRules {

    WarRules DEFAULT = new WarRules() {
        @Override
        public boolean allowed() {
            return true;
        }

        @Override
        public int warningHours() {
            return 24;
        }

        @Override
        public int declaredAtOnce() {
            return 1;
        }
    };

    /**
     * @return whether groups can be at war; once this is false the wars there are end
     */
    boolean allowed();

    /**
     * @return how many hours after a declaration the fighting starts; a war already declared keeps its hour
     */
    int warningHours();

    /**
     * @return how many wars a group can have declared at a time; 0 for no limit
     */
    int declaredAtOnce();
}
