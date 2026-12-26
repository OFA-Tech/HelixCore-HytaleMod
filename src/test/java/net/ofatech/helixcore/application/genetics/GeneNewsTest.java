package net.ofatech.helixcore.application.genetics;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.Test;

class GeneNewsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final Map<String, Object> values = new HashMap<>();
    private final List<SettingDefinition<?>> registered = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();
    private final List<List<Object>> history = new ArrayList<>();

    private interface Call {
        Object with(String method, Object[] args);
    }

    private static <T> T proxy(Class<T> type, Call call) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, args) -> call.with(method.getName(), args)));
    }

    private SettingsApi settings() {
        return proxy(SettingsApi.class, (method, args) -> {
            SettingDefinition<?> definition = (SettingDefinition<?>) args[0];
            registered.add(definition);
            String id = definition.id().toString();
            values.putIfAbsent(id, definition.defaultValue());
            return Result.success(proxy(Setting.class, (called, with) -> values.get(id)));
        });
    }

    private final List<String> errors = new ArrayList<>();
    private Result<Long> answer = Result.success(1L);

    private GeneNews news(Set<String> visible) {
        return new GeneNews(
                proxy(NotificationsApi.class, (method, args) -> {
                    messages.add((String) args[1]);
                    return null;
                }),
                proxy(HistoryApi.class, (method, args) -> {
                    history.add(Arrays.asList(args));
                    return answer;
                }),
                player -> visible,
                player -> "Ana",
                errors::add);
    }

    @Test
    void theSwitchIsOffTheChanceIsOnePercentAndTheTextWarnsAboutRivals() {
        GeneChangeSettings settings = new GeneChangeSettings(settings());

        assertThat(settings.on().getAsBoolean()).isFalse();
        assertThat(settings.chance().getAsDouble()).isEqualTo(0.01);
        assertThat(registered.getFirst().description()).contains("a rival can try to change your genes");
        values.put("helixcore:genes-radiation", true);
        values.put("helixcore:genes-radiation-chance", 100.0);
        assertThat(settings.on().getAsBoolean()).isTrue();
        assertThat(settings.chance().getAsDouble()).isEqualTo(1);
    }

    @Test
    void theWarningSaysWhatMayHappenAndWhatPreventsIt() {
        news(Set.of()).warn(ANA);

        assertThat(messages).containsExactly("Your genes may change. Medicine prevents it.");
    }

    @Test
    void theChangeIsToldAndKeptInHistory() {
        news(Set.of("demo:eyes"))
                .changed(
                        ANA,
                        new GeneticsService.GeneChanged(
                                "demo:eyes",
                                new net.ofatech.helixcore.domain.model.genetics.Genome.Pair("a", "a"),
                                new net.ofatech.helixcore.domain.model.genetics.Genome.Pair("b", "a")));

        assertThat(messages).containsExactly("Radiation changed your gene demo:eyes.");
        assertThat(history).hasSize(1);
        List<Object> kept = history.getFirst();
        // ControlCore refuses any other shape of id, and no player did this.
        assertThat(kept.get(0)).isEqualTo("OFATech:HelixCore");
        assertThat(kept.get(1)).isEqualTo(Optional.empty());
        assertThat(kept.get(2)).isEqualTo("Ana demo:eyes");
        assertThat(errors).isEmpty();
        assertThat(((Text) kept.get(3)).toString()).contains("Radiation changed a gene");
        assertThat(kept.subList(4, 7)).containsExactly("a, a", "b, a", true);
    }

    @Test
    void aGeneThePlayerHasNotDiscoveredIsNotNamedToThem() {
        news(Set.of())
                .changed(
                        ANA,
                        new GeneticsService.GeneChanged(
                                "demo:secret",
                                new net.ofatech.helixcore.domain.model.genetics.Genome.Pair("a", "a"),
                                new net.ofatech.helixcore.domain.model.genetics.Genome.Pair("b", "a")));

        assertThat(messages).containsExactly("Radiation changed one of your hidden genes.");
        assertThat(history.getFirst().get(2)).isEqualTo("Ana demo:secret");
    }

    @Test
    void aChangeHistoryRefusesIsLogged() {
        answer = Result.failure(net.ofatech.controlcore.domain.result.Error.validation(
                "History.TooMany", Text.of("Too many entries.")));

        news(Set.of())
                .changed(
                        ANA,
                        new GeneticsService.GeneChanged(
                                "demo:eyes",
                                new net.ofatech.helixcore.domain.model.genetics.Genome.Pair("a", "a"),
                                new net.ofatech.helixcore.domain.model.genetics.Genome.Pair("b", "a")));

        assertThat(errors).singleElement().asString().contains("History.TooMany");
    }
}
