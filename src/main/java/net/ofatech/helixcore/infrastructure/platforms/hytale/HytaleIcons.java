package net.ofatech.helixcore.infrastructure.platforms.hytale;

/** Turns what {@code Ability.icon()} gives into the image the game is told to draw. */
final class HytaleIcons {

    private static final String ROOT = "/Common/UI/Custom/";

    private HytaleIcons() {}

    /**
     * @param icon the name of one of HelixCore's icons, or a path of a content mod's own image
     * @param texels the size of HelixCore's icon to use: 16 for the HUD, 32 for the wheel
     * @return the image's path relative to {@code Common/UI/Custom/}; empty if there is no icon, or HelixCore has
     *     none of that name, so that a typing mistake shows the ability's name and not a client error
     */
    static String path(String icon, int texels) {
        if (icon.isEmpty() || icon.contains("/")) {
            // A content mod's own image is in its asset pack, which cannot be looked into from here.
            return icon;
        }
        String path = "Pages/HelixCore/Icons/" + texels + "/" + icon;
        return HytaleIcons.class.getResource(ROOT + path + "@2x.png") == null ? "" : path + ".png";
    }
}
