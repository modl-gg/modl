package gg.modl.minecraft.core.util;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

public final class MethodFrame {
    private static final String LAMBDA_PREFIX = "lambda$";
    private static final char NESTED = '$';

    private final String packageName;
    private final boolean subpackages;
    private final String typeName;
    private final boolean nestedTypes;
    private final @Nullable String method;
    private final boolean lambdas;

    private MethodFrame(String packageName, boolean subpackages, String typeName, boolean nestedTypes,
                        @Nullable String method, boolean lambdas) {
        this.packageName = packageName;
        this.subpackages = subpackages;
        this.typeName = typeName;
        this.nestedTypes = nestedTypes;
        this.method = method;
        this.lambdas = lambdas;
    }

    public static MethodFrame of(String className, String method) {
        int dot = className.lastIndexOf('.');
        return new MethodFrame(className.substring(0, Math.max(dot, 0)), false, className.substring(dot + 1), false, method, true);
    }

    public static MethodFrame anyMethodOf(String packageName, String typeName) {
        return new MethodFrame(packageName, false, typeName, false, null, true);
    }

    public MethodFrame orSubpackages() {
        return new MethodFrame(packageName, true, typeName, nestedTypes, method, lambdas);
    }

    public MethodFrame orNestedTypes() {
        return new MethodFrame(packageName, subpackages, typeName, true, method, lambdas);
    }

    public MethodFrame exceptLambdas() {
        return new MethodFrame(packageName, subpackages, typeName, nestedTypes, method, false);
    }

    public MethodFrame inPackage(String otherPackage) {
        return new MethodFrame(otherPackage, false, typeName, nestedTypes, method, lambdas);
    }

    public boolean matches(StackTraceElement frame) {
        return isType(frame.getClassName()) && isMethod(frame.getMethodName());
    }

    public boolean isOn(StackTraceElement[] frames) {
        return indexIn(frames) >= 0;
    }

    public int indexIn(StackTraceElement[] frames) {
        for (int index = 0; index < frames.length; index++) {
            if (matches(frames[index])) return index;
        }
        return -1;
    }

    public boolean isCalledBy(StackTraceElement[] frames, MethodFrame caller) {
        for (int index = 0; index + 1 < frames.length; index++) {
            if (isCalledBy(frames, index, caller)) return true;
        }
        return false;
    }

    public boolean isCalledBy(StackTraceElement[] frames, int index, MethodFrame caller) {
        return index + 1 < frames.length && matches(frames[index]) && caller.matches(frames[index + 1]);
    }

    public boolean declaredIn(ClassLoader classes) {
        return declaredBy(load(qualifiedName(), classes));
    }

    public boolean declaredBy(@Nullable Class<?> type) {
        if (type == null || !isType(type.getName())) return false;
        if (method == null) return true;
        for (Method declared : type.getDeclaredMethods()) {
            if (isMethod(declared.getName())) return true;
        }
        return false;
    }

    private boolean isType(String className) {
        int nested = className.indexOf(NESTED);
        if (nested >= 0 && !nestedTypes) return false;
        String outer = nested < 0 ? className : className.substring(0, nested);
        int dot = outer.lastIndexOf('.');
        String outerPackage = outer.substring(0, Math.max(dot, 0));
        return typeName.equals(outer.substring(dot + 1)) && isPackage(outerPackage);
    }

    private boolean isPackage(String candidate) {
        if (candidate.equals(packageName)) return true;
        return subpackages && candidate.startsWith(packageName + ".");
    }

    private boolean isMethod(String name) {
        if (method != null) return method.equals(name);
        return lambdas || !name.startsWith(LAMBDA_PREFIX);
    }

    private String qualifiedName() {
        return packageName.isEmpty() ? typeName : packageName + "." + typeName;
    }

    private static @Nullable Class<?> load(String name, ClassLoader classes) {
        try {
            return Class.forName(name, false, classes);
        } catch (ClassNotFoundException | LinkageError missing) {
            return null;
        }
    }

    @Override
    public String toString() {
        return qualifiedName() + "." + (method == null ? "*" : method);
    }
}
