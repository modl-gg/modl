package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.MethodFrame;
import gg.modl.minecraft.core.util.PluginLogger;
import org.bukkit.Server;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

public final class DispatchFrames {
    public enum Role {
        CONSOLE_INPUT,
        SIGN,
        COMMAND_DISPATCHER,
        FUNCTION;

        private String describe() {
            return name().toLowerCase(Locale.ROOT).replace('_', ' ');
        }
    }

    private static final String MINECRAFT = "net.minecraft";
    private static final String LEGACY_MINECRAFT = "net.minecraft.server";
    private static final String CRAFTBUKKIT = "org.bukkit.craftbukkit";
    private static final MethodFrame CONSOLE_QUEUE = MethodFrame.of("net.minecraft.server.dedicated.DedicatedServer", "handleConsoleInputs");
    private static final MethodFrame CONSOLE_COMMAND = MethodFrame.of(CRAFTBUKKIT + ".CraftServer", "dispatchServerCommand").orSubpackages();
    private static final MethodFrame SERVER_LOOP = MethodFrame.anyMethodOf(MINECRAFT, "DedicatedServer").orSubpackages().exceptLambdas();
    private static final FrameTypes SIGNS = new FrameTypes(Role.SIGN, "net.minecraft.world.level.block.entity",
            "SignBlockEntity", "TileEntitySign", "SignTileEntity");
    private static final FrameTypes DISPATCHERS = new FrameTypes(Role.COMMAND_DISPATCHER, "net.minecraft.commands",
            "Commands", "CommandDispatcher", "CommandBlockListenerAbstract");
    private static final FrameTypes FUNCTIONS = new FrameTypes(Role.FUNCTION, LEGACY_MINECRAFT,
            "ServerFunctionManager", "CustomFunctionData");

    private final Supplier<Thread> thread;
    private final Supplier<StackTraceElement[]> stack;

    DispatchFrames(Supplier<Thread> thread, Supplier<StackTraceElement[]> stack) {
        this.thread = thread;
        this.stack = stack;
    }

    static DispatchFrames currentThread() {
        return new DispatchFrames(Thread::currentThread, () -> Thread.currentThread().getStackTrace());
    }

    public static Set<Role> probe(Server server, PluginLogger logger, ConsoleInputNotice consoleInputNotice) {
        return probe(server.getClass(), server.getClass().getClassLoader(), logger, consoleInputNotice);
    }

    static Set<Role> probe(Class<?> serverType, ClassLoader serverClasses, PluginLogger logger, ConsoleInputNotice consoleInputNotice) {
        Set<Role> missing = unrecognized(serverType, serverClasses);
        for (Role role : missing) {
            if (role == Role.CONSOLE_INPUT) consoleInputNotice.announce(logger);
            else logger.debug("modl does not recognize the " + role.describe() + " classes of this server.");
        }
        return missing;
    }

    static Set<Role> unrecognized(Class<?> serverType, ClassLoader serverClasses) {
        Set<Role> missing = EnumSet.noneOf(Role.class);
        if (!recognizesConsoleInput(serverType, serverClasses)) missing.add(Role.CONSOLE_INPUT);
        @Nullable String legacyPackage = legacyMinecraftPackage(serverType);
        for (FrameTypes types : new FrameTypes[] {SIGNS, DISPATCHERS, FUNCTIONS}) {
            if (!types.presentIn(serverClasses, legacyPackage)) missing.add(types.role);
        }
        return Collections.unmodifiableSet(missing);
    }

    Dispatch current() {
        return new Dispatch(thread.get(), stack.get());
    }

    private static boolean recognizesConsoleInput(Class<?> serverType, ClassLoader serverClasses) {
        return CONSOLE_COMMAND.declaredBy(serverType) || CONSOLE_COMMAND.declaredIn(serverClasses)
                || CONSOLE_QUEUE.declaredIn(serverClasses);
    }

    private static @Nullable String legacyMinecraftPackage(Class<?> serverType) {
        String serverPackage = serverType.getName().substring(0, Math.max(serverType.getName().lastIndexOf('.'), 0));
        String prefix = CRAFTBUKKIT + ".";
        if (!serverPackage.startsWith(prefix)) return null;
        String version = serverPackage.substring(prefix.length());
        return version.startsWith("v") && version.indexOf('.') < 0 ? LEGACY_MINECRAFT + "." + version : null;
    }

    static final class Dispatch {
        private final Thread thread;
        private final StackTraceElement[] frames;

        private Dispatch(Thread thread, StackTraceElement[] frames) {
            this.thread = thread;
            this.frames = frames;
        }

        Thread thread() {
            return thread;
        }

        StackTraceElement[] frames() {
            return frames;
        }

        boolean startedBySign() {
            for (int index = frames.length - 2; index >= 0; index--) {
                if (DISPATCHERS.matches(frames[index])) return SIGNS.matches(frames[index + 1]);
            }
            return false;
        }

        ConsoleDispatch console() {
            if (CONSOLE_QUEUE.isOn(frames) || CONSOLE_COMMAND.isCalledBy(frames, SERVER_LOOP)) return ConsoleDispatch.CONSOLE_INPUT;
            return FUNCTIONS.isOn(frames) ? ConsoleDispatch.FUNCTION : ConsoleDispatch.OTHER;
        }
    }

    private static final class FrameTypes {
        private final Role role;
        private final List<MethodFrame> anywhere = new ArrayList<>();
        private final List<MethodFrame> modern = new ArrayList<>();

        private FrameTypes(Role role, String modernPackage, String... typeNames) {
            this.role = role;
            for (String typeName : typeNames) {
                anywhere.add(MethodFrame.anyMethodOf(MINECRAFT, typeName).orSubpackages().orNestedTypes());
                modern.add(MethodFrame.anyMethodOf(modernPackage, typeName));
            }
        }

        private boolean matches(StackTraceElement frame) {
            for (MethodFrame type : anywhere) {
                if (type.matches(frame)) return true;
            }
            return false;
        }

        private boolean isOn(StackTraceElement[] frames) {
            for (StackTraceElement frame : frames) {
                if (matches(frame)) return true;
            }
            return false;
        }

        private boolean presentIn(ClassLoader serverClasses, @Nullable String legacyPackage) {
            for (MethodFrame type : modern) {
                if (type.declaredIn(serverClasses)) return true;
                if (legacyPackage != null && type.inPackage(legacyPackage).declaredIn(serverClasses)) return true;
            }
            return false;
        }
    }
}
