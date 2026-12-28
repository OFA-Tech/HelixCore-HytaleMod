package net.ofatech.helixcore.application.hud;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.hud.HubSession.Page;
import net.ofatech.helixcore.application.hud.HubSession.Tab;

/** The HelixCore tabs that are also pages on ControlCore's hub. */
public final class HubPages {

    private HubPages() {}

    /** In the old hub's order. Not every button that saves is here yet. */
    public static List<HubPage> all(
            Function<PlayerId, Tab> info,
            Tab character,
            Tab skills,
            Tab abilities,
            Tab traits,
            Tab races,
            Tab quests,
            Tab shop,
            Tab constructs,
            Tab weapons,
            Tab training,
            Tab travel,
            Tab bonds,
            Function<PlayerId, Tab> spell,
            Tab forms,
            Tab rivals,
            Predicate<PlayerId> rivalsOn,
            Tab rivalAdmin,
            Predicate<PlayerId> mayEnd,
            BiConsumer<String, PlayerId> open,
            Predicate<PlayerId> keeps) {
        return List.of(
                        withOwnPages(
                                saving(
                                        pressing(
                                                "helixcore:character",
                                                Text.key("helixcore.hub.tab_character", "Character"),
                                                player -> character,
                                                open),
                                        keeps),
                                open),
                        pressing(
                                "helixcore:skills",
                                Text.key("helixcore.hub.tab_skills", "Skills"),
                                player -> skills,
                                open),
                        of(
                                "helixcore:abilities",
                                Text.key("helixcore.hub.tab_abilities", "Abilities"),
                                player -> abilities),
                        of("helixcore:traits", Text.key("helixcore.hub.tab_traits", "Traits"), player -> traits),
                        pressing(
                                "helixcore:races", Text.key("helixcore.hub.tab_races", "Races"), player -> races, open),
                        saving(
                                pressing(
                                        "helixcore:quests",
                                        Text.key("helixcore.hub.tab_quests", "Quests"),
                                        player -> quests,
                                        open),
                                keeps),
                        pressing("helixcore:shop", Text.key("helixcore.hub.tab_shop", "Shop"), player -> shop, open),
                        saving(
                                pressing(
                                        "helixcore:constructs",
                                        Text.key("helixcore.hub.tab_constructs", "Constructs"),
                                        player -> constructs,
                                        open),
                                keeps),
                        saving(
                                pressing(
                                        "helixcore:weapons",
                                        Text.key("helixcore.hub.tab_weapons", "Weapons"),
                                        player -> weapons,
                                        open),
                                keeps),
                        pressing(
                                "helixcore:training",
                                Text.key("helixcore.hub.tab_training", "Training"),
                                player -> training,
                                open),
                        pressing(
                                "helixcore:travel",
                                Text.key("helixcore.hub.tab_travel", "Travel"),
                                player -> travel,
                                open),
                        saving(
                                pressing(
                                        "helixcore:bonds",
                                        Text.key("helixcore.hub.tab_bonds", "Bonds"),
                                        player -> bonds,
                                        open),
                                keeps),
                        saving(
                                pressing("helixcore:spell", Text.key("helixcore.hub.tab_spell", "Spell"), spell, open),
                                keeps,
                                "element|",
                                "shape|",
                                "stronger",
                                "weaker"),
                        searching(player -> forms),
                        pressing("helixcore:info", Text.key("helixcore.hub.tab_info", "Info card"), info, open),
                        saving(
                                pressing(
                                                "helixcore:rivals",
                                                Text.key("helixcore.hub.tab_rivals", "Rivals"),
                                                player -> rivals,
                                                open)
                                        .onlyFor(rivalsOn),
                                keeps),
                        pressing(
                                        "helixcore:rival-admin",
                                        Text.key("helixcore.hub.tab_all_rivals", "All rivals"),
                                        player -> rivalAdmin,
                                        open)
                                .onlyFor(mayEnd))
                .stream()
                .map(page -> warned(page, keeps))
                .toList();
    }

    /** The learned forms; above twelve a box keeps those whose name holds what was typed. */
    static HubPage searching(Function<PlayerId, Tab> forms) {
        Map<PlayerId, String> wanted = new ConcurrentHashMap<>();
        return HubPage.of("helixcore:forms", Text.key("helixcore.hub.tab_forms", "Forms"), player -> {
                    Page page = forms.apply(player).page(player);
                    if (page.cards().size() <= 12) {
                        return HubPageView.of(page, player, false);
                    }
                    String typed = wanted.getOrDefault(player, "");
                    String text = typed.toLowerCase(Locale.ROOT);
                    List<HubSession.Card> kept = page.cards().stream()
                            .filter(card ->
                                    card.title().toLowerCase(Locale.ROOT).contains(text))
                            .toList();
                    List<HubElement> content = new ArrayList<>(HubPageView.of(
                            new Page(
                                    page.title(),
                                    page.subtitle(),
                                    page.numeral(),
                                    page.numeralLabel(),
                                    page.bars(),
                                    kept),
                            player,
                            false));
                    Text search = Text.key("helixcore.hub.search", "Search");
                    HubElement field = new HubElement.Field("search", search, typed, 32, Optional.of(search));
                    if (kept.isEmpty()) {
                        content.removeIf(element -> element instanceof HubElement.Empty);
                        content.add(field);
                        content.add(HubElement.Paragraph.of(
                                "no-match", Text.key("helixcore.hub.no_match", "No form matches your search.")));
                    } else {
                        content.add(content.size() - 1, field);
                    }
                    return content;
                })
                .onClick(click -> {
                    if (click.elementId().equals("search")) {
                        wanted.put(click.player(), click.value().orElse("").strip());
                    }
                    return HubReply.none();
                });
    }

