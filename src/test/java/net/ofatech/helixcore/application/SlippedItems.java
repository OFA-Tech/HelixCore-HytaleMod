package net.ofatech.helixcore.application;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Optional;
import net.ofatech.helixcore.domain.ports.PlayerItems;

/** A bag that shows everything and gives nothing up: the items left between the count and the take. */
public final class SlippedItems {

    private SlippedItems() {}

    public static PlayerItems bag() {
        return (PlayerItems) Proxy.newProxyInstance(
                SlippedItems.class.getClassLoader(), new Class<?>[] {PlayerItems.class}, (proxy, method, args) -> {
                    if (method.getName().equals("count")) {
                        return 99;
                    }
                    if (method.isDefault()) {
                        return InvocationHandler.invokeDefault(proxy, method, args);
                    }
                    return method.getReturnType() == boolean.class ? false : Optional.empty();
                });
    }
}
