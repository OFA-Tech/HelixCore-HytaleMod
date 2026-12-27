package net.ofatech.helixcore.application.hud;

import java.util.List;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.hud.HubSession.Tab;

/** The HelixCore tabs that are also pages on ControlCore's hub. */
public final class HubPages {

    private HubPages() {}

    /** In the old hub's order. No buttons yet: those come with the late answer of step 3. */
    public static List<HubPage> all(
            Function<PlayerId, Tab> info, Tab abilities, Tab traits, Tab quests, Tab bonds, Tab forms) {
        return List.of(
                of("helixcore:abilities", Text.key("helixcore.hub.tab_abilities", "Abilities"), player -> abilities),
                of("helixcore:traits", Text.key("helixcore.hub.tab_traits", "Traits"), player -> traits),
                of("helixcore:quests", Text.key("helixcore.hub.tab_quests", "Quests"), player -> quests),
                of("helixcore:bonds", Text.key("helixcore.hub.tab_bonds", "Bonds"), player -> bonds),
                of("helixcore:forms", Text.key("helixcore.hub.tab_forms", "Forms"), player -> forms),
                of("helixcore:info", Text.key("helixcore.hub.tab_info", "Info card"), info));
    }

    static HubPage of(String id, Text name, Function<PlayerId, Tab> tab) {
        return HubPage.of(id, name, player -> HubPageView.of(tab.apply(player).page(player), player, false));
    }
}