    /** Pages whose buttons answer at once. A dangerous one is pressed twice, which ControlCore asks for. */
    static HubPage pressing(String id, Text name, Function<PlayerId, Tab> tab, BiConsumer<String, PlayerId> open) {
        return HubPage.of(id, name, player -> HubPageView.of(tab.apply(player).page(player), player, true))
                .onClick(click -> press(tab.apply(click.player()), click, open));
    }

    // A press that would save the player's data does nothing while that cannot be saved.
    private static HubPage saving(HubPage page, Predicate<PlayerId> keeps, String... free) {
        return new HubPage(
                page.id(),
                page.name(),
                page.icon(),
                page.order(),
                page.visibleTo(),
                page.content(),
                click -> keeps.test(click.player())
                                || Arrays.stream(free)
                                        .anyMatch(start -> click.elementId().startsWith("do|" + start))
                        ? page.onClick().apply(click)
                        : HubReply.of(Text.key(
                                "helixcore.refusal.press_not_kept",
                                "Your progress is not being kept, so nothing was changed. Tell an admin.")));
    }

    // The old hub's header buttons.
    private static HubPage withOwnPages(HubPage page, BiConsumer<String, PlayerId> open) {
        return new HubPage(
                page.id(),
                page.name(),
                page.icon(),
                page.order(),
                page.visibleTo(),
                player -> {
                    List<HubElement> content = new ArrayList<>(page.content().apply(player));
                    content.add(HubElement.Buttons.of(
                            "own-pages",
                            HubButton.of("wheel", Text.key("helixcore.hub.skill_wheel", "Skill wheel")),
                            HubButton.of("accessories", Text.key("helixcore.hub.accessories", "Accessories"))));
                    return content;
                },
                click -> {
                    if (click.elementId().equals("wheel") || click.elementId().equals("accessories")) {
                        open.accept(click.elementId(), click.player());
                        return HubReply.none();
                    }
                    return page.onClick().apply(click);
                });
    }

    // The button is looked up on the page as it is now, so a press on something gone does nothing.
    private static HubReply press(Tab tab, HubClick click, BiConsumer<String, PlayerId> open) {
        Page page = tab.page(click.player());
        List<HubElement> drawn = HubPageView.of(page, click.player(), true);
        if (drawn.get(drawn.size() - 1) instanceof HubElement.CardGrid grid) {
            for (int index = 0; index < grid.cards().size(); index++) {
                if (grid.cards()
                        .get(index)
                        .button()
                        .filter(button -> button.id().equals(click.elementId()))
                        .isPresent()) {
                    String action = page.cards().get(index).action();
                    if (action.startsWith("open|")) {
                        open.accept(action.substring(5), click.player());
                        return HubReply.none();
                    }
                    HubSession.Card pressed = page.cards().get(index);
                    String said = tab.confirmed(click.player(), action, pressed.danger() ? pressed.stakes() : "");
                    return said.isEmpty() ? HubReply.none() : HubReply.of(Text.of(said));
                }
            }
        }
        return HubReply.of(Text.key("helixcore.hub.gone", "That is no longer available."));
    }

    // The buttons of a page still answer while a save is refused, so the page says it.
    private static HubPage warned(HubPage page, Predicate<PlayerId> keeps) {
        return new HubPage(
                page.id(),
                page.name(),
                page.icon(),
                page.order(),
                page.visibleTo(),
                player -> {
                    List<HubElement> content = page.content().apply(player);
                    if (keeps.test(player)) {
                        return content;
                    }
                    List<HubElement> warned = new ArrayList<>(content);
                    warned.add(
                            0,
                            HubElement.Paragraph.of(
                                    "not-kept",
                                    Text.key(
                                            "helixcore.command.not_saved",
                                            "Your progress is not being kept. Tell an admin.")));
                    return warned;
                },
                page.onClick());
    }

    static HubPage of(String id, Text name, Function<PlayerId, Tab> tab) {
        return HubPage.of(id, name, player -> HubPageView.of(tab.apply(player).page(player), player, false));
    }
}
