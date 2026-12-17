package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.MethodFrame;
import gg.modl.minecraft.core.util.PluginLogger;

import java.util.function.Supplier;

final class BungeeConsoleInput {
    private static final MethodFrame DISPATCH = MethodFrame.of("net.md_5.bungee.api.plugin.PluginManager", "dispatchCommand");
    private static final MethodFrame CONSOLE_LOOP = MethodFrame.of("net.md_5.bungee.BungeeCordLauncher", "main");

    private final Supplier<StackTraceElement[]> stack;

    BungeeConsoleInput(Supplier<StackTraceElement[]> stack) {
        this.stack = stack;
    }

    static BungeeConsoleInput currentThread() {
        return new BungeeConsoleInput(() -> Thread.currentThread().getStackTrace());
    }

    static void probe(ClassLoader proxyClasses, PluginLogger logger) {
        if (!DISPATCH.declaredIn(proxyClasses) || !CONSOLE_LOOP.declaredIn(proxyClasses)) ConsoleInputNotice.announce(logger);
    }

    ConsoleDispatch dispatch() {
        return DISPATCH.isCalledBy(stack.get(), CONSOLE_LOOP) ? ConsoleDispatch.CONSOLE_INPUT : ConsoleDispatch.OTHER;
    }
}
