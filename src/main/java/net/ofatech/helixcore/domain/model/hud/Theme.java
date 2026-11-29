package net.ofatech.helixcore.domain.model.hud;

import java.util.regex.Pattern;

/**
 * The look of HelixCore's HUD and pages: a folder of the asset pack that holds the layouts, a {@code Kit.ui} with
 * the styles and text colours, and the pixel-art sprites they use. HelixCore ships three; a content mod makes its
 * own by copying one of those folders into its asset pack, repainting the sprites and naming its folder here.
 *
 * @param folder the folder, relative to {@code Common/UI/Custom/}, such as {@code Pages/HelixCore/Grimoire}
 */
public record Theme(String folder) {

    // Declared first: the looks below are checked against it while the class loads.
    private static final Pattern FOLDER = Pattern.compile("[A-Za-z0-9]+(/[A-Za-z0-9]+)*");

    /** The book: a leather cover with brass fittings and parchment pages. The default. */
    public static final Theme GRIMOIRE = new Theme("Pages/HelixCore/Grimoire");

    /** Dark cards under a red moon. */
    public static final Theme BLOOD_MOON = new Theme("Pages/HelixCore/BloodMoon");

    /** A blue status window with teal light. */
    public static final Theme TENSURA = new Theme("Pages/HelixCore/Tensura");

    public Theme {
        // A wrong folder would only show as a client error when a page opens, so its shape is checked here.
        if (folder == null || !FOLDER.matcher(folder).matches()) {
            throw new IllegalArgumentException(
                    "A theme folder is letters and digits between slashes, such as Pages/MyMod/Look, not " + folder);
        }
    }

    /**
     * @param name a layout of the look, such as {@code Hub.ui}
     * @return its path as the game wants it
     */
    public String layout(String name) {
        return folder + "/" + name;
    }
}
