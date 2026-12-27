package net.ofatech.helixcore.application;

public final class TestSettings {

    private TestSettings() {}

    private static <T> T nothing(Class<T> type) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
                    Class<?> result = method.getReturnType();
                    if (result == java.util.Optional.class) {
                        return java.util.Optional.empty();
                    }
                    return result == java.util.Map.class ? java.util.Map.of() : null;
                }));
    }

    private static net.ofatech.controlcore.domain.ports.config.SettingStore memoryStore() {
        var saved = new java.util.HashMap<Object, String>();
        return (net.ofatech.controlcore.domain.ports.config.SettingStore) java.lang.reflect.Proxy.newProxyInstance(
                TestSettings.class.getClassLoader(),
                new Class<?>[] {net.ofatech.controlcore.domain.ports.config.SettingStore.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> java.util.Optional.ofNullable(saved.get(args[0]));
                    case "put" -> {
                        saved.put(args[0], (String) args[1]);
                        yield null;
                    }
                    case "remove" -> {
                        saved.remove(args[0]);
                        yield null;
                    }
                    case "all" -> java.util.Map.copyOf(saved);
                    default -> null;
                });
    }

    // ControlCore's own registry, so validation, saving and change notices are the game's.
    public static net.ofatech.controlcore.api.SettingsApi real() {
        var bus = new net.ofatech.controlcore.application.event.DomainEventBus(
                nothing(net.ofatech.controlcore.domain.ports.system.Log.class));
        var registry = new net.ofatech.controlcore.application.settings.SettingsRegistry(
                memoryStore(),
                new net.ofatech.helixcore.infrastructure.persistence.TestSaves().data(),
                bus,
                bus,
                nothing(net.ofatech.controlcore.domain.ports.system.Log.class),
                new net.ofatech.controlcore.application.settings.ModNames(),
                nothing(net.ofatech.controlcore.domain.ports.game.PlayerWorlds.class),
                nothing(net.ofatech.controlcore.domain.ports.game.Players.class),
                nothing(net.ofatech.controlcore.domain.ports.config.SettingLayers.class));
        return (net.ofatech.controlcore.api.SettingsApi) java.lang.reflect.Proxy.newProxyInstance(
                TestSettings.class.getClassLoader(),
                new Class<?>[] {net.ofatech.controlcore.api.SettingsApi.class},
                (proxy, method, args) -> registry.register(
                        (net.ofatech.controlcore.domain.model.settings.SettingDefinition<?>) args[0]));
    }
}
