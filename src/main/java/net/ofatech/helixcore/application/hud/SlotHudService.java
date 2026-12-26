package net.ofatech.helixcore.application.hud;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.domain.model.hud.BarView;
import net.ofatech.helixcore.domain.model.hud.SlotView;
import net.ofatech.helixcore.domain.ports.SlotHud;

/** Keeps the slot HUD of every player who has it on in step with their abilities. */
public final class SlotHudService {

    private final AbilitiesApi abilities;
    private final SlotHud hud;
    private final BiFunction<PlayerId, Integer, String> keys;
    private final Clock clock;
    /** What each player with the HUD on was last sent, so an unchanged HUD costs no packet. */
    private final Map<PlayerId, Shown> sent = new ConcurrentHashMap<>();

    private final Function<PlayerId, List<BarView>> bars;

    private record Shown(List<SlotView> slots, List<BarView> bars) {}

    /**
     * @param abilities where players' abilities are read from
     * @param hud draws the slots
     * @param keys the key text of a player's slot number
     * @param bars the bars above a player's slots, one for each of their energies
     * @param clock tells the time for cooldowns
     */
    public SlotHudService(
            AbilitiesApi abilities,
            SlotHud hud,
            BiFunction<PlayerId, Integer, String> keys,
            Function<PlayerId, List<BarView>> bars,
            Clock clock) {
        this.bars = bars;
        this.abilities = abilities;
        this.hud = hud;
        this.keys = keys;
        this.clock = clock;
    }

    /** Turns the HUD on for a player and draws it. */
    public void show(PlayerId player) {
        sent.put(player, new Shown(List.of(), List.of()));
        refresh(player);
    }

    /** Turns the HUD off for a player, or forgets one who left. */
    public void hide(PlayerId player) {
        if (sent.remove(player) != null) {
            hud.hide(player);
        }
    }

    /** Redraws a player's HUD if it is on and what it shows changed. */
    public void refresh(PlayerId player) {
        PlayerId id = player;
        Shown before = sent.get(player);
        if (before == null) {
            return;
        }
        {
            List<SlotView> slots = SlotView.all(
                    abilities.of(id),
                    abilities::find,
                    slot -> keys.apply(id, slot),
                    clock.instant(),
                    AbilitiesApi.SLOTS,
                    ability -> abilities.locked(id, ability.id()).isPresent(),
                    ability -> abilities
                            .charging(id, ability.id())
                            .map(java.time.Duration::toSeconds)
                            .orElse(-1L),
                    ability -> Refusals.said(id, ability.nameText()));
            List<BarView> above = new java.util.ArrayList<>();
            // A combo under way is a bar that runs down: how long there is to press its next step.
            abilities
                    .comboProgress(id)
                    .ifPresent(combo -> above.add(new BarView(
                            abilities
                                            .find(combo.combo().result())
                                            .map(ability -> Refusals.said(player, ability.nameText()))
                                            .orElse(Refusals.said(player, Text.key("helixcore.slots.combo", "Combo")))
                                    + "  " + combo.done() + "/"
                                    + combo.combo().steps().size(),
                            combo.left().toMillis(),
                            Math.max(1, combo.window().toMillis()))));
            above.addAll(bars.apply(id));
            Shown now = new Shown(slots, above);
            // Replaced only if nobody hid or redrew it meanwhile.
            if (!now.equals(before) && sent.replace(player, before, now)) {
                hud.show(id, now.slots(), now.bars());
            }
        }
    }

    /** Called every second so cooldowns count down. */
    public void tick() {
        sent.keySet().forEach(this::refresh);
    }
}
