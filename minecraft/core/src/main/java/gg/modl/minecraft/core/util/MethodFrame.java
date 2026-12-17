package gg.modl.minecraft.core.util;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

public final class MethodFrame {
    private final String className;
    private final String method;

    private MethodFrame(String className, String method) {
        this.className = className;
        this.method = method;
    }

    public static MethodFrame of(String className, String method) {
        return new MethodFrame(className, method);
    }

    public boolean matches(StackTraceElement frame) {
        return className.equals(frame.getClassName()) && method.equals(frame.getMethodName());
    }

    public boolean isOn(StackTraceElement[] frames) {
        for (StackTraceElement frame : frames) {
            if (matches(frame)) return true;
        }
        return false;
    }

    public boolean isCalledBy(StackTraceElement[] frames, MethodFrame caller) {
        for (int index = 0; index + 1 < frames.length; index++) {
            if (matches(frames[index]) && caller.matches(frames[index + 1])) return true;
        }
        return false;
    }

    public boolean declaredIn(ClassLoader classes) {
        @Nullable Class<?> type = load(classes);
        if (type == null) return false;
        for (Method declared : type.getDeclaredMethods()) {
            if (declared.getName().equals(method)) return true;
        }
        return false;
    }

    private @Nullable Class<?> load(ClassLoader classes) {
        try {
            return Class.forName(className, false, classes);
        } catch (ClassNotFoundException | LinkageError missing) {
            return null;
        }
    }

    @Override
    public String toString() {
        return className + "." + method;
    }
}
