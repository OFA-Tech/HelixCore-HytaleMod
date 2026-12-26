package net.ofatech.helixcore.application.need;

import java.util.List;
import net.ofatech.helixcore.api.NeedsApi;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.domain.model.action.Action;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.need.Weakness;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;

/**
 * Ready-made weaknesses HelixCore ships under its own ids. Nobody has them unless a content pack or an addon
 * grants one, so they change no one's play. A pack with the same id replaces a built-in.
 */
public final class WeaknessesBuiltIns {

    // The phase whose texture is the full moon in the game's weather files.
    private static final int FULL_MOON = 0;

    private WeaknessesBuiltIns() {}

    public static void register(NeedsApi needs) {
        needs.register(
                "helixcore",
                Entries.BUILT_IN,
                new Weakness(
                        "helixcore:sunburn",
                        "Sunburn",
                        GeneTrigger.Condition.inSunlight(),
                        "The sun burns you.",
                        List.of(new Action.Damage(Action.Target.SELF, 0, 1)),
                        List.of()));
        needs.register(
                "helixcore",
                Entries.BUILT_IN,
                new Weakness(
                        "helixcore:night-frail",
                        "Night-frail",
                        GeneTrigger.Condition.atNight(),
                        "Your strength ebbs at night.",
                        List.of(),
                        List.of(new TraitBonus("helixcore:strength", -0.25))));
        needs.register(
                "helixcore",
                Entries.BUILT_IN,
                new Weakness(
                        "helixcore:water-sick",
                        "Water-sick",
                        GeneTrigger.Condition.moving("swimming"),
                        "Water slows you.",
                        List.of(),
                        List.of(new TraitBonus("helixcore:move-speed", 0.7))));
        needs.register(
                "helixcore",
                Entries.BUILT_IN,
                new Weakness(
                        "helixcore:frost-weak",
                        "Frost-weak",
                        (player, facts) -> true,
                        "Ice and frost hurt you more.",
                        List.of(),
                        List.of(new TraitBonus("helixcore:resistance-ice", -0.5))));
        needs.register(
                "helixcore",
                Entries.BUILT_IN,
                new Weakness(
                        "helixcore:fire-weak",
                        "Fire-weak",
                        (player, facts) -> true,
                        "Fire burns you more.",
                        List.of(),
                        List.of(new TraitBonus("helixcore:resistance-fire", -0.5))));
        needs.register(
                "helixcore",
                Entries.BUILT_IN,
                new Weakness(
                        "helixcore:moon-mad",
                        "Moon-mad",
                        GeneTrigger.Condition.moonPhase(FULL_MOON).and(GeneTrigger.Condition.atNight()),
                        "The full moon night makes you stronger and hurt more.",
                        List.of(),
                        List.of(
                                new TraitBonus("helixcore:strength", 0.25),
                                new TraitBonus("helixcore:resistance-physical", -0.25),
                                new TraitBonus("helixcore:resistance-slashing", -0.25),
                                new TraitBonus("helixcore:resistance-bludgeoning", -0.25),
                                new TraitBonus("helixcore:resistance-projectile", -0.25),
                                new TraitBonus("helixcore:resistance-fire", -0.25),
                                new TraitBonus("helixcore:resistance-ice", -0.25),
                                new TraitBonus("helixcore:resistance-poison", -0.25),
                                new TraitBonus("helixcore:resistance-lightning", -0.25),
                                new TraitBonus("helixcore:resistance-fall", -0.25))));
    }
}
