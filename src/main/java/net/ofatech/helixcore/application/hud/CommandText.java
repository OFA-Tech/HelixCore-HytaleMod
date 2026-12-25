package net.ofatech.helixcore.application.hud;

/** What a player typed into a command. */
public final class CommandText {

    private CommandText() {}

    /**
     * Without the quotes that held a value with spaces together: Hytale leaves them in. Around one word, single
     * quotes held nothing together and may be part of a name, so they stay.
     */
    public static String unquoted(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            boolean grouped = first == '"' || first == '\'' && value.indexOf(' ') >= 0;
            if (grouped && value.charAt(value.length() - 1) == first) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }
}
