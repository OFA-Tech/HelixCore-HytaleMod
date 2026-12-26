package net.ofatech.helixcore.application.creature;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuidePart;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.BestiaryApi;
import net.ofatech.helixcore.application.Refusals;

/** The bestiary as a chapter of ControlCore's Guide. ControlCore hides what a player has no key for. */
public final class ControlCoreBestiaryGuide implements BestiaryApi.Listener {

    private static final String MOD = "helixcore";
    private static final int RETRY_AFTER = 60; // refreshes, one a second
    // One prefix for each step: a suffix would let the entry "x.d" share a key with "x".
    private static final String SEEN = MOD + ":b.";
    private static final String DEFEATED = MOD + ":d.";

    private final GuideApi guide;
    private final BestiaryService bestiary;
    private final BiConsumer<String, Throwable> errors;
    private Map<String, BestiaryApi.Entry> shown;
    private boolean refused;
    private int sinceRefused;

    public ControlCoreBestiaryGuide(GuideApi guide, BestiaryService bestiary, BiConsumer<String, Throwable> errors) {
        this.guide = guide;
        this.bestiary = bestiary;
        this.errors = errors;
        bestiary.onChange(this);
    }

    /** Registers the chapter again if the entries changed: packs, other mods and admins change them at any time. */
    public synchronized void refresh() {
        Map<String, BestiaryApi.Entry> now = bestiary.entries();
        // A refusal can come from a limit all mods share, which frees up without our entries changing.
        if (now.equals(shown) && !(refused && ++sinceRefused >= RETRY_AFTER)) {
            return;
        }
        shown = now;
        sinceRefused = 0;
        List<GuideEntry> entries = new ArrayList<>();
        now.values().stream()
                .sorted(Comparator.comparing((BestiaryApi.Entry one) ->
                        one.group() == null ? "" : one.group().fallbackText()))
                .forEach(one -> {
                    try {
                        entries.add(page(one));
                    } catch (RuntimeException broken) {
                        errors.accept("The bestiary entry " + one.id() + " cannot be shown in the Guide", broken);
                    }
                });
        var added = guide.register(
                MOD,
                GuideChapter.of(MOD + ":bestiary", Text.key("helixcore.guide.bestiary.title", "Bestiary"), entries)
                        .withIntro(Text.key(
                                "helixcore.guide.bestiary.intro",
                                "Creatures you have met. Meet one to open its page, defeat it to learn more.")));
        if (added.isFailure() && !refused) {
            errors.accept(
                    "The bestiary is not in the Guide: "
                            + added.error().message().fallbackText(),
                    null);
        }
        refused = added.isFailure();
    }

    /** Sends what the player knows again, and takes back what an offline reset or a lost change left open. */
    public void joined(PlayerId player) {
        // The rest of the join loads genes and progress, so a fault here must not end it.
        try {
            send(player);
        } catch (RuntimeException broken) {
            errors.accept("Could not send a player's bestiary to the Guide", broken);
        }
    }

    private void send(PlayerId player) {
        Set<String> wanted = new HashSet<>();
        bestiary.of(player).forEach((id, discovery) -> {
            wanted.add(SEEN + key(id));
            if (discovery == BestiaryApi.Discovery.DEFEATED) {
                wanted.add(DEFEATED + key(id));
            }
        });
        wanted.forEach(key -> guide.unlock(player, key));
        for (String key : guide.unlocked(player)) {
            if ((key.startsWith(SEEN) || key.startsWith(DEFEATED)) && !wanted.contains(key)) {
                guide.lock(player, key);
            }
        }
    }

    /** The answer of hx-bestiary; an empty entry asks where the chapter is. */
    public String open(PlayerId player, String entry) {
        if (entry.isEmpty()) {
            return Refusals.said(
                    player,
                    Text.key(
                            "helixcore.command.bestiary_where",
                            "The bestiary is a chapter of the Guide, in the hub menu."));
        }
        if (!bestiary.entries().containsKey(entry.toLowerCase(Locale.ROOT))) {
            return Refusals.said(
                    player,
                    Text.key("helixcore.command.bestiary_entry", "There is no bestiary entry {entry}.")
                            .with("entry", entry));
        }
        var done = guide.open(player, SEEN + key(entry));
        return done.isFailure()
                ? Refusals.said(player, done.error())
                : Refusals.said(player, Text.key("helixcore.command.bestiary_opened", "Opening the Guide."));
    }

    @Override
    public void changed(PlayerId player, String entryId, Optional<BestiaryApi.Discovery> now) {
        if (now.isEmpty()) {
            guide.lock(player, SEEN + key(entryId));
            guide.lock(player, DEFEATED + key(entryId));
            return;
        }
        guide.unlock(player, SEEN + key(entryId));
        if (now.get() == BestiaryApi.Discovery.DEFEATED) {
            guide.unlock(player, DEFEATED + key(entryId));
        }
    }

    // An entry id has one colon and a mod part without dots, so the dot reads back one way only.
    private static String key(String id) {
        return id.toLowerCase(Locale.ROOT).replace(':', '.');
    }

    private static GuideEntry page(BestiaryApi.Entry entry) {
        List<GuidePart> parts = new ArrayList<>();
        entry.seen().forEach(part -> parts.add(part(part)));
        entry.defeated().forEach(part -> parts.add(part(part).lockedBy(DEFEATED + key(entry.id()))));
        String key = SEEN + key(entry.id());
        return new GuideEntry(
                key,
                entry.name(),
                Optional.ofNullable(entry.group()),
                Optional.ofNullable(entry.hint()),
                Optional.of(key),
                parts);
    }

    private static GuidePart part(BestiaryApi.Part part) {
        return switch (part.kind()) {
            case HEADING -> GuidePart.heading(part.text());
            case PARAGRAPH -> GuidePart.paragraph(part.text());
            case FACT -> GuidePart.fact(part.text(), part.value());
        };
    }
}
