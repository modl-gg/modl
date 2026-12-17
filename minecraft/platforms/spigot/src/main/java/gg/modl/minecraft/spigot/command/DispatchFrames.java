package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.PublicMethods;
import org.bukkit.Server;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public final class DispatchFrames {
    private static final String MINECRAFT_PACKAGE = "net.minecraft.";
    private static final String CRAFTBUKKIT_PACKAGE = "org.bukkit.craftbukkit.";
    private static final String LEGACY_MINECRAFT_PACKAGE = "net.minecraft.server.";
    private static final String DEDICATED_SERVER = "DedicatedServer";
    private static final String LAMBDA_PREFIX = "lambda$";
    private static final List<ConsoleInput> CONSOLE_INPUTS = Arrays.asList(
            new ConsoleInput(CRAFTBUKKIT_PACKAGE, "CraftServer", "dispatchServerCommand", true),
            new ConsoleInput("net.minecraft.server.dedicated.", DEDICATED_SERVER, "handleConsoleInputs", false));
    private static final FrameTypes SIGNS = new FrameTypes("sign", "net.minecraft.world.level.block.entity.",
            "SignBlockEntity", "TileEntitySign", "SignTileEntity");
    private static final FrameTypes DISPATCHERS = new FrameTypes("command dispatcher", "net.minecraft.commands.",
            "Commands", "CommandDispatcher", "CommandBlockListenerAbstract");
    private static final FrameTypes FUNCTIONS = new FrameTypes("data pack function", "net.minecraft.server.",
            "ServerFunctionManager", "CustomFunctionData");
    static final String CONSOLE_INPUT_ROLE = "console input";

    private final Supplier<StackTraceElement[]> stack;

    DispatchFrames(Supplier<StackTraceElement[]> stack) {
        this.stack = stack;
    }

    static DispatchFrames currentThread() {
        return new DispatchFrames(() -> Thread.currentThread().getStackTrace());
    }

    public static void probe(Server server, PluginLogger logger) {
        probe(server.getClass(), server.getClass().getClassLoader(), logger);
    }

    static void probe(Class<?> serverType, ClassLoader serverClasses, PluginLogger logger) {
        for (String role : unrecognized(serverType, serverClasses)) {
            if (CONSOLE_INPUT_ROLE.equals(role)) ConsoleInputNotice.announce(logger);
            else logger.debug("modl does not recognize the " + role + " classes of this server.");
        }
    }

    static List<String> unrecognized(Class<?> serverType, ClassLoader serverClasses) {
        List<String> missing = new ArrayList<>();
        if (!recognizesConsoleInput(serverType, serverClasses)) missing.add(CONSOLE_INPUT_ROLE);
        String legacyPackage = legacyMinecraftPackage(serverType);
        for (FrameTypes types : Arrays.asList(SIGNS, DISPATCHERS, FUNCTIONS)) {
            if (!types.presentIn(serverClasses, legacyPackage)) missing.add(types.role);
        }
        return Collections.unmodifiableList(missing);
    }

    Dispatch current() {
        return new Dispatch(stack.get());
    }

    private static ConsoleDispatch consoleDispatchOf(StackTraceElement[] frames) {
        for (int index = 0; index < frames.length; index++) {
            if (isConsoleInput(frames, index)) return ConsoleDispatch.CONSOLE_INPUT;
            if (FUNCTIONS.contains(minecraftType(frames[index]))) return ConsoleDispatch.FUNCTION;
        }
        return ConsoleDispatch.OTHER;
    }

    private static boolean isConsoleInput(StackTraceElement[] frames, int index) {
        for (ConsoleInput input : CONSOLE_INPUTS) {
            if (input.matches(frames[index]) && (!input.calledByTheServerLoop || calledByTheServerLoop(frames, index))) return true;
        }
        return false;
    }

    private static boolean calledByTheServerLoop(StackTraceElement[] frames, int index) {
        if (index + 1 >= frames.length) return false;
        StackTraceElement caller = frames[index + 1];
        return DEDICATED_SERVER.equals(minecraftType(caller)) && caller.getClassName().indexOf('$') < 0
                && !caller.getMethodName().startsWith(LAMBDA_PREFIX);
    }

    private static boolean recognizesConsoleInput(Class<?> serverType, ClassLoader serverClasses) {
        for (ConsoleInput input : CONSOLE_INPUTS) {
            if (input.presentIn(serverType) || input.presentIn(load(input.typeName(), serverClasses))) return true;
        }
        return false;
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
        return outerSimpleName(className);
    }

    private static String outerSimpleName(String className) {
        int nested = className.indexOf('$');
        String outer = nested < 0 ? className : className.substring(0, nested);
        return outer.substring(outer.lastIndexOf('.') + 1);
    }

    private static @Nullable String legacyMinecraftPackage(Class<?> serverType) {
        String serverPackage = serverType.getName().substring(0, serverType.getName().lastIndexOf('.') + 1);
        if (!serverPackage.startsWith(CRAFTBUKKIT_PACKAGE)) return null;
        String version = serverPackage.substring(CRAFTBUKKIT_PACKAGE.length());
        return version.startsWith("v") && version.indexOf('.') == version.length() - 1 ? LEGACY_MINECRAFT_PACKAGE + version : null;
    }

    private static @Nullable Class<?> load(String name, ClassLoader classes) {
        try {
            return Class.forName(name, false, classes);
        } catch (ClassNotFoundException | LinkageError missing) {
            return null;
        }
    }

    static final class Dispatch {
        private final StackTraceElement[] frames;

        private Dispatch(StackTraceElement[] frames) {
            this.frames = frames;
        }

        boolean startedBySign() {
            return DispatchFrames.startedBySign(frames);
        }

        ConsoleDispatch console() {
            return consoleDispatchOf(frames);
        }
    }

    private static final class ConsoleInput {
        private final String packagePrefix;
        private final String simpleName;
        private final String method;
        private final boolean calledByTheServerLoop;

        private ConsoleInput(String packagePrefix, String simpleName, String method, boolean calledByTheServerLoop) {
            this.packagePrefix = packagePrefix;
            this.simpleName = simpleName;
            this.method = method;
            this.calledByTheServerLoop = calledByTheServerLoop;
        }

        private String typeName() {
            return packagePrefix + simpleName;
        }

        private boolean matches(StackTraceElement frame) {
            return method.equals(frame.getMethodName()) && isType(frame.getClassName());
        }

        private boolean presentIn(@Nullable Class<?> type) {
            return type != null && isType(type.getName()) && PublicMethods.hasPublicMethod(type, method);
        }

        private boolean isType(String className) {
            return className.startsWith(packagePrefix) && simpleName.equals(outerSimpleName(className))
                    && className.indexOf('$') < 0;
        }
    }

    private static final class FrameTypes {
        private final String role;
        private final String modernPackage;
        private final Set<String> simpleNames;

        private FrameTypes(String role, String modernPackage, String... simpleNames) {
            this.role = role;
            this.modernPackage = modernPackage;
            this.simpleNames = new HashSet<>(Arrays.asList(simpleNames));
        }

        private boolean contains(@Nullable String simpleName) {
            return simpleName != null && simpleNames.contains(simpleName);
        }

        private boolean presentIn(ClassLoader serverClasses, @Nullable String legacyPackage) {
            for (String simpleName : simpleNames) {
                if (load(modernPackage + simpleName, serverClasses) != null) return true;
                if (legacyPackage != null && load(legacyPackage + simpleName, serverClasses) != null) return true;
            }
            return false;
        }
    }
}
