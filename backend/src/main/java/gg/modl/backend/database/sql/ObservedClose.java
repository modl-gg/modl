package gg.modl.backend.database.sql;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

final class ObservedClose {
    private static final String CLOSE = "close";
    private static final String EQUALS = "equals";
    private static final String HASH_CODE = "hashCode";

    private ObservedClose() {
    }

    static Connection onFirstClose(Connection connection, Consumer<Connection> closed) {
        AtomicBoolean done = new AtomicBoolean();
        return (Connection) Proxy.newProxyInstance(ObservedClose.class.getClassLoader(), new Class<?>[] {Connection.class},
            (proxy, method, arguments) -> {
                if (isIdentity(method, EQUALS, 1)) {
                    return proxy == arguments[0];
                }
                if (isIdentity(method, HASH_CODE, 0)) {
                    return System.identityHashCode(proxy);
                }
                try {
                    return method.invoke(connection, arguments);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                } finally {
                    if (CLOSE.equals(method.getName()) && done.compareAndSet(false, true)) {
                        closed.accept((Connection) proxy);
                    }
                }
            });
    }

    private static boolean isIdentity(Method method, String name, int parameters) {
        return method.getName().equals(name) && method.getParameterCount() == parameters;
    }
}
