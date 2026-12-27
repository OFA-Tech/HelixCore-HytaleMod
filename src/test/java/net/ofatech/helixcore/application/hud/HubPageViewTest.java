package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Accent;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.Mark;
import net.ofatech.controlcore.domain.model.hub.HubElement.Progress;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.hud.HubSession.Page;
import net.ofatech.helixcore.application.hud.HubSession.Suit;
import net.ofatech.helixcore.domain.model.hud.BarView;
import org.junit.jupiter.api.Test;

class HubPageViewTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private static Page page(
            String title,
            String subtitle,
            String numeral,
            String numeralLabel,
            List<BarView> bars,
            HubSession.Card... cards) {
        return new Page(title, subtitle, numeral, numeralLabel, bars, List.of(cards));
    }

    @Test
    void titleSubtitleBarsAndCardsBecomeElements() {
        Page page = page(
                "Stats",
                "Your numbers",
                "5",
                "Level",
                List.of(new BarView("Experience", 200, 400)),
                HubSession.Card.press(Suit.RED, "Sword", "", "", HubSession.Mark.LIVE, "Equip", "equip|sword"));

        List<HubElement> elements = HubPageView.of(page, ANA, true);

        assertThat(elements)
                .extracting(HubElement::id)
                .containsExactly("heading", "subtitle", "numeral", "bar-0", "cards");
        assertThat(elements.get(0))
                .isInstanceOfSatisfying(
                        HubElement.Heading.class, h -> assertThat(h.text()).isEqualTo(Text.of("Stats")));
        assertThat(elements.get(1))
                .isInstanceOfSatisfying(
                        HubElement.Paragraph.class, p -> assertThat(p.text()).isEqualTo(Text.of("Your numbers")));
        assertThat(elements.get(2)).isInstanceOfSatisfying(HubElement.Fact.class, f -> {
            assertThat(f.label()).isEqualTo(Text.of("Level"));
            assertThat(f.value()).isEqualTo(Text.of("5"));
        });
        assertThat(elements.get(3)).isInstanceOfSatisfying(Progress.class, b -> {
            assertThat(b.label()).isEqualTo(Text.of("Experience"));
            assertThat(b.fraction()).isEqualTo(0.5);
        });
        var grid = (HubElement.CardGrid) elements.get(4);
        assertThat(grid.cards()).hasSize(1);
        Card card = grid.cards().get(0);
        assertThat(card.title()).isEqualTo(Text.of("Sword"));
        assertThat(card.accent()).isEqualTo(Accent.RED);
        assertThat(card.mark()).isEqualTo(Mark.LIVE);
        assertThat(card.state().fallbackText()).isEqualTo("Active");
        assertThat(card.button()).isPresent();
        assertThat(card.button().get().label()).isEqualTo(Text.of("Equip"));
        assertThat(card.button().get().danger()).isFalse();
    }

    @Test
    void everyMarkSaysItselfInWordsEvenWithAnEmptyNote() {
        for (HubSession.Mark mark : HubSession.Mark.values()) {
            Page page = page("T", "", "", "", List.of(), HubSession.Card.show(Suit.RED, "X", "", "", mark, ""));
            var grid = (HubElement.CardGrid) HubPageView.of(page, ANA, false).getLast();
            Card c = grid.cards().get(0);
            assertThat(c.mark()).isEqualTo(Mark.valueOf(mark.name()));
            assertThat(c.state().fallbackText().isBlank())
                    .isEqualTo(mark == HubSession.Mark.PLAIN)
                    .as(mark.name() + " must say itself in words");
        }
    }

    @Test
    void everySuitBecomesAnAccentOfTheSameColour() {
        for (HubSession.Suit suit : HubSession.Suit.values()) {
            Page page = page(
                    "T", "", "", "", List.of(), HubSession.Card.show(suit, "X", "", "", HubSession.Mark.PLAIN, ""));
            var grid = (HubElement.CardGrid) HubPageView.of(page, ANA, false).getLast();
            Card c = grid.cards().get(0);
            assertThat(c.accent()).isEqualTo(Accent.valueOf(suit.name()));
        }
    }

    @Test
    void barsStayBetweenEmptyAndFull() {
        Page page = page(
                "T",
                "",
                "",
                "",
                List.of(
                        new BarView("a", 0, 10),
                        new BarView("b", 10, 10),
                        new BarView("c", 15, 10),
                        new BarView("d", 5, 0)));
        List<HubElement> elements = HubPageView.of(page, ANA, false);
        assertThat(elements).extracting(HubElement::id).containsExactly("heading", "bar-0", "bar-1", "bar-2", "bar-3");
        assertThat(elements)
                .extracting(e -> e instanceof Progress p ? p.fraction() : null)
                .containsExactly(null, 0.0, 1.0, 1.0, 0.0);
    }

    @Test
    void nonFiniteBarsBecomeEmptyWithoutThrowing() {
        Page page = page(
                "T",
                "",
                "",
                "",
                List.of(
                        new BarView("nan", Double.NaN, 10),
                        new BarView("inf", Double.POSITIVE_INFINITY, 10),
                        new BarView("max-nan", 5, Double.NaN),
                        new BarView("max-inf", 5, Double.POSITIVE_INFINITY)));
        List<HubElement> elements = HubPageView.of(page, ANA, false);
        assertThat(elements).hasSize(5);
        assertThat(elements)
                .extracting(e -> e instanceof Progress p ? p.fraction() : null)
                .containsExactly(null, 0.0, 0.0, 0.0, 0.0);
    }

    @Test
    void twoCardsWithTheSameTitleGetDifferentStableIds() {
        Page page = page(
                "T",
                "",
                "",
                "",
                List.of(),
                HubSession.Card.show(Suit.RED, "Foo", "", "", HubSession.Mark.PLAIN, ""),
                HubSession.Card.show(Suit.BLUE, "Foo", "", "", HubSession.Mark.PLAIN, ""));
        List<HubElement> first = HubPageView.of(page, ANA, false);
        List<HubElement> again = HubPageView.of(page, ANA, false);
        assertThat(first).isEqualTo(again);
        var grid = (HubElement.CardGrid) first.getLast();
        assertThat(grid.cards()).extracting(Card::id).containsExactly("card|Foo", "card|Foo-2");
    }

    @Test
    void idsStayUniqueAgainstExistingNumberedTitlesAndBlankTitles() {
        Page page = page(
                "T",
                "",
                "",
                "",
                List.of(),
                HubSession.Card.show(Suit.RED, "a", "", "", HubSession.Mark.PLAIN, ""),
                HubSession.Card.show(Suit.RED, "a", "", "", HubSession.Mark.PLAIN, ""),
                HubSession.Card.show(Suit.RED, "a-2", "", "", HubSession.Mark.PLAIN, ""),
                HubSession.Card.show(Suit.RED, "", "", "", HubSession.Mark.PLAIN, ""));
        var grid = (HubElement.CardGrid) HubPageView.of(page, ANA, false).getLast();
        assertThat(grid.cards()).extracting(Card::id).containsExactly("card|a", "card|a-2", "card|a-2-2", "card|card");
    }

    @Test
    void aDangerousCardPutsTheStakesHashIntoItsButtonId() {
        Page page = page(
                "T",
                "",
                "",
                "",
                List.of(),
                new HubSession.Card(Suit.RED, "Gone", "", "", HubSession.Mark.PLAIN, "", "Drop", "drop", true, "rare"));
        var grid = (HubElement.CardGrid) HubPageView.of(page, ANA, true).getLast();
        String id = grid.cards().get(0).button().get().id();
        assertThat(id).startsWith("do|drop-");
        Page other = page(
                "T",
                "",
                "",
                "",
                List.of(),
                new HubSession.Card(
                        Suit.RED, "Gone", "", "", HubSession.Mark.PLAIN, "", "Drop", "drop", true, "common"));
        String changed = ((HubElement.CardGrid) HubPageView.of(other, ANA, true).getLast())
                .cards()
                .get(0)
                .button()
                .orElseThrow()
                .id();
        assertThat(changed).startsWith("do|drop-");
        assertThat(changed).isNotEqualTo(id);
    }

    @Test
    void twoButtonsWithTheSameActionGetDifferentIds() {
        Page page = page(
                "T",
                "",
                "",
                "",
                List.of(),
                HubSession.Card.press(Suit.RED, "One", "", "", HubSession.Mark.PLAIN, "Go", "act|1"),
                HubSession.Card.press(Suit.BLUE, "Two", "", "", HubSession.Mark.PLAIN, "Go", "act|1"));
        var grid = (HubElement.CardGrid) HubPageView.of(page, ANA, true).getLast();
        assertThat(grid.cards())
                .extracting(c -> c.button().orElseThrow().id())
                .containsExactly("do|act|1", "do|act|1-2");
    }

    @Test
    void noIdIsUsedTwiceAnywhereOnAPage() {
        Page page = page(
                "T",
                "s",
                "1",
                "n",
                List.of(new BarView("a", 1, 2)),
                HubSession.Card.press(Suit.RED, "One", "", "", HubSession.Mark.PLAIN, "Go", "go"),
                HubSession.Card.show(Suit.RED, "cards", "", "", HubSession.Mark.PLAIN, ""),
                HubSession.Card.show(Suit.RED, "heading", "", "", HubSession.Mark.PLAIN, ""));
        List<String> ids = new java.util.ArrayList<>();
        for (HubElement element : HubPageView.of(page, ANA, true)) {
            ids.add(element.id());
            if (element instanceof HubElement.CardGrid grid) {
                grid.cards().forEach(card -> {
                    ids.add(card.id());
                    card.button().ifPresent(button -> ids.add(button.id()));
                });
            }
        }
        assertThat(ids).doesNotHaveDuplicates();
    }

    @Test
    void aPlainCardKeepsItsNote() {
        Page page = page(
                "T",
                "",
                "",
                "",
                List.of(),
                HubSession.Card.show(Suit.RED, "Eyes", "", "Look", HubSession.Mark.PLAIN, "Red"));
        var grid = (HubElement.CardGrid) HubPageView.of(page, ANA, false).getLast();
        assertThat(grid.cards().get(0).state()).isEqualTo(Text.of("Red"));
    }

    @Test
    void aTabWithNothingSaysSoUnlessItsSubtitleAlreadyDoes() {
        assertThat(HubPageView.of(page("T", "", "", "", List.of()), ANA, false))
                .extracting(HubElement::id)
                .containsExactly("heading", "empty");
        assertThat(HubPageView.of(page("T", "You have none.", "", "", List.of()), ANA, false))
                .extracting(HubElement::id)
                .containsExactly("heading", "subtitle");
    }

    @Test
    void veryLongTextPassesThroughUnchanged() {
        String body = "word ".repeat(2000);
        Page page = page(
                "T", "", "", "", List.of(), HubSession.Card.show(Suit.RED, "X", "", body, HubSession.Mark.PLAIN, ""));
        var grid = (HubElement.CardGrid) HubPageView.of(page, ANA, false).getLast();
        assertThat(grid.cards().get(0).body()).isEqualTo(Text.of(body));
    }

    @Test
    void aCardThatDisappearsTakesItsButtonAndShiftsNoOtherId() {
        var one = HubSession.Card.press(Suit.RED, "Same", "", "", HubSession.Mark.PLAIN, "Go", "go|1");
        var two = HubSession.Card.press(Suit.RED, "Same", "", "", HubSession.Mark.PLAIN, "Go", "go|2");
        var after = (HubElement.CardGrid)
                HubPageView.of(page("T", "", "", "", List.of(), two), ANA, true).getLast();
        assertThat(after.cards()).extracting(Card::id).containsExactly("card|go|2");
        assertThat(after.cards()).extracting(c -> c.button().orElseThrow().id()).containsExactly("do|go|2");
        var before = (HubElement.CardGrid) HubPageView.of(page("T", "", "", "", List.of(), one, two), ANA, true)
                .getLast();
        assertThat(before.cards().get(1).id()).isEqualTo("card|go|2");
    }
}
