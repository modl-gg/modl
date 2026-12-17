package gg.modl.minecraft.core.util;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public final class PublicMethods {
    private PublicMethods() {
    }

    public static List<Method> withoutParameters(Class<?> type, String name) {
        List<Method> matches = new ArrayList<>();
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == 0) matches.add(method);
        }
        return matches;
    }

    public static Optional<Method> staticWithParameters(Class<?> type, String name, Class<?>... parameterTypes) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && Modifier.isStatic(method.getModifiers())
                    && Arrays.equals(method.getParameterTypes(), parameterTypes)) {
                return Optional.of(method);
            }
        }
        return Optional.empty();
    }

    public static boolean hasPublicMethod(Class<?> type, String name) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)) return true;
        }
        return false;
    }
}
