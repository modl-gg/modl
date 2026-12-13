package gg.modl.minecraft.spigot.features.handler.belongings;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

final class NativeItems implements ItemFidelity {
    private static final List<String> MIRROR_METHODS = Arrays.asList("asCraftMirror", "asBukkitMirror");

    private final Class<?> stackType;
    private final Method asNativeCopy;
    private final Method asMirror;
    private final List<Method> comparisons;

    private NativeItems(Class<?> stackType, Method asNativeCopy, Method asMirror) {
        this.stackType = stackType;
        this.asNativeCopy = asNativeCopy;
        this.asMirror = asMirror;
        this.comparisons = Arrays.stream(stackType.getMethods())
                .filter(method -> Modifier.isStatic(method.getModifiers()) && method.getReturnType() == boolean.class)
                .filter(method -> Arrays.equals(method.getParameterTypes(), new Class<?>[]{stackType, stackType}))
                .collect(Collectors.toList());
        if (comparisons.isEmpty()) throw new IllegalStateException("This server has no way to compare items");
    }

    static NativeItems detect() throws ReflectiveOperationException {
        String craftPackage = Bukkit.getServer().getClass().getPackage().getName();
        return of(Class.forName(craftPackage + ".inventory.CraftItemStack"));
    }

    static NativeItems of(Class<?> craftItemStack) throws NoSuchMethodException {
        Method asNativeCopy = craftItemStack.getMethod("asNMSCopy", ItemStack.class);
        Class<?> stackType = asNativeCopy.getReturnType();
        return new NativeItems(stackType, asNativeCopy, mirrorOf(craftItemStack, stackType));
    }

    private static Method mirrorOf(Class<?> craftItemStack, Class<?> stackType) throws NoSuchMethodException {
        return Arrays.stream(craftItemStack.getMethods())
                .filter(method -> MIRROR_METHODS.contains(method.getName()))
                .filter(method -> Modifier.isStatic(method.getModifiers()) && ItemStack.class.isAssignableFrom(method.getReturnType()))
                .filter(method -> Arrays.equals(method.getParameterTypes(), new Class<?>[]{stackType}))
                .min(Comparator.comparingInt(method -> MIRROR_METHODS.indexOf(method.getName())))
                .orElseThrow(() -> new NoSuchMethodException(craftItemStack.getName() + " has no item mirror"));
    }

    Class<?> stackType() {
        return stackType;
    }

    Object nativeCopy(ItemStack item) {
        return ReflectiveCalls.call(asNativeCopy, null, item);
    }

    ItemStack mirror(Object nativeStack) {
        return (ItemStack) ReflectiveCalls.call(asMirror, null, nativeStack);
    }

    @Override
    public boolean areIdentical(@Nullable ItemStack expected, @Nullable ItemStack actual) {
        if (expected == null || actual == null || isAir(expected) || isAir(actual)) {
            return isEmpty(expected) && isEmpty(actual);
        }
        if (expected.getAmount() != actual.getAmount()) return false;
        Object original = nativeCopy(expected);
        Object identicalCopy = nativeCopy(expected);
        Object candidate = nativeCopy(actual);
        for (Method comparison : comparisons) {
            if (!ReflectiveCalls.call(comparison, null, original, candidate)
                    .equals(ReflectiveCalls.call(comparison, null, original, identicalCopy))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isEmpty(@Nullable ItemStack item) {
        return item == null || isAir(item);
    }

    private static boolean isAir(ItemStack item) {
        return item.getType() == Material.AIR;
    }
}
