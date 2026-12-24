package net.ofatech.helixcore.domain.model.power;

import java.util.Map;

/**
 * What is saved of a player's kept forms. Times are in milliseconds.
 *
 * @param form the kept form the player was in, or {@code null}
 * @param left how long it still held, or {@code null} if it holds until left
 * @param at when this form was last seen held
 * @param ready for each kept form that was left, when its cooldown ends
 */
public record FormSave(String form, Long left, long at, Map<String, Long> ready) {

    public static final FormSave NONE = new FormSave(null, null, 0, Map.of());

    public FormSave {
        ready = ready == null ? Map.of() : Map.copyOf(ready);
    }
}
