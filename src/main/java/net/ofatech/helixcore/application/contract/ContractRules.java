package net.ofatech.helixcore.application.contract;

/** What the server's admins allow about contracts. Read each time, so a change counts at once. */
public interface ContractRules {

    ContractRules DEFAULT = new ContractRules() {
        @Override
        public int offerDays() {
            return 7;
        }

        @Override
        public int openAtOnce() {
            return 10;
        }

        @Override
        public boolean items() {
            return false;
        }
    };

    /**
     * @return after how many days an offer that was not signed expires
     */
    int offerDays();

    /**
     * @return how many contracts a group can have offered or signed at a time; 0 for no limit
     */
    int openAtOnce();

    /**
     * @return whether contracts may ask for items; what is already handed in can be collected either way
     */
    boolean items();

    /**
     * @return whether an item may be kept as a creature's gear; off by default, like contract items
     */
    default boolean gear() {
        return false;
    }
}
