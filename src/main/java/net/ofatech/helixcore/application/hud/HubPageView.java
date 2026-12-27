package net.ofatech.helixcore.application.hud;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Accent;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Mark;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.application.hud.HubSession.Page;
import net.ofatech.helixcore.domain.model.hud.BarView;

/** Turns one player's hub page into ControlCore hub elements. */
final class HubPageView {

    private HubPageView() {}

    static List<HubElement> of(Page page, PlayerId player, boolean buttons) {
        List<HubElement> elements = new ArrayList<>();
        elements.add(HubElement.Heading.of("heading", Text.of(page.title())));
        if (!page.subtitle().isBlank()) {
            elements.add(HubElement.Paragraph.of("subtitle", Text.of(page.subtitle())));
        }
        if (!page.numeral().isBlank()) {
            elements.add(HubElement.Fact.of("numeral", Text.of(page.numeralLabel()), Text.of(page.numeral())));
        }
        int index = 0;
        for (BarView bar : page.bars()) {
            double value = bar.value();
            double max = bar.max();
            if (!Double.isFinite(max) || max <= 0) {
                value = 0;
                max = 0;
            } else {
                if (!Double.isFinite(value)) value = 0;
                if (value < 0) value = 0;
                if (value > max) value = max;
            }
            elements.add(HubElement.Progress.of("bar-" + index, Text.of(bar.name()), value, max));
            index++;
        }
        if (page.cards().isEmpty() && page.bars().isEmpty() && page.subtitle().isBlank()) {
            elements.add(HubElement.Empty.of("empty", Text.key("helixcore.hub.empty", "Nothing here yet.")));
        } else if (!page.cards().isEmpty()) {
            List<Card> cards = new ArrayList<>();
            Set<String> usedCardIds = new HashSet<>();
            Set<String> usedButtonIds = new HashSet<>();
            for (HubSession.Card source : page.cards()) {
                String id = "card|" + unique(cardBase(source), usedCardIds);
                cards.add(new Card(
                        id,
                        Text.of(source.title()),
                        Text.of(source.corner()),
                        Text.of(source.body()),
                        Mark.valueOf(source.mark().name()),
                        markWords(source.mark(), source.note()),
                        Accent.valueOf(source.suit().name()),
                        buttons && !source.button().isBlank()
                                ? Optional.of(button(source, usedButtonIds))
                                : Optional.empty()));
            }
            elements.add(CardGrid.of("cards", cards));
        }
        return elements;
    }

    private static String cardBase(HubSession.Card card) {
        String base = card.action().isBlank() ? card.title() : card.action();
        return base.isBlank() ? "card" : base;
    }

    private static String unique(String base, Set<String> used) {
        String candidate = base;
        int n = 2;
        while (!used.add(candidate)) {
            candidate = base + "-" + n;
            n++;
        }
        return candidate;
    }

    private static Text markWords(HubSession.Mark mark, String note) {
        return note.isBlank() ? Mark.valueOf(mark.name()).words() : Text.of(note);
    }

    private static HubButton button(HubSession.Card card, Set<String> used) {
        String base = "do|" + card.action() + (card.danger() ? "-" + shortHash(card.stakes()) : "");
        String buttonId = unique(base, used);
        HubButton button = HubButton.of(buttonId, Text.of(card.button()));
        return card.danger() ? button.dangerous() : button;
    }

    private static String shortHash(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                builder.append(String.format("%02x", hash[i]));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
