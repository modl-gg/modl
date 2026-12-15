package gg.modl.minecraft.spigot.command;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

final class DispatchFrames {
    private static final String MINECRAFT_PACKAGE = "net.minecraft.";
    private static final Set<String> SIGNS = new HashSet<>(Arrays.asList("SignBlockEntity", "TileEntitySign", "SignTileEntity"));
    private static final Set<String> DISPATCHERS = new HashSet<>(Arrays.asList(
            "Commands", "CommandDispatcher", "CommandBlockListenerAbstract"));
    private static final Set<String> FUNCTIONS = new HashSet<>(Arrays.asList("ServerFunctionManager", "CustomFunctionData"));

    enum Dispatch {
        SIGN,
        FUNCTION,
        OTHER
    }

    private final Supplier<StackTraceElement[]> stack;

    DispatchFrames(Supplier<StackTraceElement[]> stack) {
        this.stack = stack;
    }

    static DispatchFrames currentThread() {
        return new DispatchFrames(() -> Thread.currentThread().getStackTrace());
    }

    Dispatch current() {
        StackTraceElement[] frames = stack.get();
        if (startedBySign(frames)) return Dispatch.SIGN;
        for (StackTraceElement frame : frames) {
            if (FUNCTIONS.contains(minecraftType(frame))) return Dispatch.FUNCTION;
        }
        return Dispatch.OTHER;
    }

    private static boolean startedBySign(StackTraceElement[] frames) {
        for (int index = frames.length - 2; index >= 0; index--) {
            if (DISPATCHERS.contains(minecraftType(frames[index]))) {
                return SIGNS.contains(minecraftType(frames[index + 1]));
            }
        }
        return false;
    }

    private static @Nullable String minecraftType(StackTraceElement frame) {
        String className = frame.getClassName();
        if (!className.startsWith(MINECRAFT_PACKAGE)) return null;
        int nested = className.indexOf('$');
        String outer = nested < 0 ? className : className.substring(0, nested);
        return outer.substring(outer.lastIndexOf('.') + 1);
    }
}
