package net.ofatech.helixcore.application.genetics;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.application.Entries;
import net.ofatech.helixcore.application.Refusals;
import net.ofatech.helixcore.application.kind.KindsService;
import net.ofatech.helixcore.application.progress.ProgressService;
import net.ofatech.helixcore.domain.model.genetics.BodyForm;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.kind.Values;
import net.ofatech.helixcore.domain.model.progress.Requirement;
import net.ofatech.helixcore.domain.model.progress.SkillTree;

/** The built-in skill tree where a race unlocks its human-like form, and the switch between the two forms. */
public final class Heritage {

    public static final String TREE = "helixcore:heritage";

    private static final String RACE_NEED = "helixcore:race";
    private static final Text NAME = Text.key("helixcore.heritage.name", "Heritage");
    private static final Text ABOUT =
            Text.key("helixcore.heritage.about", "Lets you switch to a human-like form and back.");

    private static final SkillTree HERITAGE = new SkillTree(
            TREE, NAME.fallbackText(), List.of(node("trork", Race.TRORK).withDescription(ABOUT.fallbackText())));

    private Heritage() {}

    private static SkillTree.Node node(String id, Race race) {
        return new SkillTree.Node(id, race.name(), 1, Set.of(), List.of())
                .withIcon("bloodline")
                .withNeeds(List.of(new Requirement.Custom(
                        RACE_NEED, new Values(java.util.Map.of("race", race.id())), race.name())));
    }

    /** Other mods replace how a form opens by registering their own rule above HelixCore's. */
    public static void register(ProgressService progress, KindsService kinds, GeneticsService genetics) {
        kinds.requirement(
                "helixcore",
                Entries.BUILT_IN,
                RACE_NEED,
                (player, values) -> genetics.of(player).race().equals(Optional.of(values.text("race"))));
        progress.register("helixcore", Entries.BUILT_IN, HERITAGE);
        progress.onRespec(genetics::keepUnlocked);
        genetics.opening(
                "helixcore",
                Entries.BUILT_IN,
                Race.TRORK.id(),
                player -> HERITAGE.rank(progress.skills(player), "trork") > 0);
    }

    /** A node made for one race is not there for the others, unless they already own it. */
    public static boolean listed(SkillTree tree, SkillTree.State state, SkillTree.Node node, Requirement.Facts who) {
        return tree.rank(state, node.id()) > 0
                || node.needs().stream()
                        .noneMatch(need -> need instanceof Requirement.Custom custom
                                && custom.kind().equals(RACE_NEED)
                                && need.unmet(who).isPresent());
    }

    /** The words to show for the tree's own name or a node's description, in the player's language. */
    public static String words(PlayerId player, String written) {
        return written.equals(NAME.fallbackText())
                ? Refusals.said(player, NAME)
                : written.equals(ABOUT.fallbackText()) ? Refusals.said(player, ABOUT) : written;
    }

    /**
     * @return what the player is told
     */
    public static String swap(GeneticsService genetics, PlayerId player) {
        BodyForm to = genetics.form(player) == BodyForm.HUMAN ? BodyForm.TRUE : BodyForm.HUMAN;
        Result<BodyForm> switched = genetics.switchForm(player, to);
        if (!switched.isSuccess()) {
            return Refusals.said(player, switched.error());
        }
        return Refusals.said(
                player,
                to == BodyForm.HUMAN
                        ? Text.key("helixcore.command.form_human", "You take your human-like form.")
                        : Text.key("helixcore.command.form_true", "You take your true form."));
    }
}
