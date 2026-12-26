package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.hud.HubSession.Card;
import net.ofatech.helixcore.application.hud.HubSession.Mark;
import net.ofatech.helixcore.application.hud.HubSession.Page;
import net.ofatech.helixcore.application.hud.HubSession.Suit;
import net.ofatech.helixcore.application.hud.HubSession.Tab;
import net.ofatech.helixcore.domain.model.hud.Theme;
import net.ofatech.helixcore.domain.ports.NoticeHud;
import org.junit.jupiter.api.Test;

/** The hub's clicks and the queue of notices, without the game. */
class HubSessionTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final List<String> done = new ArrayList<>();

    private Tab tab(String id, Card... cards) {
        return new Tab() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String name() {
                return id;
            }

            @Override
            public Page page(PlayerId player) {
                return new Page(id, "", "", "", List.of(), List.of(cards));
            }

            @Override
            public String act(PlayerId player, String action) {
                done.add(action);
                return "did " + action;
            }
        };
    }

    @Test
    void aClickRunsTheCardOfTheChosenTabAndTabsSwitch() {
        HubSession hub = new HubSession(
                ANA,
                List.of(
                        tab("one", Card.press(Suit.RED, "Buy me", "", "", Mark.LIVE, "Buy", "buy|x")),
                        tab("two", Card.show(Suit.BLUE, "Look", "", "", Mark.PLAIN, ""))));

        assertThat(hub.view().tabs()).extracting(HubSession.TabView::chosen).containsExactly(true, false);
        assertThat(hub.act("buy|x").notice()).isEqualTo("did buy|x");

        HubSession.View second = hub.act("tab|two");
        assertThat(second.page().title()).isEqualTo("two");
        assertThat(second.notice())
                .as("the answer belongs to the tab it was given on")
                .isEmpty();
        assertThat(hub.act("buy|x").notice())
                .as("a click for a card this tab does not show does nothing")
                .isEqualTo("That is no longer available.");
        assertThat(done).containsExactly("buy|x");
        assertThat(hub.act(HubSession.OPEN_WHEEL).open()).isEqualTo("wheel");
    }

    @Test
    void aDestructiveButtonMustBePressedTwice() {
        Card disband = new Card(Suit.RED, "Disband", "", "", Mark.PLAIN, "", "Disband", "group-disband", true);
        HubSession hub = new HubSession(ANA, List.of(tab("group", disband), tab("other")));

        assertThat(hub.act("group-disband").notice()).isEqualTo("Press Disband again to confirm.");
        assertThat(done).isEmpty();

        hub.act("tab|other");
        hub.act("tab|group");
        assertThat(hub.act("group-disband").notice())
                .as("leaving the tab forgets the first press")
                .isEqualTo("Press Disband again to confirm.");
        assertThat(hub.act("group-disband").notice()).isEqualTo("did group-disband");
        assertThat(done).containsExactly("group-disband");
    }

    @Test
    void noticesShowOneAtATimeAndThenHide() {
        Instant[] now = {Instant.parse("2026-11-29T12:00:00Z")};
        Clock clock = new Clock() {
            @Override
            public Instant instant() {
                return now[0];
            }

            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }
        };
        List<String> drawn = new ArrayList<>();
        NoticeService notices = new NoticeService(
                new NoticeHud() {
                    @Override
                    public void show(PlayerId player, String title, String body) {
                        drawn.add(title);
                    }

                    @Override
                    public void hide(PlayerId player) {
                        drawn.add("hidden");
                    }
                },
                clock);

        notices.post(ANA, "Level up", "You are now level 2.");
        notices.post(ANA, "Quest complete", "Hunt");
        notices.tick();
        assertThat(drawn).as("the second waits for the first").containsExactly("Level up");

        now[0] = now[0].plus(NoticeService.SHOWN_FOR);
        notices.tick();
        now[0] = now[0].plus(NoticeService.SHOWN_FOR);
        notices.tick();
        notices.tick();
        assertThat(drawn).containsExactly("Level up", "Quest complete", "hidden");
    }

    @Test
    void aThemeIsAFolderOfLayoutsAndRefusesAnythingElse() {
        assertThat(Theme.GRIMOIRE.layout("Hub.ui")).isEqualTo("Pages/HelixCore/Grimoire/Hub.ui");
        for (Theme shipped : List.of(Theme.GRIMOIRE, Theme.BLOOD_MOON, Theme.TENSURA)) {
            for (String layout : List.of(
                    "Kit.ui",
                    "Hub.ui",
                    "HubTab.ui",
                    "HubBar.ui",
                    "HubCard.ui",
                    "Notice.ui",
                    "SlotHud.ui",
                    "SlotCell.ui",
                    "HudBar.ui",
                    "Wheel.ui",
                    "WheelCell.ui",
                    "WheelChip.ui",
                    "wheel_rings@2x.png",
                    "Tree.ui",
                    "TreeNode.ui",
                    "TreeLink.ui",
                    "RacePicker.ui",
                    "RaceRow.ui",
                    "RaceLine.ui",
                    "Drill.ui",
                    "DrillCell.ui",
                    "Accessories.ui")) {
                assertThat(getClass().getResource("/Common/UI/Custom/" + shipped.layout(layout)))
                        .as(shipped.layout(layout))
                        .isNotNull();
            }
        }
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new Theme("../Pages/Other"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aConfirmationRunsOutAfterThirtySeconds() {
        var now = new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse("2026-12-24T12:00:00Z"));
        java.time.Clock clock = new java.time.Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public java.time.Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public java.time.Instant instant() {
                return now.get();
            }
        };
        var disband = new HubSession.Card(
                HubSession.Suit.RED, "Gone", "", "", HubSession.Mark.PLAIN, "", "Disband", "group-disband", true);
        HubSession hub = new HubSession(ANA, List.of(tab("group", disband)), clock);
        hub.act("group-disband");
        now.set(now.get().plusSeconds(31));

        assertThat(hub.act("group-disband").notice()).isEqualTo("Press Disband again to confirm.");
        now.set(now.get().plusSeconds(30));
        assertThat(hub.act("group-disband").notice()).isEqualTo("did group-disband");
    }
}
