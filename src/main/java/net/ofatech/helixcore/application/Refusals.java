package net.ofatech.helixcore.application;

import java.util.function.BiFunction;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;

/** Where a refusal or a screen text becomes the words a player reads: in their language, when it has a key. */
public final class Refusals {

    private static volatile BiFunction<PlayerId, Text, String> words = (player, text) -> text.fallbackText();

    private Refusals() {}

    public static void words(BiFunction<PlayerId, Text, String> translator) {
        words = translator;
    }

    public static String said(PlayerId player, Text text) {
        return words.apply(player, text);
    }

    public static String said(PlayerId player, Error error) {
        return words.apply(player, error.message());
    }
}
