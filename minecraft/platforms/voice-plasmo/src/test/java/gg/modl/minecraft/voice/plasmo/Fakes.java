package gg.modl.minecraft.voice.plasmo;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

final class Fakes {
    private Fakes() {
    }

    static <T> T of(Class<T> type, Map<String, Function<Object[], Object>> answers) {
        return type.cast(proxy(answers, type));
    }

    static Object proxy(Map<String, Function<Object[], Object>> answers, Class<?>... types) {
        InvocationHandler handler = (proxy, method, args) -> {
            Function<Object[], Object> answer = answers.get(method.getName());
            if (answer != null) return answer.apply(args == null ? new Object[0] : args);
            if (method.getName().equals("equals")) return proxy == args[0];
            if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
            if (method.getName().equals("toString")) return "fake " + types[0].getSimpleName();
            if (method.getReturnType() == boolean.class) return false;
            if (method.getReturnType() == double.class) return 0.0;
            if (method.getReturnType() == int.class) return 0;
            return null;
        };
        return Proxy.newProxyInstance(Fakes.class.getClassLoader(), types, handler);
    }

    static Map<String, Function<Object[], Object>> answers() {
        return new HashMap<>();
    }
}
