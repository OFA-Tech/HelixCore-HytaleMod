package net.ofatech.helixcore.application.runtime;

/** Compares version texts such as {@code 2.6.0}. */
public final class Versions {

    private Versions() {}

    /**
     * @param running the version found, for example ControlCore's API version
     * @param needed the lowest version that works
     * @return whether {@code running} is {@code needed} or newer; {@code false} if {@code running} cannot be read
     */
    public static boolean atLeast(String running, String needed) {
        if (running == null) {
            return false;
        }
        String[] have = running.strip().split("\\.");
        String[] want = needed.split("\\.");
        try {
            for (int part = 0; part < want.length; part++) {
                int has = part < have.length ? Integer.parseInt(have[part]) : 0;
                int wants = Integer.parseInt(want[part]);
                if (has != wants) {
                    return has > wants;
                }
            }
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
