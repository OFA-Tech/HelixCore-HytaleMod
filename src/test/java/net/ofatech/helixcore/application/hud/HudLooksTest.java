package net.ofatech.helixcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.api.ThemesApi;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.event.ThemeChosen;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.hud.Theme;
import org.junit.jupiter.api.Test;

class HudLooksTest {

    private static final PlayerId ONE = PlayerId.of(UUID.fromString("11111111-1111-1111-1111-111111111111"));
    private static final PlayerId TWO = PlayerId.of(UUID.fromString("22222222-2222-2222-2222-222222222222"));
    private static final Theme ADDON = new Theme("Pages/MyMod/Look");

    private final Themes themes = new Themes();
    private final HudLooks looks = new HudLooks(themes);
    private final Events events = new Events();

    @Test
    void eachPlayerGetsTheirOwnLook() {
        themes.chosen.put(ONE, "blood-moon");
        themes.chosen.put(TWO, "azure");

        assertThat(looks.of(ONE)).isEqualTo(Theme.BLOOD_MOON);
        assertThat(looks.of(TWO)).isEqualTo(Theme.TENSURA);
        themes.chosen.put(TWO, "grimoire");
        looks.fallback(ADDON);
        assertThat(looks.of(TWO)).isEqualTo(Theme.GRIMOIRE);
        assertThat(looks.of(ONE)).isEqualTo(Theme.BLOOD_MOON);
    }

    @Test
    void anyOtherLookAndAFailedLookupGetTheFallbackAndNothingIsSaved() {
        assertThat(looks.of(ONE)).isEqualTo(Theme.GRIMOIRE);
        looks.fallback(ADDON);
        for (String id : new String[] {"slate", "other-look", null}) {
            themes.chosen.put(ONE, id);
            assertThat(looks.of(ONE)).as(id).isEqualTo(ADDON);
        }
        assertThat(themes.saved).isEmpty();
    }

    @Test
    void theCommandSavesControlCoresIdForTheActingAdmin() {
        assertThat(looks.serverDefault(ONE, "Tensura"))
                .hasValueSatisfying(set -> assertThat(set.isSuccess()).isTrue());
        looks.serverDefault(ONE, "bloodmoon");
        looks.serverDefault(ONE, "grimoire");

        assertThat(themes.saved).containsExactly("azure", "blood-moon", "grimoire");
        assertThat(themes.actingFor).containsOnly(ONE);
    }

    @Test
    void anUnknownNameChangesNothingAndAFailedSaveIsReported() {
        assertThat(looks.serverDefault(ONE, "slate")).isEmpty();
        assertThat(themes.saved).isEmpty();

        themes.answer = Result.failure(Error.unavailable("Settings.NotSaved", Text.key("t.k", "Not saved.")));
        assertThat(looks.serverDefault(ONE, "grimoire"))
                .hasValueSatisfying(set -> assertThat(set.isFailure()).isTrue());
    }

    @Test
    void aChoiceRedrawsOnlyThatPlayerAndANewDefaultRedrawsTheOnlineOnes() {
        List<PlayerId> redrawn = new ArrayList<>();
        looks.follow(events, () -> List.of(ONE, TWO), redrawn::add);

        events.send(new ThemeChosen(TWO, "azure"));
        assertThat(redrawn).containsExactly(TWO);

        redrawn.clear();
        events.send(changed("default-theme"));
        assertThat(redrawn).containsExactly(ONE, TWO);

        redrawn.clear();
        events.send(changed("something-else"));
        assertThat(redrawn).isEmpty();
    }

    @Test
    void closingEndsBothSubscriptions() {
        Subscription followed = looks.follow(events, List::of, player -> {});
        assertThat(events.listeners).hasSize(2);

        followed.close();

        assertThat(events.listeners).isEmpty();
    }

    private static SettingChanged changed(String key) {
        return new SettingChanged(
                new SettingId("controlcore", key), SettingScope.SERVER, Optional.empty(), "slate", "azure");
    }

    private static final class Events implements ControlCoreEvents {

        private final Map<Consumer<DomainEvent>, Class<?>> listeners = new LinkedHashMap<>();

        @Override
        @SuppressWarnings("unchecked")
        public <E extends DomainEvent> Subscription subscribe(Class<E> type, Consumer<? super E> listener) {
            Consumer<DomainEvent> kept = event -> listener.accept((E) event);
            listeners.put(kept, type);
            return () -> listeners.remove(kept);
        }

        @Override
        public <E extends DomainEvent> E publish(E event) {
            throw new UnsupportedOperationException();
        }

        void send(DomainEvent event) {
            listeners.forEach((listener, type) -> {
                if (type.isInstance(event)) {
                    listener.accept(event);
                }
            });
        }
    }

    private static final class Themes implements ThemesApi {

        private final Map<PlayerId, String> chosen = new LinkedHashMap<>();
        private final List<String> saved = new ArrayList<>();
        private final List<PlayerId> actingFor = new ArrayList<>();
        private Result<Void> answer = Result.success();

        @Override
        public ThemesApi actingFor(PlayerId player) {
            actingFor.add(player);
            return this;
        }

        @Override
        public net.ofatech.controlcore.domain.model.hub.Theme of(PlayerId player) {
            // A null id stands for a lookup that fails.
            String id = chosen.getOrDefault(player, "slate");
            if (id == null) {
                throw new IllegalStateException("no look");
            }
            return new net.ofatech.controlcore.domain.model.hub.Theme(id, Text.key("t.k", "Look"), "kit", Map.of());
        }

        @Override
        public Result<Void> setServerDefault(String id) {
            saved.add(id);
            return answer;
        }

        @Override
        public net.ofatech.controlcore.domain.model.hub.Theme serverDefault() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<Void> register(String modId, net.ofatech.controlcore.domain.model.hub.Theme theme) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unregister(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<net.ofatech.controlcore.domain.model.hub.Theme> all() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result<Void> choose(PlayerId player, String id) {
            throw new UnsupportedOperationException();
        }
    }
}
