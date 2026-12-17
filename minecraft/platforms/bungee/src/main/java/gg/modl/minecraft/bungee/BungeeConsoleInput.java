package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.MethodFrame;
import gg.modl.minecraft.core.util.PluginLogger;

import java.util.function.Supplier;

final class BungeeConsoleInput {
    private static final MethodFrame DISPATCH = MethodFrame.of("net.md_5.bungee.api.plugin.PluginManager", "dispatchCommand");
    private static final MethodFrame LAUNCHER = MethodFrame.of("net.md_5.bungee.BungeeCordLauncher", "main");
    private static final MethodFrame WATERFALL_CONSOLE =
            MethodFrame.of("io.github.waterfallmc.waterfall.console.WaterfallConsole", "runCommand");
    private static final MethodFrame TERMINAL_CONSOLE = MethodFrame.of("net.minecrell.terminalconsole.SimpleTerminalConsole", "runCommand");

    private final Supplier<StackTraceElement[]> stack;

    BungeeConsoleInput(Supplier<StackTraceElement[]> stack) {
        this.stack = stack;
    }

    static BungeeConsoleInput currentThread() {
        return new BungeeConsoleInput(() -> Thread.currentThread().getStackTrace());
    }

    static void probe(ClassLoader proxyClasses, StackTraceElement[] enablingThread, PluginLogger logger) {
        if (!recognizes(proxyClasses, enablingThread)) ConsoleInputNotice.PROXY.announce(logger);
    }

    static boolean recognizes(ClassLoader proxyClasses, StackTraceElement[] enablingThread) {
        if (!DISPATCH.declaredIn(proxyClasses) || !LAUNCHER.isOn(enablingThread)) return false;
        return WATERFALL_CONSOLE.declaredIn(proxyClasses) || !TERMINAL_CONSOLE.declaredIn(proxyClasses);
    }

    ConsoleDispatch dispatch() {
        StackTraceElement[] frames = stack.get();
        boolean typed = DISPATCH.isCalledBy(frames, LAUNCHER) || DISPATCH.isCalledBy(frames, WATERFALL_CONSOLE);
        return typed ? ConsoleDispatch.CONSOLE_INPUT : ConsoleDispatch.OTHER;
    }
}
