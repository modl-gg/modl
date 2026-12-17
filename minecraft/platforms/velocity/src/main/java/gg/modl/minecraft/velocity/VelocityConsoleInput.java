package gg.modl.minecraft.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.MethodFrame;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class VelocityConsoleInput {
    static final short BEFORE_EVERY_LISTENER = Short.MAX_VALUE;

    private static final MethodFrame CONSOLE_COMMAND = MethodFrame.of("com.velocitypowered.proxy.console.VelocityConsole", "runCommand");
    private static final MethodFrame EXECUTE = MethodFrame.of("com.velocitypowered.proxy.command.VelocityCommandManager", "executeAsync");
    private static final MethodFrame PROXY_MAIN = MethodFrame.of("com.velocitypowered.proxy.Velocity", "main");

    private final BooleanSupplier onConsoleThread;
    private final Supplier<StackTraceElement[]> consoleThread;
    private final AtomicReference<@Nullable TypedLine> typed = new AtomicReference<>();

    VelocityConsoleInput(BooleanSupplier onConsoleThread, Supplier<StackTraceElement[]> consoleThread) {
        this.onConsoleThread = onConsoleThread;
        this.consoleThread = consoleThread;
    }

    static VelocityConsoleInput ofThisThread() {
        Thread console = Thread.currentThread();
        return new VelocityConsoleInput(() -> Thread.currentThread() == console, console::getStackTrace);
    }

    void probe(ClassLoader proxyClasses, PluginLogger logger) {
        boolean recognized = CONSOLE_COMMAND.declaredIn(proxyClasses) && EXECUTE.declaredIn(proxyClasses)
                && PROXY_MAIN.isOn(consoleThread.get());
        if (!recognized) ConsoleInputNotice.PROXY.announce(logger);
    }

    void observe(CommandExecuteEvent event) {
        observe(event.getCommandSource(), event.getCommand());
    }

    void observe(CommandSource source, String line) {
        if (!(source instanceof ConsoleCommandSource) || !onConsoleThread.getAsBoolean()) return;
        StackTraceElement[] frames = consoleThread.get();
        int execute = EXECUTE.indexIn(frames);
        if (execute >= 0 && EXECUTE.isCalledBy(frames, execute, CONSOLE_COMMAND)) typed.set(new TypedLine(line));
    }

    ConsoleDispatch dispatch(String input) {
        TypedLine line = typed.get();
        if (line == null || !line.matches(input) || !CONSOLE_COMMAND.isOn(consoleThread.get())) return ConsoleDispatch.OTHER;
        return typed.compareAndSet(line, null) ? ConsoleDispatch.CONSOLE_INPUT : ConsoleDispatch.OTHER;
    }

    private static final class TypedLine {
        private final String normalized;

        private TypedLine(String line) {
            this.normalized = normalize(line);
        }

        private boolean matches(String input) {
            return normalized.equals(normalize(input));
        }

        private static String normalize(String line) {
            String trimmed = line.trim();
            int space = trimmed.indexOf(' ');
            String root = space < 0 ? trimmed : trimmed.substring(0, space);
            return root.toLowerCase(Locale.ROOT) + (space < 0 ? "" : trimmed.substring(space));
        }
    }
}
